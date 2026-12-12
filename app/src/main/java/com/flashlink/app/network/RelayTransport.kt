package com.flashlink.app.network

import com.flashlink.app.data.AppRepository
import com.flashlink.app.data.PeerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.time.Duration
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal class RelayTransport(
    private val repository: AppRepository,
    private val onFrame: (NetworkFrame) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(Duration.ofSeconds(15))
        .readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
        .writeTimeout(Duration.ofSeconds(30))
        .pingInterval(Duration.ofSeconds(20))
        .build()
    private val connections = ConcurrentHashMap<String, RelayConnection>()
    private val readyUrls = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var defaultUrl: String? = null
    @Volatile private var stopped = false

    fun start() {
        stopped = false
        val normalized = normalizeRelayUrl(repository.relayUrl.value)
        defaultUrl = normalized
        if (normalized != null) ensureConnected(normalized)
    }

    fun setDefaultUrl(url: String) {
        val normalized = normalizeRelayUrl(url)
        if (normalized == null) {
            val previous = defaultUrl
            defaultUrl = null
            if (previous != null) {
                connections.remove(previous)?.close()
            }
            return
        }
        defaultUrl = normalized
        ensureConnected(normalized)
    }

    fun ensureConnected(rawUrl: String) {
        if (stopped) return
        val url = normalizeRelayUrl(rawUrl) ?: return
        connections.computeIfAbsent(url) { RelayConnection(url) }.connect()
    }

    fun send(peer: PeerProfile, frame: NetworkFrame): Boolean {
        val targetUrl = peer.relayUrl?.takeIf { it.isNotBlank() }
            ?: repository.relayUrl.value.takeIf { it.isNotBlank() }
            ?: return false
        val normalizedUrl = normalizeRelayUrl(targetUrl) ?: return false
        val targetBytes = resolveTargetInbox(peer) ?: return false
        if (targetBytes.size != InboxSize) return false

        val connection = connections.computeIfAbsent(normalizedUrl) { RelayConnection(normalizedUrl) }
        val route = buildRoute(
            targetInbox = targetBytes,
            frame = frame,
            queueable = frame.type == FrameType.MESSAGE,
        )
        return connection.send(route)
    }

    /** True when the relay currently has a live, registered connection for this peer. */
    fun isLive(peer: PeerProfile): Boolean {
        val targetUrl = peer.relayUrl?.takeIf { it.isNotBlank() }
            ?: repository.relayUrl.value.takeIf { it.isNotBlank() }
            ?: return false
        val normalizedUrl = normalizeRelayUrl(targetUrl) ?: return false
        return connections[normalizedUrl]?.isConnected() == true
    }

    fun stop() {
        stopped = true
        connections.values.forEach { it.close() }
        connections.clear()
        readyUrls.clear()
        repository.setRelayConnected(false)
        scope.cancel()
    }

    private fun updateReady(url: String, ready: Boolean) {
        if (ready) readyUrls += url else readyUrls -= url
        repository.setRelayConnected(readyUrls.isNotEmpty())
    }

    private inner class RelayConnection(
        private val url: String,
    ) : WebSocketListener() {
        private val inbox = decodeBase64(repository.relayInbox())
        private val token = decodeBase64(repository.relayToken)
        private val pending = ConcurrentLinkedQueue<ByteArray>()
        private val pendingBytes = AtomicLong(0)
        private val connected = AtomicBoolean(false)
        private val connecting = AtomicBoolean(false)
        private val reconnectScheduled = AtomicBoolean(false)
        private val closed = AtomicBoolean(false)
        private val socket = AtomicReference<WebSocket?>(null)

        fun isConnected(): Boolean = connected.get() && socket.get() != null

        fun connect() {
            if (closed.get() || stopped || connected.get()) return
            if (!connecting.compareAndSet(false, true)) return
            val request = Request.Builder()
                .url(toHttpUrl(url))
                .build()
            runCatching { client.newWebSocket(request, this) }
                .onSuccess { socket.set(it) }
                .onFailure {
                    connecting.set(false)
                    scheduleReconnect()
                }
        }

        fun send(route: ByteArray): Boolean {
            if (closed.get()) return false
            val activeSocket = socket.get()
            if (connected.get() && activeSocket != null) {
                if (activeSocket.send(route.toByteString())) return true
            }
            if (!enqueue(route)) return false
            connect()
            return true
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            socket.set(webSocket)
            val inboxBytes = inbox
            val tokenBytes = token
            if (inboxBytes == null || tokenBytes == null || inboxBytes.size != InboxSize || tokenBytes.size != InboxSize) {
                webSocket.close(1008, "Invalid relay identity")
                return
            }
            val register = ByteArray(2 + InboxSize + InboxSize)
            register[0] = ProtocolVersion
            register[1] = ClientRegister
            inboxBytes.copyInto(register, 2)
            tokenBytes.copyInto(register, 2 + InboxSize)
            if (!webSocket.send(register.toByteString())) {
                webSocket.close(1011, "Could not register")
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            // The relay protocol is binary. Text frames are reserved for future diagnostics.
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            val data = bytes.toByteArray()
            if (data.size < 2 || data[0] != ProtocolVersion) return
            when (data[1]) {
                ServerReady -> {
                    connecting.set(false)
                    connected.set(true)
                    updateReady(url, true)
                    flushPending(webSocket)
                }

                ServerRoute -> parseIncomingRoute(data)?.let(onFrame)
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, reason)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            markDisconnected()
        }

        override fun onFailure(webSocket: WebSocket, throwable: Throwable, response: Response?) {
            markDisconnected()
        }

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            socket.getAndSet(null)?.close(1000, "Relay stopped")
            connected.set(false)
            pending.clear()
            pendingBytes.set(0)
            updateReady(url, false)
        }

        private fun markDisconnected() {
            socket.set(null)
            connecting.set(false)
            if (connected.compareAndSet(true, false)) {
                updateReady(url, false)
            }
            scheduleReconnect()
        }

        private fun scheduleReconnect() {
            if (closed.get() || stopped) return
            if (!reconnectScheduled.compareAndSet(false, true)) return
            scope.launch {
                delay(5_000L)
                reconnectScheduled.set(false)
                connect()
            }
        }

        private fun enqueue(route: ByteArray): Boolean {
            while (pending.size >= MaxPendingFrames ||
                pendingBytes.get() + route.size > MaxPendingBytes
            ) {
                val removed = pending.poll() ?: break
                pendingBytes.addAndGet(-removed.size.toLong())
            }
            if (route.size > MaxPendingBytes) return false
            pending.add(route)
            pendingBytes.addAndGet(route.size.toLong())
            return true
        }

        private fun flushPending(webSocket: WebSocket) {
            while (connected.get()) {
                val route = pending.poll() ?: break
                pendingBytes.addAndGet(-route.size.toLong())
                if (!webSocket.send(route.toByteString())) {
                    pending.add(route)
                    pendingBytes.addAndGet(route.size.toLong())
                    break
                }
            }
        }
    }

    companion object {
        private const val ProtocolVersion = 1.toByte()
        private const val ClientRegister = 1.toByte()
        private const val ClientRoute = 2.toByte()
        private const val ServerReady = 0x81.toByte()
        private const val ServerRoute = 0x82.toByte()
        private const val InboxSize = 32
        private const val MaxPendingFrames = 64
        private const val MaxPendingBytes = 24L * 1024L * 1024L

        internal fun normalizeRelayUrl(rawUrl: String): String? =
            RelayEndpoint.normalize(rawUrl)

        private fun toHttpUrl(url: String): String = when {
            url.startsWith("wss://", ignoreCase = true) ->
                "https://" + url.substringAfter("wss://")

            url.startsWith("ws://", ignoreCase = true) ->
                "http://" + url.substringAfter("ws://")

            else -> url
        }

        private fun decodeBase64(value: String): ByteArray? = runCatching {
            Base64.getUrlDecoder().decode(value)
        }.getOrNull()

        /**
         * The friend's inbox can be taken from the pairing code, or derived locally from the
         * friend's device id and shared device secret so older pairing codes keep working.
         */
        private fun resolveTargetInbox(peer: PeerProfile): ByteArray? {
            peer.relayInbox?.let { shared ->
                decodeBase64(shared)?.let { return it }
            }
            val friendSecret = peer.bootstrapSecret ?: return null
            return decodeBase64(
                CryptoBox.deriveRelayInbox(peer.id, friendSecret),
            )
        }

        private fun buildRoute(
            targetInbox: ByteArray,
            frame: NetworkFrame,
            queueable: Boolean,
        ): ByteArray {
            val encodedFrame = WireProtocol.encodeFrame(frame)
            val route = ByteArray(2 + 1 + InboxSize + 4 + encodedFrame.size)
            route[0] = ProtocolVersion
            route[1] = ClientRoute
            route[2] = if (queueable) 1 else 0
            targetInbox.copyInto(route, 3)
            val length = encodedFrame.size
            route[35] = (length ushr 24).toByte()
            route[36] = (length ushr 16).toByte()
            route[37] = (length ushr 8).toByte()
            route[38] = length.toByte()
            encodedFrame.copyInto(route, 39)
            return route
        }

        private fun parseIncomingRoute(data: ByteArray): NetworkFrame? {
            val headerSize = 2 + 1 + InboxSize + 4
            if (data.size < headerSize) return null
            val length = ((data[35].toInt() and 0xff) shl 24) or
                ((data[36].toInt() and 0xff) shl 16) or
                ((data[37].toInt() and 0xff) shl 8) or
                (data[38].toInt() and 0xff)
            if (length < 0 || length > NetworkConstants.MaxPayloadBytes + 1024) return null
            if (data.size < headerSize + length) return null
            return WireProtocol.decodeFrame(data.copyOfRange(headerSize, headerSize + length))
        }
    }
}
