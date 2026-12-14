package com.flashlink.app.network

import android.media.MediaMetadataRetriever
import android.util.Log
import com.flashlink.app.data.AppRepository
import com.flashlink.app.data.ChatMessage
import com.flashlink.app.data.Conversations
import com.flashlink.app.data.DeliveryState
import com.flashlink.app.data.GroupCodec
import com.flashlink.app.data.GroupProfile
import com.flashlink.app.data.MessageKind
import com.flashlink.app.data.NearbyDevice
import com.flashlink.app.data.PeerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class LanTransport(private val repository: AppRepository) {
    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "FlashLink-network").apply { isDaemon = true }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)
    private val relayTransport = RelayTransport(repository) { frame ->
        handleIncomingFrame(frame, null)
    }
    private val connections = ConcurrentHashMap<String, PeerConnection>()
    private val allConnections = ConcurrentHashMap.newKeySet<PeerConnection>()
    private val lastLocalAttempt = ConcurrentHashMap<String, Long>()
    private val connectionCreationLock = Any()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var discoverySocket: DatagramSocket? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return

        try {
            serverSocket = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(NetworkConstants.MessagePort))
            }
            executor.execute(::acceptLoop)
        } catch (error: IOException) {
            running.set(false)
            throw error
        }

        executor.execute(::discoverySendLoop)
        executor.execute(::discoveryReceiveLoop)
        relayTransport.start()
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        runCatching { discoverySocket?.close() }
        runCatching { relayTransport.stop() }
        allConnections.forEach { connection -> runCatching { connection.close() } }
        connections.clear()
        allConnections.clear()
        executor.shutdownNow()
    }

    fun connectToPeer(peerId: String) {
        val peer = repository.getPeer(peerId) ?: return
        val relayUrl = peer.relayUrl?.takeIf { it.isNotBlank() }
            ?: repository.relayUrl.value.takeIf { it.isNotBlank() }
        if (relayUrl != null) {
            relayTransport.ensureConnected(relayUrl)
        }
        // The local connection is kept even when the relay is ready. It is
        // faster, and it is also the handshake that tells the friend who this
        // phone is, which the relay cannot do on its own.
        ensureLocalConnection(peer)
    }

    /**
     * Opens the local connection to a friend in the background.
     *
     * Attempts are spaced out, because a friend that is on mobile data is not
     * reachable on the local network and every attempt would only wait for
     * the timeout before it gives up.
     *
     * @param frame a message that is written over the local connection once it
     *   is open. The friend sorts out the duplicate that the relay may also
     *   deliver, because messages are kept once per message id.
     */
    private fun ensureLocalConnection(peer: PeerProfile, frame: NetworkFrame? = null) {
        val live = connections[peer.id]?.takeIf { it.isAlive }
        if (live != null) {
            if (frame != null) runCatching { live.writeFrame(frame) }
            return
        }
        // A friend that was learned over the relay has no local address yet,
        // and this phone must not look for itself.
        if (peer.host.isBlank() || peer.host == "127.0.0.1" || peer.host == "localhost") return
        val now = System.currentTimeMillis()
        val last = lastLocalAttempt[peer.id] ?: 0L
        if (now - last < LocalConnectIntervalMs) return
        lastLocalAttempt[peer.id] = now
        Log.i(TAG, "local: trying ${peer.host}:${peer.port} for ${peer.displayName}")
        executor.execute {
            runCatching {
                val connection = ensureConnection(peer)
                if (frame != null) connection.writeFrame(frame)
                Log.i(TAG, "local: connected to ${peer.displayName}")
            }.onFailure { error ->
                Log.w(TAG, "local: ${peer.displayName} was not reachable", error)
            }
        }
    }

    fun setRelayUrl(url: String) {
        relayTransport.setDefaultUrl(url)
    }

    fun sendMessage(message: ChatMessage) {
        if (Conversations.isGroup(message.peerId)) {
            sendGroupMessage(message)
            return
        }
        val peer = repository.getPeer(message.peerId)
            ?: throw IOException("This friend is no longer paired")
        val plainText = when (message.kind) {
            MessageKind.TEXT -> message.text.toByteArray(Charsets.UTF_8)
            MessageKind.IMAGE -> readMedia(message)
            MessageKind.AUDIO -> readMedia(message)
        }
        val encrypted = CryptoBox.encrypt(plainText, peer.secret)
        val frame = NetworkFrame(
            type = FrameType.MESSAGE,
            senderId = repository.identity.value.id,
            messageId = message.id,
            timestamp = message.createdAt,
            contentType = message.kind.ordinal,
            payload = encrypted,
        )
        if (!deliverFrame(peer, frame)) {
            throw IOException("The message could not be sent")
        }
    }

    /**
     * Sends one group message to every other member.
     *
     * The message is encrypted separately for each member with the secret this
     * phone already shares with that member, so a group never needs a shared
     * key and never weakens the encryption of a one-to-one chat.
     */
    private fun sendGroupMessage(message: ChatMessage) {
        val group = repository.getGroup(message.peerId)
            ?: throw IOException("This group is no longer available")
        val identity = repository.identity.value
        val plainText = when (message.kind) {
            MessageKind.TEXT -> message.text.toByteArray(Charsets.UTF_8)
            MessageKind.IMAGE -> readMedia(message)
            MessageKind.AUDIO -> readMedia(message)
        }
        val envelope = GroupCodec.encode(
            groupId = group.id,
            groupName = group.name,
            members = group.members,
            flag = GroupCodec.FlagMessage,
            content = plainText,
        )

        var delivered = 0
        var attempts = 0
        group.members.forEach { member ->
            if (member.id == identity.id) return@forEach
            val peer = repository.getPeer(member.id) ?: return@forEach
            attempts++
            val frame = NetworkFrame(
                type = FrameType.MESSAGE,
                senderId = identity.id,
                messageId = message.id,
                timestamp = message.createdAt,
                contentType = message.kind.ordinal,
                payload = CryptoBox.encrypt(envelope, peer.secret),
            )
            if (deliverFrame(peer, frame)) delivered++
        }
        if (attempts == 0 || delivered == 0) {
            throw IOException("The group could not be reached")
        }
    }

    /** Sends the invitation that puts one member into a group. */
    fun sendGroupInvite(group: GroupProfile, targetPeerId: String) {
        val peer = repository.getPeer(targetPeerId) ?: return
        val identity = repository.identity.value
        val envelope = GroupCodec.encode(
            groupId = group.id,
            groupName = group.name,
            members = group.members,
            flag = GroupCodec.FlagInvite,
            content = ByteArray(0),
        )
        val frame = NetworkFrame(
            type = FrameType.MESSAGE,
            senderId = identity.id,
            messageId = "invite-${group.id}",
            timestamp = System.currentTimeMillis(),
            contentType = MessageKind.TEXT.ordinal,
            payload = CryptoBox.encrypt(envelope, peer.secret),
        )
        deliverFrame(peer, frame)
    }

    /**
     * Hands one encrypted frame to a friend.
     *
     * An already-established local socket is preferred, then the internet
     * relay, and only a new local connection is opened as a fallback when no
     * relay is configured.
     */
    private fun deliverFrame(peer: PeerProfile, frame: NetworkFrame): Boolean {
        connections[peer.id]?.takeIf { it.isAlive }?.let { liveConnection ->
            return runCatching { liveConnection.writeFrame(frame) }.isSuccess
        }
        if (relayTransport.send(peer, frame)) {
            // The relay accepted the route, but it may still be offline. The
            // local network is tried in the background as well, so friends on
            // the same Wi-Fi are not held up by an unreachable relay.
            ensureLocalConnection(peer, frame)
            return true
        }
        return runCatching {
            val connection = ensureConnection(peer)
            connection.writeFrame(frame)
        }.isSuccess
    }

    private fun ensureConnection(peer: PeerProfile): PeerConnection {
        connections[peer.id]?.takeIf { it.isAlive }?.let { return it }

        synchronized(connectionCreationLock) {
            connections[peer.id]?.takeIf { it.isAlive }?.let { return it }
            val connection = openClientConnection(peer)
            registerConnection(peer.id, connection)
            executor.execute {
                connection.readLoop { frame, source -> handleIncomingFrame(frame, source) }
            }
            return connection
        }
    }

    private fun openClientConnection(peer: PeerProfile): PeerConnection {
        val socket = Socket()
        try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(peer.host, peer.port), 7_000)
            socket.soTimeout = 7_000

            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
            val timestamp = System.currentTimeMillis()
            val identity = repository.identity.value
            val remoteBootstrapSecret = peer.bootstrapSecret ?: peer.secret
            val pairSecret = peer.bootstrapSecret?.let { remoteGlobal ->
                CryptoBox.derivePairSecret(
                    identity.id,
                    identity.secret,
                    peer.id,
                    remoteGlobal,
                )
            } ?: peer.secret
            val encodedName = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(identity.displayName.toByteArray(Charsets.UTF_8))
            val authPayload = CryptoBox.encrypt(
                "AUTH|${identity.id}|$timestamp|${identity.secret}|$encodedName"
                    .toByteArray(Charsets.UTF_8),
                remoteBootstrapSecret,
            )
            WireProtocol.writeFrame(
                output,
                NetworkFrame(
                    type = FrameType.AUTH,
                    senderId = identity.id,
                    messageId = "",
                    timestamp = timestamp,
                    contentType = 0,
                    payload = authPayload,
                ),
            )

            val response = WireProtocol.readFrame(input)
                ?: throw IOException("The friend did not answer the connection request")
            require(response.type == FrameType.AUTH_OK && response.senderId == peer.id) {
                "The friend rejected the connection request"
            }
            val responseText = String(CryptoBox.decrypt(response.payload, pairSecret), Charsets.UTF_8)
            val responseParts = responseText.split('|')
            require(
                responseParts.size == 4 &&
                    responseParts[0] == "OK" &&
                    responseParts[1] == identity.id,
            ) {
                "The friend returned an invalid handshake"
            }
            val serverGlobalSecret = responseParts[2]
            val serverName = runCatching {
                String(Base64.getUrlDecoder().decode(responseParts[3]), Charsets.UTF_8)
            }.getOrDefault(peer.displayName)
            repository.updatePeerCredentials(
                peerId = peer.id,
                pairSecret = pairSecret,
                bootstrapSecret = serverGlobalSecret,
                displayName = serverName,
            )

            socket.soTimeout = 0
            return PeerConnection(peer.id, socket, input, output, ::handleConnectionClosed)
        } catch (error: Exception) {
            runCatching { socket.close() }
            throw error
        }
    }

    private fun acceptLoop() {
        val server = serverSocket ?: return
        while (running.get()) {
            val socket = try {
                server.accept()
            } catch (_: IOException) {
                if (running.get()) continue else break
            }

            executor.execute {
                try {
                    acceptAuthenticatedConnection(socket)
                } catch (_: Exception) {
                    runCatching { socket.close() }
                }
            }
        }
    }

    private fun acceptAuthenticatedConnection(socket: Socket) {
        socket.tcpNoDelay = true
        socket.soTimeout = 8_000
        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
        val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

        val authFrame = WireProtocol.readFrame(input)
            ?: throw IOException("Missing authentication frame")
        require(authFrame.type == FrameType.AUTH) { "Expected authentication" }

        require(authFrame.senderId != repository.identity.value.id) {
            "A device cannot authenticate as itself"
        }
        val existingPeer = repository.getPeer(authFrame.senderId)
        val authText = runCatching {
            String(CryptoBox.decrypt(authFrame.payload, repository.identity.value.secret), Charsets.UTF_8)
        }.getOrElse {
            val peerSecret = existingPeer?.secret
                ?: throw IOException("The sender is not a paired friend")
            String(CryptoBox.decrypt(authFrame.payload, peerSecret), Charsets.UTF_8)
        }
        val authParts = authText.split('|')
        require(authParts.size == 5 && authParts[1] == authFrame.senderId) {
            "Invalid authentication payload"
        }
        val authTimestamp = authParts[2].toLongOrNull() ?: 0L
        require(abs(System.currentTimeMillis() - authTimestamp) < 600_000L) {
            "Authentication request has expired"
        }
        val clientGlobalSecret = authParts[3]
        val clientName = runCatching {
            String(Base64.getUrlDecoder().decode(authParts[4]), Charsets.UTF_8)
        }.getOrDefault("Friend")
        val pairSecret = CryptoBox.derivePairSecret(
            repository.identity.value.id,
            repository.identity.value.secret,
            authFrame.senderId,
            clientGlobalSecret,
        )
        val peer = (existingPeer ?: PeerProfile(
            id = authFrame.senderId,
            displayName = clientName,
            host = socket.inetAddress.hostAddress ?: "127.0.0.1",
            port = NetworkConstants.MessagePort,
            secret = pairSecret,
        )).copy(
            displayName = clientName.ifBlank { existingPeer?.displayName ?: "Friend" },
            host = socket.inetAddress.hostAddress ?: existingPeer?.host ?: "127.0.0.1",
            secret = pairSecret,
            bootstrapSecret = clientGlobalSecret,
            lastSeenAt = System.currentTimeMillis(),
        )
        repository.upsertPeer(peer)

        val identity = repository.identity.value
        val encodedServerName = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(identity.displayName.toByteArray(Charsets.UTF_8))
        val responsePayload = CryptoBox.encrypt(
            "OK|${authFrame.senderId}|${identity.secret}|$encodedServerName"
                .toByteArray(Charsets.UTF_8),
            pairSecret,
        )
        WireProtocol.writeFrame(
            output,
            NetworkFrame(
                type = FrameType.AUTH_OK,
                senderId = identity.id,
                messageId = "",
                timestamp = System.currentTimeMillis(),
                contentType = 0,
                payload = responsePayload,
            ),
        )

        socket.soTimeout = 0
        val connection = PeerConnection(peer.id, socket, input, output, ::handleConnectionClosed)
        registerConnection(peer.id, connection)
        connection.readLoop { frame, source -> handleIncomingFrame(frame, source) }
    }

    private fun handleIncomingFrame(frame: NetworkFrame, connection: PeerConnection?) {
        // An introduction may come from a phone that is not a peer yet, so it
        // is answered before the peer list is consulted.
        if (frame.type == FrameType.AUTH) {
            handleIntroduction(frame)
            return
        }
        if (frame.type == FrameType.AUTH_OK) {
            handleIntroductionReply(frame)
            return
        }
        val peer = repository.getPeer(frame.senderId) ?: return
        try {
            when (frame.type) {
                FrameType.MESSAGE -> {
                    val plainText = CryptoBox.decrypt(frame.payload, peer.secret)
                    val envelope = GroupCodec.decode(plainText)
                    if (envelope != null) {
                        handleGroupFrame(frame, envelope, peer, connection)
                        return
                    }
                    val kind = MessageKind.entries.getOrNull(frame.contentType) ?: return
                    val incoming = ChatMessage(
                        id = frame.messageId,
                        peerId = frame.senderId,
                        senderId = frame.senderId,
                        recipientId = repository.identity.value.id,
                        kind = kind,
                        text = if (kind == MessageKind.TEXT) String(plainText, Charsets.UTF_8) else "",
                        createdAt = frame.timestamp,
                        deliveryState = DeliveryState.DELIVERED,
                    )

                    if (kind == MessageKind.TEXT) {
                        repository.receiveIncoming(incoming)
                    } else {
                        scope.launch {
                            val extension = if (kind == MessageKind.IMAGE) "jpg" else "m4a"
                            val file = repository.mediaStorage.saveReceived(frame.messageId, plainText, extension)
                            val durationMs = if (kind == MessageKind.AUDIO) {
                                readAudioDuration(file.absolutePath)
                            } else {
                                0L
                            }
                            repository.receiveIncoming(
                                incoming.copy(
                                    mediaPath = file.absolutePath,
                                    durationMs = durationMs,
                                ),
                            )
                        }
                    }

                    sendAcknowledgement(frame, peer, connection)
                }

                FrameType.DELIVERY_ACK -> {
                    val acknowledgement = String(CryptoBox.decrypt(frame.payload, peer.secret), Charsets.UTF_8)
                    if (acknowledgement == "ACK") {
                        repository.markDelivery(frame.messageId, DeliveryState.DELIVERED)
                    }
                }

                FrameType.AUTH, FrameType.AUTH_OK -> Unit
            }
        } catch (_: Exception) {
            connection?.close()
        }
    }

    /**
     * Handles an introduction that arrived over the relay.
     *
     * The sender encrypts the introduction with this phone's own secret, so
     * only the friend that holds this secret can introduce itself. That is the
     * same check the local handshake makes, and the same pair is derived from
     * it, so both sides end up with the same key.
     */
    private fun handleIntroduction(frame: NetworkFrame) {
        val identity = repository.identity.value
        val text = runCatching {
            String(CryptoBox.decrypt(frame.payload, identity.secret), Charsets.UTF_8)
        }.getOrNull() ?: return
        val parts = text.split('|')
        if (parts.size != 5 || parts[0] != "AUTH" || parts[1] != frame.senderId) return
        val timestamp = parts[2].toLongOrNull() ?: return
        if (abs(System.currentTimeMillis() - timestamp) >= 600_000L) return

        val senderGlobalSecret = parts[3]
        val senderName = runCatching {
            String(Base64.getUrlDecoder().decode(parts[4]), Charsets.UTF_8)
        }.getOrDefault("Friend")
        val pairSecret = CryptoBox.derivePairSecret(
            identity.id,
            identity.secret,
            frame.senderId,
            senderGlobalSecret,
        )
        val existing = repository.getPeer(frame.senderId)
        val peer = (existing ?: PeerProfile(
            id = frame.senderId,
            displayName = senderName,
            host = "127.0.0.1",
            port = NetworkConstants.MessagePort,
            secret = pairSecret,
        )).copy(
            displayName = senderName.ifBlank { existing?.displayName ?: "Friend" },
            secret = pairSecret,
            bootstrapSecret = senderGlobalSecret,
            lastSeenAt = System.currentTimeMillis(),
            relayUrl = existing?.relayUrl
                ?: repository.relayUrl.value.takeIf { it.isNotBlank() },
        )
        repository.upsertPeer(peer)

        // The answer carries this phone's own secret back, so the sender can
        // learn the name and the secret of the friend it just introduced
        // itself to.
        val encodedName = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(identity.displayName.toByteArray(Charsets.UTF_8))
        val response = CryptoBox.encrypt(
            "OK|${frame.senderId}|${identity.secret}|$encodedName".toByteArray(Charsets.UTF_8),
            pairSecret,
        )
        relayTransport.send(
            peer,
            NetworkFrame(
                type = FrameType.AUTH_OK,
                senderId = identity.id,
                messageId = "",
                timestamp = System.currentTimeMillis(),
                contentType = 0,
                payload = response,
            ),
        )
    }

    /**
     * Handles the answer to an introduction that was sent over the relay.
     *
     * The friend confirms the pair and returns its own secret, so both sides
     * know the same key from now on.
     */
    private fun handleIntroductionReply(frame: NetworkFrame) {
        val identity = repository.identity.value
        val peer = repository.getPeer(frame.senderId) ?: return
        val text = runCatching {
            String(CryptoBox.decrypt(frame.payload, peer.secret), Charsets.UTF_8)
        }.getOrNull() ?: return
        val parts = text.split('|')
        if (parts.size != 4 || parts[0] != "OK" || parts[1] != identity.id) return
        val friendGlobalSecret = parts[2]
        val friendName = runCatching {
            String(Base64.getUrlDecoder().decode(parts[3]), Charsets.UTF_8)
        }.getOrDefault(peer.displayName)
        val pairSecret = CryptoBox.derivePairSecret(
            identity.id,
            identity.secret,
            peer.id,
            friendGlobalSecret,
        )
        repository.updatePeerCredentials(
            peerId = peer.id,
            pairSecret = pairSecret,
            bootstrapSecret = friendGlobalSecret,
            displayName = friendName,
        )
    }

    /**
     * Handles a message that belongs to a group.
     *
     * The envelope is read only after the payload was decrypted with the secret
     * that this phone shares with the sender, so a group message is as private
     * as a one-to-one message.
     */
    private fun handleGroupFrame(
        frame: NetworkFrame,
        envelope: GroupCodec.Envelope,
        peer: PeerProfile,
        connection: PeerConnection?,
    ) {
        val identity = repository.identity.value
        val conversationId = Conversations.groupConversationId(envelope.groupId)

        if (envelope.flag == GroupCodec.FlagInvite) {
            val group = GroupProfile(
                id = envelope.groupId,
                name = envelope.groupName,
                members = envelope.members,
                createdBy = frame.senderId,
                createdAt = frame.timestamp,
            )
            if (repository.applyGroupInvite(group)) {
                repository.receiveIncoming(
                    ChatMessage(
                        id = frame.messageId,
                        peerId = conversationId,
                        senderId = frame.senderId,
                        recipientId = identity.id,
                        kind = MessageKind.TEXT,
                        text = "${peer.displayName} started the group \"${group.name}\".",
                        createdAt = frame.timestamp,
                        deliveryState = DeliveryState.DELIVERED,
                    ),
                )
            }
            sendAcknowledgement(frame, peer, connection)
            return
        }

        // A message may arrive before the invitation does, so the group is
        // created from the envelope when it is still unknown.
        if (repository.getGroup(conversationId) == null) {
            if (envelope.members.none { it.id == identity.id }) return
            repository.applyGroupInvite(
                GroupProfile(
                    id = envelope.groupId,
                    name = envelope.groupName,
                    members = envelope.members,
                    createdBy = frame.senderId,
                    createdAt = frame.timestamp,
                ),
            )
        }

        val kind = MessageKind.entries.getOrNull(frame.contentType) ?: return
        if (kind == MessageKind.TEXT) {
            repository.receiveIncoming(
                ChatMessage(
                    id = frame.messageId,
                    peerId = conversationId,
                    senderId = frame.senderId,
                    recipientId = identity.id,
                    kind = kind,
                    text = String(envelope.content, Charsets.UTF_8),
                    createdAt = frame.timestamp,
                    deliveryState = DeliveryState.DELIVERED,
                ),
            )
        } else {
            scope.launch {
                val extension = if (kind == MessageKind.IMAGE) "jpg" else "m4a"
                val file = repository.mediaStorage.saveReceived(frame.messageId, envelope.content, extension)
                val durationMs = if (kind == MessageKind.AUDIO) {
                    readAudioDuration(file.absolutePath)
                } else {
                    0L
                }
                repository.receiveIncoming(
                    ChatMessage(
                        id = frame.messageId,
                        peerId = conversationId,
                        senderId = frame.senderId,
                        recipientId = identity.id,
                        kind = kind,
                        mediaPath = file.absolutePath,
                        durationMs = durationMs,
                        createdAt = frame.timestamp,
                        deliveryState = DeliveryState.DELIVERED,
                    ),
                )
            }
        }
        sendAcknowledgement(frame, peer, connection)
    }

    private fun sendAcknowledgement(
        frame: NetworkFrame,
        peer: PeerProfile,
        connection: PeerConnection?,
    ) {
        val acknowledgement = CryptoBox.encrypt(
            "ACK".toByteArray(Charsets.UTF_8),
            peer.secret,
        )
        val acknowledgementFrame = NetworkFrame(
            type = FrameType.DELIVERY_ACK,
            senderId = repository.identity.value.id,
            messageId = frame.messageId,
            timestamp = System.currentTimeMillis(),
            contentType = 0,
            payload = acknowledgement,
        )
        if (connection != null) {
            connection.writeFrame(acknowledgementFrame)
        } else {
            relayTransport.send(peer, acknowledgementFrame)
        }
    }

    private fun registerConnection(peerId: String, connection: PeerConnection) {
        allConnections += connection
        connections[peerId] = connection
        repository.setPeerConnected(peerId, true)
    }

    private fun handleConnectionClosed(connection: PeerConnection) {
        allConnections.remove(connection)
        connections.remove(connection.peerId, connection)
        if (connections[connection.peerId]?.isAlive != true) {
            repository.setPeerConnected(connection.peerId, false)
        }
    }

    private fun readMedia(message: ChatMessage): ByteArray {
        val path = message.mediaPath ?: throw IOException("Message has no media file")
        val file = java.io.File(path)
        if (!file.exists()) throw IOException("Media file is missing")
        if (file.length() > NetworkConstants.MaxPlaintextBytes) throw IOException("Media file is too large")
        return file.readBytes()
    }

    private fun readAudioDuration(path: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun discoverySendLoop() {
        val socket = DatagramSocket()
        discoverySocket = socket
        try {
            while (running.get()) {
                val identity = repository.identity.value
                val encodedName = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(identity.displayName.toByteArray(Charsets.UTF_8))
                val payload = "FLD|${identity.id}|$encodedName|${NetworkConstants.MessagePort}"
                    .toByteArray(Charsets.UTF_8)
                runCatching {
                    socket.broadcast = true
                    val destinations = broadcastAddresses()
                    destinations.forEach { address ->
                        socket.send(DatagramPacket(payload, payload.size, address, NetworkConstants.DiscoveryPort))
                    }
                }
                Thread.sleep(NetworkConstants.DiscoveryIntervalMs)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun discoveryReceiveLoop() {
        val socket = DatagramSocket(null).apply {
            reuseAddress = true
            bind(InetSocketAddress(NetworkConstants.DiscoveryPort))
        }
        discoverySocket = socket
        val buffer = ByteArray(1_024)

        try {
            while (running.get()) {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                val parts = String(packet.data, 0, packet.length, Charsets.UTF_8).split('|')
                if (parts.size != 4 || parts[0] != "FLD") continue

                val deviceId = parts[1]
                val name = runCatching {
                    String(Base64.getUrlDecoder().decode(parts[2]), Charsets.UTF_8)
                }.getOrDefault("Friend")
                val port = parts[3].toIntOrNull() ?: continue
                repository.onNearbyDevice(
                    NearbyDevice(
                        id = deviceId,
                        displayName = name,
                        host = packet.address.hostAddress ?: continue,
                        port = port,
                        lastSeenAt = System.currentTimeMillis(),
                    ),
                )
            }
        } catch (_: SocketTimeoutException) {
            // The socket is closed when the service stops.
        } catch (_: Exception) {
            // Discovery is best-effort; direct pairing still works without it.
        }
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val addresses = LinkedHashSet<InetAddress>()
        runCatching { addresses += InetAddress.getByName("255.255.255.255") }
        runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
                .forEach { networkInterface ->
                    networkInterface.interfaceAddresses?.toList().orEmpty()
                        .mapNotNull { it.broadcast }
                        .filterIsInstance<Inet4Address>()
                        .forEach { addresses += it }
                }
        }
        return addresses.toList()
    }

    private class PeerConnection(
        val peerId: String,
        private val socket: Socket,
        private val input: DataInputStream,
        private val output: DataOutputStream,
        private val onClosed: (PeerConnection) -> Unit,
    ) : Closeable {
        private val writeLock = Any()
        private val closed = AtomicBoolean(false)

        val isAlive: Boolean
            get() = !closed.get() && !socket.isClosed && socket.isConnected

        fun writeFrame(frame: NetworkFrame) {
            synchronized(writeLock) {
                if (closed.get()) throw IOException("Connection is closed")
                WireProtocol.writeFrame(output, frame)
            }
        }

        fun readLoop(handler: (NetworkFrame, PeerConnection) -> Unit) {
            try {
                while (!closed.get()) {
                    val frame = WireProtocol.readFrame(input) ?: break
                    handler(frame, this)
                }
            } catch (_: Exception) {
                // The connection ended; the service will reconnect on the next message.
            } finally {
                close()
            }
        }

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            runCatching { socket.close() }
            runCatching { onClosed(this) }
        }
    }

    private companion object {
        private const val TAG = "FlashLinkLocal"
        /** How long the app waits before it tries a local connection again. */
        const val LocalConnectIntervalMs = 30_000L
    }
}
