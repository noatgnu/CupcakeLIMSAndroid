package info.proteo.cupcakelims.session.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import info.proteo.cupcakelims.session.data.SketchData
import info.proteo.cupcakelims.session.data.SketchPoint
import info.proteo.cupcakelims.session.data.SketchStroke
import info.proteo.cupcakelims.session.data.decodeSketchData
import info.proteo.cupcakelims.session.data.encodeSketchData

private val sketchColors = listOf(
    "#000000", "#ff0000", "#00aa00", "#0000ff",
    "#ffaa00", "#aa00ff", "#00aaaa", "#888888"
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
    var selectedColor by remember { mutableStateOf(sketchColors.first()) }
    var isEraser by remember { mutableStateOf(false) }
    var strokeWidth by remember { mutableStateOf(4.0) }
    var canvasSize by remember { mutableStateOf(Size.Zero) }

    fun activeColor(): String = if (isEraser) "eraser" else selectedColor

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text("Sketch") },
                    navigationIcon = { TextButton(onClick = onDismiss) { Text("Cancel") } },
                    actions = {
                        TextButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }, enabled = strokes.isNotEmpty()) { Text("Undo") }
                        TextButton(onClick = { strokes.clear() }, enabled = strokes.isNotEmpty()) { Text("Clear") }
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
                Row(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                    sketchColors.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .padding(2.dp)
                                .background(parseHexColor(hex))
                                .border(
                                    width = if (!isEraser && selectedColor == hex) 3.dp else 1.dp,
                                    color = if (!isEraser && selectedColor == hex) Color.Blue else Color.Gray
                                )
                                .clickable { selectedColor = hex; isEraser = false }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                    sketchWidths.forEach { w ->
                        TextButton(onClick = { strokeWidth = w }) {
                            Text(if (strokeWidth == w) "[${w.toInt()}]" else "${w.toInt()}")
                        }
                    }
                    TextButton(onClick = { isEraser = !isEraser }) { Text(if (isEraser) "[Eraser]" else "Eraser") }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                        .padding(8.dp)
                        .background(Color.White)
                        .border(1.dp, Color.Gray)
                        .testTag("sketchCanvas")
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
