package io.github.aedev.flow.adminbridge

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.ExistingWorkPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.WorkManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.MainActivity
import io.github.aedev.flow.R
import org.json.JSONObject

/** FCM integration is separately opt-in; diagnostics consent does not imply push consent. */
object AdminBridgePushConsent {
    private const val PREFS = "prime_tube_push_bridge"
    fun isGranted(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("push_opt_in", false)
    fun setGranted(context: Context, granted: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        var shouldQueue = false
        if (granted) {
            val prior = prefs.getLong("push_consent_epoch", 0L)
            editor.putLong("push_consent_epoch", maxOf(prior + 1L, System.currentTimeMillis())).putBoolean("push_opt_in", true)
        } else {
            shouldQueue = prefs.getBoolean("push_opt_in", false) || prefs.getBoolean("push_revoke_pending", false) || prefs.getString("last_token_hash", null) != null
            editor.putBoolean("push_opt_in", false).putBoolean("push_revoke_pending", shouldQueue)
            if (shouldQueue && !prefs.getBoolean("push_revoke_pending", false)) editor.putLong("push_revoke_epoch", prefs.getLong("push_consent_epoch", 0L))
        }
        editor.commit()
        if (shouldQueue) {
            val eventId = prefs.getString("push_revoke_event_id", null) ?: AdminBridgePolicy.newEventId()
            prefs.edit().putString("push_revoke_event_id", eventId).commit()
            ConsentRevocationQueue.enqueue(context, "push", prefs.getLong("push_revoke_epoch", 0L).toString(), eventId)
        }
        if (granted || shouldQueue) enqueueSync(context)
    }
    internal fun revokePending(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("push_revoke_pending", false)
    internal fun revokeEpoch(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("push_revoke_epoch", 0L)
    internal fun consentEpoch(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("push_consent_epoch", 0L)
    internal fun markRevoked(context: Context, epoch: Long) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString("push_revoke_event_id", null)?.let { ConsentRevocationQueue.acknowledge(context, "push", it) }
        val editor = prefs.edit()
        if (prefs.getLong("push_revoke_epoch", -1L) == epoch) editor.putBoolean("push_revoke_pending", false).remove("push_revoke_epoch").remove("push_revoke_event_id")
        if (prefs.getBoolean("push_opt_in", false) && prefs.getLong("push_consent_epoch", 0L) > epoch) {
            editor.apply()
            enqueueSync(context)
            return
        }
        if (prefs.getLong("push_consent_epoch", 0L) == epoch) editor.putBoolean("push_opt_in", false).remove("last_token_hash")
        editor.apply()
    }
    internal fun enqueueSync(context: Context) {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = OneTimeWorkRequestBuilder<AdminBridgePushTokenWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(context).enqueueUniqueWork("prime_tube_push_token_sync", ExistingWorkPolicy.REPLACE, request)
    }
    fun hasRuntimePermission(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
}

class AdminBridgePushTokenWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (AdminBridgePushTokenSync.sync(applicationContext)) {
        true -> Result.success()
        false -> when {
            !PrimeTubeFirebase.isConfigured(applicationContext) || !PrimeTubeFirebase.hasAuthenticatedUser(applicationContext) -> Result.failure()
            !AdminBridgePushConsent.revokePending(applicationContext) && (!AdminBridgePushConsent.isGranted(applicationContext) || !AdminBridgePushConsent.hasRuntimePermission(applicationContext)) -> Result.failure()
            else -> Result.retry()
        }
    }
}

object AdminBridgePushTokenSync {
    fun sync(context: Context, token: String? = null): Boolean {
        if (!PrimeTubeFirebase.isConfigured(context) || !PrimeTubeFirebase.hasAuthenticatedUser(context)) return false
        return runCatching {
            val fid = PrimeTubeFirebase.installationId(context)
            if (!AdminBridgePolicy.isValidInstallationId(fid)) return false
            if (AdminBridgePushConsent.revokePending(context)) {
                val epoch = AdminBridgePushConsent.revokeEpoch(context)
                val revoke = JSONObject().put("deviceId", fid).put("pushConsent", false).put("pushPermission", "denied").put("pushConsentEpoch", epoch)
                val (code, _) = AdminBridgeHttp.request(context, "android-push-token", "POST", revoke)
                if (code in 200..299) AdminBridgePushConsent.markRevoked(context, epoch)
                return code in 200..299
            }
            if (!AdminBridgePushConsent.isGranted(context) || !AdminBridgePushConsent.hasRuntimePermission(context)) return false
            val fcm = token ?: com.google.android.gms.tasks.Tasks.await(com.google.firebase.messaging.FirebaseMessaging.getInstance(PrimeTubeFirebase.messagingApp(context)).token)
            val body = JSONObject().put("deviceId", fid).put("fcmToken", fcm).put("pushPermission", "granted").put("pushConsent", true).put("pushConsentEpoch", AdminBridgePushConsent.consentEpoch(context)).put("appVersion", BuildConfig.VERSION_NAME)
            val (code, _) = AdminBridgeHttp.request(context, "android-push-token", "POST", body)
            code in 200..299
        }.getOrDefault(false)
    }
}

class PrimeTubeFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (AdminBridgePushConsent.isGranted(this)) AdminBridgePushConsent.enqueueSync(this)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val campaignId = message.data["campaignId"] ?: return
        if (!AdminBridgePushConsent.isGranted(this) || !AdminBridgePushConsent.hasRuntimePermission(this)) return
        val title = message.data["title"]?.take(80) ?: getString(R.string.app_launcher_name)
        val bodyText = message.data["body"]?.take(500).orEmpty()
        if (bodyText.isBlank()) return
        runCatching {
            val manager = getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.app_launcher_name), NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(this, campaignId.hashCode(), Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification_logo).setContentTitle(title).setContentText(bodyText).setStyle(NotificationCompat.BigTextStyle().bigText(bodyText)).setContentIntent(open).setAutoCancel(true).build()
            NotificationManagerCompat.from(this).notify(campaignId.hashCode(), notification)
            val fid = PrimeTubeFirebase.installationId(this)
            val body = JSONObject().put("campaignId", campaignId).put("deviceId", fid).put("status", "delivered")
            AdminBridgeHttp.request(this, "android-notification-ack", "POST", body)
        }
    }

    companion object { private const val CHANNEL = "prime_tube_admin_push" }
}
