package io.github.aedev.flow.adminbridge

import android.content.Context
import org.json.JSONObject

/** Applies only allowlisted runtime policy. Commit is atomic; callers ACK only after health check. */
object RemoteConfigRuntimeApplier {
    private const val PREFS = "prime_tube_remote_runtime"
    private val knownTabs = setOf("Home", "Shorts", "Music", "Subscriptions", "Library", "Search", "Explore", "Downloads")
    private val requiredTabs = setOf("Subscriptions", "Library")
    private val knownFlags = setOf("shorts", "music", "downloads", "explore", "newPlayer")

    fun apply(context: Context, config: JSONObject, commandId: String): Boolean {
        if (!AdminBridgeRemoteConfigPolicy.validate(config) || !AdminBridgeRemoteConfigPolicy.isValidCommandId(commandId)) return false
        val nav = config.optJSONObject("nav")?.optJSONArray("defaults")
        val tabs = nav?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: listOf("Home", "Shorts", "Music", "Subscriptions", "Library", "Search", "Explore", "Downloads")
        if (tabs.any { it !in knownTabs } || !tabs.toSet().containsAll(requiredTabs)) return false
        val maintenance = config.optJSONObject("maintenance") ?: JSONObject()
        val enabled = maintenance.optBoolean("enabled", false)
        val message = maintenance.optString("message", "Prime Tube is temporarily unavailable. Please try again later.").take(500)
        val flags = config.optJSONObject("featureFlags") ?: JSONObject()
        val safeFlags = JSONObject()
        knownFlags.forEach { key -> safeFlags.put(key, flags.optBoolean(key, true)) }
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ok = p.edit().putString("nav_tabs", org.json.JSONArray(tabs).toString())
            .putBoolean("maintenance_enabled", enabled).putString("maintenance_message", message)
            .putString("feature_flags", safeFlags.toString()).putString("applied_command_id", commandId).commit()
        if (!ok) return false
        val snapshot = RemoteConfigRuntimeSnapshot.read(context)
        return snapshot.navTabs == tabs && snapshot.maintenanceEnabled == enabled && snapshot.maintenanceMessage == message &&
            snapshot.appliedCommandId == commandId && knownFlags.all { snapshot.featureFlags[it] == safeFlags.optBoolean(it) }
    }

    fun restoreLastKnownGood(context: Context): Boolean {
        val config = AdminBridgeRemoteConfigStore.current(context) ?: return resetToDefaults(context)
        val previousCommand = context.getSharedPreferences("prime_tube_remote_config", Context.MODE_PRIVATE).getString("last_applied_command", null)
        return runCatching { apply(context, config, previousCommand ?: "rollback000000") }.getOrDefault(false)
    }

    fun resetToDefaults(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        .remove("nav_tabs").remove("maintenance_enabled").remove("maintenance_message")
        .remove("feature_flags").remove("applied_command_id").commit()
}
