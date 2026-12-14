package com.flashlink.app.network

import com.flashlink.app.BuildConfig
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkConstants {
    const val MessagePort = 8765
    const val DiscoveryPort = 8766
    const val DiscoveryIntervalMs = 4_000L
    const val MaxPayloadBytes = 20 * 1024 * 1024
    const val MaxPlaintextBytes = MaxPayloadBytes - 64

    /** A voice note may run for two minutes at most. */
    const val MaxVoiceNoteMs = 120_000L

    /**
     * The relay that ships with the app.
     *
     * The host is put into the app when it is built and is not part of this
     * source tree, so a copy of the source never names the server. The same is
     * true of the key that opens the relay.
     *
     * A build without the host has no relay and talks over the local network
     * only, which is the safe answer for anybody who builds this source
     * themselves.
     */
    val DefaultRelayUrl: String = RelayHost.decode(BuildConfig.RelayHostEncoded)
        .let { host -> if (host.isBlank()) "" else "wss://$host" }
}

/**
 * Reads the relay host out of the value the build put into the app.
 */
private object RelayHost {
    fun decode(encoded: String): String = runCatching {
        String(java.util.Base64.getDecoder().decode(encoded))
    }.getOrDefault("")
}

object NetworkUtils {
    fun localIpv4Address(): String? {
        val interfaces = runCatching {
            NetworkInterface.getNetworkInterfaces()
                ?.toList()
                .orEmpty()
        }.getOrDefault(emptyList())

        val candidates = interfaces.asSequence()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { it.inetAddresses.toList().asSequence() }
            .filterIsInstance<Inet4Address>()
            .filterNot { it.isLoopbackAddress || it.isAnyLocalAddress }
            .toList()

        return candidates.firstOrNull { it.isSiteLocalAddress }?.hostAddress
            ?: candidates.firstOrNull()?.hostAddress
    }
}
