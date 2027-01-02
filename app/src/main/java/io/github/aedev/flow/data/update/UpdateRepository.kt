package io.github.aedev.flow.data.update

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.data.local.LocalDataManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val PRIME_WEB_CONFIG = "https://primemonir.netlify.app/api/app-updates"
private const val PRIME_WEB_FALLBACK = "https://prime-web.netlify.app/api/app-updates"
private const val GATE_PREFS = "prime_tube_app_gate"
private const val GITHUB_CONFIG = "https://raw.githubusercontent.com/primemonir/prime-downloads/main/app-updates/prime-tube.json"
private const val APP_ID = "prime-tube"
private const val STABLE_RELEASE_API = "https://api.github.com/repos/primemonir/prime-downloads/releases/latest"
private const val NIGHTLY_RELEASE_API = "https://api.github.com/repos/primemonir/Prime-Tube/releases/tags/nightly"
private const val NIGHTLY_CHANNEL = "nightly"
private const val UPDATES_DISABLED = false
private const val GITHUB_JSON = "application/vnd.github+json"

/** Where an automatic check may surface a release; each announces a version once. */
enum class UpdateAnnouncement { LAUNCH_PAGE, NOTIFICATION }

/**
 * Which releases the automatic checks may show. There is no cooldown:
 * the check runs on every app entry (boss order 2027-01-02, after the
 * old 24h cooldown hid the code30 popup on code29), and a version
 * still announces only once per surface.
 */
internal object UpdateSchedule {
    fun mayAnnounce(
        version: String,
        skippedVersion: String?,
        announcedVersion: String?,
    ): Boolean = version != skippedVersion && version != announcedVersion
}

/** One launch check: the fresh gate plus the release to announce, if any. */
data class LaunchCheck(
    val gate: AppGate?,
    val release: AppRelease?,
)

/**
 * The one place Flow asks GitHub about releases. The launch check, the background worker and the
 * Settings button all come through here, so a cold start never fetches twice and a skipped version
 * stays skipped everywhere.
 *
 * Every check is a single fetch round: the three config sources are fetched in parallel
 * (one bounded async/awaitAll round) and both the gate and the release are derived from
 * that one round — the gate from the highest-priority source that answered, the release
 * as the highest versionCode among all sources. JSON parsing and prefs work run on IO,
 * never on the caller's (main) thread. The check itself still runs on every app entry
 * with no cooldown (boss order); only the duplicated sequential fetches are gone.
 */
@Singleton
class UpdateRepository
    @Inject
    constructor(
        private val client: OkHttpClient,
        private val dataManager: LocalDataManager,
        @ApplicationContext private val context: Context,
    ) {
        private val mutex = Mutex()
        private val isNightly = BuildConfig.UPDATE_CHANNEL == NIGHTLY_CHANNEL
        private val _latest = MutableStateFlow<AppRelease?>(null)

        /** The newest release found this process, or null when none is known or this build is current. */
        val latest: StateFlow<AppRelease?> = _latest.asStateFlow()

        private val _gate = MutableStateFlow<AppGate?>(null)

        /** Maintenance/announcement/force decision; null until first fetch or cache read. */
        val gate: StateFlow<AppGate?> = _gate.asStateFlow()

        private val gatePrefs
            get() = context.getSharedPreferences(GATE_PREFS, Context.MODE_PRIVATE)

        /**
         * Last known gate from cache (offline lock), or null. Fail-open: no cache, no lock.
         * Parsed off the main thread; seeds [gate] when nothing fresher is known yet so a
         * cached lock shows instantly while the fresh round is still in flight.
         */
        suspend fun cachedGate(): AppGate? =
            withContext(Dispatchers.IO) {
                readCachedGate().also { cached ->
                    if (_gate.value == null) _gate.value = cached
                }
            }

        /** Cache read + parse; callers must already be off the main thread. */
        private fun readCachedGate(): AppGate? {
            val raw = gatePrefs.getString("gate_json", null) ?: return null
            val fetchedAt = gatePrefs.getLong("gate_at", 0L)
            val parsed = runCatching {
                parsePrimeUpdateConfig(raw).gateState(
                    APP_ID, BuildConfig.APPLICATION_ID,
                    BuildConfig.VERSION_CODE, System.currentTimeMillis(),
                )
            }.getOrNull() ?: return null
            // Expired cached lock must not lock; keep announcement/force info.
            return if (parsed.locked &&
                !parsed.cachedLockActive(fetchedAt, System.currentTimeMillis())
            ) {
                parsed.copy(locked = false)
            } else {
                parsed
            }
        }

        fun seenAnnouncementId(): String = gatePrefs.getString("seen_announce", "").orEmpty()

        fun markAnnouncementSeen(id: String) {
            gatePrefs.edit().putString("seen_announce", id).apply()
        }

        /**
         * Fetch the gate fresh: one parallel round over Prime Web primary, old Prime Web
         * fallback and the GitHub mirror, highest-priority answer wins. Any failure is
         * fail-open (cached lock rules still apply through [cachedGate]).
         */
        suspend fun fetchGate(): AppGate? = mutex.withLock { fetchRoundLocked().gate }

        /**
         * The launch check: one fetch round for gate + release together. While the gate is
         * locked the release is not announced (and not marked announced), exactly as before;
         * it is still derived from the same round at no extra network cost.
         */
        suspend fun checkForLaunch(): LaunchCheck =
            mutex.withLock {
                val round = fetchRoundLocked()
                if (round.gate?.locked == true) {
                    LaunchCheck(round.gate, null)
                } else {
                    LaunchCheck(
                        round.gate,
                        announceLocked(UpdateAnnouncement.LAUNCH_PAGE, round.gate, round.release),
                    )
                }
            }

        /** Asks now. No source reachable returns null, so the user sees the up-to-date wording. */
        suspend fun fetch(): AppRelease? = mutex.withLock { fetchRoundLocked().release }

        /**
         * For the automatic checks: fetches on every call, so every app entry checks
         * for an update with no cooldown. Returns a release only if [announcement]
         * has not shown this version before and the user has not skipped it
         * (a forced update always shows).
         */
        suspend fun releaseToAnnounce(
            announcement: UpdateAnnouncement,
        ): AppRelease? =
            mutex.withLock {
                val round = fetchRoundLocked()
                announceLocked(announcement, round.gate, round.release)
            }

        suspend fun skip(version: String) = dataManager.setSkippedUpdateVersion(version)

        /** Announce-once + skip + force rules, shared by every automatic surface. Mutex held. */
        private suspend fun announceLocked(
            announcement: UpdateAnnouncement,
            gateNow: AppGate?,
            release: AppRelease?,
        ): AppRelease? {
            val mandatory = gateNow?.forceUpdate == true && gateNow.updateAvailable
            if (release == null) return null
            val announced =
                when (announcement) {
                    UpdateAnnouncement.LAUNCH_PAGE -> dataManager.promptedUpdateVersion.first()
                    UpdateAnnouncement.NOTIFICATION -> dataManager.notifiedUpdateVersion.first()
                }
            if (!mandatory && !release.force &&
                !UpdateSchedule.mayAnnounce(release.version, dataManager.skippedUpdateVersion.first(), announced)
            ) {
                return null
            }
            when (announcement) {
                UpdateAnnouncement.LAUNCH_PAGE -> dataManager.setPromptedUpdateVersion(release.version)
                UpdateAnnouncement.NOTIFICATION -> dataManager.setNotifiedUpdateVersion(release.version)
            }
            return release
        }

        private class Round(
            val gate: AppGate?,
            val release: AppRelease?,
        )

        /**
         * The single fetch round. Mutex held by the caller, so overlapping checks collapse
         * into serialized rounds instead of duplicate parallel pipelines. Everything here —
         * network, JSON parse, prefs — runs on IO.
         */
        private suspend fun fetchRoundLocked(): Round =
            withContext(Dispatchers.IO) {
                if (_gate.value == null) _gate.value = readCachedGate()

                // All sources, one bounded parallel round (AGENTS perf rule 10). Priority
                // order is preserved in the list: Prime Web, old Prime Web, GitHub mirror.
                // The nightly release rides the same round; the stable GitHub release stays
                // a last resort below so it is not hit on every entry.
                val (raws, nightlyRelease) =
                    coroutineScope {
                        val configJobs =
                            listOf(PRIME_WEB_CONFIG, PRIME_WEB_FALLBACK, GITHUB_CONFIG)
                                .map { url -> async { runCatching { get(url) }.getOrNull() } }
                        val nightlyJob =
                            if (isNightly && !UPDATES_DISABLED) {
                                async { fetchGitHubRelease(NIGHTLY_RELEASE_API) }
                            } else {
                                null
                            }
                        configJobs.awaitAll() to nightlyJob?.await()
                    }

                // Each answering source is parsed once and reused for gate + release.
                val configs =
                    raws.map { raw ->
                        raw?.let { runCatching { parsePrimeUpdateConfig(it) }.getOrNull() }
                    }

                val gate = gateFromRound(raws, configs)
                val release = releaseFromRound(configs, nightlyRelease)
                if (!UPDATES_DISABLED) {
                    dataManager.setLastUpdateCheck(System.currentTimeMillis())
                    _latest.value = release
                }
                Round(gate, release)
            }

        /**
         * Gate from the highest-priority source that answered (a forceUpdate published only
         * to GitHub still reaches the gate through the mirror). No answer, or an unparseable
         * answer, is fail-open onto the last known gate. IO thread only.
         */
        private fun gateFromRound(
            raws: List<String?>,
            configs: List<PrimeUpdateConfig?>,
        ): AppGate? {
            val index = raws.indexOfFirst { it != null }
            if (index < 0) return _gate.value ?: readCachedGate().also { _gate.value = it }
            val parsed =
                configs[index]?.let { config ->
                    runCatching {
                        config.gateState(
                            APP_ID, BuildConfig.APPLICATION_ID,
                            BuildConfig.VERSION_CODE, System.currentTimeMillis(),
                        )
                    }.getOrNull()
                } ?: return _gate.value ?: readCachedGate().also { _gate.value = it }
            gatePrefs.edit().putString("gate_json", raws[index])
                .putLong("gate_at", System.currentTimeMillis()).apply()
            _gate.value = parsed
            return parsed
        }

        /**
         * Release from the same round: highest versionCode among all config sources wins,
         * so a stale Prime Web entry must not hide a newer GitHub one; GitHub releases last.
         * No source reachable returns null, so the user sees the up-to-date wording instead
         * of a false failure (App Update System plan, section 4). IO thread only.
         */
        private suspend fun releaseFromRound(
            configs: List<PrimeUpdateConfig?>,
            nightlyRelease: GitHubRelease?,
        ): AppRelease? {
            if (UPDATES_DISABLED) return null
            return if (isNightly) {
                nightlyRelease?.toNightlyReleaseIfNewer(BuildConfig.NIGHTLY_RUN)
            } else {
                configs.filterNotNull()
                    .mapNotNull { config ->
                        runCatching {
                            config.toAppReleaseIfNewer(APP_ID, BuildConfig.APPLICATION_ID, BuildConfig.VERSION_CODE)
                        }.getOrNull()
                    }.maxByOrNull { it.versionCode }
                    ?: fetchGitHubRelease(STABLE_RELEASE_API)
                        ?.toAppReleaseIfNewer(BuildConfig.VERSION_NAME, Build.SUPPORTED_ABIS.toList())
            }
        }

        private suspend fun fetchGitHubRelease(url: String) =
            runCatching { parseGitHubRelease(get(url)) }.getOrNull()

        private suspend fun get(url: String): String =
            withContext(Dispatchers.IO) {
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .header("Accept", GITHUB_JSON)
                        .cacheControl(CacheControl.FORCE_NETWORK)
                        .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("Update check failed: HTTP ${response.code}")
                    response.body.string()
                }
            }
    }
