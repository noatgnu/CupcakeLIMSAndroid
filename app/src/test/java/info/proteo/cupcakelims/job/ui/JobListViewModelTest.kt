package info.proteo.cupcakelims.job.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.project.data.ProjectRepository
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

class JobListViewModelTest {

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
    fun `job rows name their project and mark a missing one`() = runTest(testDispatcher) {
        val instance = KnownInstance("inst-1", "Lab", "https://example.test/api/v1/")
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Instance(instance))
            every { currentContext() } returns ActiveContext.Instance(instance)
        }
        val jobRepository = mockk<JobRepository>(relaxed = true) {
            every { observeJobs("inst-1") } returns flowOf(
                listOf(
                    JobEntity(clientId = "by-client", projectClientId = "archived", createdAt = 1, updatedAt = 1),
                    JobEntity(clientId = "by-server", projectId = 12, createdAt = 1, updatedAt = 1),
                    JobEntity(clientId = "no-project", createdAt = 1, updatedAt = 1)
                )
            )
        }
        val projectRepository = mockk<ProjectRepository> {
            every { observeProjects("inst-1") } returns flowOf(
                listOf(
                    ProjectEntity(clientId = "archived", serverId = 11, projectName = "Archived Proteomics Study", createdAt = 1, missingSince = 1_700_000_000_000),
                    ProjectEntity(clientId = "live", serverId = 12, projectName = "HEp-3 dormancy", createdAt = 1)
                )
            )
        }
        val viewModel = JobListViewModel(instanceRepository, jobRepository, projectRepository, mockk(relaxed = true))
        val collector = launch { viewModel.projectLabels.collect {} }
        advanceUntilIdle()

        assertEquals(
            mapOf("by-client" to "Archived Proteomics Study · Missing", "by-server" to "HEp-3 dormancy"),
            viewModel.projectLabels.value
        )
        collector.cancel()
    }
}
