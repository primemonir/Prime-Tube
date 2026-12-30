package io.github.aedev.flow.data.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val ConfigJson = Json { ignoreUnknownKeys = true }
private val Sha256Hex = Regex("[0-9a-fA-F]{64}")

/** App Update System config (Prime Web primary, GitHub mirror fallback); one shape for both sources. */
@Serializable
internal data class PrimeUpdateConfig(
    val schemaVersion: Int = 0,
    val app: PrimeUpdateApp? = null,
    val apps: List<PrimeUpdateApp> = emptyList(),
)

@Serializable
internal data class PrimeUpdateApp(
    val id: String = "",
    val name: String = "",
    val packageName: String = "",
    val latestVersionCode: Int = 0,
    val latestVersionName: String = "",
    val updateUrl: String = "",
    val fallbackUrl: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0,
    val changelog: List<String> = emptyList(),
    val enabled: Boolean = true,
)

internal fun parsePrimeUpdateConfig(json: String): PrimeUpdateConfig =
    ConfigJson.decodeFromString(PrimeUpdateConfig.serializer(), json)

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
        ),
    )
}
