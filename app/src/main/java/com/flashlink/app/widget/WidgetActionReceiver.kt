package com.flashlink.app.widget

import android.Manifest
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.flashlink.app.BuildConfig
import com.flashlink.app.R
import com.flashlink.app.service.NotificationChannels
import java.io.File

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (BuildConfig.DEBUG) {
            android.util.Log.i(TAG, "receiver got ${intent.action}")
        }
        when (intent.action) {
            ActionToggleRecording -> handleToggleRecording(context, intent)
            ActionPlayVoice -> handlePlayVoice(context, intent)
        }
    }

    private fun handleToggleRecording(context: Context, intent: Intent) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            showPermissionNotification(context)
            return
        }

        val serviceIntent = Intent(context, WidgetRecordingService::class.java).apply {
            action = WidgetRecordingService.ActionToggle
            putExtra(
                WidgetRecordingService.ExtraPeerId,
                intent.getStringExtra(WidgetRecordingService.ExtraPeerId).orEmpty(),
            )
        }
        if (runCatching {
                ContextCompat.startForegroundService(context, serviceIntent)
            }.isFailure
        ) {
            showUnavailableNotification(context)
        }
    }

    /**
     * Starts the widget voice player.
     *
     * The widget sends this broadcast instead of starting the player directly:
     * a foreground service PendingIntent is dropped by the launcher on Android 12
     * and newer, while a broadcast is always delivered.
     */
    private fun handlePlayVoice(context: Context, intent: Intent) {
        val path = intent.getStringExtra(WidgetPlaybackService.ExtraPath).orEmpty()
        if (path.isBlank()) return
        if (!isManagedMediaFile(context, path)) {
            if (BuildConfig.DEBUG) {
                android.util.Log.w(TAG, "ignored a voice note outside the media folder: $path")
            }
            return
        }
        val serviceIntent = Intent(context, WidgetPlaybackService::class.java).apply {
            action = WidgetPlaybackService.ActionPlay
            putExtra(WidgetPlaybackService.ExtraPath, path)
        }
        if (runCatching {
                ContextCompat.startForegroundService(context, serviceIntent)
            }.isFailure
        ) {
            showUnavailableNotification(context)
        }
    }

    /**
     * The pending intent template of the message list is mutable, so the row
     * that was tapped can add extras to it. Only files that FlashLink manages
     * itself may be played.
     */
    private fun isManagedMediaFile(context: Context, path: String): Boolean {
        val root = runCatching {
            File(context.filesDir, "media").canonicalPath
        }.getOrNull() ?: return false
        val candidate = runCatching {
            File(path).canonicalPath
        }.getOrNull() ?: return false
        return candidate.startsWith(root + File.separator)
    }

    private fun showPermissionNotification(context: Context) {
        showNotification(
            context = context,
            title = "Microphone permission needed",
            text = "Open FlashLink once to allow voice notes from the widget.",
        )
    }

    private fun showUnavailableNotification(context: Context) {
        showNotification(
            context = context,
            title = "Voice recording unavailable",
            text = "Open FlashLink once, then try the widget again.",
        )
    }

    private fun showNotification(context: Context, title: String, text: String) {
        val notification = NotificationCompat.Builder(context, NotificationChannels.WidgetRecordingChannelId)
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(PermissionNotificationId, notification)
    }

    companion object {
        const val ActionToggleRecording = "com.flashlink.app.widget.TOGGLE_RECORDING"
        const val ActionPlayVoice = "com.flashlink.app.widget.PLAY_VOICE"
        private const val PermissionNotificationId = 82
        private const val TAG = "FlashLinkWidget"
    }
}
