package com.flashlink.app.widget

import android.Manifest
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.flashlink.app.FlashLinkApplication
import com.flashlink.app.R
import com.flashlink.app.service.FlashLinkService
import com.flashlink.app.service.NotificationChannels
import com.flashlink.app.ui.VoiceRecorder
import java.io.File

class WidgetRecordingService : Service() {
    private lateinit var repository: com.flashlink.app.data.AppRepository
    private lateinit var recorder: VoiceRecorder
    private var recordingId: String? = null
    private var recordingFile: File? = null
    private var peerId: String = ""

    override fun onCreate() {
        super.onCreate()
        repository = (application as FlashLinkApplication).repository
        recorder = VoiceRecorder(this)
        NotificationChannels.create(this)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            showPermissionNotification()
            stopSelf()
            return
        }
        if (!startAsForeground("Preparing voice recording…")) {
            showPermissionNotification()
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ActionStart -> startRecording(intent.getStringExtra(ExtraPeerId).orEmpty())
            ActionStop -> stopRecording(send = true)
            ActionToggle -> {
                if (WidgetRecordingState.isActive(this)) {
                    stopRecording(send = true)
                } else {
                    startRecording(intent.getStringExtra(ExtraPeerId).orEmpty())
                }
            }
            else -> stopRecording(send = false)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (WidgetRecordingState.isActive(this)) {
            recorder.stopAndDiscard()
            WidgetRecordingState.setActive(this, false, null)
            FlashLinkWidgetProvider.updateAll(this)
        }
        super.onDestroy()
    }

    private fun startRecording(targetPeerId: String) {
        if (WidgetRecordingState.isActive(this)) return
        if (targetPeerId.isBlank() || repository.getPeer(targetPeerId) == null) {
            stopSelf()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            showPermissionNotification()
            stopSelf()
            return
        }

        val (id, file) = repository.newAudioTarget()
        if (!recorder.start(file)) {
            stopSelf()
            return
        }
        recordingId = id
        recordingFile = file
        peerId = targetPeerId
        WidgetRecordingState.setActive(this, true, targetPeerId)
        startAsForeground("Recording voice note…")
        FlashLinkWidgetProvider.updateAll(this)
    }

    private fun stopRecording(send: Boolean) {
        val id = recordingId
        val file = recordingFile
        val result = recorder.stop()
        recordingId = null
        recordingFile = null
        WidgetRecordingState.setActive(this, false, null)

        if (send && id != null && file != null && result != null && peerId.isNotBlank()) {
            repository.queueAudio(peerId, id, result.first, result.second)
            ContextCompat.startForegroundService(
                this,
                Intent(this, FlashLinkService::class.java),
            )
        }
        FlashLinkWidgetProvider.updateAll(this)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun showPermissionNotification() {
        val notification = NotificationCompat.Builder(this, NotificationChannels.WidgetRecordingChannelId)
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle("Microphone permission needed")
            .setContentText("Open FlashLink once to allow voice notes from the widget.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        getSystemService(android.app.NotificationManager::class.java)
            .notify(PermissionNotificationId, notification)
    }

    private fun startAsForeground(text: String): Boolean {
        val stopIntent = Intent(this, WidgetRecordingService::class.java).apply {
            action = ActionStop
            putExtra(ExtraPeerId, peerId)
        }
        val stopPendingIntent = PendingIntent.getForegroundService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, NotificationChannels.WidgetRecordingChannelId)
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle("FlashLink voice note")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(stopPendingIntent)
            .build()
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        return runCatching {
            ServiceCompat.startForeground(this, NotificationId, notification, foregroundType)
        }.isSuccess
    }

    companion object {
        const val ActionStart = "com.flashlink.app.widget.START_RECORDING"
        const val ActionStop = "com.flashlink.app.widget.STOP_RECORDING"
        const val ActionToggle = "com.flashlink.app.widget.TOGGLE_RECORDING"
        const val ExtraPeerId = "peer_id"
        private const val NotificationId = 81
        private const val PermissionNotificationId = 82
    }
}

object WidgetRecordingState {
    private const val PreferencesName = "flashlink_widget_recording"
    private const val KeyActive = "active"
    private const val KeyPeerId = "peer_id"

    fun isActive(context: Context): Boolean = preferences(context).getBoolean(KeyActive, false)

    fun activePeerId(context: Context): String? = preferences(context).getString(KeyPeerId, null)

    fun setActive(context: Context, active: Boolean, peerId: String?) {
        preferences(context).edit()
            .putBoolean(KeyActive, active)
            .putString(KeyPeerId, peerId)
            .apply()
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
}
