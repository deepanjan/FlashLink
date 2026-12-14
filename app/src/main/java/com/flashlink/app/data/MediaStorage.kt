package com.flashlink.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The photos and voice notes on the phone.
 *
 * Every file is encrypted with the key of the Keystore before it is written,
 * so the media of a chat is worth nothing without the phone. The file keeps
 * its name and its place, and only its content is sealed.
 *
 * A recording is the one exception: the recorder of Android can only write an
 * ordinary file, so a note is recorded into the cache and sealed into the
 * vault as soon as it is finished. The plain file is deleted right away.
 */
class MediaStorage(private val context: Context) {
    private val secureStore = SecureStore()
    private val root = File(context.filesDir, "media")

    /** Where a recording is written before it is sealed. */
    private val scratch = File(context.cacheDir, "recording")

    suspend fun importImage(messageId: String, uri: Uri): File = withContext(Dispatchers.IO) {
        val destination = outgoingFile(messageId, "jpg")
        val bytes = context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Unable to open the selected image" }
            input.readBytes()
        }
        writeSealed(destination, bytes)
        destination
    }

    suspend fun saveReceived(messageId: String, bytes: ByteArray, extension: String): File =
        withContext(Dispatchers.IO) {
            val destination = receivedFile(messageId, extension)
            writeSealed(destination, bytes)
            destination
        }

    /**
     * The file a recording is written to.
     *
     * It lives in the cache, not in the vault, because the recorder of Android
     * cannot write an encrypted file. [sealRecording] moves it into the vault.
     */
    fun newAudioFile(messageId: String): File {
        scratch.mkdirs()
        return File(scratch, "$messageId.m4a")
    }

    /**
     * Puts a finished recording into the vault and removes the plain file.
     */
    suspend fun sealRecording(messageId: String, recorded: File): File = withContext(Dispatchers.IO) {
        val destination = outgoingFile(messageId, "m4a")
        writeSealed(destination, recorded.readBytes())
        recorded.delete()
        destination
    }

    /**
     * Reads a media file and opens it.
     *
     * A file from an installation that did not encrypt yet is returned as it
     * is, so old photos and notes keep working.
     */
    fun readBytes(path: String): ByteArray? {
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return if (isSealed(bytes)) {
            secureStore.decrypt(bytes.copyOfRange(Magic.size, bytes.size))
        } else {
            bytes
        }
    }

    /**
     * The length of a voice note.
     *
     * The reader of Android needs an ordinary file, so the note is opened in
     * the cache for a moment and removed again straight away.
     */
    fun durationMs(path: String): Long {
        val bytes = readBytes(path) ?: return 0L
        val temporary = File.createTempFile("flashlink", ".m4a", context.cacheDir)
        return try {
            temporary.writeBytes(bytes)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(temporary.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?: 0L
            } finally {
                runCatching { retriever.release() }
            }
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { temporary.delete() }
        }
    }

    /**
     * Seals the files of an installation that did not encrypt yet.
     *
     * It runs once in the background after an update, so the media of an old
     * installation is protected as well.
     */
    suspend fun sealLegacyFiles() = withContext(Dispatchers.IO) {
        root.walkTopDown()
            .filter { it.isFile }
            .forEach { file ->
                val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@forEach
                if (isSealed(bytes)) return@forEach
                runCatching { writeSealed(file, bytes) }
            }
        runCatching { scratch.deleteRecursively() }
    }

    fun deleteMedia(path: String): Boolean {
        val file = File(path)
        if (!isManagedFile(file)) return false
        return !file.exists() || file.delete()
    }

    fun deleteUnreferenced(referencedPaths: Set<String>, olderThan: Long): Long {
        var deletedBytes = 0L
        root.listFiles()?.forEach { child ->
            if (!child.isDirectory) {
                deleteUnreferencedFile(child, referencedPaths, olderThan)?.let { deletedBytes += it }
            } else {
                child.listFiles()?.forEach { nested ->
                    if (!nested.isDirectory) {
                        deleteUnreferencedFile(nested, referencedPaths, olderThan)?.let { deletedBytes += it }
                    }
                }
            }
        }
        return deletedBytes
    }

    fun clearAll(): Long {
        var deletedBytes = storageUsageBytes()
        root.listFiles()?.forEach { child ->
            if (child.isDirectory) child.deleteRecursively() else child.delete()
        }
        root.mkdirs()
        scratch.listFiles()?.forEach { it.delete() }
        return deletedBytes
    }

    fun storageUsageBytes(): Long = root.walkTopDown()
        .filter { it.isFile }
        .sumOf { it.length() }

    private fun deleteUnreferencedFile(
        file: File,
        referencedPaths: Set<String>,
        olderThan: Long,
    ): Long? {
        val canonicalPath = runCatching { file.canonicalPath }.getOrNull() ?: return null
        val stillReferenced = referencedPaths.any { path ->
            runCatching { File(path).canonicalPath == canonicalPath }.getOrDefault(false)
        }
        if (stillReferenced || file.lastModified() >= olderThan) return null
        val size = file.length()
        return if (file.delete()) size else null
    }

    private fun isManagedFile(file: File): Boolean {
        val managedRoot = runCatching { root.canonicalPath }.getOrNull() ?: return false
        val candidate = runCatching { file.canonicalPath }.getOrNull() ?: return false
        return candidate.startsWith("$managedRoot${File.separator}")
    }

    /** Writes the content of a file encrypted. */
    private fun writeSealed(destination: File, bytes: ByteArray) {
        destination.parentFile?.mkdirs()
        val sealed = Magic + secureStore.encrypt(bytes)
        val temporary = File(destination.parentFile, "${destination.name}.tmp")
        temporary.writeBytes(sealed)
        if (!temporary.renameTo(destination)) {
            destination.writeBytes(temporary.readBytes())
            temporary.delete()
        }
    }

    /** True when the bytes carry the mark of a sealed file. */
    private fun isSealed(bytes: ByteArray): Boolean =
        bytes.size > Magic.size && bytes.copyOfRange(0, Magic.size).contentEquals(Magic)

    private fun outgoingFile(messageId: String, extension: String): File {
        val directory = File(root, "outgoing").apply { mkdirs() }
        return File(directory, "$messageId.$extension")
    }

    private fun receivedFile(messageId: String, extension: String): File {
        val directory = File(root, "received").apply { mkdirs() }
        return File(directory, "$messageId.$extension")
    }

    private companion object {
        val Magic = "FLM1".toByteArray(Charsets.US_ASCII)
    }
}
