package com.flashlink.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.flashlink.app.FlashLinkApplication
import com.flashlink.app.R
import com.flashlink.app.data.MessageKind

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
            val lastMessage = messages.maxByOrNull { it.createdAt }
            val peerId = lastMessage?.peerId ?: peers.firstOrNull()?.id.orEmpty()
            val peer = peers.firstOrNull { it.id == peerId }

            val views = RemoteViews(context.packageName, R.layout.widget_flashlink)
            views.setTextViewText(R.id.widget_title, peer?.displayName ?: "FlashLink")
            views.setTextViewText(
                R.id.widget_status,
                when {
                    peers.isEmpty() -> "No friends"
                    connectedIds.contains(peerId) -> "Connected"
                    else -> "Local"
                },
            )
            views.setTextViewText(
                R.id.widget_last_message,
                when {
                    lastMessage == null -> context.getString(R.string.widget_choose_friend)
                    lastMessage.kind == MessageKind.TEXT -> lastMessage.text
                    lastMessage.kind == MessageKind.IMAGE -> "Photo message"
                    else -> "Voice message"
                },
            )

            views.setOnClickPendingIntent(
                R.id.widget_type,
                quickActionIntent(context, widgetId, 1, peerId, QuickMessageActivity.ActionType),
            )
            views.setOnClickPendingIntent(
                R.id.widget_voice,
                quickActionIntent(context, widgetId, 2, peerId, QuickMessageActivity.ActionVoice),
            )
            views.setOnClickPendingIntent(
                R.id.widget_photo,
                quickActionIntent(context, widgetId, 3, peerId, QuickMessageActivity.ActionPhoto),
            )
            manager.updateAppWidget(widgetId, views)
        }

        private fun quickActionIntent(
            context: Context,
            widgetId: Int,
            actionOffset: Int,
            peerId: String,
            action: String,
        ): PendingIntent {
            val intent = Intent(context, QuickMessageActivity::class.java).apply {
                putExtra(QuickMessageActivity.ExtraPeerId, peerId)
                putExtra(QuickMessageActivity.ExtraAction, action)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            return PendingIntent.getActivity(
                context,
                widgetId * 10 + actionOffset,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
