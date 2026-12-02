package io.github.aedev.flow.adminbridge

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.aedev.flow.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Minimal, consent-gated device presence transport. It never uploads watch/search/crash history. */
class AdminBridgeHeartbeatWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!PrimeTubeFirebase.isConfigured(applicationContext)) return Result.success()
        if (!AdminBridgeConsent.isGranted(applicationContext) && !AdminBridgeConsent.revokePending(applicationContext)) return Result.success()
        return try {
            val fid = PrimeTubeFirebase.installationId(applicationContext)
            if (!AdminBridgePolicy.isValidInstallationId(fid)) return Result.failure()
            val uid = com.google.firebase.auth.FirebaseAuth.getInstance(PrimeTubeFirebase.firebaseApp(applicationContext)).currentUser?.uid
                ?: return Result.retry()
            val identity = "$uid:$fid"
            if (AdminBridgeConsent.revokePending(applicationContext)) {
                val response = postEvent(fid, "consent_revoked", consent = false, eventId = AdminBridgeConsent.revokeEventId(applicationContext), consentEpoch = AdminBridgeConsent.revokeEpoch(applicationContext))
                if (response in 200..299) {
                    AdminBridgeConsent.markRevoked(applicationContext)
                    return Result.success()
                }
                return if (response == 400) Result.failure() else Result.retry()
            }
            if (!AdminBridgeConsent.isGranted(applicationContext)) return Result.success()
            val eventType = if (AdminBridgeConsent.registeredIdentity(applicationContext) == identity) "heartbeat" else "device_register"
            val response = postEvent(fid, eventType, consent = true, consentEpoch = AdminBridgeConsent.consentEpoch(applicationContext))
            when (response) {
                in 200..299 -> { AdminBridgeConsent.markRegistered(applicationContext, identity); Result.success() }
                400 -> Result.failure()
                else -> Result.retry()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun postEvent(fid: String, eventType: String, consent: Boolean, eventId: String? = null, consentEpoch: String?): Int {
        val body = JSONObject().apply {
            put("platform", "android")
            put("appVersion", BuildConfig.VERSION_NAME)
            put("deviceId", fid)
            put("eventId", eventId ?: AdminBridgePolicy.newEventId())
            put("eventType", eventType)
            put("consent", consent)
            put("consentEpoch", consentEpoch ?: throw IllegalStateException("Consent epoch is unavailable"))
            put("pushPermission", "unknown")
        }.toString().toByteArray(Charsets.UTF_8)
        require(AdminBridgePolicy.isAllowedApiBaseUrl(BuildConfig.PRIME_TUBE_ADMIN_API_BASE_URL)) { "Admin API host is not allowlisted" }
        val endpoint = URL(BuildConfig.PRIME_TUBE_ADMIN_API_BASE_URL.trimEnd('/') + "/.netlify/functions/android-ingest")
        val connection = endpoint.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer ${PrimeTubeFirebase.authToken(applicationContext)}")
            connection.setRequestProperty("X-Firebase-AppCheck", PrimeTubeFirebase.appCheckToken(applicationContext))
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            connection.doOutput = true
            connection.outputStream.use { it.write(body) }
            return connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

}
