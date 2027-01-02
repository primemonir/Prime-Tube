package io.github.aedev.flow.updater

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import android.provider.Settings
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.update.AppRelease
import io.github.aedev.flow.data.update.UpdateDownload
import io.github.aedev.flow.data.update.UpdateFailure
import io.github.aedev.flow.data.update.ReleaseApk
import io.github.aedev.flow.adminbridge.AdminBridgeOtaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val WORK_NAME = "app_update_download"
private const val INSTALL_REQUEST = 7301

/**
 * Downloads a release in the background and installs it through a platform installer session.
 * Android still asks the user to confirm, and refuses any APK not signed with Flow's key.
 */
@Singleton
class AppUpdateInstaller
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val _installFailed = MutableStateFlow(false)

        /** True once the installer reported a failure, until the next install attempt. */
        val installFailed: StateFlow<Boolean> = _installFailed.asStateFlow()

        val isAvailable: Boolean = true

        init {
            val prefs = context.getSharedPreferences("prime_tube_ota_install", Context.MODE_PRIVATE)
            val restored = runCatching { OtaInstallLifecycle.State.valueOf(prefs.getString("state", "IDLE")!!) }.getOrDefault(OtaInstallLifecycle.State.IDLE)
            val recovered = OtaInstallLifecycle.transition(restored, OtaInstallLifecycle.Event.PROCESS_DEATH)
            if (recovered != restored) {
                if (restored == OtaInstallLifecycle.State.SESSION_CREATED) {
                    prefs.getInt("session_id", -1).takeIf { it >= 0 }?.let { runCatching { context.packageManager.packageInstaller.abandonSession(it) } }
                }
                prefs.edit().putString("state", recovered.name).putLong("updated_at", System.currentTimeMillis()).commit()
            }
        }

        fun download(release: AppRelease, signingCertificateSha256: String? = null) {
            val apk = release.apk ?: return
            UpdateFiles.clean(context, keepVersion = release.version)
            val request =
                OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
                    .setInputData(
                        workDataOf(
                            UpdateDownloadWorker.KEY_URL to apk.url,
                            UpdateDownloadWorker.KEY_FALLBACK_URL to apk.fallbackUrl,
                            UpdateDownloadWorker.KEY_SHA256 to apk.sha256,
                            UpdateDownloadWorker.KEY_SIZE_BYTES to apk.sizeBytes,
                            UpdateDownloadWorker.KEY_VERSION to release.version,
                            UpdateDownloadWorker.KEY_SIGNING_CERT_SHA256 to signingCertificateSha256,
                        ),
                    ).addTag(tagFor(release.version))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        /** Starts an Admin-published OTA only after the UI explicitly asks for the pending update. */
        fun downloadPendingAdminOta(): Boolean {
            val manifest = AdminBridgeOtaStore.pending(context) ?: return false
            val version = manifest.optString("versionName")
            val url = manifest.optString("downloadUrl")
            val sha = manifest.optString("sha256")
            val cert = manifest.optString("signingCertificateSha256")
            if (version.isBlank() || url.isBlank() || sha.isBlank() || cert.isBlank()) return false
            val release = AppRelease(
                version = version,
                tag = "admin-$version",
                notes = "Prime Tube Admin release",
                publishedAt = null,
                pageUrl = url,
                apk = ReleaseApk(name = "prime-tube-$version.apk", url = url, sizeBytes = 0L, sha256 = sha),
            )
            download(release, cert)
            return true
        }

        fun cancel() {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }

        fun state(version: String): Flow<UpdateDownload> =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(WORK_NAME).map { infos ->
                val installPrefs = context.getSharedPreferences("prime_tube_ota_install", Context.MODE_PRIVATE)
                val installState = runCatching { OtaInstallLifecycle.State.valueOf(installPrefs.getString("state", "IDLE")!!) }.getOrDefault(OtaInstallLifecycle.State.IDLE)
                if (installPrefs.getString("version", null) == version && installState in setOf(OtaInstallLifecycle.State.SESSION_CREATED, OtaInstallLifecycle.State.SUBMITTED, OtaInstallLifecycle.State.WAITING_FOR_USER) && System.currentTimeMillis() - installPrefs.getLong("started_at", System.currentTimeMillis()) > TimeUnit.HOURS.toMillis(24)) recordInstallerResult(OtaInstallLifecycle.Event.TIMEOUT)
                val info = infos.lastOrNull { tagFor(version) in it.tags }
                val ready = UpdateFiles.apkFile(context, version).exists()
                when (info?.state) {
                    WorkInfo.State.RUNNING -> {
                        if (info.progress.getString(UpdateDownloadWorker.KEY_PHASE) == UpdateDownloadWorker.PHASE_VERIFY) {
                            UpdateDownload.Verifying
                        } else {
                            UpdateDownload.Running(info.progress.getFloat(UpdateDownloadWorker.KEY_PROGRESS, -1f).takeIf { it >= 0f })
                        }
                    }

                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                        UpdateDownload.Running(null)
                    }

                    WorkInfo.State.FAILED -> {
                        val reason = info.outputData.getString(UpdateDownloadWorker.KEY_FAILURE)
                        UpdateDownload.Failed(UpdateFailure.entries.firstOrNull { it.name == reason } ?: UpdateFailure.NETWORK)
                    }

                    else -> {
                        if (ready) UpdateDownload.Ready else UpdateDownload.Idle
                    }
                }
            }

        fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

        fun installPermissionIntent(): Intent =
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

        /** Hands the verified APK to the system installer; false when there is no file to install. */
        suspend fun install(version: String): Boolean =
            withContext(Dispatchers.IO) {
                val apk = UpdateFiles.apkFile(context, version)
                if (!apk.exists()) return@withContext false
                _installFailed.value = false
                val installer = context.packageManager.packageInstaller
                val params =
                    PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                        setAppPackageName(context.packageName)
                        setSize(apk.length())
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                        }
                    }
                val sessionId = installer.createSession(params)
                recordInstallState(version, OtaInstallLifecycle.State.SESSION_CREATED, sessionId)
                installer.openSession(sessionId).use { session ->
                    session.openWrite(apk.name, 0, apk.length()).use { output ->
                        apk.inputStream().use { it.copyTo(output) }
                        session.fsync(output)
                    }
                    val callback =
                        PendingIntent.getBroadcast(
                            context,
                            INSTALL_REQUEST,
                            Intent(context, UpdateInstallReceiver::class.java),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                        )
                    session.commit(callback.intentSender)
                }
                recordInstallState(version, OtaInstallLifecycle.State.SUBMITTED, sessionId)
                true
            }

        /** Forgets downloads for anything but [keepVersion], e.g. once an update has been installed. */
        fun clean(keepVersion: String?) = UpdateFiles.clean(context, keepVersion)

        internal fun recordInstallerResult(event: OtaInstallLifecycle.Event) {
            val prefs = context.getSharedPreferences("prime_tube_ota_install", Context.MODE_PRIVATE)
            val version = prefs.getString("version", null) ?: return
            val current = runCatching { OtaInstallLifecycle.State.valueOf(prefs.getString("state", "IDLE")!!) }.getOrDefault(OtaInstallLifecycle.State.IDLE)
            val next = OtaInstallLifecycle.transition(current, event)
            prefs.edit().putString("state", next.name).putLong("updated_at", System.currentTimeMillis()).commit()
            if (next == OtaInstallLifecycle.State.REJECTED || next == OtaInstallLifecycle.State.CANCELLED || next == OtaInstallLifecycle.State.TIMED_OUT) _installFailed.value = true
        }

        private fun recordInstallState(version: String, state: OtaInstallLifecycle.State, sessionId: Int) {
            context.getSharedPreferences("prime_tube_ota_install", Context.MODE_PRIVATE).edit()
                .putString("version", version).putString("state", state.name).putInt("session_id", sessionId)
                .putLong("started_at", System.currentTimeMillis()).putLong("updated_at", System.currentTimeMillis()).commit()
        }

        internal fun reportInstallFailure() {
            _installFailed.value = true
            recordInstallerResult(OtaInstallLifecycle.Event.REJECT)
        }

        private fun tagFor(version: String) = "app-update-$version"
    }
