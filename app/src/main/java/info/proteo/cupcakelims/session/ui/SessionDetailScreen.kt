package info.proteo.cupcakelims.session.ui

import android.content.Intent
import android.net.Uri
import android.view.InputDevice
import android.view.KeyEvent
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import info.proteo.cupcakelims.bench.data.AccessibleTapTargetMetrics
import info.proteo.cupcakelims.bench.data.BenchCommandTrigger
import info.proteo.cupcakelims.bench.data.BenchOCRStreamRecorder
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.session.data.CalculatorHistoryEntry
import info.proteo.cupcakelims.session.data.MolarityHistoryEntry
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.session.data.WebVTTFormatter
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobEntity
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobState
import info.proteo.cupcakelims.transcription.queue.TranscriptionQueueProcessor
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor
import info.proteo.cupcakelims.ui.components.MissingResourceBadge
import info.proteo.cupcakelims.ui.restored.LocalLocksServerRecords
import info.proteo.cupcakelims.ui.restored.RestoredReadOnlyNotice
import info.proteo.cupcakelims.ui.restored.isEditableInContext
import info.proteo.cupcakelims.ui.text.HtmlText
import info.proteo.cupcakelims.ui.text.htmlToPlainText
import info.proteo.cupcakelims.ui.theme.LocalBenchInputConfig
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort
import info.proteo.cupcakelims.wear.shared.CupcakeDuration
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import info.proteo.cupcakelims.ui.components.DurationInputFields
import androidx.compose.material.icons.automirrored.outlined.CallSplit

private val calculatorHistoryDecoder = Json { ignoreUnknownKeys = true }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    clientId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleted: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenBenchMode: () -> Unit = {},
    onManageAccess: (Long) -> Unit,
    onExportToProtocolsIO: (Long) -> Unit,
    viewModel: SessionDetailViewModel = hiltViewModel<SessionDetailViewModel, SessionDetailViewModel.Factory>(
        key = clientId,
        creationCallback = { factory -> factory.create(clientId) }
    )
) {
    val session by viewModel.session.collectAsState()
    val protocolsWithSections by viewModel.protocolsWithSections.collectAsState()
    val missingProtocolCount by viewModel.missingProtocolCount.collectAsState()
    val missingProtocolTitles by viewModel.missingProtocolTitles.collectAsState()
    val stepAnnotations by viewModel.stepAnnotations.collectAsState()
    val missingBookingInstruments by viewModel.missingBookingInstruments.collectAsState()
    val annotationAuthors by viewModel.annotationAuthors.collectAsState()
    val stepReagents by viewModel.stepReagents.collectAsState()
    val keepScreenOnEnabled by viewModel.keepScreenOnEnabled.collectAsState()
    val spokenLanguage by viewModel.spokenLanguage.collectAsState()
    val transcribingServerIds by viewModel.transcribingServerIds.collectAsState()
    val transcriptionJobs by viewModel.transcriptionJobs.collectAsState()
    val timeKeepers by viewModel.timeKeepers.collectAsState()
    val isPinnedToWear by viewModel.isPinnedToWear.collectAsState()
    val checklistProgress by viewModel.checklistProgress.collectAsState()
    val stepVariations by viewModel.stepVariations.collectAsState()
    var timerPendingResetClientId by remember { mutableStateOf<String?>(null) }
    val largerTapTargets = LocalReadingComfort.current.largerTapTargets
    val benchInputConfig = LocalBenchInputConfig.current
    val minTapDp = AccessibleTapTargetMetrics.minimumTouchDp(largerTapTargets).dp

    LaunchedEffect(session?.serverId) { viewModel.refreshTimeKeepers() }

    TutorialScreenEffect("sessionDetail:${clientId.lowercase()}")

    val view = LocalView.current
    DisposableEffect(keepScreenOnEnabled, view) {
        view.keepScreenOn = keepScreenOnEnabled
        onDispose { view.keepScreenOn = false }
    }

    var viewOptionsOpen by remember { mutableStateOf(false) }
    if (viewOptionsOpen) {
        SessionViewOptionsSheet(
            hideScratched = viewModel.hideScratched,
            onToggleHideScratched = viewModel::toggleHideScratched,
            isPinnedToWear = isPinnedToWear,
            onTogglePinnedToWear = viewModel::togglePinnedToWear,
            onDismiss = { viewOptionsOpen = false },
            watchSyncAvailable = viewModel.watchSyncAvailable
        )
    }

    val shortcutHandler by rememberUpdatedState { event: KeyEvent ->
        val pendingDelete = viewModel.annotationPendingDelete
        val pendingTimerReset = timerPendingResetClientId
        if ((pendingDelete != null || pendingTimerReset != null) && event.action == KeyEvent.ACTION_DOWN) {
            val isGamepadSource =
                (event.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                    (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            when (
                benchInputConfig.resolveKeyEvent(
                    keyCode = event.keyCode,
                    isCtrlPressed = event.isCtrlPressed,
                    isAltPressed = event.isAltPressed,
                    isMetaPressed = event.isMetaPressed,
                    isGamepadSource = isGamepadSource,
                    isTextFieldFocused = false
                )
            ) {
                BenchCommandTrigger.CONFIRM -> {
                    if (pendingDelete != null) {
                        viewModel.confirmDeleteAnnotation()
                    } else if (pendingTimerReset != null) {
                        timerPendingResetClientId = null
                        viewModel.resetStepTimer(pendingTimerReset)
                    }
                    return@rememberUpdatedState true
                }
                BenchCommandTrigger.CANCEL -> {
                    if (pendingDelete != null) {
                        viewModel.dismissDeleteAnnotation()
                    } else if (pendingTimerReset != null) {
                        timerPendingResetClientId = null
                    }
                    return@rememberUpdatedState true
                }
                else -> Unit
            }
        }
        when (sessionShortcutFor(event)) {
            SessionShortcut.HIDE_SCRATCHED -> { viewModel.toggleHideScratched(); true }
            SessionShortcut.BENCH_MODE -> {
                if (protocolsWithSections.isNotEmpty()) onOpenBenchMode()
                true
            }
            SessionShortcut.VIEW_OPTIONS -> { viewOptionsOpen = true; true }
            null -> false
        }
    }
    DisposableEffect(Unit) {
        val handler: (android.view.KeyEvent) -> Boolean = { shortcutHandler(it) }
        ActivityKeyShortcuts.register(handler)
        onDispose { ActivityKeyShortcuts.unregister(handler) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(session?.name?.takeIf { it.isNotBlank() } ?: "Session") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (protocolsWithSections.isNotEmpty()) {
                        IconButton(
                            onClick = onOpenBenchMode,
                            modifier = Modifier.tutorialAnchor("session.openBenchMode")
                        ) {
                            Icon(Icons.Outlined.Mic, contentDescription = "Bench Mode")
                        }
                    }
                    IconButton(
                        onClick = { viewOptionsOpen = true },
                        modifier = Modifier.testTag("sessionViewOptionsButton")
                    ) {
                        Icon(Icons.Outlined.Tune, contentDescription = "View options")
                    }
                    var overflowOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { overflowOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Folders") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Folder, contentDescription = null)
                                },
                                modifier = Modifier.testTag("openSessionFoldersButton"),
                                onClick = { overflowOpen = false; onOpenFolders() }
                            )
                            val sessionServerId = session?.serverId
                            val sessionLocked = !isEditableInContext(sessionServerId)
                            if (!sessionLocked) {
                                DropdownMenuItem(
                                    text = { Text("Edit session") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Edit, contentDescription = null)
                                    },
                                    modifier = Modifier.testTag("editSessionButton"),
                                    onClick = { overflowOpen = false; onEdit() }
                                )
                            }
                            if (sessionServerId != null && !sessionLocked) {
                                DropdownMenuItem(
                                    text = { Text("Manage access") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.People, contentDescription = null)
                                    },
                                    onClick = { overflowOpen = false; onManageAccess(sessionServerId) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export to protocols.io…") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Link, contentDescription = null)
                                    },
                                    onClick = { overflowOpen = false; onExportToProtocolsIO(sessionServerId) }
                                )
                            }
                            if (!sessionLocked) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Delete session", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = { overflowOpen = false; viewModel.openDeleteDialog() }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (session?.serverId != null) {
                item {
                    RestoredReadOnlyNotice(kind = "session", modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
                }
            }
            item {
                Text(
                    "Status: ${session?.status ?: "draft"}",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (missingProtocolCount > 0) {
                    MissingResourceBadge(
                        kind = "Protocol",
                        name = when {
                            missingProtocolCount == 1 && missingProtocolTitles.size == 1 -> missingProtocolTitles.first()
                            missingProtocolCount == 1 -> "1 protocol"
                            else -> "$missingProtocolCount protocols"
                        },
                        detail = "This session used ${if (missingProtocolCount == 1) "a protocol that is" else "protocols that are"} no longer available to you. They may have been deleted, or you may no longer have access to them. Notes already in this session are kept.",
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).testTag("sessionMissingProtocols"),
                        lookup = viewModel::lookupMissingProtocols
                    )
                }
                HorizontalDivider()
            }
            item(key = "sessionAnnotations") {
                val sessionNotes = stepAnnotations[""].orEmpty()
                    .sortedWith(compareBy({ it.order }, { it.createdAt }))
                    .let { if (viewModel.hideScratched) it.filterNot { a -> a.scratched } else it }
                var showSessionSheet by remember { mutableStateOf(false) }
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("sessionAnnotationsSection")) {
                    Text(
                        "Session annotations",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() }
                    )
                    if (sessionNotes.isEmpty()) {
                        Text(
                            "Photos, videos, sketches and audio notes for the whole session.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    sessionNotes.forEach { annotation ->
                        StepAnnotationRow(
                            annotation,
                            onToggleScratch = { viewModel.toggleScratched(annotation) },
                            onDelete = { viewModel.requestDeleteAnnotation(annotation) },
                            onViewSketch = { fileUrl -> viewModel.viewSketch(fileUrl) },
                            onEditCaptions = { viewModel.openCaptionEditor(annotation) },
                            onRetranscribe = { viewModel.retranscribe(annotation) },
                            isRetranscribing = viewModel.retranscribingClientId == annotation.clientId,
                            isServerTranscribing = annotation.serverId != null &&
                                annotation.annotationServerId?.let(transcribingServerIds::contains) == true,
                            deviceTranscriptionJob = transcriptionJobs[annotation.clientId],
                            onCancelDeviceTranscription = { viewModel.cancelDeviceTranscription(annotation) },
                            addedBy = viewModel.addedBy(annotation, annotationAuthors),
                            missingInstrument = missingBookingInstruments[annotation.clientId],
                            lookupInstrumentDeletion = viewModel::lookupInstrumentDeletion
                        )
                    }
                    TextButton(
                        onClick = { showSessionSheet = true },
                        modifier = Modifier.testTag("addSessionAnnotation")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Text(" Add annotation")
                    }
                    if (showSessionSheet) {
                        AddAnnotationSheet(
                            onDismiss = { showSessionSheet = false },
                            onPick = { kind ->
                                showSessionSheet = false
                                onPickAnnotationKind(viewModel, SESSION_TARGET, kind)
                            },
                            photoPicker = { bytes ->
                                showSessionSheet = false
                                viewModel.addPhotoAnnotation(SESSION_TARGET, bytes)
                            },
                            videoPicker = { bytes, ext ->
                                showSessionSheet = false
                                viewModel.addVideoAnnotation(SESSION_TARGET, bytes, ext)
                            },
                            kinds = SessionAnnotationKinds
                        )
                    }
                }
                HorizontalDivider()
            }
            if (protocolsWithSections.isEmpty()) {
                item {
                    Text(
                        "No protocols attached.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
            protocolsWithSections.forEach { protocolWithSections ->
                item {
                    Text(
                        protocolWithSections.protocol.protocolTitle,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                val sortedSections = protocolWithSections.sections.sortedBy { it.section.order }
                val firstSectionClientId = sortedSections.firstOrNull()?.section?.clientId
                items(sortedSections, key = { it.section.clientId }) { sectionWithSteps ->
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            sectionWithSteps.section.sectionDescription?.takeIf { it.isNotBlank() } ?: "Untitled Section",
                            style = MaterialTheme.typography.titleSmall
                        )
                        sectionWithSteps.steps.sortedBy { it.order }.forEachIndexed { stepIndex, step ->
                            val duration = step.stepDuration?.let { " (${CupcakeDuration.compact(it)})" } ?: ""
                            val reagents = stepReagents[step.clientId].orEmpty()
                            val renderedStep = remember(step.stepDescription, reagents, duration) {
                                val base = info.proteo.cupcakelims.ui.text.StepTemplateRenderer.renderAnnotated(
                                    step.stepDescription,
                                    reagents
                                )
                                androidx.compose.ui.text.buildAnnotatedString {
                                    append("• ")
                                    append(base)
                                    append(duration)
                                }
                            }
                            var addSheetStep by remember { mutableStateOf<String?>(null) }
                            val isStepDone = checklistProgress.isStepCompleted(step.clientId)
                            val stepTimeKeeper = timeKeepers[step.clientId]
                            val stepTimerEditable = isEditableInContext(stepTimeKeeper?.serverId)
                            val stepCustomActions = buildList {
                                add(CustomAccessibilityAction(if (isStepDone) "Mark step not done" else "Mark step done") {
                                    viewModel.toggleStepCompleted(step.clientId)
                                    true
                                })
                                add(CustomAccessibilityAction("Add annotation") {
                                    addSheetStep = step.clientId
                                    true
                                })
                                val stepDur = step.stepDuration?.takeIf { it > 0 }
                                if (stepDur != null && stepTimerEditable) {
                                    if (stepTimeKeeper?.started == true) {
                                        add(CustomAccessibilityAction("Stop timer") {
                                            viewModel.stopStepTimer(stepTimeKeeper.clientId)
                                            true
                                        })
                                    } else {
                                        add(CustomAccessibilityAction(if (stepTimeKeeper == null) "Start timer" else "Resume timer") {
                                            viewModel.startStepTimer(step.clientId, stepDur)
                                            true
                                        })
                                    }
                                    if (stepTimeKeeper != null) {
                                        add(CustomAccessibilityAction("Reset timer") {
                                            timerPendingResetClientId = stepTimeKeeper.clientId
                                            true
                                        })
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = { viewModel.toggleStepCompleted(step.clientId) },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = minTapDp, minHeight = minTapDp)
                                        .testTag("sessionStepCheck_${step.clientId.lowercase()}")
                                ) {
                                    Icon(
                                        if (isStepDone) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                        contentDescription = if (isStepDone) {
                                            "Step ${stepIndex + 1} done, tap to mark not done"
                                        } else {
                                            "Mark step ${stepIndex + 1} done"
                                        },
                                        tint = if (isStepDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = renderedStep,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(top = 12.dp)
                                        .semantics { customActions = stepCustomActions },
                                    style = LocalReadingComfort.current.applyToProtocolStyle(MaterialTheme.typography.bodyMedium)
                                )
                            }
                            if (reagents.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(start = 48.dp, top = 2.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    reagents.forEach { sr ->
                                        val reagentDone = checklistProgress.isReagentCompleted(sr.clientId)
                                        val qtyLabel = "${info.proteo.cupcakelims.ui.text.StepTemplateRenderer.formatQuantity(sr.quantity)} ${sr.reagentUnit}"
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = minTapDp)
                                                .clickable(role = Role.Checkbox) { viewModel.toggleReagentCompleted(sr.clientId) }
                                                .padding(vertical = 4.dp)
                                                .testTag("sessionReagentCheck_${sr.clientId.lowercase()}")
                                                .semantics(mergeDescendants = true) {
                                                    contentDescription = "${sr.reagentName}, $qtyLabel, ${if (reagentDone) "done" else "not done"}"
                                                    customActions = listOf(
                                                        CustomAccessibilityAction(if (reagentDone) "Mark not done" else "Mark done") {
                                                            viewModel.toggleReagentCompleted(sr.clientId)
                                                            true
                                                        }
                                                    )
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                if (reagentDone) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                                contentDescription = null,
                                                tint = if (reagentDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                "${sr.reagentName} ($qtyLabel)",
                                                modifier = Modifier.weight(1f),
                                                style = MaterialTheme.typography.bodySmall,
                                                textDecoration = if (reagentDone) TextDecoration.LineThrough else TextDecoration.None
                                            )
                                            if (reagentDone) {
                                                Text(
                                                    "Done",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            step.stepDuration?.takeIf { it > 0 }?.let { duration ->
                                Box(
                                    modifier = Modifier.tutorialAnchor("session.stepTimer.${step.clientId.lowercase()}")
                                ) {
                                    StepTimerRow(
                                        stepDurationSeconds = duration,
                                        timeKeeper = stepTimeKeeper,
                                        onStart = { viewModel.startStepTimer(step.clientId, duration) },
                                        onStop = { tkClientId -> viewModel.stopStepTimer(tkClientId) },
                                        onReset = { tkClientId -> viewModel.resetStepTimer(tkClientId) }
                                    )
                                }
                            }
                            val annotations = stepAnnotations[step.clientId].orEmpty()
                                .let { if (viewModel.hideScratched) it.filterNot { a -> a.scratched } else it }
                            annotations.forEach { annotation ->
                                StepAnnotationRow(
                                    annotation,
                                    onToggleScratch = { viewModel.toggleScratched(annotation) },
                                    onDelete = { viewModel.requestDeleteAnnotation(annotation) },
                                    onViewSketch = { fileUrl -> viewModel.viewSketch(fileUrl) },
                                    onEditCaptions = { viewModel.openCaptionEditor(annotation) },
                                    onRetranscribe = { viewModel.retranscribe(annotation) },
                                    isRetranscribing = viewModel.retranscribingClientId == annotation.clientId,
                                    isServerTranscribing = annotation.serverId != null &&
                                        annotation.annotationServerId?.let(transcribingServerIds::contains) == true,
                                    deviceTranscriptionJob = transcriptionJobs[annotation.clientId],
                                    onCancelDeviceTranscription = { viewModel.cancelDeviceTranscription(annotation) },
                                    addedBy = viewModel.addedBy(annotation, annotationAuthors),
                                    missingInstrument = missingBookingInstruments[annotation.clientId],
                                    lookupInstrumentDeletion = viewModel::lookupInstrumentDeletion
                                )
                            }
                            step.serverId?.let { stepServerId -> stepVariations[stepServerId] }.orEmpty().forEach { variation ->
                                Text(
                                    "Variation: ${variation.variationDescription} (${CupcakeDuration.compact(variation.variationDuration)})",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 48.dp, top = 4.dp)
                                        .testTag("stepVariation_${variation.serverId}"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val isFirstTutorialStep = sectionWithSteps.section.clientId == firstSectionClientId && stepIndex == 0
                            val addButtonModifier = if (isFirstTutorialStep) {
                                Modifier
                                    .tutorialAnchor("session.addTextNote")
                                    .tutorialAnchor("session.attachPhoto", setTestTag = false)
                            } else {
                                Modifier.testTag("addAnnotation_${step.clientId.lowercase()}")
                            }
                            TextButton(
                                onClick = { addSheetStep = step.clientId },
                                modifier = addButtonModifier
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null)
                                Text(" Add annotation")
                            }
                            val variationStepServerId = step.serverId
                            if (variationStepServerId != null && session?.serverId != null && isEditableInContext(session?.serverId)) {
                                TextButton(
                                    onClick = { viewModel.openAddVariation(variationStepServerId) },
                                    modifier = Modifier.testTag("addVariation_${step.clientId.lowercase()}")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.CallSplit, contentDescription = null)
                                    Text(" Add variation")
                                }
                            }
                            if (addSheetStep != null) {
                                AddAnnotationSheet(
                                    onDismiss = { addSheetStep = null },
                                    onPick = { kind ->
                                        val target = addSheetStep
                                        addSheetStep = null
                                        if (target != null) onPickAnnotationKind(viewModel, target, kind)
                                    },
                                    photoPicker = { bytes ->
                                        addSheetStep = null
                                        viewModel.addPhotoAnnotation(step.clientId, bytes)
                                    },
                                    videoPicker = { bytes, ext ->
                                        addSheetStep = null
                                        viewModel.addVideoAnnotation(step.clientId, bytes, ext)
                                    }
                                )
                            }
                            viewModel.photoErrorMessage?.let { message ->
                                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
            item {
                viewModel.errorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                }
            }
        }
    }

    if (viewModel.showDeleteDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteDialog,
            title = { Text("Delete Session?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.deleteSession(onDeleted) },
                    enabled = !viewModel.isDeleting
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeleteDialog) { Text("Cancel") }
            }
        )
    }

    if (viewModel.variationTargetStepServerId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissAddVariation,
            title = { Text("Add Variation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = viewModel.variationDescription,
                        onValueChange = viewModel::onVariationDescriptionChange,
                        label = { Text("Description") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("variationDescriptionField")
                    )
                    DurationInputFields(
                        values = viewModel.variationDuration,
                        onValuesChange = viewModel::onVariationDurationChange,
                        testTagPrefix = "variationDuration",
                        label = "Duration"
                    )
                    viewModel.variationErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveVariation,
                    enabled = viewModel.canSaveVariation,
                    modifier = Modifier.testTag("saveVariationButton")
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAddVariation) { Text("Cancel") }
            }
        )
    }

    if (viewModel.noteDialogStepClientId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissAddNoteDialog,
            title = { Text("Add Note") },
            text = {
                Column {
                    OutlinedTextField(
                        value = viewModel.noteText,
                        onValueChange = viewModel::onNoteTextChange,
                        label = { Text("Note") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    viewModel.noteErrorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveNote,
                    enabled = viewModel.noteText.isNotBlank() && !viewModel.isSavingNote
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAddNoteDialog) { Text("Cancel") }
            }
        )
    }

    viewModel.annotationPendingDelete?.let {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteAnnotation,
            modifier = Modifier.onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) shortcutHandler(keyEvent.nativeKeyEvent) else false
            },
            title = { Text("Delete Note?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmDeleteAnnotation,
                    modifier = Modifier.testTag("confirmDeleteNoteButton")
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissDeleteAnnotation,
                    modifier = Modifier.testTag("cancelDeleteNoteButton")
                ) { Text("Cancel") }
            }
        )
    }

    timerPendingResetClientId?.let { pendingId ->
        AlertDialog(
            onDismissRequest = { timerPendingResetClientId = null },
            modifier = Modifier.onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) shortcutHandler(keyEvent.nativeKeyEvent) else false
            },
            title = { Text("Reset Timer?") },
            text = { Text("Reset this step timer back to its original duration?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        timerPendingResetClientId = null
                        viewModel.resetStepTimer(pendingId)
                    },
                    modifier = Modifier.testTag("confirmResetTimerAlertButton")
                ) { Text("Reset Timer") }
            },
            dismissButton = {
                TextButton(
                    onClick = { timerPendingResetClientId = null },
                    modifier = Modifier.testTag("cancelResetTimerAlertButton")
                ) { Text("Cancel") }
            }
        )
    }

    viewModel.calculatorDialogStepClientId?.let { stepClientId ->
        CalculatorAnnotationDialog(
            onSave = { historyJson -> viewModel.saveCalculatorAnnotation(stepClientId, historyJson) },
            onDismiss = viewModel::dismissCalculatorDialog
        )
    }

    viewModel.molarityDialogStepClientId?.let { stepClientId ->
        MolarityCalculatorAnnotationDialog(
            onSave = { historyJson -> viewModel.saveMolarityAnnotation(stepClientId, historyJson) },
            onDismiss = viewModel::dismissMolarityDialog,
            onSearchReagents = { query -> viewModel.searchReagentsWithMolecularWeight(query) }
        )
    }

    viewModel.sketchDialogStepClientId?.let { stepClientId ->
        SketchCanvasDialog(
            onSave = { bytes -> viewModel.saveSketchAnnotation(stepClientId, bytes) },
            onDismiss = viewModel::dismissSketchDialog
        )
    }

    if (viewModel.sketchPreview != null || viewModel.sketchPreviewErrorMessage != null) {
        SketchPreviewDialog(
            sketchJson = viewModel.sketchPreview,
            errorMessage = viewModel.sketchPreviewErrorMessage,
            onDismiss = viewModel::dismissSketchPreview
        )
    }

    viewModel.audioDialogStepClientId?.let { stepClientId ->
        AudioRecorderDialog(
            onSave = { file, duration, translate ->
                viewModel.saveAudioAnnotation(stepClientId, file, duration, translate)
            },
            spokenLanguageCode = spokenLanguage,
            transcribesOnDevice = viewModel.audioTranscribesOnDevice,
            translationAvailable = viewModel.translationAvailable,
            onDismiss = viewModel::dismissAudioDialog
        )
    }

    viewModel.bookingDialogStepClientId?.let { stepClientId ->
        val bookableInstruments by viewModel.bookableInstruments.collectAsState()
        BookInstrumentAnnotationDialog(
            instruments = bookableInstruments,
            onSave = { instrumentServerId, instrumentName, timeStarted, timeEnded, description ->
                viewModel.saveBookingAnnotation(stepClientId, instrumentServerId, instrumentName, timeStarted, timeEnded, description)
            },
            onDismiss = viewModel::dismissBookingDialog
        )
    }

    viewModel.videoRecorderStepClientId?.let { stepClientId ->
        VideoRecorderDialog(
            onSave = { bytes -> viewModel.saveRecordedVideo(stepClientId, bytes) },
            onDismiss = viewModel::dismissVideoRecorder
        )
    }

    viewModel.retranscribeNotice?.let { notice ->
        AlertDialog(
            onDismissRequest = viewModel::dismissRetranscribeNotice,
            title = { Text("Transcription") },
            text = { Text(notice) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissRetranscribeNotice) { Text("OK") }
            }
        )
    }

    viewModel.captionEditorAnnotation?.let { annotation ->
        CaptionEditorDialog(
            transcription = annotation.transcription,
            onSave = { vtt -> viewModel.saveCaptions(annotation.clientId, vtt) },
            onDismiss = viewModel::dismissCaptionEditor
        )
    }
}

private const val SESSION_TARGET = ""

private data class AnnotationPresentation(val icon: ImageVector, val label: String)

@Composable
private fun presentationFor(annotation: StepAnnotationEntity): AnnotationPresentation =
    when (annotation.annotationType) {
        "image" -> AnnotationPresentation(Icons.Outlined.Photo, "Photo")
        "video" -> AnnotationPresentation(Icons.Outlined.Videocam, "Video")
        "audio" -> AnnotationPresentation(Icons.Outlined.Mic, "Audio note")
        "sketch" -> AnnotationPresentation(Icons.Outlined.Brush, "Sketch")
        "calculator" -> AnnotationPresentation(Icons.Outlined.Calculate, "Calculator")
        "mcalculator" -> AnnotationPresentation(Icons.Outlined.Science, "Molarity calculator")
        "booking" -> AnnotationPresentation(Icons.Outlined.Build, "Instrument booking")
        else -> AnnotationPresentation(Icons.Outlined.Notes, "Note")
    }

@Composable
private fun StepAnnotationRow(
    annotation: StepAnnotationEntity,
    onToggleScratch: () -> Unit,
    onDelete: () -> Unit,
    onViewSketch: (String) -> Unit,
    onEditCaptions: (StepAnnotationEntity) -> Unit,
    onRetranscribe: (StepAnnotationEntity) -> Unit,
    isRetranscribing: Boolean,
    isServerTranscribing: Boolean = false,
    deviceTranscriptionJob: TranscriptionJobEntity? = null,
    onCancelDeviceTranscription: () -> Unit = {},
    addedBy: String? = null,
    missingInstrument: InstrumentEntity? = null,
    lookupInstrumentDeletion: suspend (Long) -> List<DeletedResourceDto> = { emptyList() }
) {
    val context = LocalContext.current
    val presentation = presentationFor(annotation)
    val isUploading = annotation.fileUrl == null &&
        annotation.annotationType in setOf("image", "video", "audio", "sketch")

    fun openExternally(mime: String) {
        val url = annotation.fileUrl ?: return
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), mime)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    val headline: String = when {
        isUploading -> "Uploading ${presentation.label.lowercase()}…"
        annotation.annotationType == "calculator" -> {
            val count = remember(annotation.annotationText) {
                runCatching {
                    calculatorHistoryDecoder.decodeFromString<List<CalculatorHistoryEntry>>(annotation.annotationText).size
                }.getOrDefault(0)
            }
            "Calculator · $count calculation(s)"
        }
        annotation.annotationType == "mcalculator" -> {
            val count = remember(annotation.annotationText) {
                runCatching {
                    calculatorHistoryDecoder.decodeFromString<List<MolarityHistoryEntry>>(annotation.annotationText).size
                }.getOrDefault(0)
            }
            "Molarity calculator · $count calculation(s)"
        }
        annotation.annotationType in setOf("image", "video", "audio", "sketch") -> presentation.label
        else -> annotation.annotationText.ifBlank { presentation.label }
    }

    val annotationEditable = isEditableInContext(annotation.serverId)
    val canEditCaptions = (annotation.annotationType == "audio" && annotation.fileUrl != null) ||
        (annotation.annotationType == "video" && !annotation.transcription.isNullOrBlank())
    val rowCustomActions = buildList {
        if (annotation.annotationType == "sketch" && annotation.fileUrl != null) {
            add(CustomAccessibilityAction("View sketch") {
                onViewSketch(annotation.fileUrl)
                true
            })
        }
        if (canEditCaptions) {
            add(CustomAccessibilityAction("Edit captions") {
                onEditCaptions(annotation)
                true
            })
            if (!isRetranscribing) {
                add(CustomAccessibilityAction("Retranscribe") {
                    onRetranscribe(annotation)
                    true
                })
            }
        }
        if (annotationEditable) {
            add(CustomAccessibilityAction(if (annotation.scratched) "Unscratch" else "Scratch") {
                onToggleScratch()
                true
            })
            add(CustomAccessibilityAction("Delete") {
                onDelete()
                true
            })
        }
    }

    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (annotation.scratched) 0.5f else 1f)
            .semantics {
                if (rowCustomActions.isNotEmpty()) {
                    customActions = rowCustomActions
                }
            },
        leadingContent = { Icon(presentation.icon, contentDescription = null) },
        headlineContent = { Text(headline) },
        supportingContent = {
            Column {
                if (missingInstrument != null) {
                    MissingResourceBadge(
                        kind = "Instrument",
                        name = missingInstrument.name,
                        lookup = { lookupInstrumentDeletion(missingInstrument.serverId) },
                        modifier = Modifier.padding(top = 4.dp).testTag("bookingInstrumentMissing")
                    )
                }
                when {
                    annotation.annotationType == "image" && annotation.fileUrl != null -> {
                        AsyncImage(
                            model = annotation.fileUrl,
                            contentDescription = "Photo annotation",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(160.dp).padding(top = 6.dp)
                        )
                    }
                    annotation.annotationType == "video" -> {
                        if (annotation.fileUrl != null) {
                            TextButton(
                                onClick = { openExternally("video/*") },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                                Text(" Play video")
                            }
                        }
                        if (BenchOCRStreamRecorder.isOCRVTT(annotation.transcription)) {
                            val vtt = annotation.transcription.orEmpty()
                            val cueCount = WebVTTFormatter.parse(vtt).size
                            Text(
                                "OCR Stream (WebVTT · $cueCount cues)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                WebVTTFormatter.extractPlainText(vtt).take(160),
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(
                                onClick = {
                                    val csv = BenchOCRStreamRecorder.exportCSV(vtt)
                                    val outDir = java.io.File(context.cacheDir, "ocr_exports").apply { mkdirs() }
                                    val outFile = java.io.File(outDir, "ocr_readings_${annotation.clientId.take(8)}.csv")
                                    outFile.writeText(csv)
                                    val uri = androidx.core.content.FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        outFile
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Export OCR CSV"))
                                },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Outlined.TableChart, contentDescription = null)
                                Text(" Export OCR CSV")
                            }
                        } else if (!annotation.transcription.isNullOrBlank()) {
                            Text(
                                WebVTTFormatter.extractPlainText(annotation.transcription).ifBlank { "No captions yet" },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    annotation.annotationType == "sketch" && annotation.fileUrl != null -> {
                        TextButton(
                            onClick = { onViewSketch(annotation.fileUrl) },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.Outlined.Visibility, contentDescription = null)
                            Text(" View sketch")
                        }
                    }
                    annotation.annotationType == "audio" && (annotation.fileUrl != null || deviceTranscriptionJob != null) -> {
                        if (annotation.fileUrl != null) {
                            TextButton(
                                onClick = { openExternally("audio/*") },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                                Text(" Play audio")
                            }
                        }
                        if (deviceTranscriptionJob != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.testTag("deviceTranscriptionStatus_${annotation.clientId.lowercase()}")
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.height(14.dp).width(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    when {
                                        deviceTranscriptionJob.state == TranscriptionJobState.RUNNING.name ->
                                            "  Transcribing on this device…"
                                        deviceTranscriptionJob.lastError == TranscriptionQueueProcessor.WAITING_FOR_MODEL ->
                                            "  Waiting for the model to download…"
                                        else -> "  Waiting to transcribe on this device…"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                TextButton(
                                    onClick = onCancelDeviceTranscription,
                                    modifier = Modifier.testTag("cancelDeviceTranscription_${annotation.clientId.lowercase()}")
                                ) { Text("Cancel") }
                            }
                        } else if (isServerTranscribing || isRetranscribing) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.height(14.dp).width(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Text("  Transcribing…", style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            Text(
                                annotation.transcription
                                    ?.let { WebVTTFormatter.extractPlainText(it).ifBlank { "No captions yet" } }
                                    ?: "Not transcribed yet",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("annotationTranscript_${annotation.clientId.lowercase()}")
                            )
                            annotation.translation
                                ?.let { WebVTTFormatter.extractPlainText(it) }
                                ?.takeIf { it.isNotBlank() }
                                ?.let { translated ->
                                    Text(
                                        "English: $translated",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("annotationTranslation_${annotation.clientId.lowercase()}")
                                    )
                                }
                        }
                    }
                }
                if (addedBy != null && LocalLocksServerRecords.current) {
                    Text(
                        "Added by $addedBy",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp).testTag("recordAuthorLine")
                    )
                }
            }
        },
        trailingContent = {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.testTag("annotationActions_${annotation.clientId.lowercase()}")
                ) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Annotation actions")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if ((annotation.annotationType == "audio" && annotation.fileUrl != null) ||
                        (annotation.annotationType == "video" && !annotation.transcription.isNullOrBlank())
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit captions") },
                            leadingIcon = { Icon(Icons.Outlined.Subtitles, contentDescription = null) },
                            onClick = { menuOpen = false; onEditCaptions(annotation) }
                        )
                        DropdownMenuItem(
                            text = { Text("Retranscribe") },
                            leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                            enabled = !isRetranscribing,
                            onClick = { menuOpen = false; onRetranscribe(annotation) }
                        )
                    }
                    val annotationEditable = isEditableInContext(annotation.serverId)
                    DropdownMenuItem(
                        text = { Text(if (annotation.scratched) "Unscratch" else "Scratch") },
                        leadingIcon = { Icon(Icons.Outlined.StrikethroughS, contentDescription = null) },
                        enabled = annotationEditable,
                        onClick = { menuOpen = false; onToggleScratch() }
                    )
                    if (annotationEditable) DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    )
}

@Composable
private fun AddPhotoButton(enabled: Boolean, onPhotoPicked: (ByteArray) -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) onPhotoPicked(bytes)
        }
    }
    TextButton(
        onClick = { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        enabled = enabled
    ) {
        Text("Add Photo")
    }
}

@Composable
private fun AddVideoButton(enabled: Boolean, onVideoPicked: (ByteArray, String) -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            val mimeType = context.contentResolver.getType(uri)
            val extension = mimeType?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "mp4"
            if (bytes != null) onVideoPicked(bytes, extension)
        }
    }
    TextButton(
        onClick = { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
        enabled = enabled
    ) {
        Text("Add Video")
    }
}

private fun onPickAnnotationKind(
    viewModel: SessionDetailViewModel,
    stepClientId: String,
    kind: AnnotationKind
) {
    when (kind) {
        AnnotationKind.TEXT -> viewModel.openAddNoteDialog(stepClientId)
        AnnotationKind.RECORD_VIDEO -> viewModel.openVideoRecorder(stepClientId)
        AnnotationKind.AUDIO -> viewModel.openAudioDialog(stepClientId)
        AnnotationKind.SKETCH -> viewModel.openSketchDialog(stepClientId)
        AnnotationKind.CALCULATOR -> viewModel.openCalculatorDialog(stepClientId)
        AnnotationKind.MOLARITY -> viewModel.openMolarityDialog(stepClientId)
        AnnotationKind.BOOKING -> viewModel.openBookingDialog(stepClientId)
        AnnotationKind.PHOTO, AnnotationKind.VIDEO -> Unit
    }
}
