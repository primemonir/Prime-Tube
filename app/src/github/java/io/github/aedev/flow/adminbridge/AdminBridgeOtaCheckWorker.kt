package io.github.aedev.flow.adminbridge

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.aedev.flow.BuildConfig
import org.json.JSONObject
import java.net.URI

/** Checks a staged Admin OTA release. It never downloads or installs without a user action. */
class AdminBridgeOtaCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!PrimeTubeFirebase.isConfigured(applicationContext) || !PrimeTubeFirebase.hasAuthenticatedUser(applicationContext)) return Result.success()
        return try {
            val (code, payload) = AdminBridgeHttp.request(applicationContext, "android-ota-check", query = mapOf("currentVersion" to BuildConfig.VERSION_NAME))
            if (code !in 200..299) return if (code in 400..499) Result.failure() else Result.retry()
            if (payload?.optBoolean("updateAvailable") != true) {
                AdminBridgeOtaStore.clear(applicationContext)
                return Result.success()
            }
            val version = payload.optString("versionName")
            val packageId = payload.optString("packageId")
            val url = payload.optString("downloadUrl")
            val sha = payload.optString("sha256")
            val cert = payload.optString("signingCertificateSha256")
            if (!version.matches(Regex("^[0-9A-Za-z._-]{1,48}$")) || packageId != "app.primetube" ||
                !sha.matches(Regex("^[a-fA-F0-9]{64}$")) || !cert.matches(Regex("^[a-fA-F0-9]{64}$")) || !AdminBridgeOtaStore.isTrustedDownloadUrl(url)) return Result.failure()
            AdminBridgeOtaStore.save(applicationContext, JSONObject().put("versionName", version).put("downloadUrl", url).put("sha256", sha).put("signingCertificateSha256", cert).put("forceUpdate", payload.optBoolean("forceUpdate")))
            Result.success()
        } catch (_: Exception) { Result.retry() }
    }
}

object AdminBridgeOtaStore {
    private const val PREFS = "prime_tube_admin_ota"
    fun isTrustedDownloadUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme == "https" && uri.userInfo == null && uri.port in listOf(-1, 443) &&
            uri.host in setOf("github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")
    }.getOrDefault(false)
    fun save(context: Context, value: JSONObject) { check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("pending", value.toString()).commit()) }
    fun clear(context: Context) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("pending").commit() }
    fun pending(context: Context): JSONObject? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("pending", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
}
