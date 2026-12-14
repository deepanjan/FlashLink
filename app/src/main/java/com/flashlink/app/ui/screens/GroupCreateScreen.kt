package com.flashlink.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flashlink.app.data.AppRepository
import com.flashlink.app.data.Conversations
import com.flashlink.app.ui.FlashLinkIcons
import com.flashlink.app.ui.SpiderBadgeChip
import com.flashlink.app.ui.SpiderScrollCard
import kotlinx.coroutines.launch

/**
 * Picks the people of a new group.
 *
 * The creator counts towards the limit, so at most six friends can be added.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupCreateScreen(
    repository: AppRepository,
    onBack: () -> Unit,
    onGroupCreated: (String) -> Unit,
) {
    val peers by repository.peers.collectAsStateWithLifecycle()
    val identity by repository.identity.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val selected = remember { mutableStateListOf<String>() }
    var groupName by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val maxFriends = Conversations.MaxGroupMembers - 1

    Scaffold(
        // The artwork of the theme shows through the free space.
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                title = {
                    Column {
                        Text("New team", fontWeight = FontWeight.Black)
                        Text(
                            text = "Up to ${Conversations.MaxGroupMembers} people",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(FlashLinkIcons.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SpiderScrollCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Team name",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = groupName,
                            onValueChange = {
                                groupName = it.take(40)
                                errorMessage = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Name your team") },
                            placeholder = { Text("Ninja squad") },
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Members",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    SpiderBadgeChip(
                        text = "${selected.size + 1}/${Conversations.MaxGroupMembers}",
                        container = MaterialTheme.colorScheme.secondary,
                        content = MaterialTheme.colorScheme.onSecondary,
                    )
                }
            }

            item {
                Card {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            FlashLinkIcons.Person,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = identity.displayName,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "You are the leader of this team",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            items(peers, key = { it.id }) { peer ->
                val isSelected = selected.contains(peer.id)
                Card {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                errorMessage = null
                                if (isSelected) {
                                    selected.remove(peer.id)
                                } else if (selected.size < maxFriends) {
                                    selected.add(peer.id)
                                } else {
                                    errorMessage =
                                        "A team can hold up to ${Conversations.MaxGroupMembers} people"
                                }
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            FlashLinkIcons.Person,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp),
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = peer.displayName,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = if (isSelected) {
                                FlashLinkIcons.CheckCircle
                            } else {
                                FlashLinkIcons.AddCircleOutline
                            },
                            contentDescription = if (isSelected) {
                                "Remove ${peer.displayName}"
                            } else {
                                "Add ${peer.displayName}"
                            },
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }

            if (peers.isEmpty()) {
                item {
                    Text(
                        text = "Pair a friend first, then come back to build a team.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            errorMessage?.let { message ->
                item {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            item {
                Button(
                    onClick = {
                        runCatching {
                            repository.createGroup(groupName, selected.toList())
                        }.onSuccess { group ->
                            onGroupCreated(Conversations.groupConversationId(group.id))
                        }.onFailure { error ->
                            errorMessage = error.message ?: "The team could not be created"
                            scope.launch { snackbarHostState.showSnackbar(errorMessage.orEmpty()) }
                        }
                    },
                    enabled = selected.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(FlashLinkIcons.Group, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Create the team")
                }
            }
        }
    }
}
