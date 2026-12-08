package info.proteo.cupcakelims.bench.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchSLMTests {
    @Test
    fun detectsCompoundMultiEntityNarration() {
        val compound = "Used 450 microliters of lysis buffer instead of 500, pH was 7.42, starting 15 minute incubation on ice."
        assertTrue(BenchSLMNarrationExtractor.looksLikeCompoundNarration(compound))
        assertTrue(BenchSLMNarrationExtractor.looksLikeCompoundNarration("Used 500 uL of Tris instead of 250 uL"))
        assertFalse(BenchSLMNarrationExtractor.looksLikeCompoundNarration("Start timer"))
        assertFalse(BenchSLMNarrationExtractor.looksLikeCompoundNarration("Used 500 uL of lysis buffer"))
        assertFalse(BenchSLMNarrationExtractor.looksLikeCompoundNarration("Note: sample looked clear, kept on ice"))
    }

    @Test
    fun extractsReagentVariationNoteAndTimerFromReferenceNarration() {
        val narration = "Used 450 microliters of lysis buffer instead of 500, pH was 7.42, starting 15 minute incubation on ice."
        val proposal = BenchSLMNarrationExtractor.extractFallback(narration)

        assertEquals(1, proposal.reagentActions.size)
        assertEquals("lysis buffer", proposal.reagentActions[0].reagentQuery)
        assertEquals(450.0, proposal.reagentActions[0].quantity, 0.001)
        assertEquals("µL", proposal.reagentActions[0].unit)
        assertEquals("reserve", proposal.reagentActions[0].actionType)

        assertEquals(1, proposal.variations.size)
        assertTrue(proposal.variations[0].text.lowercase().contains("instead of 500"))

        assertTrue(proposal.notes.any { it.text.lowercase().contains("ph was 7.42") })
        assertEquals(1, proposal.timers.size)
        assertEquals("start", proposal.timers[0].action)
        assertTrue(proposal.timers[0].label?.lowercase()?.contains("incubation on ice") == true)
    }

    @Test
    fun decodesAndSanitizesStrictJSONWithMarkdownFences() {
        val raw = """
            Here is the structured proposal:
            ```json
            {
              "reagent_actions": [
                {"reagent_query": "Lysis Buffer", "quantity": 450, "unit": "µL", "action_type": "reserve"},
                {"reagent_query": "Invalid", "quantity": -5, "unit": "mL", "action_type": "reserve"}
              ],
              "variations": [{"text": "Used 450 uL instead of 500 uL"}, {"text": "   "}],
              "notes": [{"text": "pH was 7.42"}],
              "timers": [
                {"action": "START", "label": "incubation on ice"},
                {"action": "bogus", "label": null}
              ],
              "metadata_updates": [
                {"column_query": "organism", "value_query": "Homo sapiens"}
              ]
            }
            ```
        """.trimIndent()

        val proposal = BenchSLMProposalCodec.decodeJSON(raw)

        assertEquals(1, proposal.reagentActions.size)
        assertEquals("Lysis Buffer", proposal.reagentActions[0].reagentQuery)
        assertEquals(1, proposal.variations.size)
        assertEquals(1, proposal.notes.size)
        assertEquals(1, proposal.timers.size)
        assertEquals("start", proposal.timers[0].action)
        assertEquals("incubation on ice", proposal.timers[0].label)
        assertEquals(1, proposal.metadataUpdates.size)
        assertEquals("organism", proposal.metadataUpdates[0].columnQuery)
        assertEquals("Homo sapiens", proposal.metadataUpdates[0].valueQuery)
    }

    @Test
    fun buildsContextGroundedPromptAndRoundTripsJSON() {
        val context = BenchSLMContext(
            stepDescription = "Lyse cells on ice for 15 minutes.",
            stepReagentNames = listOf("Lysis Buffer", "Protease Inhibitor"),
            cachedStoredReagentNames = listOf("Lysis Buffer", "PBS"),
            editableMetadataColumns = listOf("organism", "instrument")
        )
        val prompt = BenchSLMProposalCodec.buildUserPrompt(
            transcript = "Used 450 uL lysis buffer, pH 7.42",
            context = context
        )
        assertTrue(prompt.contains("Lysis Buffer"))
        assertTrue(prompt.contains("organism"))
        assertTrue(prompt.contains("Used 450 uL lysis buffer, pH 7.42"))

        val proposal = BenchSLMToolProposal(
            reagentActions = listOf(BenchSLMReagentActionCall("Lysis Buffer", 450.0, "µL")),
            notes = listOf(BenchSLMNoteCall("pH 7.42"))
        )
        val encoded = BenchSLMProposalCodec.encodeJSON(proposal)
        val decoded = BenchSLMProposalCodec.decodeJSON(encoded)
        assertEquals(proposal, decoded)
    }
}
