package com.flashlink.app.widget

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.flashlink.app.BuildConfig
import com.flashlink.app.MainActivity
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
            askForMicrophone(context)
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

    /**
     * Asks for the microphone.
     *
     * A widget cannot ask for a permission itself, so the button opens the
     * app, which asks for the microphone and comes straight back. The notice
     * is shown as well, in case the system refuses to open an app from the
     * background, so the way out is always there.
     */
    private fun askForMicrophone(context: Context) {
        runCatching { context.startActivity(microphoneRequestIntent(context)) }
        showPermissionNotification(context)
    }

    /** The intent that opens the app to ask for the microphone. */
    private fun microphoneRequestIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_REQUEST_MIC_PERMISSION, true)
        }

    private fun showPermissionNotification(context: Context) {
        showNotification(
            context = context,
            title = "Microphone permission needed",
            text = "Tap Allow so the widget can record a voice note.",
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
        val pendingIntent = PendingIntent.getActivity(
            context,
            PermissionRequestCode,
            microphoneRequestIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, NotificationChannels.WidgetRecordingChannelId)
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .addAction(R.drawable.ic_flashlink_logo, "Allow", pendingIntent)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(PermissionNotificationId, notification)
    }

    companion object {
        const val ActionToggleRecording = "com.flashlink.app.widget.TOGGLE_RECORDING"
        const val ActionPlayVoice = "com.flashlink.app.widget.PLAY_VOICE"

        /** The notice that asks for the microphone. */
        const val PermissionNotificationId = 82

        private const val PermissionRequestCode = 83
        private const val TAG = "FlashLinkWidget"
    }
}
