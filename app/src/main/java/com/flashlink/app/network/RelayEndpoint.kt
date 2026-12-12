package com.flashlink.app.network

import java.net.URI

/** Validates and normalizes WebSocket relay endpoints used by the Android client. */
object RelayEndpoint {
    fun normalize(rawUrl: String): String? {
        val clean = rawUrl.trim().trimEnd('/')
        if (clean.isBlank()) return null

        val uri = runCatching { URI(clean) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "ws" && scheme != "wss") return null
        if (uri.host.isNullOrBlank()) return null
        if (uri.userInfo != null || uri.fragment != null) return null
        return clean
    }

    /** Accepts the common URL forms people type in Settings and converts them to WebSocket URLs. */
    fun fromUserInput(rawUrl: String): String? {
        val clean = rawUrl.trim().trimEnd('/')
        if (clean.isBlank()) return null

        val candidate = when {
            clean.startsWith("https://", ignoreCase = true) ->
                "wss://" + clean.substringAfter("https://")
            clean.startsWith("http://", ignoreCase = true) ->
                "ws://" + clean.substringAfter("http://")
            clean.contains("://") -> clean
            else -> "wss://$clean"
        }
        return normalize(candidate)
    }
}
