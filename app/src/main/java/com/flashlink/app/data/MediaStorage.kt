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

    private fun outgoingFile(messageId: String, extension: String): File {
        val directory = File(root, "outgoing").apply { mkdirs() }
        return File(directory, "$messageId.$extension")
    }

    private fun receivedFile(messageId: String, extension: String): File {
        val directory = File(root, "received").apply { mkdirs() }
        return File(directory, "$messageId.$extension")
    }
}
