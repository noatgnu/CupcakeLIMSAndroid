package info.proteo.cupcakelims.settings.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.bench.data.BenchSLMModelStore
import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelSpec
import info.proteo.cupcakelims.storage.ui.QRLabelExportDialog
import info.proteo.cupcakelims.transcription.data.SpokenLanguages
import info.proteo.cupcakelims.transcription.data.TranscriptionEngineKind

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscriptionSettingsScreen(
    onBack: () -> Unit,
    viewModel: TranscriptionSettingsViewModel = hiltViewModel()
) {
    val engineKind by viewModel.engineKind.collectAsState()
    val spokenLanguage by viewModel.spokenLanguage.collectAsState()
    val vocabulary by viewModel.customVocabulary.collectAsState()
    val activeInstanceId by viewModel.activeInstanceId.collectAsState()
    val instanceOverrideEnabled by viewModel.instanceOverrideEnabled.collectAsState()
    val instanceEngineKind by viewModel.instanceEngineKind.collectAsState()
    val wakeWordEnabled by viewModel.wakeWordEnabled.collectAsState()
    val wakeWordPhrase by viewModel.wakeWordPhrase.collectAsState()
    val wakeWordSensitivity by viewModel.wakeWordSensitivity.collectAsState()
    val benchSlmEnabled by viewModel.benchSlmEnabled.collectAsState()
    var wakePhraseDraft by remember(wakeWordPhrase) { mutableStateOf(wakeWordPhrase) }
    var showBenchQrDeck by remember { mutableStateOf(false) }
    var showSlmDownloadConfirm by remember { mutableStateOf(false) }
    var slmDownloadOnMeteredNetwork by remember { mutableStateOf(false) }

    val importSlmLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importSlmModel(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshModels()
        viewModel.refreshAvailability()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Transcription") },
                navigationIcon = { IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    } }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState())
        ) {
            Text("Engine", style = MaterialTheme.typography.titleSmall)
            TranscriptionEngineKind.entries.forEach { kind ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    FilterChip(
                        selected = engineKind == kind,
                        onClick = { viewModel.setEngineKind(kind) },
                        label = { Text(kind.label) }
                    )
                }
            }
            Text(
                when (engineKind) {
                    TranscriptionEngineKind.DEVICE ->
                        "Recordings are transcribed on this device when possible, and on the server otherwise."
                    TranscriptionEngineKind.WHISPER ->
                        "Recordings are transcribed with a downloaded Whisper model, and on the server if none is usable."
                    TranscriptionEngineKind.SERVER ->
                        "Recordings are always transcribed on the server after upload."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )

            if (activeInstanceId != null) {
                HorizontalDivider()
                Text("This Instance", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        "Use a different engine here",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(
                        checked = instanceOverrideEnabled,
                        onCheckedChange = viewModel::setInstanceOverrideEnabled
                    )
                }
                if (instanceOverrideEnabled) {
                    TranscriptionEngineKind.entries.forEach { kind ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            FilterChip(
                                selected = instanceEngineKind == kind,
                                onClick = { viewModel.setInstanceEngineKind(kind) },
                                label = { Text(kind.label) }
                            )
                        }
                    }
                }
                Text(
                    "Custom vocabulary and spoken language are shared across all instances; only which engine is active can differ per instance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            HorizontalDivider(modifier = Modifier.padding(top = 12.dp))

            Text("Spoken Language", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            LanguagePicker(spokenLanguage) { viewModel.setSpokenLanguage(it) }
            if (engineKind != TranscriptionEngineKind.SERVER) {
                when (viewModel.onDeviceAvailable) {
                    true -> Text(
                        "On-device transcription is available for this language.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    false -> Text(
                        if (engineKind == TranscriptionEngineKind.WHISPER) {
                            "No downloaded Whisper model can handle this language — recordings will be transcribed on the server after upload."
                        } else {
                            "No on-device recognizer for this language — recordings will be transcribed on the server after upload."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    null -> Text(
                        "Checking on-device availability…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            Text("Whisper Models", style = MaterialTheme.typography.titleSmall)
            Text(
                "Models are downloaded on demand and stored on this device. Larger models are more accurate and slower.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            viewModel.modelError?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            viewModel.modelRows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.variant.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            when {
                                row.progress != null -> "Downloading… ${(row.progress!! * 100).toInt()}%"
                                row.downloaded -> "Downloaded"
                                else -> "~${row.variant.approximateBytes / 1_000_000} MB"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (row.downloaded) {
                        TextButton(onClick = { viewModel.deleteModel(row.variant) }) { Text("Delete") }
                    } else {
                        TextButton(
                            onClick = { viewModel.downloadModel(row.variant) },
                            enabled = row.progress == null
                        ) { Text("Download") }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            Text("Bench Mode Wake Word", style = MaterialTheme.typography.titleSmall)
            Text(
                "Runs completely on-device while Bench Mode is open using sherpa-onnx keyword spotting.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            viewModel.wakeWordError?.let { err ->
                Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Offline Wake-Word Model", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        when {
                            viewModel.wakeWordDownloadProgress != null ->
                                "Downloading… ${(viewModel.wakeWordDownloadProgress!! * 100).toInt()}%"
                            viewModel.wakeWordDownloaded -> "sherpa-onnx GigaSpeech KWS (~5 MB, Ready)"
                            else -> "sherpa-onnx GigaSpeech KWS (~15 MB download)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                if (viewModel.wakeWordDownloaded) {
                    TextButton(onClick = viewModel::deleteWakeWordModel) { Text("Delete") }
                } else {
                    TextButton(
                        onClick = viewModel::downloadWakeWordModel,
                        enabled = viewModel.wakeWordDownloadProgress == null
                    ) { Text("Download") }
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Enable Wake Word in Bench Mode",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(
                    checked = wakeWordEnabled,
                    onCheckedChange = viewModel::setWakeWordEnabled,
                    enabled = viewModel.wakeWordDownloaded
                )
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = wakePhraseDraft,
                    onValueChange = { wakePhraseDraft = it },
                    label = { Text("Wake phrase (e.g. Hey Cupcake)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { viewModel.setWakeWordPhrase(wakePhraseDraft) },
                    enabled = wakePhraseDraft.isNotBlank() && wakePhraseDraft.trim() != wakeWordPhrase
                ) { Text("Save") }
            }
            Text("Sensitivity", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
            BenchWakeWordSensitivity.entries.forEach { preset ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    FilterChip(
                        selected = wakeWordSensitivity == preset,
                        onClick = { viewModel.setWakeWordSensitivity(preset) },
                        label = { Text(preset.label) }
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Bench Mode On-Device SLM", style = MaterialTheme.typography.titleSmall)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Text(
                        "Experimental",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                "Experimental: parses complex multi-clause bench dictation into reagent deductions, protocol variations, observations, timers, and metadata updates on-device. Applies to the active step only without automatic unit conversion; always verify every proposed item before confirming.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )
            viewModel.slmError?.let { err ->
                Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("On-Device SLM Engine", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        when {
                            viewModel.slmDownloadProgress != null ->
                                "Downloading ${BenchSLMModelStore.DEFAULT_MODEL_LABEL}… ${(viewModel.slmDownloadProgress!! * 100).toInt()}%"
                            viewModel.slmImporting -> "Importing local model…"
                            else -> viewModel.slmModelSummary
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                if (viewModel.slmModelReady) {
                    TextButton(onClick = viewModel::deleteSlmModel) { Text("Delete") }
                } else {
                    TextButton(
                        onClick = {
                            slmDownloadOnMeteredNetwork = viewModel.isMeteredNetwork()
                            showSlmDownloadConfirm = true
                        },
                        enabled = viewModel.slmDownloadProgress == null && !viewModel.slmImporting
                    ) { Text("Download (~1.6 GB)") }
                }
            }
            OutlinedButton(
                onClick = { importSlmLauncher.launch(arrayOf("*/*")) },
                enabled = viewModel.slmDownloadProgress == null && !viewModel.slmImporting,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Text("Import Local MediaPipe Model (.task / .bin)")
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Enable Free-Form Multi-Entity Narration",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(
                    checked = benchSlmEnabled,
                    onCheckedChange = viewModel::setBenchSlmEnabled
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            Text("Bench Action QR Cards", style = MaterialTheme.typography.titleSmall)
            Text(
                "Generate a printable PDF sheet of 8 QR command cards for zero-battery, noise-immune control in Bench Mode Scan Stand.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            OutlinedButton(
                onClick = { showBenchQrDeck = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Print / Export Bench Action QR Deck (PDF)")
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            Text("Custom Vocabulary", style = MaterialTheme.typography.titleSmall)
            Text(
                "Terms here bias the recognizer toward lab jargon. Protocol titles, section text and reagent names are added automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = viewModel.newTerm,
                    onValueChange = viewModel::onNewTermChange,
                    label = { Text("Add term") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = viewModel::addTerm, enabled = viewModel.newTerm.isNotBlank()) { Text("Add") }
            }
            if (vocabulary.isEmpty()) {
                Text(
                    "No custom terms yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 8.dp)
                )
            } else {
                vocabulary.forEach { term ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(term, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { viewModel.removeTerm(term) }) { Text("Remove") }
                    }
                }
            }
        }
        }
    }

    if (showSlmDownloadConfirm) {
        val meteredWarning = if (slmDownloadOnMeteredNetwork) {
            "\n\nWarning: You appear to be on a metered or cellular network. Continuing may incur mobile data charges."
        } else {
            ""
        }
        AlertDialog(
            onDismissRequest = { showSlmDownloadConfirm = false },
            title = { Text("Download On-Device SLM (~1.6 GB)?") },
            text = {
                Text(
                    "This will download ${BenchSLMModelStore.DEFAULT_MODEL_LABEL} for offline Bench Mode narration. " +
                        "Wi-Fi is strongly recommended to avoid cellular data charges.$meteredWarning"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSlmDownloadConfirm = false
                    viewModel.downloadSlmModel()
                }) {
                    Text("Download (~1.6 GB)")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSlmDownloadConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showBenchQrDeck) {
        QRLabelExportDialog(
            documentTitle = "Cupcake Bench Action QR Deck",
            filenameBase = "cupcake_bench_action_qr_deck",
            allowsEncodingModeChoice = false,
            allowsMultipleCopies = false,
            specsBuilder = { CupcakeQRLabelSpec.benchActionDeck() },
            onDismiss = { showBenchQrDeck = false }
        )
    }
}

@Composable
private fun LanguagePicker(selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = SpokenLanguages.supported.firstOrNull { it.code == selected }?.label ?: selected
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(label) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SpokenLanguages.supported.forEach { language ->
                DropdownMenuItem(
                    text = { Text(language.label) },
                    onClick = { onSelect(language.code); expanded = false }
                )
            }
        }
    }
}
