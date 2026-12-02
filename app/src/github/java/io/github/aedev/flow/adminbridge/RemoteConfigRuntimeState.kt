package io.github.aedev.flow.adminbridge

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Snapshot of the runtime policy persisted by [RemoteConfigRuntimeApplier]. */
data class RemoteConfigRuntimeState(
    val navTabs: List<String>,
    val maintenanceEnabled: Boolean,
    val maintenanceMessage: String,
    val featureFlags: Map<String, Boolean>,
    val appliedCommandId: String?,
) {
    companion object {
        private const val PREFS = "prime_tube_remote_runtime"
        private const val DEFAULT_MESSAGE = "Prime Tube is temporarily unavailable. Please try again later."
        private val defaultTabs = listOf("Home", "Shorts", "Music", "Subscriptions", "Library", "Search", "Explore", "Downloads")
        private val flagKeys = listOf("shorts", "music", "downloads", "explore", "newPlayer")

        fun read(context: Context): RemoteConfigRuntimeState {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val tabs = runCatching {
                val raw = p.getString("nav_tabs", null) ?: return@runCatching defaultTabs
                val a = JSONArray(raw)
                (0 until a.length()).map { a.getString(it) }
            }.getOrDefault(defaultTabs)
            val flags = runCatching {
                val o = JSONObject(p.getString("feature_flags", null) ?: "{}")
                flagKeys.associateWith { o.optBoolean(it, true) }
            }.getOrDefault(flagKeys.associateWith { true })
            return RemoteConfigRuntimeState(
                navTabs = tabs,
                maintenanceEnabled = p.getBoolean("maintenance_enabled", false),
                maintenanceMessage = p.getString("maintenance_message", DEFAULT_MESSAGE) ?: DEFAULT_MESSAGE,
                featureFlags = flags,
                appliedCommandId = p.getString("applied_command_id", null),
            )
        }
    }
}
