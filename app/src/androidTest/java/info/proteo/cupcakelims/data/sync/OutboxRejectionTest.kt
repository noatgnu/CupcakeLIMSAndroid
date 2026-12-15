package info.proteo.cupcakelims.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OutboxRejectionTest {
    private val instanceId = "outbox-rejection-${UUID.randomUUID()}"
    private lateinit var provider: CupcakeDatabaseProvider
    private lateinit var repository: OutboxRepository

    @Before
    fun setUp() {
        provider = CupcakeDatabaseProvider(InstrumentationRegistry.getInstrumentation().targetContext)
        repository = OutboxRepository(provider)
    }

    @After
    fun tearDown() {
        provider.closeDatabase(instanceId)
        provider.deleteNotebookFiles(instanceId)
    }

    @Test
    fun rejectedSessionRejectsItsTimerAndRetryRequeuesBoth() = runBlocking {
        val database = provider.databaseFor(instanceId)
        val session = SessionEntity(clientId = UUID.randomUUID().toString(), name = "Offline Run", createdAt = 1)
        val timer = TimeKeeperEntity(sessionClientId = session.clientId, stepClientId = null)
        database.sessionDao().upsert(session)
        database.timeKeeperDao().upsert(timer)
        repository.enqueue(instanceId, OutboxOperationType.CREATE_SESSION, session.clientId)
        repository.enqueue(instanceId, OutboxOperationType.SYNC_TIME_KEEPER_ACTION, timer.clientId)
        var sessionAttempts = 0

        val replay: suspend (OutboxEntity) -> Unit = { entry ->
            when (entry.operationType) {
                OutboxOperationType.CREATE_SESSION.wireValue -> {
                    sessionAttempts += 1
                    throw ApiError.Http(404, "")
                }
                else -> throw SyncDependencyException()
            }
        }
        repository.replayPending(instanceId, replay)
        repository.replayPending(instanceId, replay)

        val entries = database.outboxDao().fetchRejected()
        assertEquals(1, sessionAttempts)
        assertEquals(listOf(session.clientId, timer.clientId), entries.map { it.relatedClientId })
        assertEquals(OutboxRepository.PARENT_REJECTED_REASON, entries.last().lastError)

        repository.retryRejected(instanceId, entries.first().id)

        assertEquals(0, database.outboxDao().countRejected())
        assertEquals(2, database.outboxDao().fetchPending().size)
    }
}
