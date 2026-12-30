package info.proteo.cupcakelims.bench.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class MlKitOcrBackend @Inject constructor() : OcrTextBackend {
    override val isAvailable: Boolean = true

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    override suspend fun recognizeBoxes(bitmap: Bitmap): List<BenchOCRTextBox> {
        val result = processBitmap(bitmap)
        return result.textBlocks.flatMap { it.lines }.map { line ->
            BenchOCRTextBox(
                text = line.text,
                boundingBox = line.boundingBox,
                confidence = line.confidence
            )
        }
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
}

object BenchMLKitOCREngine {
    private val engine by lazy { BenchOCREngine(MlKitOcrBackend()) }

    const val BLUR_SHARPNESS_THRESHOLD = BenchOCREngine.BLUR_SHARPNESS_THRESHOLD

    fun availableCameras(context: Context): List<BenchAndroidCameraInfo> =
        BenchOCREngine.listAvailableCameras(context)

    suspend fun recognize(
        bitmap: Bitmap,
        rois: List<BenchOCRROI>
    ): List<BenchOCRReading> = engine.recognize(bitmap, rois)

    fun estimateSharpness(bitmap: Bitmap): Float =
        BenchOCREngine.estimateSharpness(bitmap)

    fun enhanceForInstrumentOCR(source: Bitmap, bridgeSegments: Boolean = false): Bitmap =
        BenchOCREngine.enhanceForInstrumentOCR(source, bridgeSegments)

    fun cropProofJpeg(bitmap: Bitmap, roi: BenchOCRROI, quality: Int = 85): ByteArray =
        BenchOCREngine.encodeProofJpeg(bitmap, roi, quality)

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
    ): BenchOCRVideoResult = engine.recognizeVideo(
        context = context,
        videoUri = videoUri,
        rois = rois,
        intervalSeconds = intervalSeconds,
        emitMode = emitMode,
        recordingMode = recordingMode,
        consensusBurstFrames = consensusBurstFrames,
        burstStepSeconds = burstStepSeconds,
        startTimeMillis = startTimeMillis,
        onProgress = onProgress
    )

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
    ): BenchOCRVideoResult = engine.recognizeVideoFile(
        file = file,
        rois = rois,
        intervalSeconds = intervalSeconds,
        emitMode = emitMode,
        recordingMode = recordingMode,
        consensusBurstFrames = consensusBurstFrames,
        burstStepSeconds = burstStepSeconds,
        startTimeMillis = startTimeMillis,
        onProgress = onProgress
    )

    fun cropBitmap(source: Bitmap, roi: BenchOCRROI): Bitmap =
        BenchOCREngine.cropBitmap(source, roi)
}
