package com.flashlink.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.flashlink.app.FlashLinkApplication
import com.flashlink.app.MainActivity
import com.flashlink.app.R
import com.flashlink.app.data.DeliveryState
import com.flashlink.app.network.LanTransport
import com.flashlink.app.widget.FlashLinkWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class FlashLinkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var transport: LanTransport

    override fun onCreate() {
        super.onCreate()
        val repository = (application as FlashLinkApplication).repository
        transport = LanTransport(repository)

        NotificationChannels.create(this)
        ServiceCompat.startForeground(
            this,
            NotificationId,
            createNotification(),
            when {
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE

                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC

                else -> 0
            },
        )

        startTransportWithRetry()
        scope.launch {
            repository.incomingMessages.collect { message ->
                MessageNotifications.showIncoming(this@FlashLinkService, repository, message)
            }
        }
        scope.launch {
            repository.deliveryEvents.collect { message ->
                MessageNotifications.showDeliveryStatus(this@FlashLinkService, repository, message)
            }
        }
        scope.launch {
            repository.outboundMessages.collect { message ->
                runCatching { transport.sendMessage(message) }
                    .onSuccess { repository.markDelivery(message.id, DeliveryState.SENT) }
                    .onFailure { repository.markDelivery(message.id, DeliveryState.FAILED) }
                FlashLinkWidgetProvider.updateAll(this@FlashLinkService)
            }
        }
        scope.launch {
            repository.messages.collect {
                FlashLinkWidgetProvider.updateAll(this@FlashLinkService)
            }
        }
        scope.launch {
            // The widget is drawn by the launcher, so it has to be told when
            // the colours change.
            repository.themeMode.collect {
                FlashLinkWidgetProvider.updateAll(this@FlashLinkService)
            }
        }
        scope.launch {
            repository.peers.collect { peers ->
                peers.forEach { peer ->
                    runCatching { transport.connectToPeer(peer.id) }
                }
            }
        }
        scope.launch {
            repository.groupInvites.collect { request ->
                runCatching { transport.sendGroupInvite(request.group, request.targetPeerId) }
            }
        }
        scope.launch {
            repository.relayUrl.collect { url ->
                transport.setRelayUrl(url)
            }
        }
        scope.launch {
            while (isActive) {
                delay(15_000L)
                repository.pruneNearbyDevices()
            }
        }
        scope.launch {
            while (isActive) {
                repository.cleanupExpiredMessages()
                delay(60 * 60_000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf(startId)
    }

    override fun onDestroy() {
        runCatching { transport.stop() }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startTransportWithRetry() {
        runCatching { transport.start() }.onFailure {
            scope.launch {
                delay(10_000L)
                if (isActive) startTransportWithRetry()
            }
        }
    }

    private fun createNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, NotificationChannels.ConnectivityChannelId)
            .setSmallIcon(R.drawable.ic_flashlink_logo)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val NotificationId = 41
    }
}
