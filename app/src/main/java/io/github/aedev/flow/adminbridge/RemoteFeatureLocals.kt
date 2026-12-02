package io.github.aedev.flow.adminbridge

import androidx.compose.runtime.staticCompositionLocalOf

/** Runtime feature gates exposed to app surfaces without coupling common code to Firebase. */
val LocalRemoteNewPlayerEnabled = staticCompositionLocalOf { true }
