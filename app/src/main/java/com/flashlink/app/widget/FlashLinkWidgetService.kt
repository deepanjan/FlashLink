package com.flashlink.app.widget

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.flashlink.app.BuildConfig
import com.flashlink.app.FlashLinkApplication
import com.flashlink.app.R
import com.flashlink.app.data.AppRepository
import com.flashlink.app.data.ChatMessage
import com.flashlink.app.data.MessageKind
import java.io.File
import java.text.DateFormat
import java.util.Date

class FlashLinkWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return FlashLinkViewsFactory(applicationContext)
    }
}

private class FlashLinkViewsFactory(
    private val context: android.content.Context,
) : RemoteViewsService.RemoteViewsFactory {
    private lateinit var repository: AppRepository
    private var messages: List<ChatMessage> = emptyList()
    private var dark = false

    private companion object {
        const val TAG = "FlashLinkWidget"
        const val LightText = 0xFF1B1A17.toInt()
        const val LightSecondary = 0xFF5A5040.toInt()
        const val LightAccent = 0xFFE85D04.toInt()
        const val DarkText = 0xFFE8E2D7.toInt()
        const val DarkSecondary = 0xFF9FAEC4.toInt()
        const val DarkAccent = 0xFFFF9A55.toInt()
    }

    private val thumbnailCache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    override fun onCreate() {
        repository = (context.applicationContext as FlashLinkApplication).repository
        refresh()
        if (BuildConfig.DEBUG) {
            android.util.Log.i(TAG, "factory created with ${messages.size} messages")
        }
    }

    override fun onDataSetChanged() {
        refresh()
        if (BuildConfig.DEBUG) {
            android.util.Log.i(TAG, "data set changed, now ${messages.size} messages")
        }
    }

    override fun getCount(): Int = messages.size

    override fun getViewAt(position: Int): RemoteViews {
        val message = messages.getOrNull(position) ?: return getLoadingView()
        val group = repository.getGroup(message.peerId)
        val peer = repository.getPeer(message.peerId)
        val outgoing = message.senderId == repository.identity.value.id
        val senderName = when {
            group != null && outgoing -> "You → ${group.name}"
            group != null -> {
                val sender = repository.getPeer(message.senderId)?.displayName ?: "Friend"
                "$sender → ${group.name}"
            }
            outgoing -> "You${peer?.displayName?.let { " → $it" }.orEmpty()}"
            else -> peer?.displayName ?: "Friend"
        }

        val views = RemoteViews(context.packageName, R.layout.widget_message_row)
        val accent = if (dark) DarkAccent else LightAccent
        val bodyText = if (dark) DarkText else LightText
        val secondaryText = if (dark) DarkSecondary else LightSecondary
        val buttonBackground = if (dark) {
            R.drawable.widget_button_background_dark
        } else {
            R.drawable.widget_button_background_light
        }
        views.setTextColor(R.id.widget_message_sender, accent)
        views.setTextColor(R.id.widget_message_time, secondaryText)
        views.setTextColor(R.id.widget_message_text, bodyText)
        views.setTextColor(R.id.widget_message_audio_play, accent)
        views.setTextColor(R.id.widget_message_audio_duration, accent)
        views.setInt(R.id.widget_message_audio, "setBackgroundResource", buttonBackground)
        views.setTextViewText(R.id.widget_message_sender, senderName)
        views.setTextViewText(
            R.id.widget_message_time,
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.createdAt)),
        )

        when (message.kind) {
            MessageKind.TEXT -> {
                views.setViewVisibility(R.id.widget_message_text, View.VISIBLE)
                views.setViewVisibility(R.id.widget_message_image, View.GONE)
                views.setViewVisibility(R.id.widget_message_audio, View.GONE)
                views.setTextViewText(R.id.widget_message_text, message.text)
            }

            MessageKind.IMAGE -> {
                views.setViewVisibility(R.id.widget_message_text, View.GONE)
                views.setViewVisibility(R.id.widget_message_image, View.VISIBLE)
                views.setViewVisibility(R.id.widget_message_audio, View.GONE)
                val thumbnail = thumbnail(message)
                if (thumbnail != null) {
                    views.setImageViewBitmap(R.id.widget_message_image, thumbnail)
                } else {
                    views.setImageViewResource(R.id.widget_message_image, R.drawable.ic_flashlink_logo)
                }
            }

            MessageKind.AUDIO -> {
                views.setViewVisibility(R.id.widget_message_text, View.GONE)
                views.setViewVisibility(R.id.widget_message_image, View.GONE)
                views.setViewVisibility(R.id.widget_message_audio, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_message_audio_duration,
                    formatDuration(message.durationMs),
                )
                val mediaPath = message.mediaPath
                if (mediaPath != null) {
                    // Rows served by a RemoteViewsFactory cannot carry a
                    // PendingIntent of their own: RemoteViews drops
                    // `setOnClickPendingIntent` for every collection item. The
                    // tap therefore travels through the pending intent template
                    // of the list, and the row only fills in the data of the
                    // voice note that should play.
                    val fillInIntent = Intent().apply {
                        putExtra(WidgetPlaybackService.ExtraPath, mediaPath)
                    }
                    views.setOnClickFillInIntent(
                        R.id.widget_message_audio_play,
                        fillInIntent,
                    )
                    if (BuildConfig.DEBUG) {
                        android.util.Log.i(TAG, "play button for ${message.id} -> $mediaPath")
                    }
                }
            }
        }

        return views
    }

    override fun getLoadingView(): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_message_loading)

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long =
        messages.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()

    /**
     * Stable ids make the launcher cache a row's RemoteViews under the message
     * id. That cache keeps the click intent of the first render, so a newly
     * installed build would keep firing the old action. Without stable ids the
     * launcher always asks the factory for the current row.
     */
    override fun hasStableIds(): Boolean = false

    override fun onDestroy() {
        thumbnailCache.evictAll()
    }

    private fun refresh() {
        // Newest first: the widget only has room for a handful of rows, so the
        // latest message has to sit at the top instead of relying on a scroll
        // position that a data refresh would reset.
        messages = repository.messages.value
            .sortedByDescending { it.createdAt }
            .take(100)
        val systemIsDark = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        dark = repository.isDarkTheme(systemIsDark)
    }

    private fun thumbnail(message: ChatMessage): Bitmap? {
        val path = message.mediaPath ?: return null
        thumbnailCache.get(path)?.let { return it }
        // The photo is sealed on the disk, so it is opened before it is drawn.
        val bytes = repository.mediaStorage.readBytes(path) ?: return null

        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, 480, 280)
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            val cropped = cropCenter(decoded, 320, 180)
            if (cropped !== decoded) decoded.recycle()
            thumbnailCache.put(path, cropped)
            cropped
        }.getOrNull()
    }

    private fun calculateSampleSize(width: Int, height: Int, targetWidth: Int, targetHeight: Int): Int {
        var sampleSize = 1
        while (width / sampleSize > targetWidth * 2 || height / sampleSize > targetHeight * 2) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private fun cropCenter(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        val sourceRatio = source.width.toFloat() / source.height.toFloat()
        val targetRatio = targetWidth.toFloat() / targetHeight.toFloat()
        val cropWidth: Int
        val cropHeight: Int
        if (sourceRatio > targetRatio) {
            cropHeight = source.height
            cropWidth = (source.height * targetRatio).toInt()
        } else {
            cropWidth = source.width
            cropHeight = (source.width / targetRatio).toInt()
        }
        val left = ((source.width - cropWidth) / 2).coerceAtLeast(0)
        val top = ((source.height - cropHeight) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(source, left, top, cropWidth, cropHeight)
    }

    private fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "Voice note"
        val totalSeconds = durationMs / 1_000
        return String.format(
            java.util.Locale.getDefault(),
            "Voice note • %d:%02d",
            totalSeconds / 60,
            totalSeconds % 60,
        )
    }
}
