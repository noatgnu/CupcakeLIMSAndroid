package info.proteo.cupcakelims.data.sync

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutboxDaoTest {

    private lateinit var db: CupcakeDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CupcakeDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entry(id: String, sequence: Long, relatedClientId: String = "client-$id") = OutboxEntity(
        id = id,
        operationType = OutboxOperationType.CREATE_PROTOCOL.wireValue,
        relatedClientId = relatedClientId,
        createdAt = System.currentTimeMillis(),
        sequence = sequence
    )

    @Test
    fun maxSequenceIsNullWhenQueueIsEmpty() = runTest {
        assertNull(db.outboxDao().maxSequence())
    }

    @Test
    fun maxSequenceReturnsHighestSequence() = runTest {
        db.outboxDao().insert(entry("a", 1L))
        db.outboxDao().insert(entry("b", 3L))
        db.outboxDao().insert(entry("c", 2L))

        assertEquals(3L, db.outboxDao().maxSequence())
    }

    @Test
    fun fetchPendingReturnsStrictFifoOrderBySequence() = runTest {
        db.outboxDao().insert(entry("third", 3L))
        db.outboxDao().insert(entry("first", 1L))
        db.outboxDao().insert(entry("second", 2L))

        val pending = db.outboxDao().fetchPending()

        assertEquals(listOf("first", "second", "third"), pending.map { it.id })
    }

    @Test
    fun fetchPendingIncludesFailedEntries() = runTest {
        db.outboxDao().insert(entry("a", 1L))
        db.outboxDao().markFailed("a", "boom")

        val pending = db.outboxDao().fetchPending()

        assertEquals(1, pending.size)
        assertEquals("failed", pending[0].status)
        assertEquals("boom", pending[0].lastError)
    }

    @Test
    fun recordRetryIncrementsRetryCountAndKeepsStatusPending() = runTest {
        db.outboxDao().insert(entry("a", 1L))

        db.outboxDao().recordRetry("a", "transient error")
        db.outboxDao().recordRetry("a", "transient error again")

        val pending = db.outboxDao().fetchPending()
        assertEquals("pending", pending[0].status)
        assertEquals(2, pending[0].retryCount)
        assertEquals("transient error again", pending[0].lastError)
    }

    @Test
    fun deleteRemovesEntry() = runTest {
        db.outboxDao().insert(entry("a", 1L))

        db.outboxDao().delete("a")

        assertEquals(0, db.outboxDao().fetchPending().size)
    }

    @Test
    fun deleteByRelatedClientIdRemovesMatchingEntries() = runTest {
        db.outboxDao().insert(entry("a", 1L, relatedClientId = "shared-client"))
        db.outboxDao().insert(entry("b", 2L, relatedClientId = "other-client"))

        db.outboxDao().deleteByRelatedClientId("shared-client")

        val remaining = db.outboxDao().fetchPending()
        assertEquals(1, remaining.size)
        assertEquals("b", remaining[0].id)
    }
}
