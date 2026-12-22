package info.proteo.cupcakelims.wear

import android.Manifest
import android.app.RemoteInput
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothConnected
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Card
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.ToggleChipDefaults
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import androidx.wear.compose.material.dialog.Alert
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.input.RemoteInputIntentHelper
import info.proteo.cupcakelims.wear.shared.BenchBLESessionFormatter
import info.proteo.cupcakelims.wear.shared.WearBenchSession
import info.proteo.cupcakelims.wear.shared.WearBenchStep
import info.proteo.cupcakelims.wear.shared.WearBenchStepReagent
import info.proteo.cupcakelims.wear.shared.WearBenchWireKeys
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun WearCupcakeApp(
    repository: WearBenchRepository,
    bleController: WearBLEController,
    initialPreviewScreen: String? = null,
    openSessionId: String? = null,
    openSessionNonce: Long = 0L
) {
    val navController = rememberSwipeDismissableNavController()
    val snapshot by repository.snapshot.collectAsState()
    val pendingActions by repository.pendingActions.collectAsState()
    val isPhoneConnected by repository.isPhoneConnected.collectAsState()
    val lastSyncedAtMs by repository.lastSyncedAtMs.collectAsState()

    LaunchedEffect(initialPreviewScreen, openSessionId, openSessionNonce) {
        if (!openSessionId.isNullOrBlank() &&
            snapshot?.sessions?.any { it.sessionClientId == openSessionId } == true
        ) {
            navController.navigate("step/$openSessionId") {
                launchSingleTop = true
            }
            return@LaunchedEffect
        }
        val firstSessionId = snapshot?.sessions?.firstOrNull()?.sessionClientId ?: return@LaunchedEffect
        when (initialPreviewScreen) {
            "step" -> navController.navigate("step/$firstSessionId")
            "reagents" -> navController.navigate("reagents/$firstSessionId")
            "voice_memo" -> navController.navigate("voice/$firstSessionId")
            "ble" -> {
                bleController.simulateGenericPHMeter()
                navController.navigate("ble/$firstSessionId")
            }
        }
    }

    SwipeDismissableNavHost(
        navController = navController,
        startDestination = "sessions"
    ) {
        composable("sessions") {
            WearSessionListScreen(
                instanceLabel = snapshot?.instanceLabel ?: "Cupcake",
                sessions = snapshot?.sessions.orEmpty(),
                isPhoneConnected = isPhoneConnected,
                queuedCount = pendingActions.size,
                lastSyncedAtMs = lastSyncedAtMs,
                onOpenSession = { sessionId -> navController.navigate("step/$sessionId") },
                onRefresh = { repository.requestSyncFromPhone() }
            )
        }

        composable("step/{sessionId}") { backStackEntry ->
            val sessionId = backStackEntry.arguments?.getString("sessionId").orEmpty()
            val session = snapshot?.sessions?.firstOrNull { it.sessionClientId == sessionId }
            val stepContext = LocalContext.current
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    repository.syncOngoingActivity()
                }
            }
            WearBenchStepScreen(
                session = session,
                bleController = bleController,
                onSelectStep = { idx -> repository.setActiveStep(sessionId, idx) },
                onToggleTimer = { step ->
                    val starting = step.timer?.started != true
                    repository.toggleTimer(sessionId, step)
                    if (starting &&
                        initialPreviewScreen.isNullOrBlank() &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            stepContext,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onResetTimer = { step -> repository.resetTimer(sessionId, step) },
                onLogBLENote = { stepClientId, text ->
                    repository.logNote(sessionId, stepClientId, text, isVariation = false)
                },
                onOpenVoiceMemo = { navController.navigate("voice/$sessionId") },
                onOpenQuickNote = { navController.navigate("note/$sessionId") },
                onOpenReagents = { navController.navigate("reagents/$sessionId") },
                onOpenBLESensor = { navController.navigate("ble/$sessionId") },
                onOpenNotesInfo = { navController.navigate("info/$sessionId") }
            )
        }

        composable("ble/{sessionId}") { backStackEntry ->
            val sessionId = backStackEntry.arguments?.getString("sessionId").orEmpty()
            val session = snapshot?.sessions?.firstOrNull { it.sessionClientId == sessionId }
            val step = session?.currentStepOrNull()
            if (session != null && step != null) {
                WearBLESensorScreen(
                    bleController = bleController,
                    stepNumber = step.stepNumber,
                    onLogNote = { text ->
                        repository.logNote(session.sessionClientId, step.stepClientId, text, isVariation = false)
                    }
                )
            }
        }

        composable("voice/{sessionId}") { backStackEntry ->
            val sessionId = backStackEntry.arguments?.getString("sessionId").orEmpty()
            val session = snapshot?.sessions?.firstOrNull { it.sessionClientId == sessionId }
            val step = session?.currentStepOrNull()
            if (session != null && step != null) {
                WearVoiceMemoScreen(
                    onSaveRecording = { actionId, file, durationSec ->
                        repository.queueAudioNote(session.sessionClientId, step.stepClientId, actionId, file, durationSec)
                        navController.popBackStack()
                    }
                )
            }
        }

        composable("note/{sessionId}") { backStackEntry ->
            val sessionId = backStackEntry.arguments?.getString("sessionId").orEmpty()
            val session = snapshot?.sessions?.firstOrNull { it.sessionClientId == sessionId }
            val step = session?.currentStepOrNull()
            if (session != null && step != null) {
                WearQuickNoteScreen(
                    presets = snapshot?.quickNotePresets ?: WearBenchWireKeys.DEFAULT_QUICK_NOTE_PRESETS,
                    onSave = { text, isVariation ->
                        repository.logNote(session.sessionClientId, step.stepClientId, text, isVariation)
                        navController.popBackStack()
                    }
                )
            }
        }

        composable("reagents/{sessionId}") { backStackEntry ->
            val sessionId = backStackEntry.arguments?.getString("sessionId").orEmpty()
            val session = snapshot?.sessions?.firstOrNull { it.sessionClientId == sessionId }
            val step = session?.currentStepOrNull()
            if (session != null && step != null) {
                WearReagentsScreen(
                    reagents = step.reagents,
                    onConfirmReserve = { reagent ->
                        repository.reserveReagent(session.sessionClientId, step.stepClientId, reagent)
                    }
                )
            }
        }

        composable("info/{sessionId}") { backStackEntry ->
            val sessionId = backStackEntry.arguments?.getString("sessionId").orEmpty()
            val session = snapshot?.sessions?.firstOrNull { it.sessionClientId == sessionId }
            val step = session?.currentStepOrNull()
            if (session != null && step != null) {
                WearNotesInfoScreen(
                    notes = step.recentNotes.map { it.text },
                    metadata = session.metadataSummary.map { it.label to it.value }
                )
            }
        }
    }
}

private fun WearBenchSession.currentStepOrNull(): WearBenchStep? {
    if (steps.isEmpty()) return null
    return steps[activeStepIndex.coerceIn(0, steps.lastIndex)]
}

@Composable
private fun WearSessionListScreen(
    instanceLabel: String,
    sessions: List<WearBenchSession>,
    isPhoneConnected: Boolean,
    queuedCount: Int,
    lastSyncedAtMs: Long?,
    onOpenSession: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val listState = rememberScalingLazyListState()
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = 28.dp, bottom = 28.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Card(
                    onClick = onRefresh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(
                                        color = if (isPhoneConnected) Color(0xFF34C759) else Color(0xFFFF9F0A),
                                        shape = CircleShape
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPhoneConnected) "Phone Connected" else "Offline Standalone",
                                style = MaterialTheme.typography.caption2,
                                color = Color(0xFFB0B0B0)
                            )
                        }
                        if (queuedCount > 0) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Sync,
                                    contentDescription = null,
                                    tint = Color(0xFFFF9F0A),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "$queuedCount action${if (queuedCount == 1) "" else "s"} queued",
                                    style = MaterialTheme.typography.caption2,
                                    color = Color(0xFFFF9F0A)
                                )
                            }
                        }
                        if (lastSyncedAtMs != null) {
                            Text(
                                text = "Cached ${timeFormat.format(Date(lastSyncedAtMs))}",
                                style = MaterialTheme.typography.caption3,
                                color = Color(0xFF8E8E93)
                            )
                        }
                    }
                }
            }

            if (sessions.isNotEmpty()) {
                item {
                    ListHeader {
                        Text(
                            text = instanceLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                items(sessions, key = { it.sessionClientId }) { session ->
                    Chip(
                        onClick = { onOpenSession(session.sessionClientId) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.secondaryChipColors(),
                        icon = if (session.isPinned) {
                            {
                                Icon(
                                    imageVector = Icons.Outlined.PushPin,
                                    contentDescription = "Pinned",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            null
                        },
                        label = {
                            Text(
                                text = session.name,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = {
                            val currentNum = (session.activeStepIndex + 1).coerceIn(1, maxOf(1, session.steps.size))
                            Text("Step $currentNum of ${maxOf(1, session.steps.size)}")
                        }
                    )
                }
            } else {
                item {
                    Card(
                        onClick = onRefresh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Watch,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("No Cached Sessions", style = MaterialTheme.typography.title3)
                            }
                            Text(
                                text = "Open Bench Mode or tap Pin to Wear OS Watch on your phone to cache up to 4 active sessions.",
                                style = MaterialTheme.typography.caption2,
                                color = Color(0xFFB0B0B0)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WearBenchStepScreen(
    session: WearBenchSession?,
    bleController: WearBLEController,
    onSelectStep: (Int) -> Unit,
    onToggleTimer: (WearBenchStep) -> Unit,
    onResetTimer: (WearBenchStep) -> Unit,
    onLogBLENote: (String, String) -> Unit,
    onOpenVoiceMemo: () -> Unit,
    onOpenQuickNote: () -> Unit,
    onOpenReagents: () -> Unit,
    onOpenBLESensor: () -> Unit,
    onOpenNotesInfo: () -> Unit
) {
    val bleConnectionState by bleController.connectionState.collectAsState()
    val bleLatestReadings by bleController.latestReadings.collectAsState()
    val listState = rememberScalingLazyListState()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        val step = session?.currentStepOrNull()
        if (session == null || step == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Session unavailable", color = Color(0xFFB0B0B0))
            }
            return@Scaffold
        }

        val activeIndex = session.activeStepIndex.coerceIn(0, session.steps.lastIndex)

        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = 26.dp, bottom = 30.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = step.sectionTitle,
                        style = MaterialTheme.typography.caption2,
                        color = Color(0xFFB0B0B0),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Step ${step.stepNumber} of ${session.steps.size}",
                        style = MaterialTheme.typography.title3,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (step.hasPresetTimer) {
                item {
                    val remaining = step.timer?.remainingSeconds(nowMs) ?: (step.presetDurationSeconds ?: 0)
                    val isRunning = step.timer?.started == true
                    Card(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = formatTimerDuration(remaining),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isRunning) Color(0xFF34C759) else Color.White,
                                modifier = Modifier.semantics {
                                    contentDescription = if (isRunning) {
                                        "Timer running, ${formatTimerDuration(remaining)} remaining"
                                    } else {
                                        "Timer paused, ${formatTimerDuration(remaining)} remaining"
                                    }
                                }
                            )
                            Text(
                                text = if (isRunning) "Running" else "Paused",
                                style = MaterialTheme.typography.caption3,
                                color = if (isRunning) Color(0xFF34C759) else Color(0xFFB0B0B0)
                            )
                            val stackControls = LocalDensity.current.fontScale >= 1.3f
                            if (stackControls) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CompactChip(
                                        onClick = { onToggleTimer(step) },
                                        colors = ChipDefaults.chipColors(
                                            backgroundColor = if (isRunning) Color(0xFFFF9F0A) else Color(0xFF34C759),
                                            contentColor = Color.Black
                                        ),
                                        label = { Text(if (isRunning) "Pause" else "Start") }
                                    )
                                    Button(
                                        onClick = { onResetTimer(step) },
                                        modifier = Modifier.size(48.dp),
                                        colors = ButtonDefaults.secondaryButtonColors()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Refresh,
                                            contentDescription = "Reset timer",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CompactChip(
                                        onClick = { onToggleTimer(step) },
                                        colors = ChipDefaults.chipColors(
                                            backgroundColor = if (isRunning) Color(0xFFFF9F0A) else Color(0xFF34C759),
                                            contentColor = Color.Black
                                        ),
                                        label = { Text(if (isRunning) "Pause" else "Start") }
                                    )
                                    Button(
                                        onClick = { onResetTimer(step) },
                                        modifier = Modifier.size(48.dp),
                                        colors = ButtonDefaults.secondaryButtonColors()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Refresh,
                                            contentDescription = "Reset timer",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (bleConnectionState.isConnected) {
                item {
                    WearLiveBLEBanner(
                        bleController = bleController,
                        onLog = {
                            val note = BenchBLESessionFormatter.formatSnapshotNote(bleLatestReadings)
                            if (note.isNotBlank()) {
                                onLogBLENote(step.stepClientId, note)
                            }
                        },
                        onOpenSensors = onOpenBLESensor
                    )
                }
            }

            item {
                Card(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = step.plainInstructions.ifBlank { "No instructions." },
                        style = MaterialTheme.typography.body2
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Button(
                        onClick = { onSelectStep(activeIndex - 1) },
                        enabled = activeIndex > 0,
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous step")
                    }
                    Button(
                        onClick = { onSelectStep(activeIndex + 1) },
                        enabled = activeIndex < session.steps.lastIndex,
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next step")
                    }
                }
            }

            item {
                Chip(
                    onClick = onOpenVoiceMemo,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.primaryChipColors(),
                    icon = { Icon(Icons.Outlined.Mic, contentDescription = null) },
                    label = { Text("Voice Memo") }
                )
            }

            item {
                Chip(
                    onClick = onOpenQuickNote,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.secondaryChipColors(),
                    icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    label = { Text("Quick Note") }
                )
            }

            if (step.reagents.isNotEmpty()) {
                item {
                    Chip(
                        onClick = onOpenReagents,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.secondaryChipColors(),
                        icon = { Icon(Icons.Outlined.Science, contentDescription = null) },
                        label = { Text("Reagents (${step.reagents.size})") }
                    )
                }
            }

            item {
                Chip(
                    onClick = onOpenBLESensor,
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (bleConnectionState.isConnected) {
                        ChipDefaults.chipColors(
                            backgroundColor = Color(0xFF1F4D2E),
                            contentColor = Color.White
                        )
                    } else {
                        ChipDefaults.secondaryChipColors()
                    },
                    icon = {
                        Icon(
                            imageVector = if (bleConnectionState.isConnected) {
                                Icons.Outlined.BluetoothConnected
                            } else {
                                Icons.Outlined.Bluetooth
                            },
                            contentDescription = null
                        )
                    },
                    label = { Text(if (bleConnectionState.isConnected) "BLE Connected" else "BLE Sensor") }
                )
            }

            item {
                Chip(
                    onClick = onOpenNotesInfo,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.secondaryChipColors(),
                    icon = { Icon(Icons.AutoMirrored.Outlined.Notes, contentDescription = null) },
                    label = { Text("Notes & Info") }
                )
            }
        }
    }
}

@Composable
private fun WearVoiceMemoScreen(
    onSaveRecording: (String, java.io.File, Double) -> Unit
) {
    val context = LocalContext.current
    val recorder = remember { WearAudioRecorder(context) }
    var isRecording by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableDoubleStateOf(0.0) }
    var activeActionId by remember { mutableStateOf(UUID.randomUUID().toString()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val startRecordingNow: () -> Unit = {
        val nextId = UUID.randomUUID().toString()
        activeActionId = nextId
        recorder.start(nextId).onSuccess {
            isRecording = true
            elapsedSec = 0.0
            errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to record audio."
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            startRecordingNow()
        } else {
            errorMessage = "Microphone permission is required."
        }
    }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            delay(250L)
            elapsedSec += 0.25
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (recorder.isRecording) {
                recorder.cancel()
            }
        }
    }

    val scrollState = rememberScrollState()
    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scrollState = scrollState) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 14.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (isRecording) "Recording Offline" else "Offline Voice Memo",
                style = MaterialTheme.typography.title3,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = formatTimerDuration(elapsedSec.toInt()),
                fontSize = 22.sp,
                color = if (isRecording) Color(0xFFFF453A) else Color(0xFFB0B0B0)
            )
            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.caption3,
                    color = Color(0xFFFF453A),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            if (isRecording) {
                Chip(
                    onClick = {
                        val recorded = recorder.stop()
                        isRecording = false
                        if (recorded != null) {
                            onSaveRecording(activeActionId, recorded.first, recorded.second)
                        }
                    },
                    colors = ChipDefaults.chipColors(
                        backgroundColor = Color(0xFFFF453A),
                        contentColor = Color.Black
                    ),
                    label = { Text("Stop & Queue") }
                )
            } else {
                Chip(
                    onClick = {
                        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            startRecordingNow()
                        } else {
                            permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    colors = ChipDefaults.primaryChipColors(),
                    label = { Text("Start Recording") }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Saves locally and auto-transcribes on phone upon reconnect.",
                style = MaterialTheme.typography.caption3,
                color = Color(0xFFB0B0B0),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun WearQuickNoteScreen(
    presets: List<String>,
    onSave: (String, Boolean) -> Unit
) {
    val listState = rememberScalingLazyListState()
    var isVariation by remember { mutableStateOf(false) }
    var pendingVariation by remember { mutableStateOf<String?>(null) }

    val inputLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data: Intent? = result.data
        val results: Bundle? = if (data != null) RemoteInput.getResultsFromIntent(data) else null
        val spoken = results?.getCharSequence("note_text")?.toString()?.trim()
        if (!spoken.isNullOrEmpty()) {
            if (isVariation) {
                pendingVariation = spoken
            } else {
                onSave(spoken, false)
            }
        }
    }

    if (pendingVariation != null) {
        val text = pendingVariation.orEmpty()
        Alert(
            title = { Text("Log Variation?", textAlign = TextAlign.Center) },
            negativeButton = {
                CompactChip(
                    onClick = { pendingVariation = null },
                    colors = ChipDefaults.secondaryChipColors(),
                    label = { Text("Cancel") }
                )
            },
            positiveButton = {
                CompactChip(
                    onClick = {
                        pendingVariation = null
                        onSave(text, true)
                    },
                    colors = ChipDefaults.primaryChipColors(),
                    label = { Text("Confirm") }
                )
            }
        ) {
            Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.caption2)
        }
        return
    }

    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = 26.dp, bottom = 30.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                ToggleChip(
                    checked = isVariation,
                    onCheckedChange = { isVariation = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Mark as Variation") },
                    toggleControl = {
                        Icon(
                            imageVector = ToggleChipDefaults.checkboxIcon(checked = isVariation),
                            contentDescription = null
                        )
                    }
                )
            }
            item {
                Chip(
                    onClick = {
                        val remoteInputs = listOf(
                            RemoteInput.Builder("note_text")
                                .setLabel(if (isVariation) "Dictate variation" else "Dictate note")
                                .build()
                        )
                        val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                        RemoteInputIntentHelper.putRemoteInputsExtra(intent, remoteInputs)
                        inputLauncher.launch(intent)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.primaryChipColors(),
                    icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    label = { Text("Dictate / Type") }
                )
            }
            item {
                ListHeader { Text("Quick Presets") }
            }
            items(presets) { preset ->
                Chip(
                    onClick = {
                        if (isVariation) {
                            pendingVariation = preset
                        } else {
                            onSave(preset, false)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.secondaryChipColors(),
                    label = { Text(preset) }
                )
            }
        }
    }
}

@Composable
private fun WearReagentsScreen(
    reagents: List<WearBenchStepReagent>,
    onConfirmReserve: (WearBenchStepReagent) -> Unit
) {
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    var confirmTarget by remember { mutableStateOf<WearBenchStepReagent?>(null) }

    if (confirmTarget != null) {
        val target = confirmTarget!!
        Alert(
            title = { Text("Confirm Stock Reservation", textAlign = TextAlign.Center) },
            negativeButton = {
                CompactChip(
                    onClick = { confirmTarget = null },
                    colors = ChipDefaults.secondaryChipColors(),
                    label = { Text("Cancel") }
                )
            },
            positiveButton = {
                CompactChip(
                    onClick = {
                        confirmTarget = null
                        onConfirmReserve(target)
                    },
                    colors = ChipDefaults.primaryChipColors(),
                    label = { Text("Reserve") }
                )
            }
        ) {
            Text(
                text = "Reserve ${formatWearQuantity(target.requiredQuantity)} ${target.unit} of ${target.reagentName}?",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.caption2
            )
        }
        return
    }

    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            autoCentering = null,
            contentPadding = PaddingValues(top = 28.dp, bottom = 36.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Text(
                    text = "Reagents",
                    style = MaterialTheme.typography.caption1,
                    color = Color(0xFFB0B0B0)
                )
            }
            items(reagents) { reagent ->
                Card(
                    onClick = {
                        if (reagent.linkedStoredReagentClientId != null) {
                            confirmTarget = reagent
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = reagent.reagentName,
                            style = MaterialTheme.typography.title3,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Need: ${formatWearQuantity(reagent.requiredQuantity)} ${reagent.unit}",
                            style = MaterialTheme.typography.caption1
                        )
                        if (reagent.storedReagentCurrentQuantity != null) {
                            Text(
                                text = "Stock: ${formatWearQuantity(reagent.storedReagentCurrentQuantity!!)} ${reagent.storedReagentUnit ?: reagent.unit}",
                                style = MaterialTheme.typography.caption2,
                                color = Color(0xFFB0B0B0)
                            )
                        }
                        if (!reagent.locationBreadcrumb.isNullOrBlank()) {
                            Text(
                                text = reagent.locationBreadcrumb.orEmpty(),
                                style = MaterialTheme.typography.caption2,
                                color = Color(0xFFB0B0B0)
                            )
                        }
                        if (reagent.linkedStoredReagentClientId != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            CompactChip(
                                onClick = { confirmTarget = reagent },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ChipDefaults.primaryChipColors(),
                                label = {
                                    Text(
                                        text = "Reserve ${formatWearQuantity(reagent.requiredQuantity)} ${reagent.unit}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WearNotesInfoScreen(
    notes: List<String>,
    metadata: List<Pair<String, String>>
) {
    val listState = rememberScalingLazyListState()
    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = 26.dp, bottom = 30.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item { ListHeader { Text("Recent Notes") } }
            if (notes.isEmpty()) {
                item {
                    Text(
                        text = "No notes yet",
                        style = MaterialTheme.typography.caption2,
                        color = Color(0xFFB0B0B0)
                    )
                }
            } else {
                items(notes) { note ->
                    Card(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                        Text(note, style = MaterialTheme.typography.caption1)
                    }
                }
            }
            if (metadata.isNotEmpty()) {
                item { ListHeader { Text("Metadata") } }
                items(metadata) { (label, value) ->
                    Card(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Text(label, style = MaterialTheme.typography.caption3, color = Color(0xFFB0B0B0))
                            Text(value, style = MaterialTheme.typography.caption1)
                        }
                    }
                }
            }
        }
    }
}

private fun formatTimerDuration(seconds: Int): String {
    val clamped = maxOf(0, seconds)
    val hrs = clamped / 3600
    val mins = (clamped % 3600) / 60
    val secs = clamped % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun formatWearQuantity(value: Double): String {
    val rounded = value.toLong()
    if (value == rounded.toDouble()) return rounded.toString()
    return String.format(Locale.US, "%.4f", value)
        .replace(Regex("0+$"), "")
        .replace(Regex("\\.$"), "")
}
