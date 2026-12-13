package com.flashlink.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.flashlink.app.R
import com.flashlink.app.ui.theme.LocalNinjaDark

/**
 * The artwork that sits behind the whole app.
 *
 * The free space around the cards is filled with a drawing of the village, so
 * the theme is a place rather than only a set of colours. The artwork is a
 * VectorDrawable, which means it stays sharp on every screen and costs almost
 * nothing in memory.
 *
 * A soft veil of the background colour is laid over the top of the drawing.
 * It is strongest where the cards sit, so text is never fighting the artwork,
 * and it thins out towards the bottom, which is the part of the screen that is
 * usually empty.
 */
@Composable
fun NinjaBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val dark = LocalNinjaDark.current
    val artwork = painterResource(
        if (dark) R.drawable.art_backdrop_dark else R.drawable.art_backdrop_light,
    )

    Box(modifier = modifier.fillMaxSize()) {
        Image(
            painter = artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to veilColour(dark, 0.62f),
                        0.30f to veilColour(dark, 0.22f),
                        0.62f to Color.Transparent,
                        1f to Color.Transparent,
                    ),
                ),
        )
        content()
    }
}

/** The background colour of the current scheme, with a veil over the artwork. */
@Composable
private fun veilColour(dark: Boolean, alpha: Float): Color =
    (if (dark) Color(0xFF0E1626) else Color(0xFFFFF6EA)).copy(alpha = alpha)
