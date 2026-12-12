package com.flashlink.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flashlink.app.data.AppRepository
import com.flashlink.app.ui.VoiceRecorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    repository: AppRepository,
    peerId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val allMessages by repository.messages.collectAsStateWithLifecycle()
    val peers by repository.peers.collectAsStateWithLifecycle()
    val connectedIds by repository.connectedPeerIds.collectAsStateWithLifecycle()
    val identity by repository.identity.collectAsStateWithLifecycle()
    val peer = peers.firstOrNull { it.id == peerId }
    val messages = allMessages.filter { it.peerId == peerId }
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(peer?.displayName ?: "Chat")
                        Text(
                            text = if (connectedIds.contains(peerId)) "Connected" else "Local network",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (connectedIds.contains(peerId)) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            ChatComposer(
                repository = repository,
                peerId = peerId,
                onError = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
            )
        },
    ) { padding ->
        if (peer == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("This friend is no longer paired.")
            }
        } else if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Send a flash to ${peer.displayName}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Text, a quick voice note, or a photo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(messages, key = { it.id }) { message ->
                    MessageBubble(
                        message = message,
                        outgoing = message.senderId == identity.id,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatComposer(
    repository: AppRepository,
    peerId: String,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var text by rememberSaveable { mutableStateOf("") }
    var recordingId by remember { mutableStateOf<String?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var recordingElapsed by remember { mutableLongStateOf(0L) }
    val recorder = remember { VoiceRecorder(context) }
    val focusRequester = remember { FocusRequester() }

    DisposableEffect(Unit) {
        onDispose { recorder.stopAndDiscard() }
    }

    LaunchedEffect(recordingId) {
        val startedAt = System.currentTimeMillis()
        while (recordingId != null) {
            recordingElapsed = System.currentTimeMillis() - startedAt
            delay(100)
        }
    }

    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { repository.queueImage(peerId, uri) }
                    .onFailure { onError("Could not attach that photo") }
            }
        }
    }

    val startRecording: () -> Unit = {
        val (id, file) = repository.newAudioTarget()
        if (recorder.start(file)) {
            recordingId = id
            recordingFile = file
        } else {
            onError("Microphone is unavailable")
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startRecording() else onError("Microphone permission is needed for voice messages")
    }

    fun stopRecording() {
        val id = recordingId
        val file = recordingFile
        val result = recorder.stop()
        recordingId = null
        recordingFile = null
        recordingElapsed = 0L
        if (id != null && file != null && result != null) {
            repository.queueAudio(peerId, id, result.first, result.second)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding(),
    ) {
        HorizontalDivider()
        if (recordingId != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Recording  ${formatElapsed(recordingElapsed)}",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelLarge,
                )
                Text("Tap stop to send", style = MaterialTheme.typography.labelSmall)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = { imageLauncher.launch("image/*") }) {
                Icon(Icons.Rounded.Image, contentDescription = "Send a photo")
            }

            IconButton(
                onClick = {
                    if (recordingId != null) {
                        stopRecording()
                    } else if (ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        startRecording()
                    } else {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = if (recordingId != null) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (recordingId != null) "Stop recording" else "Record a voice message",
                    tint = if (recordingId != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
                placeholder = { Text("Flash a message…") },
                shape = CircleShape,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (text.isNotBlank()) {
                            repository.queueText(peerId, text)
                            text = ""
                        }
                    },
                ),
            )

            FilledIconButton(
                onClick = {
                    if (text.isNotBlank()) {
                        repository.queueText(peerId, text)
                        text = ""
                    }
                },
                enabled = text.isNotBlank(),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
            }
        }
    }
}

private fun formatElapsed(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1_000
    return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}
