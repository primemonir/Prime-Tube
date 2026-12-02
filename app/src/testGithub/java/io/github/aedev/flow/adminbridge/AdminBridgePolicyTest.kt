package io.github.aedev.flow.adminbridge

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AdminBridgePolicyTest {
    @Test fun acceptsFirebaseInstallationIdShapeButRejectsHardwareLikeOrMalformedValues() {
        assertThat(AdminBridgePolicy.isValidInstallationId("AbCdEf0123456789_-XY12")).isTrue()
        assertThat(AdminBridgePolicy.isValidInstallationId("serial-number")).isFalse()
        assertThat(AdminBridgePolicy.isValidInstallationId("x".repeat(80))).isFalse()
    }

    @Test fun onlyAllowsTheConfiguredHttpsAdminHost() {
        assertThat(AdminBridgePolicy.isAllowedApiBaseUrl("https://primetubedash.netlify.app")).isTrue()
        assertThat(AdminBridgePolicy.isAllowedApiBaseUrl("http://primetubedash.netlify.app")).isFalse()
        assertThat(AdminBridgePolicy.isAllowedApiBaseUrl("https://evil.example")).isFalse()
        assertThat(AdminBridgePolicy.isAllowedApiBaseUrl("https://user@primetubedash.netlify.app")).isFalse()
        assertThat(AdminBridgePolicy.isAllowedApiBaseUrl("https://primetubedash.netlify.app:8443")).isFalse()
        assertThat(AdminBridgePolicy.isAllowedApiBaseUrl("https://primetubedash.netlify.app/redirect")).isFalse()
    }

    @Test fun generatedEventIdsMeetServerValidationContract() {
        repeat(20) { assertThat(AdminBridgePolicy.newEventId()).matches("[A-Za-z0-9_-]{16,80}") }
    }
}
