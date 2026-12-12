package com.flashlink.app.widget

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.flashlink.app.FlashLinkApplication
import com.flashlink.app.service.FlashLinkService
import kotlinx.coroutines.launch

class WidgetPhotoActivity : ComponentActivity() {
    private val photoPicker = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val peerId = intent.getStringExtra(ExtraPeerId).orEmpty()
        if (uri == null || peerId.isBlank()) {
            finish()
            return@registerForActivityResult
        }
        val repository = (application as FlashLinkApplication).repository
        lifecycleScope.launch {
            runCatching { repository.queueImage(peerId, uri) }
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.startForegroundService(this, Intent(this, FlashLinkService::class.java))
        if (intent.getStringExtra(ExtraPeerId).isNullOrBlank()) {
            finish()
            return
        }
        if (savedInstanceState == null) {
            photoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        }
    }

    companion object {
        const val ExtraPeerId = "peer_id"
    }
}
