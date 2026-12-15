package info.proteo.cupcakelims.sync.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncTrigger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SyncIssuesViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val outboxRepository: OutboxRepository,
    private val syncTrigger: SyncTrigger
) : ViewModel() {

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val entries: StateFlow<List<OutboxEntity>> = activeContext
        .flatMapLatest { ctx -> outboxRepository.observeEntries(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun retryNow() {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            outboxRepository.requeueFailed(instanceId)
            outboxRepository.retryAllRejected(instanceId)
            syncTrigger.enqueue(pullAll = false)
        }
    }

    fun retry(entry: OutboxEntity) {
        viewModelScope.launch {
            outboxRepository.retryRejected(activeContext.first().instanceIdOrNull(), entry.id)
            syncTrigger.enqueue(pullAll = false)
        }
    }

    fun discard(entry: OutboxEntity) {
        viewModelScope.launch {
            outboxRepository.discard(activeContext.first().instanceIdOrNull(), entry.id)
        }
    }
}
