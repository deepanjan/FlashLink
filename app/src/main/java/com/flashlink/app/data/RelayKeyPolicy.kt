package com.flashlink.app.data

/**
 * Decides which relay may see the key of the built-in relay.
 *
 * The key belongs to the relay that ships with the app. A relay that the
 * user points the app at is somebody else's server and must never receive
 * it.
 */
internal object RelayKeyPolicy {
    /**
     * The key to send to a relay, if that relay may have it.
     *
     * @param url the relay the app is about to use
     * @param builtInUrl the relay that ships with the app
     * @param key the key of the built-in relay
     * @return the key, or null when this relay must not see it
     */
    fun keyFor(url: String, builtInUrl: String, key: String): String? {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty()) return null
        val cleanBuiltIn = builtInUrl.trim()
        if (cleanBuiltIn.isEmpty()) return null
        return if (hostOf(url) == hostOf(cleanBuiltIn)) cleanKey else null
    }

    /** The host and the port of a relay address, without the scheme. */
    private fun hostOf(url: String): String = url
        .substringAfter("://", url)
        .trim()
        .trimEnd('/')
        .lowercase()
}
