package com.nwckeys.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.ChecksumException
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.FormatException
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.WriterException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** A QR code as a square of dark (true) and light (false) modules, without the quiet zone. */
class QrMatrix(val size: Int, private val dark: BooleanArray) {
    operator fun get(x: Int, y: Int): Boolean = dark[y * size + x]
}

/**
 * The only file that uses ZXing, for both directions. Nothing here keeps, logs or writes
 * anything: text goes in and a matrix comes out, or camera brightness goes in and text
 * comes out. Callers treat the text as a secret.
 */
object QrCodes {
    /**
     * Null if the text is too long for a QR code. [dense] uses the lightest error correction,
     * for the transfer codes, which are read off a clean screen and carry the most text.
     */
    fun encode(text: String, dense: Boolean = false): QrMatrix? {
        val bits = try {
            QRCodeWriter().encode(
                text,
                BarcodeFormat.QR_CODE,
                0,
                0,
                mapOf(EncodeHintType.ERROR_CORRECTION to if (dense) ErrorCorrectionLevel.L else ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0),
            )
        } catch (e: WriterException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        val size = bits.width
        return QrMatrix(size, BooleanArray(size * size) { bits.get(it % size, it / size) })
    }

    /**
     * Reads a QR code from one camera frame's brightness values (the Y plane of a YUV
     * image): [width] by [height] pixels, [rowStride] bytes per row. Null if none is found.
     */
    fun decode(luminance: ByteArray, width: Int, height: Int, rowStride: Int): String? {
        if (width <= 0 || height <= 0 || rowStride < width || luminance.size < rowStride * (height - 1) + width) return null
        // The last row may be short in the camera's buffer; pad so ZXing's bounds check passes.
        val data = if (luminance.size >= rowStride * height) luminance else luminance.copyOf(rowStride * height)
        val source = PlanarYUVLuminanceSource(data, rowStride, height, 0, 0, width, height, false)
        val reader = QRCodeReader()
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)
        for (bitmap in listOf(BinaryBitmap(HybridBinarizer(source)), BinaryBitmap(HybridBinarizer(source.invert())))) {
            try {
                return reader.decode(bitmap, hints).text
            } catch (e: NotFoundException) {
                reader.reset()
            } catch (e: ChecksumException) {
                reader.reset()
            } catch (e: FormatException) {
                reader.reset()
            }
        }
        return null
    }
}
