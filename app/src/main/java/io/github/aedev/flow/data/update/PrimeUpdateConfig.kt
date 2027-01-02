package io.github.aedev.flow.data.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.OffsetDateTime

private val ConfigJson = Json { ignoreUnknownKeys = true }
private val Sha256Hex = Regex("[0-9a-fA-F]{64}")

/** App Update System config (Prime Web primary, GitHub mirror fallback); one shape for both sources. */
@Serializable
internal data class PrimeUpdateConfig(
    val schemaVersion: Int = 0,
    val app: PrimeUpdateApp? = null,
    val apps: List<PrimeUpdateApp> = emptyList(),
    val global: PrimeGateSection? = null,
)

@Serializable
internal data class PrimeGateSection(
    val maintenance: PrimeMaintenance? = null,
    val announcement: PrimeAnnouncement? = null,
)

@Serializable
internal data class PrimeMaintenance(
    val enabled: Boolean = false,
    val title: String = "",
    val message: String = "",
    val imageUrl: String = "",
    val buttonLabel: String = "",
    val buttonUrl: String = "",
    val until: String = "",
)

@Serializable
internal data class PrimeAnnouncement(
    val enabled: Boolean = false,
    val title: String = "",
    val body: String = "",
    val url: String = "",
    val level: String = "info",
    val expiresAt: String = "",
)

@Serializable
internal data class PrimeUpdateApp(
    val id: String = "",
    val name: String = "",
    val packageName: String = "",
    val latestVersionCode: Int = 0,
    val latestVersionName: String = "",
    val minSupportedVersionCode: Int = 0,
    val forceUpdate: Boolean = false,
    val updateUrl: String = "",
    val fallbackUrl: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0,
    val changelog: List<String> = emptyList(),
    val enabled: Boolean = true,
    val maintenance: PrimeMaintenance? = null,
    val announcement: PrimeAnnouncement? = null,
)

internal fun parsePrimeUpdateConfig(json: String): PrimeUpdateConfig =
    ConfigJson.decodeFromString(PrimeUpdateConfig.serializer(), json)

/** ISO-8601 to epoch ms; empty or unparsable is 0 (no expiry). */
internal fun parseIsoMs(raw: String): Long {
    val s = raw.trim()
    if (s.isEmpty() || s.length > 40) return 0L
    runCatching { return Instant.parse(s).toEpochMilli() }
    runCatching { return OffsetDateTime.parse(s).toInstant().toEpochMilli() }
    runCatching { return Instant.parse(s + "Z").toEpochMilli() }
    return 0L
}

/**
 * Maintenance lock + announcement + mandatory-update decision from
 * /api/app-updates (boss order, code29). Pure and JVM-testable:
 * global or per-app maintenance enabled with until empty/future
 * locks the app; per-app wins when both are active, an expired
 * per-app lock never hides an active global lock.
 */
data class AppGate(
    val locked: Boolean = false,
    val lockTitle: String = "",
    val lockMessage: String = "",
    val lockButtonLabel: String = "",
    val lockButtonUrl: String? = null,
    val lockUntilMs: Long = 0L,
    val announcementId: String = "",
    val announcementTitle: String = "",
    val announcementBody: String = "",
    val announcementUrl: String? = null,
    val forceUpdate: Boolean = false,
    val updateAvailable: Boolean = false,
) {
    /** Cached lock honored offline until its until; a lock with no
     *  until is honored at most 24h past the last successful fetch
     *  so a dead server can never brick the app forever. */
    fun cachedLockActive(fetchedAtMs: Long, nowMs: Long): Boolean {
        if (!locked) return false
        if (lockUntilMs > 0L) return nowMs < lockUntilMs
        return fetchedAtMs > 0L && nowMs - fetchedAtMs <= NO_UNTIL_CACHE_MS
    }

    companion object {
        const val NO_UNTIL_CACHE_MS: Long = 24L * 60 * 60 * 1000
    }
}

private fun PrimeMaintenance?.activeAt(nowMs: Long): PrimeMaintenance? =
    this?.takeIf { it.enabled && (parseIsoMs(it.until) == 0L || nowMs < parseIsoMs(it.until)) }

private fun PrimeAnnouncement?.activeAt(nowMs: Long): PrimeAnnouncement? =
    this?.takeIf {
        it.enabled &&
            (parseIsoMs(it.expiresAt) == 0L || nowMs < parseIsoMs(it.expiresAt)) &&
            (it.title.isNotBlank() || it.body.isNotBlank())
    }

internal fun PrimeUpdateConfig.gateState(
    appId: String,
    packageName: String,
    installedVersionCode: Int,
    nowMs: Long,
): AppGate {
    if (schemaVersion < 1) return AppGate()
    val entry = app?.takeIf { it.packageName == packageName }
        ?: apps.firstOrNull { it.id == appId && it.packageName == packageName }
        ?: apps.firstOrNull { it.packageName == packageName }
    val maintenance = entry?.maintenance.activeAt(nowMs)
        ?: global?.maintenance.activeAt(nowMs)
    val announcement = entry?.announcement.activeAt(nowMs)
        ?: global?.announcement.activeAt(nowMs)
    val force = entry != null && entry.enabled &&
        (entry.forceUpdate ||
            (entry.minSupportedVersionCode > 0 &&
                installedVersionCode < entry.minSupportedVersionCode))
    return AppGate(
        locked = maintenance != null,
        lockTitle = maintenance?.title.orEmpty().take(80),
        lockMessage = maintenance?.message.orEmpty().take(500),
        lockButtonLabel = maintenance?.buttonLabel.orEmpty().take(30),
        lockButtonUrl = maintenance?.buttonUrl?.takeIf { it.startsWith("https://") },
        lockUntilMs = maintenance?.let { parseIsoMs(it.until) } ?: 0L,
        announcementId = announcement?.let {
            "adm-" + (it.title + "|" + it.body + "|" + it.expiresAt).hashCode().toString(16)
        }.orEmpty(),
        announcementTitle = announcement?.title.orEmpty().take(80),
        announcementBody = announcement?.body.orEmpty().take(500),
        announcementUrl = announcement?.url?.takeIf { it.startsWith("https://") },
        forceUpdate = force,
        updateAvailable = entry != null && entry.enabled &&
            entry.latestVersionCode > installedVersionCode,
    )
}

/** The config entry as an [AppRelease] when it is newer than [currentVersionCode], otherwise null. */
internal fun PrimeUpdateConfig.toAppReleaseIfNewer(
    appId: String,
    packageName: String,
    currentVersionCode: Int,
): AppRelease? {
    if (schemaVersion < 1) return null
    val entry = app ?: apps.firstOrNull { it.id == appId } ?: return null
    if (!entry.enabled || entry.packageName != packageName) return null
    if (entry.latestVersionCode <= currentVersionCode) return null
    val url = entry.updateUrl.takeIf { it.startsWith("https://") }
        ?: entry.fallbackUrl.takeIf { it.startsWith("https://") }
        ?: return null
    val fallback = entry.fallbackUrl.takeIf { it.startsWith("https://") && it != url }
    val force = entry.forceUpdate ||
        (entry.minSupportedVersionCode > 0 &&
            currentVersionCode < entry.minSupportedVersionCode)
    return AppRelease(
        version = entry.latestVersionName.ifBlank { entry.latestVersionCode.toString() },
        tag = "v${entry.latestVersionName.ifBlank { entry.latestVersionCode.toString() }}",
        notes = entry.changelog.joinToString("\n") { "- $it" },
        publishedAt = null,
        pageUrl = url,
        apk = ReleaseApk(
            name = url.substringAfterLast('/').substringBefore('?').ifBlank { "PrimeTube.apk" },
            url = url,
            sizeBytes = entry.sizeBytes,
            sha256 = entry.sha256.takeIf { Sha256Hex.matches(it) }?.lowercase(),
            fallbackUrl = fallback,
        ),
        force = force,
        versionCode = entry.latestVersionCode,
    )
}
