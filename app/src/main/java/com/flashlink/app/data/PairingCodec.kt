package com.flashlink.app.data

import android.net.Uri
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64

object PairingCodec {
    private const val Prefix = "FL1."
    private const val LinkPrefix = "flashlink://pair"

    private val json = Json {
        ignoreUnknownKeys = true
        // Empty fields are left out of the code. A code that carries only what
        // is really needed is shorter, and a shorter code means a QR with fewer
        // squares, which the other phone's camera reads more easily. Codes from
        // older versions, which spell out every field, still read fine.
        encodeDefaults = false
    }

    fun encode(invite: PairingInvite): String {
        val payload = json.encodeToString(invite).toByteArray(Charsets.UTF_8)
        return Prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(payload)
    }

    fun decode(rawCode: String): PairingInvite {
        val trimmed = rawCode.trim()
        require(trimmed.isNotEmpty()) { "Pairing code is empty" }

        val code = when {
            trimmed.startsWith(LinkPrefix, ignoreCase = true) ->
                Uri.parse(trimmed).getQueryParameter("code")
                    ?: throw IllegalArgumentException("Pairing link does not contain a code")

            else -> trimmed
        }

        require(code.startsWith(Prefix)) { "This is not a FlashLink pairing code" }
        val encoded = code.removePrefix(Prefix)
        val decoded = runCatching {
            String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8)
        }.getOrElse { throw IllegalArgumentException("Pairing code is damaged") }

        val invite = runCatching {
            json.decodeFromString<PairingInvite>(decoded)
        }.getOrElse { throw IllegalArgumentException("Pairing code is not supported") }

        require(invite.version == 1) { "Unsupported pairing code version" }
        require(invite.deviceId.isNotBlank()) { "Pairing code has no device ID" }
        require(invite.port in 1..65535) { "Pairing code has an invalid port" }
        require(runCatching { Base64.getUrlDecoder().decode(invite.secret) }.getOrNull()?.size == 32) {
            "Pairing code has an invalid security key"
        }
        invite.relayUrl?.trim()?.takeIf { it.isNotBlank() }?.let { relayUrl ->
            require(relayUrl.startsWith("ws://") || relayUrl.startsWith("wss://")) {
                "Pairing code has an invalid relay URL"
            }
            require(
                runCatching {
                    Base64.getUrlDecoder().decode(invite.relayInbox.orEmpty())
                }.getOrNull()?.size == 32,
            ) {
                "Pairing code has an invalid relay inbox"
            }
        }
        return invite
    }

    fun shareLink(invite: PairingInvite): String =
        "$LinkPrefix?code=${Uri.encode(encode(invite))}"
}
