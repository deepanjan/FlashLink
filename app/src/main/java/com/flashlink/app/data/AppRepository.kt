package com.flashlink.app.data

import android.content.Context
import android.net.Uri
import com.flashlink.app.network.CryptoBox
import com.flashlink.app.network.NetworkConstants
import com.flashlink.app.network.NetworkUtils
import com.flashlink.app.network.RelayEndpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Base64
import java.util.UUID

class AppRepository(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("flashlink", Context.MODE_PRIVATE)
    private val secureStore = SecureStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val persistenceMutex = Mutex()
    private val deliveryLock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val messageStore = MessageStore(
        File(appContext.filesDir, "message_history.json"),
        secureStore,
    )
    val mediaStorage = MediaStorage(appContext)

    private val _identity = MutableStateFlow(loadIdentity())
    val identity: StateFlow<DeviceIdentity> = _identity.asStateFlow()

    /**
     * Random registration token used only with the relay server. It is deliberately
     * separate from the device secret so the relay never receives a key that can
     * decrypt messages or impersonate a device on the local network.
     */
    val relayToken: String = loadOrCreateRelayToken()

    private val _peers = MutableStateFlow(loadPeers())
    val peers: StateFlow<List<PeerProfile>> = _peers.asStateFlow()

    private val _groups = MutableStateFlow(loadGroups())
    val groups: StateFlow<List<GroupProfile>> = _groups.asStateFlow()

    private val _themeMode = MutableStateFlow(loadThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _nearbyDevices = MutableStateFlow<List<NearbyDevice>>(emptyList())
    val nearbyDevices: StateFlow<List<NearbyDevice>> = _nearbyDevices.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _connectedPeerIds = MutableStateFlow<Set<String>>(emptySet())
    val connectedPeerIds: StateFlow<Set<String>> = _connectedPeerIds.asStateFlow()

    private val _retentionPolicy = MutableStateFlow(loadRetentionPolicy())
    val retentionPolicy: StateFlow<RetentionPolicy> = _retentionPolicy.asStateFlow()

    /**
     * Whether the app hides itself from screenshots and screen recorders.
     *
     * It is off by default, because a screenshot is a normal way to show a
     * chat to somebody. The chats are sealed on the disk either way.
     */
    private val _screenshotBlocking = MutableStateFlow(loadScreenshotBlocking())
    val screenshotBlocking: StateFlow<Boolean> = _screenshotBlocking.asStateFlow()

    fun setScreenshotBlocking(blocking: Boolean) {
        preferences.edit().putBoolean(Keys.screenshotBlocking, blocking).apply()
        _screenshotBlocking.value = blocking
    }

    private val _relayUrl = MutableStateFlow(loadRelayUrl())

    /**
     * The relay the app connects to.
     *
     * It is an internal detail: the address is never shown to the user and it
     * is never carried by a pairing code, because every install already knows
     * it.
     */
    internal val relayUrl: StateFlow<String> = _relayUrl.asStateFlow()

    private val outboundChannel = Channel<ChatMessage>(Channel.UNLIMITED)
    val outboundMessages = outboundChannel.receiveAsFlow()

    private val incomingChannel = Channel<ChatMessage>(Channel.UNLIMITED)
    val incomingMessages = incomingChannel.receiveAsFlow()

    private val deliveryChannel = Channel<ChatMessage>(Channel.UNLIMITED)
    val deliveryEvents = deliveryChannel.receiveAsFlow()

    /**
     * Group invitations that still have to reach one member.
     *
     * The invitation travels over the same encrypted path as a normal message,
     * so it reaches a friend who is offline as soon as the phone comes back
     * online.
     */
    private val groupInviteChannel = Channel<GroupInviteRequest>(Channel.UNLIMITED)
    val groupInvites = groupInviteChannel.receiveAsFlow()

    init {
        scope.launch {
            val loadedMessages = messageStore.read()
            _messages.update { currentMessages ->
                (currentMessages + loadedMessages)
                    .distinctBy { it.id }
                    .sortedBy { it.createdAt }
            }
            if (_retentionPolicy.value == RetentionPolicy.AUTO_DELETE_7_DAYS) {
                cleanupExpiredMessages()
            }
            // The media of an installation that did not encrypt yet is sealed
            // in the background after an update.
            mediaStorage.sealLegacyFiles()
        }
    }

    fun setDisplayName(name: String) {
        val cleanName = name.trim().take(40).ifEmpty { "My device" }
        val updated = _identity.value.copy(displayName = cleanName)
        writeSecret(Keys.deviceName, cleanName)
        _identity.value = updated
    }

    fun setRetentionPolicy(policy: RetentionPolicy) {
        preferences.edit().putString(Keys.retentionPolicy, policy.name).apply()
        _retentionPolicy.value = policy
        if (policy == RetentionPolicy.AUTO_DELETE_7_DAYS) {
            cleanupExpiredMessages()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        preferences.edit().putString(Keys.themeMode, mode.name).apply()
        _themeMode.value = mode
    }

    /** True when the app and the widget should be drawn dark. */
    fun isDarkTheme(systemIsDark: Boolean): Boolean = when (_themeMode.value) {
        ThemeMode.SYSTEM -> systemIsDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // ---------------------------------------------------------------- groups

    /**
     * Creates a group and invites the chosen friends into it.
     *
     * The creator is counted, so at most six friends can be added.
     */
    fun createGroup(name: String, memberPeerIds: List<String>): GroupProfile {
        val identity = _identity.value
        val selected = memberPeerIds.distinct().mapNotNull { getPeer(it) }
        require(selected.isNotEmpty()) { "Pick at least one friend" }
        require(selected.size + 1 <= Conversations.MaxGroupMembers) {
            "A group can hold up to ${Conversations.MaxGroupMembers} people"
        }
        val members = buildList {
            add(GroupMember(identity.id, identity.displayName))
            selected.forEach { add(GroupMember(it.id, it.displayName)) }
        }
        val group = GroupProfile(
            id = java.util.UUID.randomUUID().toString(),
            name = name.trim().take(40).ifEmpty { "Ninja squad" },
            members = members,
            createdBy = identity.id,
            createdAt = System.currentTimeMillis(),
        )
        _groups.update { existing ->
            (existing.filterNot { it.id == group.id } + group)
                .sortedBy { it.name.lowercase() }
        }
        saveGroups()
        selected.forEach { peer -> groupInviteChannel.trySend(GroupInviteRequest(group, peer.id)) }
        return group
    }

    /**
     * Stores a group that this phone was invited to.
     *
     * Returns true when the group is new, so the caller can show a short note
     * in the chat.
     */
    fun applyGroupInvite(group: GroupProfile): Boolean {
        val identity = _identity.value
        if (group.members.none { it.id == identity.id }) return false
        if (group.members.size > Conversations.MaxGroupMembers) return false
        val existing = _groups.value.firstOrNull { it.id == group.id }
        if (existing != null) {
            if (existing.name == group.name && existing.members == group.members) return false
            _groups.update { groups ->
                (groups.filterNot { it.id == group.id } + group).sortedBy { it.name.lowercase() }
            }
            saveGroups()
            return false
        }
        _groups.update { groups ->
            (groups + group).sortedBy { it.name.lowercase() }
        }
        saveGroups()
        return true
    }

    fun removeGroup(conversationId: String) {
        val groupId = Conversations.rawGroupId(conversationId)
        _groups.update { groups -> groups.filterNot { it.id == groupId } }
        saveGroups()
    }

    fun getGroup(conversationId: String): GroupProfile? {
        if (!Conversations.isGroup(conversationId)) return null
        val groupId = Conversations.rawGroupId(conversationId)
        return _groups.value.firstOrNull { it.id == groupId }
    }

    /** True when the id addresses a friend or a group this phone can write to. */
    fun isConversation(conversationId: String): Boolean =
        getPeer(conversationId) != null || getGroup(conversationId) != null

    /** The name shown above a chat, whether it is a friend or a group. */
    fun conversationName(conversationId: String): String {
        getGroup(conversationId)?.let { return it.name }
        return getPeer(conversationId)?.displayName?.ifBlank { "Friend" } ?: "Friend"
    }

    /**
     * Reads the relay address, falling back to the relay that ships with the app.
     *
     * The fallback is only used while the user has never touched the setting.
     * Once the field is saved, even as an empty string, that choice wins, so
     * clearing it in Settings really does switch the app back to LAN only.
     */
    private fun loadRelayUrl(): String {
        val stored = readSecret(Keys.relayUrl)
        val resolved = RelayUrlPolicy.resolve(stored)
        if (resolved != stored) {
            writeSecret(Keys.relayUrl, resolved)
            val previous = stored?.trim()
            if (previous != null && RelayUrlPolicy.isTemporaryTunnel(previous)) {
                migratePeersToRelay(previous, resolved)
            }
        }
        return resolved
    }

    /** Moves friends that still pointed at an old relay over to the current one. */
    private fun migratePeersToRelay(previousUrl: String, newUrl: String) {
        _peers.update { peers ->
            peers.map { peer ->
                if (peer.relayUrl.isNullOrBlank() || peer.relayUrl == previousUrl) {
                    peer.copy(relayUrl = newUrl)
                } else {
                    peer
                }
            }
        }
        savePeers()
    }

    fun setRelayUrl(url: String): Boolean {
        val cleanUrl = if (url.isBlank()) "" else RelayEndpoint.normalize(url) ?: return false
        val previousUrl = _relayUrl.value
        writeSecret(Keys.relayUrl, cleanUrl)
        _relayUrl.value = cleanUrl
        if (previousUrl != cleanUrl) {
            _peers.update { peers ->
                peers.map { peer ->
                    if (peer.relayUrl.isNullOrBlank() || peer.relayUrl == previousUrl) {
                        peer.copy(relayUrl = cleanUrl)
                    } else {
                        peer
                    }
                }
            }
            savePeers()
        }
        return true
    }

    fun relayInbox(): String =
        CryptoBox.deriveRelayInbox(_identity.value.id, _identity.value.secret)

    fun cleanupExpiredMessages(): Int {
        if (_retentionPolicy.value != RetentionPolicy.AUTO_DELETE_7_DAYS) return 0
        val cutoff = System.currentTimeMillis() -
            RetentionPolicy.AUTO_DELETE_7_DAYS.retentionMillis!!
        val expired = _messages.value.filter { it.createdAt < cutoff }
        if (expired.isNotEmpty()) {
            _messages.update { messages -> messages.filterNot { it.createdAt < cutoff } }
            persistMessages()
        }
        val retainedPaths = _messages.value.mapNotNull { it.mediaPath }.toSet()
        expired.mapNotNull { it.mediaPath }
            .filterNot { it in retainedPaths }
            .forEach { mediaStorage.deleteMedia(it) }
        mediaStorage.deleteUnreferenced(retainedPaths, cutoff)
        return expired.size
    }

    suspend fun clearAllMessages() {
        _messages.value = emptyList()
        mediaStorage.clearAll()
        persistenceMutex.withLock {
            messageStore.write(emptyList())
        }
    }

    fun storageUsageBytes(): Long = mediaStorage.storageUsageBytes() + messageStore.sizeBytes()

    fun createPairingInvite(): PairingInvite {
        val current = _identity.value
        return PairingInvite(
            deviceId = current.id,
            deviceName = current.displayName,
            host = NetworkUtils.localIpv4Address() ?: "127.0.0.1",
            port = NetworkConstants.MessagePort,
            secret = current.secret,
            // The relay address is left out on purpose. Every install already
            // knows it, so putting it in the code would only expose it to
            // everyone the code is shared with.
            relayUrl = null,
            // The relay inbox is derived on the receiving phone from the device id
            // and the shared secret, so leaving it out keeps the QR code small.
            // Every extra character adds a module and makes the code harder to
            // scan from the other phone's screen.
            relayInbox = null,
        )
    }

    fun addPeer(invite: PairingInvite): PeerProfile {
        require(invite.deviceId != _identity.value.id) {
            "That is this phone's own code. Ask your friend for their code."
        }
        val identity = _identity.value
        val inviteRelayUrl = invite.relayUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
        // A code from an older version carries its own relay address. A current
        // code does not, so the friend is reached over the relay this phone
        // already uses.
        val peerRelayUrl = inviteRelayUrl ?: _relayUrl.value.takeIf { it.isNotBlank() }
        val peer = PeerProfile(
            id = invite.deviceId,
            displayName = invite.deviceName.ifBlank { "Friend" },
            host = invite.host,
            port = invite.port,
            secret = CryptoBox.derivePairSecret(
                identity.id,
                identity.secret,
                invite.deviceId,
                invite.secret,
            ),
            bootstrapSecret = invite.secret,
            lastSeenAt = System.currentTimeMillis(),
            relayUrl = peerRelayUrl,
            relayInbox = invite.relayInbox,
        )
        if (_relayUrl.value.isBlank() && inviteRelayUrl != null) {
            setRelayUrl(inviteRelayUrl)
        }
        _peers.update { existing ->
            (existing.filterNot { it.id == peer.id } + peer).sortedBy { it.displayName.lowercase() }
        }
        savePeers()
        return peer
    }

    fun upsertPeer(peer: PeerProfile) {
        _peers.update { existing ->
            (existing.filterNot { it.id == peer.id } + peer).sortedBy { it.displayName.lowercase() }
        }
        savePeers()
    }

    fun updatePeerCredentials(
        peerId: String,
        pairSecret: String,
        bootstrapSecret: String,
        displayName: String,
    ) {
        var changed = false
        _peers.update { peers ->
            peers.map { peer ->
                if (peer.id == peerId && (
                        peer.secret != pairSecret ||
                            peer.bootstrapSecret != bootstrapSecret ||
                            peer.displayName != displayName
                        )
                ) {
                    changed = true
                    peer.copy(
                        secret = pairSecret,
                        bootstrapSecret = bootstrapSecret,
                        displayName = displayName,
                        lastSeenAt = System.currentTimeMillis(),
                    )
                } else {
                    peer
                }
            }
        }
        if (changed) savePeers()
    }

    fun removePeer(peerId: String) {
        _peers.update { peers -> peers.filterNot { it.id == peerId } }
        _connectedPeerIds.update { it - peerId }
        savePeers()
    }

    fun getPeer(peerId: String): PeerProfile? = _peers.value.firstOrNull { it.id == peerId }

    fun updatePeerAddress(peerId: String, host: String, port: Int) {
        var changed = false
        _peers.update { peers ->
            peers.map { peer ->
                if (peer.id == peerId && (peer.host != host || peer.port != port)) {
                    changed = true
                    peer.copy(host = host, port = port, lastSeenAt = System.currentTimeMillis())
                } else {
                    peer
                }
            }
        }
        if (changed) savePeers()
    }

    fun onNearbyDevice(device: NearbyDevice) {
        if (device.id == _identity.value.id) return
        _nearbyDevices.update { nearby ->
            (nearby.filterNot { it.id == device.id } + device)
                .filter { System.currentTimeMillis() - it.lastSeenAt < 30_000L }
                .sortedBy { it.displayName.lowercase() }
        }
        getPeer(device.id)?.let { updatePeerAddress(device.id, device.host, device.port) }
    }

    fun pruneNearbyDevices() {
        _nearbyDevices.update { nearby ->
            nearby.filter { System.currentTimeMillis() - it.lastSeenAt < 30_000L }
        }
    }

    fun setPeerConnected(peerId: String, connected: Boolean) {
        _connectedPeerIds.update { ids ->
            if (connected) ids + peerId else ids - peerId
        }
    }

    fun queueText(conversationId: String, text: String): ChatMessage? {
        val cleanText = text.trim()
        if (cleanText.isEmpty() || !isConversation(conversationId)) return null
        val id = UUID.randomUUID().toString()
        return enqueue(
            id = id,
            peerId = conversationId,
            kind = MessageKind.TEXT,
            text = cleanText,
        )
    }

    suspend fun queueImage(conversationId: String, uri: Uri): ChatMessage? {
        if (!isConversation(conversationId)) return null
        val id = UUID.randomUUID().toString()
        val file = mediaStorage.importImage(id, uri)
        return enqueue(
            id = id,
            peerId = conversationId,
            kind = MessageKind.IMAGE,
            mediaPath = file.absolutePath,
        )
    }

    fun newAudioTarget(): Pair<String, File> {
        val id = UUID.randomUUID().toString()
        return id to mediaStorage.newAudioFile(id)
    }

    suspend fun queueAudio(
        conversationId: String,
        messageId: String,
        file: File,
        durationMs: Long,
    ): ChatMessage? {
        if (!file.exists() || !isConversation(conversationId)) return null
        // A small margin is allowed, because the recorder is stopped by a timer
        // and the last fraction of a second is measured a little late.
        if (durationMs > NetworkConstants.MaxVoiceNoteMs + 2_000L) return null
        // The note is moved into the vault, so the plain recording is gone from
        // the disk before the message is sent.
        val sealed = mediaStorage.sealRecording(messageId, file)
        return enqueue(
            id = messageId,
            peerId = conversationId,
            kind = MessageKind.AUDIO,
            mediaPath = sealed.absolutePath,
            durationMs = durationMs,
        )
    }

    fun receiveIncoming(message: ChatMessage) {
        val isNew = _messages.value.none { it.id == message.id }
        if (!isNew) return
        _messages.update { existing -> existing + message }
        persistMessages()
        incomingChannel.trySend(message)
    }

    fun markDelivery(messageId: String, state: DeliveryState) {
        val updated = synchronized(deliveryLock) {
            val current = _messages.value.firstOrNull { it.id == messageId }
                ?: return@synchronized null
            if (current.deliveryState == state) return@synchronized null
            if (current.deliveryState == DeliveryState.DELIVERED) return@synchronized null
            if (current.deliveryState == DeliveryState.FAILED &&
                state == DeliveryState.SENT
            ) {
                return@synchronized null
            }
            val next = current.copy(deliveryState = state)
            _messages.update { messages ->
                messages.map { message -> if (message.id == messageId) next else message }
            }
            next
        } ?: return
        persistMessages()
        deliveryChannel.trySend(updated)
    }

    private fun enqueue(
        id: String,
        peerId: String,
        kind: MessageKind,
        text: String = "",
        mediaPath: String? = null,
        durationMs: Long = 0L,
    ): ChatMessage {
        val identity = _identity.value
        val message = ChatMessage(
            id = id,
            peerId = peerId,
            senderId = identity.id,
            recipientId = peerId,
            kind = kind,
            text = text,
            mediaPath = mediaPath,
            durationMs = durationMs,
            createdAt = System.currentTimeMillis(),
            deliveryState = DeliveryState.SENDING,
        )
        _messages.update { it + message }
        persistMessages()
        deliveryChannel.trySend(message)
        outboundChannel.trySend(message)
        return message
    }

    private fun persistMessages() {
        scope.launch {
            persistenceMutex.withLock {
                messageStore.write(_messages.value)
            }
        }
    }

    private fun savePeers() {
        writeSecret(Keys.peers, json.encodeToString(_peers.value))
    }

    /**
     * Remembers that the app has asked the user for the microphone.
     *
     * The flag is encrypted like everything else, so the preferences file of
     * the app holds nothing that can be read.
     */
    fun setMicrophoneAsked(asked: Boolean) {
        writeSecret(Keys.microphoneAsked, asked.toString())
    }

    /** True once the app has asked the user for the microphone. */
    fun microphoneAsked(): Boolean = readSecret(Keys.microphoneAsked) == "true"

    private fun saveGroups() {
        writeSecret(Keys.groups, json.encodeToString(_groups.value))
    }

    /**
     * Writes a value that must not be readable in the app's files.
     *
     * The value is encrypted with the key of the Keystore, so a copy of the
     * preferences file is worth nothing.
     */
    private fun writeSecret(name: String, value: String) {
        preferences.edit().putString(name, secureStore.encryptText(value)).apply()
    }

    /**
     * Reads a value that must not be readable in the app's files.
     *
     * A value that was written before the app encrypted its storage is read
     * as it is and then written again in the encrypted form.
     */
    private fun readSecret(name: String): String? {
        val stored = preferences.getString(name, null) ?: return null
        val value = secureStore.readText(stored)
        if (!secureStore.isEncrypted(stored)) {
            writeSecret(name, value)
        }
        return value
    }

    private fun loadIdentity(): DeviceIdentity {
        val id = preferences.getString(Keys.deviceId, null) ?: UUID.randomUUID().toString().also {
            preferences.edit().putString(Keys.deviceId, it).apply()
        }
        val displayName = readSecret(Keys.deviceName) ?: "My device"
        val secret = readSecret(Keys.deviceSecret)
            ?: com.flashlink.app.network.CryptoBox.newSecret().also {
                writeSecret(Keys.deviceSecret, it)
            }
        return DeviceIdentity(id = id, displayName = displayName, secret = secret)
    }

    private fun loadOrCreateRelayToken(): String {
        readSecret(Keys.relayToken)?.let { stored ->
            if (runCatching { Base64.getUrlDecoder().decode(stored) }.getOrNull()?.size == 32) {
                return stored
            }
        }
        val token = CryptoBox.newSecret()
        writeSecret(Keys.relayToken, token)
        return token
    }

    private fun loadPeers(): List<PeerProfile> {
        val raw = readSecret(Keys.peers) ?: return emptyList()
        return runCatching { json.decodeFromString<List<PeerProfile>>(raw) }.getOrDefault(emptyList())
    }

    private fun loadGroups(): List<GroupProfile> {
        val raw = readSecret(Keys.groups) ?: return emptyList()
        return runCatching { json.decodeFromString<List<GroupProfile>>(raw) }.getOrDefault(emptyList())
    }

    private fun loadThemeMode(): ThemeMode {
        val stored = preferences.getString(Keys.themeMode, null) ?: return ThemeMode.SYSTEM
        return runCatching { ThemeMode.valueOf(stored) }.getOrDefault(ThemeMode.SYSTEM)
    }

    private fun loadRetentionPolicy(): RetentionPolicy {
        val stored = preferences.getString(Keys.retentionPolicy, null)
            ?: return RetentionPolicy.AUTO_DELETE_7_DAYS
        return runCatching { RetentionPolicy.valueOf(stored) }
            .getOrDefault(RetentionPolicy.AUTO_DELETE_7_DAYS)
    }

    private fun loadScreenshotBlocking(): Boolean =
        preferences.getBoolean(Keys.screenshotBlocking, false)

    private object Keys {
        const val deviceId = "device_id"
        const val deviceName = "device_name"
        const val deviceSecret = "device_secret"
        const val peers = "paired_peers"
        const val groups = "groups"
        const val retentionPolicy = "retention_policy"
        const val relayUrl = "relay_url"
        const val relayToken = "relay_token"
        const val themeMode = "theme_mode"
        const val screenshotBlocking = "screenshot_blocking"
        const val microphoneAsked = "microphone_asked"
    }
}
