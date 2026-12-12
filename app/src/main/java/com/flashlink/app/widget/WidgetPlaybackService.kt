package com.flashlink.app.widget

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.flashlink.app.R
import com.flashlink.app.service.NotificationChannels
import java.io.File

class WidgetPlaybackService : Service() {
    private var player: MediaPlayer? = null

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.create(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ActionStop -> stopPlayback()
            else -> {
                val path = intent?.getStringExtra(ExtraPath).orEmpty()
                startPlayback(path)
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    private fun startPlayback(path: String) {
        if (!startAsForeground()) {
            stopSelf()
            return
        }
        val file = File(path)
        if (!file.exists()) {
            stopPlayback()
            return
        }
        releasePlayer()

        val mediaPlayer = MediaPlayer()
        player = mediaPlayer
        runCatching {
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            mediaPlayer.setDataSource(file.absolutePath)
            mediaPlayer.setOnPreparedListener { prepared ->
                if (player === prepared) prepared.start()
            }
            mediaPlayer.setOnCompletionListener {
                stopPlayback()
            }
            mediaPlayer.setOnErrorListener { _, _, _ ->
                stopPlayback()
                true
            }
            mediaPlayer.prepareAsync()
        }.onFailure {
            stopPlayback()
        }
    }

    private fun stopPlayback() {
        releasePlayer()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlayer() {
        val activePlayer = player ?: return
        player = null
        runCatching { activePlayer.stop() }
        runCatching { activePlayer.release() }
    }

    private fun startAsForeground(): Boolean {
        val stopIntent = Intent(this, WidgetPlaybackService::class.java).apply {
            action = ActionStop
        }
        val stopPendingIntent = PendingIntent.getForegroundService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, NotificationChannels.WidgetPlaybackChannelId)
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle("Playing voice note")
            .setContentText("FlashLink is playing a voice note from the widget.")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(stopPendingIntent)
            .build()
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        return runCatching {
            ServiceCompat.startForeground(this, NotificationId, notification, foregroundType)
        }.isSuccess
    }

    companion object {
        const val ActionPlay = "com.flashlink.app.widget.PLAY_AUDIO"
        const val ActionStop = "com.flashlink.app.widget.STOP_AUDIO"
        const val ExtraPath = "media_path"
        private const val NotificationId = 83
    }
}
