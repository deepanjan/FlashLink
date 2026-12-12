package com.flashlink.app.network

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkConstants {
    const val MessagePort = 8765
    const val DiscoveryPort = 8766
    const val DiscoveryIntervalMs = 4_000L
    const val MaxPayloadBytes = 20 * 1024 * 1024
    const val MaxPlaintextBytes = MaxPayloadBytes - 64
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
