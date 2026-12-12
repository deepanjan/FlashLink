package com.flashlink.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.flashlink.app.R

object NotificationChannels {
    const val ConnectivityChannelId = "flashlink_connectivity"
    const val MessagesChannelId = "flashlink_messages"
    const val DeliveryChannelId = "flashlink_delivery"
    const val WidgetRecordingChannelId = "flashlink_widget_recording"
    const val WidgetPlaybackChannelId = "flashlink_widget_playback"

    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)

        val connectivity = NotificationChannel(
            ConnectivityChannelId,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_channel_description)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val messages = NotificationChannel(
            MessagesChannelId,
            context.getString(R.string.notification_messages_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notification_messages_channel_description)
            setShowBadge(true)
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val delivery = NotificationChannel(
            DeliveryChannelId,
            context.getString(R.string.notification_delivery_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_delivery_channel_description)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
        }

        val widgetRecording = NotificationChannel(
            WidgetRecordingChannelId,
            context.getString(R.string.notification_widget_recording_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_widget_recording_channel_description)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val widgetPlayback = NotificationChannel(
            WidgetPlaybackChannelId,
            context.getString(R.string.notification_widget_playback_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_widget_playback_channel_description)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        manager.createNotificationChannels(
            listOf(connectivity, messages, delivery, widgetRecording, widgetPlayback),
        )
    }
}
