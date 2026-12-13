package com.flashlink.app.data

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

/**
 * The envelope that carries a group message.
 *
 * A one-to-one message is still sent as the plain content, so an older build
 * of FlashLink keeps working with a newer one. Only group traffic uses the
 * envelope, and it is detected by its magic bytes. The envelope sits inside
 * the ordinary end-to-end encrypted payload, so it is readable only by the
 * member it was encrypted for.
 *
 * Layout:
 *
 * ```
 * "FLG1GRP1"  8 bytes  magic
 * flag        1 byte   message or invite
 * group id   16 bytes  raw UUID
 * name length 2 bytes  big endian
 * name        n bytes  UTF-8
 * member count 1 byte
 * members     n times  id length, id, name length, name
 * content     rest     text, photo or audio bytes
 * ```
 */
object GroupCodec {
    private val Magic = "FLG1GRP1".toByteArray(Charsets.US_ASCII)

    /** The envelope carries a regular message. */
    const val FlagMessage = 0

    /** The envelope invites the receiver into the group. */
    const val FlagInvite = 1

    class Envelope(
        val groupId: String,
        val groupName: String,
        val members: List<GroupMember>,
        val flag: Int,
        val content: ByteArray,
    )

    fun encode(
        groupId: String,
        groupName: String,
        members: List<GroupMember>,
        flag: Int,
        content: ByteArray,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        val data = DataOutputStream(output)
        data.write(Magic)
        data.writeByte(flag)

        val uuid = UUID.fromString(groupId)
        data.writeLong(uuid.mostSignificantBits)
        data.writeLong(uuid.leastSignificantBits)

        val nameBytes = groupName.toByteArray(Charsets.UTF_8)
        data.writeShort(nameBytes.size)
        data.write(nameBytes)

        data.writeByte(members.size.coerceIn(0, 255))
        members.forEach { member ->
            val idBytes = member.id.toByteArray(Charsets.UTF_8)
            data.writeShort(idBytes.size)
            data.write(idBytes)
            val displayBytes = member.displayName.toByteArray(Charsets.UTF_8)
            data.writeShort(displayBytes.size)
            data.write(displayBytes)
        }

        data.write(content)
        data.flush()
        return output.toByteArray()
    }

    /**
     * Reads an envelope, or returns null when the bytes are an ordinary
     * one-to-one message.
     */
    fun decode(bytes: ByteArray): Envelope? {
        if (bytes.size <= Magic.size) return null
        val magic = bytes.copyOfRange(0, Magic.size)
        if (!magic.contentEquals(Magic)) return null
        return runCatching {
            val input = DataInputStream(bytes.inputStream())
            input.skipBytes(Magic.size)

            val flag = input.readUnsignedByte()
            val most = input.readLong()
            val least = input.readLong()
            val groupId = UUID(most, least).toString()

            val nameLength = input.readUnsignedShort()
            val nameBytes = ByteArray(nameLength)
            input.readFully(nameBytes)
            val groupName = String(nameBytes, Charsets.UTF_8)

            val memberCount = input.readUnsignedByte()
            val members = ArrayList<GroupMember>(memberCount)
            repeat(memberCount) {
                val idLength = input.readUnsignedShort()
                val idBytes = ByteArray(idLength)
                input.readFully(idBytes)
                val displayLength = input.readUnsignedShort()
                val displayBytes = ByteArray(displayLength)
                input.readFully(displayBytes)
                members.add(
                    GroupMember(
                        id = String(idBytes, Charsets.UTF_8),
                        displayName = String(displayBytes, Charsets.UTF_8),
                    ),
                )
            }

            Envelope(
                groupId = groupId,
                groupName = groupName,
                members = members,
                flag = flag,
                content = input.readBytes(),
            )
        }.getOrNull()
    }
}
