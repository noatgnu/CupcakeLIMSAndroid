package info.proteo.cupcakelims.storage.data

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ZxingBarcodeScanner @Inject constructor() : BarcodeScanner {
    override val isAvailable: Boolean = true

    override fun createAnalyzer(onBarcodesDetected: (List<String>) -> Unit): BarcodeAnalyzerHandle {
        val reader = createReader()
        val imageAnalyzer = ImageAnalysis.Analyzer { imageProxy ->
            try {
                val yPlane = extractYPlane(imageProxy)
                val decoded = decodeLuminance(
                    reader = reader,
                    yBytes = yPlane,
                    width = imageProxy.width,
                    height = imageProxy.height,
                    rotationDegrees = imageProxy.imageInfo.rotationDegrees
                )
                if (!decoded.isNullOrBlank()) {
                    onBarcodesDetected(listOf(decoded))
                }
            } finally {
                imageProxy.close()
            }
        }
        return object : BarcodeAnalyzerHandle {
            override val analyzer: ImageAnalysis.Analyzer = imageAnalyzer
            override fun close() {
                reader.reset()
            }
        }
    }

    companion object {
        val SUPPORTED_FORMATS: List<BarcodeFormat> = listOf(
            BarcodeFormat.QR_CODE,
            BarcodeFormat.DATA_MATRIX,
            BarcodeFormat.AZTEC,
            BarcodeFormat.PDF_417,
            BarcodeFormat.CODE_128,
            BarcodeFormat.CODE_39,
            BarcodeFormat.CODE_93,
            BarcodeFormat.CODABAR,
            BarcodeFormat.ITF,
            BarcodeFormat.EAN_13,
            BarcodeFormat.EAN_8,
            BarcodeFormat.UPC_A,
            BarcodeFormat.UPC_E
        )

        fun createReader(): MultiFormatReader = MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to SUPPORTED_FORMATS,
                    DecodeHintType.TRY_HARDER to true
                )
            )
        }

        fun decodeArgbPixels(pixels: IntArray, width: Int, height: Int): String? {
            if (width <= 0 || height <= 0 || pixels.size < width * height) return null
            val reader = createReader()
            val source = RGBLuminanceSource(width, height, pixels)
            return decodeWithFallback(reader, source)
        }

        fun decodeLuminance(
            yBytes: ByteArray,
            width: Int,
            height: Int,
            rotationDegrees: Int = 0
        ): String? = decodeLuminance(createReader(), yBytes, width, height, rotationDegrees)

        internal fun decodeLuminance(
            reader: MultiFormatReader,
            yBytes: ByteArray,
            width: Int,
            height: Int,
            rotationDegrees: Int
        ): String? {
            if (width <= 0 || height <= 0 || yBytes.size < width * height) return null
            val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
            val (uprightBytes, uprightW, uprightH) = when (normalizedRotation) {
                90 -> Triple(rotate90(yBytes, width, height), height, width)
                180 -> Triple(rotate180(yBytes, width, height), width, height)
                270 -> Triple(rotate270(yBytes, width, height), height, width)
                else -> Triple(yBytes, width, height)
            }
            val uprightSource = PlanarYUVLuminanceSource(
                uprightBytes,
                uprightW,
                uprightH,
                0,
                0,
                uprightW,
                uprightH,
                false
            )
            decodeWithFallback(reader, uprightSource)?.let { return it }

            if (normalizedRotation == 90 || normalizedRotation == 270) {
                val rawSource = PlanarYUVLuminanceSource(
                    yBytes,
                    width,
                    height,
                    0,
                    0,
                    width,
                    height,
                    false
                )
                return decodeWithFallback(reader, rawSource)
            }
            return null
        }

        private fun decodeWithFallback(
            reader: MultiFormatReader,
            source: com.google.zxing.LuminanceSource
        ): String? {
            return try {
                reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text?.takeIf(String::isNotBlank)
            } catch (_: NotFoundException) {
                try {
                    reader.reset()
                    reader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(source))).text?.takeIf(String::isNotBlank)
                } catch (_: NotFoundException) {
                    null
                }
            } finally {
                reader.reset()
            }
        }

        private fun extractYPlane(imageProxy: ImageProxy): ByteArray {
            val plane = imageProxy.planes[0]
            val width = imageProxy.width
            val height = imageProxy.height
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val buffer = plane.buffer
            buffer.rewind()
            val out = ByteArray(width * height)
            if (pixelStride == 1 && rowStride == width) {
                buffer.get(out, 0, out.size)
            } else {
                val rowBuffer = ByteArray(rowStride)
                for (y in 0 until height) {
                    val remaining = buffer.remaining()
                    if (remaining <= 0) break
                    val toRead = minOf(rowStride, remaining)
                    buffer.get(rowBuffer, 0, toRead)
                    if (pixelStride == 1) {
                        val copyLen = minOf(width, toRead)
                        System.arraycopy(rowBuffer, 0, out, y * width, copyLen)
                    } else {
                        for (x in 0 until width) {
                            val idx = x * pixelStride
                            if (idx < toRead) {
                                out[y * width + x] = rowBuffer[idx]
                            }
                        }
                    }
                }
            }
            return out
        }

        private fun rotate90(input: ByteArray, width: Int, height: Int): ByteArray {
            val output = ByteArray(width * height)
            for (y in 0 until height) {
                val srcRow = y * width
                val dstX = height - 1 - y
                for (x in 0 until width) {
                    output[x * height + dstX] = input[srcRow + x]
                }
            }
            return output
        }

        private fun rotate180(input: ByteArray, width: Int, height: Int): ByteArray {
            val size = width * height
            val output = ByteArray(size)
            for (i in 0 until size) {
                output[size - 1 - i] = input[i]
            }
            return output
        }

        private fun rotate270(input: ByteArray, width: Int, height: Int): ByteArray {
            val output = ByteArray(width * height)
            for (y in 0 until height) {
                val srcRow = y * width
                for (x in 0 until width) {
                    output[(width - 1 - x) * height + y] = input[srcRow + x]
                }
            }
            return output
        }
    }
}
