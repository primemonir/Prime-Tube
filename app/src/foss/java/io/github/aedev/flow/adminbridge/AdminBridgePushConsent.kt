package io.github.aedev.flow.adminbridge

import android.content.Context

/** FOSS builds do not bundle Firebase Cloud Messaging. */
object AdminBridgePushConsent {
    fun isGranted(context: Context): Boolean = false
    fun setGranted(context: Context, granted: Boolean) = Unit
    fun hasRuntimePermission(context: Context): Boolean = false
}
