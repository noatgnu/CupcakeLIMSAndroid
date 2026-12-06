package info.proteo.cupcakelims.session.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SketchDataTest {

    @Test
    fun encodesWithCamelCaseKeysAndDefaultWhiteBackground() {
        val data = SketchData(
            width = 300.0,
            height = 400.0,
            strokes = listOf(
                SketchStroke(points = listOf(SketchPoint(1.0, 2.0), SketchPoint(3.0, 4.0)), color = "#000000", width = 4.0)
            ),
            timestamp = 1754000000000.0
        )

        val json = encodeSketchData(data)

        assertTrue(json.contains("\"width\":300.0"))
        assertTrue(json.contains("\"height\":400.0"))
        assertTrue(json.contains("\"backgroundColor\":\"#ffffff\""))
        assertTrue(json.contains("\"timestamp\":1.754E12") || json.contains("\"timestamp\":1754000000000.0"))
        assertTrue(json.contains("\"points\":[{\"x\":1.0,\"y\":2.0},{\"x\":3.0,\"y\":4.0}]"))
        assertTrue(json.contains("\"color\":\"#000000\""))
    }

    @Test
    fun encodesEraserStrokeWithLiteralSentinelColor() {
        val data = SketchData(
            width = 100.0,
            height = 100.0,
            strokes = listOf(SketchStroke(points = listOf(SketchPoint(0.0, 0.0), SketchPoint(1.0, 1.0)), color = "eraser", width = 8.0)),
            timestamp = 0.0
        )

        val json = encodeSketchData(data)

        assertTrue(json.contains("\"color\":\"eraser\""))
    }

    @Test
    fun roundTripsThroughDecoding() {
        val original = SketchData(
            width = 250.0,
            height = 150.0,
            strokes = listOf(
                SketchStroke(points = listOf(SketchPoint(5.0, 6.0), SketchPoint(7.0, 8.0)), color = "#ff0000", width = 2.0),
                SketchStroke(points = listOf(SketchPoint(9.0, 10.0), SketchPoint(11.0, 12.0)), color = "eraser", width = 12.0)
            ),
            timestamp = 1754000123456.0
        )

        val json = encodeSketchData(original)
        val decoded = decodeSketchData(json)

        assertEquals(original, decoded)
    }

    @Test
    fun defaultBackgroundColorIsWhiteWhenOmittedOnDecode() {
        val json = """{"width":10.0,"height":10.0,"strokes":[],"timestamp":0.0}"""

        val decoded = decodeSketchData(json)

        assertEquals("#ffffff", decoded.backgroundColor)
    }
}
