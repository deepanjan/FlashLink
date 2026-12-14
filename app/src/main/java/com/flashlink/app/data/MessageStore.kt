package com.flashlink.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The chat history on disk.
 *
 * The file holds the plain text of every message, so it is encrypted with the
 * key of the Keystore before it touches the disk. A copy of the app's files
 * is worth nothing without the phone.
 *
 * A history that was written before the app encrypted anything is still read,
 * and it is written again in the encrypted form the next time it changes.
 */
class MessageStore(private val file: File, private val secureStore: SecureStore) {
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun read(): List<ChatMessage> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) return@withLock emptyList()
            val bytes = file.readBytes()
            val sealed = isSealed(bytes)
            val text = decode(bytes) ?: return@withLock emptyList()
            val messages = runCatching {
                json.decodeFromString<List<ChatMessage>>(text)
            }.getOrDefault(emptyList())
            if (!sealed && messages.isNotEmpty()) {
                // A history from an installation that did not encrypt yet is
                // written again in the sealed form, so it is protected from
                // this moment on.
                writeFile(encode(json.encodeToString(messages)))
            }
            messages
        }
    }

    suspend fun write(messages: List<ChatMessage>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            writeFile(encode(json.encodeToString(messages)))
        }
    }

    /** Writes the bytes of the history, so a half written file never appears. */
    private fun writeFile(bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, "${file.name}.tmp")
        temporary.writeBytes(bytes)
        if (!temporary.renameTo(file)) {
            file.writeBytes(temporary.readBytes())
            temporary.delete()
        }
    }

    fun sizeBytes(): Long = if (file.exists()) file.length() else 0L

    /** Encrypts the text and marks it, so it can be told apart later. */
    private fun encode(text: String): ByteArray =
        Magic + secureStore.encrypt(text.toByteArray(Charsets.UTF_8))

    /** Reads the text of a file that may or may not be encrypted. */
    private fun decode(bytes: ByteArray): String? {
        if (isSealed(bytes)) {
            return secureStore.decrypt(bytes.copyOfRange(Magic.size, bytes.size))
                ?.toString(Charsets.UTF_8)
        }
        // A history from an installation that did not encrypt yet.
        return bytes.toString(Charsets.UTF_8)
    }

    /** True when the file carries the mark of a sealed file. */
    private fun isSealed(bytes: ByteArray): Boolean =
        bytes.size > Magic.size && bytes.copyOfRange(0, Magic.size).contentEquals(Magic)

    private companion object {
        val Magic = "FLJ1".toByteArray(Charsets.US_ASCII)
    }
}
