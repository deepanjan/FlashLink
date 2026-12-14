package com.flashlink.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.flashlink.app.R
import com.flashlink.app.ui.theme.LocalSpiderDark

/**
 * The artwork that sits behind the whole app.
 *
 * The free space around the cards is filled with the Black Spider drawing —
 * grey web strands, halftone dots, and a large black spider at the bottom.
 * The image is a JPEG (photographic), which keeps it small and sharp.
 *
 * A soft veil of the background colour is laid over the top of the drawing.
 * It is strongest where the cards sit, so text is never fighting the artwork,
 * and it thins out towards the bottom.
 */
@Composable
fun SpiderBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val dark = LocalSpiderDark.current
    val artwork = painterResource(
        if (dark) R.drawable.art_backdrop_web_dark else R.drawable.art_backdrop_web_light,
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
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to veilColour(dark, 0.55f),
                        0.28f to veilColour(dark, 0.18f),
                        0.60f to Color.Transparent,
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
    (if (dark) Color(0xFF101015) else Color(0xFFFFFFFF)).copy(alpha = alpha)

/** @deprecated */
@Deprecated("Use SpiderBackdrop instead")
@Composable
fun NinjaBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = SpiderBackdrop(modifier, content)