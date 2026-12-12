package com.flashlink.app.data

import kotlinx.serialization.Serializable

@Serializable
enum class MessageKind {
    TEXT,
    IMAGE,
    AUDIO,
}

@Serializable
enum class DeliveryState {
    SENDING,
    SENT,
    DELIVERED,
    FAILED,
}

@Serializable
data class DeviceIdentity(
    val id: String,
    val displayName: String,
    val secret: String,
)

@Serializable
data class PeerProfile(
    val id: String,
    val displayName: String,
    val host: String,
    val port: Int,
    val secret: String,
    val bootstrapSecret: String? = null,
    val lastSeenAt: Long = 0L,
)

@Serializable
data class NearbyDevice(
    val id: String,
    val displayName: String,
    val host: String,
    val port: Int,
    val lastSeenAt: Long = 0L,
)

@Serializable
data class PairingInvite(
    val version: Int = 1,
    val deviceId: String,
    val deviceName: String,
    val host: String,
    val port: Int,
    val secret: String,
)

@Serializable
data class ChatMessage(
    val id: String,
    val peerId: String,
    val senderId: String,
    val recipientId: String,
    val kind: MessageKind,
    val text: String = "",
    val mediaPath: String? = null,
    val durationMs: Long = 0L,
    val createdAt: Long,
    val deliveryState: DeliveryState,
)
