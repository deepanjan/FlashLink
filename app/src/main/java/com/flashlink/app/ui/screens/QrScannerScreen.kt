package com.flashlink.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PhotoLibrary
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScannerScreen(
    onBack: () -> Unit,
    onCodeScanned: (String) -> Unit,
) {
    val context = LocalContext.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val scope = rememberCoroutineScope()
    val currentOnCodeScanned by rememberUpdatedState(onCodeScanned)

    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var galleryError by remember { mutableStateOf<String?>(null) }
    var isProcessingImage by remember { mutableStateOf(false) }

    // One scanner is shared by the camera and gallery paths. It is closed exactly once,
    // when this screen leaves composition.
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
    }
    val scanHandled = remember { AtomicBoolean(false) }
    val galleryActive = remember { AtomicBoolean(false) }
    val scannerActive = remember { AtomicBoolean(true) }
    val scannerClosed = remember { AtomicBoolean(false) }

    DisposableEffect(scanner) {
        onDispose {
            scannerActive.set(false)
            if (scannerClosed.compareAndSet(false, true)) {
                runCatching { scanner.close() }
            }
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
            val inputImage = try {
                // fromFilePath handles the picked content URI and its image orientation.
                withContext(Dispatchers.IO) {
                    InputImage.fromFilePath(context, uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (scannerActive.get()) {
                    galleryActive.set(false)
                    isProcessingImage = false
                    galleryError = "Could not read that image. Please choose another photo."
                }
                return@launch
            }

            if (!scannerActive.get()) return@launch

            try {
                scanner.process(inputImage)
                    .addOnSuccessListener(mainExecutor) { barcodes ->
                        if (!scannerActive.get()) return@addOnSuccessListener

                        galleryActive.set(false)
                        isProcessingImage = false
                        val rawValue = barcodes.firstNotNullOfOrNull { barcode ->
                            barcode.rawValue?.takeIf { it.isNotBlank() }
                        }
                        if (rawValue == null) {
                            galleryError = "No QR code was found in that image."
                        } else if (scanHandled.compareAndSet(false, true)) {
                            currentOnCodeScanned(rawValue)
                        }
                    }
                    .addOnFailureListener(mainExecutor) {
                        if (!scannerActive.get()) return@addOnFailureListener

                        galleryActive.set(false)
                        isProcessingImage = false
                        galleryError = "That image could not be scanned. Please choose another photo."
                    }
            } catch (_: Exception) {
                if (scannerActive.get()) {
                    galleryActive.set(false)
                    isProcessingImage = false
                    galleryError = "That image could not be scanned. Please choose another photo."
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scan pairing QR") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
                            imageVector = Icons.Rounded.PhotoLibrary,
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
                    scanner = scanner,
                    scanHandled = scanHandled,
                    galleryActive = galleryActive,
                    onCodeScanned = currentOnCodeScanned,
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
        }
    }
}

@SuppressLint("UnsafeOptInUsageError")
@Composable
private fun QrCameraPreview(
    scanner: BarcodeScanner,
    scanHandled: AtomicBoolean,
    galleryActive: AtomicBoolean,
    onCodeScanned: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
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
                    ?: return@addListener
                if (disposed) return@addListener

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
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

                    val mediaImage = imageProxy.image
                    if (mediaImage == null) {
                        analysisInProgress.set(false)
                        imageProxy.close()
                        return@setAnalyzer
                    }

                    val inputImage = InputImage.fromMediaImage(
                        mediaImage,
                        imageProxy.imageInfo.rotationDegrees,
                    )

                    try {
                        scanner.process(inputImage)
                            .addOnSuccessListener(mainExecutor) { barcodes ->
                                if (galleryActive.get() || scanHandled.get()) {
                                    return@addOnSuccessListener
                                }
                                val rawValue = barcodes.firstNotNullOfOrNull { barcode ->
                                    barcode.rawValue?.takeIf { it.isNotBlank() }
                                }
                                if (rawValue != null && scanHandled.compareAndSet(false, true)) {
                                    onCodeScanned(rawValue)
                                }
                            }
                            .addOnCompleteListener(mainExecutor) {
                                analysisInProgress.set(false)
                                imageProxy.close()
                            }
                    } catch (_: Exception) {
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
