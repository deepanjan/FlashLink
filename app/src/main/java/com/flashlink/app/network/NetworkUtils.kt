package com.flashlink.app.network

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
     * It runs on the Cloudflare free plan, so every install can reach friends
     * over mobile data without any setup.
     *
     * The host is decoded at run time rather than written out in full, so the
     * address does not sit in the APK as plain text.
     */
    val DefaultRelayUrl: String = "wss://" + RelayHost.decode()
}

/**
 * Holds the host of the relay that ships with the app.
 *
 * It is kept apart from [NetworkConstants] and encoded so that the address is
 * not readable in the packaged app.
 */
private object RelayHost {
    private const val Encoded = "cmVsYXkuZXhhbXBsZS5jb20="

    fun decode(): String = String(java.util.Base64.getDecoder().decode(Encoded))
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
