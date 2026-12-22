package info.proteo.cupcakelims.bench.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchCommandParserTest {

    @Test
    fun parsesSafetyCommands() {
        assertEquals(BenchCommand.Confirm, BenchCommandParser.parse("Confirm"))
        assertEquals(BenchCommand.Confirm, BenchCommandParser.parse("yes confirm."))
        assertEquals(BenchCommand.Confirm, BenchCommandParser.parse("approve"))
        assertEquals(BenchCommand.Cancel, BenchCommandParser.parse("Cancel!"))
        assertEquals(BenchCommand.Cancel, BenchCommandParser.parse("never mind"))
        assertEquals(BenchCommand.Cancel, BenchCommandParser.parse("abort"))
        assertEquals(BenchCommand.UndoLast, BenchCommandParser.parse("Undo last"))
        assertEquals(BenchCommand.UndoLast, BenchCommandParser.parse("undo"))
    }

    @Test
    fun parsesNavigationAndReadbackCommands() {
        assertEquals(BenchCommand.NextStep, BenchCommandParser.parse("Next step"))
        assertEquals(BenchCommand.NextStep, BenchCommandParser.parse("next."))
        assertEquals(BenchCommand.PreviousStep, BenchCommandParser.parse("Previous step"))
        assertEquals(BenchCommand.PreviousStep, BenchCommandParser.parse("go back"))
        assertEquals(BenchCommand.GoToStep(4), BenchCommandParser.parse("Go to step 4"))
        assertEquals(BenchCommand.GoToStep(3), BenchCommandParser.parse("jump to step three"))
        assertEquals(BenchCommand.GoToStep(12), BenchCommandParser.parse("step 12"))
        assertEquals(BenchCommand.ReadStep, BenchCommandParser.parse("Read step"))
        assertEquals(BenchCommand.ReadReagents, BenchCommandParser.parse("Read reagents"))
    }

    @Test
    fun parsesTimerCommands() {
        assertEquals(BenchCommand.StartTimer, BenchCommandParser.parse("Start timer"))
        assertEquals(BenchCommand.StartTimer, BenchCommandParser.parse("start step timer"))
        assertEquals(BenchCommand.StartTimer, BenchCommandParser.parse("resume the timer"))
        assertEquals(BenchCommand.StopTimer, BenchCommandParser.parse("Stop timer"))
        assertEquals(BenchCommand.StopTimer, BenchCommandParser.parse("Pause timer"))
        assertEquals(BenchCommand.ResetTimer, BenchCommandParser.parse("Reset timer"))
        assertEquals(BenchCommand.Unknown("Set 15 minute timer"), BenchCommandParser.parse("Set 15 minute timer"))
    }

    @Test
    fun parsesMediaNoteAndVariationCommands() {
        assertEquals(BenchCommand.TakePhoto, BenchCommandParser.parse("Take photo"))
        assertEquals(BenchCommand.RecordAudio, BenchCommandParser.parse("Record audio"))
        assertEquals(
            BenchCommand.AddNote("pellets lysed cleanly on ice"),
            BenchCommandParser.parse("Note: pellets lysed cleanly on ice.")
        )
        assertEquals(
            BenchCommand.AddNote("supernatant was clear"),
            BenchCommandParser.parse("Add note supernatant was clear")
        )
        assertEquals(
            BenchCommand.AddVariation("incubated 25 minutes instead of 20"),
            BenchCommandParser.parse("Variation: incubated 25 minutes instead of 20")
        )
    }

    @Test
    fun parsesReagentDeductionsAndMetadataAndMolarity() {
        assertEquals(
            BenchCommand.DeductReagent(20.0, "µg", "Trypsin Gold"),
            BenchCommandParser.parse("Used 20 micrograms of Trypsin Gold")
        )
        assertEquals(
            BenchCommand.DeductReagent(200.0, "µL", "RIPA buffer"),
            BenchCommandParser.parse("Deduct 200 microliters of RIPA buffer")
        )
        assertEquals(
            BenchCommand.DeductReagent(5.0, "mL", "acetonitrile"),
            BenchCommandParser.parse("Reserve 5 mL acetonitrile")
        )
        assertEquals(
            BenchCommand.SetMetadata("instrument", "Orbitrap Velos"),
            BenchCommandParser.parse("Set instrument to Orbitrap Velos")
        )
        assertEquals(
            BenchCommand.SetMetadata("tool metadata", "SDRF tool version"),
            BenchCommandParser.parse("Update tool metadata to SDRF tool version")
        )
        assertEquals(
            BenchCommand.CalculateMolarity(50.0, "mM", 100.0, "mL", "Tris"),
            BenchCommandParser.parse("Molarity 50 millimolar Tris in 100 milliliters")
        )
        assertEquals(
            BenchCommand.CalculateMolarity(100.0, "µM", 500.0, "µL", "EDTA"),
            BenchCommandParser.parse("Molarity 100 uM in 500 uL of EDTA")
        )
    }

    @Test
    fun confirmationFlagsAndUnknownFallback() {
        assertFalse(BenchCommand.NextStep.requiresConfirmation)
        assertFalse(BenchCommand.StartTimer.requiresConfirmation)
        assertTrue(BenchCommand.ResetTimer.requiresConfirmation)
        assertFalse(BenchCommand.ToggleStepComplete(true).requiresConfirmation)
        assertFalse(BenchCommand.MarkReagentDone(null).requiresConfirmation)
        assertFalse(BenchCommand.ToggleFocusMode(true).requiresConfirmation)
        assertTrue(BenchCommand.DeductReagent(20.0, "µg", "Trypsin").requiresConfirmation)
        assertTrue(BenchCommand.SetMetadata("instrument", "Velos").requiresConfirmation)
        assertTrue(BenchCommand.AddVariation("25 min").requiresConfirmation)
        assertEquals(BenchCommand.Unknown("hello bench"), BenchCommandParser.parse("hello bench"))
    }

    @Test
    fun parsesChecklistAndFocusCommands() {
        assertEquals(BenchCommand.ToggleStepComplete(true), BenchCommandParser.parse("Check off step"))
        assertEquals(BenchCommand.ToggleStepComplete(true), BenchCommandParser.parse("Mark step done"))
        assertEquals(BenchCommand.ToggleStepComplete(false), BenchCommandParser.parse("Uncheck step"))
        assertEquals(BenchCommand.ToggleStepComplete(false), BenchCommandParser.parse("Mark step not done"))
        assertEquals(BenchCommand.ToggleStepComplete(null), BenchCommandParser.parse("Toggle step"))
        assertEquals(BenchCommand.MarkReagentDone(null), BenchCommandParser.parse("Mark reagent done"))
        assertEquals(BenchCommand.MarkReagentDone(null), BenchCommandParser.parse("Check off reagent"))
        assertEquals(BenchCommand.MarkReagentDone("LB Broth"), BenchCommandParser.parse("Mark LB Broth done"))
        assertEquals(BenchCommand.MarkReagentDone("Kanamycin"), BenchCommandParser.parse("Check off Kanamycin"))
        assertEquals(BenchCommand.Unknown("Check step 3 done"), BenchCommandParser.parse("Check step 3 done"))
        assertEquals(BenchCommand.Unknown("Mark step 2 complete"), BenchCommandParser.parse("Mark step 2 complete"))
        assertEquals(BenchCommand.Unknown("Check off step 1"), BenchCommandParser.parse("Check off step 1"))
        assertEquals(BenchCommand.ToggleFocusMode(null), BenchCommandParser.parse("Focus mode"))
        assertEquals(BenchCommand.ToggleFocusMode(true), BenchCommandParser.parse("Enter focus mode"))
        assertEquals(BenchCommand.ToggleFocusMode(false), BenchCommandParser.parse("Exit focus mode"))
        assertEquals(BenchCommand.ToggleFocusMode(false), BenchCommandParser.parse("Leave focus mode"))
    }

    @Test
    fun parsesBLESensorCommands() {
        assertEquals(BenchCommand.ConnectSensor(null), BenchCommandParser.parse("Connect sensor"))
        assertEquals(BenchCommand.ConnectSensor("balance"), BenchCommandParser.parse("Connect balance"))
        assertEquals(BenchCommand.ConnectSensor("ph meter"), BenchCommandParser.parse("Pair pH meter"))
        assertEquals(BenchCommand.LogSensorReading, BenchCommandParser.parse("Log sensor reading"))
        assertEquals(BenchCommand.LogSensorReading, BenchCommandParser.parse("Save sensor reading"))
    }

    @Test
    fun resolvesFuzzyEntitiesAndMolarityMass() {
        val reagents = listOf(
            BenchReagentCandidate("r1", "Trypsin Gold (MS Grade)", 23300.0, 80.0, "µg"),
            BenchReagentCandidate("r2", "RIPA Lysis Buffer", null, 50.0, "mL")
        )
        assertEquals("r1", BenchEntityResolver.bestReagentMatch("Trypsin Gold", reagents)?.clientId)
        assertEquals("r1", BenchEntityResolver.bestReagentMatch("trypsin", reagents)?.clientId)
        assertNull(BenchEntityResolver.bestReagentMatch("completely unrelated", reagents))

        val columns = listOf(
            BenchMetadataColumnCandidate(1L, "comment[instrument]", "comment[instrument]", "ms_unique_vocabularies"),
            BenchMetadataColumnCandidate(2L, "comment[tool metadata]", "comment[tool metadata]", null)
        )
        assertEquals(1L, BenchEntityResolver.bestColumnMatch("instrument", columns)?.serverId)
        assertEquals(2L, BenchEntityResolver.bestColumnMatch("tool metadata", columns)?.serverId)

        val favs = listOf(BenchFavouriteCandidate("comment[tool metadata]", "lesSDRF v0.1.0", "SDRF tool version"))
        val onto = listOf(BenchOntologyCandidate("LTQ Orbitrap Velos", "NT=LTQ Orbitrap Velos;AC=MS:1001742"))

        val (favValue, favSource) = BenchEntityResolver.resolveMetadataValue("SDRF tool version", "comment[tool metadata]", favs, emptyList())
        assertEquals("lesSDRF v0.1.0", favValue)
        assertEquals("favourite", favSource)

        val (ontoValue, ontoSource) = BenchEntityResolver.resolveMetadataValue("Orbitrap Velos", "comment[instrument]", favs, onto)
        assertEquals("NT=LTQ Orbitrap Velos;AC=MS:1001742", ontoValue)
        assertEquals("ontology", ontoSource)

        val mass = BenchEntityResolver.calculateMolarityMass(50.0, "mM", 100.0, "mL", 121.14, "Tris")
        assertNotNull(mass)
        assertEquals("mg", mass!!.displayUnit)
        assertEquals(605.7, mass.displayValue, 0.1)
    }

    @Test
    fun buildsDeduplicatedVocabulary() {
        val vocab = BenchContextualVocabulary.build(
            protocolTerms = listOf("HEp-3 Cell Lysis", "Trypsin Gold"),
            storedReagentNames = listOf("Trypsin Gold", "RIPA Buffer"),
            favouriteDisplayNames = listOf("SDRF tool version")
        )
        assertTrue(vocab.contains("Next step"))
        assertTrue(vocab.contains("Check off step"))
        assertTrue(vocab.contains("Mark reagent done"))
        assertTrue(vocab.contains("Focus mode"))
        assertTrue(vocab.contains("SDRF tool version"))
        assertEquals(1, vocab.count { it.equals("Trypsin Gold", ignoreCase = true) })
    }

    @Test
    fun contextualVocabularyKeepsCommandsAndCapsAtOneHundred() {
        val vocab = BenchContextualVocabulary.build(
            protocolTerms = (0 until 200).map { "Protocol$it" },
            storedReagentNames = listOf("Stored reagent"),
            favouriteDisplayNames = emptyList()
        )
        assertEquals(100, vocab.size)
        assertTrue(BenchContextualVocabulary.staticCommandTerms.all { it in vocab })
        assertTrue("Protocol0" in vocab)
        assertTrue("Stored reagent" !in vocab)
    }
}
