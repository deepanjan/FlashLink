package com.flashlink.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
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
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, FlashLinkWidgetProvider::class.java)
            val widgetIds = manager.getAppWidgetIds(component)
            if (widgetIds.isEmpty()) return
            widgetIds.forEach { widgetId -> updateWidget(context, manager, widgetId) }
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
            if (messages.isNotEmpty()) {
                views.setScrollPosition(R.id.widget_messages, messages.lastIndex)
            }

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
            }
            return PendingIntent.getBroadcast(
                context,
                widgetId * 10 + 2,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
