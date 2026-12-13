package com.flashlink.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flashlink.app.data.AppRepository
import com.flashlink.app.data.Conversations
import com.flashlink.app.data.GroupProfile
import com.flashlink.app.data.MessageKind
import com.flashlink.app.data.PairingCodec
import com.flashlink.app.ui.FlashLinkIcons
import com.flashlink.app.ui.NinjaBadgeChip
import com.flashlink.app.ui.NinjaScrollCard
import com.flashlink.app.ui.NinjaSectionHeader
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    repository: AppRepository,
    onOpenConversation: (String) -> Unit,
    onPairDevice: () -> Unit,
    onCreateGroup: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val identity by repository.identity.collectAsStateWithLifecycle()
    val peers by repository.peers.collectAsStateWithLifecycle()
    val groups by repository.groups.collectAsStateWithLifecycle()
    val nearby by repository.nearbyDevices.collectAsStateWithLifecycle()
    val connectedIds by repository.connectedPeerIds.collectAsStateWithLifecycle()
    val messages by repository.messages.collectAsStateWithLifecycle()
    var showNameDialog by remember { mutableStateOf(false) }
    val nearbyOnly = remember(nearby, peers) {
        nearby.filter { device -> peers.none { it.id == device.id } }
    }

    val lastMessages = remember(messages) {
        messages.groupBy { it.peerId }.mapValues { (_, peerMessages) -> peerMessages.maxByOrNull { it.createdAt } }
    }

    Scaffold(
        // The artwork of the theme shows through the free space.
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                title = {
                    Column {
                        Text("FlashLink", fontWeight = FontWeight.Black)
                        Text(
                            text = "Shinobi messaging on your network",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(FlashLinkIcons.Settings, contentDescription = "FlashLink settings")
                    }
                    IconButton(onClick = onPairDevice) {
                        Icon(FlashLinkIcons.QrCode2, contentDescription = "Pair a device")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onPairDevice,
                icon = { Icon(FlashLinkIcons.Add, contentDescription = null) },
                text = { Text("Pair friend") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                NinjaScrollCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            FlashLinkIcons.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = identity.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                            )
                            Text(
                                text = "Your device is discoverable by name on this Wi-Fi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Friends can also reach you over mobile data.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { showNameDialog = true }) {
                            Icon(FlashLinkIcons.Edit, contentDescription = "Rename this device")
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val invite = repository.createPairingInvite()
                            val code = PairingCodec.encode(invite)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("FlashLink pairing code", code))
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(FlashLinkIcons.Link, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Pair code")
                    }
                    OutlinedButton(
                        onClick = onCreateGroup,
                        modifier = Modifier.weight(1f),
                        enabled = peers.size >= 1,
                    ) {
                        Icon(FlashLinkIcons.Group, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("New group")
                    }
                }
            }

            if (groups.isNotEmpty()) {
                item {
                    NinjaSectionHeader(
                        text = "Teams",
                        trailing = "${groups.size} group${if (groups.size == 1) "" else "s"}",
                    )
                }
                items(groups, key = { it.id }) { group ->
                    val conversationId = Conversations.groupConversationId(group.id)
                    val lastMessage = lastMessages[conversationId]
                    GroupCard(
                        group = group,
                        summary = lastMessage?.let(::messageSummary),
                        onClick = { onOpenConversation(conversationId) },
                    )
                }
            }

            item {
                NinjaSectionHeader(
                    text = "Friends",
                    trailing = "${peers.size} paired",
                )
            }

            if (peers.isEmpty()) {
                item {
                    EmptyFriendsCard(onPairDevice)
                }
            } else {
                items(peers, key = { it.id }) { peer ->
                    val lastMessage = lastMessages[peer.id]
                    PeerCard(
                        name = peer.displayName,
                        connected = connectedIds.contains(peer.id),
                        summary = lastMessage?.let(::messageSummary),
                        onClick = { onOpenConversation(peer.id) },
                    )
                }
            }

            if (nearbyOnly.isNotEmpty()) {
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            FlashLinkIcons.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Nearby on this network",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                items(nearbyOnly, key = { it.id }) { device ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(FlashLinkIcons.Person, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(device.displayName, fontWeight = FontWeight.Medium)
                            Text(
                                text = "Ask for a pairing code to connect",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                NinjaScrollCard(accent = MaterialTheme.colorScheme.secondary) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Flash from your home screen",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Add the FlashLink widget to open a fast text, voice, or photo sheet without opening the app.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showNameDialog) {
        var name by remember { mutableStateOf(identity.displayName) }
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = { Text("Device name") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    singleLine = true,
                    label = { Text("Name your device") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        repository.setDisplayName(name)
                        showNameDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun PeerCard(
    name: String,
    connected: Boolean,
    summary: String?,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                FlashLinkIcons.Person,
                contentDescription = null,
                modifier = Modifier.size(38.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = summary ?: if (connected) "Connected" else "Ready to send",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                text = if (connected) "Online" else "Offline",
                style = MaterialTheme.typography.labelSmall,
                color = if (connected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GroupCard(
    group: GroupProfile,
    summary: String?,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                FlashLinkIcons.Group,
                contentDescription = null,
                modifier = Modifier.size(38.dp),
                tint = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = summary ?: "No messages yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                )
            }
            NinjaBadgeChip(
                text = "${group.members.size}/${Conversations.MaxGroupMembers}",
                container = MaterialTheme.colorScheme.secondary,
                content = MaterialTheme.colorScheme.onSecondary,
            )
        }
    }
}

@Composable
private fun EmptyFriendsCard(onPairDevice: () -> Unit) {
    Card {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                FlashLinkIcons.QrCode2,
                contentDescription = null,
                modifier = Modifier.size(42.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            Text("No friends paired yet", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Scan your friend's QR code or paste their pairing code.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onPairDevice) { Text("Pair a friend") }
        }
    }
}

private fun messageSummary(message: com.flashlink.app.data.ChatMessage): String =
    when (message.kind) {
        MessageKind.TEXT -> message.text
        MessageKind.IMAGE -> "Sent a photo"
        MessageKind.AUDIO -> "Sent a voice note"
    }
