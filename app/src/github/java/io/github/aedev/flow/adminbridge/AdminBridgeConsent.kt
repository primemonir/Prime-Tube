package io.github.aedev.flow.adminbridge

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** Explicit, revocable diagnostics consent. No worker is scheduled by default. */
object AdminBridgeConsent {
    private const val PREFS = "prime_tube_admin_bridge"
    private const val CONSENT = "diagnostics_consent"
    private const val REVOKE_PENDING = "consent_revoke_pending"
    private const val CONSENT_EPOCH = "consent_epoch"
    private const val CONSENT_EPOCH_COUNTER = "consent_epoch_counter"
    private const val REVOKE_EPOCH = "revoke_epoch"
    private const val UNIQUE_PERIODIC = "prime_tube_admin_heartbeat"
    private const val UNIQUE_REVOKE = "prime_tube_admin_consent_revoke"

    fun isGranted(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(CONSENT, false)

    fun canEnable(context: Context): Boolean =
        PrimeTubeFirebase.isConfigured(context) && PrimeTubeFirebase.hasAuthenticatedUser(context)

    fun setGranted(context: Context, granted: Boolean): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (granted && !canEnable(context)) return false
        if (granted) {
            val currentEpoch = maxOf(prefs.getLong(CONSENT_EPOCH_COUNTER, 0L), prefs.getString(CONSENT_EPOCH, null)?.toLongOrNull() ?: 0L)
            val pendingRevocation = prefs.getBoolean(REVOKE_PENDING, false)
            val editor = prefs.edit().putBoolean(CONSENT, true)
            if (currentEpoch == 0L || pendingRevocation) {
                val nextEpoch = maxOf(currentEpoch + 1L, System.currentTimeMillis())
                editor.putLong(CONSENT_EPOCH_COUNTER, nextEpoch).putString(CONSENT_EPOCH, nextEpoch.toString().padStart(20, '0'))
            }
            editor.apply()
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val periodic = PeriodicWorkRequestBuilder<AdminBridgeHeartbeatWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, periodic)
            val immediate = OneTimeWorkRequestBuilder<AdminBridgeHeartbeatWorker>().setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniqueWork("${UNIQUE_PERIODIC}_initial", ExistingWorkPolicy.KEEP, immediate)
            val configPoll = PeriodicWorkRequestBuilder<AdminBridgeRemoteConfigWorker>(15, TimeUnit.MINUTES).setConstraints(constraints).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("prime_tube_remote_config_poll", ExistingPeriodicWorkPolicy.UPDATE, configPoll)
            return true
        }

        val wasRegistered = prefs.getString("registered_identity", null) != null
        val wasGranted = prefs.getBoolean(CONSENT, false)
        val alreadyPending = prefs.getBoolean(REVOKE_PENDING, false)
        val needsRevocation = wasRegistered || wasGranted || alreadyPending
        val editor = prefs.edit().putBoolean(CONSENT, false).putBoolean(REVOKE_PENDING, needsRevocation)
        if (needsRevocation && !alreadyPending) editor.putString(REVOKE_EPOCH, prefs.getString(CONSENT_EPOCH, null))
        editor.apply()
        if (needsRevocation && prefs.getString("revoke_event_id", null).isNullOrBlank()) {
            prefs.edit().putString("revoke_event_id", AdminBridgePolicy.newEventId()).commit()
        }
        if (needsRevocation) {
            val eventId = prefs.getString("revoke_event_id", null) ?: return false
            val epoch = prefs.getString(REVOKE_EPOCH, null) ?: "0"
            ConsentRevocationQueue.enqueue(context, "diagnostics", epoch, eventId)
        }
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC)
        WorkManager.getInstance(context).cancelUniqueWork("${UNIQUE_PERIODIC}_initial")
        WorkManager.getInstance(context).cancelUniqueWork("prime_tube_remote_config_poll")
        if (needsRevocation && PrimeTubeFirebase.isConfigured(context)) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val revoke = OneTimeWorkRequestBuilder<AdminBridgeHeartbeatWorker>().setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_REVOKE, ExistingWorkPolicy.REPLACE, revoke)
        }
        return true
    }


    internal fun enqueuePendingRevocation(context: Context) {
        if (!revokePending(context)) return
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = OneTimeWorkRequestBuilder<AdminBridgeHeartbeatWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_REVOKE, ExistingWorkPolicy.KEEP, request)
    }

    internal fun revokePending(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(REVOKE_PENDING, false)
    internal fun revokeEventId(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("revoke_event_id", null)
    internal fun consentEpoch(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CONSENT_EPOCH, null)
    internal fun revokeEpoch(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(REVOKE_EPOCH, null)
    internal fun markRevoked(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString("revoke_event_id", null)?.let { ConsentRevocationQueue.acknowledge(context, "diagnostics", it) }
        val editor = prefs.edit()
            .remove(REVOKE_PENDING).remove("registered_identity").remove("revoke_event_id").remove(REVOKE_EPOCH)
        if (!prefs.getBoolean(CONSENT, false)) editor.remove(CONSENT_EPOCH)
        editor.apply()
    }
    internal fun registeredIdentity(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("registered_identity", null)
    internal fun markRegistered(context: Context, identity: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("registered_identity", identity).apply()
    }
}
