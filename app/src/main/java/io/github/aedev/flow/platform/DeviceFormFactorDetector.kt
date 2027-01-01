package io.github.aedev.flow.platform

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/** Runtime device categories relevant to Flow's interface selection. */
enum class DeviceFormFactor {
    MOBILE,
    TV,
}

/**
 * Detects television devices without making touchscreen availability mandatory.
 *
 * Many low-cost Android TV boxes (for example Amlogic TX3 Mini on Android 8.1) report neither
 * leanback nor television UI mode, so they fell back to the phone interface where the remote could
 * not move focus through the player or the home grid. A large landscape screen with no touchscreen
 * is a TV box in practice; phones and tablets all report a touchscreen, so they stay mobile.
 */
object DeviceFormFactorDetector {
    fun detect(context: Context): DeviceFormFactor {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTelevisionMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val hasTouchscreen = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        val configuration = context.resources.configuration
        val largeLandscape =
            configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                configuration.screenWidthDp >= LARGE_LANDSCAPE_MIN_WIDTH_DP
        return if (isTelevisionMode || hasLeanback || (!hasTouchscreen && largeLandscape)) {
            DeviceFormFactor.TV
        } else {
            DeviceFormFactor.MOBILE
        }
    }

    private const val LARGE_LANDSCAPE_MIN_WIDTH_DP = 840
}
