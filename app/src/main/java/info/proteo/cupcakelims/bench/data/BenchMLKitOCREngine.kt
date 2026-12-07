package info.proteo.cupcakelims.bench.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import info.proteo.cupcakelims.session.data.WebVTTCue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BenchAndroidCameraInfo(
    val cameraId: String,
    val label: String,
    val lensFacing: Int,
    val isExternal: Boolean
)

data class BenchOCRVideoResult(
    val vtt: String,
    val cues: List<WebVTTCue>,
    val durationSeconds: Double,
    val samplesProcessed: Int
)

object BenchMLKitOCREngine {
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    fun availableCameras(context: Context): List<BenchAndroidCameraInfo> {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return emptyList()
        return runCatching {
            manager.cameraIdList.mapNotNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: return@mapNotNull null
                val isExternal = facing == CameraCharacteristics.LENS_FACING_EXTERNAL
                val label = when (facing) {
                    CameraCharacteristics.LENS_FACING_BACK -> "Back Camera ($id)"
                    CameraCharacteristics.LENS_FACING_FRONT -> "Front Camera ($id)"
                    CameraCharacteristics.LENS_FACING_EXTERNAL -> "USB / External Camera ($id)"
                    else -> "Camera ($id)"
                }
                BenchAndroidCameraInfo(id, label, facing, isExternal)
            }
        }.getOrDefault(emptyList())
    }

    const val BLUR_SHARPNESS_THRESHOLD = 80f

    suspend fun recognize(
        bitmap: Bitmap,
        rois: List<BenchOCRROI>
    ): List<BenchOCRReading> = withContext(Dispatchers.Default) {
        val activeROIs = if (rois.isEmpty()) {
            listOf(BenchOCRROI(label = "Display", x = 0.0, y = 0.0, width = 1.0, height = 1.0))
        } else {
            rois.map { it.clamped() }
        }

        activeROIs.map { roi ->
            val cropped = cropBitmap(bitmap, roi)
            val sharpness = estimateSharpness(cropped)
            val isBlurry = sharpness < BLUR_SHARPNESS_THRESHOLD
            val prepared = upscaleIfSmall(cropped)

            val enhanced = enhanceForInstrumentOCR(prepared, bridgeSegments = false)
            val (enhRaw, enhConf) = extractOrderedText(processBitmap(enhanced))
            var best = BenchOCRParser.parse(enhRaw, roi.label, enhConf, sharpness, isBlurry)

            val sevenSegReading = decodeSevenSegmentReading(
                enhanced = enhanced,
                roiLabel = roi.label,
                fallbackUnit = best.unit,
                sharpness = sharpness,
                isBlurry = isBlurry
            )
            enhanced.recycle()

            if (sevenSegReading != null) {
                best = sevenSegReading
            } else {
                if (best.value == null || best.unit == null || !best.formattedValue.contains('.') || best.confidence < 0.85f) {
                    val bridged = enhanceForInstrumentOCR(prepared, bridgeSegments = true)
                    val (brRaw, brConf) = extractOrderedText(processBitmap(bridged))
                    bridged.recycle()
                    val bridgedReading = BenchOCRParser.parse(brRaw, roi.label, brConf, sharpness, isBlurry)
                    best = chooseBetterReading(bridgedReading, best)
                }

                if (best.value == null || best.unit == null || best.confidence < 0.70f) {
                    val (rawText, rawConf) = extractOrderedText(processBitmap(prepared))
                    val rawReading = BenchOCRParser.parse(rawText, roi.label, rawConf, sharpness, isBlurry)
                    best = chooseBetterReading(best, rawReading)
                }
            }

            if (prepared !== cropped && prepared !== bitmap) {
                prepared.recycle()
            }
            if (cropped !== bitmap) {
                cropped.recycle()
            }
            best
        }
    }

    fun estimateSharpness(bitmap: Bitmap): Float {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 4 || height <= 4) return 0f
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val signal = DoubleArray(pixels.size) { i ->
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            max(r, max(g, b)).toDouble()
        }
        var sum = 0.0
        var sumSq = 0.0
        var n = 0
        val borderX = max(2, width / 16)
        val borderY = max(2, height / 16)
        for (y in borderY until (height - borderY)) {
            val row = y * width
            for (x in borderX until (width - borderX)) {
                val idx = row + x
                val lap = -4.0 * signal[idx] + signal[idx - 1] + signal[idx + 1] + signal[idx - width] + signal[idx + width]
                sum += lap
                sumSq += lap * lap
                n += 1
            }
        }
        if (n == 0) return 0f
        val mean = sum / n
        return max(0.0, (sumSq / n) - (mean * mean)).toFloat()
    }

    private fun chooseBetterReading(a: BenchOCRReading, b: BenchOCRReading): BenchOCRReading {
        val sa = readingQualityScore(a)
        val sb = readingQualityScore(b)
        return when {
            sa > sb -> a
            sb > sa -> b
            a.confidence >= b.confidence -> a
            else -> b
        }
    }

    private fun readingQualityScore(r: BenchOCRReading): Int {
        var score = 0
        if (r.value != null) score += 4
        if (r.unit != null) score += 3
        if (r.formattedValue.contains('.')) score += 3
        score += min(3, r.formattedValue.length / 2)
        return score
    }

    fun enhanceForInstrumentOCR(source: Bitmap, bridgeSegments: Boolean = false): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        val luma = IntArray(pixels.size)
        val maxChan = IntArray(pixels.size)
        var lumaMin = 255
        var lumaMax = 0
        var maxMin = 255
        var maxMax = 0
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val y = (r * 77 + g * 150 + b * 29) shr 8
            val m = max(r, max(g, b))
            luma[i] = y
            maxChan[i] = m
            if (y < lumaMin) lumaMin = y
            if (y > lumaMax) lumaMax = y
            if (m < maxMin) maxMin = m
            if (m > maxMax) maxMax = m
        }

        val signal = if ((maxMax - maxMin) > (lumaMax - lumaMin) + 20) maxChan else luma
        val histogram = IntArray(256)
        for (v in signal) histogram[v] += 1

        val threshold = otsuThreshold(histogram, pixels.size)
        var darkCount = 0
        for (b in 0 until threshold) darkCount += histogram[b]
        val isDarkBackground = darkCount > pixels.size / 2

        var darkSum = 0.0
        var darkWeight = 0
        var lightSum = 0.0
        var lightWeight = 0
        for (b in 0..255) {
            val c = histogram[b]
            if (b < threshold) {
                darkSum += b * c
                darkWeight += c
            } else {
                lightSum += b * c
                lightWeight += c
            }
        }
        val darkMean = if (darkWeight > 0) darkSum / darkWeight else 0.0
        val lightMean = if (lightWeight > 0) lightSum / lightWeight else 255.0
        val spread = max(12.0, lightMean - darkMean)
        val center = if (isDarkBackground) darkMean + spread * 0.56 else darkMean + spread * 0.44
        val halfBand = max(8.0, spread * 0.15)

        var gray = IntArray(pixels.size) { i ->
            val v = signal[i].toDouble()
            val norm = ((v - (center - halfBand)) / (2.0 * halfBand)).coerceIn(0.0, 1.0)
            val mapped = if (isDarkBackground) 1.0 - norm else norm
            (mapped * 255.0).roundToInt().coerceIn(0, 255)
        }

        if (bridgeSegments) {
            val closed = morphFilter(gray, width, height, radius = 3, takeMin = true)
            gray = morphFilter(closed, width, height, radius = 1, takeMin = false)
        }

        val pad = 20
        val outW = width + pad * 2
        val outH = height + pad * 2
        val outPixels = IntArray(outW * outH) { 0xFFFFFFFF.toInt() }
        val inset = min(6, min(width, height) / 24)
        for (y in inset until (height - inset)) {
            val srcRow = y * width
            val dstRow = (y + pad) * outW
            for (x in inset until (width - inset)) {
                val g = gray[srcRow + x]
                outPixels[dstRow + x + pad] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
            }
        }
        return Bitmap.createBitmap(outPixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    private fun morphFilter(input: IntArray, width: Int, height: Int, radius: Int, takeMin: Boolean): IntArray {
        val temp = IntArray(input.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val x0 = max(0, x - radius)
                val x1 = min(width - 1, x + radius)
                var best = input[row + x]
                for (nx in x0..x1) {
                    val v = input[row + nx]
                    if (if (takeMin) v < best else v > best) best = v
                }
                temp[row + x] = best
            }
        }
        val output = IntArray(input.size)
        for (y in 0 until height) {
            val y0 = max(0, y - radius)
            val y1 = min(height - 1, y + radius)
            val row = y * width
            for (x in 0 until width) {
                var best = temp[row + x]
                for (ny in y0..y1) {
                    val v = temp[ny * width + x]
                    if (if (takeMin) v < best else v > best) best = v
                }
                output[row + x] = best
            }
        }
        return output
    }

    private suspend fun decodeSevenSegmentReading(
        enhanced: Bitmap,
        roiLabel: String,
        fallbackUnit: String?,
        sharpness: Float,
        isBlurry: Boolean
    ): BenchOCRReading? {
        val width = enhanced.width
        val height = enhanced.height
        if (width < 40 || height < 24) return null
        val pixels = IntArray(width * height)
        enhanced.getPixels(pixels, 0, width, 0, 0, width, height)
        val isDark = BooleanArray(pixels.size) { i -> (pixels[i] and 0xFF) < 128 }

        val colCounts = IntArray(width)
        for (x in 0 until width) {
            var c = 0
            for (y in 0 until height) {
                if (isDark[y * width + x]) c += 1
            }
            colCounts[x] = c
        }

        val rawSpans = mutableListOf<SpanLike>()
        var inSpan = false
        var startX = 0
        for (x in 0 until width) {
            val hasInk = colCounts[x] >= 2
            if (hasInk && !inSpan) {
                inSpan = true
                startX = x
            } else if (!hasInk && inSpan) {
                inSpan = false
                val span = measureSpan(isDark, width, height, startX, x - 1)
                if (span != null) rawSpans.add(span)
            }
        }
        if (inSpan) {
            val span = measureSpan(isDark, width, height, startX, width - 1)
            if (span != null) rawSpans.add(span)
        }
        if (rawSpans.size < 2) return null

        val maxH = rawSpans.maxOf { it.h }
        if (maxH < 24) return null

        val tallSpans = rawSpans.filter { it.h >= (maxH * 0.72).toInt() }
        if (tallSpans.size < 2) return null
        val refTop = tallSpans.map { it.y0 }.sorted()[tallSpans.size / 2]
        val refBottom = tallSpans.map { it.y1 }.sorted()[tallSpans.size / 2]
        val refHeight = max(1, refBottom - refTop + 1)

        val digits = StringBuilder()
        var digitCount = 0
        var sevenSegStyleHits = 0
        var lastNumericX1 = -1

        for (span in rawSpans) {
            val isDot = span.w <= (refHeight * 0.28) &&
                span.h <= (refHeight * 0.28) &&
                span.y0 >= refTop + (refHeight * 0.62)
            if (isDot && digitCount > 0 && '.' !in digits) {
                digits.append('.')
                lastNumericX1 = span.x1
                continue
            }

            if (span.h < (refHeight * 0.72)) {
                if (digitCount > 0) break else continue
            }

            val decoded = classifySevenSegmentSpan(isDark, width, span.x0, span.x1, refTop, refBottom)
            if (decoded != null) {
                digits.append(decoded.first)
                digitCount += 1
                if (decoded.second) sevenSegStyleHits += 1
                lastNumericX1 = span.x1
            } else {
                if (digitCount > 0) break else return null
            }
        }

        if (digitCount < 2 || sevenSegStyleHits == 0) return null
        val numericText = digits.toString()
        val parsedVal = numericText.toDoubleOrNull() ?: return null

        var unit = fallbackUnit
        if (unit == null && lastNumericX1 in 0 until (width - 12)) {
            val trailingSpans = rawSpans.filter { it.x0 > lastNumericX1 }
            if (trailingSpans.isNotEmpty()) {
                val uLeft = (trailingSpans.minOf { it.x0 } - 8).coerceIn(0, width - 8)
                val uRight = (trailingSpans.maxOf { it.x1 } + 8).coerceIn(uLeft + 8, width)
                val uTop = (trailingSpans.minOf { it.y0 } - 8).coerceIn(0, height - 8)
                val uBottom = (trailingSpans.maxOf { it.y1 } + 8).coerceIn(uTop + 8, height)
                val uW = uRight - uLeft
                val uH = uBottom - uTop
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.BLACK
                    textSize = uH.toFloat() * 1.1f
                    typeface = android.graphics.Typeface.MONOSPACE
                }
                val prefixWidth = paint.measureText("1.0 ").toInt()
                val dstLeft = 24 + prefixWidth
                val padded = Bitmap.createBitmap(dstLeft + uW + 32, uH + 80, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(padded)
                canvas.drawColor(android.graphics.Color.WHITE)
                canvas.drawText("1.0", 24f, 40f + uH * 0.74f, paint)
                val srcRect = Rect(uLeft, uTop, uRight, uBottom)
                val dstRect = Rect(dstLeft, 40, dstLeft + uW, 40 + uH)
                canvas.drawBitmap(enhanced, srcRect, dstRect, null)
                val (uRaw, _) = extractOrderedText(processBitmap(padded))
                padded.recycle()
                unit = BenchOCRParser.parse(uRaw).unit ?: BenchOCRParser.normalizeUnit(uRaw)
            }
        }

        val combinedRaw = if (unit != null) "$numericText $unit" else numericText
        return BenchOCRReading(
            roiLabel = roiLabel,
            rawText = combinedRaw,
            value = parsedVal,
            formattedValue = numericText,
            unit = unit,
            confidence = 0.96f,
            sharpnessScore = sharpness,
            isBlurry = isBlurry
        )
    }

    private fun measureSpan(isDark: BooleanArray, width: Int, height: Int, x0: Int, x1: Int): SpanLike? {
        var minY = height
        var maxY = -1
        for (y in 0 until height) {
            val row = y * width
            for (x in x0..x1) {
                if (isDark[row + x]) {
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    break
                }
            }
        }
        return if (maxY >= minY) SpanLike(x0, x1, minY, maxY) else null
    }

    private data class SpanLike(val x0: Int, val x1: Int, val y0: Int, val y1: Int) {
        val w: Int get() = x1 - x0 + 1
        val h: Int get() = y1 - y0 + 1
    }

    private fun classifySevenSegmentSpan(
        isDark: BooleanArray,
        imgW: Int,
        x0: Int,
        x1: Int,
        y0: Int,
        y1: Int
    ): Pair<Char, Boolean>? {
        val w = (x1 - x0 + 1).toDouble()
        val h = (y1 - y0 + 1).toDouble()
        val aspect = w / h

        fun density(rx0: Double, rx1: Double, ry0: Double, ry1: Double): Double {
            val px0 = (x0 + rx0 * w).toInt().coerceIn(x0, x1)
            val px1 = (x0 + rx1 * w).toInt().coerceIn(px0, x1)
            val py0 = (y0 + ry0 * h).toInt().coerceIn(y0, y1)
            val py1 = (y0 + ry1 * h).toInt().coerceIn(py0, y1)
            var dark = 0
            var total = 0
            for (y in py0..py1) {
                val row = y * imgW
                for (x in px0..px1) {
                    if (isDark[row + x]) dark += 1
                    total += 1
                }
            }
            return if (total == 0) 0.0 else dark.toDouble() / total.toDouble()
        }

        if (aspect in 0.10..0.28) {
            val topBar = density(0.0, 1.0, 0.12, 0.44)
            val botBar = density(0.0, 1.0, 0.56, 0.88)
            return if (topBar >= 0.45 && botBar >= 0.45) '1' to true else null
        }

        if (aspect !in 0.34..0.82) return null

        val upperHole = density(0.36, 0.64, 0.22, 0.38)
        val lowerHole = density(0.36, 0.64, 0.62, 0.78)
        if (upperHole > 0.22 || lowerHole > 0.22) return null

        val segA = density(0.28, 0.72, 0.00, 0.18)
        val segB = density(0.76, 1.00, 0.16, 0.44)
        val segC = density(0.76, 1.00, 0.56, 0.84)
        val segD = density(0.28, 0.72, 0.82, 1.00)
        val segE = density(0.00, 0.24, 0.56, 0.84)
        val segF = density(0.00, 0.24, 0.16, 0.44)
        val segG = density(0.28, 0.72, 0.42, 0.58)

        val probes = listOf(segA, segB, segC, segD, segE, segF, segG)
        var mask = 0
        for (bit in probes.indices) {
            val d = probes[bit]
            if (d in 0.20..0.32) return null
            if (d > 0.32) mask = mask or (1 shl bit)
        }

        val ch = when (mask) {
            0b0111111 -> '0'
            0b0000110 -> '1'
            0b1011011 -> '2'
            0b1001111 -> '3'
            0b1100110 -> '4'
            0b1101101 -> '5'
            0b1111101, 0b1111100 -> '6'
            0b0000111, 0b0100111 -> '7'
            0b1111111 -> '8'
            0b1101111, 0b1100111 -> '9'
            else -> return null
        }

        val topLeftCorner = density(0.00, 0.10, 0.00, 0.08)
        val topRightCorner = density(0.90, 1.00, 0.00, 0.08)
        val isChamferedSevenSeg = (topLeftCorner < 0.30 && topRightCorner < 0.30)
        return ch to isChamferedSevenSeg
    }

    private fun otsuThreshold(histogram: IntArray, total: Int): Int {
        if (total <= 0) return 128
        var sum = 0.0
        for (t in 0..255) sum += t * histogram[t]
        var sumB = 0.0
        var wB = 0
        var maxVariance = -1.0
        var best = 128
        for (t in 0..255) {
            wB += histogram[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * histogram[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val diff = mB - mF
            val variance = wB.toDouble() * wF.toDouble() * diff * diff
            if (variance > maxVariance) {
                maxVariance = variance
                best = t
            }
        }
        return best
    }

    fun cropProofJpeg(bitmap: Bitmap, roi: BenchOCRROI, quality: Int = 85): ByteArray {
        val cropped = cropBitmap(bitmap, roi.clamped())
        val stream = ByteArrayOutputStream()
        cropped.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        if (cropped !== bitmap) {
            cropped.recycle()
        }
        return stream.toByteArray()
    }

    suspend fun recognizeVideo(
        context: Context,
        videoUri: Uri,
        rois: List<BenchOCRROI>,
        intervalSeconds: Double,
        emitMode: BenchOCREmitMode = BenchOCREmitMode.EVERY_INTERVAL,
        recordingMode: BenchOCRRecordingMode = BenchOCRRecordingMode.STANDARD_VIDEO,
        consensusBurstFrames: Int = 3,
        burstStepSeconds: Double = 0.12,
        startTimeMillis: Long = System.currentTimeMillis(),
        onProgress: ((Float, List<BenchOCRReading>) -> Unit)? = null
    ): BenchOCRVideoResult = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, videoUri)
            recognizeWithRetriever(
                retriever = retriever,
                rois = rois,
                intervalSeconds = intervalSeconds,
                emitMode = emitMode,
                recordingMode = recordingMode,
                consensusBurstFrames = consensusBurstFrames,
                burstStepSeconds = burstStepSeconds,
                startTimeMillis = startTimeMillis,
                onProgress = onProgress
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun recognizeVideoFile(
        file: File,
        rois: List<BenchOCRROI>,
        intervalSeconds: Double,
        emitMode: BenchOCREmitMode = BenchOCREmitMode.EVERY_INTERVAL,
        recordingMode: BenchOCRRecordingMode = BenchOCRRecordingMode.STANDARD_VIDEO,
        consensusBurstFrames: Int = 3,
        burstStepSeconds: Double = 0.12,
        startTimeMillis: Long = System.currentTimeMillis(),
        onProgress: ((Float, List<BenchOCRReading>) -> Unit)? = null
    ): BenchOCRVideoResult = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            recognizeWithRetriever(
                retriever = retriever,
                rois = rois,
                intervalSeconds = intervalSeconds,
                emitMode = emitMode,
                recordingMode = recordingMode,
                consensusBurstFrames = consensusBurstFrames,
                burstStepSeconds = burstStepSeconds,
                startTimeMillis = startTimeMillis,
                onProgress = onProgress
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    private suspend fun recognizeWithRetriever(
        retriever: MediaMetadataRetriever,
        rois: List<BenchOCRROI>,
        intervalSeconds: Double,
        emitMode: BenchOCREmitMode,
        recordingMode: BenchOCRRecordingMode,
        consensusBurstFrames: Int,
        burstStepSeconds: Double,
        startTimeMillis: Long,
        onProgress: ((Float, List<BenchOCRReading>) -> Unit)?
    ): BenchOCRVideoResult {
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val durationSeconds = durationMs / 1000.0
        require(durationSeconds > 0.0) { "Video has zero duration" }

        val step = max(0.5, intervalSeconds)
        val burstCount = consensusBurstFrames.coerceIn(1, 3)
        val recorder = BenchOCRStreamRecorder(
            BenchOCRStreamRecorder.Configuration(
                recordingMode = recordingMode,
                emitMode = emitMode,
                intervalSeconds = step,
                startTimeMillis = startTimeMillis,
                roiLabels = rois.map { it.label }
            )
        )

        var t = 0.0
        var samplesProcessed = 0
        while (t < durationSeconds - 0.05) {
            val burstTimes = when (burstCount) {
                1 -> listOf(t)
                2 -> listOf(t, min(durationSeconds - 0.02, t + burstStepSeconds))
                else -> listOf(
                    t,
                    min(durationSeconds - 0.02, t + burstStepSeconds),
                    min(durationSeconds - 0.02, t + burstStepSeconds * 2.0)
                )
            }

            val burstReadings = mutableListOf<List<BenchOCRReading>>()
            for (sampleTime in burstTimes) {
                val timeUs = (sampleTime * 1_000_000.0).toLong()
                val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                if (frame != null) {
                    try {
                        burstReadings.add(recognize(frame, rois))
                    } finally {
                        frame.recycle()
                    }
                }
            }

            val resolved = BenchOCRConsensusFilter.resolve(burstReadings)
            if (resolved.isNotEmpty()) {
                recorder.appendSample(t, resolved)
                samplesProcessed += 1
                onProgress?.invoke((t / durationSeconds).toFloat().coerceIn(0f, 1f), resolved)
            }
            t += step
        }

        onProgress?.invoke(1f, emptyList())
        return BenchOCRVideoResult(
            vtt = recorder.buildWebVTT(),
            cues = recorder.cues,
            durationSeconds = durationSeconds,
            samplesProcessed = samplesProcessed
        )
    }

    private suspend fun processBitmap(bitmap: Bitmap): Text = suspendCancellableCoroutine { cont ->
        val input = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(input)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result)
            }
            .addOnFailureListener { error ->
                if (cont.isActive) cont.resumeWithException(error)
            }
    }

    private fun extractOrderedText(result: Text): Pair<String, Float> {
        val lines = result.textBlocks.flatMap { it.lines }
        if (lines.isEmpty()) return "" to 0f

        val sorted = lines.sortedWith { a, b ->
            val aBox = a.boundingBox
            val bBox = b.boundingBox
            if (aBox == null || bBox == null) return@sortedWith 0
            val aMidY = aBox.centerY()
            val bMidY = bBox.centerY()
            val lineHeight = max(12, max(aBox.height(), bBox.height()))
            if (abs(aMidY - bMidY) > lineHeight / 2) {
                aMidY.compareTo(bMidY)
            } else {
                aBox.left.compareTo(bBox.left)
            }
        }

        val text = sorted.map { it.text.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        val confidences = sorted.mapNotNull { it.confidence }
        val avgConfidence = if (confidences.isNotEmpty()) confidences.average().toFloat() else 0.9f
        return text to avgConfidence
    }

    fun cropBitmap(source: Bitmap, roi: BenchOCRROI): Bitmap {
        val clamped = roi.clamped()
        val left = floor(clamped.x * source.width).toInt().coerceIn(0, max(0, source.width - 8))
        val top = floor(clamped.y * source.height).toInt().coerceIn(0, max(0, source.height - 8))
        val width = (clamped.width * source.width).roundToInt().coerceIn(8, source.width - left)
        val height = (clamped.height * source.height).roundToInt().coerceIn(8, source.height - top)
        return Bitmap.createBitmap(source, left, top, width, height)
    }

    private fun upscaleIfSmall(bitmap: Bitmap): Bitmap {
        val minEdge = min(bitmap.width, bitmap.height)
        if (minEdge >= 160 || minEdge <= 0) return bitmap
        return Bitmap.createScaledBitmap(bitmap, bitmap.width * 2, bitmap.height * 2, true)
    }
}

class BenchAndroidTimeLapseWriter(
    private val outputFile: File,
    width: Int = 640,
    height: Int = 360,
    private val playbackFps: Int = 2
) {
    private val encWidth = max(16, width - (width % 2))
    private val encHeight = max(16, height - (height % 2))
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private var frameIndex = 0L
    private var inputSurface: android.view.Surface? = null

    fun start() {
        if (outputFile.exists()) outputFile.delete()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encWidth, encHeight).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, playbackFps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        inputSurface = encoder.createInputSurface()
        encoder.start()
        codec = encoder
        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        trackIndex = -1
        muxerStarted = false
        frameIndex = 0L
    }

    fun appendFrame(bitmap: Bitmap): Double {
        val surface = inputSurface ?: return 0.0
        val canvas: Canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            surface.lockHardwareCanvas()
        } else {
            surface.lockCanvas(null)
        }
        try {
            canvas.drawBitmap(bitmap, null, Rect(0, 0, encWidth, encHeight), null)
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
        drainEncoder(endOfStream = false)
        val timestampSeconds = frameIndex.toDouble() / playbackFps.toDouble()
        frameIndex += 1
        return timestampSeconds
    }

    fun finish(): File {
        runCatching {
            codec?.signalEndOfInputStream()
            drainEncoder(endOfStream = true)
        }
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { inputSurface?.release() }
        runCatching { if (muxerStarted) muxer?.stop() }
        runCatching { muxer?.release() }
        codec = null
        muxer = null
        inputSurface = null
        muxerStarted = false
        return outputFile
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val encoder = codec ?: return
        val mediaMuxer = muxer ?: return
        val bufferInfo = MediaCodec.BufferInfo()
        while (true) {
            val status = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
            when {
                status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = mediaMuxer.addTrack(encoder.outputFormat)
                        mediaMuxer.start()
                        muxerStarted = true
                    }
                }
                status >= 0 -> {
                    val encodedData = encoder.getOutputBuffer(status)
                    if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            val ptsUs = (frameIndex * 1_000_000L) / playbackFps.toLong()
                            bufferInfo.presentationTimeUs = ptsUs
                            mediaMuxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                        }
                    }
                    encoder.releaseOutputBuffer(status, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }
}
