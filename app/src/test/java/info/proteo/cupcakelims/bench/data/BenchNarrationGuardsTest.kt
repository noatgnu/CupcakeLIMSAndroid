package info.proteo.cupcakelims.bench.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchNarrationGuardsTest {
    @Test
    fun convertsBetweenUnitsOfTheSameKindOnly() {
        assertEquals(0.45, BenchUnitConverter.convert(450.0, "µL", "mL"))
        assertEquals(500.0, BenchUnitConverter.convert(0.5, "ml", "ul"))
        assertEquals(2000.0, BenchUnitConverter.convert(2.0, "mg", "µg"))
        assertEquals(5.0, BenchUnitConverter.convert(5.0, "units", "U"))
        assertEquals(2.0, BenchUnitConverter.convert(2.0, "Vial", "vial"))
        assertNull(BenchUnitConverter.convert(5.0, "µg", "mL"))
        assertNull(BenchUnitConverter.convert(5.0, "mL", "bottle"))
        assertNull(BenchUnitConverter.convert(5.0, "mM", "µM"))
        assertNull(BenchUnitConverter.convert(2.0, "", ""))
    }

    @Test
    fun negatedTimerCommandsAreDroppedUnlessAlsoAffirmed() {
        val start = BenchSLMToolProposal(timers = listOf(BenchSLMTimerCall("start")))
        assertTrue(BenchNarrationGuards.apply(start, "Added the beads, don’t start the timer yet").timers.isEmpty())
        assertTrue(
            BenchNarrationGuards.apply(BenchSLMToolProposal(timers = listOf(BenchSLMTimerCall("stop"))), "pH was 7.4, do not stop the timer")
                .timers.isEmpty()
        )
        assertEquals(
            listOf("start"),
            BenchNarrationGuards.apply(start, "Don't start the timer yet; then start the timer after mixing").timers.map { it.action }
        )
        assertEquals(1, BenchNarrationGuards.apply(start, "Used 5 mL of PBS, starting 10 minute incubation, not on ice").timers.size)
        assertTrue(BenchSLMNarrationExtractor.extractFallback("Used 5 mL of PBS, don't start the timer").timers.isEmpty())
    }

    @Test
    fun spokenTimerDurationIsKept() {
        val fallback = BenchSLMNarrationExtractor.extractFallback("Used 450 microliters of lysis buffer, starting 15 minute incubation on ice")
        assertEquals(900, fallback.timers.first().durationSeconds)
        val start = BenchSLMToolProposal(timers = listOf(BenchSLMTimerCall("start")))
        assertEquals(7200, BenchNarrationGuards.apply(start, "Mixed gently, incubating for two hours at room temperature").timers.first().durationSeconds)
        assertNull(BenchNarrationGuards.apply(start, "Mixed gently, start the timer").timers.first().durationSeconds)
        assertEquals(30, BenchNarrationGuards.durationSeconds("spun for 30 seconds"))
        assertNull(BenchNarrationGuards.durationSeconds("added 5 mL of PBS"))
    }

    @Test
    fun addOnlyRestocksWhenTheNarrationSaysSo() {
        val added = BenchSLMToolProposal(reagentActions = listOf(BenchSLMReagentActionCall("PBS", 5.0, "mL", "add")))
        assertEquals("reserve", BenchNarrationGuards.apply(added, "Added 5 mL of PBS to the lysate, pH 7.4").reagentActions.first().actionType)
        assertEquals("add", BenchNarrationGuards.apply(added, "Restocked 500 mL of PBS, new bottle on the shelf").reagentActions.first().actionType)
    }

    @Test
    fun timerDurationSurvivesJsonRoundTrip() {
        val decoded = BenchSLMProposalCodec.decodeJSON("""{"timers":[{"action":"start","label":"on ice","duration_seconds":600}]}""")
        assertEquals(600, decoded.timers.first().durationSeconds)
        val stop = BenchSLMProposalCodec.decodeJSON("""{"timers":[{"action":"stop","duration_seconds":600}]}""")
        assertNull(stop.timers.first().durationSeconds)
    }
}
