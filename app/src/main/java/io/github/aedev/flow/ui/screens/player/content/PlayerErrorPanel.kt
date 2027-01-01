package io.github.aedev.flow.ui.screens.player.content

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.innertube.YouTubeAuth
import kotlinx.coroutines.delay
import io.github.aedev.flow.player.error.PlayerDiagnostics
import io.github.aedev.flow.utils.openInYouTube

private val ButtonPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)

/** [onResetSession] is null unless a fresh YouTube session may get past the error. */
@Composable
internal fun PlayerErrorPanel(
    errorHint: String?,
    videoId: String,
    context: Context,
    onRetryClick: () -> Unit,
    onResetSession: (() -> Unit)? = null,
) {
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!errorHint.isNullOrBlank()) {
                Text(
                    text = errorHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                )
            }
            if (onResetSession != null) {
                Button(
                    onClick = onResetSession,
                    colors = errorButtonColors(),
                    shape = MaterialTheme.shapes.small,
                    contentPadding = ButtonPadding,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PanelButtonContent(Icons.Rounded.RestartAlt, stringResource(R.string.diagnostics_reset_session), FontWeight.SemiBold)
                }
            }
            var showSignIn by remember { mutableStateOf(false) }
            var showGoogleSignIn by remember { mutableStateOf(false) }
            if (YouTubeAuth.isSignedIn) {
                OutlinedButton(
                    onClick = { YouTubeAuth.signOut(); onRetryClick() },
                    shape = MaterialTheme.shapes.small,
                    contentPadding = ButtonPadding,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PanelButtonContent(Icons.Rounded.RestartAlt, stringResource(R.string.youtube_sign_out))
                }
            } else {
                Button(
                    onClick = { showGoogleSignIn = true },
                    shape = MaterialTheme.shapes.small,
                    contentPadding = ButtonPadding,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PanelButtonContent(Icons.Rounded.OpenInBrowser, stringResource(R.string.youtube_sign_in_google), FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { showSignIn = true },
                    shape = MaterialTheme.shapes.small,
                    contentPadding = ButtonPadding,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PanelButtonContent(Icons.Rounded.Dialpad, stringResource(R.string.youtube_sign_in_code))
                }
            }
            if (showGoogleSignIn) {
                GoogleSignInDialog(
                    onDismiss = { showGoogleSignIn = false },
                    onSignedIn = { showGoogleSignIn = false; onRetryClick() },
                )
            }
            if (showSignIn) {
                YouTubeSignInDialog(
                    onDismiss = { showSignIn = false },
                    onSignedIn = { showSignIn = false; onRetryClick() },
                )
            }
            // Row 1: Retry + Copy Logs
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (onResetSession == null) {
                    Button(
                        onClick = onRetryClick,
                        colors = errorButtonColors(),
                        shape = MaterialTheme.shapes.small,
                        contentPadding = ButtonPadding,
                        modifier = Modifier.weight(1f),
                    ) {
                        PanelButtonContent(Icons.Rounded.Refresh, stringResource(R.string.retry), FontWeight.SemiBold)
                    }
                } else {
                    OutlinedButton(
                        onClick = onRetryClick,
                        shape = MaterialTheme.shapes.small,
                        contentPadding = ButtonPadding,
                        modifier = Modifier.weight(1f),
                    ) {
                        PanelButtonContent(Icons.Rounded.Refresh, stringResource(R.string.retry))
                    }
                }
                OutlinedButton(
                    onClick = {
                        val ok = PlayerDiagnostics.copyToClipboard(context)
                        Toast
                            .makeText(
                                context,
                                if (ok) context.getString(R.string.logs_copied) else context.getString(R.string.logs_copy_failed),
                                Toast.LENGTH_SHORT,
                            ).show()
                    },
                    shape = MaterialTheme.shapes.small,
                    contentPadding = ButtonPadding,
                    modifier = Modifier.weight(1f),
                ) {
                    PanelButtonContent(Icons.Rounded.ContentCopy, stringResource(R.string.copy_logs))
                }
            }
            // Row 2: Open in YouTube (full width)
            OutlinedButton(
                onClick = { openInYouTube(context, videoId) },
                shape = MaterialTheme.shapes.small,
                contentPadding = ButtonPadding,
                modifier = Modifier.fillMaxWidth(),
            ) {
                PanelButtonContent(Icons.Rounded.OpenInBrowser, stringResource(R.string.ui_open_in_youtube))
            }
        }
    }
}

@Composable
private fun errorButtonColors() =
    ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.error,
        contentColor = MaterialTheme.colorScheme.onError,
    )

@Composable
private fun RowScope.PanelButtonContent(
    icon: ImageVector,
    label: String,
    fontWeight: FontWeight? = null,
) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(ButtonDefaults.IconSize),
    )
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = fontWeight)
}

@Composable
private fun YouTubeSignInDialog(onDismiss: () -> Unit, onSignedIn: () -> Unit) {
    var userCode by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching {
            val code = YouTubeAuth.requestDeviceCode()
            userCode = code.userCode
            while (true) {
                delay(code.intervalSec * 1000L)
                try {
                    if (YouTubeAuth.pollOnce(code.deviceCode)) {
                        onSignedIn()
                        return@runCatching
                    }
                } catch (e: IllegalStateException) {
                    when (e.message) {
                        "authorization_pending", "slow_down" -> Unit
                        else -> throw e
                    }
                }
            }
        }.onFailure { failed = true }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.youtube_sign_in_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.youtube_sign_in_body), style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = userCode ?: "…",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(if (failed) R.string.youtube_sign_in_failed else R.string.youtube_sign_in_waiting),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}


/**
 * Direct Google sign-in: the real accounts.google.com page in a WebView, no
 * device code. On landing back on youtube.com the session cookie is captured
 * into app-private storage (same cookie-login basis InnerTube already had).
 * Google may still refuse embedded WebViews on some accounts/networks — the
 * device-code path stays as the fallback.
 */
@Composable
private fun GoogleSignInDialog(onDismiss: () -> Unit, onSignedIn: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.youtube_sign_in_google),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        CookieManager.getInstance().setAcceptCookie(true)
                        WebView(ctx).apply {
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString =
                                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (url != null && url.contains("youtube.com")) {
                                        val cookie = CookieManager.getInstance()
                                            .getCookie("https://www.youtube.com")
                                        if (!cookie.isNullOrEmpty() && YouTubeAuth.saveCookie(cookie)) {
                                            onSignedIn()
                                        }
                                    }
                                }
                            }
                            loadUrl(
                                "https://accounts.google.com/ServiceLogin?ltmpl=mobile&service=youtube" +
                                    "&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin" +
                                    "%3Faction_handle_signin%3Dtrue%26app%3Ddesktop%26next%3Dhttps%253A%252F%252Fwww.youtube.com%252F",
                            )
                        }
                    },
                )
            }
        }
    }
}
