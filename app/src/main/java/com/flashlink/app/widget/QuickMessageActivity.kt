package com.flashlink.app.widget

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flashlink.app.FlashLinkApplication
import com.flashlink.app.service.FlashLinkService
import com.flashlink.app.ui.VoiceRecorder
import com.flashlink.app.ui.theme.FlashLinkTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

class QuickMessageActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ContextCompat.startForegroundService(this, Intent(this, FlashLinkService::class.java))

        val repository = (application as FlashLinkApplication).repository
        val requestedPeerId = intent.getStringExtra(ExtraPeerId).orEmpty()
        val action = intent.getStringExtra(ExtraAction) ?: ActionType

        setContent {
            FlashLinkTheme {
                QuickMessageSheet(
                    repository = repository,
                    requestedPeerId = requestedPeerId,
                    initialAction = action,
                    onClose = { finish() },
                )
            }
        }
    }

    companion object {
        const val ExtraPeerId = "peer_id"
        const val ExtraAction = "action"
        const val ActionType = "type"
        const val ActionVoice = "voice"
        const val ActionPhoto = "photo"
    }
}

@Composable
private fun QuickMessageSheet(
    repository: com.flashlink.app.data.AppRepository,
    requestedPeerId: String,
    initialAction: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val peers by repository.peers.collectAsStateWithLifecycle()
    var selectedPeerId by remember {
        mutableStateOf(
            requestedPeerId.takeIf { id -> peers.any { it.id == id } }
                ?: peers.firstOrNull()?.id.orEmpty(),
        )
    }
    var text by remember { mutableStateOf("") }
    var recordingId by remember { mutableStateOf<String?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var autoStarted by remember { mutableStateOf(false) }
    var photoPickerLaunched by remember { mutableStateOf(false) }
    var peerMenuOpen by remember { mutableStateOf(false) }
    val recorder = remember { VoiceRecorder(context) }
    val focusRequester = remember { FocusRequester() }
    val selectedPeer = peers.firstOrNull { it.id == selectedPeerId }

    DisposableEffect(Unit) {
        onDispose { recorder.stopAndDiscard() }
    }

    LaunchedEffect(peers) {
        if (peers.none { it.id == selectedPeerId }) {
            selectedPeerId = peers.firstOrNull()?.id.orEmpty()
        }
    }

    LaunchedEffect(initialAction) {
        if (initialAction == QuickMessageActivity.ActionType) focusRequester.requestFocus()
    }

    LaunchedEffect(recordingId) {
        val startedAt = System.currentTimeMillis()
        while (recordingId != null) {
            elapsed = System.currentTimeMillis() - startedAt
            delay(100)
        }
    }

    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && selectedPeerId.isNotBlank()) {
            scope.launch {
                repository.queueImage(selectedPeerId, uri)
                onClose()
            }
        }
    }

    val startRecording: () -> Unit = {
        val (id, file) = repository.newAudioTarget()
        if (recorder.start(file)) {
            recordingId = id
            recordingFile = file
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted && initialAction == QuickMessageActivity.ActionVoice) startRecording()
    }

    LaunchedEffect(initialAction, selectedPeerId) {
        when {
            initialAction == QuickMessageActivity.ActionVoice &&
                !autoStarted &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> {
                autoStarted = true
                startRecording()
            }

            initialAction == QuickMessageActivity.ActionVoice &&
                !autoStarted &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED -> {
                autoStarted = true
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }

            initialAction == QuickMessageActivity.ActionPhoto &&
                !photoPickerLaunched &&
                selectedPeerId.isNotBlank() -> {
                photoPickerLaunched = true
                imageLauncher.launch("image/*")
            }
        }
    }

    fun stopRecording() {
        val id = recordingId
        val result = recorder.stop()
        recordingId = null
        recordingFile = null
        elapsed = 0L
        if (id != null && result != null && selectedPeerId.isNotBlank()) {
            repository.queueAudio(selectedPeerId, id, result.first, result.second)
            onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.48f))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(12.dp)
                .clickable { },
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Flash a message", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = selectedPeer?.displayName ?: "Choose a friend",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                if (peers.isEmpty()) {
                    Spacer(Modifier.size(12.dp))
                    Text(
                        text = "Pair a friend in FlashLink before sending a widget message.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.size(12.dp))
                    Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                        Text("Open FlashLink")
                    }
                } else {
                    Box {
                        OutlinedButton(onClick = { peerMenuOpen = true }) {
                            Text(selectedPeer?.displayName ?: "Choose friend")
                        }
                        DropdownMenu(
                            expanded = peerMenuOpen,
                            onDismissRequest = { peerMenuOpen = false },
                        ) {
                            peers.forEach { peer ->
                                DropdownMenuItem(
                                    text = { Text(peer.displayName) },
                                    onClick = {
                                        selectedPeerId = peer.id
                                        peerMenuOpen = false
                                    },
                                )
                            }
                        }
                    }

                    Spacer(Modifier.size(12.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        placeholder = { Text("Type a flash…") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        shape = CircleShape,
                        maxLines = 4,
                    )

                    if (recordingId != null) {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "Recording  ${formatElapsed(elapsed)}",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    Spacer(Modifier.size(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                        Spacer(Modifier.weight(1f))
                        FilledIconButton(
                            onClick = {
                                if (text.isNotBlank() && selectedPeerId.isNotBlank()) {
                                    repository.queueText(selectedPeerId, text)
                                    onClose()
                                }
                            },
                            enabled = text.isNotBlank() && selectedPeerId.isNotBlank(),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                        }
                    }
                }
            }
        }
    }
}

private fun formatElapsed(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1_000
    return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}
