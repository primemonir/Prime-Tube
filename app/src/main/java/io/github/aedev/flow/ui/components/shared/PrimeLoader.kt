package io.github.aedev.flow.ui.components.shared

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import io.github.aedev.flow.R
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The Prime logo mark. [outline] traces in as alpha, [fillAlpha] is the resting
 * opacity and [comet] is accepted for call-site compatibility.
 */
@Composable
private fun PrimeMark(
    modifier: Modifier,
    outline: () -> Float,
    fillAlpha: () -> Float,
    comet: () -> Float = { -1f },
) {
    Image(
        painter = painterResource(R.drawable.ic_prime_logo),
        contentDescription = null,
        modifier =
            modifier.graphicsLayer {
                val traced = outline().coerceIn(0f, 1f)
                alpha = (fillAlpha().coerceIn(0f, 1f) * traced).coerceIn(0f, 1f)
            },
    )
}

/** The looping Prime Tube loader: a bright streak circling a softly breathing gold P. */
@Composable
fun PrimeLoaderMark(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    val transition = rememberInfiniteTransition(label = "primeLoader")
    val head =
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
            label = "head",
        )
    val breathe =
        transition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.8f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "breathe",
        )
    PrimeMark(
        modifier = modifier.size(size),
        outline = { 1f },
        fillAlpha = { breathe.value },
        comet = { head.value },
    )
}

/**
 * The pull-to-refresh indicator: dragging traces the P and fills it as the pull nears the
 * threshold, and while refreshing the P runs the looping loader inside a floating disc.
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
                .border(0.6.dp, scheme.primary.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (isRefreshing) {
            PrimeLoaderMark(size = 56.dp)
        } else {
            PrimeMark(
                modifier = Modifier.size(56.dp),
                outline = { state.distanceFraction },
                fillAlpha = { (state.distanceFraction - 0.55f) * 2.2f },
            )
        }
    }
}
