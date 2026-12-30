package info.proteo.cupcakelims.session.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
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
    onSave: (File, Double, Boolean) -> Unit,
    onDismiss: () -> Unit,
    spokenLanguageCode: String = "en-US",
    transcribesOnDevice: Boolean = false,
    translationAvailable: Boolean = true
) {
    val context = LocalContext.current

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
    var translateToEnglish by remember { mutableStateOf(false) }
    val offersTranslation = translationAvailable && transcribesOnDevice && !spokenLanguageCode.lowercase().startsWith("en")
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
                                    recordedFile = null
                                    onSave(file, elapsedSeconds.toDouble(), offersTranslation && translateToEnglish)
                                }
                            },
                            enabled = recordedFile != null && !isRecording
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
                        TextButton(onClick = { stopRecording() }) { Text("Stop Recording") }
                    } else {
                        TextButton(onClick = { startRecording() }) {
                            Text(if (recordedFile != null) "Record Again" else "Start Recording")
                        }
                    }
                    if (recordedFile != null && !isRecording) {
                        Text("Recording ready. Tap Save to attach it.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (transcribesOnDevice) {
                        Text(
                            "After you save, this note is transcribed on this device in the background, so you can keep recording.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (offersTranslation) {
                        Row(
                            modifier = Modifier.fillMaxWidth().toggleable(
                                value = translateToEnglish,
                                role = Role.Switch,
                                onValueChange = { translateToEnglish = it }
                            ).testTag("audio.translateToEnglish"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Also translate to English", modifier = Modifier.weight(1f))
                            Switch(checked = translateToEnglish, onCheckedChange = null)
                        }
                    }
                    errorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
