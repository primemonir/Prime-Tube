package io.github.aedev.flow.ui.components.shared

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dynamic rubber-like loader: an elastic blob in the brand green that squashes,
 * stretches and wobbles as it spins — no logo image. [progress] 0..1 grows the
 * blob (pull-to-refresh); 1 is the full looping loader.
 */
@Composable
private fun RubberBlob(
    modifier: Modifier,
    progress: () -> Float,
    spinning: Boolean,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val transition = rememberInfiniteTransition(label = "rubberLoader")
    val phase =
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
            label = "phase",
        )
    Canvas(modifier = modifier) {
        val p = progress().coerceIn(0f, 1f)
        if (p <= 0.01f) return@Canvas
        val t = if (spinning) phase.value else p * (2 * PI).toFloat()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val base = size.minDimension / 2f * 0.78f * (0.35f + 0.65f * p)
        val squash = 1f + 0.22f * sin(t * 2f)
        val stretch = 1f - 0.22f * sin(t * 2f)
        val path = Path()
        val points = 48
        for (i in 0..points) {
            val angle = (i.toFloat() / points) * 2f * PI.toFloat()
            val wobble =
                1f + 0.13f * sin(angle * 3f - t * 3f) + 0.07f * sin(angle * 5f + t * 2f)
            val r = base * wobble
            val x = cx + cos(angle) * r * squash
            val y = cy + sin(angle) * r * stretch
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path = path, color = primary)
        val hx = cx + cos(t) * base * 0.42f
        val hy = cy + sin(t) * base * 0.42f
        drawCircle(
            color = onPrimary.copy(alpha = 0.9f * p),
            radius = base * 0.16f,
            center = Offset(hx, hy),
        )
    }
}

/** The looping Prime Tube loader: a dynamic rubber blob in the brand green. */
@Composable
fun PrimeLoaderMark(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    RubberBlob(
        modifier = modifier.size(size),
        progress = { 1f },
        spinning = true,
    )
}

/**
 * Pull-to-refresh indicator: the rubber blob grows and wobbles as you pull,
 * then loops elastically while refreshing inside a floating disc.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrimeRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier =
            modifier
                .size(56.dp)
                .graphicsLayer {
                    val fraction = state.distanceFraction
                    translationY = fraction * size.height * 1.2f - size.height
                    val grow = (fraction * 1.25f).coerceIn(0f, 1f)
                    scaleX = grow
                    scaleY = grow
                    alpha = grow
                }.shadow(8.dp, CircleShape)
                .background(scheme.surfaceContainerHigh, CircleShape)
                .border(0.6.dp, scheme.outlineVariant, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (isRefreshing) {
            PrimeLoaderMark(size = 48.dp)
        } else {
            RubberBlob(
                modifier = Modifier.size(48.dp),
                progress = { state.distanceFraction },
                spinning = false,
            )
        }
    }
}
