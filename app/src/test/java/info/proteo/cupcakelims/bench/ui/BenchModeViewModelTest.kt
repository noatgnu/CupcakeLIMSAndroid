package info.proteo.cupcakelims.bench.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchAudioFeedback
import info.proteo.cupcakelims.bench.data.BenchBLEConnectionState
import info.proteo.cupcakelims.bench.data.BenchBLEController
import info.proteo.cupcakelims.bench.data.BenchBLEInstrumentCategory
import info.proteo.cupcakelims.bench.data.BenchBLEReading
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.bench.data.BenchCommandTrigger
import info.proteo.cupcakelims.bench.data.BenchInputConfiguration
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.bench.data.BenchLiveSpeechController
import info.proteo.cupcakelims.bench.data.BenchMediaButtonTrigger
import info.proteo.cupcakelims.bench.data.BenchSLMNarrationExtractor
import info.proteo.cupcakelims.bench.data.BenchSLMProposalCodec
import info.proteo.cupcakelims.bench.data.BenchSLMResult
import info.proteo.cupcakelims.bench.data.BenchWakeWordModelStore
import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.bench.data.OnDeviceLanguageModel
import info.proteo.cupcakelims.bench.data.WakeWordDetector
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.AppearanceStore
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataOntologySuggester
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.bench.data.BenchSLMMetadataCall
import info.proteo.cupcakelims.bench.data.BenchSLMToolProposal
import info.proteo.cupcakelims.ontology.data.OfflineOntologySearch
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.ProtocolWithSectionsAndSteps
import info.proteo.cupcakelims.protocol.data.SectionWithSteps
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionNotesRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.storage.data.CupcakeNFCController
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.storage.data.StorageLocationRepository
import info.proteo.cupcakelims.storage.data.StoredReagentDao
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BenchModeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun stubReagent(barcode: String? = null) = StoredReagentEntity(
        clientId = "reagent-1",
        serverId = 42L,
        storageLocationServerId = 1L,
        reagentServerId = 100L,
        reagentName = "Trypsin Gold",
        reagentUnit = "ug",
        quantity = 100.0,
        currentQuantity = 80.0,
        barcode = barcode,
        createdAt = 0L
    )

    private fun buildViewModel(
        reagentRepository: ReagentRepository,
        slmEnabled: Boolean = false,
        sessionRepository: SessionRepository = mockk(relaxed = true) {
            every { observeSession("inst-1", "sess-1") } returns flowOf(null)
        },
        protocolRepository: ProtocolRepository = mockk(relaxed = true),
        databaseProvider: CupcakeDatabaseProvider = mockk(relaxed = true),
        benchSlmEngine: OnDeviceLanguageModel = mockk(relaxed = true),
        sessionNotesRepository: SessionNotesRepository = mockk(relaxed = true) {
            every { observeSessionNotes("inst-1", "sess-1") } returns flowOf(emptyList())
            every { benchValuesTarget(any(), any()) } returns null
        },
        bleController: BenchBLEController = mockk(relaxed = true) {
            every { connectionState } returns MutableStateFlow(BenchBLEConnectionState.Idle)
            every { latestReadings } returns MutableStateFlow(emptyList())
        },
        benchChecklistStore: BenchChecklistStore = mockk(relaxed = true) {
            every { observeSession(any(), "sess-1") } returns flowOf(BenchSessionChecklistProgress())
        }
    ): BenchModeViewModel {
        val instance = KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Instance(instance))
            every { currentContext() } returns ActiveContext.Instance(instance)
        }
        val appearanceStore = mockk<AppearanceStore>(relaxed = true) {
            every { benchInputConfig } returns flowOf(BenchInputConfiguration.DEFAULT)
            every { largerTapTargets } returns flowOf(false)
        }
        val transcriptionStore = mockk<TranscriptionStore>(relaxed = true) {
            every { wakeWordEnabled } returns flowOf(false)
            every { wakeWordPhrase } returns flowOf(BenchWakeWordModelStore.DEFAULT_PHRASE)
            every { wakeWordSensitivity } returns flowOf(BenchWakeWordSensitivity.NORMAL_LAB)
            every { benchSlmEnabled } returns flowOf(slmEnabled)
        }
        val speechController = mockk<BenchLiveSpeechController>(relaxed = true) {
            every { isListening } returns MutableStateFlow(false)
        }
        val audioFeedback = mockk<BenchAudioFeedback>(relaxed = true) {
            every { isSpeaking } returns MutableStateFlow(false)
        }

        return BenchModeViewModel(
            sessionClientId = "sess-1",
            instanceRepository = instanceRepository,
            sessionRepository = sessionRepository,
            protocolRepository = protocolRepository,
            reagentRepository = reagentRepository,
            storageLocationRepository = mockk<StorageLocationRepository>(relaxed = true),
            instrumentRepository = mockk<InstrumentRepository>(relaxed = true),
            sessionNotesRepository = sessionNotesRepository,
            databaseProvider = databaseProvider,
            ontologySuggester = mockk<MetadataOntologySuggester>(relaxed = true),
            offlineOntologySearch = mockk<OfflineOntologySearch>(relaxed = true),
            appearanceStore = appearanceStore,
            transcriptionStore = transcriptionStore,
            benchChecklistStore = benchChecklistStore,
            wakeWordModelStore = mockk<BenchWakeWordModelStore>(relaxed = true),
            benchSlmEngine = benchSlmEngine,
            audioFeedback = audioFeedback,
            speechController = speechController,
            wakeWordEngine = mockk<WakeWordDetector>(relaxed = true),
            mediaButtonTrigger = mockk<BenchMediaButtonTrigger>(relaxed = true),
            nfcController = mockk<CupcakeNFCController>(relaxed = true),
            bleController = bleController,
            wearBenchSyncManager = mockk<info.proteo.cupcakelims.wear.WatchSync>(relaxed = true),
            transcriptionTermRepository = mockk<info.proteo.cupcakelims.transcription.data.TranscriptionTermRepository>(relaxed = true)
        )
    }

    @Test
    fun `bindBarcodeToReagent announces success and logs a non-error audit entry when the update succeeds`() = runTest(testDispatcher) {
        val reagent = stubReagent()
        val reagentRepository = mockk<ReagentRepository>(relaxed = true) {
            coEvery { updateStoredReagent(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns Result.success(Unit)
        }
        val viewModel = buildViewModel(reagentRepository)
        advanceUntilIdle()

        viewModel.bindBarcodeToReagent(reagent, "7901234567890")
        advanceUntilIdle()

        assertEquals("Bound barcode 7901234567890 to Trypsin Gold.", viewModel.statusBanner)
        assertTrue(viewModel.auditLog.isNotEmpty())
        assertEquals(false, viewModel.auditLog.first().isError)
    }

    @Test
    fun `bindBarcodeToReagent reports an error instead of announcing success when the update fails`() = runTest(testDispatcher) {
        val reagent = stubReagent()
        val reagentRepository = mockk<ReagentRepository>(relaxed = true) {
            coEvery { updateStoredReagent(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns
                Result.failure(IllegalStateException("Reagent not found"))
        }
        val viewModel = buildViewModel(reagentRepository)
        advanceUntilIdle()

        viewModel.bindBarcodeToReagent(reagent, "7901234567890")
        advanceUntilIdle()

        assertTrue(viewModel.statusBanner.contains("Could not bind barcode"))
        assertTrue(viewModel.auditLog.isNotEmpty())
        assertEquals(true, viewModel.auditLog.first().isError)
    }

    @Test
    fun `handleScannedPayload with a barcode matching a cached reagent proposes a deduction`() = runTest(testDispatcher) {
        val reagent = stubReagent(barcode = "7901234567890")
        val reagentRepository = mockk<ReagentRepository>(relaxed = true) {
            coEvery { findByBarcode("inst-1", "7901234567890") } returns listOf(reagent)
        }
        val viewModel = buildViewModel(reagentRepository)
        advanceUntilIdle()

        viewModel.handleScannedPayload("7901234567890")
        advanceUntilIdle()

        val mutation = viewModel.pendingConfirmation as? PendingBenchMutation.DeductReagent
        assertTrue(mutation != null)
        assertEquals("Trypsin Gold", mutation?.reagentName)
        assertEquals(viewModel.statusBanner, mutation?.promptText)
        assertNull(viewModel.unmatchedScanStandBarcode)
    }

    @Test
    fun `handleScannedPayload with an unmatched barcode remembers it and reports an error`() = runTest(testDispatcher) {
        val reagentRepository = mockk<ReagentRepository>(relaxed = true) {
            coEvery { findByBarcode("inst-1", "0000000000") } returns emptyList()
        }
        val viewModel = buildViewModel(reagentRepository)
        advanceUntilIdle()

        viewModel.handleScannedPayload("0000000000")
        advanceUntilIdle()

        assertEquals("0000000000", viewModel.unmatchedScanStandBarcode)
        assertNull(viewModel.pendingConfirmation)
        assertTrue(viewModel.auditLog.isNotEmpty())
        assertEquals(true, viewModel.auditLog.first().isError)
    }

    @Test
    fun `compound bench narration with SLM enabled proposes multi-item batch and commits selected items`() = runTest(testDispatcher) {
        val lysis = StoredReagentEntity(
            clientId = "reagent-lysis",
            serverId = 77L,
            storageLocationServerId = 1L,
            reagentServerId = 200L,
            reagentName = "Lysis Buffer",
            reagentUnit = "µL",
            quantity = 1000.0,
            currentQuantity = 1000.0,
            barcode = null,
            createdAt = 0L
        )
        val storedDao = mockk<StoredReagentDao> {
            coEvery { getAll() } returns listOf(lysis)
        }
        val db = mockk<CupcakeDatabase>(relaxed = true) {
            every { storedReagentDao() } returns storedDao
            every { cachedMetadataTableDao() } returns mockk(relaxed = true) {
                coEvery { getAll() } returns emptyList()
            }
        }
        val dbProvider = mockk<CupcakeDatabaseProvider> {
            every { databaseFor("inst-1") } returns db
        }
        val reagentRepository = mockk<ReagentRepository>(relaxed = true) {
            coEvery { getStoredReagent("inst-1", "reagent-lysis") } returns lysis
        }
        val sessionEntity = SessionEntity(
            clientId = "sess-1",
            serverId = 10L,
            name = "Bench Run",
            enabled = true,
            protocolClientIds = listOf("proto-1"),
            createdAt = 0L
        )
        val step = ProtocolStepEntity(
            clientId = "step-1",
            serverId = 55L,
            sectionClientId = "sec-1",
            stepDescription = "Lyse cells on ice",
            order = 0,
            stepDuration = 900
        )
        val protoWithSections = ProtocolWithSectionsAndSteps(
            protocol = ProtocolEntity(
                clientId = "proto-1",
                serverId = 1L,
                protocolTitle = "Cell Lysis",
                protocolDescription = "",
                enabled = true,
                createdAt = 0L,
                updatedAt = 0L
            ),
            sections = listOf(
                SectionWithSteps(
                    section = ProtocolSectionEntity(
                        clientId = "sec-1",
                        serverId = 2L,
                        protocolClientId = "proto-1",
                        sectionDescription = "Lysis",
                        sectionDuration = 900,
                        order = 0
                    ),
                    steps = listOf(step)
                )
            )
        )
        val sessionRepository = mockk<SessionRepository>(relaxed = true) {
            every { observeSession("inst-1", "sess-1") } returns flowOf(sessionEntity)
            every { observeStepAnnotations("inst-1", "sess-1") } returns flowOf(emptyList())
            every { observeTimeKeepers("inst-1", "sess-1") } returns flowOf(emptyList())
        }
        val protocolRepository = mockk<ProtocolRepository>(relaxed = true) {
            every { observeProtocolWithSectionsAndSteps("inst-1", "proto-1") } returns flowOf(protoWithSections)
            every { observeStepReagents("inst-1", "step-1") } returns flowOf(emptyList())
        }
        val slmEngine = mockk<OnDeviceLanguageModel>()
        val transcript = "Used 450 microliters of lysis buffer instead of 500, pH was 7.42, starting 15 minute incubation on ice."
        val extracted = BenchSLMNarrationExtractor.extractFallback(transcript)
        coEvery { slmEngine.parseNarration(transcript, any()) } returns BenchSLMResult(
            proposal = extracted,
            engineLabel = "Structured Multi-Clause Parser",
            rawJSON = BenchSLMProposalCodec.encodeJSON(extracted)
        )

        val viewModel = buildViewModel(
            reagentRepository = reagentRepository,
            slmEnabled = true,
            sessionRepository = sessionRepository,
            protocolRepository = protocolRepository,
            databaseProvider = dbProvider,
            benchSlmEngine = slmEngine
        )
        val collector = backgroundScope.launch {
            viewModel.benchSlmEnabled.collect {}
        }
        val stepCollector = backgroundScope.launch {
            viewModel.orderedSteps.collect {}
        }
        advanceUntilIdle()

        viewModel.handleUtterance(transcript)
        advanceUntilIdle()

        val batch = viewModel.pendingConfirmation as? PendingBenchMutation.SlmBatch
        assertTrue(batch != null)
        assertTrue(batch!!.proposal.items.size >= 4)

        viewModel.commitPendingConfirmation()
        advanceUntilIdle()

        assertNull(viewModel.pendingConfirmation)
        coVerify {
            reagentRepository.recordAction(
                instanceId = "inst-1",
                storedReagentClientId = "reagent-lysis",
                actionType = "reserve",
                quantity = 450.0,
                notes = match { it.contains(transcript) },
                sessionServerId = 10L,
                stepServerId = 55L,
                stepReagentServerId = null
            )
        }
        coVerify {
            sessionRepository.startStepTimer("inst-1", "sess-1", "step-1", 900)
        }
        collector.cancel()
        stepCollector.cancel()
    }

    @Test
    fun `narration converts to the stock unit, holds back a mismatched timer and keeps the step it was spoken on`() = runTest(testDispatcher) {
        val lysis = StoredReagentEntity(
            clientId = "reagent-lysis",
            serverId = 77L,
            storageLocationServerId = 1L,
            reagentServerId = 200L,
            reagentName = "Lysis Buffer",
            reagentUnit = "mL",
            quantity = 50.0,
            currentQuantity = 50.0,
            barcode = null,
            createdAt = 0L
        )
        val db = mockk<CupcakeDatabase>(relaxed = true) {
            every { storedReagentDao() } returns mockk<StoredReagentDao> { coEvery { getAll() } returns listOf(lysis) }
            every { cachedMetadataTableDao() } returns mockk(relaxed = true) { coEvery { getAll() } returns emptyList() }
        }
        val dbProvider = mockk<CupcakeDatabaseProvider> { every { databaseFor("inst-1") } returns db }
        val reagentRepository = mockk<ReagentRepository>(relaxed = true) {
            coEvery { getStoredReagent("inst-1", "reagent-lysis") } returns lysis
        }
        val firstStep = ProtocolStepEntity(
            clientId = "step-1", serverId = 55L, sectionClientId = "sec-1",
            stepDescription = "Lyse cells on ice", order = 0, stepDuration = 300
        )
        val secondStep = ProtocolStepEntity(
            clientId = "step-2", serverId = 56L, sectionClientId = "sec-1",
            stepDescription = "Spin down", order = 1, stepDuration = 600
        )
        val protoWithSections = ProtocolWithSectionsAndSteps(
            protocol = ProtocolEntity(
                clientId = "proto-1", serverId = 1L, protocolTitle = "Cell Lysis",
                protocolDescription = "", enabled = true, createdAt = 0L, updatedAt = 0L
            ),
            sections = listOf(
                SectionWithSteps(
                    section = ProtocolSectionEntity(
                        clientId = "sec-1", serverId = 2L, protocolClientId = "proto-1",
                        sectionDescription = "Lysis", sectionDuration = 900, order = 0
                    ),
                    steps = listOf(firstStep, secondStep)
                )
            )
        )
        val sessionRepository = mockk<SessionRepository>(relaxed = true) {
            every { observeSession("inst-1", "sess-1") } returns flowOf(
                SessionEntity(clientId = "sess-1", serverId = 10L, name = "Bench Run", enabled = true, protocolClientIds = listOf("proto-1"), createdAt = 0L)
            )
            every { observeStepAnnotations("inst-1", "sess-1") } returns flowOf(emptyList())
            every { observeTimeKeepers("inst-1", "sess-1") } returns flowOf(emptyList())
        }
        val protocolRepository = mockk<ProtocolRepository>(relaxed = true) {
            every { observeProtocolWithSectionsAndSteps("inst-1", "proto-1") } returns flowOf(protoWithSections)
            every { observeStepReagents("inst-1", any()) } returns flowOf(emptyList())
        }
        val slmEngine = mockk<OnDeviceLanguageModel>()
        val transcript = "Used 450 microliters of lysis buffer, starting 15 minute incubation on ice."
        val extracted = BenchSLMNarrationExtractor.extractFallback(transcript)
        coEvery { slmEngine.parseNarration(transcript, any()) } returns BenchSLMResult(
            proposal = extracted,
            engineLabel = "Structured Multi-Clause Parser",
            rawJSON = BenchSLMProposalCodec.encodeJSON(extracted)
        )
        val viewModel = buildViewModel(
            reagentRepository = reagentRepository,
            slmEnabled = true,
            sessionRepository = sessionRepository,
            protocolRepository = protocolRepository,
            databaseProvider = dbProvider,
            benchSlmEngine = slmEngine
        )
        val collector = backgroundScope.launch { viewModel.benchSlmEnabled.collect {} }
        val stepCollector = backgroundScope.launch { viewModel.orderedSteps.collect {} }
        advanceUntilIdle()

        viewModel.handleUtterance(transcript)
        advanceUntilIdle()

        val batch = viewModel.pendingConfirmation as? PendingBenchMutation.SlmBatch
        assertTrue(batch != null)
        val timerItem = batch!!.proposal.items.first { it.kind is BenchSLMResolvedActionKind.TimerAction }
        assertFalse(timerItem.isIncluded)
        assertTrue(batch.proposal.unresolvedWarnings.any { it.contains("15m") && it.contains("5m") })
        val reagentItem = batch.proposal.items.first { it.kind is BenchSLMResolvedActionKind.ReagentAction }
        assertEquals("Reserve 450 µL (0.45 mL from stock) of Lysis Buffer", reagentItem.title)

        viewModel.goToNextStep()
        advanceUntilIdle()
        viewModel.commitPendingConfirmation()
        advanceUntilIdle()

        coVerify {
            reagentRepository.recordAction(
                instanceId = "inst-1",
                storedReagentClientId = "reagent-lysis",
                actionType = "reserve",
                quantity = 0.45,
                notes = any(),
                sessionServerId = 10L,
                stepServerId = 55L,
                stepReagentServerId = null
            )
        }
        coVerify(exactly = 0) { sessionRepository.startStepTimer(any(), any(), any(), any()) }
        collector.cancel()
        stepCollector.cancel()
    }

    @Test
    fun `voice command Log sensor reading saves BLE snapshot note to current step`() = runTest(testDispatcher) {
        val sessionEntity = SessionEntity(
            clientId = "sess-1",
            serverId = 10L,
            name = "Bench Run",
            enabled = true,
            protocolClientIds = listOf("proto-1"),
            createdAt = 0L
        )
        val step = ProtocolStepEntity(
            clientId = "step-1",
            serverId = 55L,
            sectionClientId = "sec-1",
            stepDescription = "Weigh reagent",
            order = 0,
            stepDuration = null
        )
        val protoWithSections = ProtocolWithSectionsAndSteps(
            protocol = ProtocolEntity(
                clientId = "proto-1",
                serverId = 1L,
                protocolTitle = "Weighing",
                protocolDescription = "",
                enabled = true,
                createdAt = 0L,
                updatedAt = 0L
            ),
            sections = listOf(
                SectionWithSteps(
                    section = ProtocolSectionEntity(
                        clientId = "sec-1",
                        serverId = 2L,
                        protocolClientId = "proto-1",
                        sectionDescription = "Prep",
                        sectionDuration = 0,
                        order = 0
                    ),
                    steps = listOf(step)
                )
            )
        )
        val sessionRepository = mockk<SessionRepository>(relaxed = true) {
            every { observeSession("inst-1", "sess-1") } returns flowOf(sessionEntity)
            every { observeStepAnnotations("inst-1", "sess-1") } returns flowOf(emptyList())
            every { observeTimeKeepers("inst-1", "sess-1") } returns flowOf(emptyList())
        }
        val protocolRepository = mockk<ProtocolRepository>(relaxed = true) {
            every { observeProtocolWithSectionsAndSteps("inst-1", "proto-1") } returns flowOf(protoWithSections)
            every { observeStepReagents("inst-1", "step-1") } returns flowOf(emptyList())
        }
        val liveReading = BenchBLEReading(
            deviceName = "BLE Balance (UART)",
            category = BenchBLEInstrumentCategory.BALANCE,
            label = "Mass",
            value = 12.3456,
            unit = "g",
            isStable = true,
            rawPayload = "S S     12.3456 g"
        )
        val bleController = mockk<BenchBLEController>(relaxed = true) {
            every { connectionState } returns MutableStateFlow(BenchBLEConnectionState.Connected("BLE Balance (UART)"))
            every { latestReadings } returns MutableStateFlow(listOf(liveReading))
        }

        val viewModel = buildViewModel(
            reagentRepository = mockk(relaxed = true),
            sessionRepository = sessionRepository,
            protocolRepository = protocolRepository,
            bleController = bleController
        )
        val stepCollector = backgroundScope.launch {
            viewModel.orderedSteps.collect {}
        }
        advanceUntilIdle()

        viewModel.handleUtterance("Log sensor reading")
        advanceUntilIdle()

        coVerify {
            sessionRepository.createStepAnnotation(
                "inst-1",
                "sess-1",
                "step-1",
                "[BLE · BLE Balance (UART)] 12.346 g"
            )
        }
        assertTrue(viewModel.statusBanner.contains("12.346 g"))
        stepCollector.cancel()
    }

    private suspend fun narrateMetadata(
        notesRepository: SessionNotesRepository,
        columnQuery: String,
        valueQuery: String
    ): BenchModeViewModel {
        val slmEngine = mockk<OnDeviceLanguageModel>()
        val proposal = BenchSLMToolProposal(metadataUpdates = listOf(BenchSLMMetadataCall(columnQuery, valueQuery)))
        coEvery { slmEngine.parseNarration(any(), any()) } returns BenchSLMResult(
            proposal = proposal,
            engineLabel = "Test",
            rawJSON = BenchSLMProposalCodec.encodeJSON(proposal)
        )
        val db = mockk<CupcakeDatabase>(relaxed = true) {
            every { storedReagentDao() } returns mockk<StoredReagentDao> { coEvery { getAll() } returns emptyList() }
            every { favouriteMetadataOptionDao() } returns mockk(relaxed = true) { coEvery { getAll() } returns emptyList() }
        }
        return buildViewModel(
            reagentRepository = mockk(relaxed = true),
            slmEnabled = true,
            databaseProvider = mockk { every { databaseFor("inst-1") } returns db },
            benchSlmEngine = slmEngine,
            sessionNotesRepository = notesRepository
        )
    }

    @Test
    fun `narrated value creates a Bench values note and a new column when nothing is picked`() = runTest(testDispatcher) {
        val notes = mockk<SessionNotesRepository>(relaxed = true) {
            every { observeSessionNotes("inst-1", "sess-1") } returns flowOf(emptyList())
            every { benchValuesTarget(any(), any()) } returns null
            coEvery { recordBenchValue("inst-1", "sess-1", null, "Temperature", any()) } returns "note-new"
        }
        val viewModel = narrateMetadata(notes, "temperature", "4")
        val collector = backgroundScope.launch { viewModel.benchSlmEnabled.collect {} }
        advanceUntilIdle()

        viewModel.handleUtterance("Used 450 microliters of lysis buffer, starting 15 minute incubation on ice.")
        advanceUntilIdle()

        val batch = viewModel.pendingConfirmation as? PendingBenchMutation.SlmBatch
        val item = batch!!.proposal.items.single { it.kind is BenchSLMResolvedActionKind.SetMetadata }
        val kind = item.kind as BenchSLMResolvedActionKind.SetMetadata
        assertTrue(kind.isNewColumn)
        assertEquals("Temperature", kind.columnName)
        assertTrue(item.title.startsWith("Set Temperature (new column) to "))

        viewModel.commitPendingConfirmation()
        advanceUntilIdle()

        coVerify(exactly = 1) { notes.recordBenchValue("inst-1", "sess-1", null, "Temperature", kind.value) }
        assertEquals("note-new", viewModel.valuesTargetClientId)
        collector.cancel()
    }

    @Test
    fun `handleHardwareTrigger CAPTURE_OCR opens static display OCR capture`() = runTest(testDispatcher) {
        val viewModel = buildViewModel(reagentRepository = mockk(relaxed = true))
        advanceUntilIdle()

        viewModel.handleHardwareTrigger(BenchCommandTrigger.CAPTURE_OCR)
        advanceUntilIdle()

        assertEquals(BenchOCRCaptureMode.STATIC_DISPLAY, viewModel.ocrCaptureMode)
        assertEquals("Instrument OCR ready", viewModel.statusBanner)
    }

    @Test
    fun `handleHardwareTrigger LOG_BLE_READING reports error when no readings are connected`() = runTest(testDispatcher) {
        val viewModel = buildViewModel(reagentRepository = mockk(relaxed = true))
        advanceUntilIdle()

        viewModel.handleHardwareTrigger(BenchCommandTrigger.LOG_BLE_READING)
        advanceUntilIdle()

        assertEquals("No BLE sensor reading available to log.", viewModel.statusBanner)
        assertTrue(viewModel.auditLog.first().isError)
    }

    @Test
    fun `narrated value matches only columns of the picked session note`() = runTest(testDispatcher) {
        val picked = StepAnnotationEntity(
            clientId = "note-1", serverId = 31L, sessionClientId = "sess-1", stepClientId = "",
            annotationText = "Run log", annotationType = "text", order = 0, createdAt = 0L
        )
        val notes = mockk<SessionNotesRepository>(relaxed = true) {
            every { observeSessionNotes("inst-1", "sess-1") } returns flowOf(listOf(picked))
            every { benchValuesTarget(any(), any()) } returns "note-1"
            coEvery { loadNoteTable("inst-1", "note-1") } returns MetadataTableDto(
                id = 12L,
                name = "Run log",
                columns = listOf(MetadataColumnDto(id = 90L, name = "characteristics[temperature]", type = "characteristics"))
            )
            coEvery { recordBenchValue(any(), any(), any(), any(), any()) } returns "note-1"
        }
        val viewModel = narrateMetadata(notes, "temperature", "4")
        val collector = backgroundScope.launch { viewModel.benchSlmEnabled.collect {} }
        advanceUntilIdle()

        assertEquals("Run log", viewModel.valuesTargetLabel)
        viewModel.handleUtterance("Used 450 microliters of lysis buffer, starting 15 minute incubation on ice.")
        advanceUntilIdle()

        val batch = viewModel.pendingConfirmation as? PendingBenchMutation.SlmBatch
        val kind = batch!!.proposal.items.single { it.kind is BenchSLMResolvedActionKind.SetMetadata }.kind
            as BenchSLMResolvedActionKind.SetMetadata
        assertFalse(kind.isNewColumn)
        assertEquals("characteristics[temperature]", kind.columnName)

        viewModel.commitPendingConfirmation()
        advanceUntilIdle()

        coVerify(exactly = 1) {
            notes.recordBenchValue("inst-1", "sess-1", "note-1", "characteristics[temperature]", kind.value)
        }
        collector.cancel()
    }

    @Test
    fun `focus mode and checklist triggers update state and persist through store`() = runTest(testDispatcher) {
        val step = ProtocolStepEntity(
            clientId = "step-1",
            sectionClientId = "sec-1",
            stepDescription = "Mix gently",
            order = 0
        )
        val proto = ProtocolWithSectionsAndSteps(
            protocol = ProtocolEntity(clientId = "proto-1", protocolTitle = "Demo", createdAt = 0L, updatedAt = 0L),
            sections = listOf(
                SectionWithSteps(
                    section = ProtocolSectionEntity(clientId = "sec-1", protocolClientId = "proto-1", sectionDescription = "Prep", order = 0),
                    steps = listOf(step)
                )
            )
        )
        val session = SessionEntity(clientId = "sess-1", name = "Run", protocolClientIds = listOf("proto-1"), createdAt = 0L)
        val sessionRepo = mockk<SessionRepository>(relaxed = true) {
            every { observeSession("inst-1", "sess-1") } returns flowOf(session)
            every { observeStepAnnotations("inst-1", "sess-1") } returns flowOf(emptyList())
            every { observeTimeKeepers("inst-1", "sess-1") } returns flowOf(emptyList())
        }
        val protocolRepo = mockk<ProtocolRepository>(relaxed = true) {
            every { observeProtocolWithSectionsAndSteps("inst-1", "proto-1") } returns flowOf(proto)
            every { observeStepReagents("inst-1", "step-1") } returns flowOf(emptyList())
        }
        val checklistStore = mockk<BenchChecklistStore>(relaxed = true) {
            every { observeSession(any(), "sess-1") } returns flowOf(BenchSessionChecklistProgress())
            coEvery { toggleStep(any(), "sess-1", "step-1") } returns true
        }

        val viewModel = buildViewModel(
            reagentRepository = mockk(relaxed = true),
            sessionRepository = sessionRepo,
            protocolRepository = protocolRepo,
            benchChecklistStore = checklistStore
        )
        val stepsJob = backgroundScope.launch { viewModel.orderedSteps.collect {} }
        advanceUntilIdle()

        assertFalse(viewModel.isFocusMode)
        viewModel.handleHardwareTrigger(BenchCommandTrigger.TOGGLE_FOCUS_MODE)
        assertTrue(viewModel.isFocusMode)
        viewModel.handleUtterance("Exit focus mode")
        advanceUntilIdle()
        assertFalse(viewModel.isFocusMode)

        viewModel.handleHardwareTrigger(BenchCommandTrigger.TOGGLE_STEP_COMPLETE)
        advanceUntilIdle()
        coVerify(exactly = 1) { checklistStore.toggleStep(any(), "sess-1", "step-1") }
        assertTrue(viewModel.statusBanner.contains("marked done"))

        stepsJob.cancel()
    }

    @Test
    fun `reset timer command requires confirmation before resetting timekeeper`() = runTest(testDispatcher) {
        val step = ProtocolStepEntity(
            clientId = "step-1",
            sectionClientId = "sec-1",
            stepDescription = "Incubate",
            stepDuration = 600,
            order = 0
        )
        val proto = ProtocolWithSectionsAndSteps(
            protocol = ProtocolEntity(clientId = "proto-1", protocolTitle = "Demo", createdAt = 0L, updatedAt = 0L),
            sections = listOf(
                SectionWithSteps(
                    section = ProtocolSectionEntity(clientId = "sec-1", protocolClientId = "proto-1", sectionDescription = "Prep", order = 0),
                    steps = listOf(step)
                )
            )
        )
        val session = SessionEntity(clientId = "sess-1", name = "Run", protocolClientIds = listOf("proto-1"), createdAt = 0L)
        val tk = info.proteo.cupcakelims.session.data.TimeKeeperEntity(
            clientId = "tk-1",
            sessionClientId = "sess-1",
            stepClientId = "step-1",
            started = false,
            currentDuration = 300,
            originalDuration = 600
        )
        val sessionRepo = mockk<SessionRepository>(relaxed = true) {
            every { observeSession("inst-1", "sess-1") } returns flowOf(session)
            every { observeStepAnnotations("inst-1", "sess-1") } returns flowOf(emptyList())
            every { observeTimeKeepers("inst-1", "sess-1") } returns flowOf(listOf(tk))
        }
        val protocolRepo = mockk<ProtocolRepository>(relaxed = true) {
            every { observeProtocolWithSectionsAndSteps("inst-1", "proto-1") } returns flowOf(proto)
            every { observeStepReagents("inst-1", "step-1") } returns flowOf(emptyList())
        }

        val viewModel = buildViewModel(
            reagentRepository = mockk(relaxed = true),
            sessionRepository = sessionRepo,
            protocolRepository = protocolRepo
        )
        val stepsJob = backgroundScope.launch { viewModel.orderedSteps.collect {} }
        val tkJob = backgroundScope.launch { viewModel.timeKeepers.collect {} }
        advanceUntilIdle()

        viewModel.handleUtterance("Reset timer")
        advanceUntilIdle()
        assertTrue(viewModel.pendingConfirmation is PendingBenchMutation.ResetTimer)
        coVerify(exactly = 0) { sessionRepo.resetStepTimer(any(), any()) }

        viewModel.handleHardwareTrigger(BenchCommandTrigger.CANCEL)
        advanceUntilIdle()
        assertNull(viewModel.pendingConfirmation)
        coVerify(exactly = 0) { sessionRepo.resetStepTimer(any(), any()) }

        viewModel.handleUtterance("Reset timer")
        advanceUntilIdle()
        viewModel.handleHardwareTrigger(BenchCommandTrigger.CONFIRM)
        advanceUntilIdle()
        assertNull(viewModel.pendingConfirmation)
        coVerify(exactly = 1) { sessionRepo.resetStepTimer("inst-1", "tk-1") }

        stepsJob.cancel()
        tkJob.cancel()
    }
}
