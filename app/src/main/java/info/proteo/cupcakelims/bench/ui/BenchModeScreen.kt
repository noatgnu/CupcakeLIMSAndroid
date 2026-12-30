package info.proteo.cupcakelims.bench.ui

import androidx.compose.ui.platform.LocalDensity
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort
import android.Manifest
import android.view.InputDevice
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.window.core.layout.WindowWidthSizeClass
import info.proteo.cupcakelims.bench.data.AccessibleTapTargetMetrics
import info.proteo.cupcakelims.bench.data.BenchBLEConnectionState
import info.proteo.cupcakelims.bench.data.BenchBLEReading
import info.proteo.cupcakelims.bench.data.BenchCommandTrigger
import info.proteo.cupcakelims.bench.data.BenchConfigurableAction
import info.proteo.cupcakelims.bench.data.BenchEarconKind
import info.proteo.cupcakelims.bench.data.BenchFeedbackVerbosity
import info.proteo.cupcakelims.bench.data.BenchInputConfiguration
import info.proteo.cupcakelims.bench.data.BenchRemappableKey
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.bench.data.BenchVisualCue
import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.session.ui.ActivityKeyShortcuts
import info.proteo.cupcakelims.session.ui.StepTimerRow
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelSpec
import info.proteo.cupcakelims.storage.data.CupcakeScanPayload
import info.proteo.cupcakelims.storage.data.benchInterruptionDescription
import info.proteo.cupcakelims.storage.ui.BindBarcodeDialog
import info.proteo.cupcakelims.storage.ui.ContinuousScanStandDialog
import info.proteo.cupcakelims.storage.ui.QRLabelExportDialog
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.TutorialSimulatedControllerDialog
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor
import info.proteo.cupcakelims.ui.text.StepTemplateRenderer
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BenchModeScreen(
    sessionClientId: String,
    onBack: () -> Unit,
    onCreateReagent: (Long, String?) -> Unit,
    onOpenReagent: (String) -> Unit,
    onOpenStorageLocation: (Long) -> Unit,
    onOpenInstrument: (Long) -> Unit,
    viewModel: BenchModeViewModel = hiltViewModel<BenchModeViewModel, BenchModeViewModel.Factory> {
        it.create(sessionClientId)
    }
) {
    val steps by viewModel.orderedSteps.collectAsState()
    val annotationsByStep by viewModel.stepAnnotations.collectAsState()
    val timeKeepers by viewModel.timeKeepers.collectAsState()
    val sessionNotes by viewModel.sessionNotes.collectAsState()
    val isListening by viewModel.speechController.isListening.collectAsState()
    val partialTranscript by viewModel.speechController.partialTranscript.collectAsState()
    val audioLevel by viewModel.speechController.audioLevel.collectAsState()
    val speechError by viewModel.speechController.lastError.collectAsState()
    val wakeWordEnabled by viewModel.wakeWordEnabled.collectAsState()
    val wakeWordPhrase by viewModel.wakeWordPhrase.collectAsState()
    val wakeWordSensitivity by viewModel.wakeWordSensitivity.collectAsState()
    val benchSlmEnabled by viewModel.benchSlmEnabled.collectAsState()
    val isWakeWordArmed by viewModel.wakeWordEngine.isArmed.collectAsState()
    val wakeWordError by viewModel.wakeWordEngine.lastError.collectAsState()
    val allStoredReagents by viewModel.allStoredReagents.collectAsState()
    val allStorageLocations by viewModel.allStorageLocations.collectAsState()
    val pendingBenchModeInterruption by viewModel.pendingBenchModeInterruption.collectAsState()
    val bleConnectionState by viewModel.bleController.connectionState.collectAsState()
    val bleLatestReadings by viewModel.bleController.latestReadings.collectAsState()
    val lastCue by viewModel.audioFeedback.lastCue.collectAsState()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsState()
    val benchInputConfig by viewModel.benchInputConfig.collectAsState()
    val checklistProgress by viewModel.checklistProgress.collectAsState()
    val isTutorialNotebook by viewModel.isTutorialNotebook.collectAsState()
    val largerTapTargets = LocalReadingComfort.current.largerTapTargets
    val primaryControlHeight = AccessibleTapTargetMetrics.benchPrimaryControlHeightDp(largerTapTargets).dp
    val minTapTarget = AccessibleTapTargetMetrics.minimumTouchDp(largerTapTargets).dp
    val controlSpacing = AccessibleTapTargetMetrics.spacingDp(largerTapTargets).dp
    val cueIdAtEntry = remember { viewModel.audioFeedback.lastCue.value?.id }
    var visualCue by remember { mutableStateOf<BenchVisualCue?>(null) }
    LaunchedEffect(lastCue) {
        val cue = lastCue ?: return@LaunchedEffect
        if (cue.id == cueIdAtEntry) return@LaunchedEffect
        BenchVisualCue.raisedBy(cue, viewModel.statusBanner)?.let { visualCue = it }
    }
    LaunchedEffect(viewModel.statusBanner) {
        val current = visualCue ?: return@LaunchedEffect
        if (!current.survivesStatusChange(viewModel.statusBanner)) {
            visualCue = null
        }
    }
    val screenReaderAnnouncement by viewModel.audioFeedback.screenReaderAnnouncement.collectAsState()
    val isScreenReaderActive = remember { viewModel.audioFeedback.isScreenReaderActive }

    TutorialScreenEffect("benchMode:${sessionClientId.lowercase()}")
    if (viewModel.isFocusMode) {
        TutorialScreenEffect("benchFocusMode:${sessionClientId.lowercase()}")
    }

    LaunchedEffect(sessionClientId, viewModel.currentStepIndex) {
        viewModel.syncToWearWatch()
    }

    val view = LocalView.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var pendingPhotoFile by remember { mutableStateOf<File?>(null) }
    var showBenchQrDeck by remember { mutableStateOf(false) }
    var showFocusCommandField by remember { mutableStateOf(false) }
    var bindBarcodeTarget by remember { mutableStateOf<String?>(null) }
    var quickRegisterBarcodeTarget by remember { mutableStateOf<String?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val file = pendingPhotoFile
        pendingPhotoFile = null
        if (saved && file != null && file.exists()) {
            val bytes = runCatching { file.readBytes() }.getOrNull()
            file.delete()
            if (bytes != null && bytes.isNotEmpty()) {
                viewModel.onPhotoCaptured(bytes)
            }
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.togglePushToTalk()
        }
    }

    val wakePermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.setWakeWordEnabled(true)
            viewModel.setBenchActive(true)
        }
    }

    fun launchCameraCapture() {
        val dir = File(context.cacheDir, "bench_photos").apply { mkdirs() }
        val file = File(dir, "bench_${System.currentTimeMillis()}.jpg")
        pendingPhotoFile = file
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraLauncher.launch(uri)
    }

    LaunchedEffect(viewModel.photoCaptureRequested) {
        if (viewModel.photoCaptureRequested) {
            viewModel.consumePhotoCaptureRequest()
            launchCameraCapture()
        }
    }

    DisposableEffect(view) {
        view.keepScreenOn = true
        viewModel.setBenchActive(true)
        viewModel.nfcController.activeBenchScanHandler = { raw ->
            viewModel.handleScannedPayload(raw)
        }
        viewModel.mediaButtonTrigger.activate(
            resolveTrigger = { keyCode -> viewModel.benchInputConfig.value.resolveMediaKeyCode(keyCode) },
            onTrigger = { trigger -> viewModel.handleHardwareTrigger(trigger) }
        )
        onDispose {
            view.keepScreenOn = false
            viewModel.setBenchActive(false)
            viewModel.nfcController.activeBenchScanHandler = null
            viewModel.mediaButtonTrigger.deactivate()
            viewModel.speechController.stopListening(deliverPartial = false)
            viewModel.audioFeedback.stopSpeaking()
            viewModel.bleController.disconnect()
        }
    }

    val currentEntry = steps.getOrNull(viewModel.currentStepIndex)
    val isWide = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass != WindowWidthSizeClass.COMPACT
    val focusManager = LocalFocusManager.current
    var isCommandFieldFocused by remember { mutableStateOf(false) }

    val latestConfig by rememberUpdatedState(benchInputConfig)
    val latestCommandFieldFocused by rememberUpdatedState(isCommandFieldFocused)
    val latestModalOpen by rememberUpdatedState(
        viewModel.ocrCaptureMode != null ||
            viewModel.showScanStand ||
            viewModel.showBleSensors ||
            showBenchQrDeck ||
            viewModel.showSimulatedController
    )

    DisposableEffect(Unit) {
        val handler: (KeyEvent) -> Boolean = { native ->
            if (native.action != KeyEvent.ACTION_DOWN || latestModalOpen) {
                false
            } else if (native.keyCode == KeyEvent.KEYCODE_ESCAPE && latestCommandFieldFocused) {
                focusManager.clearFocus()
                if (viewModel.pendingConfirmation != null && viewModel.manualCommandText.isBlank()) {
                    viewModel.handleHardwareTrigger(BenchCommandTrigger.CANCEL)
                }
                true
            } else {
                val isGamepadSource =
                    (native.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                        (native.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                val trigger = latestConfig.resolveKeyEvent(
                    keyCode = native.keyCode,
                    isCtrlPressed = native.isCtrlPressed,
                    isAltPressed = native.isAltPressed,
                    isMetaPressed = native.isMetaPressed,
                    isGamepadSource = isGamepadSource,
                    isTextFieldFocused = latestCommandFieldFocused
                )
                if (trigger != null) {
                    viewModel.handleHardwareTrigger(trigger)
                    true
                } else {
                    false
                }
            }
        }
        ActivityKeyShortcuts.register(handler)
        onDispose { ActivityKeyShortcuts.unregister(handler) }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val native = keyEvent.nativeKeyEvent
                if (native.keyCode == KeyEvent.KEYCODE_ESCAPE && isCommandFieldFocused) {
                    focusManager.clearFocus()
                    if (viewModel.pendingConfirmation != null && viewModel.manualCommandText.isBlank()) {
                        viewModel.handleHardwareTrigger(BenchCommandTrigger.CANCEL)
                    }
                    return@onPreviewKeyEvent true
                }
                val isGamepadSource =
                    (native.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                        (native.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                val trigger = benchInputConfig.resolveKeyEvent(
                    keyCode = native.keyCode,
                    isCtrlPressed = native.isCtrlPressed,
                    isAltPressed = native.isAltPressed,
                    isMetaPressed = native.isMetaPressed,
                    isGamepadSource = isGamepadSource,
                    isTextFieldFocused = isCommandFieldFocused
                )
                if (trigger != null) {
                    viewModel.handleHardwareTrigger(trigger)
                    true
                } else {
                    false
                }
            },
        topBar = {
            TopAppBar(
                title = { Text("Bench Mode") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.toggleFocusMode() },
                        modifier = Modifier
                            .defaultMinSize(minWidth = minTapTarget, minHeight = minTapTarget)
                            .testTag("benchFocusModeButton")
                            .tutorialAnchor("bench.focusMode", setTestTag = false)
                    ) {
                        Icon(
                            if (viewModel.isFocusMode) {
                                Icons.Outlined.FullscreenExit
                            } else {
                                Icons.Outlined.CenterFocusStrong
                            },
                            contentDescription = if (viewModel.isFocusMode) "Exit Focus Mode" else "Enter Focus Mode"
                        )
                    }
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                if (viewModel.verbosity == BenchFeedbackVerbosity.QUIET) {
                                    Icons.AutoMirrored.Outlined.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Outlined.VolumeUp
                                },
                                contentDescription = "Audio feedback"
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Focus Mode") },
                                trailingIcon = {
                                    Checkbox(checked = viewModel.isFocusMode, onCheckedChange = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    viewModel.toggleFocusMode()
                                },
                                modifier = Modifier.testTag("benchMenuFocusModeToggle")
                            )
                            if (isTutorialNotebook) {
                                DropdownMenuItem(
                                    text = { Text("Simulate Controller") },
                                    onClick = {
                                        menuOpen = false
                                        viewModel.openSimulatedController()
                                    },
                                    modifier = Modifier.testTag("benchMenuSimulateControllerButton")
                                )
                            }
                            HorizontalDivider()
                            BenchFeedbackVerbosity.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(if (option == viewModel.verbosity) "• ${option.label}" else option.label)
                                    },
                                    onClick = {
                                        menuOpen = false
                                        viewModel.onVerbosityChange(option)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Haptic Feedback") },
                                trailingIcon = {
                                    Checkbox(checked = hapticsEnabled, onCheckedChange = null)
                                },
                                onClick = { viewModel.setHapticsEnabled(!hapticsEnabled) },
                                modifier = Modifier.testTag("benchMenuHapticsToggle")
                            )
                            HorizontalDivider()
                            if (viewModel.wakeWordAvailable) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (!viewModel.isWakeWordModelDownloaded) {
                                                "Wake Word (download in Settings)"
                                            } else if (wakeWordEnabled) {
                                                "✓ Wake Word (\"$wakeWordPhrase\")"
                                            } else {
                                                "Enable Wake Word (\"$wakeWordPhrase\")"
                                            }
                                        )
                                    },
                                    enabled = viewModel.isWakeWordModelDownloaded,
                                    onClick = {
                                        menuOpen = false
                                        if (!wakeWordEnabled && !viewModel.wakeWordEngine.hasRecordPermission()) {
                                            wakePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        } else {
                                            viewModel.setWakeWordEnabled(!wakeWordEnabled)
                                        }
                                    }
                                )
                                BenchWakeWordSensitivity.entries.forEach { preset ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(if (preset == wakeWordSensitivity) "• ${preset.label}" else preset.label)
                                        },
                                        onClick = {
                                            menuOpen = false
                                            viewModel.setWakeWordSensitivity(preset)
                                        }
                                    )
                                }
                                HorizontalDivider()
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (viewModel.slmAvailable) {
                                            if (benchSlmEnabled) {
                                                "✓ Free-Form SLM Narration (Experimental)"
                                            } else {
                                                "Enable Free-Form SLM Narration (Experimental)"
                                            }
                                        } else {
                                            if (benchSlmEnabled) {
                                                "✓ Free-Form Narration (Experimental)"
                                            } else {
                                                "Enable Free-Form Narration (Experimental)"
                                            }
                                        }
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    viewModel.setBenchSlmEnabled(!benchSlmEnabled)
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Values go to: ${viewModel.valuesTargetLabel}") },
                                enabled = false,
                                modifier = Modifier.testTag("benchMenuValuesTargetHeader"),
                                onClick = {}
                            )
                            DropdownMenuItem(
                                text = {
                                    val label = "Bench values note (create if needed)"
                                    Text(if (viewModel.valuesTargetClientId == null) "• $label" else label)
                                },
                                modifier = Modifier.testTag("benchMenuValuesTargetAutomatic"),
                                onClick = {
                                    menuOpen = false
                                    viewModel.selectValuesTarget(null)
                                }
                            )
                            sessionNotes.forEach { note ->
                                DropdownMenuItem(
                                    text = {
                                        val label = viewModel.noteLabel(note)
                                        Text(if (viewModel.valuesTargetClientId == note.clientId) "• $label" else label)
                                    },
                                    modifier = Modifier.testTag("benchMenuValuesTarget_${note.clientId}"),
                                    onClick = {
                                        menuOpen = false
                                        viewModel.selectValuesTarget(note.clientId)
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Continuous Scan Stand") },
                                onClick = {
                                    menuOpen = false
                                    viewModel.openScanStand()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        bleConnectionState.connectedDeviceName?.let { "BLE Lab Sensors ($it)" }
                                            ?: "BLE Lab Sensors"
                                    )
                                },
                                modifier = Modifier.testTag("benchMenuBLESensorsButton"),
                                onClick = {
                                    menuOpen = false
                                    viewModel.openBleSensors()
                                }
                            )
                            if (viewModel.watchSyncAvailable) {
                                DropdownMenuItem(
                                    text = { Text("Sync to Wear OS Watch") },
                                    modifier = Modifier.testTag("benchMenuSyncWearButton"),
                                    onClick = {
                                        menuOpen = false
                                        viewModel.syncToWearWatch()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Print / Export Bench QR Deck (PDF)") },
                                onClick = {
                                    menuOpen = false
                                    showBenchQrDeck = true
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (isScreenReaderActive && viewModel.ocrCaptureMode == null) {
                BenchScreenReaderAnnouncer(screenReaderAnnouncement)
            }
            if (currentEntry != null) {
                val step = currentEntry.step
                val renderedInstructions = remember(step.stepDescription, viewModel.currentStepReagents) {
                    StepTemplateRenderer.renderAnnotated(step.stepDescription, viewModel.currentStepReagents)
                }
                val stepNotes = annotationsByStep[step.clientId].orEmpty().take(3)
                val isCurrentStepCompleted = checklistProgress.isStepCompleted(step.clientId)
                val completedStepCount = checklistProgress.completedStepCount(steps.map { it.step.clientId })

                if (viewModel.isFocusMode) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("benchFocusModeContainer"),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item {
                            Spacer(Modifier.height(4.dp))
                            BenchStepHeader(
                                sectionTitle = currentEntry.sectionTitle,
                                stepIndex = viewModel.currentStepIndex,
                                totalSteps = steps.size,
                                isStepCompleted = isCurrentStepCompleted,
                                completedStepCount = completedStepCount,
                                onToggleStepComplete = { viewModel.toggleStepComplete() },
                                onPrevious = { viewModel.goToPreviousStep() },
                                onNext = { viewModel.goToNextStep() }
                            )
                        }
                        visualCue?.let { cue ->
                            item {
                                BenchVisualCueBanner(
                                    cue = cue,
                                    onDismiss = { visualCue = null }
                                )
                            }
                        }
                        item {
                            BenchInstructionsCard(
                                instructions = renderedInstructions,
                                isWide = isWide
                            )
                        }
                        if (viewModel.currentStepReagents.isNotEmpty()) {
                            item {
                                BenchReagentsCard(
                                    reagents = viewModel.currentStepReagents,
                                    checklistProgress = checklistProgress,
                                    onToggleReagent = { sr -> viewModel.toggleReagentComplete(sr) }
                                )
                            }
                        }
                        if ((step.stepDuration ?: 0) > 0) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Box(modifier = Modifier.padding(8.dp)) {
                                        StepTimerRow(
                                            stepDurationSeconds = step.stepDuration!!,
                                            timeKeeper = timeKeepers[step.clientId],
                                            onStart = { viewModel.startTimer() },
                                            onStop = { id -> viewModel.stopTimer(id) },
                                            onReset = { id -> viewModel.resetTimer(id) },
                                            onRequestReset = { id -> viewModel.requestResetTimer(id) }
                                        )
                                    }
                                }
                            }
                        }
                        viewModel.pendingConfirmation?.let { pending ->
                            item {
                                BenchConfirmationCard(
                                    pending = pending,
                                    onToggleSlmItem = { viewModel.toggleSlmProposalItem(it) },
                                    onConfirm = { viewModel.commitPendingConfirmation() },
                                    onCancel = { viewModel.cancelPendingConfirmation() }
                                )
                            }
                        }
                        item { Spacer(Modifier.height(8.dp)) }
                    }
                } else if (isWide) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item {
                                Spacer(Modifier.height(6.dp))
                                BenchStepHeader(
                                    sectionTitle = currentEntry.sectionTitle,
                                    stepIndex = viewModel.currentStepIndex,
                                    totalSteps = steps.size,
                                    isStepCompleted = isCurrentStepCompleted,
                                    completedStepCount = completedStepCount,
                                    onToggleStepComplete = { viewModel.toggleStepComplete() },
                                    onPrevious = { viewModel.goToPreviousStep() },
                                    onNext = { viewModel.goToNextStep() }
                                )
                            }
                            visualCue?.let { cue ->
                                item {
                                    BenchVisualCueBanner(
                                        cue = cue,
                                        onDismiss = { visualCue = null }
                                    )
                                }
                            }
                            item {
                                BenchInstructionsCard(
                                    instructions = renderedInstructions,
                                    isWide = true
                                )
                            }
                            if (viewModel.currentStepReagents.isNotEmpty()) {
                                item {
                                    BenchReagentsCard(
                                        reagents = viewModel.currentStepReagents,
                                        checklistProgress = checklistProgress,
                                        onToggleReagent = { sr -> viewModel.toggleReagentComplete(sr) }
                                    )
                                }
                            }
                            if ((step.stepDuration ?: 0) > 0) {
                                item {
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Box(modifier = Modifier.padding(8.dp)) {
                                            StepTimerRow(
                                                stepDurationSeconds = step.stepDuration!!,
                                                timeKeeper = timeKeepers[step.clientId],
                                                onStart = { viewModel.startTimer() },
                                                onStop = { id -> viewModel.stopTimer(id) },
                                                onReset = { id -> viewModel.resetTimer(id) },
                                                onRequestReset = { id -> viewModel.requestResetTimer(id) }
                                            )
                                        }
                                    }
                                }
                            }
                            viewModel.pendingConfirmation?.let { pending ->
                                item {
                                    BenchConfirmationCard(
                                        pending = pending,
                                        onToggleSlmItem = { viewModel.toggleSlmProposalItem(it) },
                                        onConfirm = { viewModel.commitPendingConfirmation() },
                                        onCancel = { viewModel.cancelPendingConfirmation() }
                                    )
                                }
                            }
                            item { Spacer(Modifier.height(8.dp)) }
                        }

                        VerticalDivider()

                        LazyColumn(
                            modifier = Modifier
                                .width(340.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f))
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item { Spacer(Modifier.height(6.dp)) }
                            item {
                                BenchStatusCard(
                                    isListening = isListening,
                                    isProcessingSLM = viewModel.isProcessingSLM,
                                    wakeWordAvailable = viewModel.wakeWordAvailable,
                                    isWakeWordArmed = isWakeWordArmed,
                                    wakeWordEnabled = wakeWordEnabled,
                                    wakeWordPhrase = wakeWordPhrase,
                                    isWakeWordModelDownloaded = viewModel.isWakeWordModelDownloaded,
                                    statusBanner = viewModel.statusBanner,
                                    audioLevel = audioLevel,
                                    partialTranscript = partialTranscript,
                                    speechError = speechError,
                                    wakeWordError = wakeWordError,
                                    bleConnectionState = bleConnectionState,
                                    bleLatestReadings = bleLatestReadings,
                                    onOpenBleSensors = { viewModel.openBleSensors() },
                                    onQuickLogBle = { viewModel.logBleSnapshotReadings(bleLatestReadings, "Quick log BLE") }
                                )
                            }
                            item { BenchHotkeysCard(config = benchInputConfig) }
                            if (stepNotes.isNotEmpty()) {
                                item {
                                    Text(
                                        "RECENT STEP NOTES",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.semantics { heading() }
                                    )
                                }
                                items(stepNotes, key = { it.clientId }) { note ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        tonalElevation = 1.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            note.annotationText?.takeIf { it.isNotBlank() }
                                                ?: note.transcription?.takeIf { it.isNotBlank() }
                                                ?: "[${note.annotationType}]",
                                            modifier = Modifier.padding(10.dp),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                            if (viewModel.auditLog.isNotEmpty()) {
                                item {
                                    Text(
                                        "VOICE & COMMAND LOG",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.semantics { heading() }
                                    )
                                }
                                items(viewModel.auditLog.take(5), key = { it.id }) { entry ->
                                    Column {
                                        Text("\"${entry.transcript}\"", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                        Text(
                                            entry.summary,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (entry.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(8.dp)) }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item {
                            Spacer(Modifier.height(4.dp))
                            BenchStepHeader(
                                sectionTitle = currentEntry.sectionTitle,
                                stepIndex = viewModel.currentStepIndex,
                                totalSteps = steps.size,
                                isStepCompleted = isCurrentStepCompleted,
                                completedStepCount = completedStepCount,
                                onToggleStepComplete = { viewModel.toggleStepComplete() },
                                onPrevious = { viewModel.goToPreviousStep() },
                                onNext = { viewModel.goToNextStep() },
                                showsNavigation = false
                            )
                        }
                        visualCue?.let { cue ->
                            item {
                                BenchVisualCueBanner(
                                    cue = cue,
                                    onDismiss = { visualCue = null }
                                )
                            }
                        }
                        item {
                            BenchInstructionsCard(
                                instructions = renderedInstructions,
                                isWide = false
                            )
                        }
                        if (viewModel.currentStepReagents.isNotEmpty()) {
                            item {
                                BenchReagentsCard(
                                    reagents = viewModel.currentStepReagents,
                                    checklistProgress = checklistProgress,
                                    onToggleReagent = { sr -> viewModel.toggleReagentComplete(sr) }
                                )
                            }
                        }
                        if ((step.stepDuration ?: 0) > 0) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Box(modifier = Modifier.padding(8.dp)) {
                                        StepTimerRow(
                                            stepDurationSeconds = step.stepDuration!!,
                                            timeKeeper = timeKeepers[step.clientId],
                                            onStart = { viewModel.startTimer() },
                                            onStop = { id -> viewModel.stopTimer(id) },
                                            onReset = { id -> viewModel.resetTimer(id) },
                                            onRequestReset = { id -> viewModel.requestResetTimer(id) }
                                        )
                                    }
                                }
                            }
                        }
                        viewModel.pendingConfirmation?.let { pending ->
                            item {
                                BenchConfirmationCard(
                                    pending = pending,
                                    onToggleSlmItem = { viewModel.toggleSlmProposalItem(it) },
                                    onConfirm = { viewModel.commitPendingConfirmation() },
                                    onCancel = { viewModel.cancelPendingConfirmation() }
                                )
                            }
                        }
                        item {
                            BenchStatusCard(
                                isListening = isListening,
                                isProcessingSLM = viewModel.isProcessingSLM,
                                wakeWordAvailable = viewModel.wakeWordAvailable,
                                isWakeWordArmed = isWakeWordArmed,
                                wakeWordEnabled = wakeWordEnabled,
                                wakeWordPhrase = wakeWordPhrase,
                                isWakeWordModelDownloaded = viewModel.isWakeWordModelDownloaded,
                                statusBanner = viewModel.statusBanner,
                                audioLevel = audioLevel,
                                partialTranscript = partialTranscript,
                                speechError = speechError,
                                wakeWordError = wakeWordError,
                                bleConnectionState = bleConnectionState,
                                bleLatestReadings = bleLatestReadings,
                                onOpenBleSensors = { viewModel.openBleSensors() },
                                onQuickLogBle = { viewModel.logBleSnapshotReadings(bleLatestReadings, "Quick log BLE") }
                            )
                        }
                        if (stepNotes.isNotEmpty()) {
                            item {
                                Text("RECENT STEP NOTES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                            items(stepNotes, key = { it.clientId }) { note ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    tonalElevation = 1.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        note.annotationText?.takeIf { it.isNotBlank() }
                                            ?: note.transcription?.takeIf { it.isNotBlank() }
                                            ?: "[${note.annotationType}]",
                                        modifier = Modifier.padding(10.dp),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                        if (viewModel.auditLog.isNotEmpty()) {
                            item {
                                Text("VOICE & COMMAND LOG", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                            items(viewModel.auditLog.take(5), key = { it.id }) { entry ->
                                Column {
                                    Text("\"${entry.transcript}\"", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                    Text(
                                        entry.summary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (entry.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        item { Spacer(Modifier.height(8.dp)) }
                    }
                }
            } else {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No protocol steps in this session.", color = MaterialTheme.colorScheme.secondary)
                }
            }

            HorizontalDivider()
            if (viewModel.isFocusMode) {
                val showTypedFallback = showFocusCommandField || speechError != null
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showTypedFallback) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = viewModel.manualCommandText,
                                onValueChange = viewModel::onManualCommandChange,
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { isCommandFieldFocused = it.isFocused }
                                    .testTag("benchFocusCommandField"),
                                singleLine = true,
                                placeholder = { Text("Type command (e.g. \"Next step\", \"Check off step\")") }
                            )
                            Button(
                                onClick = { viewModel.submitManualCommand() },
                                enabled = viewModel.manualCommandText.isNotBlank(),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = minTapTarget, minHeight = minTapTarget)
                                    .testTag("benchFocusRunCommandButton")
                            ) {
                                Text("Run")
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(controlSpacing),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (viewModel.speechController.hasRecordPermission()) {
                                    viewModel.togglePushToTalk()
                                } else {
                                    audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(primaryControlHeight)
                                .testTag("benchFocusPushToTalkButton"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(if (isListening) Icons.Outlined.Stop else Icons.Outlined.Mic, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (isListening) "Stop Listening" else "Speak Command")
                        }
                        OutlinedButton(
                            onClick = { showFocusCommandField = !showFocusCommandField },
                            modifier = Modifier
                                .defaultMinSize(minWidth = minTapTarget, minHeight = primaryControlHeight)
                                .testTag("benchFocusToggleCommandFieldButton")
                        ) {
                            Icon(
                                Icons.Outlined.Keyboard,
                                contentDescription = if (showTypedFallback) "Hide typed command field" else "Type command"
                            )
                        }
                    }
                }
            } else if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = viewModel.manualCommandText,
                        onValueChange = viewModel::onManualCommandChange,
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { isCommandFieldFocused = it.isFocused }
                            .testTag("benchCommandField")
                            .tutorialAnchor("bench.commandField", setTestTag = false),
                        singleLine = true,
                        placeholder = { Text("Command (e.g. \"Start timer\", \"Note: ...\")") }
                    )
                    Button(
                        onClick = { viewModel.submitManualCommand() },
                        enabled = viewModel.manualCommandText.isNotBlank(),
                        modifier = Modifier.defaultMinSize(minWidth = minTapTarget, minHeight = minTapTarget)
                    ) {
                        Text("Run")
                    }
                    Button(
                        onClick = {
                            if (viewModel.speechController.hasRecordPermission()) {
                                viewModel.togglePushToTalk()
                            } else {
                                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier.heightIn(min = primaryControlHeight),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(if (isListening) Icons.Outlined.Stop else Icons.Outlined.Mic, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isListening) "Stop Listening" else "Speak (Space)")
                    }
                    OutlinedButton(
                        onClick = { viewModel.openOCRCapture(BenchOCRCaptureMode.STATIC_DISPLAY) },
                        modifier = Modifier
                            .defaultMinSize(minWidth = minTapTarget, minHeight = primaryControlHeight)
                            .testTag("bench_ocr_button")
                    ) {
                        Icon(Icons.Outlined.DocumentScanner, contentDescription = "Instrument Display OCR")
                    }
                    OutlinedButton(
                        onClick = { viewModel.openScanStand() },
                        modifier = Modifier
                            .defaultMinSize(minWidth = minTapTarget, minHeight = primaryControlHeight)
                            .testTag("bench_scan_stand_button")
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Continuous Scan Stand")
                    }
                    OutlinedButton(
                        onClick = { viewModel.triggerPhotoCapture("Take photo") },
                        modifier = Modifier.defaultMinSize(minWidth = minTapTarget, minHeight = primaryControlHeight)
                    ) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = "Take photo")
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = viewModel.manualCommandText,
                            onValueChange = viewModel::onManualCommandChange,
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { isCommandFieldFocused = it.isFocused }
                                .testTag("benchCommandField")
                                .tutorialAnchor("bench.commandField", setTestTag = false),
                            singleLine = true,
                            placeholder = { Text("Command (e.g. \"Start timer\", \"Note: ...\")") }
                        )
                        Button(
                            onClick = { viewModel.submitManualCommand() },
                            enabled = viewModel.manualCommandText.isNotBlank(),
                            modifier = Modifier.defaultMinSize(minWidth = minTapTarget, minHeight = minTapTarget)
                        ) {
                            Text("Run")
                        }
                    }
                    if (currentEntry != null) {
                        BenchStepNavigationRow(
                            stepIndex = viewModel.currentStepIndex,
                            totalSteps = steps.size,
                            isStepCompleted = checklistProgress.isStepCompleted(currentEntry.step.clientId),
                            onToggleStepComplete = { viewModel.toggleStepComplete() },
                            onPrevious = { viewModel.goToPreviousStep() },
                            onNext = { viewModel.goToNextStep() }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(controlSpacing)) {
                        Button(
                            onClick = {
                                if (viewModel.speechController.hasRecordPermission()) {
                                    viewModel.togglePushToTalk()
                                } else {
                                    audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.weight(1f).height(primaryControlHeight),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                if (isListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                contentDescription = if (isListening) "Stop Listening" else "Tap to Speak Command"
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.openOCRCapture(BenchOCRCaptureMode.STATIC_DISPLAY) },
                            modifier = Modifier.height(primaryControlHeight).testTag("bench_ocr_button")
                        ) {
                            Icon(Icons.Outlined.DocumentScanner, contentDescription = "Instrument Display OCR")
                        }
                        OutlinedButton(
                            onClick = { viewModel.openScanStand() },
                            modifier = Modifier.height(primaryControlHeight).testTag("bench_scan_stand_button")
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Continuous Scan Stand")
                        }
                        OutlinedButton(
                            onClick = { viewModel.triggerPhotoCapture("Take photo") },
                            modifier = Modifier.height(primaryControlHeight)
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = "Take photo")
                        }
                    }
                }
            }
        }
    }

    val activeOcrMode = viewModel.ocrCaptureMode
    if (activeOcrMode != null) {
        val ocrCaptureQuality by viewModel.ocrCaptureQuality.collectAsState()
        BenchOCRCaptureDialog(
            initialMode = activeOcrMode,
            initialPreset = viewModel.ocrCapturePreset,
            quality = ocrCaptureQuality,
            onQualityChange = { viewModel.setOCRCaptureQuality(it) },
            screenReaderAnnouncement = screenReaderAnnouncement.takeIf { isScreenReaderActive },
            onSpeak = { text -> viewModel.audioFeedback.speak(text, viewModel.verbosity, announceWhenScreenReaderActive = true) },
            onSaveStatic = { noteText, proofJpeg, _ ->
                viewModel.onOCRStaticSaved(noteText, proofJpeg)
            },
            onSaveStream = { videoBytes, ext, vtt ->
                viewModel.onOCRStreamSaved(videoBytes, ext, vtt)
            },
            onDismiss = { viewModel.dismissOCRCapture() }
        )
    }

    if (viewModel.showScanStand) {
        ContinuousScanStandDialog(
            title = "Bench Scan Stand",
            statusText = viewModel.statusBanner,
            unmatchedBarcode = viewModel.unmatchedScanStandBarcode,
            onDetected = { raw -> viewModel.handleScannedPayload(raw) },
            onRegisterNewReagent = allStorageLocations.firstOrNull()?.let {
                { code ->
                    viewModel.dismissScanStand()
                    viewModel.clearUnmatchedScanStandBarcode()
                    quickRegisterBarcodeTarget = code
                }
            },
            onBindExistingReagent = { code ->
                viewModel.dismissScanStand()
                viewModel.clearUnmatchedScanStandBarcode()
                bindBarcodeTarget = code
            },
            bannerContent = {
                viewModel.pendingConfirmation?.let { pending ->
                    BenchConfirmationCard(
                        pending = pending,
                        onToggleSlmItem = { viewModel.toggleSlmProposalItem(it) },
                        onConfirm = { viewModel.commitPendingConfirmation() },
                        onCancel = { viewModel.cancelPendingConfirmation() }
                    )
                }
            },
            onDismiss = { viewModel.dismissScanStand() }
        )
    }

    if (viewModel.showBleSensors) {
        BenchBLESensorDialog(
            bleController = viewModel.bleController,
            onLogSnapshot = { readings -> viewModel.logBleSnapshotReadings(readings) },
            onLogContinuousStream = { name, readings -> viewModel.logBleContinuousStream(name, readings) },
            onDismiss = { viewModel.dismissBleSensors() }
        )
    }

    if (viewModel.showSimulatedController) {
        TutorialSimulatedControllerDialog(
            hasPendingConfirmation = viewModel.pendingConfirmation != null,
            isFocusMode = viewModel.isFocusMode,
            onTrigger = { trigger -> viewModel.handleHardwareTrigger(trigger) },
            onDismiss = { viewModel.dismissSimulatedController() }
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

    bindBarcodeTarget?.let { code ->
        BindBarcodeDialog(
            barcode = code,
            reagents = allStoredReagents,
            onSelect = { reagent ->
                bindBarcodeTarget = null
                viewModel.bindBarcodeToReagent(reagent, code)
            },
            onDismiss = { bindBarcodeTarget = null }
        )
    }

    LaunchedEffect(quickRegisterBarcodeTarget) {
        val code = quickRegisterBarcodeTarget ?: return@LaunchedEffect
        val defaultLocation = allStorageLocations.minByOrNull { it.name.lowercase() } ?: return@LaunchedEffect
        quickRegisterBarcodeTarget = null
        onCreateReagent(defaultLocation.serverId, code)
    }

    pendingBenchModeInterruption?.let { pending ->
        AlertDialog(
            onDismissRequest = {
                viewModel.dismissBenchModeInterruption()?.let { viewModel.handleScannedPayload(it.rawPayload) }
            },
            title = { Text("Link Received") },
            text = {
                Text(
                    "A link to ${pending.payload.benchInterruptionDescription} was received while Bench Mode is " +
                        "active. You can open it now (and return to Bench Mode afterward), or treat it as a Bench Mode scan."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissBenchModeInterruption()
                    coroutineScope.launch {
                        when (val payload = pending.payload) {
                            is CupcakeScanPayload.StoredReagent -> {
                                val clientId = viewModel.resolveReagentClientIdForInterruption(payload.serverId)
                                if (clientId != null) {
                                    onOpenReagent(clientId)
                                } else {
                                    payload.storageObjectServerId?.let { onOpenStorageLocation(it) }
                                }
                            }
                            is CupcakeScanPayload.StorageObject -> onOpenStorageLocation(payload.serverId)
                            is CupcakeScanPayload.Instrument -> onOpenInstrument(payload.serverId)
                            else -> Unit
                        }
                    }
                }) {
                    Text("Open ${pending.payload.benchInterruptionDescription}")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.dismissBenchModeInterruption()?.let { viewModel.handleScannedPayload(it.rawPayload) }
                }) {
                    Text("Treat as Bench Mode Scan")
                }
            }
        )
    }
}

@Composable
private fun BenchVisualCueBanner(
    cue: BenchVisualCue,
    onDismiss: () -> Unit
) {
    val kind = cue.kind
    val message = cue.message
    val title: String
    val icon: androidx.compose.ui.graphics.vector.ImageVector
    val backgroundColor: Color
    val contentColor: Color
    val borderColor: Color
    when (kind) {
        BenchEarconKind.TIMER_DONE -> {
            title = "TIMER COMPLETE"
            icon = Icons.Outlined.Alarm
            backgroundColor = Color(0xFF004B9A)
            contentColor = Color.White
            borderColor = Color(0xFF003373)
        }
        BenchEarconKind.CAPTURED -> {
            title = "CAPTURED"
            icon = Icons.Outlined.CheckCircle
            backgroundColor = Color(0xFF1B5E20)
            contentColor = Color.White
            borderColor = Color(0xFF124517)
        }
        BenchEarconKind.CONFIRM_NEEDED -> {
            title = "CONFIRMATION NEEDED"
            icon = Icons.Outlined.WarningAmber
            backgroundColor = Color(0xFFFFF3CD)
            contentColor = Color(0xFF4A3200)
            borderColor = Color(0xFF8A5A00)
        }
        BenchEarconKind.TIMER_WARNING -> {
            title = "TIMER"
            icon = Icons.Outlined.Timer
            backgroundColor = Color(0xFF004B9A)
            contentColor = Color.White
            borderColor = Color(0xFF003373)
        }
        BenchEarconKind.ERROR -> {
            title = "ERROR"
            icon = Icons.Outlined.ErrorOutline
            backgroundColor = Color(0xFFB71C1C)
            contentColor = Color.White
            borderColor = Color(0xFF7F1212)
        }
        BenchEarconKind.LISTENING -> {
            title = "LISTENING"
            icon = Icons.Outlined.Mic
            backgroundColor = Color(0xFFB71C1C)
            contentColor = Color.White
            borderColor = Color(0xFF7F1212)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("benchVisualCueBanner_${kind.name}"),
        shape = RoundedCornerShape(10.dp),
        color = backgroundColor,
        border = BorderStroke(1.5.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = contentColor
                )
            }
            if (cue.isDismissible) {
                val minTap = AccessibleTapTargetMetrics.minimumTouchDp(LocalReadingComfort.current.largerTapTargets).dp
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(minWidth = minTap, minHeight = minTap)
                        .testTag("benchDismissVisualCueButton")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss alert banner",
                        tint = contentColor
                    )
                }
            }
        }
    }
}

@Composable
private fun BenchStepHeader(
    sectionTitle: String,
    stepIndex: Int,
    totalSteps: Int,
    isStepCompleted: Boolean,
    completedStepCount: Int,
    onToggleStepComplete: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    showsNavigation: Boolean = true
) {
    val readingComfort = LocalReadingComfort.current
    val useStackedLayout = LocalDensity.current.fontScale >= 1.5f
    val stepBtnSize = AccessibleTapTargetMetrics.benchStepButtonSizeDp(readingComfort.largerTapTargets).dp
    val minTapDp = AccessibleTapTargetMetrics.minimumTouchDp(readingComfort.largerTapTargets).dp
    val btnSpacing = AccessibleTapTargetMetrics.spacingDp(readingComfort.largerTapTargets).dp
    val titleColor = if (readingComfort.isHighContrast) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.secondary
    }
    if (!showsNavigation) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                sectionTitle,
                style = MaterialTheme.typography.labelLarge,
                color = titleColor
            )
            Text(
                "Step ${stepIndex + 1} of $totalSteps",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("benchStepCounter")
            )
            if (completedStepCount > 0) {
                Text(
                    "$completedStepCount/$totalSteps done",
                    style = MaterialTheme.typography.labelMedium,
                    color = titleColor,
                    modifier = Modifier.testTag("benchChecklistProgress")
                )
            }
        }
        return
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (useStackedLayout) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    sectionTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = titleColor
                )
                Text(
                    "Step ${stepIndex + 1} of $totalSteps",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("benchStepCounter")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(btnSpacing)) {
                    OutlinedButton(
                        onClick = onPrevious,
                        enabled = stepIndex > 0,
                        modifier = Modifier
                            .defaultMinSize(minWidth = stepBtnSize, minHeight = stepBtnSize)
                            .testTag("benchPreviousStepButton")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous step")
                    }
                    OutlinedButton(
                        onClick = onNext,
                        enabled = stepIndex < totalSteps - 1,
                        modifier = Modifier
                            .defaultMinSize(minWidth = stepBtnSize, minHeight = stepBtnSize)
                            .tutorialAnchor("bench.nextStep")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next step")
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        sectionTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = titleColor
                    )
                    Text(
                        "Step ${stepIndex + 1} of $totalSteps",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("benchStepCounter")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(btnSpacing)) {
                    OutlinedButton(
                        onClick = onPrevious,
                        enabled = stepIndex > 0,
                        modifier = Modifier
                            .defaultMinSize(minWidth = stepBtnSize, minHeight = stepBtnSize)
                            .testTag("benchPreviousStepButton")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous step")
                    }
                    OutlinedButton(
                        onClick = onNext,
                        enabled = stepIndex < totalSteps - 1,
                        modifier = Modifier
                            .defaultMinSize(minWidth = stepBtnSize, minHeight = stepBtnSize)
                            .tutorialAnchor("bench.nextStep")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next step")
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = onToggleStepComplete,
                modifier = Modifier
                    .defaultMinSize(minHeight = minTapDp)
                    .testTag("benchStepCompleteToggle")
                    .semantics {
                        contentDescription = if (isStepCompleted) {
                            "Step ${stepIndex + 1} done, tap to mark not done"
                        } else {
                            "Mark step ${stepIndex + 1} done"
                        }
                    }
            ) {
                Icon(
                    if (isStepCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isStepCompleted) "Step Done" else "Mark Step Done")
            }
            Text(
                "$completedStepCount/$totalSteps done",
                style = MaterialTheme.typography.labelMedium,
                color = titleColor,
                modifier = Modifier.testTag("benchChecklistProgress")
            )
        }
    }
}

@Composable
private fun BenchStepNavigationRow(
    stepIndex: Int,
    totalSteps: Int,
    isStepCompleted: Boolean,
    onToggleStepComplete: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    val readingComfort = LocalReadingComfort.current
    val stepBtnSize = AccessibleTapTargetMetrics.benchStepButtonSizeDp(readingComfort.largerTapTargets).dp
    val btnSpacing = AccessibleTapTargetMetrics.spacingDp(readingComfort.largerTapTargets).dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(btnSpacing)
    ) {
        OutlinedButton(
            onClick = onToggleStepComplete,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = stepBtnSize)
                .testTag("benchStepCompleteToggle")
                .semantics {
                    contentDescription = if (isStepCompleted) {
                        "Step ${stepIndex + 1} done, tap to mark not done"
                    } else {
                        "Mark step ${stepIndex + 1} done"
                    }
                }
        ) {
            Icon(
                if (isStepCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null
            )
            Spacer(Modifier.width(6.dp))
            Text(if (isStepCompleted) "Step Done" else "Mark Step Done", maxLines = 1)
        }
        OutlinedButton(
            onClick = onPrevious,
            enabled = stepIndex > 0,
            modifier = Modifier
                .defaultMinSize(minWidth = stepBtnSize, minHeight = stepBtnSize)
                .testTag("benchPreviousStepButton")
        ) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous step")
        }
        OutlinedButton(
            onClick = onNext,
            enabled = stepIndex < totalSteps - 1,
            modifier = Modifier
                .defaultMinSize(minWidth = stepBtnSize, minHeight = stepBtnSize)
                .tutorialAnchor("bench.nextStep")
        ) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next step")
        }
    }
}

@Composable
private fun BenchInstructionsCard(
    instructions: androidx.compose.ui.text.AnnotatedString,
    isWide: Boolean
) {
    val readingComfort = LocalReadingComfort.current
    val baseStyle = if (isWide) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge
    val instructionStyle = readingComfort.applyToProtocolStyle(baseStyle, applyFixedTextSize = false)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (readingComfort.isHighContrast) 1.5.dp else 1.dp,
            color = if (readingComfort.isHighContrast) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
        ),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "INSTRUCTIONS",
                style = MaterialTheme.typography.labelSmall,
                color = if (readingComfort.isHighContrast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.semantics { heading() }
            )
            if (instructions.text.isBlank()) {
                Text(
                    "No instructions provided",
                    style = MaterialTheme.typography.bodyLarge,
                    fontStyle = FontStyle.Italic,
                    color = if (readingComfort.isHighContrast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.secondary
                )
            } else {
                Text(
                    text = instructions,
                    style = instructionStyle,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun BenchReagentsCard(
    reagents: List<info.proteo.cupcakelims.protocol.data.StepReagentEntity>,
    checklistProgress: BenchSessionChecklistProgress,
    onToggleReagent: (info.proteo.cupcakelims.protocol.data.StepReagentEntity) -> Unit
) {
    val readingComfort = LocalReadingComfort.current
    val minTapDp = AccessibleTapTargetMetrics.minimumTouchDp(readingComfort.largerTapTargets).dp
    val secondaryColor = if (readingComfort.isHighContrast) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.secondary
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        border = if (readingComfort.isHighContrast) BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline) else null
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val doneCount = checklistProgress.completedReagentCount(reagents.map { it.clientId })
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "REAGENTS REQUIRED",
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryColor,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "$doneCount/${reagents.size} done",
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryColor
                )
            }
            reagents.forEach { sr ->
                val isDone = checklistProgress.isReagentCompleted(sr.clientId)
                val qtySummary = "${StepTemplateRenderer.formatQuantity(sr.quantity)} ${sr.reagentUnit}"
                val toggleLabel = if (isDone) "Mark not done" else "Mark done"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = minTapDp)
                        .clickable(role = Role.Checkbox) { onToggleReagent(sr) }
                        .padding(vertical = 4.dp)
                        .testTag("benchReagentCheck_${sr.clientId.lowercase()}")
                        .semantics(mergeDescendants = true) {
                            contentDescription = "${sr.reagentName}, $qtySummary, ${if (isDone) "done" else "not done"}"
                            customActions = listOf(
                                CustomAccessibilityAction(toggleLabel) {
                                    onToggleReagent(sr)
                                    true
                                }
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        if (isDone) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isDone) MaterialTheme.colorScheme.primary else secondaryColor
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            sr.reagentName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None
                        )
                        Text(
                            "Quantity: $qtySummary",
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryColor
                        )
                        if (sr.scalable) {
                            val scaled = sr.quantity * sr.scalableFactor
                            Text(
                                "Scalable (factor ${StepTemplateRenderer.formatQuantity(sr.scalableFactor)}): ${StepTemplateRenderer.formatQuantity(scaled)} ${sr.reagentUnit}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (isDone) {
                        Text(
                            "Done",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BenchConfirmationCard(
    pending: PendingBenchMutation,
    onToggleSlmItem: (String) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val confirmEnabled = when (pending) {
        is PendingBenchMutation.SlmBatch -> pending.proposal.items.any { it.isIncluded }
        else -> true
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (pending is PendingBenchMutation.SlmBatch) {
                val batch = pending.proposal
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                    ) {
                        Text(
                            "Experimental · ${batch.engineLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        pending.promptText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "\"${batch.transcript}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    batch.items.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = item.isIncluded,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggleSlmItem(item.id) }
                                )
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = item.isIncluded,
                                onCheckedChange = null
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.isIncluded) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.55f)
                                    }
                                )
                                if (item.detail.isNotBlank()) {
                                    Text(
                                        item.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.75f)
                                    )
                                }
                            }
                        }
                    }
                }

                if (batch.unresolvedWarnings.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            batch.unresolvedWarnings.forEach { warning ->
                                Text(
                                    "Warning: $warning",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    pending.promptText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            val largerTargets = LocalReadingComfort.current.largerTapTargets
            val confirmBtnHeight = AccessibleTapTargetMetrics.minimumTouchDp(largerTargets).dp
            val confirmSpacing = AccessibleTapTargetMetrics.spacingDp(largerTargets).dp
            Row(horizontalArrangement = Arrangement.spacedBy(confirmSpacing)) {
                Button(
                    onClick = onConfirm,
                    enabled = confirmEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = confirmBtnHeight)
                        .testTag("benchConfirmButton")
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Confirm")
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = confirmBtnHeight),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun BenchStatusCard(
    isListening: Boolean,
    isProcessingSLM: Boolean,
    wakeWordAvailable: Boolean,
    isWakeWordArmed: Boolean,
    wakeWordEnabled: Boolean,
    wakeWordPhrase: String,
    isWakeWordModelDownloaded: Boolean,
    statusBanner: String,
    audioLevel: Float,
    partialTranscript: String,
    speechError: String?,
    wakeWordError: String?,
    bleConnectionState: BenchBLEConnectionState,
    bleLatestReadings: List<BenchBLEReading>,
    onOpenBleSensors: () -> Unit,
    onQuickLogBle: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(
                            when {
                                isListening -> Color.Red
                                isWakeWordArmed -> Color(0xFF00796B)
                                else -> Color(0xFF2E7D32)
                            },
                            CircleShape
                        )
                )
                Text(
                    if (isListening) "Listening…" else statusBanner,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .testTag("benchStatusBanner")
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            if (isProcessingSLM) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    "Parsing multi-entity narration on-device…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            bleConnectionState.connectedDeviceName?.let { deviceName ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenBleSensors)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Bluetooth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                deviceName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                if (bleLatestReadings.isEmpty()) {
                                    "Waiting for reading…"
                                } else {
                                    bleLatestReadings.joinToString(", ") { it.formattedValue }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (bleLatestReadings.isNotEmpty()) {
                            Button(
                                onClick = onQuickLogBle,
                                modifier = Modifier.testTag("benchQuickLogBLEButton")
                            ) {
                                Text("Log")
                            }
                        }
                    }
                }
            }
            if (wakeWordAvailable && wakeWordEnabled) {
                Text(
                    when {
                        isWakeWordArmed -> "Wake word armed: say \"$wakeWordPhrase\""
                        isWakeWordModelDownloaded -> "Wake word paused while busy"
                        else -> "Download wake-word model in Settings -> Transcription"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            if (wakeWordAvailable) {
                wakeWordError?.let { err ->
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            if (isListening) {
                LinearProgressIndicator(progress = { audioLevel }, modifier = Modifier.fillMaxWidth())
                if (partialTranscript.isNotBlank()) {
                    Text(partialTranscript, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                }
            }
            speechError?.let { err ->
                Text(
                    err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

@Composable
private fun BenchHotkeysCard(config: BenchInputConfiguration) {
    val activeFunctionKeys = config.activeFunctionKeyBindings()
    val timerLabel = config.timerShortcutDisplay ?: "Off"
    val confirmLabel = config.confirmShortcutDisplay?.let { "$it / Esc" } ?: "Esc"
    val leftAction = config.actionFor(BenchRemappableKey.LEFT_ARROW)
    val rightAction = config.actionFor(BenchRemappableKey.RIGHT_ARROW)
    val pageUpAction = config.actionFor(BenchRemappableKey.PAGE_UP)
    val pageDownAction = config.actionFor(BenchRemappableKey.PAGE_DOWN)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "HOTKEYS & CONTROLLERS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.semantics { heading() }
            )
            if (leftAction == BenchConfigurableAction.PREVIOUS_STEP && rightAction == BenchConfigurableAction.NEXT_STEP) {
                BenchHotkeyRow("← / →", "Previous / Next step")
            } else {
                if (leftAction != BenchConfigurableAction.DISABLED) {
                    BenchHotkeyRow("←", leftAction.title)
                }
                if (rightAction != BenchConfigurableAction.DISABLED) {
                    BenchHotkeyRow("→", rightAction.title)
                }
            }
            if (pageUpAction == BenchConfigurableAction.PREVIOUS_STEP && pageDownAction == BenchConfigurableAction.NEXT_STEP) {
                BenchHotkeyRow("PgUp / PgDn", "Previous / Next step")
            } else {
                if (pageUpAction != BenchConfigurableAction.DISABLED) {
                    BenchHotkeyRow("PgUp", pageUpAction.title)
                }
                if (pageDownAction != BenchConfigurableAction.DISABLED) {
                    BenchHotkeyRow("PgDn", pageDownAction.title)
                }
            }
            BenchHotkeyRow("Space", "Start / Stop voice")
            BenchHotkeyRow(timerLabel, "Start / Pause timer")
            BenchHotkeyRow(confirmLabel, "Confirm / Cancel")
            if (activeFunctionKeys.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                activeFunctionKeys.forEach { (key, action) ->
                    BenchHotkeyRow(key.shortLabel, action.title)
                }
            }
        }
    }
}

@Composable
private fun BenchHotkeyRow(keys: String, action: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(shape = RoundedCornerShape(4.dp), tonalElevation = 2.dp) {
            Text(
                keys,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Text(action, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
}
