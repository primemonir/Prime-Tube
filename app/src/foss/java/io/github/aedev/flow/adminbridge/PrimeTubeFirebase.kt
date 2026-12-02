package io.github.aedev.flow.adminbridge

import android.content.Context

/** FOSS flavor intentionally has no Firebase or proprietary Admin bridge runtime. */
object PrimeTubeFirebase {
    fun initialize(context: Context): Boolean = false
    fun hasAuthenticatedUser(context: Context): Boolean = false
    fun refreshMaintenanceAdminClaim(context: Context) = Unit
}
