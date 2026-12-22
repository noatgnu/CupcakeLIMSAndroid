package info.proteo.cupcakelims.bench.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchChecklistStoreTest {

    @Test
    fun `checklist codec isolates contexts, toggles steps and reagents, merges, and round-trips JSON`() {
        val ctxA = "instance-a"
        val ctxB = "instance-b"
        val sessionId = "33333333-0000-4000-8000-000000000001"
        val stepA = "step-a"
        val stepB = "step-b"
        val reagentA = "reagent-a"

        var contexts = emptyMap<String, Map<String, BenchSessionChecklistProgress>>()
        contexts = BenchChecklistCodec.withStepCompleted(contexts, ctxA, sessionId, stepA, true)
        contexts = BenchChecklistCodec.withReagentCompleted(contexts, ctxA, sessionId, reagentA, true)

        val encoded = BenchChecklistCodec.encodeContexts(contexts)
        val decoded = BenchChecklistCodec.decodeContexts(encoded)
        val progressA = decoded[ctxA]!![sessionId]!!

        assertTrue(progressA.isStepCompleted(stepA))
        assertFalse(progressA.isStepCompleted(stepB))
        assertTrue(progressA.isReagentCompleted(reagentA))
        assertEquals(1, progressA.completedStepCount(listOf(stepA, stepB)))
        assertEquals(1, progressA.completedReagentCount(listOf(reagentA)))
        assertNull(decoded[ctxB])

        val merged = BenchChecklistCodec.withMergedProgress(
            decoded,
            ctxA,
            sessionId,
            BenchSessionChecklistProgress(completedStepIds = setOf(stepB))
        )
        assertTrue(merged[ctxA]!![sessionId]!!.isStepCompleted(stepA))
        assertTrue(merged[ctxA]!![sessionId]!!.isStepCompleted(stepB))

        val clearedCtx = BenchChecklistCodec.withoutContext(merged, ctxA)
        assertTrue(clearedCtx.isEmpty())

        val afterUncheckStep = BenchChecklistCodec.withStepCompleted(decoded, ctxA, sessionId, stepA, false)
        assertFalse(afterUncheckStep[ctxA]!![sessionId]!!.isStepCompleted(stepA))
        assertTrue(afterUncheckStep[ctxA]!![sessionId]!!.isReagentCompleted(reagentA))

        val afterUncheckAll = BenchChecklistCodec.withReagentCompleted(afterUncheckStep, ctxA, sessionId, reagentA, false)
        assertTrue(afterUncheckAll.isEmpty())
    }

    @Test
    fun `decodes legacy flat session map into standalone context`() {
        val sessionId = "33333333-0000-4000-8000-000000000001"
        val legacyJson = """{"$sessionId":{"completedStepIds":["step-1"],"completedReagentIds":["reagent-1"]}}"""
        val decoded = BenchChecklistCodec.decodeContexts(legacyJson)
        val progress = decoded[BenchChecklistCodec.LEGACY_CONTEXT_KEY]!![sessionId]!!
        assertTrue(progress.isStepCompleted("step-1"))
        assertTrue(progress.isReagentCompleted("reagent-1"))
    }
}
