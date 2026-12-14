package com.flashlink.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.flashlink.app.ui.FlashLinkIcons
import com.flashlink.app.ui.QrDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScannerScreen(
    onBack: () -> Unit,
    onCodeScanned: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnCodeScanned by rememberUpdatedState(onCodeScanned)

    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var galleryError by remember { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var isProcessingImage by remember { mutableStateOf(false) }

    val scanHandled = remember { AtomicBoolean(false) }
    val galleryActive = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose {
            galleryActive.set(false)
            scanHandled.set(true)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> permissionGranted = granted }

    LaunchedEffect(Unit) {
        if (!permissionGranted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) {
            galleryActive.set(false)
            return@rememberLauncherForActivityResult
        }

        galleryError = null
        isProcessingImage = true
        scope.launch {
            val decoded = try {
                withContext(Dispatchers.IO) {
                    QrDecoder.decode(context, uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

            galleryActive.set(false)
            isProcessingImage = false
            when {
                decoded == null -> {
                    galleryError = "No QR code was found in that image."
                }

                scanHandled.compareAndSet(false, true) -> {
                    currentOnCodeScanned(decoded)
                }
            }
        }
    }

    Scaffold(
        // The artwork of the theme shows through around the camera preview.
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Scan pairing QR") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(FlashLinkIcons.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            galleryError = null
                            isProcessingImage = false
                            galleryActive.set(true)
                            try {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            } catch (_: Exception) {
                                galleryActive.set(false)
                                galleryError = "Unable to open the photo library."
                            }
                        },
                        enabled = !isProcessingImage,
                    ) {
                        Icon(
                            imageVector = FlashLinkIcons.PhotoLibrary,
                            contentDescription = null,
                        )
                        Text(
                            text = "Gallery",
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            if (permissionGranted) {
                QrCameraPreview(
                    scanHandled = scanHandled,
                    galleryActive = galleryActive,
                    // The camera works on its own thread, but the screen may
                    // only be changed on the main one.
                    onCodeScanned = { code -> scope.launch { currentOnCodeScanned(code) } },
                    onCameraError = { cameraError = it },
                )
            } else {
                Text(
                    text = "Camera permission is unavailable. You can still choose a QR code from your photo library.",
                    modifier = Modifier.padding(24.dp),
                )
            }

            galleryError?.let { message ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(24.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = message,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }

            cameraError?.let { message ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(text = "The camera could not start.")
                        Text(
                            text = message,
                            modifier = Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("UnsafeOptInUsageError")
@Composable
private fun QrCameraPreview(
    scanHandled: AtomicBoolean,
    galleryActive: AtomicBoolean,
    onCodeScanned: (String) -> Unit,
    onCameraError: (String?) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // The preview is drawn inside the app window. The surface based
            // mode would put the picture behind the window, where the dark
            // background hides it and the camera looks broken.
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
    }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysisInProgress = remember { AtomicBoolean(false) }
    val providerFuture = remember(context) { ProcessCameraProvider.getInstance(context) }

    DisposableEffect(lifecycleOwner, previewView) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var disposed = false
        var boundProvider: ProcessCameraProvider? = null
        var boundPreview: Preview? = null
        var boundAnalysis: ImageAnalysis? = null

        providerFuture.addListener(
            {
                if (disposed) return@addListener

                val provider = runCatching { providerFuture.get() }.getOrNull()
                if (provider == null) {
                    onCameraError("The camera service did not answer.")
                    return@addListener
                }
                if (disposed) return@addListener

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(
                                // A 4:3 frame holds the most pixels per module and
                                // every phone camera offers it. The fallback lets
                                // CameraX use another ratio when a device has none.
                                AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY,
                            )
                            .setResolutionStrategy(
                                // 1280x960 is a size most cameras can deliver. The
                                // fallback rule picks the closest size the camera
                                // really has, so an unsupported request never stops
                                // the scanner from starting.
                                ResolutionStrategy(
                                    Size(1280, 960),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                ),
                            )
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                    if (
                        galleryActive.get() ||
                        scanHandled.get() ||
                        !analysisInProgress.compareAndSet(false, true)
                    ) {
                        imageProxy.close()
                        return@setAnalyzer
                    }

                    try {
                        val decoded = QrDecoder.decode(imageProxy)
                        if (decoded != null && scanHandled.compareAndSet(false, true)) {
                            onCodeScanned(decoded)
                        }
                    } catch (_: Exception) {
                        // Keep scanning; a single unreadable frame must not stop the camera.
                    } finally {
                        analysisInProgress.set(false)
                        imageProxy.close()
                    }
                }

                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                }.onSuccess {
                    boundProvider = provider
                    boundPreview = preview
                    boundAnalysis = analysis
                    onCameraError(null)
                }.onFailure { error ->
                    onCameraError(error.message ?: error::class.java.simpleName)
                }
            },
            mainExecutor,
        )

        onDispose {
            disposed = true
            runCatching { boundAnalysis?.clearAnalyzer() }
            val provider = boundProvider
            val preview = boundPreview
            val analysis = boundAnalysis
            if (provider != null && preview != null && analysis != null) {
                runCatching { provider.unbind(preview, analysis) }
            }
            cameraExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize(),
    )
}
