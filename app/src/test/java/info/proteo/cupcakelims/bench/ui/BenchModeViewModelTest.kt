package info.proteo.cupcakelims.bench.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchAudioFeedback
import info.proteo.cupcakelims.bench.data.BenchLiveSpeechController
import info.proteo.cupcakelims.bench.data.BenchMediaButtonTrigger
import info.proteo.cupcakelims.bench.data.BenchWakeWordEngine
import info.proteo.cupcakelims.bench.data.BenchWakeWordModelStore
import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.metadata.data.MetadataOntologySuggester
import info.proteo.cupcakelims.ontology.data.OfflineOntologySearch
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.storage.data.CupcakeNFCController
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.storage.data.StorageLocationRepository
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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

    private fun buildViewModel(reagentRepository: ReagentRepository): BenchModeViewModel {
        val instance = KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Instance(instance))
        }
        val sessionRepository = mockk<SessionRepository>(relaxed = true) {
            every { observeSession("inst-1", "sess-1") } returns flowOf(null)
        }
        val transcriptionStore = mockk<TranscriptionStore>(relaxed = true) {
            every { wakeWordEnabled } returns flowOf(false)
            every { wakeWordPhrase } returns flowOf(BenchWakeWordModelStore.DEFAULT_PHRASE)
            every { wakeWordSensitivity } returns flowOf(BenchWakeWordSensitivity.NORMAL_LAB)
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
            protocolRepository = mockk<ProtocolRepository>(relaxed = true),
            reagentRepository = reagentRepository,
            storageLocationRepository = mockk<StorageLocationRepository>(relaxed = true),
            instrumentRepository = mockk<InstrumentRepository>(relaxed = true),
            jobRepository = mockk<JobRepository>(relaxed = true),
            databaseProvider = mockk<CupcakeDatabaseProvider>(relaxed = true),
            ontologySuggester = mockk<MetadataOntologySuggester>(relaxed = true),
            offlineOntologySearch = mockk<OfflineOntologySearch>(relaxed = true),
            transcriptionStore = transcriptionStore,
            wakeWordModelStore = mockk<BenchWakeWordModelStore>(relaxed = true),
            audioFeedback = audioFeedback,
            speechController = speechController,
            wakeWordEngine = mockk<BenchWakeWordEngine>(relaxed = true),
            mediaButtonTrigger = mockk<BenchMediaButtonTrigger>(relaxed = true),
            nfcController = mockk<CupcakeNFCController>(relaxed = true)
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
}
