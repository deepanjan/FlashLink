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

        /** The colours of the scroll paper, used when the widget is light. */
        private const val LightBackground = 0xFFFFF6EA.toInt()
        private const val LightText = 0xFF1B1A17.toInt()
        private const val LightSecondary = 0xFF5A5040.toInt()
        private const val LightAccent = 0xFFE85D04.toInt()

        /** The colours of the night sky, used when the widget is dark. */
        private const val DarkBackground = 0xFF141C2B.toInt()
        private const val DarkText = 0xFFE8E2D7.toInt()
        private const val DarkSecondary = 0xFF9FAEC4.toInt()
        private const val DarkAccent = 0xFFFF9A55.toInt()

        private const val RecordingRed = 0xFFD32F2F.toInt()

        fun updateAll(context: Context) {
            val appContext = context.applicationContext
            // Widget updates arrive from background workers, but RemoteViews have to
            // be applied on the main thread.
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

            // The launcher draws the widget, so the colours are set here instead
            // of being left to the resource qualifiers of the phone. This way
            // the widget always follows the choice made in Settings.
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

            views.setInt(R.id.widget_root, "setBackgroundResource", background)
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
                if (messages.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE,
            )

            // The red light of the recording, with the time that is left.
            val recordingActive = WidgetRecordingState.isActive(context)
            views.setViewVisibility(
                R.id.widget_recording_bar,
                if (recordingActive) android.view.View.VISIBLE else android.view.View.GONE,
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
            // `setRemoteAdapter` is the only list binding that works back to API 26.
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_messages, serviceIntent)
            views.setEmptyView(R.id.widget_messages, R.id.widget_empty)

            // A row served by a RemoteViewsFactory cannot carry a PendingIntent
            // of its own: RemoteViews drops `setOnClickPendingIntent` for every
            // collection item. The supported route is one template on the list
            // plus a fill-in intent per row, so the template has to stay
            // mutable for the row's extras to be merged into it.
            views.setPendingIntentTemplate(
                R.id.widget_messages,
                messageActionTemplateIntent(context, widgetId),
            )

            // The quick actions go to the chat that was used last, whether that
            // is a friend or a team.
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

            // Re-applying the same RemoteViews does not refresh a collection: the
            // launcher keeps the adapter it already built. This call is what makes
            // the factory re-read the message list, so the widget follows new
            // messages instead of freezing on the last rendered set. It has to
            // come after the update, otherwise the new adapter discards it.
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
                // PendingIntents with the same intent filter are the same
                // PendingIntent, no matter what the request code says, so the
                // data URI is what keeps one widget from firing another one's
                // action.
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

        /**
         * Template for taps inside the message list.
         *
         * The template only carries the action and the target. The row that was
         * tapped adds its own data through a fill-in intent, which the system
         * merges into this PendingIntent. That only happens for a mutable
         * PendingIntent, so the flag is required here.
         *
         * The mutability is asked for through `PendingIntentCompat`, because
         * the constant of the platform is not part of the public API.
         */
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
    }
}
