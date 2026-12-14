package com.flashlink.app.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.nio.ByteBuffer

/**
 * Checks that the QR code the app really shows can be read back.
 *
 * The pairing code of a phone carries the address of the phone and the key of
 * the pair, so it is much longer than the short sample of the other camera
 * tests. Every extra character adds a module to the symbol, and a symbol with
 * many modules has very few pixels per module once the other phone's camera
 * sees it. That is what makes a direct scan fail on some phones.
 *
 * The code below was read off the screen of the phone while the pairing
 * screen was open, so it is the code that a friend really has to scan.
 */
class QrRealCodeCameraTest {
    /** The code exactly as the app shows it, read from the phone's screen. */
    private val realCode =
        "FL1.eyJ2ZXJzaW9uIjoxLCJkZXZpY2VJZCI6IjAxZDQ2NDJiLTBhMzktNDNiNS05NWZlLWYzYjk2YzM0" +
            "Y2YzOSIsImRldmljZU5hbWUiOiJTdW5nbGFzcyIsImhvc3QiOiIxOTIuMTY4LjI5LjE1IiwicG9ydCI6" +
            "ODc2NSwic2VjcmV0IjoiMXlwQnVJX0ZtWjVvSGhEaGg2dTg3TnA5X0VEUlhRZEZkX3NjaUdIdWl3ZyIs" +
            "InJlbGF5VXJsIjpudWxsLCJyZWxheUluYm94IjpudWxsfQ"

    private fun hints(errorCorrection: ErrorCorrectionLevel) = mapOf(
        EncodeHintType.MARGIN to 1,
        EncodeHintType.ERROR_CORRECTION to errorCorrection,
        EncodeHintType.CHARACTER_SET to "UTF-8",
    )

    private fun matrix(size: Int, errorCorrection: ErrorCorrectionLevel): BitMatrix =
        QRCodeWriter().encode(
            realCode,
            BarcodeFormat.QR_CODE,
            size,
            size,
            hints(errorCorrection),
        )

    @Test
    fun theRealCodeIsLong() {
        println("the real pairing code is ${realCode.length} characters")
    }

    @Test
    fun reportsTheModuleCount() {
        for (level in listOf(ErrorCorrectionLevel.L, ErrorCorrectionLevel.M, ErrorCorrectionLevel.Q)) {
            val modules = matrix(1, level).width
            println("error correction ${level.name}: $modules modules")
        }
    }

    /**
     * Draws the QR code into a camera frame the way the other phone's screen
     * is seen by the camera: the screen occupies a part of the frame and the
     * code covers a part of the screen.
     */
    private fun frameWithQr(
        width: Int,
        height: Int,
        qrPixels: Int,
        offsetX: Int,
        offsetY: Int,
    ): ByteArray {
        val frame = ByteArray(width * height) { 0x20 }
        val code = matrix(qrPixels, ErrorCorrectionLevel.L)
        val module = maxOf(1, qrPixels / code.width)
        for (my in 0 until code.height) {
            for (mx in 0 until code.width) {
                if (!code[mx, my]) continue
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

    /**
     * The frame the phone really delivers: 1280x960 with a padded row stride.
     */
    private fun packFrame(luminance: ByteArray, width: Int, height: Int, rowStride: Int): ByteBuffer {
        val capacity = (height - 1) * rowStride + width
        val buffer = ByteBuffer.allocate(capacity)
        for (y in 0 until height) {
            val bytesInRow = if (y == height - 1) width else rowStride
            val row = ByteArray(bytesInRow)
            System.arraycopy(luminance, y * width, row, 0, minOf(width, bytesInRow))
            buffer.put(row)
        }
        buffer.rewind()
        return buffer
    }

    @Test
    fun readsTheRealCodeFromARealisticCameraFrame() {
        val width = 1280
        val height = 960
        val rowStride = 1536

        // The other phone's screen fills most of the frame, and the QR code
        // covers most of that screen.
        for (qrPixels in listOf(700, 500, 400, 320, 240, 180)) {
            val frame = frameWithQr(
                width = width,
                height = height,
                qrPixels = qrPixels,
                offsetX = (width - qrPixels) / 2,
                offsetY = (height - qrPixels) / 2,
            )
            val buffer = packFrame(frame, width, height, rowStride)
            val luminance = QrDecoder.luminanceFromBuffer(buffer, rowStride, 1, width, height)
            assertNotNull(luminance)
            val decoded = QrDecoder.decodeLuminance(luminance!!, width, height)
            println("a code of $qrPixels pixels wide: ${if (decoded == null) "NOT READ" else "read"}")
            assertEquals("the code of $qrPixels pixels was not read", realCode, decoded)
        }
    }

    @Test
    fun readsTheRealCodeWhenItIsTurned() {
        val width = 1280
        val height = 960
        val rowStride = 1536
        val qrPixels = 500
        val frame = frameWithQr(
            width = width,
            height = height,
            qrPixels = qrPixels,
            offsetX = (width - qrPixels) / 2,
            offsetY = (height - qrPixels) / 2,
        )
        val buffer = packFrame(frame, width, height, rowStride)
        val luminance = QrDecoder.luminanceFromBuffer(buffer, rowStride, 1, width, height)!!
        for (angle in listOf(90, 180, 270)) {
            val rotated = QrDecoder.rotateLuminance(luminance, width, height, angle)
            assertNotNull(rotated)
            val (turned, turnedWidth, turnedHeight) = rotated!!
            val decoded = QrDecoder.decodeLuminance(turned, turnedWidth, turnedHeight)
            assertEquals("the code was not read at $angle degrees", realCode, decoded)
        }
    }

    /**
     * The code on the phone's screen is shown at the full width of the screen,
     * so it lands in the middle of the camera picture. The scanner reads that
     * middle part on its own, and that reading has to work as well.
     */
    @Test
    fun readsTheRealCodeFromTheMiddleOfTheFrame() {
        val width = 1280
        val height = 960
        val rowStride = 1536
        val qrPixels = 400
        val frame = frameWithQr(
            width = width,
            height = height,
            qrPixels = qrPixels,
            offsetX = (width - qrPixels) / 2,
            offsetY = (height - qrPixels) / 2,
        )
        val buffer = packFrame(frame, width, height, rowStride)
        val luminance = QrDecoder.luminanceFromBuffer(buffer, rowStride, 1, width, height)!!
        val cropWidth = (width * 0.7f).toInt()
        val cropHeight = (height * 0.7f).toInt()
        val decoded = QrDecoder.decodeLuminance(
            luminance = luminance,
            width = width,
            height = height,
            cropLeft = (width - cropWidth) / 2,
            cropTop = (height - cropHeight) / 2,
            cropWidth = cropWidth,
            cropHeight = cropHeight,
        )
        assertEquals("the code was not read from the middle of the frame", realCode, decoded)
    }

    /**
     * A screen that is lit from one side is hard for the local binarizer. The
     * global one reads the whole picture at once, and that reading has to
     * work as well.
     */
    @Test
    fun readsTheRealCodeWithTheGlobalContrast() {
        val width = 1280
        val height = 960
        val rowStride = 1536
        val qrPixels = 400
        val frame = frameWithQr(
            width = width,
            height = height,
            qrPixels = qrPixels,
            offsetX = (width - qrPixels) / 2,
            offsetY = (height - qrPixels) / 2,
        )
        val buffer = packFrame(frame, width, height, rowStride)
        val luminance = QrDecoder.luminanceFromBuffer(buffer, rowStride, 1, width, height)!!
        val decoded = QrDecoder.decodeLuminance(
            luminance = luminance,
            width = width,
            height = height,
            binarizer = QrDecoder.Binarizer.Global,
        )
        assertEquals("the code was not read with one global contrast", realCode, decoded)
    }

    /**
     * A screen that is darker on one side than on the other is what the local
     * binarizer is good at: it looks at small blocks of the picture, so it
     * still finds the black and white of the code on a shaded screen.
     *
     * The global one uses a single threshold for the whole picture, so it
     * cannot read such a frame. That is why both are tried.
     */
    @Test
    fun readsTheRealCodeOnAFrameThatIsLitFromOneSide() {
        val width = 1280
        val height = 960
        val rowStride = 1536
        val qrPixels = 400
        val frame = frameWithQr(
            width = width,
            height = height,
            qrPixels = qrPixels,
            offsetX = (width - qrPixels) / 2,
            offsetY = (height - qrPixels) / 2,
        )
        // The left half of the picture is much darker than the right half.
        for (y in 0 until height) {
            for (x in 0 until width) {
                val shade = if (x < width / 2) 90 else 255
                val index = y * width + x
                frame[index] = if (frame[index] == 0x00.toByte()) 0x00.toByte() else shade.toByte()
            }
        }
        val buffer = packFrame(frame, width, height, rowStride)
        val luminance = QrDecoder.luminanceFromBuffer(buffer, rowStride, 1, width, height)!!
        val decoded = QrDecoder.decodeLuminance(
            luminance = luminance,
            width = width,
            height = height,
        )
        assertEquals("the code was not read on a frame lit from one side", realCode, decoded)
    }
}
