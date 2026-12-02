package io.github.aedev.flow.adminbridge

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.ExistingWorkPolicy
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.aedev.flow.BuildConfig

/** Explicit user-initiated Google sign-in for the separate Admin bridge Firebase app. */
object PrimeTubeGoogleSignIn {
    suspend fun signIn(activity: Activity): FirebaseUser {
        check(PrimeTubeFirebase.isConfigured(activity)) { "Prime Tube Firebase is not configured for this build" }
        val auth = FirebaseAuth.getInstance(PrimeTubeFirebase.firebaseApp(activity))
        check(auth.currentUser == null) { "Disconnect the current Admin account before switching identities" }
        val webClientId = BuildConfig.PRIME_TUBE_GOOGLE_WEB_CLIENT_ID.trim()
        check(webClientId.isNotEmpty()) { "Google OAuth Web Client ID is not configured" }
        val googleOption = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(googleOption).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        val custom = credential as? CustomCredential ?: error("Google credential was not returned")
        check(custom.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "Unexpected credential type" }
        val googleId = GoogleIdTokenCredential.createFrom(custom.data)
        val firebaseCredential = GoogleAuthProvider.getCredential(googleId.idToken, null)
        val user = withContext(Dispatchers.IO) { Tasks.await(auth.signInWithCredential(firebaseCredential)).user }
            ?: error("Firebase did not return a signed-in user")
        PrimeTubeFirebase.refreshMaintenanceAdminClaim(activity)
        val otaCheck = OneTimeWorkRequestBuilder<AdminBridgeOtaCheckWorker>().build()
        WorkManager.getInstance(activity).enqueueUniqueWork("prime_tube_admin_ota_check", ExistingWorkPolicy.KEEP, otaCheck)
        if (AdminBridgePushConsent.isGranted(activity) || AdminBridgePushConsent.revokePending(activity)) AdminBridgePushConsent.enqueueSync(activity)
        AdminBridgeConsent.enqueuePendingRevocation(activity)
        return user
    }

    suspend fun signOut(context: Context) {
        // Revoke server-side grants while the Firebase identity is still available.
        if (AdminBridgePushConsent.isGranted(context) || AdminBridgePushConsent.revokePending(context)) {
            val fid = withContext(Dispatchers.IO) { PrimeTubeFirebase.installationId(context) }
            val epochs = buildList {
                if (AdminBridgePushConsent.revokePending(context)) add(AdminBridgePushConsent.revokeEpoch(context))
                if (AdminBridgePushConsent.isGranted(context)) add(AdminBridgePushConsent.consentEpoch(context))
            }.distinct()
            for (epoch in epochs) {
                val revoke = org.json.JSONObject().put("deviceId", fid).put("pushConsent", false)
                    .put("pushPermission", "denied").put("pushConsentEpoch", epoch)
                val (code, _) = withContext(Dispatchers.IO) { AdminBridgeHttp.request(context, "android-push-token", "POST", revoke) }
                check(code in 200..299) { "Push permission could not be revoked online. Keep this account connected and retry." }
                AdminBridgePushConsent.markRevoked(context, epoch)
            }
        }
        if (AdminBridgeConsent.isGranted(context)) AdminBridgeConsent.setGranted(context, false)
        if (AdminBridgeConsent.revokePending(context)) {
            val fid = withContext(Dispatchers.IO) { PrimeTubeFirebase.installationId(context) }
            val body = org.json.JSONObject().put("platform", "android").put("appVersion", BuildConfig.VERSION_NAME)
                .put("deviceId", fid).put("eventId", AdminBridgeConsent.revokeEventId(context))
                .put("eventType", "consent_revoked").put("consent", false).put("consentEpoch", AdminBridgeConsent.revokeEpoch(context))
                .put("pushPermission", "unknown")
            val (code, _) = withContext(Dispatchers.IO) { AdminBridgeHttp.request(context, "android-ingest", "POST", body) }
            check(code in 200..299) { "Diagnostics consent could not be revoked online. Keep this account connected and retry." }
            AdminBridgeConsent.markRevoked(context)
        }
        FirebaseAuth.getInstance(PrimeTubeFirebase.firebaseApp(context)).signOut()
        PrimeTubeFirebase.refreshMaintenanceAdminClaim(context)
    }
}
