package info.proteo.cupcakelims.session.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.core.network.NotificationSocket
import info.proteo.cupcakelims.core.network.TimeKeeperEvent
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.transcription.data.TranscriptionCoordinator
import info.proteo.cupcakelims.transcription.data.OnDeviceTranslator
import info.proteo.cupcakelims.core.storage.AppearanceStore
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

class SessionDetailViewModelTest {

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
    fun `a timekeeper push event for the open session triggers a refetch, a different session's event does not`() = runTest(testDispatcher) {
        val instance = KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Instance(instance))
            every { currentContext() } returns ActiveContext.Instance(instance)
        }

        val session = SessionEntity(clientId = "sess-1", serverId = 7L, createdAt = 0L)
        val sessionRepository = mockk<SessionRepository>(relaxed = true) {
            every { observeSession("inst-1", "sess-1") } returns flowOf(session)
            every { observeTimeKeepers("inst-1", "sess-1") } returns flowOf(emptyList())
            every { observeStepAnnotations("inst-1", "sess-1") } returns flowOf(emptyList())
        }

        val events = MutableSharedFlow<TimeKeeperEvent>()
        val notificationSocket = mockk<NotificationSocket> {
            every { timeKeeperEvents(any()) } returns events
            every { transcriptionEvents(any()) } returns flowOf()
        }

        SessionDetailViewModel(
            clientId = "sess-1",
            instanceRepository = instanceRepository,
            sessionRepository = sessionRepository,
            protocolRepository = mockk<ProtocolRepository>(relaxed = true),
            instrumentRepository = mockk<InstrumentRepository>(relaxed = true),
            reagentRepository = mockk<ReagentRepository>(relaxed = true),
            transcriptionCoordinator = mockk<TranscriptionCoordinator>(relaxed = true),
            notificationSocket = notificationSocket,
            onDeviceTranslator = mockk<OnDeviceTranslator>(relaxed = true),
            transcriptionStore = mockk<TranscriptionStore>(relaxed = true),
            databaseProvider = mockk<CupcakeDatabaseProvider>(relaxed = true),
            wearBenchSyncManager = mockk<info.proteo.cupcakelims.wear.WearBenchSyncManager>(relaxed = true) {
                every { pinnedSessionIds } returns kotlinx.coroutines.flow.MutableStateFlow(emptyList())
            },
            backupReplayRepository = mockk<info.proteo.cupcakelims.data.backup.BackupReplayRepository>(relaxed = true),
            benchChecklistStore = mockk<BenchChecklistStore>(relaxed = true) {
                every { observeSession(any(), "sess-1") } returns flowOf(BenchSessionChecklistProgress())
            },
            transcriptionQueue = mockk<info.proteo.cupcakelims.transcription.queue.TranscriptionQueue>(relaxed = true) {
                every { observe(any()) } returns flowOf(emptyList())
            },
            sessionNotesRepository = mockk(relaxed = true),
            appearanceStore = mockk<AppearanceStore>(relaxed = true)
        )
        advanceUntilIdle()

        events.emit(TimeKeeperEvent.Started(timeKeeperServerId = 1L, sessionServerId = 999L, stepServerId = null, startTime = null))
        advanceUntilIdle()
        coVerify(exactly = 0) { sessionRepository.refetchTimeKeepers(any(), any(), any()) }

        events.emit(TimeKeeperEvent.Started(timeKeeperServerId = 1L, sessionServerId = 7L, stepServerId = null, startTime = null))
        advanceUntilIdle()
        coVerify(exactly = 1) { sessionRepository.refetchTimeKeepers("inst-1", "sess-1", 7L) }
    }
}
