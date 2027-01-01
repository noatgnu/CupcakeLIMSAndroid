package info.proteo.cupcakelims.tutorial.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.tutorial.data.TutorialCompletion
import info.proteo.cupcakelims.tutorial.data.TutorialDefinition
import info.proteo.cupcakelims.tutorial.data.TutorialEngine
import info.proteo.cupcakelims.tutorial.data.TutorialStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

class TutorialOverlayController(
    private val onScreenVisibilityChanged: (String, Boolean) -> Unit
) {
    val anchors = mutableStateMapOf<String, Rect>()

    fun setAnchor(id: String, bounds: Rect) {
        if (id.isNotEmpty() && anchors[id] != bounds) {
            anchors[id] = bounds
        }
    }

    fun removeAnchor(id: String) {
        if (id.isNotEmpty()) {
            anchors.remove(id)
        }
    }

    fun setScreenVisible(screen: String, isVisible: Boolean) {
        onScreenVisibilityChanged(screen, isVisible)
    }
}

val LocalTutorialOverlay = staticCompositionLocalOf<TutorialOverlayController?> { null }

fun Modifier.tutorialAnchor(id: String, setTestTag: Boolean = true): Modifier = composed {
    val controller = LocalTutorialOverlay.current
    DisposableEffect(controller, id) {
        onDispose {
            controller?.removeAnchor(id)
        }
    }
    val positioned = this.onGloballyPositioned { coordinates ->
        if (id.isNotEmpty() && coordinates.isAttached) {
            controller?.setAnchor(id, coordinates.boundsInRoot())
        }
    }
    if (setTestTag && id.isNotEmpty()) {
        positioned.testTag(id)
    } else {
        positioned
    }
}

@Composable
fun TutorialScreenEffect(screen: String?) {
    val controller = LocalTutorialOverlay.current
    DisposableEffect(controller, screen) {
        if (screen != null) {
            controller?.setScreenVisible(screen, true)
        }
        onDispose {
            if (screen != null) {
                controller?.setScreenVisible(screen, false)
            }
        }
    }
}

@HiltViewModel
class TutorialOverlayViewModel @Inject constructor(
    val engine: TutorialEngine
) : ViewModel()

internal fun resolveTutorialAnchorTarget(
    step: TutorialStep,
    anchors: Map<String, Rect>
): Pair<String, Rect>? {
    val candidates = listOfNotNull(step.resolvedAnchor, step.resolvedFallbackAnchor)
    for (anchorId in candidates) {
        val rect = anchors[anchorId] ?: continue
        if (rect.width > 0f && rect.height > 0f) {
            return anchorId to rect
        }
    }
    return null
}

@Composable
fun TutorialOverlayHost(
    onExitedToNone: () -> Unit,
    onExitedToNotebook: () -> Unit,
    viewModel: TutorialOverlayViewModel = hiltViewModel(),
    content: @Composable () -> Unit
) {
    val engine = viewModel.engine
    val uiState by engine.uiState.collectAsState()
    val simulatedNotice by TutorialNotebook.simulatedNotice.collectAsState()
    val scope = rememberCoroutineScope()
    val controller = remember(engine) {
        TutorialOverlayController(onScreenVisibilityChanged = engine::setScreenVisible)
    }

    var hostBounds by remember { mutableStateOf(Rect.Zero) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val runTutorialAction: (suspend () -> Unit) -> Unit = { action ->
        scope.launch(Dispatchers.Main.immediate) {
            try {
                action()
            } catch (error: Exception) {
                errorMessage = error.message ?: "The tutorial action failed."
            }
        }
    }

    CompositionLocalProvider(LocalTutorialOverlay provides controller) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coordinates ->
                    if (coordinates.isAttached) {
                        hostBounds = coordinates.boundsInRoot()
                    }
                }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (uiState.isTutorialContextActive) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tutorialNotebookBanner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = "Tutorial notebook: changes here are not saved to your data",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { showResetConfirm = true },
                                modifier = Modifier.testTag("tutorialBannerResetButton")
                            ) {
                                Text("Reset Tutorial")
                            }
                            TextButton(
                                onClick = { showExitConfirm = true },
                                modifier = Modifier.testTag("tutorialBannerExitButton")
                            ) {
                                Text("Exit")
                            }
                        }
                    }

                    simulatedNotice?.let { notice ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("simulatedTutorialNoticeBanner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = notice,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics { liveRegion = LiveRegionMode.Polite }
                                )
                                TextButton(onClick = { TutorialNotebook.consumeSimulatedNotice() }) {
                                    Text("OK")
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .let { mod ->
                            if (uiState.isTutorialContextActive) {
                                mod.consumeWindowInsets(WindowInsets.statusBars)
                            } else {
                                mod
                            }
                        }
                ) {
                    content()
                }
            }

            val activeTutorial = uiState.activeTutorial
            val currentStep = uiState.currentStep
            if (uiState.isShowingOverlay && activeTutorial != null && currentStep != null) {
                val resolvedTarget = resolveTutorialAnchorTarget(currentStep, controller.anchors)
                val anchorRect = resolvedTarget?.second

                val highlightColor = MaterialTheme.colorScheme.primary
                if (anchorRect != null && hostBounds.width > 0f && hostBounds.height > 0f) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val pad = 4.dp.toPx()
                        val left = (anchorRect.left - hostBounds.left - pad).coerceAtLeast(0f)
                        val top = (anchorRect.top - hostBounds.top - pad).coerceAtLeast(0f)
                        val width = (anchorRect.width + pad * 2f).coerceAtMost(size.width - left)
                        val height = (anchorRect.height + pad * 2f).coerceAtMost(size.height - top)
                        val corner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                        drawRoundRect(
                            color = highlightColor.copy(alpha = 0.12f),
                            topLeft = Offset(left, top),
                            size = Size(width, height),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = highlightColor,
                            topLeft = Offset(left, top),
                            size = Size(width, height),
                            cornerRadius = corner,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }

                val isBottomTabAnchor = resolvedTarget?.first?.startsWith("tab.") == true
                val placeAtTop = !isBottomTabAnchor &&
                    anchorRect != null &&
                    hostBounds.height > 0f &&
                    (anchorRect.center.y - hostBounds.top) > hostBounds.height * 0.55f

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .then(
                            if (placeAtTop) {
                                Modifier.statusBarsPadding().padding(top = 64.dp)
                            } else {
                                Modifier.navigationBarsPadding().padding(bottom = 92.dp)
                            }
                        ),
                    contentAlignment = if (placeAtTop) Alignment.TopCenter else Alignment.BottomCenter
                ) {
                    TutorialCalloutCard(
                        tutorial = activeTutorial,
                        step = currentStep,
                        stepIndex = uiState.currentStepIndex,
                        onBack = engine::goBack,
                        onSkip = engine::skipStep,
                        onCompleteManual = engine::completeManualStep,
                        onExit = { showExitConfirm = true }
                    )
                }
            }
        }
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("Leave the tutorial?") },
            text = { Text("Your progress is kept.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirm = false
                        runTutorialAction {
                            val restored = engine.exitPartWay()
                            if (restored is ActiveContext.None) {
                                onExitedToNone()
                            } else {
                                onExitedToNotebook()
                            }
                        }
                    },
                    modifier = Modifier.testTag("confirmExitTutorialButton")
                ) {
                    Text("Leave")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) {
                    Text("Stay")
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset the tutorial?") },
            text = {
                Text("This deletes everything you changed in the tutorial notebook and clears tutorial progress. Your own data is not affected.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        runTutorialAction { engine.resetAll() }
                    },
                    modifier = Modifier.testTag("confirmResetTutorialButton")
                ) {
                    Text("Reset", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    uiState.completedDialogTutorial?.let { finished ->
        val nextTutorial = uiState.nextUncompletedTutorial
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            title = {
                Text(
                    text = "Tutorial complete",
                    modifier = Modifier.testTag("tutorialCompleteTitle")
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("You finished \"${finished.title}\". What would you like to do next?")
                    if (nextTutorial != null) {
                        Button(
                            onClick = { runTutorialAction { engine.finishStartNextTutorial() } },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("tutorialFinishStartNextButton")
                        ) {
                            Text("Start next tutorial: ${nextTutorial.title}")
                        }
                    }
                    OutlinedButton(
                        onClick = engine::finishKeepExploring,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("tutorialFinishKeepExploringButton")
                    ) {
                        Text("Keep exploring")
                    }
                    Button(
                        onClick = {
                            runTutorialAction {
                                val restored = engine.finishBackToNotebook()
                                if (restored is ActiveContext.None) {
                                    onExitedToNone()
                                } else {
                                    onExitedToNotebook()
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("tutorialFinishBackToNotebookButton")
                    ) {
                        Text("Back to my notebook")
                    }
                }
            },
            confirmButton = {}
        )
    }

    errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { errorMessage = null },
            title = { Text("Tutorial Error") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { errorMessage = null }) { Text("OK") }
            }
        )
    }
}

@Composable
private fun TutorialCalloutCard(
    tutorial: TutorialDefinition,
    step: TutorialStep,
    stepIndex: Int,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onCompleteManual: () -> Unit,
    onExit: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .testTag("tutorialCalloutCard")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tutorial.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Step ${stepIndex + 1} of ${tutorial.steps.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("tutorialStepCounter")
                )
            }
            Text(
                text = step.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .testTag("tutorialStepTitle")
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            Text(
                text = step.resolvedBody,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .testTag("tutorialStepBody")
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(
                    onClick = onBack,
                    enabled = stepIndex > 0,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("tutorialBackButton")
                ) {
                    Text("Back")
                }
                Spacer(modifier = Modifier.weight(1f))
                if (step.completion is TutorialCompletion.Manual) {
                    Button(
                        onClick = onCompleteManual,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("tutorialNextButton")
                    ) {
                        Text(if (stepIndex + 1 == tutorial.steps.size) "Finish" else "Next")
                    }
                } else {
                    TextButton(
                        onClick = onSkip,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("tutorialSkipButton")
                    ) {
                        Text("Skip step")
                    }
                }
                TextButton(
                    onClick = onExit,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("tutorialExitButton")
                ) {
                    Text("Exit")
                }
            }
        }
    }
}
