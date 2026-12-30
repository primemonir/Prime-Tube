package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import io.github.aedev.flow.R

/** The app logo (raster PNG; painterResource cannot load <bitmap> XML drawables). Size it by width. */
@Composable
fun FlowLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.ic_prime_logo),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.aspectRatio(1f).clip(RoundedCornerShape(percent = 24)),
    )
}
