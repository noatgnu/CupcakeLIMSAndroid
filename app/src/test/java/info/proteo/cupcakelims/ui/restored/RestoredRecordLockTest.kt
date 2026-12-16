package info.proteo.cupcakelims.ui.restored

import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestoredRecordLockTest {
    @Test
    fun restoredNotebookLocksServerRecordsButKeepsNewOnesEditable() {
        val restored = ActiveContext.Restored(
            RestoredNotebookSummary(
                id = "abc-123",
                label = "Restored lab.example.org",
                restoredAtEpochMillis = 1_700_000_000_000L,
                sourcePlatform = "android",
                sourceAppVersion = "1.0.0",
                sourceBaseUrl = "https://lab.example.org",
                sourceUsername = "jane.doe",
                excludedAttachmentCount = 0,
                pausedOperationCount = 0
            )
        )
        assertTrue(restored.locksServerRecords)
        assertFalse(restored.isEditableInContext(42L))
        assertTrue(restored.isEditableInContext(null))

        val tutorial = ActiveContext.Tutorial()
        assertFalse(tutorial.locksServerRecords)
        assertTrue(tutorial.isEditableInContext(42L))

        val live = ActiveContext.Instance(KnownInstance(id = "server-1", label = "Lab", baseUrl = "https://lab.example.org"))
        assertFalse(live.locksServerRecords)
        assertTrue(live.isEditableInContext(42L))
    }
}
