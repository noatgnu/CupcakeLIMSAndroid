package info.proteo.cupcakelims.transcription.data

import info.proteo.cupcakelims.session.data.WebVTTFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptionSegmentGroupingTest {

    private fun words(vararg spec: Triple<String, Double, Double>) =
        spec.map { TranscriptionSegment(it.first, it.second, it.third) }

    @Test
    fun `no segments yields a bare header`() {
        assertEquals("WEBVTT\n", WebVTTFormatter.format(emptyList()))
    }

    @Test
    fun `a sentence ending flushes the cue`() {
        val vtt = WebVTTFormatter.format(
            words(
                Triple("Add", 0.0, 0.5),
                Triple("buffer.", 0.5, 0.5),
                Triple("Then", 1.0, 0.5),
                Triple("wait.", 1.5, 0.5)
            )
        )
        val cues = WebVTTFormatter.parse(vtt)
        assertEquals(2, cues.size)
        assertEquals("Add buffer.", cues[0].text)
        assertEquals("Then wait.", cues[1].text)
        assertEquals(0.0, cues[0].start, 1e-9)
        assertEquals(1.0, cues[0].end, 1e-9)
    }

    @Test
    fun `question and exclamation marks also end a cue`() {
        val vtt = WebVTTFormatter.format(
            words(Triple("Ready?", 0.0, 0.5), Triple("Go!", 0.5, 0.5), Triple("Next", 1.0, 0.5))
        )
        val cues = WebVTTFormatter.parse(vtt)
        assertEquals(3, cues.size)
        assertEquals("Ready?", cues[0].text)
        assertEquals("Go!", cues[1].text)
    }

    @Test
    fun `a cue flushes once it would reach six seconds`() {
        val segments = (0 until 10).map { TranscriptionSegment("word$it", it.toDouble(), 1.0) }
        val cues = WebVTTFormatter.parse(WebVTTFormatter.format(segments))
        assertTrue("expected more than one cue, got ${cues.size}", cues.size > 1)
        cues.forEach { assertTrue("cue longer than 6s: ${it.end - it.start}", it.end - it.start <= 6.0 + 1e-9) }
        assertEquals("word0 word1 word2 word3 word4 word5", cues[0].text)
    }

    @Test
    fun `trailing words without a sentence ending still flush`() {
        val cues = WebVTTFormatter.parse(
            WebVTTFormatter.format(words(Triple("dangling", 0.0, 0.5), Triple("words", 0.5, 0.5)))
        )
        assertEquals(1, cues.size)
        assertEquals("dangling words", cues[0].text)
        assertEquals(1.0, cues[0].end, 1e-9)
    }

    @Test
    fun `single cue spans the whole clip`() {
        val cues = WebVTTFormatter.parse(WebVTTFormatter.formatSingleCue("whole transcript", 12.5))
        assertEquals(1, cues.size)
        assertEquals("whole transcript", cues[0].text)
        assertEquals(0.0, cues[0].start, 1e-9)
        assertEquals(12.5, cues[0].end, 1e-9)
    }

    @Test
    fun `formatted output starts with the literal WEBVTT header`() {
        val vtt = WebVTTFormatter.format(words(Triple("hi.", 0.0, 0.5)))
        assertTrue(vtt, vtt.startsWith("WEBVTT\n\n"))
        assertTrue(vtt, vtt.contains("00:00:00.000 --> 00:00:00.500"))
    }

    @Test
    fun `vocabulary keeps first occurrence order and drops case duplicates`() {
        val terms = ProtocolTranscriptionContext.vocabulary(
            protocolTitles = listOf("Lysis Protocol", "  ", "lysis protocol"),
            sectionDescriptions = listOf("Spin at 4C"),
            reagentNames = listOf("Tris base", "Tris Base"),
            additionalContextText = null
        )
        assertEquals(listOf("Lysis Protocol", "Spin at 4C", "Tris base"), terms)
    }

    @Test
    fun `vocabulary draws on every protocol source in order`() {
        val terms = ProtocolTranscriptionContext.vocabulary(
            protocolTitles = listOf("Western Blot"),
            sectionDescriptions = listOf("Transfer"),
            reagentNames = listOf("Tris-HCl", "SDS"),
            stepDescriptions = listOf("Add 5 mL Tris-HCl to the gel", "Incubate 10 min")
        )
        assertEquals(
            listOf(
                "Western Blot",
                "Transfer",
                "Tris-HCl",
                "SDS",
                "Add 5 mL Tris-HCl to the gel",
                "Incubate 10 min"
            ),
            terms
        )
    }

    @Test
    fun `a reagent name repeated in step text is not duplicated`() {
        val terms = ProtocolTranscriptionContext.vocabulary(
            protocolTitles = emptyList(),
            sectionDescriptions = emptyList(),
            reagentNames = listOf("Tris-HCl"),
            stepDescriptions = listOf("tris-hcl")
        )
        assertEquals(listOf("Tris-HCl"), terms)
    }

    @Test
    fun `additional context is truncated to 150 characters`() {
        val long = "x".repeat(500)
        val terms = ProtocolTranscriptionContext.vocabulary(
            protocolTitles = emptyList(),
            sectionDescriptions = emptyList(),
            reagentNames = emptyList(),
            additionalContextText = long
        )
        assertEquals(1, terms.size)
        assertEquals(150, terms[0].length)
    }

    @Test
    fun `spoken language default prefers exact then language code then english`() {
        assertEquals("fr-FR", SpokenLanguages.defaultFor("fr-FR"))
        assertEquals("de-DE", SpokenLanguages.defaultFor("de-AT"))
        assertEquals("en-US", SpokenLanguages.defaultFor("sv-SE"))
    }

    @Test
    fun `engine kind wire values round trip`() {
        TranscriptionEngineKind.entries.forEach {
            assertEquals(it, TranscriptionEngineKind.fromWireValue(it.wireValue))
        }
        assertEquals(TranscriptionEngineKind.DEVICE, TranscriptionEngineKind.fromWireValue(null))
        assertEquals(TranscriptionEngineKind.DEVICE, TranscriptionEngineKind.fromWireValue("nonsense"))
    }
}
