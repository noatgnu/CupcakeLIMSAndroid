package info.proteo.cupcakelims.sync.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncTrigger
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.metadata.data.LocalSdrfAttachCoordinator
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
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
    private val syncTrigger: SyncTrigger,
    private val jobRepository: JobRepository,
    private val metadataTableCacheStore: MetadataTableCacheStore,
    private val localSdrfAttachCoordinator: LocalSdrfAttachCoordinator
) : ViewModel() {

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val entries: StateFlow<List<OutboxEntity>> = activeContext
        .flatMapLatest { ctx -> outboxRepository.observeEntries(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun retryNow() {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            entries.value
                .filter {
                    it.operationType == OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue &&
                        (it.status == "rejected" || it.status == "failed")
                }
                .forEach { localSdrfAttachCoordinator.markWaitingForEntry(it) }
            outboxRepository.requeueFailed(instanceId)
            outboxRepository.retryAllRejected(instanceId)
            syncTrigger.enqueue(pullAll = false)
        }
    }

    fun retry(entry: OutboxEntity) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            if (entry.operationType == OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue) {
                localSdrfAttachCoordinator.markWaitingForEntry(entry)
            }
            if (entry.status == "failed") {
                outboxRepository.requeueFailed(instanceId)
            } else {
                outboxRepository.retryRejected(instanceId, entry.id)
            }
            syncTrigger.enqueue(pullAll = false)
        }
    }

    fun discard(entry: OutboxEntity) {
        viewModelScope.launch {
            if (entry.operationType == OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue) {
                localSdrfAttachCoordinator.markDetachedForEntry(entry)
            }
            outboxRepository.discard(activeContext.first().instanceIdOrNull(), entry.id)
        }
    }

    fun keepMine(entry: OutboxEntity) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            outboxRepository.keepLocalMetadataConflict(instanceId, entry.id)
            syncTrigger.enqueue(pullAll = false)
        }
    }

    fun useServer(entry: OutboxEntity) {
        viewModelScope.launch {
            val instanceId = activeContext.first().instanceIdOrNull()
            val target = outboxRepository.metadataConflictTarget(instanceId, entry.id)
            var tableId = target?.first?.takeIf { it > 0 }
            if (tableId == null && target != null) {
                tableId = metadataTableCacheStore.findColumnMetadata(instanceId, target.second)?.first?.takeIf { it > 0 }
            }
            if (tableId != null) {
                val refreshed = jobRepository.refreshMetadataTableFromServer(instanceId, tableId)
                if (refreshed.isFailure) return@launch
            }
            outboxRepository.discard(instanceId, entry.id)
        }
    }
}
