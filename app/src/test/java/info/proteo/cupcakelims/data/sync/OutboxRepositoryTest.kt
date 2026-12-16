package info.proteo.cupcakelims.data.sync

import org.junit.Assert.assertEquals
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.io.IOException

class OutboxRepositoryTest {

    private val dao = mockk<OutboxDao>(relaxed = true)
    private lateinit var repository: OutboxRepository

    @Before
    fun setUp() {
        val database = mockk<CupcakeDatabase> { every { outboxDao() } returns dao }
        val provider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns database }
        repository = OutboxRepository(provider)
    }

    private fun pendingEntry(id: String = "entry-1") = OutboxEntity(
        id = id,
        operationType = OutboxOperationType.CREATE_PROTOCOL.wireValue,
        relatedClientId = "client-1",
        createdAt = 0L,
        sequence = 1L
    )

    @Test
    fun successfulReplayDeletesTheEntry() = runTest {
        val entry = pendingEntry()
        coEvery { dao.fetchPending() } returns listOf(entry)

        repository.replayPending(instanceId = null) { }

        coVerify { dao.delete(entry.id) }
    }

    @Test
    fun syncDependencyExceptionRecordsRetryNotFailure() = runTest {
        val entry = pendingEntry()
        coEvery { dao.fetchPending() } returns listOf(entry)

        repository.replayPending(instanceId = null) { throw SyncDependencyException("parent not synced") }

        coVerify { dao.recordRetry(entry.id, "parent not synced") }
        coVerify(exactly = 0) { dao.markFailed(any(), any()) }
        coVerify(exactly = 0) { dao.delete(any()) }
    }

    @Test
    fun ioExceptionRecordsRetryNotFailure() = runTest {
        val entry = pendingEntry()
        coEvery { dao.fetchPending() } returns listOf(entry)

        repository.replayPending(instanceId = null) { throw IOException("no network") }

        coVerify { dao.recordRetry(entry.id, "no network") }
        coVerify(exactly = 0) { dao.markFailed(any(), any()) }
    }

    @Test
    fun otherExceptionMarksFailedNotRetry() = runTest {
        val entry = pendingEntry()
        coEvery { dao.fetchPending() } returns listOf(entry)

        repository.replayPending(instanceId = null) { throw IllegalStateException("bad response") }

        coVerify { dao.markFailed(entry.id, "bad response") }
        coVerify(exactly = 0) { dao.recordRetry(any(), any()) }
    }

    @Test
    fun permanentHttpErrorRejectsTheEntry() = runTest {
        val entry = pendingEntry()
        coEvery { dao.fetchPending() } returns listOf(entry)

        repository.replayPending(instanceId = null) { throw ApiError.Http(404, "{\"detail\": \"Not found.\"}") }

        coVerify { dao.markRejected(entry.id, OutboxRepository.UNAVAILABLE_REASON) }
        coVerify(exactly = 0) { dao.markFailed(any(), any()) }
        coVerify(exactly = 0) { dao.recordRetry(any(), any()) }
    }

    @Test
    fun validationErrorRejectsWithTheServerMessage() = runTest {
        val entry = pendingEntry()
        coEvery { dao.fetchPending() } returns listOf(entry)

        repository.replayPending(instanceId = null) { throw ApiError.Http(400, "{\"detail\": \"Name is required.\"}") }

        coVerify { dao.markRejected(entry.id, "Name is required.") }
    }

    @Test
    fun outcomesReportSentWaitingAndRejectedEntries() = runTest {
        coEvery { dao.fetchByIds(any()) } returns listOf(
            pendingEntry("waiting").copy(lastError = "Waiting for its parent to sync first"),
            pendingEntry("refused").copy(status = "rejected", lastError = OutboxRepository.UNAVAILABLE_REASON)
        )

        val outcomes = repository.outcomes(instanceId = null, ids = listOf("sent", "waiting", "refused"))

        assertEquals(OutboxOutcome.Sent, outcomes["sent"])
        assertEquals(OutboxOutcome.Waiting("Waiting for its parent to sync first"), outcomes["waiting"])
        assertEquals(OutboxOutcome.Rejected(OutboxRepository.UNAVAILABLE_REASON), outcomes["refused"])
    }

    @Test
    fun idempotencyConflictKeepsTheChangeWaitingAndOtherConflictsFail() = runTest {
        val waiting = pendingEntry("waiting")
        val conflicting = pendingEntry("conflicting")
        coEvery { dao.fetchPending() } returns listOf(waiting, conflicting)

        repository.replayPending(instanceId = null) { entry ->
            val detail = if (entry.id == "waiting") {
                "A request with this Idempotency-Key is still being processed. Retry shortly."
            } else {
                "A session with this name already exists."
            }
            throw ApiError.Http(409, "{\"detail\": \"$detail\"}")
        }

        coVerify { dao.recordRetry("waiting", OutboxRepository.STILL_PROCESSING_REASON) }
        coVerify(exactly = 0) { dao.markFailed("waiting", any()) }
        coVerify { dao.markFailed("conflicting", "A session with this name already exists.") }
    }

    @Test
    fun serverHttpErrorStaysRetryable() = runTest {
        val entry = pendingEntry()
        coEvery { dao.fetchPending() } returns listOf(entry)

        repository.replayPending(instanceId = null) { throw ApiError.Http(500, "") }

        coVerify { dao.markFailed(entry.id, any()) }
        coVerify(exactly = 0) { dao.markRejected(any(), any()) }
    }

    @Test
    fun enqueueUsesNextSequenceNumber() = runTest {
        coEvery { dao.maxSequence() } returns 5L

        repository.enqueue(instanceId = null, OutboxOperationType.CREATE_SESSION, "client-9")

        coVerify {
            dao.insert(
                match {
                    it.sequence == 6L &&
                        it.relatedClientId == "client-9" &&
                        it.operationType == OutboxOperationType.CREATE_SESSION.wireValue
                }
            )
        }
    }

    @Test
    fun enqueueStartsAtOneWhenQueueIsEmpty() = runTest {
        coEvery { dao.maxSequence() } returns null

        repository.enqueue(instanceId = null, OutboxOperationType.CREATE_JOB, "client-2")

        coVerify { dao.insert(match { it.sequence == 1L }) }
    }

    @Test
    fun cancelPendingForDelegatesToDao() = runTest {
        repository.cancelPendingFor(instanceId = null, relatedClientId = "client-5")

        coVerify { dao.deleteByRelatedClientId("client-5") }
    }
}
