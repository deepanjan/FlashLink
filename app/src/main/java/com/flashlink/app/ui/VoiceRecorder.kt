package com.flashlink.app.ui

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import com.flashlink.app.network.NetworkConstants
import java.io.File

/**
 * Records a voice note.
 *
 * A note may run for two minutes at most. The limit is kept here so the app
 * and the widget stop at exactly the same point.
 */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAt: Long = 0L

    /** How long the note has been running, in milliseconds. */
    val elapsedMs: Long
        get() = if (recorder == null) 0L else SystemClock.elapsedRealtime() - startedAt

    /** The longest note that may be recorded. */
    val maxDurationMs: Long = NetworkConstants.MaxVoiceNoteMs

    /** True once the note has reached the limit. */
    val hasReachedLimit: Boolean
        get() = elapsedMs >= maxDurationMs

    fun start(file: File): Boolean {
        stopAndDiscard()
        var mediaRecorder: MediaRecorder? = null
        return runCatching {
            val createdRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder = createdRecorder
            createdRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            outputFile = file
            startedAt = SystemClock.elapsedRealtime()
            true
        }.getOrElse {
            runCatching { mediaRecorder?.release() }
            recorder = null
            outputFile = null
            file.delete()
            false
        }
    }

    fun stop(): Pair<File, Long>? {
        val activeRecorder = recorder ?: return null
        val file = outputFile ?: return null
        val duration = (SystemClock.elapsedRealtime() - startedAt).coerceAtMost(maxDurationMs)
        val stopped = runCatching { activeRecorder.stop() }.isSuccess
        runCatching { activeRecorder.release() }
        recorder = null
        outputFile = null
        if (!stopped || duration < 500L) {
            file.delete()
            return null
        }
        return file to duration
    }

    fun stopAndDiscard() {
        val activeRecorder = recorder
        val activeFile = outputFile
        recorder = null
        outputFile = null
        runCatching { activeRecorder?.stop() }
        runCatching { activeRecorder?.release() }
        activeFile?.delete()
    }
}
