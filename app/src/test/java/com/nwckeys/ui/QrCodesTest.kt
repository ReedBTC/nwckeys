package com.nwckeys.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodesTest {
    // Made up: no wallet has this key or secret.
    private val madeUp = "nostr+walletconnect://" + "ab".repeat(32) +
        "?relay=wss%3A%2F%2Frelay.example.com&relay=wss%3A%2F%2Fnos.lol&secret=" + "cd".repeat(32) + "&lud16=nobody%40example.com"

    /** Draws the matrix the way the screen does (quiet zone of four), [scale] pixels a module, with a row stride wider than the image like a camera buffer. */
    private fun render(matrix: QrMatrix, scale: Int, dark: Byte = 0, light: Byte = -1): Triple<ByteArray, Int, Int> {
        val side = (matrix.size + 8) * scale
        val stride = side + 16
        val pixels = ByteArray(stride * side) { light }
        for (y in 0 until side) for (x in 0 until side) {
            val mx = x / scale - 4
            val my = y / scale - 4
            if (mx in 0 until matrix.size && my in 0 until matrix.size && matrix[mx, my]) pixels[y * stride + x] = dark
        }
        return Triple(pixels, side, stride)
    }

    @Test fun whatIsDrawnReadsBackExactly() {
        val matrix = QrCodes.encode(madeUp)
        assertNotNull(matrix)
        matrix!!
        val (pixels, side, stride) = render(matrix, scale = 4)
        assertEquals(madeUp, QrCodes.decode(pixels, side, side, stride))
    }

    @Test fun lightOnDarkCodesAreReadToo() {
        val matrix = QrCodes.encode(madeUp)!!
        val (pixels, side, stride) = render(matrix, scale = 4, dark = -1, light = 0)
        assertEquals(madeUp, QrCodes.decode(pixels, side, side, stride))
    }

    @Test fun aShortLastRowIsFine() {
        val matrix = QrCodes.encode(madeUp)!!
        val (pixels, side, stride) = render(matrix, scale = 3)
        val trimmed = pixels.copyOf(stride * (side - 1) + side)
        assertEquals(madeUp, QrCodes.decode(trimmed, side, side, stride))
    }

    @Test fun aFullTransferCodeStaysEasyToReadOffAScreen() {
        // The biggest code a transfer makes: a full chunk plus its header. Version 16 (81
        // modules a side) at the lightest error correction, which read reliably from simulated
        // 720p and 1080p camera frames; version 22 did not.
        val items = (1..20).map { n ->
            com.nwckeys.nwc.TransferItem(
                com.nwckeys.nwc.SecretText(madeUp.replace("ab".repeat(32), "%02x".format(n).repeat(32))),
                "A long name for connection number $n", "Some notes about it", "Alby Hub", listOf("Fountain", "Damus"),
            )
        }
        val code = com.nwckeys.nwc.Transfer.encode(items)!!.first()
        val matrix = QrCodes.encode(code, dense = true)!!
        val version = (matrix.size - 17) / 4
        assertTrue("version $version", version <= 16)
        val (pixels, side, stride) = render(matrix, scale = 3)
        assertEquals(code, QrCodes.decode(pixels, side, side, stride))
    }

    @Test fun noCodeMeansNull() {
        assertNull(QrCodes.decode(ByteArray(200 * 200) { -1 }, 200, 200, 200))
        assertNull(QrCodes.decode(ByteArray(10), 200, 200, 200))
    }
}
