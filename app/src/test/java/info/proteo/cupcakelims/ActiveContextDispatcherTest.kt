package info.proteo.cupcakelims

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import info.proteo.cupcakelims.core.storage.ActiveContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveContextDispatcherTest {
    @Test
    fun contextReadsResumeOnTheViewModelDispatcher() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val mainThread = Thread.currentThread()
            val coldFlow = flow {
                emit(ActiveContext.Standalone)
            }.flowOn(Dispatchers.IO)
            val cachedContext = MutableStateFlow<ActiveContext?>(null)
            val viewModel = object : ViewModel() {}
            viewModel.viewModelScope.launch {
                coldFlow.first()
                assertSame(mainThread, Thread.currentThread())
            }.join()
            val read = viewModel.viewModelScope.launch {
                cachedContext.filterNotNull().first()
                assertSame(mainThread, Thread.currentThread())
            }
            testScheduler.runCurrent()
            assertFalse(read.isCompleted)
            cachedContext.value = ActiveContext.Standalone
            read.join()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
