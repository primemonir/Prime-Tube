package io.github.aedev.flow.adminbridge

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.installations.FirebaseInstallations
import com.google.android.gms.tasks.Tasks
import io.github.aedev.flow.BuildConfig

/** Optional, named Firebase app dedicated to the Prime Tube Admin bridge. */
object PrimeTubeFirebase {
    private const val TAG = "PrimeTubeFirebase"
    private const val APP_NAME = "prime-tube-admin-bridge"

    @Volatile private var initialized = false

    @Synchronized
    fun initialize(context: Context): Boolean {
        if (!BuildConfig.PRIME_TUBE_ADMIN_BRIDGE_ENABLED || BuildConfig.DEBUG || BuildConfig.FLAVOR != "github" || BuildConfig.BUILD_TYPE != "release") return false
        if (initialized) return true
        val apiKey = BuildConfig.PRIME_TUBE_FIREBASE_API_KEY.trim()
        val appId = BuildConfig.PRIME_TUBE_FIREBASE_APP_ID.trim()
        val projectId = BuildConfig.PRIME_TUBE_FIREBASE_PROJECT_ID.trim()
        val senderId = BuildConfig.PRIME_TUBE_FIREBASE_SENDER_ID.trim()
        if (apiKey.isBlank() || appId.isBlank() || projectId.isBlank() || senderId.isBlank()) {
            Log.i(TAG, "Admin bridge disabled: Firebase Android app configuration is incomplete")
            return false
        }
        return try {
            val options = FirebaseOptions.Builder()
                .setApiKey(apiKey)
                .setApplicationId(appId)
                .setProjectId(projectId)
                .setGcmSenderId(senderId)
                .build()
            val existing = FirebaseApp.getApps(context).firstOrNull { it.name == APP_NAME }
            val app = existing ?: FirebaseApp.initializeApp(context, options, APP_NAME)
            val defaultApp = FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                ?: FirebaseApp.initializeApp(context, options)
                ?: throw IllegalStateException("Default Firebase app could not be initialized for FCM delivery")
            require(defaultApp.options.applicationId == appId && app.options.applicationId == appId) { "Firebase app identity mismatch" }
            FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
            FirebaseAppCheck.getInstance(defaultApp).installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
            initialized = true
            true
        } catch (error: Exception) {
            Log.w(TAG, "Admin bridge Firebase initialization failed closed", error)
            false
        }
    }

    fun isConfigured(context: Context): Boolean =
        initialized && BuildConfig.PRIME_TUBE_ADMIN_BRIDGE_ENABLED && !BuildConfig.DEBUG && BuildConfig.FLAVOR == "github" && BuildConfig.BUILD_TYPE == "release" &&
            FirebaseApp.getApps(context).any { it.name == APP_NAME }

    fun hasAuthenticatedUser(context: Context): Boolean = runCatching {
        FirebaseAuth.getInstance(FirebaseApp.getInstance(APP_NAME)).currentUser != null
    }.getOrDefault(false)

    /**
     * UI-only maintenance bypass from Firebase custom claims; backend authorization remains
     * authoritative. Blocks on Tasks.await, so callers must be off the main thread. When the
     * bridge was never initialized (not configured for this build, or initialize() failed),
     * the last-known claim in prefs is left untouched for the gate to read. apply() updates
     * the in-memory prefs (and its change listeners) immediately; the disk write is async.
     */
    fun refreshMaintenanceAdminClaim(context: Context) {
        if (!initialized) return
        val prefs = context.getSharedPreferences("prime_tube_remote_runtime", Context.MODE_PRIVATE)
        runCatching {
            val user = FirebaseAuth.getInstance(FirebaseApp.getInstance(APP_NAME)).currentUser
            if (user == null) { prefs.edit().putBoolean("maintenance_admin", false).apply(); return }
            val result = Tasks.await(user.getIdToken(false))
            val claims = result.claims
            val allowed = claims["admin"] == true || claims["role"] == "admin" || claims["primeTubeAdmin"] == true
            prefs.edit().putBoolean("maintenance_admin", allowed).apply()
        }.onFailure { prefs.edit().putBoolean("maintenance_admin", false).apply() }
    }

    fun firebaseApp(context: Context): FirebaseApp = FirebaseApp.getInstance(APP_NAME)

    /** FCM's manifest service dispatches through the default Firebase app. */
    fun messagingApp(context: Context): FirebaseApp = FirebaseApp.getInstance()

    fun installationId(context: Context): String =
        Tasks.await(FirebaseInstallations.getInstance(firebaseApp(context)).id)

    fun authToken(context: Context): String {
        val user = FirebaseAuth.getInstance(firebaseApp(context)).currentUser
            ?: throw IllegalStateException("A Firebase-authenticated account is required")
        return Tasks.await(user.getIdToken(false)).token
            ?: throw IllegalStateException("Firebase ID token is unavailable")
    }

    fun appCheckToken(context: Context): String =
        Tasks.await(FirebaseAppCheck.getInstance(firebaseApp(context)).getAppCheckToken(false)).token
}
