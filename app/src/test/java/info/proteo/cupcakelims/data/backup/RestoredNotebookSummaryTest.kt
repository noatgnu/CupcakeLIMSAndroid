package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.core.storage.isRestored
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestoredNotebookSummaryTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun restoredSummaryRoundTripsAndMapsActiveContextKeys() {
        val summary = RestoredNotebookSummary(
            id = "abc-123",
            label = "Restored lab.example.org",
            restoredAtEpochMillis = 1_700_000_000_000L,
            sourcePlatform = "apple",
            sourceAppVersion = "1.0.0",
            sourceBaseUrl = "https://lab.example.org",
            sourceUsername = "researcher",
            excludedAttachmentCount = 2,
            pausedOperationCount = 3
        )
        val encoded = json.encodeToString(summary)
        val decoded = json.decodeFromString<RestoredNotebookSummary>(encoded)
        assertEquals(summary, decoded)
        assertEquals("restored-abc-123", summary.storageKey)
        assertEquals("cupcake-restored-abc-123.db", summary.databaseFileName)
        assertTrue(RestoredNotebookSummary.isRestoredKey(summary.storageKey))
        assertFalse(RestoredNotebookSummary.isRestoredKey(null))
        assertFalse(RestoredNotebookSummary.isRestoredKey("server-uuid-123"))

        val restoredCtx: ActiveContext = ActiveContext.Restored(summary)
        assertEquals("restored-abc-123", restoredCtx.instanceIdOrNull())
        assertTrue(restoredCtx.isRestored())

        val instanceCtx: ActiveContext = ActiveContext.Instance(
            KnownInstance("inst-1", "Lab", "https://lab.example.org")
        )
        assertEquals("inst-1", instanceCtx.instanceIdOrNull())
        assertFalse(instanceCtx.isRestored())

        assertNull(ActiveContext.Standalone.instanceIdOrNull())
        assertFalse(ActiveContext.Standalone.isRestored())
        assertNull(ActiveContext.None.instanceIdOrNull())
        assertFalse(ActiveContext.None.isRestored())
    }
}
