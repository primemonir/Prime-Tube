package io.github.aedev.flow.ui.components.shared

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The Prime Tube "P": a gold monogram whose bowl holds a play triangle (24-unit grid). */
private const val P_FULL = "M7.92 6.77H12A4.08 4.08 0 0 1 12 14.93H10.64V16.63L7.92 17.99Z M10.64 8.98V12.72L13.7 10.85Z"
private const val P_OUTER = "M7.92 6.77H12A4.08 4.08 0 0 1 12 14.93H10.64V16.63L7.92 17.99Z"
private const val P_PLAY = "M10.64 8.98V12.72L13.7 10.85Z"

private const val GLYPH_HEIGHT_UNITS = 11.22f
private const val GLYPH_CENTER_X = 12f
private const val GLYPH_CENTER_Y = 12.38f

private val GoldLight = Color(0xFFFFE9A8)
private val Gold = Color(0xFFFFC857)
private val GoldDeep = Color(0xFFC98A1B)

/**
 * Draws the P. [outline] is how much of its contour is traced (0..1), [fillAlpha] how filled it is,
 * and a non-negative [comet] adds a bright streak travelling round the contour at that position.
 * All three are read at draw time, so animating them never recomposes.
 */
@Composable
private fun PrimeMark(
    modifier: Modifier,
    outline: () -> Float,
    fillAlpha: () -> Float,
    comet: () -> Float = { -1f },
) {
    val full = remember { PathParser().parsePathString(P_FULL).toPath() }
    val outer = remember { PathParser().parsePathString(P_OUTER).toPath() }
    val play = remember { PathParser().parsePathString(P_PLAY).toPath() }
    val measure = remember { PathMeasure().also { it.setPath(outer, true) } }
    val segment = remember { Path() }
    val gold =
        remember {
            Brush.linearGradient(
                colors = listOf(GoldLight, Gold, GoldDeep),
                start = Offset(7.9f, 6.8f),
                end = Offset(16.1f, 18f),
            )
        }
    Canvas(modifier) {
        val unit = size.minDimension * 0.66f / GLYPH_HEIGHT_UNITS
        withTransform({
            translate(size.width / 2f - GLYPH_CENTER_X * unit, size.height / 2f - GLYPH_CENTER_Y * unit)
            scale(unit, unit, Offset.Zero)
        }) {
            val fill = fillAlpha().coerceIn(0f, 1f)
            if (fill > 0f) drawPath(path = full, brush = gold, alpha = fill)
            val stroke = Stroke(width = 0.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val traced = outline().coerceIn(0f, 1f)
            val length = measure.length
            if (traced > 0f) {
                segment.rewind()
                measure.getSegment(0f, length * traced, segment, true)
                drawPath(path = segment, brush = gold, style = stroke, alpha = 0.9f)
                if (traced > 0.6f) drawPath(path = play, brush = gold, style = stroke, alpha = (traced - 0.6f) * 2.5f)
            }
            val head = comet()
            if (head >= 0f) drawComet(measure, segment, length, head, gold, stroke)
        }
    }
}

private fun DrawScope.drawComet(
    measure: PathMeasure,
    segment: Path,
    length: Float,
    head: Float,
    brush: Brush,
    stroke: Stroke,
) {
    val tail = 0.34f
    val end = head * length
    val start = end - tail * length
    segment.rewind()
    if (start >= 0f) {
        measure.getSegment(start, end, segment, true)
    } else {
        measure.getSegment(length + start, length, segment, true)
        measure.getSegment(0f, end, segment, false)
    }
    drawPath(path = segment, brush = brush, style = Stroke(width = 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path = segment, color = Color.White.copy(alpha = 0.55f), style = stroke)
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
