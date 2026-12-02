package io.github.aedev.flow.adminbridge

import android.app.Activity
import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.aedev.flow.updater.AppUpdateInstaller
import kotlinx.coroutines.flow.first

/** Flavor boundary: main UI never depends directly on Firebase SDK types. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface UpdateInstallerEntryPoint { fun installer(): AppUpdateInstaller }

object AdminBridgeAccountBridge {
    fun isConnected(context: Context): Boolean = PrimeTubeFirebase.hasAuthenticatedUser(context)
    suspend fun signIn(activity: Activity): Boolean = PrimeTubeGoogleSignIn.signIn(activity).uid.isNotBlank()
    suspend fun signOut(context: Context) = PrimeTubeGoogleSignIn.signOut(context)

    suspend fun checkForOta(context: Context): Boolean {
        val request = OneTimeWorkRequestBuilder<AdminBridgeOtaCheckWorker>().build()
        val work = WorkManager.getInstance(context)
        work.enqueueUniqueWork("prime_tube_admin_ota_check", ExistingWorkPolicy.REPLACE, request)
        val info = work.getWorkInfoByIdFlow(request.id).first { it?.state?.isFinished == true }
        return info?.state == androidx.work.WorkInfo.State.SUCCEEDED && AdminBridgeOtaStore.pending(context) != null
    }

    fun downloadPendingOta(context: Context): Boolean = runCatching {
        EntryPointAccessors.fromApplication(context.applicationContext, UpdateInstallerEntryPoint::class.java)
            .installer().downloadPendingAdminOta()
    }.getOrDefault(false)

}
