package com.flashlink.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.flashlink.app.service.FlashLinkService
import com.flashlink.app.ui.FlashLinkApp
import com.flashlink.app.ui.theme.FlashLinkThemeWithPreference
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var deepLinkCode by mutableStateOf<String?>(null)
    private var initialConversationId by mutableStateOf<String?>(null)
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
        initialConversationId = readConversationId(intent)
        intent?.removeExtra(EXTRA_PEER_ID)
        intent?.removeExtra(EXTRA_CONVERSATION_ID)
        peerNavigationVersion++
        val repository = (application as FlashLinkApplication).repository
        applyScreenshotBlocking(repository.screenshotBlocking.value)
        // The switch in the settings applies right away, without a restart.
        lifecycleScope.launch {
            repository.screenshotBlocking.collect { applyScreenshotBlocking(it) }
        }
        setContent {
            FlashLinkThemeWithPreference(repository) {
                FlashLinkApp(
                    repository = repository,
                    initialPairCode = deepLinkCode,
                    initialConversationId = initialConversationId,
                    peerNavigationVersion = peerNavigationVersion,
                )
            }
        }

        requestNotificationPermissionIfNeeded()
    }

    /**
     * Hides the app from screenshots and screen recorders when the user asked
     * for it.
     */
    private fun applyScreenshotBlocking(blocking: Boolean) {
        if (blocking) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkCode = intent.data?.getQueryParameter("code")
        intent.data = null
        initialConversationId = readConversationId(intent)
        intent.removeExtra(EXTRA_PEER_ID)
        intent.removeExtra(EXTRA_CONVERSATION_ID)
        peerNavigationVersion++
    }

    /** A chat can be opened for a friend or for a group. */
    private fun readConversationId(intent: Intent?): String? =
        intent?.getStringExtra(EXTRA_CONVERSATION_ID)
            ?: intent?.getStringExtra(EXTRA_PEER_ID)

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
        const val EXTRA_CONVERSATION_ID = "conversation_id"
    }
}
