package io.github.aedev.flow.data.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Mock-JSON gate decisions (boss order code29): lock on/off/until, announcement, force update. */
class AppGateTest {
    private val now = parseIsoMs("2027-01-01T12:00:00.000Z")
    private val off = """{"enabled":false,"title":"","message":"","buttonLabel":"","buttonUrl":"","until":""}"""
    private val annOff = """{"enabled":false,"title":"","body":"","url":"","expiresAt":""}"""

    private fun api(
        globalMaint: String = off,
        appMaint: String = off,
        globalAnn: String = annOff,
        appAnn: String = annOff,
        extra: String = "",
        withApp: Boolean = true,
    ): String {
        val apps = if (withApp) {
            """[{"id":"prime-tube","packageName":"app.primetube","latestVersionCode":30,
            "latestVersionName":"1.0.0","updateUrl":"https://example.com/PrimeTube-10.apk",
            "fallbackUrl":"https://example.org/PrimeTube-10.apk","sha256":"${"a".repeat(64)}",
            "sizeBytes":36000000,"changelog":["New: gate"],$extra
            "maintenance":$appMaint,"announcement":$appAnn}]"""
        } else {
            "[]"
        }
        return """{"schemaVersion":1,"global":{"maintenance":$globalMaint,"announcement":$globalAnn},"apps":$apps}"""
    }

    private fun gate(json: String, installed: Int = 29, at: Long = now): AppGate =
        parsePrimeUpdateConfig(json).gateState("prime-tube", "app.primetube", installed, at)

    @Test
    fun `iso parsing`() {
        assertThat(now).isGreaterThan(0L)
        assertThat(parseIsoMs("2027-01-01T18:00:00+06:00")).isEqualTo(now)
        assertThat(parseIsoMs("")).isEqualTo(0L)
        assertThat(parseIsoMs("soon")).isEqualTo(0L)
    }

    @Test
    fun `lock off, update available, not force`() {
        val g = gate(api(extra = """"forceUpdate":false,"minSupportedVersionCode":0,"""))
        assertThat(g.locked).isFalse()
        assertThat(g.updateAvailable).isTrue()
        assertThat(g.forceUpdate).isFalse()
        assertThat(gate(api(), installed = 30).updateAvailable).isFalse()
    }

    @Test
    fun `per-app lock on and auto-unlock after until`() {
        val lock = """{"enabled":true,"title":"T","message":"M","buttonLabel":"Go",
            "buttonUrl":"https://example.com","until":"2027-01-01T18:00:00.000Z"}"""
        val g = gate(api(appMaint = lock))
        assertThat(g.locked).isTrue()
        assertThat(g.lockTitle).isEqualTo("T")
        assertThat(gate(api(appMaint = lock), at = now + 7L * 3600 * 1000).locked).isFalse()
        assertThat(g.cachedLockActive(now, now + 3600_000L)).isTrue()
        assertThat(g.cachedLockActive(now, now + 7L * 3600 * 1000)).isFalse()
    }

    @Test
    fun `global lock without app entry, cached no-until cap`() {
        val globalOn = """{"enabled":true,"title":"G","message":"","buttonLabel":"","buttonUrl":"","until":""}"""
        val g = gate(api(globalMaint = globalOn, withApp = false))
        assertThat(g.locked).isTrue()
        assertThat(g.cachedLockActive(now, now + 3600_000L)).isTrue()
        assertThat(g.cachedLockActive(now, now + 25L * 3600 * 1000)).isFalse()
    }

    @Test
    fun `expired per-app lock does not hide active global lock`() {
        val expired = """{"enabled":true,"title":"Old","message":"","buttonLabel":"","buttonUrl":"",
            "until":"2027-01-01T06:00:00.000Z"}"""
        val globalOn = """{"enabled":true,"title":"Global","message":"","buttonLabel":"","buttonUrl":"","until":""}"""
        val g = gate(api(globalMaint = globalOn, appMaint = expired))
        assertThat(g.locked).isTrue()
        assertThat(g.lockTitle).isEqualTo("Global")
    }

    @Test
    fun `announcement active, expired hidden`() {
        val ann = """{"enabled":true,"title":"Hi","body":"Body","url":"https://example.com",
            "expiresAt":"2027-01-02T00:00:00.000Z"}"""
        val g = gate(api(appAnn = ann))
        assertThat(g.announcementId).isNotEmpty()
        assertThat(g.announcementTitle).isEqualTo("Hi")
        assertThat(gate(api(appAnn = ann), at = now + 2L * 24 * 3600 * 1000).announcementId).isEmpty()
    }

    @Test
    fun `force flag and minSupported are mandatory`() {
        assertThat(gate(api(extra = """"forceUpdate":true,""")).forceUpdate).isTrue()
        assertThat(gate(api(extra = """"minSupportedVersionCode":30,""")).forceUpdate).isTrue()
        assertThat(gate(api(extra = """"minSupportedVersionCode":30,"""), installed = 30).forceUpdate).isFalse()
    }

    @Test
    fun `release carries force and fallback url`() {
        val release = parsePrimeUpdateConfig(api(extra = """"forceUpdate":true,"""))
            .toAppReleaseIfNewer("prime-tube", "app.primetube", 29)
        assertThat(release).isNotNull()
        assertThat(release!!.force).isTrue()
        assertThat(release.apk!!.fallbackUrl).isEqualTo("https://example.org/PrimeTube-10.apk")
        assertThat(release.notes).contains("New: gate")
    }
}
