package info.proteo.cupcakelims.session.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val sketchDataJson = Json { encodeDefaults = true }

@Serializable
data class SketchPoint(val x: Double, val y: Double)

@Serializable
data class SketchStroke(val points: List<SketchPoint>, val color: String, val width: Double)

@Serializable
data class SketchData(
    val width: Double,
    val height: Double,
    val strokes: List<SketchStroke>,
    val backgroundColor: String = "#ffffff",
    val timestamp: Double
)

fun encodeSketchData(data: SketchData): String = sketchDataJson.encodeToString(data)

fun decodeSketchData(json: String): SketchData = sketchDataJson.decodeFromString(json)
