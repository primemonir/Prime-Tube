package io.github.aedev.flow.adminbridge

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.aedev.flow.BuildConfig
import org.json.JSONObject
import java.security.MessageDigest

/** Fetches published configuration, validates the complete document, persists LKG, then ACKs. */
class AdminBridgeRemoteConfigWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!PrimeTubeFirebase.isConfigured(applicationContext) || !AdminBridgeConsent.isGranted(applicationContext)) return Result.success()
        return try {
            val fid = PrimeTubeFirebase.installationId(applicationContext)
            val pendingAck = AdminBridgeRemoteConfigStore.pendingAck(applicationContext)
            if (pendingAck != null && !ackReceived(pendingAck, fid)) return Result.retry()
            // Durable marker is written with the config commit, so process death after RECEIVED
            // cannot strand a config that still needs its runtime application.
            val pendingRuntimeApply = AdminBridgeRemoteConfigStore.pendingRuntimeApply(applicationContext)
            if (pendingRuntimeApply != null) {
                val stored = AdminBridgeRemoteConfigStore.current(applicationContext) ?: return reject(pendingRuntimeApply, fid, "stored_config_missing")
                val healthy = runCatching { RemoteConfigRuntimeApplier.apply(applicationContext, stored, pendingRuntimeApply) }.getOrDefault(false)
                if (!healthy) {
                    AdminBridgeRemoteConfigStore.rollback(applicationContext)
                    RemoteConfigRuntimeApplier.restoreLastKnownGood(applicationContext)
                    return reject(pendingRuntimeApply, fid, "runtime_apply_or_health_check_failed")
                }
                if (!AdminBridgeRemoteConfigStore.acknowledgeApplied(applicationContext, pendingRuntimeApply)) return Result.retry()
            }
            // Backward-compatible recovery for an installation that already persisted an applied ACK retry.
            val pendingApply = AdminBridgeRemoteConfigStore.pendingAppliedAck(applicationContext)
            if (pendingApply != null) {
                val stored = AdminBridgeRemoteConfigStore.current(applicationContext) ?: return reject(pendingApply, fid, "stored_config_missing")
                val healthy = runCatching { RemoteConfigRuntimeApplier.apply(applicationContext, stored, pendingApply) }.getOrDefault(false)
                if (!healthy) {
                    AdminBridgeRemoteConfigStore.rollback(applicationContext)
                    RemoteConfigRuntimeApplier.restoreLastKnownGood(applicationContext)
                    return reject(pendingApply, fid, "runtime_apply_or_health_check_failed")
                }
                if (!AdminBridgeRemoteConfigStore.acknowledgeApplied(applicationContext, pendingApply)) return Result.retry()
            }
            val currentVersion = AdminBridgeRemoteConfigStore.version(applicationContext)
            val (code, payload) = AdminBridgeHttp.request(applicationContext, "android-config", query = mapOf("deviceId" to fid, "since" to currentVersion.toString()))
            if (code == 204 || code == 304) return Result.success()
            if (code !in 200..299) return if (code in 400..499) Result.failure() else Result.retry()
            if (payload?.optBoolean("available") != true) return Result.success()
            val commandId = payload.optString("commandId")
            val version = payload.optLong("version", -1)
            val config = payload.optJSONObject("config") ?: return reject(commandId, fid, "missing_config")
            val expectedHash = payload.optString("configHash")
            if (!AdminBridgeRemoteConfigPolicy.isValidCommandId(commandId)) return Result.failure()
            if (version <= currentVersion) return reject(commandId, fid, "stale_config_version")
            if (!AdminBridgeRemoteConfigPolicy.validate(config)) return reject(commandId, fid, "schema_validation_failed")
            val actualHash = sha256(AdminBridgeRemoteConfigPolicy.canonicalJson(config))
            if (!expectedHash.matches(Regex("^[a-fA-F0-9]{64}$")) || !actualHash.equals(expectedHash, true)) return reject(commandId, fid, "config_hash_mismatch")
            // Persist and acknowledge receipt before applying. APPLIED is sent only after runtime health check.
            AdminBridgeRemoteConfigStore.commit(applicationContext, version, commandId, config)
            if (!ackReceived(commandId, fid)) return Result.retry()
            val applied = runCatching { RemoteConfigRuntimeApplier.apply(applicationContext, config, commandId) }.getOrDefault(false)
            if (!applied) {
                AdminBridgeRemoteConfigStore.rollback(applicationContext)
                RemoteConfigRuntimeApplier.restoreLastKnownGood(applicationContext)
                return reject(commandId, fid, "runtime_apply_or_health_check_failed")
            }
            if (AdminBridgeRemoteConfigStore.acknowledgeApplied(applicationContext, commandId)) Result.success() else Result.retry()
        } catch (_: Exception) { Result.retry() }
    }

    private fun ackReceived(commandId: String, fid: String): Boolean {
        val ack = JSONObject().put("commandId", commandId).put("deviceId", fid).put("status", "received").put("appVersion", BuildConfig.VERSION_NAME)
        val (code, _) = AdminBridgeHttp.request(applicationContext, "android-remote-ack", "POST", ack)
        if (code in 200..299) AdminBridgeRemoteConfigStore.markAcked(applicationContext, commandId)
        return code in 200..299
    }

    private suspend fun reject(commandId: String, fid: String, reason: String): Result {
        if (!AdminBridgeRemoteConfigPolicy.isValidCommandId(commandId)) return Result.failure()
        val body = JSONObject().put("commandId", commandId).put("deviceId", fid).put("status", "rejected").put("reason", reason).put("appVersion", BuildConfig.VERSION_NAME)
        val (code, _) = AdminBridgeHttp.request(applicationContext, "android-remote-ack", "POST", body)
        return if (code in 200..299) Result.success() else Result.retry()
    }

    private fun sha256(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

internal object AdminBridgeRemoteConfigPolicy {
    private val idPattern = Regex("^[A-Za-z0-9_-]{12,80}$")
    fun isValidCommandId(value: String) = idPattern.matches(value)

    /** Same sorted-key canonical JSON algorithm used by the Admin publish/draft endpoints. */
    fun canonicalJson(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> value.keys().asSequence().toList().sorted().joinToString(prefix = "{", postfix = "}", separator = ",") { key -> jsonString(key) + ":" + canonicalJson(value.get(key)) }
        is org.json.JSONArray -> (0 until value.length()).joinToString(prefix = "[", postfix = "]", separator = ",") { index -> canonicalJson(value.get(index)) }
        is String -> jsonString(value)
        is Number -> JSONObject.numberToString(value)
        is Boolean -> value.toString()
        else -> error("Unsupported JSON value")
    }

    /**
     * String escaping identical to ECMAScript JSON.stringify, which the Admin endpoints use to compute
     * configHash. JSONObject.quote is not used because it escapes "/" (and differs between Android and
     * the JVM test library), so a maintenance message such as "back at 5/6" would never match its hash.
     */
    internal fun jsonString(value: String): String {
        val out = StringBuilder(value.length + 2).append('"')
        var index = 0
        while (index < value.length) {
            val c = value[index]
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\b' -> out.append("\\b")
                c == '\u000C' -> out.append("\\f")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c < ' ' -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                Character.isHighSurrogate(c) && index + 1 < value.length && Character.isLowSurrogate(value[index + 1]) -> {
                    out.append(c).append(value[index + 1])
                    index++
                }
                Character.isSurrogate(c) -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> out.append(c)
            }
            index++
        }
        return out.append('"').toString()
    }

    /** Accept only known, bounded settings. Unknown keys are rejected rather than silently applied. */
    fun validate(config: JSONObject): Boolean = runCatching {
        val allowedTop = setOf("nav", "maintenance", "featureFlags", "minSupportedVersionCode")
        val keys = config.keys().asSequence().toSet()
        if (keys.any { it !in allowedTop } || config.toString().toByteArray(Charsets.UTF_8).size > 48 * 1024) return false
        config.optJSONObject("nav")?.let { nav ->
            val allowed = setOf("locked", "defaults", "user")
            if (nav.keys().asSequence().any { it !in allowed }) return false
            val required = setOf("Subscriptions", "Library")
            val knownTabs = setOf("Home", "Shorts", "Music", "Subscriptions", "Library", "Search", "Explore", "Downloads")
            for (key in allowed) {
                val array = nav.optJSONArray(key) ?: return false
                if (array.length() > knownTabs.size) return false
                val values = (0 until array.length()).map { array.getString(it) }
                if (values.size != values.toSet().size || values.any { it !in knownTabs } || !values.toSet().containsAll(required)) return false
            }
        }
        config.optJSONObject("maintenance")?.let { maintenance ->
            if (maintenance.keys().asSequence().any { it !in setOf("enabled", "message", "expiresAt") }) return false
            val enabled = maintenance.optBoolean("enabled", false)
            if (enabled && (maintenance.optLong("expiresAt", 0) <= System.currentTimeMillis() || maintenance.optString("message").length > 500)) return false
        }
        config.optJSONObject("featureFlags")?.let { flags ->
            if (flags.length() > 40) return false
            val iterator = flags.keys()
            while (iterator.hasNext()) {
                val key = iterator.next()
                if (!key.matches(Regex("^[a-zA-Z][a-zA-Z0-9_.-]{0,63}$")) || flags.get(key) !is Boolean) return false
            }
        }
        if (config.has("minSupportedVersionCode") && config.optInt("minSupportedVersionCode", -1) < 1) return false
        true
    }.getOrDefault(false)
}

internal object AdminBridgeRemoteConfigStore {
    private const val PREFS = "prime_tube_remote_config"
    fun version(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("version", 0)
    fun current(context: Context): JSONObject? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("config", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    fun pendingAck(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("pending_ack", null)
    fun markAcked(context: Context, commandId: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString("pending_ack", null) == commandId) prefs.edit().remove("pending_ack").putString("last_received_command", commandId).commit()
    }
    fun commit(context: Context, version: Long, commandId: String, config: JSONObject) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        check(prefs.edit().putString("last_known_good", prefs.getString("config", null)).putLong("last_known_good_version", prefs.getLong("version", 0)).commit())
        check(prefs.edit().putLong("version", version).putString("command_id", commandId).putString("config", config.toString()).putString("pending_ack", commandId).putString("pending_runtime_apply", commandId).putLong("received_at", System.currentTimeMillis()).commit())
    }
    /** Call only after a runtime consumer has applied the stored configuration successfully. */
    fun acknowledgeApplied(context: Context, commandId: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString("last_received_command", null) == commandId) prefs.edit().putString("pending_applied_ack", commandId).commit()
        val receivedCommand = prefs.getString("pending_applied_ack", null) ?: return prefs.getString("last_applied_command", null) == commandId
        if (receivedCommand != commandId) return false
        return runCatching {
            val fid = PrimeTubeFirebase.installationId(context)
            val body = JSONObject().put("commandId", commandId).put("deviceId", fid).put("status", "applied").put("appVersion", BuildConfig.VERSION_NAME)
            val (code, _) = AdminBridgeHttp.request(context, "android-remote-ack", "POST", body)
            if (code in 200..299) prefs.edit().remove("last_received_command").remove("pending_applied_ack").remove("pending_runtime_apply").putString("last_applied_command", commandId).commit() else false
        }.getOrDefault(false)
    }

    fun pendingAppliedAck(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("pending_applied_ack", null)
    fun pendingRuntimeApply(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("pending_runtime_apply", null)
    fun rollback(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val prior = prefs.getString("last_known_good", null)
        val editor = prefs.edit().putLong("version", prefs.getLong("last_known_good_version", 0)).remove("command_id").remove("last_received_command").remove("pending_applied_ack").remove("pending_runtime_apply")
        if (prior == null) editor.remove("config") else editor.putString("config", prior)
        return editor.commit()
    }
}
