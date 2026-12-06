package info.proteo.cupcakelims.sync.ui

import info.proteo.cupcakelims.data.sync.OutboxOperationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncIssueLabelsTest {

    @Test
    fun `every outbox operation has a human readable label`() {
        OutboxOperationType.entries.forEach { op ->
            val label = operationLabel(op.wireValue)
            assertTrue("no label for ${op.wireValue}", label.isNotBlank())
            assertTrue("label leaked the wire value for ${op.wireValue}", label != op.wireValue)
        }
    }

    @Test
    fun `an unknown operation falls back rather than crashing`() {
        assertTrue(operationLabel("somethingNew").isNotBlank())
    }

    @Test
    fun `status distinguishes failed from pending`() {
        assertEquals("Failed", statusLabel("failed", 0))
        assertEquals("Waiting to sync", statusLabel("pending", 0))
    }

    @Test
    fun `retry count is pluralised`() {
        assertEquals("Failed · 1 retry", statusLabel("failed", 1))
        assertEquals("Failed · 3 retries", statusLabel("failed", 3))
        assertEquals("Waiting to sync · 2 retries", statusLabel("pending", 2))
    }
}
