package info.proteo.cupcakelims.labgroup.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupPermissionDto
import info.proteo.cupcakelims.labgroup.data.LabGroupPermissionFlags
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.labgroup.data.MemberDto
import io.mockk.coEvery
import io.mockk.coVerify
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LabGroupPermissionsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val instance = KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")
    private val repository = mockk<LabGroupRepository>()
    private val metadata = MutableStateFlow<InstanceMetadataEntity?>(null)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { repository.fetchMembers("inst-1", 3) } returns Result.success(
            listOf(MemberDto(7, "jane.doe"), MemberDto(8, "john.doe"))
        )
        coEvery { repository.fetchPermissions("inst-1", 3) } returns Result.success(
            listOf(LabGroupPermissionDto(id = 40, user = 7, labGroup = 3, canView = true, canInvite = true))
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(isStaff: Boolean = true): LabGroupPermissionsViewModel {
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Instance(instance))
        }
        metadata.value = InstanceMetadataEntity(isStaff = isStaff)
        val databaseProvider = mockk<CupcakeDatabaseProvider> {
            every { databaseFor("inst-1").instanceMetadataDao().observe() } returns metadata
        }
        return LabGroupPermissionsViewModel(3, instanceRepository, repository, databaseProvider)
    }

    @Test
    fun `members without a record start with every permission off`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        assertFalse(viewModel.isLoading)
        assertEquals(listOf("jane.doe", "john.doe"), viewModel.members.map { it.username })
        assertTrue(viewModel.permissionFor(7).canInvite)
        assertEquals(LabGroupPermissionFlags(canView = false, canInvite = false, canManage = false, canProcessJobs = false), viewModel.permissionFor(8))
    }

    @Test
    fun `a toggle is shown at once and saved with the member's other permissions`() = runTest(testDispatcher) {
        val desired = LabGroupPermissionFlags(canView = true, canInvite = false, canManage = false, canProcessJobs = false)
        coEvery { repository.setPermission("inst-1", 3, 7, desired) } returns Result.success(
            LabGroupPermissionDto(id = 40, user = 7, labGroup = 3, canView = true)
        )
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setPermission(7, LabGroupPermissionKind.Invite, false)
        assertFalse(viewModel.permissionFor(7).canInvite)
        advanceUntilIdle()

        coVerify { repository.setPermission("inst-1", 3, 7, desired) }
        assertEquals(desired, viewModel.permissionFor(7))
        assertNull(viewModel.errorMessage)
    }

    @Test
    fun `a failed save turns the toggle back and explains why`() = runTest(testDispatcher) {
        coEvery { repository.setPermission("inst-1", 3, 8, any()) } returns Result.failure(IllegalStateException("You don't have permission to manage this lab group"))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setPermission(8, LabGroupPermissionKind.ProcessJobs, true)
        assertTrue(viewModel.permissionFor(8).canProcessJobs)
        advanceUntilIdle()

        assertFalse(viewModel.permissionFor(8).canProcessJobs)
        assertEquals("Couldn't update permission", viewModel.errorTitle)
        assertEquals("You don't have permission to manage this lab group", viewModel.errorMessage)
    }

    @Test
    fun `a manager who is not staff cannot change process jobs`() = runTest(testDispatcher) {
        val viewModel = viewModel(isStaff = false)
        advanceUntilIdle()

        assertFalse(viewModel.canChange(LabGroupPermissionKind.ProcessJobs))
        assertTrue(viewModel.canChange(LabGroupPermissionKind.Invite))
        viewModel.setPermission(8, LabGroupPermissionKind.ProcessJobs, true)
        advanceUntilIdle()

        assertFalse(viewModel.permissionFor(8).canProcessJobs)
        coVerify(exactly = 0) { repository.setPermission(any(), any(), any(), any()) }
    }
}
