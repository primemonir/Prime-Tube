package io.github.aedev.flow.adminbridge

import com.google.common.truth.Truth.assertThat
import org.json.JSONObject
import org.junit.Test
import java.security.MessageDigest

class AdminBridgeRemoteConfigPolicyTest {
    private val tabs = listOf("Home", "Shorts", "Music", "Subscriptions", "Library", "Search", "Explore", "Downloads")

    @Test
    fun `accepts bounded navigation policy with mandatory destinations`() {
        val config = JSONObject().put("nav", JSONObject()
            .put("locked", org.json.JSONArray(listOf("Subscriptions", "Library")))
            .put("defaults", org.json.JSONArray(tabs))
            .put("user", org.json.JSONArray(tabs)))
            .put("maintenance", JSONObject().put("enabled", false))
            .put("featureFlags", JSONObject().put("shorts", true).put("music", false))
        assertThat(AdminBridgeRemoteConfigPolicy.validate(config)).isTrue()
    }

    @Test
    fun `rejects unknown keys missing mandatory tabs and duplicate tab values`() {
        val missingMandatory = JSONObject().put("nav", JSONObject()
            .put("locked", org.json.JSONArray(listOf("Subscriptions", "Library")))
            .put("defaults", org.json.JSONArray(listOf("Home", "Library")))
            .put("user", org.json.JSONArray(listOf("Home", "Library"))))
        val duplicate = JSONObject().put("nav", JSONObject()
            .put("locked", org.json.JSONArray(listOf("Subscriptions", "Library")))
            .put("defaults", org.json.JSONArray(tabs))
            .put("user", org.json.JSONArray(tabs + "Home")))
        assertThat(AdminBridgeRemoteConfigPolicy.validate(missingMandatory)).isFalse()
        assertThat(AdminBridgeRemoteConfigPolicy.validate(duplicate)).isFalse()
        assertThat(AdminBridgeRemoteConfigPolicy.validate(JSONObject().put("arbitraryCode", "not allowed"))).isFalse()
    }

    @Test
    fun `canonical JSON is stable across object key order`() {
        val first = JSONObject("{\"z\":1,\"a\":{\"y\":2,\"b\":3}}")
        val second = JSONObject("{\"a\":{\"b\":3,\"y\":2},\"z\":1}")
        assertThat(AdminBridgeRemoteConfigPolicy.canonicalJson(first)).isEqualTo(AdminBridgeRemoteConfigPolicy.canonicalJson(second))
    }

    @Test
    fun `config hash matches the Admin server for a maintenance message containing slashes`() {
        assertMatchesServer(
            wire = "{\"maintenance\":{\"enabled\":true,\"expiresAt\":4102444800000,\"message\":\"Back at 5/6 - details: https://status.primetube.app/x\"},\"minSupportedVersionCode\":19}",
            canonical = "{\"maintenance\":{\"enabled\":true,\"expiresAt\":4102444800000,\"message\":\"Back at 5/6 - details: https://status.primetube.app/x\"},\"minSupportedVersionCode\":19}",
            hash = "2f08802be827c9399e79cbe20eab8979bd0e44c61364dc6444a3816fe5efd51a",
        )
    }

    @Test
    fun `config hash matches the Admin server for quotes, control characters, line separators and emoji`() {
        assertMatchesServer(
            wire = "{\"maintenance\":{\"enabled\":true,\"expiresAt\":4102444800000,\"message\":\"Say \\\"hi\\\"\\\\ path\\nline2\\ttab \\u0001 </script> \u2028 caf\u00E9 \u2014 \uD83D\uDE00\"}}",
            canonical = "{\"maintenance\":{\"enabled\":true,\"expiresAt\":4102444800000,\"message\":\"Say \\\"hi\\\"\\\\ path\\nline2\\ttab \\u0001 </script> \u2028 caf\u00E9 \u2014 \uD83D\uDE00\"}}",
            hash = "f18709cdd57ff04accc5f4b31c5df5f3b88bc04c74fd58fdb7fe1b23416921aa",
        )
    }

    @Test
    fun `config hash matches the Admin server for navigation tabs and feature flags`() {
        assertMatchesServer(
            wire = "{\"nav\":{\"user\":[\"Home\",\"Subscriptions\",\"Library\"],\"locked\":[\"Subscriptions\",\"Library\"],\"defaults\":[\"Home\",\"Subscriptions\",\"Library\"]},\"featureFlags\":{\"b.flag\":true,\"a_flag\":false},\"minSupportedVersionCode\":1}",
            canonical = "{\"featureFlags\":{\"a_flag\":false,\"b.flag\":true},\"minSupportedVersionCode\":1,\"nav\":{\"defaults\":[\"Home\",\"Subscriptions\",\"Library\"],\"locked\":[\"Subscriptions\",\"Library\"],\"user\":[\"Home\",\"Subscriptions\",\"Library\"]}}",
            hash = "5ad79e861e7fbe28ad88da9c1dc171111d8c98df5462c8b6baac1e7e09624c3a",
        )
    }

    /** Vectors were produced by the Admin site's own canonical-json.js (canonicalJson and hashConfig). */
    private fun assertMatchesServer(wire: String, canonical: String, hash: String) {
        val actual = AdminBridgeRemoteConfigPolicy.canonicalJson(JSONObject(wire))
        assertThat(actual).isEqualTo(canonical)
        val digest = MessageDigest.getInstance("SHA-256").digest(actual.toByteArray(Charsets.UTF_8))
        assertThat(digest.joinToString("") { "%02x".format(it) }).isEqualTo(hash)
    }

    @Test
    fun `OTA URLs are restricted to HTTPS release hosts`() {
        assertThat(AdminBridgeOtaStore.isTrustedDownloadUrl("https://github.com/prime-tube/releases/download/v3/app.apk")).isTrue()
        assertThat(AdminBridgeOtaStore.isTrustedDownloadUrl("http://github.com/app.apk")).isFalse()
        assertThat(AdminBridgeOtaStore.isTrustedDownloadUrl("https://evil.example/app.apk")).isFalse()
        assertThat(AdminBridgeOtaStore.isTrustedDownloadUrl("https://user@github.com/app.apk")).isFalse()
    }
}
