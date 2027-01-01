package io.github.aedev.flow.data.update

import android.os.Build
import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.data.local.LocalDataManager
import kotlinx.coroutines.Dispatchers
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
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val PRIME_WEB_CONFIG = "https://primemonir.netlify.app/api/app-updates?app=prime-tube"
private const val GITHUB_CONFIG = "https://raw.githubusercontent.com/primemonir/prime-downloads/main/app-updates/prime-tube.json"
private const val APP_ID = "prime-tube"
private const val STABLE_RELEASE_API = "https://api.github.com/repos/primemonir/prime-downloads/releases/latest"
private const val NIGHTLY_RELEASE_API = "https://api.github.com/repos/primemonir/Prime-Tube/releases/tags/nightly"
private const val NIGHTLY_CHANNEL = "nightly"
private const val UPDATES_DISABLED = false
private const val GITHUB_JSON = "application/vnd.github+json"

/** Where an automatic check may surface a release; each announces a version once. */
enum class UpdateAnnouncement { LAUNCH_PAGE, NOTIFICATION }

/** How the automatic checks space themselves out and which releases they may show. */
internal object UpdateSchedule {
    val COOLDOWN_MS: Long = TimeUnit.HOURS.toMillis(24)

    fun isDue(
        lastCheckMs: Long,
        nowMs: Long,
    ): Boolean = nowMs < lastCheckMs || nowMs - lastCheckMs >= COOLDOWN_MS

    fun mayAnnounce(
        version: String,
        skippedVersion: String?,
        announcedVersion: String?,
    ): Boolean = version != skippedVersion && version != announcedVersion
}

/**
 * The one place Flow asks GitHub about releases. The launch check, the background worker and the
 * Settings button all come through here, so a cold start never fetches twice and a skipped version
 * stays skipped everywhere.
 */
@Singleton
class UpdateRepository
    @Inject
    constructor(
        private val client: OkHttpClient,
        private val dataManager: LocalDataManager,
    ) {
        private val mutex = Mutex()
        private val isNightly = BuildConfig.UPDATE_CHANNEL == NIGHTLY_CHANNEL
        private val _latest = MutableStateFlow<AppRelease?>(null)

        /** The newest release found this process, or null when none is known or this build is current. */
        val latest: StateFlow<AppRelease?> = _latest.asStateFlow()

        /** Asks GitHub now. Throws when the request fails, so a check the user started can say so. */
        suspend fun fetch(): AppRelease? = mutex.withLock { fetchLocked() }

        /**
         * For the automatic checks: fetches only once the cooldown has passed, and returns a release
         * only if [announcement] has not shown this version before and the user has not skipped it.
         */
        suspend fun releaseToAnnounce(
            announcement: UpdateAnnouncement,
            nowMs: Long = System.currentTimeMillis(),
        ): AppRelease? =
            mutex.withLock {
                if (!UpdateSchedule.isDue(dataManager.lastUpdateCheck.first(), nowMs)) return@withLock null
                val release = runCatching { fetchLocked() }.getOrNull() ?: return@withLock null
                val announced =
                    when (announcement) {
                        UpdateAnnouncement.LAUNCH_PAGE -> dataManager.promptedUpdateVersion.first()
                        UpdateAnnouncement.NOTIFICATION -> dataManager.notifiedUpdateVersion.first()
                    }
                if (!UpdateSchedule.mayAnnounce(release.version, dataManager.skippedUpdateVersion.first(), announced)) {
                    return@withLock null
                }
                when (announcement) {
                    UpdateAnnouncement.LAUNCH_PAGE -> dataManager.setPromptedUpdateVersion(release.version)
                    UpdateAnnouncement.NOTIFICATION -> dataManager.setNotifiedUpdateVersion(release.version)
                }
                release
            }

        suspend fun skip(version: String) = dataManager.setSkippedUpdateVersion(version)

        private suspend fun fetchLocked(): AppRelease? {
            if (UPDATES_DISABLED) return null
            // Dual source: Prime Web first, GitHub mirror second, GitHub releases last.
            // No source reachable returns null, so the user sees the up-to-date wording
            // instead of a false failure (App Update System plan, section 4).
            val release =
                if (isNightly) {
                    fetchGitHubRelease(NIGHTLY_RELEASE_API)
                        ?.toNightlyReleaseIfNewer(BuildConfig.NIGHTLY_RUN)
                } else {
                    fetchConfig(PRIME_WEB_CONFIG)
                        ?: fetchConfig(GITHUB_CONFIG)
                        ?: fetchGitHubRelease(STABLE_RELEASE_API)
                            ?.toAppReleaseIfNewer(BuildConfig.VERSION_NAME, Build.SUPPORTED_ABIS.toList())
                }
            dataManager.setLastUpdateCheck(System.currentTimeMillis())
            _latest.value = release
            return release
        }

        private suspend fun fetchConfig(url: String): AppRelease? =
            runCatching {
                parsePrimeUpdateConfig(get(url))
                    .toAppReleaseIfNewer(APP_ID, BuildConfig.APPLICATION_ID, BuildConfig.VERSION_CODE)
            }.getOrNull()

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
