package com.flashlink.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.camera.core.ImageProxy
import com.flashlink.app.BuildConfig
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight QR decoding built on ZXing.
 *
 * The app already depends on ZXing for QR generation, so decoding with the same
 * library keeps the package small: no bundled barcode models and no native
 * scanner libraries are shipped in the APK.
 *
 * Decoding only needs the luminance channel, so the decoder converts every frame
 * to a single byte per pixel. The scratch buffers and the ZXing reader are kept
 * per thread and reused, which keeps the camera preview from producing garbage
 * on every frame.
 */
object QrDecoder {
    private const val MaxGalleryDimension = 1_600
    private const val TAG = "FlashLinkQr"

    /** How often the frame is read on its own, without the rest of the picture. */
    private const val CropAttemptEvery = 4

    /** How often the frame is read with one global contrast. */
    private const val ContrastAttemptEvery = 4

    /** How often a quiet "nothing found" line is written to the log. */
    private const val QuietLogEvery = 60

    /** How much of the frame is kept when the middle is read on its own. */
    private const val CropShare = 0.7f

    /** Luminance scratch buffer for the camera path, reused per analyzer thread. */
    private val cameraLuminance = ThreadLocal<ByteArray>()

    /** Scratch buffer for the turned camera frame, reused per analyzer thread. */
    private val cameraRotated = ThreadLocal<ByteArray>()

    /** Luminance scratch buffer for the gallery path, reused per worker thread. */
    private val galleryLuminance = ThreadLocal<ByteArray>()

    /** ZXing reader, reused per thread so no decoder state is allocated per frame. */
    private val readers = ThreadLocal<MultiFormatReader>()

    /** Counts the frames that came in, so the slower attempts run now and then. */
    private val frameCounter = AtomicInteger(0)

    /** Decodes a QR code from a CameraX frame. Returns null when no code is found. */
    fun decode(image: ImageProxy): String? {
        val plane = image.planes.firstOrNull() ?: return null
        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0) return null

        val rotation = image.imageInfo.rotationDegrees
        logLayout(image, plane, width, height, rotation)

        val luminance = luminanceFromPlane(plane, width, height) ?: return null
        val frame = frameCounter.incrementAndGet()

        // The frame arrives in the sensor's own orientation, so a code shown
        // upright on the other phone's screen reaches us turned on its side.
        // The turned picture is read first, because that is the way the code
        // really arrives.
        var decoded: String? = null
        var attempt = "the frame turned by $rotation degrees"

        val turned = rotateLuminance(luminance, width, height, rotation)
        if (turned != null) {
            decoded = decodeLuminance(turned.first, turned.second, turned.third)
        }

        if (decoded == null) {
            // A code can also happen to arrive the right way up, so the frame
            // is read as it came too.
            attempt = "the whole frame"
            decoded = decodeLuminance(luminance, width, height)
        }

        if (decoded == null && frame % CropAttemptEvery == 0) {
            // The other phone's screen sits in the middle of the picture, and
            // the code covers only a part of it. Reading that part on its own
            // gives the finder patterns a clean background.
            val crop = centreCrop(width, height)
            decoded = decodeLuminance(
                luminance = luminance,
                width = width,
                height = height,
                cropLeft = crop.left,
                cropTop = crop.top,
                cropWidth = crop.width,
                cropHeight = crop.height,
            )
            attempt = "the middle of the frame"
        }

        if (decoded == null && frame % ContrastAttemptEvery == 0) {
            // A screen that is lit from one side is hard for the local
            // binarizer, because it looks at small blocks of the picture. The
            // global one reads the whole picture at once and often succeeds
            // where the local one gives up.
            decoded = decodeLuminance(
                luminance = luminance,
                width = width,
                height = height,
                binarizer = Binarizer.Global,
            )
            attempt = "the whole frame with one global contrast"
        }

        if (BuildConfig.DEBUG) {
            if (decoded != null) {
                Log.i(TAG, "decoded a code from the camera ($attempt)")
            } else if (frame % QuietLogEvery == 0) {
                Log.i(TAG, "no code in this frame after $frame frames ($attempt)")
            }
        }
        return decoded
    }

    /** The middle of the frame, where the other phone's screen sits. */
    private fun centreCrop(width: Int, height: Int): Crop {
        val cropWidth = (width * CropShare).toInt().coerceIn(1, width)
        val cropHeight = (height * CropShare).toInt().coerceIn(1, height)
        return Crop(
            left = (width - cropWidth) / 2,
            top = (height - cropHeight) / 2,
            width = cropWidth,
            height = cropHeight,
        )
    }

    /** A square part of the frame that is read on its own. */
    private data class Crop(val left: Int, val top: Int, val width: Int, val height: Int)

    /**
     * Turns a luminance buffer by a quarter turn.
     *
     * The buffer that comes back belongs to the thread and is used again on
     * the next frame, so the camera does not fill the memory with a new
     * picture every time.
     *
     * @return the rotated buffer with its new width and height, or null when
     *   the angle is not a right angle.
     */
    internal fun rotateLuminance(
        luminance: ByteArray,
        width: Int,
        height: Int,
        degrees: Int,
    ): Triple<ByteArray, Int, Int>? {
        val angle = ((degrees % 360) + 360) % 360
        if (angle == 0) return null
        if (angle != 90 && angle != 180 && angle != 270) return null

        val required = width * height
        val cached = cameraRotated.get()
        val rotated = if (cached != null && cached.size == required) {
            cached
        } else {
            ByteArray(required).also { cameraRotated.set(it) }
        }

        when (angle) {
            90 -> {
                // A quarter turn to the right: the new width is the old height.
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        rotated[x * height + (height - 1 - y)] = luminance[y * width + x]
                    }
                }
                return Triple(rotated, height, width)
            }

            180 -> {
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        rotated[(height - 1 - y) * width + (width - 1 - x)] =
                            luminance[y * width + x]
                    }
                }
                return Triple(rotated, width, height)
            }

            else -> {
                // A quarter turn to the left.
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        rotated[(width - 1 - x) * height + y] = luminance[y * width + x]
                    }
                }
                return Triple(rotated, height, width)
            }
        }
    }

    @Volatile
    private var lastLayout: String? = null

    private fun logLayout(
        image: ImageProxy,
        plane: ImageProxy.PlaneProxy,
        width: Int,
        height: Int,
        rotation: Int,
    ) {
        if (!BuildConfig.DEBUG) return
        val buffer = plane.buffer
        val layout = "w=$width h=$height rot=$rotation planes=${image.planes.size} " +
            "rowStride=${plane.rowStride} pixelStride=${plane.pixelStride} " +
            "limit=${buffer.limit()} capacity=${buffer.capacity()}"
        if (layout != lastLayout) {
            lastLayout = layout
            Log.i(TAG, "camera frame $layout")
        }
    }

    /**
     * Copies one camera plane into a packed luminance buffer.
     *
     * Camera planes are padded: a row can be wider than the frame and the last row
     * can be short, so the copy has to follow the real row and pixel strides.
     */
    internal fun luminanceFromBuffer(
        buffer: ByteBuffer,
        rowStride: Int,
        pixelStride: Int,
        width: Int,
        height: Int,
    ): ByteArray? = runCatching {
        buffer.rewind()
        val required = width * height
        val cached = cameraLuminance.get()
        // The buffer is only kept when it fits the frame exactly, so the
        // result always holds one byte per pixel and nothing else.
        val luminance = if (cached != null && cached.size == required) {
            cached
        } else {
            ByteArray(required).also { cameraLuminance.set(it) }
        }
        val row = ByteArray(rowStride)
        var outputIndex = 0

        for (y in 0 until height) {
            val available = buffer.remaining()
            if (available <= 0) break
            val bytesToRead = minOf(rowStride, available)
            buffer.get(row, 0, bytesToRead)
            var inputIndex = 0
            for (x in 0 until width) {
                if (inputIndex >= bytesToRead) break
                luminance[outputIndex++] = row[inputIndex]
                inputIndex += pixelStride
            }
        }
        if (outputIndex < required / 2) null else luminance
    }.getOrNull()

    /** Decodes a QR code from an image in the device library. */
    fun decode(context: Context, uri: Uri): String? {
        val bitmap = decodeBitmap(context, uri) ?: return null
        return try {
            decodeBitmapContent(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeBitmapContent(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return null

        val luminance = galleryLuminance.get()
        val required = width * height
        val target = if (luminance != null && luminance.size == required) {
            luminance
        } else {
            ByteArray(required).also { galleryLuminance.set(it) }
        }

        // Only one row of pixels is materialised at a time, so a large photo does
        // not need an int array for the whole image.
        val row = IntArray(width)
        var offset = 0
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                val pixel = row[x]
                val red = (pixel shr 16) and 0xFF
                val green = (pixel shr 8) and 0xFF
                val blue = pixel and 0xFF
                target[offset++] = ((red * 299 + green * 587 + blue * 114) / 1000).toByte()
            }
        }
        return decodeLuminance(target, width, height).also { decoded ->
            if (BuildConfig.DEBUG) {
                Log.i(
                    TAG,
                    if (decoded != null) {
                        "decoded a code from an image"
                    } else {
                        "no code in that image"
                    },
                )
            }
        }
    }

    /**
     * Reads a QR code out of a picture of bytes.
     *
     * The picture can be read as a whole or as a part of it, and it can be
     * read with the local binarizer or with the global one. A code on a lit
     * phone screen is read most reliably when more than one of these is tried.
     */
    internal fun decodeLuminance(
        luminance: ByteArray,
        width: Int,
        height: Int,
        cropLeft: Int = 0,
        cropTop: Int = 0,
        cropWidth: Int = width,
        cropHeight: Int = height,
        binarizer: Binarizer = Binarizer.Hybrid,
    ): String? = runCatching {
        require(cropLeft >= 0 && cropTop >= 0) { "The crop starts outside the picture" }
        require(cropLeft + cropWidth <= width && cropTop + cropHeight <= height) {
            "The crop reaches past the picture"
        }
        val source = PlanarYUVLuminanceSource(
            luminance,
            width,
            height,
            cropLeft,
            cropTop,
            cropWidth,
            cropHeight,
            false,
        )
        val reader = readers.get() ?: newReader().also { readers.set(it) }
        reader.reset()
        val bitmap = BinaryBitmap(
            when (binarizer) {
                Binarizer.Hybrid -> HybridBinarizer(source)
                Binarizer.Global -> GlobalHistogramBinarizer(source)
            },
        )
        val result: Result = reader.decodeWithState(bitmap)
        result.text?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** The two ways of turning a picture of grey values into black and white. */
    internal enum class Binarizer { Hybrid, Global }

    private fun newReader(): MultiFormatReader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8",
            ),
        )
    }

    private fun luminanceFromPlane(
        plane: ImageProxy.PlaneProxy,
        width: Int,
        height: Int,
    ): ByteArray? = luminanceFromBuffer(
        buffer = plane.buffer,
        rowStride = plane.rowStride,
        pixelStride = plane.pixelStride,
        width = width,
        height = height,
    )

    private fun decodeBitmap(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val longestSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (longestSide / (sampleSize * 2) >= MaxGalleryDimension) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return openStream(context, uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
    }

    private fun openStream(context: Context, uri: Uri): InputStream? = runCatching {
        context.contentResolver.openInputStream(uri)
    }.getOrNull()
}
