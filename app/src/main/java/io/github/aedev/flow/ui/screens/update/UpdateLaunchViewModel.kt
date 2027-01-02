package io.github.aedev.flow.ui.screens.update

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.data.update.AppGate
import io.github.aedev.flow.data.update.UpdateRepository
import io.github.aedev.flow.ui.startup.LaunchPrompts
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

private const val LOCK_RECHECK_MS = 60_000L

/**
 * Runs the launch gate + update check on every app entry (every
 * ON_START, boss order 2027-01-02: no cooldown). Calls that arrive
 * while a check is already running collapse into that one check.
 */
@HiltViewModel
class UpdateLaunchViewModel
    @Inject
    constructor(
        private val updates: UpdateRepository,
        private val prompts: LaunchPrompts,
    ) : ViewModel() {
        private var checkJob: Job? = null
        private val _openUpdate = MutableStateFlow(false)
        val openUpdate: StateFlow<Boolean> = _openUpdate.asStateFlow()
        val gate: StateFlow<AppGate?> = updates.gate

        fun check() {
            if (checkJob?.isActive == true) return
            if (BuildConfig.DEBUG || !BuildConfig.UPDATER_ENABLED) {
                prompts.updateCheckFinished(shownUpdate = false)
                return
            }
            checkJob = viewModelScope.launch {
                // Cached lock first (offline-safe, parsed off the main thread and seeded
                // into the gate flow), then ONE fresh fetch round for gate + release.
                // Still runs on every app entry with no cooldown (boss order).
                updates.cachedGate()
                val result = updates.checkForLaunch()
                if (result.gate?.locked == true) {
                    prompts.updateCheckFinished(shownUpdate = false)
                    recheckWhileLocked()
                    return@launch
                }
                prompts.updateCheckFinished(shownUpdate = result.release != null)
                if (result.release != null) _openUpdate.value = true
            }
        }

        /** While locked: recheck every minute and at until; unlock opens by itself. */
        private suspend fun recheckWhileLocked() {
            while (updates.gate.value?.locked == true) {
                val until = updates.gate.value?.lockUntilMs ?: 0L
                val toUntil = until - System.currentTimeMillis() + 1_000L
                delay(if (until > 0L && toUntil in 1..LOCK_RECHECK_MS) toUntil else LOCK_RECHECK_MS)
                // Same single round: gate recheck and, once unlocked, the announce-once
                // release come from the one fetch (no second fetchGate/release fetch).
                val result = updates.checkForLaunch()
                if (result.gate?.locked != true && result.release != null) {
                    _openUpdate.value = true
                }
            }
        }

        fun retryGate() {
            viewModelScope.launch { updates.fetchGate() }
        }

        fun seenAnnouncementId(): String = updates.seenAnnouncementId()

        fun markAnnouncementSeen(id: String) = updates.markAnnouncementSeen(id)

        fun consumeOpenUpdate() {
            _openUpdate.value = false
        }
    }

/**
 * Launch gate host: maintenance full-screen lock (back press cannot
 * leave it), announcement dialog, then the update page. The old
 * remote-config maintenance stays as a secondary fallback in
 * FlowApp; /api/app-updates is primary.
 */
@Composable
fun UpdateLaunchEffect(
    needsOnboarding: Boolean?,
    onOpenUpdate: () -> Unit,
    onLockChanged: (Boolean) -> Unit = {},
) {
    val activity = LocalContext.current as? ComponentActivity ?: return
    val viewModel: UpdateLaunchViewModel = hiltViewModel(activity)
    val openUpdate by viewModel.openUpdate.collectAsStateWithLifecycle()
    val gate by viewModel.gate.collectAsStateWithLifecycle()
    // Every entry into the app checks for an update: ON_START covers
    // cold start and returning from the background; the LaunchedEffect
    // covers onboarding finishing while already started. The
    // ViewModel collapses overlapping calls into one check.
    val onboardingDone = rememberUpdatedState(needsOnboarding == false)
    LifecycleEventEffect(Lifecycle.Event.ON_START, LocalLifecycleOwner.current) {
        if (onboardingDone.value) viewModel.check()
    }
    LaunchedEffect(needsOnboarding) { if (needsOnboarding == false) viewModel.check() }
    LaunchedEffect(openUpdate) {
        if (openUpdate) {
            viewModel.consumeOpenUpdate()
            onOpenUpdate()
        }
    }
    val locked = gate?.locked == true && needsOnboarding == false
    LaunchedEffect(locked) { onLockChanged(locked) }
    val lockedGate = gate?.takeIf { locked }
    if (lockedGate != null) {
        MaintenanceLock(gate = lockedGate, onRetry = { viewModel.retryGate() })
        return
    }
    val announcement = gate?.takeIf {
        it.announcementId.isNotEmpty() && needsOnboarding == false
    }
    if (announcement != null) {
        var dismissed by remember(announcement.announcementId) { mutableStateOf(false) }
        val seen = remember(announcement.announcementId) { viewModel.seenAnnouncementId() }
        if (!dismissed && seen != announcement.announcementId) {
            val uriHandler = LocalUriHandler.current
            AlertDialog(
                onDismissRequest = {
                    viewModel.markAnnouncementSeen(announcement.announcementId)
                    dismissed = true
                },
                title = {
                    Text(announcement.announcementTitle.ifBlank { "Prime Tube" })
                },
                text = { Text(announcement.announcementBody) },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.markAnnouncementSeen(announcement.announcementId)
                        dismissed = true
                    }) { Text("OK") }
                },
                dismissButton = announcement.announcementUrl?.let { url ->
                    {
                        TextButton(onClick = {
                            viewModel.markAnnouncementSeen(announcement.announcementId)
                            dismissed = true
                            runCatching { uriHandler.openUri(url) }
                        }) { Text("Open Link") }
                    }
                },
            )
        }
    }
}

@Composable
private fun MaintenanceLock(gate: AppGate, onRetry: () -> Unit) {
    // Back press must not leave the lock (boss order).
    BackHandler { }
    val uriHandler = LocalUriHandler.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { }
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = gate.lockTitle.ifBlank { "Maintenance" },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = gate.lockMessage.ifBlank {
                    "Prime Tube is temporarily unavailable. Please try again later."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (gate.lockUntilMs > 0L) {
                val whenText = remember(gate.lockUntilMs) {
                    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                        .withZone(ZoneId.systemDefault())
                        .format(Instant.ofEpochMilli(gate.lockUntilMs))
                }
                Text(
                    text = "আবার চালু হবে: $whenText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                gate.lockButtonUrl?.let { url ->
                    Button(onClick = { runCatching { uriHandler.openUri(url) } }) {
                        Text(gate.lockButtonLabel.ifBlank { "Open" })
                    }
                }
                Button(onClick = onRetry) { Text("আবার চেষ্টা করুন") }
            }
        }
    }
}
