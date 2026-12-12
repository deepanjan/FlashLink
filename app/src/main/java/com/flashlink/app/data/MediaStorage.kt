package com.flashlink.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MediaStorage(private val context: Context) {
    private val root = File(context.filesDir, "media")

    suspend fun importImage(messageId: String, uri: Uri): File = withContext(Dispatchers.IO) {
        val destination = outgoingFile(messageId, "jpg")
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Unable to open the selected image" }
            destination.outputStream().use { output -> input.copyTo(output) }
        }
        destination
    }

    suspend fun saveReceived(messageId: String, bytes: ByteArray, extension: String): File =
        withContext(Dispatchers.IO) {
            val destination = receivedFile(messageId, extension)
            destination.writeBytes(bytes)
            destination
        }

    fun newAudioFile(messageId: String): File = outgoingFile(messageId, "m4a")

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

    private fun outgoingFile(messageId: String, extension: String): File {
        val directory = File(root, "outgoing").apply { mkdirs() }
        return File(directory, "$messageId.$extension")
    }

    private fun receivedFile(messageId: String, extension: String): File {
        val directory = File(root, "received").apply { mkdirs() }
        return File(directory, "$messageId.$extension")
    }
}
