package com.flashlink.app.network

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException

internal enum class FrameType(val code: Int) {
    AUTH(1),
    AUTH_OK(2),
    MESSAGE(3),
    DELIVERY_ACK(4);

    companion object {
        fun fromCode(code: Int): FrameType? = entries.firstOrNull { it.code == code }
    }
}

internal data class NetworkFrame(
    val type: FrameType,
    val senderId: String,
    val messageId: String,
    val timestamp: Long,
    val contentType: Int,
    val payload: ByteArray,
)

internal object WireProtocol {
    private const val Magic = 0x464C4B31 // FLK1
    private const val Version = 1

    fun writeFrame(output: DataOutputStream, frame: NetworkFrame) {
        output.writeInt(Magic)
        output.writeByte(Version)
        output.writeByte(frame.type.code)
        output.writeUTF(frame.senderId)
        output.writeUTF(frame.messageId)
        output.writeLong(frame.timestamp)
        output.writeInt(frame.contentType)
        output.writeInt(frame.payload.size)
        output.write(frame.payload)
        output.flush()
    }

    fun readFrame(input: DataInputStream): NetworkFrame? {
        return try {
            if (input.readInt() != Magic) return null
            val version = input.readUnsignedByte()
            require(version == Version) { "Unsupported FlashLink protocol version" }
            val type = FrameType.fromCode(input.readUnsignedByte()) ?: return null
            val senderId = input.readUTF()
            val messageId = input.readUTF()
            val timestamp = input.readLong()
            val contentType = input.readInt()
            val payloadLength = input.readInt()
            require(payloadLength in 0..NetworkConstants.MaxPayloadBytes) {
                "FlashLink payload is too large"
            }
            val payload = ByteArray(payloadLength)
            input.readFully(payload)
            NetworkFrame(type, senderId, messageId, timestamp, contentType, payload)
        } catch (_: EOFException) {
            null
        }
    }

    fun encodeFrame(frame: NetworkFrame): ByteArray {
        val output = ByteArrayOutputStream()
        writeFrame(DataOutputStream(output), frame)
        return output.toByteArray()
    }

    fun decodeFrame(bytes: ByteArray): NetworkFrame? =
        runCatching { readFrame(DataInputStream(ByteArrayInputStream(bytes))) }.getOrNull()
}
