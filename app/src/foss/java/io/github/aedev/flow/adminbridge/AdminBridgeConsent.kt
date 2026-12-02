package io.github.aedev.flow.adminbridge

import android.content.Context

/** FOSS flavor intentionally exposes no remote diagnostics or background Admin bridge. */
object AdminBridgeConsent {
    fun isGranted(context: Context): Boolean = false
    fun canEnable(context: Context): Boolean = false
    fun setGranted(context: Context, granted: Boolean): Boolean = false
}
