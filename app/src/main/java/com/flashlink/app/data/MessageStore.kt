package com.flashlink.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class MessageStore(private val file: File) {
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun read(): List<ChatMessage> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) return@withLock emptyList()
            runCatching {
                json.decodeFromString<List<ChatMessage>>(file.readText(Charsets.UTF_8))
            }.getOrDefault(emptyList())
        }
    }

    suspend fun write(messages: List<ChatMessage>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, "${file.name}.tmp")
            temporary.writeText(json.encodeToString(messages), Charsets.UTF_8)
            if (!temporary.renameTo(file)) {
                file.writeText(temporary.readText(Charsets.UTF_8), Charsets.UTF_8)
                temporary.delete()
            }
        }
    }

    fun sizeBytes(): Long = if (file.exists()) file.length() else 0L
}
