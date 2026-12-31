package info.proteo.cupcakelims.job.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.instrument.data.BookingAccess
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentBookingPermissions
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.job.data.JobBookingEntity
import info.proteo.cupcakelims.job.data.JobBookingRepository
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.metadata.data.LocalSdrfDocumentStore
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class JobDetailViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val instance = KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")
    private val retired = InstrumentEntity(serverId = 4, name = "Retired Q Exactive", missingSince = 1_700_000_000_000)
    private val exploris = InstrumentEntity(serverId = 5, name = "Exploris 480")
    private val offline = InstrumentEntity(serverId = 6, name = "Offline Orbitrap", acceptsBookings = false)
    private val bookingRepository = mockk<JobBookingRepository>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val vanquish = InstrumentEntity(serverId = 7, name = "Vanquish Neo")
    private val ownedTimsTof = InstrumentEntity(serverId = 8, name = "timsTOF", ownerUsername = "seconduser")
    private val regularUser = InstanceMetadataEntity(currentUserId = 62, username = "seconduser")

    private fun viewModel(
        available: List<InstrumentEntity> = listOf(exploris, offline),
        access: BookingAccess = BookingAccess()
    ): JobDetailViewModel {
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Instance(instance))
            every { currentContext() } returns ActiveContext.Instance(instance)
        }
        val jobRepository = mockk<JobRepository>(relaxed = true) {
            every { observeJob("inst-1", "job-1") } returns flowOf(JobEntity(clientId = "job-1", serverId = 12, instrumentServerId = 4, createdAt = 1, updatedAt = 1))
        }
        every { bookingRepository.observeBookings("inst-1", "job-1") } returns flowOf(
            listOf(
                JobBookingEntity("a", 81, "job-1", "Instrument booking for Retired Q Exactive", 0, 70),
                JobBookingEntity("b", 82, "job-1", "Instrument booking for Exploris 480", 1, 71),
                JobBookingEntity("c", 83, "job-1", "Instrument booking for Unknown", 2, null)
            )
        )
        val instrumentRepository = mockk<InstrumentRepository>(relaxed = true) {
            every { observeInstruments("inst-1") } returns flowOf(listOf(retired, exploris, offline))
            every { observeAvailableInstruments("inst-1") } returns flowOf(available)
            every { observeSyncedBookings("inst-1") } returns flowOf(
                listOf(
                    BookingEntity("u70", 70, 4, 1_700_000_000_000, null, "Run", createdAt = 1),
                    BookingEntity("u71", 71, 5, 1_700_000_000_000, null, "Run", createdAt = 1)
                )
            )
        }
        val sdrfStore = mockk<LocalSdrfDocumentStore>(relaxed = true) { every { documents } returns MutableStateFlow(emptyList()) }
        return JobDetailViewModel(
            "job-1", instanceRepository, jobRepository, mockk(relaxed = true), mockk(relaxed = true),
            sdrfStore, bookingRepository, instrumentRepository,
            mockk<InstrumentBookingPermissions> { coEvery { load(any()) } returns access },
            mockk(relaxed = true)
        )
    }

    @Test
    fun `bookings resolve their usage and instrument and the picker offers only bookable instruments`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        val collectors = listOf(
            launch { viewModel.bookingRows.collect {} },
            launch { viewModel.bookableInstruments.collect {} },
            launch { viewModel.jobInstrument.collect {} }
        )
        advanceUntilIdle()

        val rows = viewModel.bookingRows.value.associateBy { it.booking.serverId }
        assertNotNull(rows[81]?.instrument?.missingSince)
        assertEquals("Exploris 480", rows[82]?.instrument?.name)
        assertNull(rows[83]?.usage)
        assertEquals(listOf(exploris), viewModel.bookableInstruments.value)
        assertEquals(retired, viewModel.jobInstrument.value)
        coVerify { bookingRepository.refresh("inst-1", "job-1") }
        collectors.forEach { it.cancel() }
    }

    @Test
    fun `a successful booking closes the dialog and a failure keeps it open with the message`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        coEvery { bookingRepository.book("inst-1", "job-1", 5, "Exploris 480", any(), any(), "Run") } returns Result.success(Unit)
        viewModel.openBookingDialog()
        viewModel.saveBooking(5, "Exploris 480", "2026-12-20T09:00:00Z", null, "Run")
        advanceUntilIdle()
        assertFalse(viewModel.showBookingDialog)

        coEvery { bookingRepository.book("inst-1", "job-1", 5, "Exploris 480", any(), any(), "Run") } returns Result.failure(IllegalStateException("Instrument is fully booked"))
        viewModel.openBookingDialog()
        viewModel.saveBooking(5, "Exploris 480", "2026-12-20T09:00:00Z", null, "Run")
        advanceUntilIdle()
        assertEquals(true, viewModel.showBookingDialog)
        assertEquals("Instrument is fully booked", viewModel.bookingErrorMessage)
    }

    @Test
    fun `the booking picker offers only instruments the user may book`() = runTest(testDispatcher) {
        val viewModel = viewModel(
            available = listOf(exploris, vanquish, offline, ownedTimsTof),
            access = BookingAccess(regularUser, bookableInstrumentIds = setOf(5))
        )
        val collector = launch { viewModel.bookableInstruments.collect {} }
        viewModel.openBookingDialog()
        advanceUntilIdle()

        assertEquals(listOf(exploris, ownedTimsTof), viewModel.bookableInstruments.value)
        collector.cancel()
    }

    @Test
    fun `staff can book every instrument, including closed ones`() = runTest(testDispatcher) {
        val viewModel = viewModel(
            available = listOf(exploris, vanquish, offline),
            access = BookingAccess(regularUser.copy(isStaff = true), bookableInstrumentIds = emptySet())
        )
        val collector = launch { viewModel.bookableInstruments.collect {} }
        viewModel.openBookingDialog()
        advanceUntilIdle()

        assertEquals(listOf(exploris, vanquish, offline), viewModel.bookableInstruments.value)
        collector.cancel()
    }

    @Test
    fun `when permissions cannot be loaded every open instrument stays bookable`() = runTest(testDispatcher) {
        val viewModel = viewModel(
            available = listOf(exploris, vanquish, offline),
            access = BookingAccess(regularUser, bookableInstrumentIds = null)
        )
        val collector = launch { viewModel.bookableInstruments.collect {} }
        viewModel.openBookingDialog()
        advanceUntilIdle()

        assertEquals(listOf(exploris, vanquish), viewModel.bookableInstruments.value)
        collector.cancel()
    }
}
