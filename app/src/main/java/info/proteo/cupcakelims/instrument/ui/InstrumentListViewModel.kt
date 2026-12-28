package info.proteo.cupcakelims.instrument.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.sync.SyncTrigger
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InstrumentListViewModel @Inject constructor(
    instanceRepository: InstanceRepository,
    private val instrumentRepository: InstrumentRepository,
    private val syncTrigger: SyncTrigger
) : ViewModel() {

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val instruments: StateFlow<List<InstrumentEntity>> = activeContext
        .flatMapLatest { ctx -> instrumentRepository.observeAvailableInstruments(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun syncNow() {
        syncTrigger.enqueue(pullAll = true)
    }
}
