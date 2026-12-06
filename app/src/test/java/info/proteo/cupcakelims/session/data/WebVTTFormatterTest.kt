package info.proteo.cupcakelims.session.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebVTTFormatterTest {

    @Test
    fun serializeProducesStandardWebVttHeaderAndCueTiming() {
        val cues = listOf(
            WebVTTCue(start = 0.0, end = 2.0, text = "This is a caption"),
            WebVTTCue(start = 2.0, end = 4.0, text = "editor test recording.")
        )

        val vtt = WebVTTFormatter.serialize(cues)

        assertEquals(
            "WEBVTT\n\n00:00:00.000 --> 00:00:02.000\nThis is a caption\n\n00:00:02.000 --> 00:00:04.000\neditor test recording.\n\n",
            vtt
        )
    }

    @Test
    fun parseReadsCuesFromStandardWebVttText() {
        val vtt = "WEBVTT\n\n00:00:00.000 --> 00:00:02.000\nThis is a caption\n\n00:00:02.000 --> 00:00:04.000\neditor test recording.\n\n"

        val cues = WebVTTFormatter.parse(vtt)

        assertEquals(2, cues.size)
        assertEquals(0.0, cues[0].start, 0.0001)
        assertEquals(2.0, cues[0].end, 0.0001)
        assertEquals("This is a caption", cues[0].text)
        assertEquals(2.0, cues[1].start, 0.0001)
        assertEquals(4.0, cues[1].end, 0.0001)
        assertEquals("editor test recording.", cues[1].text)
    }

    @Test
    fun parseSkipsWebVttHeaderAndNoteLines() {
        val vtt = "WEBVTT\n\nNOTE this is a comment\n\n00:00:01.500 --> 00:00:03.250\nHello world\n\n"

        val cues = WebVTTFormatter.parse(vtt)

        assertEquals(1, cues.size)
        assertEquals(1.5, cues[0].start, 0.0001)
        assertEquals(3.25, cues[0].end, 0.0001)
    }

    @Test
    fun parseHandlesHourComponentInTimestamp() {
        val vtt = "WEBVTT\n\n01:02:03.500 --> 01:02:05.000\nLong recording\n\n"

        val cues = WebVTTFormatter.parse(vtt)

        val expectedStart = 1 * 3600.0 + 2 * 60.0 + 3.5
        val expectedEnd = 1 * 3600.0 + 2 * 60.0 + 5.0
        assertEquals(expectedStart, cues[0].start, 0.0001)
        assertEquals(expectedEnd, cues[0].end, 0.0001)
    }

    @Test
    fun roundTripsThroughParseAndSerialize() {
        val original = listOf(
            WebVTTCue(start = 0.0, end = 1.75, text = "First cue"),
            WebVTTCue(start = 1.75, end = 3.2, text = "Second cue\nwith a newline")
        )

        val vtt = WebVTTFormatter.serialize(original)
        val parsed = WebVTTFormatter.parse(vtt)

        assertEquals(original.map { it.start }, parsed.map { it.start })
        assertEquals(original.map { it.end }, parsed.map { it.end })
        assertEquals(original.map { it.text }, parsed.map { it.text })
    }

    @Test
    fun extractPlainTextStripsHeaderAndTimestampLines() {
        val vtt = "WEBVTT\n\n00:00:00.000 --> 00:00:02.000\nThis is a caption\n\n00:00:02.000 --> 00:00:04.000\neditor test recording.\n\n"

        val plainText = WebVTTFormatter.extractPlainText(vtt)

        assertEquals("This is a caption editor test recording.", plainText)
    }

    @Test
    fun emptyCueListSerializesToJustHeader() {
        val vtt = WebVTTFormatter.serialize(emptyList())

        assertTrue(vtt.startsWith("WEBVTT"))
        assertTrue(WebVTTFormatter.parse(vtt).isEmpty())
    }
}
