package info.proteo.cupcakelims.metadata.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.metadata.data.MetadataTableBrowserRepository
import info.proteo.cupcakelims.metadata.data.MetadataTableListItemDto
import info.proteo.cupcakelims.metadata.data.MetadataTablePage
import info.proteo.cupcakelims.metadata.data.MetadataTableSearchFilters
import info.proteo.cupcakelims.metadata.data.MetadataTableUpdateOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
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

class MetadataTablesBrowserViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val instance = KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")
    private val repository = mockk<MetadataTableBrowserRepository>()
    private val table = MetadataTableListItemDto(id = 5, name = "HEp-3 plate", sampleCount = 6, canEdit = true, labGroup = 7)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { repository.search("inst-1", any(), 25, any()) } returns Result.success(MetadataTablePage(60, listOf(table)))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(isStaff: Boolean = false): MetadataTablesBrowserViewModel {
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Instance(instance))
            every { currentContext() } returns ActiveContext.Instance(instance)
        }
        val databaseProvider = mockk<CupcakeDatabaseProvider> {
            every { databaseFor("inst-1").instanceMetadataDao().observe() } returns MutableStateFlow(InstanceMetadataEntity(isStaff = isStaff))
        }
        return MetadataTablesBrowserViewModel(instanceRepository, repository, mockk(relaxed = true), databaseProvider)
    }

    @Test
    fun `paging moves by a page and stops at the ends`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        viewModel.reload()
        advanceUntilIdle()
        assertEquals(60, viewModel.totalCount)

        viewModel.previousPage()
        viewModel.nextPage()
        advanceUntilIdle()
        viewModel.nextPage()
        advanceUntilIdle()
        viewModel.nextPage()
        advanceUntilIdle()

        assertEquals(50, viewModel.offset)
        coVerify { repository.search("inst-1", any(), 25, 25) }
        coVerify { repository.search("inst-1", any(), 25, 50) }
        coVerify(exactly = 0) { repository.search("inst-1", any(), 25, 75) }
    }

    @Test
    fun `changing a filter starts again from the first page and admin view needs staff`() = runTest(testDispatcher) {
        val viewModel = viewModel(isStaff = false)
        val collector = launch { viewModel.isStaff.collect {} }
        viewModel.reload()
        advanceUntilIdle()
        viewModel.nextPage()
        advanceUntilIdle()

        val sent = slot<MetadataTableSearchFilters>()
        coEvery { repository.search("inst-1", capture(sent), 25, 0) } returns Result.success(MetadataTablePage(1, listOf(table)))
        viewModel.applyFilters { it.copy(showShared = true, adminView = true) }
        advanceUntilIdle()

        assertEquals(0, viewModel.offset)
        assertTrue(sent.captured.showShared)
        assertFalse(sent.captured.adminView)
        collector.cancel()
    }

    @Test
    fun `reducing the sample count asks first and saving again confirms it`() = runTest(testDispatcher) {
        coEvery { repository.update("inst-1", 5, match { it.sampleCountConfirmed == null }) } returns
            Result.success(MetadataTableUpdateOutcome.NeedsSampleCountConfirmation("Reducing the sample count from 6 to 4 removes the values in samples 5 to 6."))
        coEvery { repository.update("inst-1", 5, match { it.sampleCountConfirmed == true }) } returns
            Result.success(MetadataTableUpdateOutcome.Saved)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.startEditing(table)
        viewModel.updateDraft { it.copy(sampleCount = "4", name = "HEp-3 plate A") }
        viewModel.saveEdit()
        advanceUntilIdle()
        assertEquals("Reducing the sample count from 6 to 4 removes the values in samples 5 to 6.", viewModel.sampleCountConfirmation)
        assertEquals("HEp-3 plate A", viewModel.editDraft?.name)

        viewModel.saveEdit(confirmed = true)
        advanceUntilIdle()

        assertNull(viewModel.editDraft)
        assertNull(viewModel.sampleCountConfirmation)
        coVerify {
            repository.update("inst-1", 5, match { it.sampleCountConfirmed == true && it.sampleCount == 4 && it.name == "HEp-3 plate A" && it.labGroup == 7L })
        }
    }

    @Test
    fun `deleting asks for confirmation then reloads`() = runTest(testDispatcher) {
        coEvery { repository.delete("inst-1", 5) } returns Result.success(Unit)
        val viewModel = viewModel()
        viewModel.reload()
        advanceUntilIdle()

        viewModel.requestDelete(table)
        assertEquals(table, viewModel.pendingDeletion)
        viewModel.confirmDelete()
        advanceUntilIdle()

        assertNull(viewModel.pendingDeletion)
        coVerify(exactly = 1) { repository.delete("inst-1", 5) }
        coVerify(atLeast = 2) { repository.search("inst-1", any(), 25, 0) }
    }
}
