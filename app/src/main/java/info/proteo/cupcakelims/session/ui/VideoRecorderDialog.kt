package info.proteo.cupcakelims.session.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

private suspend fun android.content.Context.awaitCameraProvider(): ProcessCameraProvider = suspendCoroutine { continuation ->
    val future = ProcessCameraProvider.getInstance(this)
    future.addListener({ continuation.resume(future.get()) }, ContextCompat.getMainExecutor(this))
}

private fun describeRecordingError(event: VideoRecordEvent.Finalize): String = when (event.error) {
    VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA ->
        "Recording was too short to save. Hold for at least a second before stopping."
    VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE ->
        "Not enough storage space to save the recording."
    VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED ->
        "Recording stopped: maximum file size reached."
    VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED ->
        "Recording stopped: maximum duration reached."
    VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE ->
        "The camera became unavailable while recording."
    VideoRecordEvent.Finalize.ERROR_ENCODING_FAILED ->
        "The device could not encode the video."
    VideoRecordEvent.Finalize.ERROR_INVALID_OUTPUT_OPTIONS ->
        "Unable to write the recording to storage."
    else -> event.cause?.message ?: "Recording failed. Please try again."
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoRecorderDialog(onSave: (ByteArray) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var hasAudioPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        hasCameraPermission = grants[Manifest.permission.CAMERA] ?: hasCameraPermission
        hasAudioPermission = grants[Manifest.permission.RECORD_AUDIO] ?: hasAudioPermission
    }
    LaunchedEffect(Unit) {
        if (!hasCameraPermission || !hasAudioPermission) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    var isRecording by remember { mutableStateOf(false) }
    var isStarting by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableStateOf(0) }
    var recordedFile by remember { mutableStateOf<File?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }

    DisposableEffect(Unit) {
        onDispose { activeRecording?.stop() }
    }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            delay(1000)
            elapsedSeconds += 1
        }
    }

    fun startRecording() {
        val capture = videoCapture ?: return
        if (isStarting || isRecording || activeRecording != null) return
        isStarting = true
        errorMessage = null
        val file = File.createTempFile("video_annotation_", ".mp4", context.cacheDir)
        val outputOptions = FileOutputOptions.Builder(file).build()
        var pendingRecording = capture.output.prepareRecording(context, outputOptions)
        if (hasAudioPermission) {
            pendingRecording = pendingRecording.withAudioEnabled()
        }
        activeRecording = try {
            pendingRecording.start(ContextCompat.getMainExecutor(context)) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        elapsedSeconds = 0
                        isStarting = false
                        isRecording = true
                    }
                    is VideoRecordEvent.Finalize -> {
                        isStarting = false
                        isRecording = false
                        activeRecording = null
                        if (event.hasError()) {
                            errorMessage = describeRecordingError(event)
                            file.delete()
                        } else {
                            recordedFile = file
                        }
                    }
                    else -> Unit
                }
            }
        } catch (e: Exception) {
            isStarting = false
            file.delete()
            errorMessage = "Unable to start recording: ${e.message}"
            null
        }
    }

    fun stopRecording() {
        activeRecording?.stop()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text("Record Video") },
                    navigationIcon = { TextButton(onClick = onDismiss) { Text("Cancel") } },
                    actions = {
                        TextButton(
                            onClick = {
                                val file = recordedFile
                                if (file != null) {
                                    scope.launch {
                                        val bytes = file.readBytes()
                                        file.delete()
                                        onSave(bytes)
                                    }
                                }
                            },
                            enabled = recordedFile != null && !isRecording && !isStarting
                        ) { Text("Save") }
                    }
                )
            }
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (!hasCameraPermission || !hasAudioPermission) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Camera and microphone permission are required to record video.")
                        TextButton(onClick = {
                            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                        }) { Text("Grant Permissions") }
                    }
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        factory = { ctx ->
                            PreviewView(ctx).also { previewView ->
                                scope.launch {
                                    val cameraProvider = ctx.awaitCameraProvider()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val recorder = Recorder.Builder()
                                        .setQualitySelector(
                                            QualitySelector.from(
                                                Quality.SD,
                                                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                                            )
                                        )
                                        .build()
                                    val capture = VideoCapture.withOutput(recorder)
                                    try {
                                        cameraProvider.unbindAll()
                                        cameraProvider.bindToLifecycle(
                                            lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture
                                        )
                                        videoCapture = capture
                                    } catch (e: Exception) {
                                        errorMessage = "Unable to start camera: ${e.message}"
                                    }
                                }
                            }
                        }
                    )
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60),
                            style = MaterialTheme.typography.headlineMedium
                        )
                        if (isRecording) {
                            TextButton(onClick = { stopRecording() }) { Text("Stop Recording") }
                        } else {
                            TextButton(
                                onClick = { startRecording() },
                                enabled = videoCapture != null && !isStarting
                            ) {
                                Text(
                                    when {
                                        isStarting -> "Starting…"
                                        recordedFile != null -> "Record Again"
                                        else -> "Start Recording"
                                    }
                                )
                            }
                        }
                        if (recordedFile != null && !isRecording && !isStarting) {
                            Text("Recording ready — tap Save to attach it.", style = MaterialTheme.typography.bodySmall)
                        }
                        errorMessage?.let { message ->
                            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
