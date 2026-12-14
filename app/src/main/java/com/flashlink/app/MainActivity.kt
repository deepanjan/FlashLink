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
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.lifecycleScope
import com.flashlink.app.service.FlashLinkService
import com.flashlink.app.ui.FlashLinkApp
import com.flashlink.app.ui.theme.FlashLinkThemeWithPreference
import com.flashlink.app.widget.FlashLinkWidgetProvider
import com.flashlink.app.widget.WidgetActionReceiver
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var deepLinkCode by mutableStateOf<String?>(null)
    private var initialConversationId by mutableStateOf<String?>(null)
    private var peerNavigationVersion by mutableIntStateOf(0)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants[Manifest.permission.RECORD_AUDIO] == true) {
            // The widget records voice notes without the app being open, so
            // the widget is refreshed to show that recording is possible now.
            FlashLinkWidgetProvider.updateAll(this)
        }
    }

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

        requestRuntimePermissionsIfNeeded(handleWidgetPermissionRequest(intent))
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
        // The app is opened again by the widget's voice button, so the
        // microphone is asked for here as well.
        requestRuntimePermissionsIfNeeded(handleWidgetPermissionRequest(intent))
    }

    /** A chat can be opened for a friend or for a group. */
    private fun readConversationId(intent: Intent?): String? =
        intent?.getStringExtra(EXTRA_CONVERSATION_ID)
            ?: intent?.getStringExtra(EXTRA_PEER_ID)

    /**
     * Asks for the permissions the app needs.
     *
     * The microphone is asked for when the app is opened, because the home
     * screen widget records voice notes while the app is closed, and a widget
     * cannot ask for a permission itself. Without this, the widget's voice
     * button stays dead until the user happens to record a note in a chat.
     *
     * The question is asked once. If the user says no, the widget's voice
     * button opens the app and asks again, so a refusal can always be
     * changed later.
     *
     * @param forceMicrophone true when the user asked for the microphone by
     *   pressing the voice button of the widget.
     */
    private fun requestRuntimePermissionsIfNeeded(forceMicrophone: Boolean) {
        val repository = (application as FlashLinkApplication).repository
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            val microphoneAllowed = ContextCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!microphoneAllowed && (forceMicrophone || !repository.microphoneAsked())) {
                repository.setMicrophoneAsked(true)
                add(Manifest.permission.RECORD_AUDIO)
            }
        }
        if (wanted.isEmpty()) return
        permissionLauncher.launch(wanted.toTypedArray())
    }

    /**
     * The widget's voice button cannot ask for a permission itself, so it
     * opens the app with this flag. The app then asks for the microphone and
     * comes straight back to the home screen.
     */
    private fun handleWidgetPermissionRequest(intent: Intent?): Boolean {
        if (intent?.getBooleanExtra(EXTRA_REQUEST_MIC_PERMISSION, false) != true) return false
        intent.removeExtra(EXTRA_REQUEST_MIC_PERMISSION)
        // The notice that led here is not needed any more.
        NotificationManagerCompat.from(this).cancel(WidgetActionReceiver.PermissionNotificationId)
        return true
    }

    companion object {
        const val EXTRA_PEER_ID = "peer_id"
        const val EXTRA_CONVERSATION_ID = "conversation_id"

        /** Set when the widget opens the app to ask for the microphone. */
        const val EXTRA_REQUEST_MIC_PERMISSION = "request_mic_permission"
    }
}
