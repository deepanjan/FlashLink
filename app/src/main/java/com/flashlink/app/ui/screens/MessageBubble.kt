package com.flashlink.app.ui.screens

import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.flashlink.app.data.ChatMessage
import com.flashlink.app.data.DeliveryState
import com.flashlink.app.data.MessageKind
import java.io.File
import java.util.Locale

@Composable
fun MessageBubble(
    message: ChatMessage,
    outgoing: Boolean,
    modifier: Modifier = Modifier,
) {
    val alignment = if (outgoing) Alignment.End else Alignment.Start
    val bubbleColor = if (outgoing) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = alignment) {
            Surface(
                color = bubbleColor,
                contentColor = if (outgoing) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (outgoing) 18.dp else 4.dp,
                    bottomEnd = if (outgoing) 4.dp else 18.dp,
                ),
            ) {
                when (message.kind) {
                    MessageKind.TEXT -> Text(
                        text = message.text,
                        modifier = Modifier
                            .widthIn(max = 290.dp)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )

                    MessageKind.IMAGE -> ImageMessage(message)

                    MessageKind.AUDIO -> AudioMessage(message)
                }
            }

            if (outgoing) {
                Text(
                    text = when (message.deliveryState) {
                        DeliveryState.SENDING -> "Sending…"
                        DeliveryState.SENT -> "Sent"
                        DeliveryState.DELIVERED -> "Delivered"
                        DeliveryState.FAILED -> "Failed"
                    },
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    color = if (message.deliveryState == DeliveryState.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun ImageMessage(message: ChatMessage) {
    val path = message.mediaPath ?: return
    var showFullScreen by remember { mutableStateOf(false) }

    AsyncImage(
        model = File(path),
        contentDescription = "Photo message",
        modifier = Modifier
            .width(240.dp)
            .heightIn()
            .clip(RoundedCornerShape(16.dp))
            .clickable { showFullScreen = true },
        contentScale = ContentScale.Crop,
    )

    if (showFullScreen) {
        Dialog(
            onDismissRequest = { showFullScreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.92f))
                    .clickable { showFullScreen = false },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = File(path),
                    contentDescription = "Photo message",
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

@Composable
private fun AudioMessage(message: ChatMessage) {
    val path = message.mediaPath ?: return
    var player by remember(path) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(path) { mutableStateOf(false) }

    DisposableEffect(path) {
        onDispose {
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
        }
    }

    Row(
        modifier = Modifier
            .widthIn(min = 180.dp, max = 260.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(
            onClick = {
                if (playing) {
                    runCatching { player?.stop() }
                    player?.release()
                    player = null
                    playing = false
                } else {
                    runCatching {
                        MediaPlayer().apply {
                            setDataSource(path)
                            prepare()
                            setOnCompletionListener {
                                playing = false
                                release()
                                player = null
                            }
                            start()
                        }
                    }.onSuccess {
                        player = it
                        playing = true
                    }
                }
            },
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        ) {
            Icon(
                imageVector = if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) "Stop playback" else "Play voice message",
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }

        Text(
            text = formatDuration(message.durationMs),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1_000
    return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}
