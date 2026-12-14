package com.flashlink.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.PendingIntentCompat
import com.flashlink.app.BuildConfig
import com.flashlink.app.FlashLinkApplication
import com.flashlink.app.R
import com.flashlink.app.network.NetworkConstants

class FlashLinkWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { widgetId -> updateWidget(context, appWidgetManager, widgetId) }
    }

    companion object {
        private const val TAG = "FlashLinkWidget"

        /** The colours of the Black Spider theme — light. */
        private const val LightBackground = 0xFFFFFFFF.toInt()
        private const val LightText = 0xFF0D0D0D.toInt()
        private const val LightSecondary = 0xFF9E9E9E.toInt()
        private const val LightAccent = 0xFF0D0D0D.toInt()

        /** The colours of the Black Spider theme — dark. */
        private const val DarkBackground = 0xFF101015.toInt()
        private const val DarkText = 0xFFC6D2EC.toInt()
        private const val DarkSecondary = 0xFF6B7A9A.toInt()
        private const val DarkAccent = 0xFFC6D2EC.toInt()

        private const val RecordingRed = 0xFFD32F2F.toInt()

        fun updateAll(context: Context) {
            val appContext = context.applicationContext
            Handler(Looper.getMainLooper()).post {
                val manager = AppWidgetManager.getInstance(appContext)
                val component = ComponentName(appContext, FlashLinkWidgetProvider::class.java)
                val widgetIds = manager.getAppWidgetIds(component)
                if (widgetIds.isEmpty()) return@post
                widgetIds.forEach { widgetId -> updateWidget(appContext, manager, widgetId) }
            }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
        ) {
            val repository = (context.applicationContext as FlashLinkApplication).repository
            val peers = repository.peers.value
            val groups = repository.groups.value
            val messages = repository.messages.value
            val connectedIds = repository.connectedPeerIds.value

            val views = RemoteViews(context.packageName, R.layout.widget_flashlink)

            val systemIsDark = (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val dark = repository.isDarkTheme(systemIsDark)
            val accent = if (dark) DarkAccent else LightAccent
            val bodyText = if (dark) DarkText else LightText
            val secondaryText = if (dark) DarkSecondary else LightSecondary
            val background = if (dark) R.drawable.widget_background_dark else R.drawable.widget_background_light
            val buttonBackground = if (dark) {
                R.drawable.widget_button_background_dark
            } else {
                R.drawable.widget_button_background_light
            }
            val audioChipBackground = if (dark) {
                R.drawable.widget_audio_chip_dark
            } else {
                R.drawable.widget_audio_chip_light
            }
            val messagePanel = if (dark) {
                R.drawable.widget_message_panel_dark
            } else {
                R.drawable.widget_message_panel_light
            }

            views.setInt(R.id.widget_root, "setBackgroundResource", background)
            // Logo is always white in the Black Spider theme
            views.setInt(R.id.widget_logo, "setColorFilter", 0xFFFFFFFF.toInt())
            views.setTextColor(R.id.widget_title, accent)
            views.setTextColor(R.id.widget_status, secondaryText)
            views.setTextColor(R.id.widget_empty, secondaryText)
            views.setTextColor(R.id.widget_type, accent)
            views.setTextColor(R.id.widget_photo, accent)
            views.setInt(R.id.widget_type, "setBackgroundResource", buttonBackground)
            views.setInt(R.id.widget_photo, "setBackgroundResource", buttonBackground)
            views.setInt(R.id.widget_recording_bar, "setBackgroundResource", buttonBackground)

            views.setTextViewText(
                R.id.widget_title,
                context.getString(R.string.widget_title),
            )
            views.setTextViewText(
                R.id.widget_status,
                when {
                    peers.isEmpty() && groups.isEmpty() -> context.getString(R.string.widget_no_friends)
                    connectedIds.isNotEmpty() -> context.resources.getQuantityString(
                        R.plurals.widget_connected_count,
                        connectedIds.size,
                        connectedIds.size,
                    )
                    else -> context.resources.getQuantityString(
                        R.plurals.widget_local_count,
                        peers.size + groups.size,
                        peers.size + groups.size,
                    )
                },
            )
            views.setViewVisibility(
                R.id.widget_empty,
                if (messages.isEmpty()) View.VISIBLE else View.GONE,
            )

            // The red light of the recording, with the time that is left.
            val recordingActive = WidgetRecordingState.isActive(context)
            views.setViewVisibility(
                R.id.widget_recording_bar,
                if (recordingActive) View.VISIBLE else View.GONE,
            )
            if (recordingActive) {
                val elapsed = WidgetRecordingState.elapsedMs(context)
                views.setTextViewText(
                    R.id.widget_recording,
                    context.getString(R.string.widget_recording_live, formatWidgetClock(elapsed)),
                )
                views.setTextViewText(
                    R.id.widget_recording_limit,
                    context.getString(
                        R.string.widget_recording_limit,
                        formatWidgetClock(NetworkConstants.MaxVoiceNoteMs),
                    ),
                )
                views.setTextColor(R.id.widget_recording, RecordingRed)
                views.setTextColor(R.id.widget_recording_limit, RecordingRed)
            }

            val serviceIntent = Intent(context, FlashLinkWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                data = Uri.parse("flashlink://widget/messages/$widgetId")
            }
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_messages, serviceIntent)
            views.setEmptyView(R.id.widget_messages, R.id.widget_empty)

            views.setPendingIntentTemplate(
                R.id.widget_messages,
                messageActionTemplateIntent(context, widgetId),
            )

            val latestConversationId = messages.maxByOrNull { it.createdAt }
                ?.peerId
                ?.takeIf { conversationId -> repository.isConversation(conversationId) }
                ?: peers.firstOrNull()?.id.orEmpty()
            val actionPeerId = WidgetRecordingState.activePeerId(context) ?: latestConversationId

            views.setTextViewText(
                R.id.widget_voice,
                context.getString(
                    if (recordingActive) R.string.widget_stop else R.string.widget_voice,
                ),
            )
            views.setTextColor(
                R.id.widget_voice,
                if (recordingActive) RecordingRed else accent,
            )
            views.setInt(R.id.widget_voice, "setBackgroundResource", buttonBackground)

            views.setOnClickPendingIntent(
                R.id.widget_type,
                activityActionIntent(
                    context,
                    WidgetTextActivity::class.java,
                    widgetId,
                    1,
                    latestConversationId,
                ),
            )
            views.setOnClickPendingIntent(
                R.id.widget_voice,
                recordingActionIntent(context, widgetId, actionPeerId),
            )
            views.setOnClickPendingIntent(
                R.id.widget_photo,
                activityActionIntent(
                    context,
                    WidgetPhotoActivity::class.java,
                    widgetId,
                    3,
                    latestConversationId,
                ),
            )
            manager.updateAppWidget(widgetId, views)

            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_messages)
            if (BuildConfig.DEBUG) {
                Log.i(TAG, "widget $widgetId refreshed with ${messages.size} messages")
            }
        }

        private fun activityActionIntent(
            context: Context,
            target: Class<*>,
            widgetId: Int,
            actionOffset: Int,
            peerId: String,
        ): PendingIntent {
            val intent = Intent(context, target).apply {
                putExtra(WidgetTextActivity.ExtraPeerId, peerId)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                )
                data = Uri.parse("flashlink://widget/$widgetId/action/$actionOffset")
            }
            return PendingIntent.getActivity(
                context,
                widgetId * 10 + actionOffset,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun recordingActionIntent(
            context: Context,
            widgetId: Int,
            peerId: String,
        ): PendingIntent {
            val intent = Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ActionToggleRecording
                putExtra(WidgetRecordingService.ExtraPeerId, peerId)
                data = Uri.parse("flashlink://widget/$widgetId/action/recording")
            }
            return PendingIntent.getBroadcast(
                context,
                widgetId * 10 + 2,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun messageActionTemplateIntent(
            context: Context,
            widgetId: Int,
        ): PendingIntent {
            val intent = Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ActionPlayVoice
                data = Uri.parse("flashlink://widget/$widgetId/action/message")
            }
            return PendingIntentCompat.getBroadcast(
                context,
                widgetId * 10 + 4,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT,
                true,
            ) ?: PendingIntent.getBroadcast(
                context,
                widgetId * 10 + 4,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        private fun formatWidgetClock(milliseconds: Long): String {
            val totalSeconds = milliseconds.coerceAtLeast(0L) / 1_000
            return String.format(java.util.Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
        }
    }
}