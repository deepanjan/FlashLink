package com.flashlink.app.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

/**
 * Checks the camera decoding path against the exact frame layout the phone
 * produces.
 *
 * The moto g62 5G hands CameraX a 960x720 YUV_420_888 frame whose luminance
 * plane is padded to a 1024 byte row stride, with a short final row. These
 * tests rebuild that layout byte for byte so a regression in the stride
 * handling is caught without a physical camera.
 */
class QrDecoderCameraTest {
    private val payload = "FL1.eyJ2ZXJzaW9uIjoxLCJkZXZpY2VJZCI6ImEwZGY5YzdiIn0"

    private fun qrMatrix(size: Int): BitMatrix {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        return QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size, hints)
    }

    /**
     * Packs a frame the way the camera does: every row is padded to [rowStride]
     * and the trailing row carries only the visible pixels.
     */
    private fun packFrame(
        luminance: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
    ): ByteBuffer {
        val lastRowBytes = width * pixelStride
        val capacity = (height - 1) * rowStride + lastRowBytes
        val buffer = ByteBuffer.allocate(capacity)
        for (y in 0 until height) {
            val bytesInRow = if (y == height - 1) lastRowBytes else rowStride
            val row = ByteArray(bytesInRow)
            for (x in 0 until width) {
                val value = luminance[y * width + x].toInt()
                var index = x * pixelStride
                while (index < bytesInRow) {
                    row[index] = value.toByte()
                    index += pixelStride
                }
            }
            buffer.put(row)
        }
        buffer.rewind()
        return buffer
    }

    /** Builds a bright frame with the QR code drawn at a given size and offset. */
    private fun frameWithQr(
        width: Int,
        height: Int,
        qrPixels: Int,
        offsetX: Int,
        offsetY: Int,
    ): ByteArray {
        val frame = ByteArray(width * height) { 0xFF.toByte() }
        val matrix = qrMatrix(qrPixels)
        val scale = maxOf(1, matrix.width / maxOf(1, qrPixels / maxOf(1, matrix.width)))
        val module = maxOf(1, qrPixels / matrix.width)
        for (my in 0 until matrix.height) {
            for (mx in 0 until matrix.width) {
                if (!matrix[mx, my]) continue
                val top = offsetY + my * module
                val left = offsetX + mx * module
                for (dy in 0 until module) {
                    val y = top + dy
                    if (y !in 0 until height) continue
                    for (dx in 0 until module) {
                        val x = left + dx
                        if (x !in 0 until width) continue
                        frame[y * width + x] = 0x00
                    }
                }
            }
        }
        return frame
    }

    @Test
    fun decodesQrFromPaddedCameraPlane() {
        val width = 960
        val height = 720
        val rowStride = 1024
        val frame = frameWithQr(
            width = width,
            height = height,
            qrPixels = 320,
            offsetX = (width - 320) / 2,
            offsetY = (height - 320) / 2,
        )
        val buffer = packFrame(frame, width, height, rowStride, pixelStride = 1)

        val luminance = QrDecoder.luminanceFromBuffer(buffer, rowStride, 1, width, height)
        assertNotNull("luminance extraction returned nothing", luminance)
        assertEquals(width * height, luminance!!.size)

        val decoded = QrDecoder.decodeLuminance(luminance, width, height)
        assertEquals(payload, decoded)
    }

    @Test
    fun decodesQrFromUnpaddedCameraPlane() {
        val width = 960
        val height = 720
        val rowStride = 960
        val frame = frameWithQr(
            width = width,
            height = height,
            qrPixels = 320,
            offsetX = (width - 320) / 2,
            offsetY = (height - 320) / 2,
        )
        val buffer = packFrame(frame, width, height, rowStride, pixelStride = 1)

        val luminance = QrDecoder.luminanceFromBuffer(buffer, rowStride, 1, width, height)
        assertNotNull(luminance)
        assertEquals(payload, QrDecoder.decodeLuminance(luminance!!, width, height))
    }

    @Test
    fun decodesQrFromInterleavedCameraPlane() {
        val width = 960
        val height = 720
        val rowStride = 1920
        val frame = frameWithQr(
            width = width,
            height = height,
            qrPixels = 320,
            offsetX = (width - 320) / 2,
            offsetY = (height - 320) / 2,
        )
        val buffer = packFrame(frame, width, height, rowStride, pixelStride = 2)

        val luminance = QrDecoder.luminanceFromBuffer(buffer, rowStride, 2, width, height)
        assertNotNull(luminance)
        assertEquals(payload, QrDecoder.decodeLuminance(luminance!!, width, height))
    }

    @Test
    fun decodesSmallQrCode() {
        val width = 960
        val height = 720
        val rowStride = 1024
        val frame = frameWithQr(
            width = width,
            height = height,
            qrPixels = 180,
            offsetX = (width - 180) / 2,
            offsetY = (height - 180) / 2,
        )
        val buffer = packFrame(frame, width, height, rowStride, pixelStride = 1)

        val luminance = QrDecoder.luminanceFromBuffer(buffer, rowStride, 1, width, height)
        assertNotNull(luminance)
        assertEquals(payload, QrDecoder.decodeLuminance(luminance!!, width, height))
    }

    /**
     * The camera hands the frame in the sensor's own orientation, so a code
     * that stands upright on the other phone's screen reaches the decoder
     * turned on its side. Every right angle has to be readable.
     */
    @Test
    fun decodesQrFromEveryRightAngle() {
        val width = 720
        val height = 960
        val frame = frameWithQr(
            width = width,
            height = height,
            qrPixels = 320,
            offsetX = (width - 320) / 2,
            offsetY = (height - 320) / 2,
        )

        for (angle in listOf(90, 180, 270)) {
            val rotated = QrDecoder.rotateLuminance(frame, width, height, angle)
            assertNotNull("the frame was not turned by $angle degrees", rotated)
            val (buffer, rotatedWidth, rotatedHeight) = rotated!!
            val decoded = QrDecoder.decodeLuminance(buffer, rotatedWidth, rotatedHeight)
            assertEquals("the code was not read at $angle degrees", payload, decoded)
        }
    }

    /** A frame that is not turned keeps its own size. */
    @Test
    fun keepsTheFrameWhenNoTurnIsNeeded() {
        val width = 320
        val height = 240
        val frame = ByteArray(width * height) { 0x7F.toByte() }
        assertNull(QrDecoder.rotateLuminance(frame, width, height, 0))
        assertNull(QrDecoder.rotateLuminance(frame, width, height, 45))
    }
}
