package info.proteo.cupcakelims.session.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.core.network.NotificationSocket
import info.proteo.cupcakelims.core.network.TimeKeeperEvent
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.transcription.data.TranscriptionCoordinator
import info.proteo.cupcakelims.transcription.data.RecordingTranslation
import info.proteo.cupcakelims.transcription.data.Translator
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
import info.proteo.cupcakelims.session.data.StepVariationRepository
import info.proteo.cupcakelims.ui.components.DurationFieldValues
import io.mockk.coEvery
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private class Fixture(
        val viewModel: SessionDetailViewModel,
        val sessionRepository: SessionRepository,
        val stepVariationRepository: StepVariationRepository
    )

    private fun fixture(
        events: MutableSharedFlow<TimeKeeperEvent> = MutableSharedFlow(),
        stepVariationRepository: StepVariationRepository = mockk(relaxed = true) {
            every { observeForSession(any(), any()) } returns flowOf(emptyList())
        },
        annotations: List<StepAnnotationEntity> = emptyList(),
        instrumentRepository: InstrumentRepository = mockk(relaxed = true)
    ): Fixture {
        val instance = KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Instance(instance))
            every { currentContext() } returns ActiveContext.Instance(instance)
        }

        val session = SessionEntity(clientId = "sess-1", serverId = 7L, createdAt = 0L)
        val sessionRepository = mockk<SessionRepository>(relaxed = true) {
            every { observeSession("inst-1", "sess-1") } returns flowOf(session)
            every { observeTimeKeepers("inst-1", "sess-1") } returns flowOf(emptyList())
            every { observeStepAnnotations("inst-1", "sess-1") } returns flowOf(annotations)
        }

        val notificationSocket = mockk<NotificationSocket> {
            every { timeKeeperEvents(any()) } returns events
            every { transcriptionEvents(any()) } returns flowOf()
        }

        val viewModel = SessionDetailViewModel(
            clientId = "sess-1",
            instanceRepository = instanceRepository,
            sessionRepository = sessionRepository,
            protocolRepository = mockk<ProtocolRepository>(relaxed = true),
            instrumentRepository = instrumentRepository,
            bookingPermissions = mockk<info.proteo.cupcakelims.instrument.data.InstrumentBookingPermissions>(relaxed = true),
            reagentRepository = mockk<ReagentRepository>(relaxed = true),
            transcriptionCoordinator = mockk<TranscriptionCoordinator>(relaxed = true),
            notificationSocket = notificationSocket,
            onDeviceTranslator = mockk<Translator>(relaxed = true),
            recordingTranslation = mockk<RecordingTranslation>(relaxed = true),
            transcriptionStore = mockk<TranscriptionStore>(relaxed = true),
            databaseProvider = mockk<CupcakeDatabaseProvider>(relaxed = true),
            wearBenchSyncManager = mockk<info.proteo.cupcakelims.wear.WatchSync>(relaxed = true) {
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
            stepVariationRepository = stepVariationRepository,
            appearanceStore = mockk<AppearanceStore>(relaxed = true)
        )
        return Fixture(viewModel, sessionRepository, stepVariationRepository)
    }

    @Test
    fun `a booking note is flagged only when its booked instrument is missing`() = runTest(testDispatcher) {
        val annotations = listOf(
            StepAnnotationEntity(clientId = "gone", sessionClientId = "sess-1", stepClientId = "step", annotationText = "Instrument booking: Retired Q Exactive", annotationType = "booking", createdAt = 1, instrumentUsageServerId = 70),
            StepAnnotationEntity(clientId = "kept", sessionClientId = "sess-1", stepClientId = "step", annotationText = "Instrument booking: Exploris 480", annotationType = "booking", createdAt = 1, instrumentUsageServerId = 71),
            StepAnnotationEntity(clientId = "unlinked", sessionClientId = "sess-1", stepClientId = "step", annotationText = "Instrument booking: Retired Q Exactive", annotationType = "booking", createdAt = 1)
        )
        val retired = InstrumentEntity(serverId = 4, name = "Retired Q Exactive", missingSince = 1_700_000_000_000)
        val instrumentRepository = mockk<InstrumentRepository>(relaxed = true) {
            every { observeSyncedBookings("inst-1") } returns flowOf(
                listOf(
                    BookingEntity(clientId = "b70", serverId = 70, instrumentServerId = 4, timeStarted = 1, description = "", createdAt = 1),
                    BookingEntity(clientId = "b71", serverId = 71, instrumentServerId = 5, timeStarted = 1, description = "", createdAt = 1)
                )
            )
            every { observeInstruments("inst-1") } returns flowOf(listOf(retired, InstrumentEntity(serverId = 5, name = "Exploris 480")))
        }
        val viewModel = fixture(annotations = annotations, instrumentRepository = instrumentRepository).viewModel
        val collector = launch { viewModel.missingBookingInstruments.collect {} }
        advanceUntilIdle()

        assertEquals(mapOf("gone" to retired), viewModel.missingBookingInstruments.value)
        collector.cancel()
    }

    @Test
    fun `a timekeeper push event for the open session triggers a refetch, a different session's event does not`() = runTest(testDispatcher) {
        val events = MutableSharedFlow<TimeKeeperEvent>()
        val sessionRepository = fixture(events).sessionRepository
        advanceUntilIdle()

        events.emit(TimeKeeperEvent.Started(timeKeeperServerId = 1L, sessionServerId = 999L, stepServerId = null, startTime = null))
        advanceUntilIdle()
        coVerify(exactly = 0) { sessionRepository.refetchTimeKeepers(any(), any(), any()) }

        events.emit(TimeKeeperEvent.Started(timeKeeperServerId = 1L, sessionServerId = 7L, stepServerId = null, startTime = null))
        advanceUntilIdle()
        coVerify(exactly = 1) { sessionRepository.refetchTimeKeepers("inst-1", "sess-1", 7L) }
    }

    @Test
    fun `saving a variation sends the resolved seconds for the open session and closes the dialog`() = runTest(testDispatcher) {
        val stepVariationRepository = mockk<StepVariationRepository>(relaxed = true) {
            every { observeForSession(any(), any()) } returns flowOf(emptyList())
            coEvery { create(any(), any(), any(), any(), any()) } returns Result.success(Unit)
        }
        val viewModel = fixture(stepVariationRepository = stepVariationRepository).viewModel
        val collector = backgroundScope.launch { viewModel.session.collect {} }
        advanceUntilIdle()
        coVerify { stepVariationRepository.refetch("inst-1", 7L) }

        viewModel.openAddVariation(stepServerId = 31L)
        viewModel.onVariationDescriptionChange("  Shaken at 200 rpm  ")
        assertFalse(viewModel.canSaveVariation)
        viewModel.onVariationDurationChange(DurationFieldValues(minutes = "90"))
        assertTrue(viewModel.canSaveVariation)
        viewModel.saveVariation()
        advanceUntilIdle()

        coVerify { stepVariationRepository.create("inst-1", 31L, 7L, "Shaken at 200 rpm", 5_400) }
        assertNull(viewModel.variationTargetStepServerId)
        collector.cancel()
    }

    @Test
    fun `a zero duration is allowed but empty duration boxes are not`() = runTest(testDispatcher) {
        val viewModel = fixture().viewModel
        viewModel.openAddVariation(stepServerId = 31L)
        viewModel.onVariationDescriptionChange("No incubation")
        assertFalse(viewModel.canSaveVariation)
        viewModel.onVariationDurationChange(DurationFieldValues(seconds = "0"))
        assertTrue(viewModel.canSaveVariation)
    }
}
