package com.flashlink.app.widget

import android.Manifest
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.flashlink.app.R
import com.flashlink.app.service.NotificationChannels

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ActionToggleRecording) return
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
        private const val PermissionNotificationId = 82
    }
}
