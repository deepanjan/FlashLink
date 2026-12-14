package com.flashlink.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flashlink.app.ui.theme.SpiderBadge
import com.flashlink.app.ui.theme.SpiderComicLabel
import com.flashlink.app.ui.theme.SpiderPalette
import com.flashlink.app.R

/**
 * A white card with a thick black hand-drawn border.
 */
@Composable
fun SpiderScrollCard(
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit,
) {
    val dark = com.flashlink.app.ui.theme.LocalSpiderDark.current
    val borderColor = if (dark) SpiderPalette.InkPale else SpiderPalette.InkBlack

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (dark) SpiderPalette.NightSurface else SpiderPalette.PaperWhite,
        ),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(accent),
            )
            content()
        }
    }
}

/** A section heading with comic lettering: white/black, thick black underline. */
@Composable
fun SpiderSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    val dark = com.flashlink.app.ui.theme.LocalSpiderDark.current
    val labelColor = if (dark) SpiderPalette.InkPale else SpiderPalette.InkBlack
    val underlineColor = if (dark) SpiderPalette.InkPale else SpiderPalette.InkBlack
    val trailingColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text.uppercase(java.util.Locale.getDefault()),
                style = SpiderComicLabel,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.4.sp,
                color = labelColor,
                modifier = Modifier.weight(1f),
            )
            trailing?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = trailingColor,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .width(60.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(underlineColor),
        )
    }
}

/** A small pill that carries a count. */
@Composable
fun SpiderBadgeChip(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(text = text, style = SpiderBadge, color = content)
    }
}

/**
 * The red light that shows a voice note is being recorded.
 */
@Composable
fun RecordingIndicator(
    elapsedMs: Long,
    maxMs: Long,
    modifier: Modifier = Modifier,
    showWaveform: Boolean = true,
) {
    val transition = rememberInfiniteTransition(label = "recording")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    val remaining = (maxMs - elapsedMs).coerceAtLeast(0L)
    val nearlyDone = remaining <= 15_000L
    val indicatorColor = if (nearlyDone) {
        MaterialTheme.colorScheme.error
    } else {
        SpiderPalette.RecordingRed
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(indicatorColor.copy(alpha = pulse)),
        )
        Column {
            Text(
                text = "RECORDING",
                style = SpiderBadge,
                color = indicatorColor,
            )
            Text(
                text = "${formatClock(elapsedMs)} / ${formatClock(maxMs)}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showWaveform) {
            Spacer(Modifier.width(2.dp))
            RecordingWaveform(color = indicatorColor)
        }
    }
}

/** The moving bars of the recording light. */
@Composable
private fun RowScope.RecordingWaveform(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "waveform")
    Row(
        modifier = modifier.weight(1f, fill = false),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(5) { index ->
            val scale by transition.animateFloat(
                initialValue = 0.3f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 380 + index * 90, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar$index",
            )
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((16 * scale).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color.copy(alpha = 0.85f)),
            )
        }
    }
}

/** Turns a number of milliseconds into `m:ss`. */
fun formatClock(milliseconds: Long): String {
    val totalSeconds = milliseconds.coerceAtLeast(0L) / 1_000
    return String.format(java.util.Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

/** @deprecated */
@Deprecated("Use SpiderScrollCard instead")
@Composable
fun NinjaScrollCard(
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit,
) = SpiderScrollCard(modifier, accent, content)

/** @deprecated */
@Deprecated("Use SpiderSectionHeader instead")
@Composable
fun NinjaSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) = SpiderSectionHeader(text, modifier, trailing)

/** @deprecated */
@Deprecated("Use SpiderBadgeChip instead")
@Composable
fun NinjaBadgeChip(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
) = SpiderBadgeChip(text, modifier, container, content)