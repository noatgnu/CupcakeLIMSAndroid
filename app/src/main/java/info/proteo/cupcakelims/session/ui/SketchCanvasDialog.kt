package info.proteo.cupcakelims.session.ui

import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import info.proteo.cupcakelims.bench.data.AccessibleTapTargetMetrics
import info.proteo.cupcakelims.bench.data.BenchCommandTrigger
import info.proteo.cupcakelims.session.data.SketchData
import info.proteo.cupcakelims.session.data.SketchPoint
import info.proteo.cupcakelims.session.data.SketchStroke
import info.proteo.cupcakelims.session.data.decodeSketchData
import info.proteo.cupcakelims.session.data.encodeSketchData
import info.proteo.cupcakelims.ui.theme.LocalBenchInputConfig
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort

private val sketchColors = listOf(
    "#000000" to "Black",
    "#ff0000" to "Red",
    "#00aa00" to "Green",
    "#0000ff" to "Blue",
    "#ffaa00" to "Orange",
    "#aa00ff" to "Purple",
    "#00aaaa" to "Teal",
    "#888888" to "Gray"
)
private val sketchWidths = listOf(1.0, 2.0, 4.0, 8.0, 12.0)

private fun parseHexColor(hex: String): Color = when (hex) {
    "eraser" -> Color.White
    else -> runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Black)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SketchCanvasDialog(onSave: (ByteArray) -> Unit, onDismiss: () -> Unit) {
    val strokes = remember { mutableStateListOf<SketchStroke>() }
    var currentPoints by remember { mutableStateOf<List<SketchPoint>>(emptyList()) }
    var selectedColor by remember { mutableStateOf(sketchColors.first().first) }
    var isEraser by remember { mutableStateOf(false) }
    var strokeWidth by remember { mutableStateOf(4.0) }
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    var isConfirmingClear by remember { mutableStateOf(false) }
    val largerTapTargets = LocalReadingComfort.current.largerTapTargets
    val benchInputConfig = LocalBenchInputConfig.current
    val latestBenchInputConfig by rememberUpdatedState(benchInputConfig)
    val minTapDp = AccessibleTapTargetMetrics.minimumTouchDp(largerTapTargets).dp

    fun activeColor(): String = if (isEraser) "eraser" else selectedColor

    fun handleClearConfirmationKey(native: KeyEvent): Boolean {
        if (!isConfirmingClear || native.action != KeyEvent.ACTION_DOWN) return false
        val isGamepadSource =
            (native.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (native.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        val trigger = latestBenchInputConfig.resolveKeyEvent(
            keyCode = native.keyCode,
            isCtrlPressed = native.isCtrlPressed,
            isAltPressed = native.isAltPressed,
            isMetaPressed = native.isMetaPressed,
            isGamepadSource = isGamepadSource,
            isTextFieldFocused = false
        )
        return when (trigger) {
            BenchCommandTrigger.CONFIRM -> {
                strokes.clear()
                isConfirmingClear = false
                true
            }
            BenchCommandTrigger.CANCEL -> {
                isConfirmingClear = false
                true
            }
            else -> false
        }
    }

    DisposableEffect(isConfirmingClear) {
        if (!isConfirmingClear) {
            onDispose {}
        } else {
            val handler: (KeyEvent) -> Boolean = { handleClearConfirmationKey(it) }
            ActivityKeyShortcuts.register(handler)
            onDispose { ActivityKeyShortcuts.unregister(handler) }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) false
                    else handleClearConfirmationKey(keyEvent.nativeKeyEvent)
                },
            topBar = {
                TopAppBar(
                    title = { Text("Sketch") },
                    navigationIcon = { TextButton(onClick = onDismiss) { Text("Cancel") } },
                    actions = {
                        TextButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }, enabled = strokes.isNotEmpty()) { Text("Undo") }
                        TextButton(
                            onClick = { isConfirmingClear = true },
                            enabled = strokes.isNotEmpty(),
                            modifier = Modifier.testTag("sketchClearButton")
                        ) { Text("Clear") }
                        TextButton(
                            onClick = {
                                val data = SketchData(
                                    width = canvasSize.width.toDouble(),
                                    height = canvasSize.height.toDouble(),
                                    strokes = strokes.toList(),
                                    timestamp = System.currentTimeMillis().toDouble()
                                )
                                onSave(encodeSketchData(data).toByteArray())
                            },
                            enabled = strokes.isNotEmpty()
                        ) { Text("Save") }
                    }
                )
            }
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (isConfirmingClear) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("sketchClearConfirmationBanner"),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFFFF3CD),
                        border = BorderStroke(1.5.dp, Color(0xFF8A5A00))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Clear the entire sketch? This can't be undone.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF4A3200),
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        strokes.clear()
                                        isConfirmingClear = false
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = minTapDp)
                                        .testTag("confirmClearSketchButton")
                                ) {
                                    Text("Clear Sketch")
                                }
                                OutlinedButton(
                                    onClick = { isConfirmingClear = false },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = minTapDp)
                                        .testTag("cancelClearSketchButton")
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    sketchColors.forEach { (hex, name) ->
                        val isSelected = !isEraser && selectedColor == hex
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { selectedColor = hex; isEraser = false }
                                )
                                .semantics { contentDescription = "$name pen color" }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .background(parseHexColor(hex))
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray
                                    )
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    sketchWidths.forEach { w ->
                        val isSelected = strokeWidth == w
                        val widthLabel = "${w.toInt()}"
                        val buttonModifier = Modifier
                            .padding(end = 4.dp)
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = { strokeWidth = w }
                            )
                            .semantics { contentDescription = "Stroke width ${w.toInt()}" }
                        if (isSelected) {
                            FilledTonalButton(onClick = { strokeWidth = w }, modifier = buttonModifier) {
                                Text(widthLabel)
                            }
                        } else {
                            TextButton(onClick = { strokeWidth = w }, modifier = buttonModifier) {
                                Text(widthLabel)
                            }
                        }
                    }
                    val eraserModifier = Modifier
                        .toggleable(
                            value = isEraser,
                            role = Role.Switch,
                            onValueChange = { isEraser = it }
                        )
                    if (isEraser) {
                        FilledTonalButton(onClick = { isEraser = !isEraser }, modifier = eraserModifier) {
                            Text("Eraser")
                        }
                    } else {
                        TextButton(onClick = { isEraser = !isEraser }, modifier = eraserModifier) {
                            Text("Eraser")
                        }
                    }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                        .padding(8.dp)
                        .background(Color.White)
                        .border(1.dp, Color.Gray)
                        .testTag("sketchCanvas")
                        .semantics { contentDescription = "Sketch drawing canvas, ${strokes.size} strokes" }
                        .pointerInput(selectedColor, isEraser, strokeWidth) {
                            detectDragGestures(
                                onDragStart = { offset -> currentPoints = listOf(SketchPoint(offset.x.toDouble(), offset.y.toDouble())) },
                                onDrag = { change, _ ->
                                    currentPoints = currentPoints + SketchPoint(change.position.x.toDouble(), change.position.y.toDouble())
                                },
                                onDragEnd = {
                                    if (currentPoints.size > 1) {
                                        strokes.add(SketchStroke(points = currentPoints, color = activeColor(), width = strokeWidth))
                                    }
                                    currentPoints = emptyList()
                                }
                            )
                        }
                ) {
                    canvasSize = size
                    (strokes + listOfNotNull(
                        if (currentPoints.size > 1) SketchStroke(currentPoints, activeColor(), strokeWidth) else null
                    )).forEach { stroke ->
                        if (stroke.points.size < 2) return@forEach
                        val path = androidx.compose.ui.graphics.Path()
                        path.moveTo(stroke.points[0].x.toFloat(), stroke.points[0].y.toFloat())
                        for (i in 1 until stroke.points.size) {
                            path.lineTo(stroke.points[i].x.toFloat(), stroke.points[i].y.toFloat())
                        }
                        drawPath(
                            path = path,
                            color = parseHexColor(stroke.color),
                            style = Stroke(width = stroke.width.toFloat() * 2, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }

                Text(
                    "${strokes.size} stroke(s)",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SketchPreviewDialog(sketchJson: String?, errorMessage: String?, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text("Sketch") },
                    navigationIcon = { TextButton(onClick = onDismiss) { Text("Close") } }
                )
            }
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                val data = remember(sketchJson) { sketchJson?.let { runCatching { decodeSketchData(it) }.getOrNull() } }
                when {
                    errorMessage != null -> Text(
                        errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                    sketchJson != null && data == null -> Text(
                        "Unable to parse sketch data.",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                    data != null -> Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(400.dp)
                            .padding(8.dp)
                            .background(parseHexColor(data.backgroundColor))
                            .border(1.dp, Color.Gray)
                            .semantics { contentDescription = "Sketch preview, ${data.strokes.size} strokes" }
                    ) {
                        val scaleX = if (data.width > 0) size.width / data.width.toFloat() else 1f
                        val scaleY = if (data.height > 0) size.height / data.height.toFloat() else 1f
                        data.strokes.forEach { stroke ->
                            if (stroke.points.size < 2) return@forEach
                            val path = androidx.compose.ui.graphics.Path()
                            path.moveTo(stroke.points[0].x.toFloat() * scaleX, stroke.points[0].y.toFloat() * scaleY)
                            for (i in 1 until stroke.points.size) {
                                path.lineTo(stroke.points[i].x.toFloat() * scaleX, stroke.points[i].y.toFloat() * scaleY)
                            }
                            drawPath(
                                path = path,
                                color = parseHexColor(stroke.color),
                                style = Stroke(width = stroke.width.toFloat() * 2, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                    else -> Text("Loading…", modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
}
