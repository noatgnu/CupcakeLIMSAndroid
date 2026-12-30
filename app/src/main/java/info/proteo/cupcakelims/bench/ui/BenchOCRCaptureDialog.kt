package info.proteo.cupcakelims.bench.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraCharacteristics
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import dagger.hilt.android.EntryPointAccessors
import info.proteo.cupcakelims.bench.data.BenchAndroidTimeLapseWriter
import info.proteo.cupcakelims.bench.data.BenchOCRCaptureQuality
import info.proteo.cupcakelims.bench.data.BenchOCRConsensusFilter
import info.proteo.cupcakelims.bench.data.BenchOCREmitMode
import info.proteo.cupcakelims.bench.data.BenchOCRInstrumentPreset
import info.proteo.cupcakelims.bench.data.BenchOCRParser
import info.proteo.cupcakelims.bench.data.BenchOCRROI
import info.proteo.cupcakelims.bench.data.BenchOCRReading
import info.proteo.cupcakelims.bench.data.BenchOCRRecordingMode
import info.proteo.cupcakelims.bench.data.BenchOCRStreamRecorder
import info.proteo.cupcakelims.bench.data.TextRecognizerEntryPoint
import info.proteo.cupcakelims.session.data.WebVTTCue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

object BenchOCRTestHooks {
    @Volatile
    var staticFixtureFile: File? = null

    @Volatile
    var streamFixtureFile: File? = null
}

enum class BenchOCRCaptureMode(val title: String) {
    STATIC_DISPLAY("Static Display"),
    CONTINUOUS_STREAM("Stream -> WebVTT")
}

enum class BenchOCRInputSource(val title: String) {
    LIVE_CAMERA("Camera"),
    IMPORTED_FILE("Photo / Video")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalCamera2Interop::class)
@Composable
fun BenchOCRCaptureDialog(
    initialMode: BenchOCRCaptureMode = BenchOCRCaptureMode.STATIC_DISPLAY,
    initialPreset: BenchOCRInstrumentPreset = BenchOCRInstrumentPreset.GENERAL,
    quality: BenchOCRCaptureQuality = BenchOCRCaptureQuality.MAXIMUM,
    onQualityChange: (BenchOCRCaptureQuality) -> Unit = {},
    screenReaderAnnouncement: Pair<Long, String>? = null,
    onSpeak: (String) -> Unit,
    onSaveStatic: (noteText: String, proofJpeg: ByteArray?, readings: List<BenchOCRReading>) -> Unit,
    onSaveStream: (videoBytes: ByteArray, fileExtension: String, vtt: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var captureMode by remember { mutableStateOf(initialMode) }
    var inputSource by remember { mutableStateOf(BenchOCRInputSource.LIVE_CAMERA) }
    var preset by remember { mutableStateOf(initialPreset) }
    var rois by remember { mutableStateOf(initialPreset.defaultROIs()) }
    var selectedRoiId by remember { mutableStateOf(rois.firstOrNull()?.id) }

    val textRecognizer = remember(context) {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            TextRecognizerEntryPoint::class.java
        ).textRecognizer()
    }
    val cameras = remember(textRecognizer) { textRecognizer.availableCameras(context) }
    var selectedCameraId by remember {
        mutableStateOf(
            cameras.firstOrNull { it.lensFacing == CameraCharacteristics.LENS_FACING_BACK }?.cameraId
                ?: cameras.firstOrNull()?.cameraId
                ?: ""
        )
    }
    var cameraMenuOpen by remember { mutableStateOf(false) }
    var qualityMenuOpen by remember { mutableStateOf(false) }
    var presetMenuOpen by remember { mutableStateOf(false) }
    var intervalMenuOpen by remember { mutableStateOf(false) }
    var emitMenuOpen by remember { mutableStateOf(false) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
    }

    var importedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var importedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var importedVideoExt by remember { mutableStateOf("mp4") }

    val latestFrameRef = remember { AtomicReference<Bitmap?>(null) }
    var activeVideoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }

    var latestReadings by remember { mutableStateOf<List<BenchOCRReading>>(emptyList()) }
    var editableNoteText by remember { mutableStateOf("") }
    var proofJpeg by remember { mutableStateOf<ByteArray?>(null) }

    var recordingMode by remember { mutableStateOf(BenchOCRRecordingMode.STANDARD_VIDEO) }
    var emitMode by remember { mutableStateOf(BenchOCREmitMode.ON_CHANGE_ONLY) }
    var intervalSeconds by remember { mutableDoubleStateOf(2.0) }
    var isStreaming by remember { mutableStateOf(false) }
    var isAnalyzingVideo by remember { mutableStateOf(false) }
    var analysisProgress by remember { mutableFloatStateOf(0f) }
    var streamJob by remember { mutableStateOf<Job?>(null) }
    var streamRecorder by remember { mutableStateOf<BenchOCRStreamRecorder?>(null) }
    var timeLapseWriter by remember { mutableStateOf<BenchAndroidTimeLapseWriter?>(null) }
    var pendingVideoFile by remember { mutableStateOf<File?>(null) }
    var generatedVTT by remember { mutableStateOf("") }
    var liveCues by remember { mutableStateOf<List<WebVTTCue>>(emptyList()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        errorMessage = null
        val mime = context.contentResolver.getType(uri).orEmpty()
        scope.launch(Dispatchers.IO) {
            if (mime.startsWith("video/")) {
                val ext = when {
                    mime.contains("quicktime") -> "mov"
                    else -> "mp4"
                }
                val retriever = MediaMetadataRetriever()
                val thumb = runCatching {
                    retriever.setDataSource(context, uri)
                    retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }.getOrNull()
                runCatching { retriever.release() }
                withContext(Dispatchers.Main) {
                    importedVideoUri = uri
                    importedVideoExt = ext
                    importedBitmap = thumb
                    captureMode = BenchOCRCaptureMode.CONTINUOUS_STREAM
                    statusMessage = "Loaded video file. Position ROIs and tap Analyze Video."
                }
            } else {
                val bmp = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (bmp != null) {
                        importedBitmap = bmp
                        importedVideoUri = null
                        captureMode = BenchOCRCaptureMode.STATIC_DISPLAY
                        statusMessage = "Loaded image. Position ROIs and tap Read Display."
                    } else {
                        errorMessage = "Could not decode selected image."
                    }
                }
            }
        }
    }

    LaunchedEffect(recordingMode) {
        if (intervalSeconds !in recordingMode.suggestedIntervals) {
            intervalSeconds = recordingMode.suggestedIntervals.first()
        }
    }

    LaunchedEffect(captureMode) {
        val fixture = if (captureMode == BenchOCRCaptureMode.STATIC_DISPLAY) {
            BenchOCRTestHooks.staticFixtureFile
        } else {
            BenchOCRTestHooks.streamFixtureFile
        }
        if (fixture != null && fixture.exists()) {
            inputSource = BenchOCRInputSource.IMPORTED_FILE
            withContext(Dispatchers.IO) {
                if (fixture.extension.equals("mp4", ignoreCase = true) || fixture.extension.equals("mov", ignoreCase = true)) {
                    val retriever = MediaMetadataRetriever()
                    val thumb = runCatching {
                        retriever.setDataSource(fixture.absolutePath)
                        retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }.getOrNull()
                    runCatching { retriever.release() }
                    withContext(Dispatchers.Main) {
                        importedVideoUri = Uri.fromFile(fixture)
                        importedVideoExt = fixture.extension.lowercase()
                        importedBitmap = thumb
                    }
                } else {
                    val bmp = runCatching { BitmapFactory.decodeFile(fixture.absolutePath) }.getOrNull()
                    withContext(Dispatchers.Main) {
                        if (bmp != null) {
                            importedBitmap = bmp
                            importedVideoUri = null
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            streamJob?.cancel()
            activeRecording?.stop()
            latestFrameRef.getAndSet(null)?.recycle()
        }
    }

    fun copyLatestFrame(): Bitmap? {
        val current = latestFrameRef.get() ?: return null
        if (current.isRecycled) return null
        return runCatching { current.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
    }

    fun runStaticOCR() {
        errorMessage = null
        val frame = if (inputSource == BenchOCRInputSource.LIVE_CAMERA) copyLatestFrame() else importedBitmap
        if (frame == null) {
            errorMessage = "No frame available yet. Point camera at display or import a photo."
            return
        }
        scope.launch {
            runCatching {
                textRecognizer.recognize(frame, rois)
            }.onSuccess { readings ->
                latestReadings = readings
                editableNoteText = BenchOCRParser.formatCueText(readings)
                val firstRoi = rois.firstOrNull()
                proofJpeg = if (firstRoi != null) textRecognizer.cropProofJpeg(frame, firstRoi) else null
                val spoken = BenchOCRParser.spokenSummary(readings)
                statusMessage = spoken
                onSpeak(spoken)
                if (inputSource == BenchOCRInputSource.LIVE_CAMERA) {
                    frame.recycle()
                }
            }.onFailure { err ->
                errorMessage = err.message ?: "OCR failed"
                if (inputSource == BenchOCRInputSource.LIVE_CAMERA) {
                    frame.recycle()
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startLiveStream() {
        errorMessage = null
        generatedVTT = ""
        liveCues = emptyList()
        val outDir = File(context.cacheDir, "bench_ocr_streams").apply { mkdirs() }
        val outFile = File(outDir, "cupcake_ocr_${System.currentTimeMillis()}.mp4")
        pendingVideoFile = outFile

        val recorder = BenchOCRStreamRecorder(
            BenchOCRStreamRecorder.Configuration(
                recordingMode = recordingMode,
                emitMode = emitMode,
                intervalSeconds = if (recordingMode == BenchOCRRecordingMode.TIME_LAPSE) 0.5 else intervalSeconds,
                startTimeMillis = System.currentTimeMillis(),
                roiLabels = rois.map { it.label }
            )
        )
        streamRecorder = recorder

        if (recordingMode == BenchOCRRecordingMode.STANDARD_VIDEO) {
            val vc = activeVideoCapture
            if (vc == null) {
                errorMessage = "Camera video capture is not ready yet."
                return
            }
            val outputOptions = FileOutputOptions.Builder(outFile).build()
            activeRecording = vc.output
                .prepareRecording(context, outputOptions)
                .start(ContextCompat.getMainExecutor(context)) { event ->
                    if (event is VideoRecordEvent.Finalize && event.hasError()) {
                        errorMessage = "Video recording error (${event.error})"
                    }
                }
        } else {
            val writer = BenchAndroidTimeLapseWriter(outFile, width = 640, height = 360, playbackFps = 2)
            runCatching { writer.start() }.onFailure { err ->
                errorMessage = "Could not start time-lapse encoder: ${err.message}"
                return
            }
            timeLapseWriter = writer
        }

        isStreaming = true
        statusMessage = "Recording ${recordingMode.title} with ${intervalSeconds.toInt()}s OCR sampling..."
        val startMs = System.currentTimeMillis()
        val activeRois = rois
        val sampleInterval = intervalSeconds
        val mode = recordingMode

        streamJob = scope.launch {
            while (isActive) {
                val burst = mutableListOf<List<BenchOCRReading>>()
                var lastFrame: Bitmap? = null
                for (i in 0 until 3) {
                    val snap = copyLatestFrame()
                    if (snap != null) {
                        lastFrame?.recycle()
                        lastFrame = snap
                        runCatching { textRecognizer.recognize(snap, activeRois) }
                            .onSuccess { burst.add(it) }
                    }
                    if (i < 2) delay(120L)
                }
                val resolved = BenchOCRConsensusFilter.resolve(burst)
                val ts = if (mode == BenchOCRRecordingMode.TIME_LAPSE && lastFrame != null) {
                    timeLapseWriter?.appendFrame(lastFrame) ?: 0.0
                } else {
                    (System.currentTimeMillis() - startMs) / 1000.0
                }
                lastFrame?.recycle()
                if (resolved.isNotEmpty()) {
                    recorder.appendSample(ts, resolved)
                    liveCues = recorder.cues
                    latestReadings = resolved
                }
                val sleepMs = ((sampleInterval - 0.24).coerceAtLeast(0.3) * 1000.0).toLong()
                delay(sleepMs)
            }
        }
    }

    fun stopLiveStream() {
        streamJob?.cancel()
        streamJob = null
        isStreaming = false

        if (recordingMode == BenchOCRRecordingMode.STANDARD_VIDEO) {
            activeRecording?.stop()
            activeRecording = null
        } else {
            pendingVideoFile = timeLapseWriter?.finish()
            timeLapseWriter = null
        }

        val recorder = streamRecorder
        if (recorder != null) {
            generatedVTT = recorder.buildWebVTT()
            liveCues = recorder.cues
            statusMessage = "Recorded ${liveCues.size} OCR cues into WebVTT."
            onSpeak("OCR stream stopped. ${liveCues.size} readings captured.")
        }
    }

    fun analyzeImportedVideo() {
        val uri = importedVideoUri ?: return
        errorMessage = null
        isAnalyzingVideo = true
        analysisProgress = 0f
        generatedVTT = ""
        liveCues = emptyList()

        scope.launch {
            runCatching {
                textRecognizer.recognizeVideo(
                    context = context,
                    videoUri = uri,
                    rois = rois,
                    intervalSeconds = intervalSeconds,
                    emitMode = emitMode,
                    recordingMode = recordingMode,
                    onProgress = { progress, _ ->
                        analysisProgress = progress
                    }
                )
            }.onSuccess { result ->
                generatedVTT = result.vtt
                liveCues = result.cues
                statusMessage = "Extracted ${result.cues.size} OCR cues from video."
                onSpeak("Video analysis complete. ${result.cues.size} readings captured.")
            }.onFailure { err ->
                errorMessage = err.message ?: "Video OCR failed"
            }
            isAnalyzingVideo = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Instrument Display OCR") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close OCR")
                        }
                    }
                )
            },
            bottomBar = {
                if (screenReaderAnnouncement != null) {
                    BenchScreenReaderAnnouncer(screenReaderAnnouncement)
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BenchOCRCaptureMode.entries.forEach { mode ->
                        FilterChip(
                            selected = captureMode == mode,
                            onClick = { captureMode = mode },
                            label = { Text(mode.title) }
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BenchOCRInputSource.entries.forEach { src ->
                        FilterChip(
                            selected = inputSource == src,
                            onClick = { inputSource = src },
                            label = { Text(src.title) }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (inputSource == BenchOCRInputSource.LIVE_CAMERA && cameras.isNotEmpty()) {
                        Box {
                            OutlinedButton(onClick = { cameraMenuOpen = true }, enabled = !isStreaming) {
                                Icon(Icons.Outlined.Cameraswitch, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cam")
                            }
                            DropdownMenu(expanded = cameraMenuOpen, onDismissRequest = { cameraMenuOpen = false }) {
                                cameras.forEach { cam ->
                                    DropdownMenuItem(
                                        text = { Text(cam.label) },
                                        onClick = {
                                            cameraMenuOpen = false
                                            selectedCameraId = cam.cameraId
                                        }
                                    )
                                }
                            }
                        }
                        Box {
                            OutlinedButton(onClick = { qualityMenuOpen = true }, enabled = !isStreaming) {
                                Text(quality.label)
                            }
                            DropdownMenu(expanded = qualityMenuOpen, onDismissRequest = { qualityMenuOpen = false }) {
                                BenchOCRCaptureQuality.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        onClick = {
                                            qualityMenuOpen = false
                                            onQualityChange(option)
                                        }
                                    )
                                }
                            }
                        }
                    } else if (inputSource == BenchOCRInputSource.IMPORTED_FILE) {
                        OutlinedButton(onClick = {
                            filePickerLauncher.launch(
                                if (captureMode == BenchOCRCaptureMode.STATIC_DISPLAY) arrayOf("image/*") else arrayOf("video/*", "image/*")
                            )
                        }) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Choose File")
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (inputSource == BenchOCRInputSource.LIVE_CAMERA) {
                        if (!hasCameraPermission) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Camera permission needed for live OCR", color = Color.White, style = MaterialTheme.typography.bodySmall)
                                Button(onClick = { cameraPermLauncher.launch(Manifest.permission.CAMERA) }) {
                                    Text("Grant Camera Permission")
                                }
                            }
                        } else {
                            BenchCameraXPreview(
                                cameraId = selectedCameraId,
                                lifecycleOwner = lifecycleOwner,
                                quality = quality,
                                onFrame = { bmp ->
                                    val prev = latestFrameRef.getAndSet(bmp)
                                    if (prev != null && prev !== bmp && !prev.isRecycled) {
                                        prev.recycle()
                                    }
                                },
                                onVideoCaptureReady = { vc -> activeVideoCapture = vc }
                            )
                        }
                    } else {
                        val bmp = importedBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Instrument preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Select an instrument display photo or video", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                Button(onClick = {
                                    filePickerLauncher.launch(
                                        if (captureMode == BenchOCRCaptureMode.STATIC_DISPLAY) arrayOf("image/*") else arrayOf("video/*", "image/*")
                                    )
                                }) {
                                    Text("Choose File")
                                }
                            }
                        }
                    }

                    BenchAndroidROIOverlay(
                        rois = rois,
                        selectedId = selectedRoiId,
                        onSelect = { selectedRoiId = it },
                        onUpdate = { idx, updated ->
                            rois = rois.toMutableList().apply { set(idx, updated.clamped()) }
                        }
                    )
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Display Regions (ROI)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Box {
                                OutlinedButton(onClick = { presetMenuOpen = true }) {
                                    Text(preset.title)
                                }
                                DropdownMenu(expanded = presetMenuOpen, onDismissRequest = { presetMenuOpen = false }) {
                                    BenchOCRInstrumentPreset.entries.forEach { p ->
                                        DropdownMenuItem(
                                            text = { Text(p.title) },
                                            onClick = {
                                                presetMenuOpen = false
                                                preset = p
                                                rois = p.defaultROIs()
                                                selectedRoiId = rois.firstOrNull()?.id
                                            }
                                        )
                                    }
                                }
                            }
                            if (rois.size < 3) {
                                OutlinedButton(onClick = {
                                    val next = BenchOCRROI(
                                        label = "ROI ${rois.size + 1}",
                                        x = 0.15,
                                        y = (0.20 + rois.size * 0.22).coerceAtMost(0.65),
                                        width = 0.70,
                                        height = 0.24
                                    )
                                    rois = rois + next
                                    selectedRoiId = next.id
                                }) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text("ROI")
                                }
                            }
                        }
                        rois.forEachIndexed { idx, roi ->
                            val roiName = roi.label.ifBlank { "ROI ${idx + 1}" }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = roi.label,
                                    onValueChange = { newLabel ->
                                        rois = rois.toMutableList().apply { set(idx, roi.copy(label = newLabel)) }
                                    },
                                    label = { Text("ROI ${idx + 1}") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        val updated = roi.copy(width = roi.width - 0.05, height = roi.height - 0.05).clamped()
                                        rois = rois.toMutableList().apply { set(idx, updated) }
                                        selectedRoiId = roi.id
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("benchOcrShrinkRoi_${roi.id}")
                                ) {
                                    Icon(Icons.Outlined.Remove, contentDescription = "Shrink $roiName")
                                }
                                IconButton(
                                    onClick = {
                                        val updated = roi.copy(width = roi.width + 0.05, height = roi.height + 0.05).clamped()
                                        rois = rois.toMutableList().apply { set(idx, updated) }
                                        selectedRoiId = roi.id
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("benchOcrExpandRoi_${roi.id}")
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = "Expand $roiName")
                                }
                                if (rois.size > 1) {
                                    IconButton(
                                        onClick = {
                                            rois = rois.filterNot { it.id == roi.id }
                                        },
                                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Remove $roiName")
                                    }
                                }
                            }
                        }
                    }
                }

                if (captureMode == BenchOCRCaptureMode.STATIC_DISPLAY) {
                    Button(
                        onClick = { runStaticOCR() },
                        modifier = Modifier.fillMaxWidth().testTag("bench_ocr_read_display")
                    ) {
                        Icon(Icons.Outlined.DocumentScanner, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Read Display")
                    }

                    if (latestReadings.isNotEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (latestReadings.any { it.isBlurry }) {
                                    Text(
                                        "Display appears blurry. Move closer or refocus for best accuracy.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                Text("Detected Reading", style = MaterialTheme.typography.titleSmall)
                                OutlinedTextField(
                                    value = editableNoteText,
                                    onValueChange = { editableNoteText = it },
                                    label = { Text("Reading Note") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                latestReadings.forEach { reading ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(reading.roiLabel.ifEmpty { "Value" }, style = MaterialTheme.typography.labelMedium)
                                        Text(reading.displayString.ifEmpty { reading.rawText }, fontFamily = FontFamily.Monospace)
                                    }
                                }
                                Button(
                                    onClick = {
                                        onSaveStatic(editableNoteText, proofJpeg, latestReadings)
                                        onDismiss()
                                    },
                                    enabled = editableNoteText.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth().testTag("bench_ocr_save_static")
                                ) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (proofJpeg != null) "Save Note + Proof Image" else "Save Reading Note")
                                }
                            }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BenchOCRRecordingMode.entries.forEach { mode ->
                            FilterChip(
                                selected = recordingMode == mode,
                                enabled = !isStreaming && !isAnalyzingVideo,
                                onClick = { recordingMode = mode },
                                label = { Text(mode.title) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box {
                            OutlinedButton(
                                onClick = { intervalMenuOpen = true },
                                enabled = !isStreaming && !isAnalyzingVideo
                            ) {
                                Text("Interval: ${intervalSeconds.toInt()}s")
                            }
                            DropdownMenu(expanded = intervalMenuOpen, onDismissRequest = { intervalMenuOpen = false }) {
                                recordingMode.suggestedIntervals.forEach { sec ->
                                    DropdownMenuItem(
                                        text = { Text("${sec.toInt()}s") },
                                        onClick = {
                                            intervalMenuOpen = false
                                            intervalSeconds = sec
                                        }
                                    )
                                }
                            }
                        }
                        Box {
                            OutlinedButton(
                                onClick = { emitMenuOpen = true },
                                enabled = !isStreaming && !isAnalyzingVideo
                            ) {
                                Text(emitMode.title)
                            }
                            DropdownMenu(expanded = emitMenuOpen, onDismissRequest = { emitMenuOpen = false }) {
                                BenchOCREmitMode.entries.forEach { em ->
                                    DropdownMenuItem(
                                        text = { Text(em.title) },
                                        onClick = {
                                            emitMenuOpen = false
                                            emitMode = em
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (inputSource == BenchOCRInputSource.LIVE_CAMERA) {
                        Button(
                            onClick = {
                                if (isStreaming) stopLiveStream() else startLiveStream()
                            },
                            enabled = hasCameraPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isStreaming) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("bench_ocr_stream_toggle")
                        ) {
                            Icon(if (isStreaming) Icons.Outlined.Stop else Icons.Outlined.FiberManualRecord, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (isStreaming) "Stop OCR Stream" else "Start OCR Stream")
                        }
                    } else {
                        Button(
                            onClick = { analyzeImportedVideo() },
                            enabled = importedVideoUri != null && !isAnalyzingVideo,
                            modifier = Modifier.fillMaxWidth().testTag("bench_ocr_analyze_video")
                        ) {
                            Text(if (isAnalyzingVideo) "Analyzing Video..." else "Analyze Video -> WebVTT")
                        }
                    }

                    if (isAnalyzingVideo) {
                        LinearProgressIndicator(progress = { analysisProgress }, modifier = Modifier.fillMaxWidth())
                    }

                    if (liveCues.isNotEmpty()) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("OCR Timeline (${liveCues.size} cues)", style = MaterialTheme.typography.titleSmall)
                                liveCues.takeLast(6).forEach { cue ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            String.format("%.1fs-%.1fs", cue.start, cue.end),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        Text(cue.text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                    }
                                }

                                if (generatedVTT.isNotEmpty() && !isStreaming && !isAnalyzingVideo) {
                                    Button(
                                        onClick = {
                                            scope.launch(Dispatchers.IO) {
                                                val bytes = when {
                                                    pendingVideoFile != null && pendingVideoFile!!.exists() -> pendingVideoFile!!.readBytes()
                                                    importedVideoUri != null -> context.contentResolver.openInputStream(importedVideoUri!!)?.use { it.readBytes() }
                                                    else -> null
                                                }
                                                withContext(Dispatchers.Main) {
                                                    if (bytes != null && bytes.isNotEmpty()) {
                                                        val ext = if (pendingVideoFile != null) "mp4" else importedVideoExt
                                                        onSaveStream(bytes, ext, generatedVTT)
                                                        onDismiss()
                                                    } else {
                                                        errorMessage = "Video file was empty or unavailable."
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("bench_ocr_save_stream")
                                    ) {
                                        Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Save Video Annotation + OCR WebVTT")
                                    }
                                }
                            }
                        }
                    }
                }

                statusMessage?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
                errorMessage?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun BenchOCRCaptureQuality.videoQuality(): Quality = when (this) {
    BenchOCRCaptureQuality.STANDARD -> Quality.HD
    BenchOCRCaptureQuality.HIGH -> Quality.FHD
    BenchOCRCaptureQuality.MAXIMUM -> Quality.HIGHEST
}

private fun BenchOCRCaptureQuality.resolutionSelector(): ResolutionSelector {
    val strategy = when (this) {
        BenchOCRCaptureQuality.STANDARD -> ResolutionStrategy(
            android.util.Size(1280, 720),
            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
        )
        BenchOCRCaptureQuality.HIGH -> ResolutionStrategy(
            android.util.Size(1920, 1080),
            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
        )
        BenchOCRCaptureQuality.MAXIMUM -> ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY
    }
    return ResolutionSelector.Builder()
        .setResolutionStrategy(strategy)
        .build()
}

@OptIn(ExperimentalCamera2Interop::class)
@Composable
private fun BenchCameraXPreview(
    cameraId: String,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    quality: BenchOCRCaptureQuality,
    onFrame: (Bitmap) -> Unit,
    onVideoCaptureReady: (VideoCapture<Recorder>) -> Unit
) {
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(cameraId, lifecycleOwner, quality) {
        val future = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            runCatching {
                val provider = future.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(quality.resolutionSelector())
                    .build()
                    .also { useCase ->
                        useCase.setAnalyzer(analysisExecutor) { imageProxy ->
                            runCatching {
                                onFrame(imageProxy.toBitmap())
                            }
                            imageProxy.close()
                        }
                    }
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(quality.videoQuality()))
                    .build()
                val videoCapture = VideoCapture.withOutput(recorder)
                onVideoCaptureReady(videoCapture)

                val selector = if (cameraId.isNotEmpty()) {
                    CameraSelector.Builder()
                        .addCameraFilter { infos ->
                            val matched = infos.filter { info ->
                                runCatching { Camera2CameraInfo.from(info).cameraId == cameraId }.getOrDefault(false)
                            }
                            matched.ifEmpty { infos }
                        }
                        .build()
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis, videoCapture)
            }
        }
        future.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { future.get().unbindAll() }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

@Composable
private fun BenchAndroidROIOverlay(
    rois: List<BenchOCRROI>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onUpdate: (Int, BenchOCRROI) -> Unit
) {
    val palette = remember { listOf(Color(0xFF4CAF50), Color(0xFF00BCD4), Color(0xFFFF9800)) }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val containerW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val containerH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        Canvas(modifier = Modifier.fillMaxSize()) {
            rois.forEachIndexed { idx, roi ->
                val color = palette[idx % palette.size]
                val isSelected = roi.id == selectedId
                val left = (roi.x * size.width).toFloat()
                val top = (roi.y * size.height).toFloat()
                val w = (roi.width * size.width).toFloat()
                val h = (roi.height * size.height).toFloat()
                drawRect(
                    color = color.copy(alpha = if (isSelected) 0.16f else 0.08f),
                    topLeft = Offset(left, top),
                    size = Size(w, h)
                )
                drawRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    style = Stroke(width = if (isSelected) 6f else 4f)
                )
            }
        }

        rois.forEachIndexed { idx, roi ->
            val color = palette[idx % palette.size]
            val leftPx = (roi.x * containerW).roundToInt()
            val topPx = (roi.y * containerH).roundToInt()
            val widthDp = with(density) { (roi.width * containerW).toFloat().toDp() }
            val heightDp = with(density) { (roi.height * containerH).toFloat().toDp() }

            val roiLabel = roi.label.ifEmpty { "ROI ${idx + 1}" }
            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx, topPx) }
                    .size(width = widthDp.coerceAtLeast(48.dp), height = heightDp.coerceAtLeast(48.dp))
                    .semantics {
                        contentDescription = "$roiLabel region"
                        customActions = listOf(
                            CustomAccessibilityAction("Move up") {
                                onSelect(roi.id)
                                onUpdate(idx, roi.copy(y = roi.y - 0.05))
                                true
                            },
                            CustomAccessibilityAction("Move down") {
                                onSelect(roi.id)
                                onUpdate(idx, roi.copy(y = roi.y + 0.05))
                                true
                            },
                            CustomAccessibilityAction("Move left") {
                                onSelect(roi.id)
                                onUpdate(idx, roi.copy(x = roi.x - 0.05))
                                true
                            },
                            CustomAccessibilityAction("Move right") {
                                onSelect(roi.id)
                                onUpdate(idx, roi.copy(x = roi.x + 0.05))
                                true
                            },
                            CustomAccessibilityAction("Increase size") {
                                onSelect(roi.id)
                                onUpdate(idx, roi.copy(width = roi.width + 0.05, height = roi.height + 0.05))
                                true
                            },
                            CustomAccessibilityAction("Decrease size") {
                                onSelect(roi.id)
                                onUpdate(idx, roi.copy(width = roi.width - 0.05, height = roi.height - 0.05))
                                true
                            }
                        )
                    }
                    .pointerInput(roi.id, rois) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onSelect(roi.id)
                            val dx = dragAmount.x / containerW
                            val dy = dragAmount.y / containerH
                            onUpdate(idx, roi.copy(x = roi.x + dx, y = roi.y + dy))
                        }
                    }
            ) {
                Surface(
                    color = color,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.padding(4.dp).align(Alignment.TopStart)
                ) {
                    Text(
                        roiLabel,
                        color = Color.Black,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.BottomEnd)
                        .semantics { contentDescription = "Resize $roiLabel" }
                        .pointerInput("resize_${roi.id}", rois) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                onSelect(roi.id)
                                val dw = dragAmount.x / containerW
                                val dh = dragAmount.y / containerH
                                onUpdate(idx, roi.copy(width = roi.width + dw, height = roi.height + dh))
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .background(color, CircleShape)
                    )
                }
            }
        }
    }
}
