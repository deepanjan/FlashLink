package com.flashlink.app.widget

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flashlink.app.FlashLinkApplication
import com.flashlink.app.service.FlashLinkService
import com.flashlink.app.ui.FlashLinkIcons
import com.flashlink.app.ui.theme.FlashLinkThemeWithPreference

class WidgetTextActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.startForegroundService(this, Intent(this, FlashLinkService::class.java))
        val repository = (application as FlashLinkApplication).repository
        val requestedPeerId = intent.getStringExtra(ExtraPeerId).orEmpty()

        setContent {
            FlashLinkThemeWithPreference(repository) {
                WidgetTextComposer(
                    repository = repository,
                    requestedPeerId = requestedPeerId,
                    onFinished = { finish() },
                )
            }
        }
    }

    companion object {
        const val ExtraPeerId = "peer_id"
    }
}

@Composable
private fun WidgetTextComposer(
    repository: com.flashlink.app.data.AppRepository,
    requestedPeerId: String,
    onFinished: () -> Unit,
) {
    val peers by repository.peers.collectAsStateWithLifecycle()
    val groups by repository.groups.collectAsStateWithLifecycle()
    val conversations = remember(peers, groups) {
        peers.map { it.id to it.displayName } +
            groups.map {
                com.flashlink.app.data.Conversations.groupConversationId(it.id) to it.name
            }
    }
    var selectedPeerId by remember {
        mutableStateOf(
            requestedPeerId.takeIf { id -> conversations.any { it.first == id } }
                ?: conversations.firstOrNull()?.first.orEmpty(),
        )
    }
    var text by remember { mutableStateOf("") }
    var peerMenuOpen by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val selectedPeer = conversations.firstOrNull { it.first == selectedPeerId }?.second

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(conversations) {
        if (conversations.none { it.first == selectedPeerId }) {
            selectedPeerId = conversations.firstOrNull()?.first.orEmpty()
        }
    }

    Dialog(
        onDismissRequest = onFinished,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f),
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Flash a message",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = selectedPeer ?: "Choose a friend",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))

                if (conversations.isNotEmpty()) {
                    androidx.compose.foundation.layout.Box {
                        OutlinedButton(onClick = { peerMenuOpen = true }) {
                            Text(selectedPeer ?: "Choose friend")
                        }
                        DropdownMenu(
                            expanded = peerMenuOpen,
                            onDismissRequest = { peerMenuOpen = false },
                        ) {
                            conversations.forEach { (id, name) ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = {
                                        selectedPeerId = id
                                        peerMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    placeholder = { Text("Type a flash…") },
                    shape = CircleShape,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (text.isNotBlank() && selectedPeerId.isNotBlank()) {
                                repository.queueText(selectedPeerId, text)
                                onFinished()
                            }
                        },
                    ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.TextButton(onClick = onFinished) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = {
                            if (text.isNotBlank() && selectedPeerId.isNotBlank()) {
                                repository.queueText(selectedPeerId, text)
                                onFinished()
                            }
                        },
                        enabled = text.isNotBlank() && selectedPeerId.isNotBlank(),
                    ) {
                        Icon(FlashLinkIcons.Send, contentDescription = "Send")
                    }
                }
            }
        }
    }
}
