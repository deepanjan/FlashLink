package com.flashlink.app.ui.screens

import android.net.Uri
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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.flashlink.app.data.ChatMessage
import com.flashlink.app.data.DeliveryState
import com.flashlink.app.data.MessageKind
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val path = message.mediaPath.orEmpty()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exoPlayer = remember(path) {
        if (path.isBlank()) {
            null
        } else {
            ExoPlayer.Builder(context.applicationContext)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                        .build(),
                    true,
                )
                .build()
        }
    }
    var isPlaying by remember(path) { mutableStateOf(false) }
    var isPreparing by remember(path) { mutableStateOf(false) }
    var isPlayRequested by remember(path) { mutableStateOf(false) }
    var errorMessage by remember(path) {
        mutableStateOf(if (path.isBlank()) "Voice message file is missing." else null)
    }
    var playbackJob by remember(path) { mutableStateOf<Job?>(null) }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer
        val listener = if (player != null) {
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> isPreparing = false
                        Player.STATE_READY -> {
                            isPreparing = false
                            if (player.duration == 0L) {
                                errorMessage = "Voice message is empty or has no playable audio."
                                isPlaying = false
                                isPlayRequested = false
                                player.pause()
                            }
                        }
                        Player.STATE_ENDED -> {
                            isPlaying = false
                            isPlayRequested = false
                        }

                        Player.STATE_IDLE -> Unit
                    }
                }

                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    isPlayRequested = playWhenReady
                }

                override fun onPlayerError(error: PlaybackException) {
                    errorMessage = when (error.errorCode) {
                        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                            "Voice message file is missing."
                        PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                            "Voice message file could not be accessed."
                        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                            "Voice message file is corrupt or incomplete."
                        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                            "Voice message uses an unsupported audio format."
                        else -> "Voice message could not be played. The file may be corrupt or unsupported."
                    }
                    isPlaying = false
                    isPreparing = false
                    isPlayRequested = false
                }
            }.also(player::addListener)
        } else {
            null
        }

        onDispose {
            playbackJob?.cancel()
            if (player != null) {
                listener?.let(player::removeListener)
                runCatching { player.stop() }
                runCatching { player.release() }
            }
        }
    }

    Column(
        modifier = Modifier
            .widthIn(min = 180.dp, max = 260.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = {
                    val currentPlayer = exoPlayer
                    when {
                        currentPlayer == null -> {
                            errorMessage = "Voice message file is missing."
                        }
                        isPreparing -> Unit
                        currentPlayer.playbackState == Player.STATE_ENDED -> {
                            errorMessage = null
                            currentPlayer.seekTo(0)
                            currentPlayer.play()
                            isPlayRequested = true
                        }
                        currentPlayer.playbackState == Player.STATE_IDLE -> {
                            errorMessage = null
                            isPreparing = true
                            playbackJob = scope.launch {
                                val file = File(path)
                                val fileError = withContext(Dispatchers.IO) {
                                    when {
                                        !file.exists() -> "Voice message file is missing."
                                        !file.isFile -> "Voice message path is not a file."
                                        file.length() == 0L -> "Voice message file is empty."
                                        else -> null
                                    }
                                }
                                if (fileError != null) {
                                    errorMessage = fileError
                                    isPreparing = false
                                    return@launch
                                }

                                currentPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                                currentPlayer.prepare()
                                currentPlayer.playWhenReady = true
                                isPlayRequested = true
                            }
                        }
                        currentPlayer.playWhenReady -> {
                            currentPlayer.pause()
                            isPlayRequested = false
                        }
                        else -> {
                            errorMessage = null
                            currentPlayer.play()
                            isPlayRequested = true
                        }
                    }
                },
                enabled = exoPlayer != null && !isPreparing,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            ) {
                Icon(
                    imageVector = if (isPlaying || isPlayRequested) {
                        Icons.Rounded.Pause
                    } else {
                        Icons.Rounded.PlayArrow
                    },
                    contentDescription = if (isPlaying || isPlayRequested) {
                        "Pause voice message"
                    } else {
                        "Play voice message"
                    },
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
            }

            Text(
                text = formatDuration(message.durationMs.coerceAtLeast(0L)),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }

        errorMessage?.let { error ->
            Text(
                text = error,
                modifier = Modifier.padding(top = 4.dp),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1_000
    return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}
