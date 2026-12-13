package com.flashlink.app.network

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkConstants {
    const val MessagePort = 8765
    const val DiscoveryPort = 8766
    const val DiscoveryIntervalMs = 4_000L
    const val MaxPayloadBytes = 20 * 1024 * 1024
    const val MaxPlaintextBytes = MaxPayloadBytes - 64

    /**
     * The relay that ships with the app.
     *
     * It runs on the Cloudflare free plan, so every install can reach friends
     * over mobile data without any setup. The user can replace it in Settings,
     * and clearing the field there switches the app back to LAN only.
     */
    const val DefaultRelayUrl = "wss://relay-address-kept-private"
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
