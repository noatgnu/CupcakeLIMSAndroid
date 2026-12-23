package info.proteo.cupcakelims.session.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import info.proteo.cupcakelims.session.data.WebVTTFormatter
import info.proteo.cupcakelims.transcription.data.SERVER_FALLBACK_MESSAGE
import info.proteo.cupcakelims.transcription.data.TRANSLATION_UNAVAILABLE_MESSAGE
import info.proteo.cupcakelims.transcription.data.TranslateGating
import info.proteo.cupcakelims.transcription.data.TranscriptionOutcome
import java.io.File

object AudioRecorderTestHooks {
    @Volatile
    var fixtureFile: File? = null

    @Volatile
    var fixtureDurationSeconds: Int = 0
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioRecorderDialog(
    onSave: (ByteArray, String?, String?, String?) -> Unit,
    onDismiss: () -> Unit,
    onTranscribe: suspend (File, Double) -> TranscriptionOutcome = { _, _ ->
        TranscriptionOutcome.DeferredToServer(SERVER_FALLBACK_MESSAGE)
    },
    onTranslate: suspend (String, String) -> Result<String> = { _, _ ->
        Result.failure(UnsupportedOperationException())
    },
    spokenLanguageCode: String = "en-US"
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    var isRecording by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableStateOf(0) }
    var recordedFile by remember { mutableStateOf<File?>(null) }
    var isTranscribing by remember { mutableStateOf(false) }
    var transcriptText by remember { mutableStateOf<String?>(null) }
    var transcriptWebVtt by remember { mutableStateOf<String?>(null) }
    var transcriptionNotice by remember { mutableStateOf<String?>(null) }
    var translatedText by remember { mutableStateOf("") }
    var isTranslating by remember { mutableStateOf(false) }
    var translationUnavailable by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun stopRecording() {
        runCatching {
            recorder?.stop()
        }
        recorder?.release()
        recorder = null
        isRecording = false
    }

    fun transcribeRecording() {
        val file = recordedFile ?: return
        val clipDuration = elapsedSeconds.toDouble()
        scope.launch {
            isTranscribing = true
            transcriptText = null
            transcriptWebVtt = null
            transcriptionNotice = null
            translatedText = ""
            translationUnavailable = false
            when (val outcome = onTranscribe(file, clipDuration)) {
                is TranscriptionOutcome.OnDevice -> {
                    transcriptWebVtt = outcome.webVtt
                    transcriptText = outcome.plainText
                }
                is TranscriptionOutcome.DeferredToServer -> transcriptionNotice = outcome.reason
            }
            isTranscribing = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (isRecording) stopRecording()
        }
    }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            delay(1000)
            elapsedSeconds += 1
        }
    }

    fun startRecording() {
        errorMessage = null
        val fixture = AudioRecorderTestHooks.fixtureFile
        if (fixture != null && fixture.exists()) {
            val copy = File.createTempFile("audio_annotation_", ".${fixture.extension}", context.cacheDir)
            fixture.copyTo(copy, overwrite = true)
            recordedFile = copy
            elapsedSeconds = AudioRecorderTestHooks.fixtureDurationSeconds
            transcribeRecording()
            return
        }
        val file = File.createTempFile("audio_annotation_", ".m4a", context.cacheDir)
        val mediaRecorder = if (android.os.Build.VERSION.SDK_INT >= 31) {
            @Suppress("NewApi")
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            recordedFile = file
            elapsedSeconds = 0
            isRecording = true
        } catch (e: Exception) {
            errorMessage = e.message ?: "Failed to start recording"
            mediaRecorder.release()
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxWidth(),
            topBar = {
                TopAppBar(
                    title = { Text("Record Audio") },
                    navigationIcon = { TextButton(onClick = onDismiss) { Text("Cancel") } },
                    actions = {
                        TextButton(
                            onClick = {
                                val file = recordedFile
                                if (file != null) {
                                    scope.launch {
                                        val bytes = file.readBytes()
                                        val vtt = transcriptWebVtt
                                        val translationVtt = translatedText
                                            .takeIf { it.isNotEmpty() }
                                            ?.let { WebVTTFormatter.formatSingleCue(it, elapsedSeconds.toDouble()) }
                                        file.delete()
                                        onSave(bytes, vtt, vtt?.let { spokenLanguageCode }, translationVtt)
                                    }
                                }
                            },
                            enabled = recordedFile != null && !isRecording && !isTranscribing
                        ) { Text("Save") }
                    }
                )
            }
        ) { padding ->
            Column(modifier = Modifier.fillMaxWidth().padding(padding).padding(16.dp)) {
                if (!hasPermission) {
                    Text("Microphone permission is required to record audio.")
                    TextButton(onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                        Text("Grant Microphone Permission")
                    }
                } else {
                    Text(
                        String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60),
                        style = MaterialTheme.typography.headlineMedium
                    )
                    if (isRecording) {
                        TextButton(onClick = { stopRecording(); transcribeRecording() }) { Text("Stop Recording") }
                    } else {
                        TextButton(onClick = { startRecording() }) {
                            Text(if (recordedFile != null) "Record Again" else "Start Recording")
                        }
                    }
                    if (recordedFile != null && !isRecording && !isTranscribing) {
                        Text("Recording ready — tap Save to attach it.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (isTranscribing) {
                        Text("Transcribing on this device…", style = MaterialTheme.typography.bodySmall)
                    }
                    transcriptText?.let { transcript ->
                        Text("Transcript", style = MaterialTheme.typography.titleSmall)
                        Text(transcript, style = MaterialTheme.typography.bodyMedium)
                        if (TranslateGating.shouldOfferTranslation(spokenLanguageCode, transcript, translatedText)) {
                            TextButton(
                                enabled = !isTranslating,
                                onClick = {
                                    scope.launch {
                                        isTranslating = true
                                        translationUnavailable = false
                                        val result = onTranslate(transcript, spokenLanguageCode)
                                        result.fold(
                                            onSuccess = { translatedText = it },
                                            onFailure = { translationUnavailable = true }
                                        )
                                        isTranslating = false
                                    }
                                }
                            ) { Text(if (isTranslating) "Translating…" else "Translate to English") }
                        }
                        if (translationUnavailable) {
                            Text(
                                TRANSLATION_UNAVAILABLE_MESSAGE,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (translatedText.isNotEmpty()) {
                            Text("English Translation", style = MaterialTheme.typography.titleSmall)
                            Text(translatedText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    transcriptionNotice?.let { notice ->
                        Text(
                            notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    errorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
