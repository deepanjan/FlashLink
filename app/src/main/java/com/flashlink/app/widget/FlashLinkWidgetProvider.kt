package com.flashlink.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.RemoteViews
import com.flashlink.app.BuildConfig
import com.flashlink.app.FlashLinkApplication
import com.flashlink.app.R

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
            val messages = repository.messages.value
            val connectedIds = repository.connectedPeerIds.value

            val views = RemoteViews(context.packageName, R.layout.widget_flashlink)
            views.setTextViewText(
                R.id.widget_title,
                context.getString(R.string.widget_title),
            )
            views.setTextViewText(
                R.id.widget_status,
                when {
                    peers.isEmpty() -> context.getString(R.string.widget_no_friends)
                    connectedIds.isNotEmpty() -> context.resources.getQuantityString(
                        R.plurals.widget_connected_count,
                        connectedIds.size,
                        connectedIds.size,
                    )
                    else -> context.resources.getQuantityString(
                        R.plurals.widget_local_count,
                        peers.size,
                        peers.size,
                    )
                },
            )
            views.setViewVisibility(
                R.id.widget_empty,
                if (messages.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE,
            )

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

            val latestPeerId = messages.maxByOrNull { it.createdAt }?.peerId
                ?.takeIf { peerId -> peers.any { it.id == peerId } }
                ?: peers.firstOrNull()?.id.orEmpty()
            val recordingActive = WidgetRecordingState.isActive(context)
            val actionPeerId = WidgetRecordingState.activePeerId(context) ?: latestPeerId
            views.setTextViewText(
                R.id.widget_voice,
                context.getString(if (recordingActive) R.string.widget_stop else R.string.widget_voice),
            )
            views.setOnClickPendingIntent(
                R.id.widget_type,
                activityActionIntent(
                    context,
                    WidgetTextActivity::class.java,
                    widgetId,
                    1,
                    latestPeerId,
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
                    latestPeerId,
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
         */
        private fun messageActionTemplateIntent(
            context: Context,
            widgetId: Int,
        ): PendingIntent {
            val intent = Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ActionPlayVoice
                data = Uri.parse("flashlink://widget/$widgetId/action/message")
            }
            return PendingIntent.getBroadcast(
                context,
                widgetId * 10 + 4,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
        }
    }
}
