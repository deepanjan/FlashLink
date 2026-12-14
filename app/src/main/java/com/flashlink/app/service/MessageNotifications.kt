package com.flashlink.app.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import com.flashlink.app.MainActivity
import com.flashlink.app.R
import com.flashlink.app.data.AppRepository
import com.flashlink.app.data.ChatMessage
import com.flashlink.app.data.DeliveryState
import com.flashlink.app.data.MessageKind
import java.io.File
import java.util.Locale

object MessageNotifications {
    const val DeliveryNotificationId = 42
    const val IncomingNotificationGroup = "flashlink_incoming_messages"
    const val DeliveryNotificationGroup = "flashlink_delivery_status"

    fun showIncoming(
        context: Context,
        repository: AppRepository,
        message: ChatMessage,
    ) {
        val group = repository.getGroup(message.peerId)
        val senderName = repository.getPeer(message.senderId)?.displayName?.ifBlank { "Friend" } ?: "Friend"
        val title = if (group != null) {
            "${group.name} • $senderName"
        } else {
            senderName
        }
        val summary = incomingSummary(message)
        val openChatIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_CONVERSATION_ID, message.peerId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openChatPendingIntent = PendingIntent.getActivity(
            context,
            message.peerId.hashCode(),
            openChatIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val publicNotification = NotificationCompat.Builder(
            context,
            NotificationChannels.MessagesChannelId,
        )
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle(title)
            .setContentText(summary)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setGroup(IncomingNotificationGroup)
            .build()

        val builder = NotificationCompat.Builder(context, NotificationChannels.MessagesChannelId)
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle(title)
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPublicVersion(publicNotification)
            .setContentIntent(openChatPendingIntent)
            .setAutoCancel(true)
            .setWhen(message.createdAt)
            .setShowWhen(true)
            .setOnlyAlertOnce(true)
            .setGroup(IncomingNotificationGroup)

        val photo = message.mediaPath?.let { decodeThumbnail(repository, it) }
        if (photo != null && message.kind == MessageKind.IMAGE) {
            builder.setLargeIcon(photo)
            builder.setStyle(NotificationCompat.BigPictureStyle().bigPicture(photo))
        }

        context.notificationManager().notify(incomingNotificationId(message.id), builder.build())
    }

    fun cancelMessageNotifications(
        context: Context,
        messageIds: Collection<String>,
    ) {
        val manager = context.notificationManager()
        messageIds.forEach { messageId -> manager.cancel(incomingNotificationId(messageId)) }
        manager.cancel(DeliveryNotificationId)
    }

    fun showDeliveryStatus(
        context: Context,
        repository: AppRepository,
        message: ChatMessage,
    ) {
        val conversationName = repository.conversationName(message.peerId)
        val status = deliveryLabel(message.deliveryState)
        val title = "Message to $conversationName"
        val text = "$status • $conversationName"
        val openChatIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_CONVERSATION_ID, message.peerId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openChatPendingIntent = PendingIntent.getActivity(
            context,
            message.peerId.hashCode(),
            openChatIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val publicNotification = NotificationCompat.Builder(
            context,
            NotificationChannels.DeliveryChannelId,
        )
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setGroup(DeliveryNotificationGroup)
            .build()

        val notification = NotificationCompat.Builder(context, NotificationChannels.DeliveryChannelId)
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPublicVersion(publicNotification)
            .setContentIntent(openChatPendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setGroup(DeliveryNotificationGroup)
            .build()

        context.notificationManager().notify(DeliveryNotificationId, notification)
    }

    private fun incomingSummary(message: ChatMessage): String = when (message.kind) {
        MessageKind.TEXT -> message.text
        MessageKind.IMAGE -> "Photo message"
        MessageKind.AUDIO -> {
            if (message.durationMs <= 0L) {
                "Voice note"
            } else {
                val totalSeconds = message.durationMs / 1_000
                String.format(
                    Locale.getDefault(),
                    "Voice note • %d:%02d",
                    totalSeconds / 60,
                    totalSeconds % 60,
                )
            }
        }
    }

    private fun deliveryLabel(state: DeliveryState): String = when (state) {
        DeliveryState.SENDING -> "Sending"
        DeliveryState.SENT -> "Sent"
        DeliveryState.DELIVERED -> "Delivered"
        DeliveryState.FAILED -> "Failed"
    }

    private fun incomingNotificationId(messageId: String): Int {
        val hash = messageId.hashCode() and 0x7fffffff
        return if (hash < 10_000) hash + 10_000 else hash
    }

    private fun decodeThumbnail(repository: AppRepository?, path: String): Bitmap? {
        // The photo is sealed on the disk, so it is opened before it is drawn.
        val bytes = repository?.mediaStorage?.readBytes(path)
            ?: runCatching { File(path).readBytes() }.getOrNull()
            ?: return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 1_024 ||
                bounds.outHeight / sampleSize > 1_024
            ) {
                sampleSize *= 2
            }
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                },
            )
        }.getOrNull()
    }

    private fun Context.notificationManager(): NotificationManager =
        getSystemService(NotificationManager::class.java)
}
