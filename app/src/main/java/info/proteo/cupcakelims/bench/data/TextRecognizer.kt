package info.proteo.cupcakelims.bench.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import info.proteo.cupcakelims.session.data.WebVTTCue
import java.io.File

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

data class BenchOCRTextBox(
    val text: String,
    val boundingBox: Rect?,
    val confidence: Float?
)

interface OcrTextBackend {
    val isAvailable: Boolean
    suspend fun recognizeBoxes(bitmap: Bitmap): List<BenchOCRTextBox>
}

interface TextRecognizer {
    val isAvailable: Boolean

    fun availableCameras(context: Context): List<BenchAndroidCameraInfo>

    suspend fun recognize(
        bitmap: Bitmap,
        rois: List<BenchOCRROI>
    ): List<BenchOCRReading>

    fun cropProofJpeg(bitmap: Bitmap, roi: BenchOCRROI, quality: Int = 85): ByteArray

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
    ): BenchOCRVideoResult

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
    ): BenchOCRVideoResult
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface TextRecognizerEntryPoint {
    fun textRecognizer(): TextRecognizer
}
