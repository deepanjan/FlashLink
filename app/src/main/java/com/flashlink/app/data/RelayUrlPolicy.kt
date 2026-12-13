package com.flashlink.app.data

import com.flashlink.app.network.NetworkConstants

/**
 * Decides which relay address the app uses when it starts.
 *
 * The rule is small enough to live on its own, so it can be checked without an
 * Android context.
 */
internal object RelayUrlPolicy {
    /**
     * Picks the address to use.
     *
     * @param stored the saved address, or null when the user never saved one
     * @return the address to use, or an empty string for local network only
     */
    fun resolve(stored: String?): String {
        if (stored == null) {
            // The user has never opened the relay setting, so the relay that
            // ships with the app is used.
            return NetworkConstants.DefaultRelayUrl
        }
        val clean = stored.trim()
        if (clean.isEmpty()) {
            // The field was cleared on purpose, which means local network only.
            return ""
        }
        if (isTemporaryTunnel(clean)) {
            // A Quick Tunnel is gone as soon as it restarts, so pointing at it
            // would leave the phone with no way to reach friends.
            return NetworkConstants.DefaultRelayUrl
        }
        return clean
    }

    /** A Cloudflare Quick Tunnel host dies with the process that created it. */
    fun isTemporaryTunnel(url: String): Boolean =
        url.contains(".trycloudflare.com", ignoreCase = true)
}
