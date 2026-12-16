package info.proteo.cupcakelims.protocolsio.ui

import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIORepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ProtocolsIOAccountSettingsViewModelTest {
    @Test
    fun notebookReadFailureClearsAccountLoadingAndShowsError() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val instances = mockk<InstanceRepository>()
            every { instances.activeContext } returns flow {
                throw IOException("Could not read notebook")
            }
            val viewModel = ProtocolsIOAccountSettingsViewModel(mockk<ProtocolsIORepository>(), instances)

            advanceUntilIdle()

            assertFalse(viewModel.isLoading)
            assertEquals("Could not read notebook", viewModel.errorMessage)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
