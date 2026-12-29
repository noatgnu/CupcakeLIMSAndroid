package info.proteo.cupcakelims.session.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SessionListViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `session rows list protocol titles and mark missing ones`() = runTest(testDispatcher) {
        val instance = KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Instance(instance))
            every { currentContext() } returns ActiveContext.Instance(instance)
        }
        val sessionRepository = mockk<SessionRepository>(relaxed = true) {
            every { observeSessions("inst-1") } returns flowOf(
                listOf(
                    SessionEntity(clientId = "local", protocolClientIds = listOf("starter", "purify"), createdAt = 1),
                    SessionEntity(clientId = "synced", serverId = 8, protocolServerIds = listOf(43), createdAt = 1),
                    SessionEntity(clientId = "empty", createdAt = 1)
                )
            )
        }
        val protocolRepository = mockk<ProtocolRepository> {
            every { observeProtocols("inst-1") } returns flowOf(
                listOf(
                    ProtocolEntity(clientId = "starter", serverId = 42, protocolTitle = "Rab10 starter culture", createdAt = 1, updatedAt = 1, missingSince = 1_700_000_000_000),
                    ProtocolEntity(clientId = "purify", serverId = 43, protocolTitle = "Rab10 purification", createdAt = 1, updatedAt = 1)
                )
            )
        }
        val viewModel = SessionListViewModel(instanceRepository, sessionRepository, protocolRepository, mockk(relaxed = true))
        val collector = launch { viewModel.protocolTitles.collect {} }
        advanceUntilIdle()

        assertEquals(
            mapOf(
                "local" to listOf("Rab10 starter culture · Missing", "Rab10 purification"),
                "synced" to listOf("Rab10 purification"),
                "empty" to emptyList()
            ),
            viewModel.protocolTitles.value
        )
        collector.cancel()
    }
}
