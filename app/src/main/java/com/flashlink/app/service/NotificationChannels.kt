package com.flashlink.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.flashlink.app.R

object NotificationChannels {
    const val ConnectivityChannelId = "flashlink_connectivity"

    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            ConnectivityChannelId,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }
}
