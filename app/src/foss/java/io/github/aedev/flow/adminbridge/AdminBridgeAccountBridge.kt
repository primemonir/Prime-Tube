package io.github.aedev.flow.adminbridge

import android.app.Activity
import android.content.Context

/** FOSS builds deliberately do not include Google/Firebase sign-in. */
object AdminBridgeAccountBridge {
    fun isConnected(context: Context): Boolean = false
    suspend fun signIn(activity: Activity): Boolean = false
    suspend fun signOut(context: Context) = Unit
    suspend fun checkForOta(context: Context): Boolean = false
    fun downloadPendingOta(context: Context): Boolean = false
}
