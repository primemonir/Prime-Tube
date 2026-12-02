package io.github.aedev.flow.adminbridge

import android.content.Context
import org.json.JSONObject

/** Runtime snapshot shared by the GitHub adapter and Compose shell; FOSS safely sees defaults. */
data class RemoteConfigRuntimeSnapshot(
    val navTabs: List<String> = emptyList(),
    val maintenanceEnabled: Boolean = false,
    val maintenanceMessage: String = "Prime Tube is temporarily unavailable. Please try again later.",
    val featureFlags: Map<String, Boolean> = emptyMap(),
    val appliedCommandId: String? = null,
    val maintenanceAdmin: Boolean = false,
) {
    companion object {
        private const val PREFS = "prime_tube_remote_runtime"
        fun read(context: Context): RemoteConfigRuntimeSnapshot = runCatching {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val nav = p.getString("nav_tabs", null)?.let { raw ->
                val a = org.json.JSONArray(raw); (0 until a.length()).map { a.getString(it) }
            }.orEmpty()
            val flags = p.getString("feature_flags", null)?.let { raw ->
                val obj = JSONObject(raw); obj.keys().asSequence().associateWith { obj.optBoolean(it, false) }
            }.orEmpty()
            RemoteConfigRuntimeSnapshot(nav, p.getBoolean("maintenance_enabled", false), p.getString("maintenance_message", null) ?: "Prime Tube is temporarily unavailable. Please try again later.", flags, p.getString("applied_command_id", null), p.getBoolean("maintenance_admin", false))
        }.getOrDefault(RemoteConfigRuntimeSnapshot())
    }
}
