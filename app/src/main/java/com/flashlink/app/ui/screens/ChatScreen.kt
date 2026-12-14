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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flashlink.app.data.AppRepository
import com.flashlink.app.network.NetworkConstants
import com.flashlink.app.ui.FlashLinkIcons
import com.flashlink.app.ui.RecordingIndicator
import com.flashlink.app.ui.VoiceRecorder
import com.flashlink.app.ui.theme.NinjaPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    repository: AppRepository,
    conversationId: String,
    onBack: () -> Unit,
) {
    val allMessages by repository.messages.collectAsStateWithLifecycle()
    val peers by repository.peers.collectAsStateWithLifecycle()
    val groups by repository.groups.collectAsStateWithLifecycle()
    val connectedIds by repository.connectedPeerIds.collectAsStateWithLifecycle()
    val identity by repository.identity.collectAsStateWithLifecycle()
    val peer = peers.firstOrNull { it.id == conversationId }
    val group = groups.firstOrNull { conversationId == "group:${it.id}" }
    val messages = remember(allMessages, conversationId) {
        allMessages.filter { it.peerId == conversationId }
    }
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showGroupInfo by remember { mutableStateOf(false) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val title = when {
        group != null -> group.name
        peer != null -> peer.displayName
        else -> "Chat"
    }
    val subtitle = when {
        group != null -> "${group.members.size} members"
        connectedIds.contains(conversationId) -> "Connected"
        else -> "Ready to send"
    }

    Scaffold(
        // The artwork of the theme shows through the free space.
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                title = {
                    Column {
                        Text(title, fontWeight = FontWeight.Black)
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (connectedIds.contains(conversationId)) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(FlashLinkIcons.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (group != null) {
                        IconButton(onClick = { showGroupInfo = true }) {
                            Icon(FlashLinkIcons.Group, contentDescription = "Group members")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            ChatComposer(
                repository = repository,
                conversationId = conversationId,
                onError = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
            )
        },
    ) { padding ->
        if (peer == null && group == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("This chat is no longer available.")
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
                        text = if (group != null) {
                            "Send a flash to ${group.name}"
                        } else {
                            "Send a flash to ${peer?.displayName.orEmpty()}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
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
                    val outgoing = message.senderId == identity.id
                    val senderName = if (group != null && !outgoing) {
                        peers.firstOrNull { it.id == message.senderId }?.displayName ?: "Friend"
                    } else {
                        null
                    }
                    MessageBubble(
                        message = message,
                        outgoing = outgoing,
                        senderName = senderName,
                        media = repository.mediaStorage,
                    )
                }
            }
        }
    }

    if (showGroupInfo && group != null) {
        AlertDialog(
            onDismissRequest = { showGroupInfo = false },
            icon = { Icon(FlashLinkIcons.Group, contentDescription = null) },
            title = { Text(group.name, fontWeight = FontWeight.Black) },
            text = {
                Column {
                    Text(
                        text = "Members",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    group.members.forEach { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                FlashLinkIcons.Person,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (member.id == identity.id) {
                                    "${member.displayName} (you)"
                                } else {
                                    member.displayName
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "A group holds up to 7 people. Everyone in it can read every message, and the text stays end-to-end encrypted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showGroupInfo = false }) { Text("Close") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showGroupInfo = false
                        repository.removeGroup(group.id)
                        onBack()
                    },
                ) {
                    Text("Leave group", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}

@Composable
private fun ChatComposer(
    repository: AppRepository,
    conversationId: String,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var recordingId by remember { mutableStateOf<String?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var recordingElapsed by remember { mutableLongStateOf(0L) }
    val recorder = remember { VoiceRecorder(context) }
    val focusRequester = remember { FocusRequester() }

    DisposableEffect(Unit) {
        onDispose { recorder.stopAndDiscard() }
    }

    fun stopRecording() {
        val id = recordingId
        val file = recordingFile
        val result = recorder.stop()
        recordingId = null
        recordingFile = null
        recordingElapsed = 0L
        if (id != null && file != null && result != null) {
            // The note is sealed into the vault before it is sent.
            scope.launch {
                repository.queueAudio(conversationId, id, result.first, result.second)
            }
        }
    }

    // The timer runs while the microphone is live and stops the note when it
    // reaches the two minute limit.
    LaunchedEffect(recordingId) {
        if (recordingId == null) return@LaunchedEffect
        val startedAt = System.currentTimeMillis()
        while (recordingId != null) {
            recordingElapsed = (System.currentTimeMillis() - startedAt)
                .coerceAtMost(NetworkConstants.MaxVoiceNoteMs)
            if (recordingElapsed >= NetworkConstants.MaxVoiceNoteMs) {
                stopRecording()
                onError("The voice note reached its two minute limit")
                break
            }
            delay(100)
        }
    }

    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { repository.queueImage(conversationId, uri) }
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding(),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (recordingId != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NinjaPalette.RecordingRed.copy(alpha = 0.12f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RecordingIndicator(
                    elapsedMs = recordingElapsed,
                    maxMs = NetworkConstants.MaxVoiceNoteMs,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Tap stop to send",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                Icon(FlashLinkIcons.Image, contentDescription = "Send a photo")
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
                    imageVector = if (recordingId != null) FlashLinkIcons.Stop else FlashLinkIcons.Mic,
                    contentDescription = if (recordingId != null) "Stop recording" else "Record a voice message",
                    tint = if (recordingId != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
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
                            repository.queueText(conversationId, text)
                            text = ""
                        }
                    },
                ),
            )

            FilledIconButton(
                onClick = {
                    if (text.isNotBlank()) {
                        repository.queueText(conversationId, text)
                        text = ""
                    }
                },
                enabled = text.isNotBlank(),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(FlashLinkIcons.Send, contentDescription = "Send")
            }
        }
    }
}
