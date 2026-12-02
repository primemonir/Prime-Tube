package io.github.aedev.flow.adminbridge

import java.net.URI
import java.util.UUID

internal object AdminBridgePolicy {
    private const val ALLOWED_HOST = "primetubedash.netlify.app"
    private val fidPattern = Regex("^[A-Za-z0-9_-]{20,64}$")
    private val eventPattern = Regex("^[A-Za-z0-9_-]{16,80}$")

    fun isValidInstallationId(value: String): Boolean = fidPattern.matches(value)

    fun newEventId(): String = "evt_${UUID.randomUUID()}".also {
        require(eventPattern.matches(it)) { "Generated event ID does not satisfy the API contract" }
    }

    fun isAllowedApiBaseUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme == "https" && uri.host == ALLOWED_HOST &&
            (uri.port == -1 || uri.port == 443) && uri.userInfo == null &&
            (uri.path.isNullOrEmpty() || uri.path == "/") && uri.query == null && uri.fragment == null
    }.getOrDefault(false)
}
