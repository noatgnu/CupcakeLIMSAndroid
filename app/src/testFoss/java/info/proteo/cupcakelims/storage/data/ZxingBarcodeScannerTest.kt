package info.proteo.cupcakelims.storage.data

import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZxingBarcodeScannerTest {

    private fun encodeToArgb(payload: String, format: BarcodeFormat, width: Int, height: Int): Pair<IntArray, Pair<Int, Int>> {
        val matrix = MultiFormatWriter().encode(payload, format, width, height)
        val pad = 20
        val outW = matrix.width + pad * 2
        val outH = matrix.height + pad * 2
        val pixels = IntArray(outW * outH) { 0xFFFFFFFF.toInt() }
        for (y in 0 until matrix.height) {
            val rowOffset = (y + pad) * outW + pad
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    pixels[rowOffset + x] = 0xFF000000.toInt()
                }
            }
        }
        return pixels to (outW to outH)
    }

    private fun encodeToYPlane(payload: String, format: BarcodeFormat, width: Int, height: Int): Triple<ByteArray, Int, Int> {
        val matrix: BitMatrix = MultiFormatWriter().encode(payload, format, width, height)
        val pad = 20
        val outW = matrix.width + pad * 2
        val outH = matrix.height + pad * 2
        val yBytes = ByteArray(outW * outH) { 0xFF.toByte() }
        for (y in 0 until matrix.height) {
            val rowOffset = (y + pad) * outW + pad
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    yBytes[rowOffset + x] = 0x00.toByte()
                }
            }
        }
        return Triple(yBytes, outW, outH)
    }

    private fun rotateCw90(input: ByteArray, width: Int, height: Int): Triple<ByteArray, Int, Int> {
        val out = ByteArray(width * height)
        for (y in 0 until height) {
            val dstX = height - 1 - y
            for (x in 0 until width) {
                out[x * height + dstX] = input[y * width + x]
            }
        }
        return Triple(out, height, width)
    }

    @Test
    fun `scanner reports available`() {
        assertTrue(ZxingBarcodeScanner().isAvailable)
    }

    @Test
    fun `decodes generated QR code from ARGB pixels and Y plane`() {
        val payload = "cupcake://reagent?reagentId=42"
        val (pixels, dims) = encodeToArgb(payload, BarcodeFormat.QR_CODE, 240, 240)
        assertEquals(payload, ZxingBarcodeScanner.decodeArgbPixels(pixels, dims.first, dims.second))

        val (yBytes, w, h) = encodeToYPlane(payload, BarcodeFormat.QR_CODE, 240, 240)
        assertEquals(payload, ZxingBarcodeScanner.decodeLuminance(yBytes, w, h, rotationDegrees = 0))
        val (rotBytes, rotW, rotH) = rotateCw90(yBytes, w, h)
        assertEquals(payload, ZxingBarcodeScanner.decodeLuminance(rotBytes, rotW, rotH, rotationDegrees = 270))
    }

    @Test
    fun `decodes generated Code 128 barcode including rotated Y plane`() {
        val payload = "REAGENT-2026-0042"
        val (pixels, dims) = encodeToArgb(payload, BarcodeFormat.CODE_128, 360, 120)
        assertEquals(payload, ZxingBarcodeScanner.decodeArgbPixels(pixels, dims.first, dims.second))

        val (yBytes, w, h) = encodeToYPlane(payload, BarcodeFormat.CODE_128, 360, 120)
        assertEquals(payload, ZxingBarcodeScanner.decodeLuminance(yBytes, w, h, rotationDegrees = 0))
        val (rotBytes, rotW, rotH) = rotateCw90(yBytes, w, h)
        assertEquals(payload, ZxingBarcodeScanner.decodeLuminance(rotBytes, rotW, rotH, rotationDegrees = 270))
    }

    @Test
    fun `decodes generated DataMatrix barcode`() {
        val payload = "DM-LOT-9981"
        val (pixels, dims) = encodeToArgb(payload, BarcodeFormat.DATA_MATRIX, 160, 160)
        assertEquals(payload, ZxingBarcodeScanner.decodeArgbPixels(pixels, dims.first, dims.second))

        val (yBytes, w, h) = encodeToYPlane(payload, BarcodeFormat.DATA_MATRIX, 160, 160)
        assertEquals(payload, ZxingBarcodeScanner.decodeLuminance(yBytes, w, h, rotationDegrees = 0))
    }

    @Test
    fun `decodes generated EAN-13 barcode`() {
        val payload = "5901234123457"
        val (pixels, dims) = encodeToArgb(payload, BarcodeFormat.EAN_13, 360, 140)
        assertEquals(payload, ZxingBarcodeScanner.decodeArgbPixels(pixels, dims.first, dims.second))

        val (yBytes, w, h) = encodeToYPlane(payload, BarcodeFormat.EAN_13, 360, 140)
        assertEquals(payload, ZxingBarcodeScanner.decodeLuminance(yBytes, w, h, rotationDegrees = 0))
    }

    @Test
    fun `decodes generated UPC-A barcode as 12 digits like ML Kit`() {
        val payload = "036000291452"
        val (pixels, dims) = encodeToArgb(payload, BarcodeFormat.UPC_A, 360, 140)
        val decodedArgb = ZxingBarcodeScanner.decodeArgbPixels(pixels, dims.first, dims.second)
        assertEquals(12, decodedArgb?.length)
        assertEquals(payload, decodedArgb)

        val (yBytes, w, h) = encodeToYPlane(payload, BarcodeFormat.UPC_A, 360, 140)
        val decodedY = ZxingBarcodeScanner.decodeLuminance(yBytes, w, h, rotationDegrees = 0)
        assertEquals(12, decodedY?.length)
        assertEquals(payload, decodedY)
    }
}
