package info.proteo.cupcakelims.storage.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StorageLocationRepository
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = StorageLocationViewModel.Factory::class)
class StorageLocationViewModel @AssistedInject constructor(
    @Assisted val parentServerId: Long?,
    instanceRepository: InstanceRepository,
    private val locationRepository: StorageLocationRepository,
    private val reagentRepository: ReagentRepository
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(parentServerId: Long?): StorageLocationViewModel
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val children: StateFlow<List<StorageLocationEntity>> = activeContext
        .flatMapLatest { ctx -> locationRepository.observeChildren(ctx.instanceIdOrNull(), parentServerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val reagents: StateFlow<List<StoredReagentEntity>> = activeContext
        .flatMapLatest { ctx ->
            val locationId = parentServerId
            if (locationId == null) flowOf(emptyList()) else reagentRepository.observeStoredReagents(ctx.instanceIdOrNull(), locationId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var currentLocation by mutableStateOf<StorageLocationEntity?>(null)
        private set

    private var refreshed = false

    init {
        viewModelScope.launch {
            val instanceId = activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()
            if (!refreshed) {
                if (parentServerId != null) {
                    currentLocation = locationRepository.getLocation(instanceId, parentServerId)
                    reagentRepository.refetchStoredReagents(instanceId, parentServerId)
                }
                locationRepository.refetchChildren(instanceId, parentServerId)
                refreshed = true
            }
        }
    }
}
