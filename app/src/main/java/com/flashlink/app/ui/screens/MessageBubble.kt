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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import coil.compose.AsyncImage
import com.flashlink.app.data.ChatMessage
import com.flashlink.app.data.DeliveryState
import com.flashlink.app.data.MediaStorage
import com.flashlink.app.data.MessageKind
import com.flashlink.app.ui.FlashLinkIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

@Composable
fun MessageBubble(
    message: ChatMessage,
    outgoing: Boolean,
    modifier: Modifier = Modifier,
    senderName: String? = null,
    media: MediaStorage? = null,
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
            if (!outgoing && senderName != null) {
                Text(
                    text = senderName,
                    modifier = Modifier.padding(start = 14.dp, bottom = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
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

                    MessageKind.IMAGE -> ImageMessage(message, media)

                    MessageKind.AUDIO -> AudioMessage(message, media)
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
private fun ImageMessage(message: ChatMessage, media: MediaStorage?) {
    val path = message.mediaPath ?: return
    var showFullScreen by remember { mutableStateOf(false) }
    // The photo is sealed on the disk, so it is opened before it is shown.
    val bytes = rememberMediaBytes(path, media)
    val model = bytes?.let { ByteBuffer.wrap(it) }

    if (model == null) {
        Box(
            modifier = Modifier
                .width(240.dp)
                .height(180.dp)
                .clip(RoundedCornerShape(16.dp)),
        )
    } else {
        AsyncImage(
            model = model,
            contentDescription = "Photo message",
            modifier = Modifier
                .width(240.dp)
                .heightIn()
                .clip(RoundedCornerShape(16.dp))
                .clickable { showFullScreen = true },
            contentScale = ContentScale.Crop,
        )
    }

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
                if (model != null) {
                    AsyncImage(
                        model = model,
                        contentDescription = "Photo message",
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        }
    }
}

/**
 * Reads a sealed media file into memory.
 *
 * The file is opened once for the path it belongs to, so scrolling a chat
 * does not read the same photo again and again.
 */
@Composable
private fun rememberMediaBytes(path: String, media: MediaStorage?): ByteArray? {
    var bytes by remember(path, media) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(path, media) {
        bytes = withContext(Dispatchers.IO) {
            readMediaBytes(path, media)
        }
    }
    return bytes
}

/** Opens a media file, whether it is sealed or not. */
private fun readMediaBytes(path: String, media: MediaStorage?): ByteArray? {
    if (media != null) return media.readBytes(path)
    return runCatching { File(path).readBytes() }.getOrNull()
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AudioMessage(message: ChatMessage, media: MediaStorage?) {
    val path = message.mediaPath.orEmpty()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // The player is created only when the note is tapped and released as soon as it
    // finishes, so a chat full of voice notes does not keep many players in memory.
    var exoPlayer by remember(path) { mutableStateOf<ExoPlayer?>(null) }
    val playerHolder = remember(path) { AtomicReference<ExoPlayer?>(null) }
    val listenerHolder = remember(path) { AtomicReference<Player.Listener?>(null) }
    var isPlaying by remember(path) { mutableStateOf(false) }
    var isPreparing by remember(path) { mutableStateOf(false) }
    var isPlayRequested by remember(path) { mutableStateOf(false) }
    var errorMessage by remember(path) {
        mutableStateOf(if (path.isBlank()) "Voice message file is missing." else null)
    }
    var playbackJob by remember(path) { mutableStateOf<Job?>(null) }

    DisposableEffect(path) {
        onDispose {
            playbackJob?.cancel()
            val player = playerHolder.getAndSet(null)
            if (player != null) {
                listenerHolder.getAndSet(null)?.let { listener ->
                    runCatching { player.removeListener(listener) }
                }
                runCatching { player.stop() }
                runCatching { player.release() }
            }
        }
    }

    val releasePlayer = {
        val player = playerHolder.getAndSet(null)
        if (player != null) {
            listenerHolder.getAndSet(null)?.let { listener ->
                runCatching { player.removeListener(listener) }
            }
            runCatching { player.stop() }
            runCatching { player.release() }
        }
        exoPlayer = null
        isPlaying = false
        isPreparing = false
        isPlayRequested = false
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
                        path.isBlank() -> {
                            errorMessage = "Voice message file is missing."
                        }
                        currentPlayer == null -> {
                            errorMessage = null
                            isPreparing = true
                            playbackJob = scope.launch {
                                // The note is sealed on the disk, so it is
                                // opened before the player reads it.
                                val bytes = withContext(Dispatchers.IO) {
                                    readMediaBytes(path, media)
                                }
                                if (bytes == null) {
                                    errorMessage = "Voice message file is missing."
                                    isPreparing = false
                                    return@launch
                                }
                                if (bytes.isEmpty()) {
                                    errorMessage = "Voice message file is empty."
                                    isPreparing = false
                                    return@launch
                                }

                                val player = ExoPlayer.Builder(context.applicationContext)
                                    .setAudioAttributes(
                                        AudioAttributes.Builder()
                                            .setUsage(C.USAGE_MEDIA)
                                            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                                            .build(),
                                        true,
                                    )
                                    .build()
                                val listener = object : Player.Listener {
                                    override fun onPlaybackStateChanged(playbackState: Int) {
                                        when (playbackState) {
                                            Player.STATE_BUFFERING -> isPreparing = false
                                            Player.STATE_READY -> {
                                                isPreparing = false
                                                if (player.duration == 0L) {
                                                    errorMessage =
                                                        "Voice message is empty or has no playable audio."
                                                    isPlaying = false
                                                    isPlayRequested = false
                                                    player.pause()
                                                }
                                            }
                                            Player.STATE_ENDED -> {
                                                isPlaying = false
                                                isPlayRequested = false
                                                releasePlayer()
                                            }

                                            Player.STATE_IDLE -> Unit
                                        }
                                    }

                                    override fun onIsPlayingChanged(playing: Boolean) {
                                        isPlaying = playing
                                    }

                                    override fun onPlayWhenReadyChanged(
                                        playWhenReady: Boolean,
                                        reason: Int,
                                    ) {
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
                                            else ->
                                                "Voice message could not be played. " +
                                                    "The file may be corrupt or unsupported."
                                        }
                                        isPlaying = false
                                        isPreparing = false
                                        isPlayRequested = false
                                        releasePlayer()
                                    }
                                }
                                player.addListener(listener)
                                playerHolder.set(player)
                                listenerHolder.set(listener)
                                exoPlayer = player

                                player.setMediaSource(
                                    ProgressiveMediaSource.Factory(
                                        DataSource.Factory { ByteArrayDataSource(bytes) },
                                    ).createMediaSource(MediaItem.fromUri("mem://voice-note")),
                                )
                                player.prepare()
                                player.playWhenReady = true
                                isPlayRequested = true
                            }
                        }
                        isPreparing -> Unit
                        currentPlayer.playbackState == Player.STATE_ENDED -> {
                            errorMessage = null
                            currentPlayer.seekTo(0)
                            currentPlayer.play()
                            isPlayRequested = true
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
                enabled = path.isNotBlank() && !isPreparing,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            ) {
                Icon(
                    imageVector = if (isPlaying || isPlayRequested) {
                        FlashLinkIcons.Pause
                    } else {
                        FlashLinkIcons.PlayArrow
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
