package com.flashlink.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.flashlink.app.service.FlashLinkService
import com.flashlink.app.ui.FlashLinkApp
import com.flashlink.app.ui.theme.FlashLinkTheme

class MainActivity : ComponentActivity() {
    private var deepLinkCode by mutableStateOf<String?>(null)
    private var initialPeerId by mutableStateOf<String?>(null)
    private var peerNavigationVersion by mutableIntStateOf(0)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        ContextCompat.startForegroundService(this, Intent(this, FlashLinkService::class.java))

        deepLinkCode = intent?.data?.getQueryParameter("code")
        intent?.data = null
        initialPeerId = intent?.getStringExtra(EXTRA_PEER_ID)
        intent?.removeExtra(EXTRA_PEER_ID)
        peerNavigationVersion++
        val repository = (application as FlashLinkApplication).repository
        setContent {
            FlashLinkTheme {
                FlashLinkApp(
                    repository = repository,
                    initialPairCode = deepLinkCode,
                    initialPeerId = initialPeerId,
                    peerNavigationVersion = peerNavigationVersion,
                )
            }
        }

        requestNotificationPermissionIfNeeded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkCode = intent.data?.getQueryParameter("code")
        intent.data = null
        initialPeerId = intent.getStringExtra(EXTRA_PEER_ID)
        intent.removeExtra(EXTRA_PEER_ID)
        peerNavigationVersion++
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        const val EXTRA_PEER_ID = "peer_id"
    }
}
