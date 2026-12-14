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
import com.flashlink.app.MainActivity
import com.flashlink.app.R
import com.flashlink.app.network.NetworkConstants
import com.flashlink.app.service.FlashLinkService
import com.flashlink.app.service.NotificationChannels
import com.flashlink.app.ui.VoiceRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

class WidgetRecordingService : Service() {
    private lateinit var repository: com.flashlink.app.data.AppRepository
    private lateinit var recorder: VoiceRecorder
    private var recordingId: String? = null
    private var recordingFile: File? = null
    private var peerId: String = ""
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ticker: Job? = null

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
        ticker?.cancel()
        if (WidgetRecordingState.isActive(this)) {
            recorder.stopAndDiscard()
            WidgetRecordingState.setActive(this, false, null)
            FlashLinkWidgetProvider.updateAll(this)
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun startRecording(targetPeerId: String) {
        if (WidgetRecordingState.isActive(this)) return
        if (targetPeerId.isBlank() || !repository.isConversation(targetPeerId)) {
            // There is nobody to send the note to. Saying so is better than
            // the button doing nothing at all.
            showNotice(
                title = "No friend to send to",
                text = "Pair a friend first, then record a voice note from the widget.",
            )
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

        // The widget has to show that the microphone is live and how much of
        // the two minutes is left, so it is refreshed every second.
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive && WidgetRecordingState.isActive(this@WidgetRecordingService)) {
                if (recorder.hasReachedLimit) {
                    stopRecording(send = true)
                    break
                }
                FlashLinkWidgetProvider.updateAll(this@WidgetRecordingService)
                delay(1_000L)
            }
        }
    }

    private fun stopRecording(send: Boolean) {
        val id = recordingId
        val file = recordingFile
        val result = recorder.stop()
        recordingId = null
        recordingFile = null
        ticker?.cancel()
        ticker = null
        WidgetRecordingState.setActive(this, false, null)

        if (send && id != null && file != null && result != null && peerId.isNotBlank()) {
            // The note is sealed into the vault before it is sent.
            scope.launch {
                repository.queueAudio(peerId, id, result.first, result.second)
            }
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
        showNotice(
            title = "Microphone permission needed",
            text = "Tap Allow so the widget can record a voice note.",
        )
    }

    /**
     * Shows a short notice with a button that opens the app.
     *
     * The widget has no screen of its own, so a problem is told to the user
     * through a notice that leads straight to the place where it can be
     * fixed.
     */
    private fun showNotice(title: String, text: String) {
        val pendingIntent = PendingIntent.getActivity(
            this,
            NoticeRequestCode,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_REQUEST_MIC_PERMISSION, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, NotificationChannels.WidgetRecordingChannelId)
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .addAction(R.drawable.ic_flashlink_logo, "Open", pendingIntent)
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
        private const val NoticeRequestCode = 84
    }
}

object WidgetRecordingState {
    private const val PreferencesName = "flashlink_widget_recording"
    private const val KeyActive = "active"
    private const val KeyPeerId = "peer_id"
    private const val KeyStartedAt = "started_at"

    fun isActive(context: Context): Boolean = preferences(context).getBoolean(KeyActive, false)

    fun activePeerId(context: Context): String? = preferences(context).getString(KeyPeerId, null)

    /** How long the note in the widget has been running, in milliseconds. */
    fun elapsedMs(context: Context): Long {
        if (!isActive(context)) return 0L
        val startedAt = preferences(context).getLong(KeyStartedAt, 0L)
        if (startedAt <= 0L) return 0L
        val elapsed = System.currentTimeMillis() - startedAt
        return elapsed.coerceIn(0L, NetworkConstants.MaxVoiceNoteMs)
    }

    fun setActive(context: Context, active: Boolean, peerId: String?) {
        preferences(context).edit()
            .putBoolean(KeyActive, active)
            .putString(KeyPeerId, peerId)
            .putLong(
                KeyStartedAt,
                if (active) System.currentTimeMillis() else 0L,
            )
            .apply()
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
}

/** Formats a number of milliseconds as `m:ss`. */
internal fun formatWidgetClock(milliseconds: Long): String {
    val totalSeconds = milliseconds.coerceAtLeast(0L) / 1_000
    return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}
