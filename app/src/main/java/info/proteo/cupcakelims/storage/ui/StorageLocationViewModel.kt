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
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.storage.data.CupcakeNFCController
import info.proteo.cupcakelims.storage.data.CupcakeScanPayload
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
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

sealed interface StorageScanResult {
    data class OpenReagent(val clientId: String) : StorageScanResult
    data class OpenLocation(val serverId: Long) : StorageScanResult
    data class OpenInstrument(val serverId: Long) : StorageScanResult
    data class FilterByBarcode(val barcode: String, val unmatched: Boolean) : StorageScanResult
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = StorageLocationViewModel.Factory::class)
class StorageLocationViewModel @AssistedInject constructor(
    @Assisted val parentServerId: Long?,
    instanceRepository: InstanceRepository,
    private val locationRepository: StorageLocationRepository,
    private val reagentRepository: ReagentRepository,
    private val labGroupRepository: LabGroupRepository,
    val nfcController: CupcakeNFCController
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(parentServerId: Long?): StorageLocationViewModel
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val children: StateFlow<List<StorageLocationEntity>> = activeContext
        .flatMapLatest { ctx -> locationRepository.observeChildren(ctx.instanceIdOrNull(), parentServerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allLocations: StateFlow<List<StorageLocationEntity>> = activeContext
        .flatMapLatest { ctx -> locationRepository.observeAll(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val reagents: StateFlow<List<StoredReagentEntity>> = activeContext
        .flatMapLatest { ctx ->
            val locationId = parentServerId
            if (locationId == null) flowOf(emptyList()) else reagentRepository.observeAvailableStoredReagents(ctx.instanceIdOrNull(), locationId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allReagents: StateFlow<List<StoredReagentEntity>> = activeContext
        .flatMapLatest { ctx -> reagentRepository.observeAllAvailableStoredReagents(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val labGroups: StateFlow<List<LabGroupEntity>> = activeContext
        .flatMapLatest { ctx -> labGroupRepository.observeLabGroups(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var currentLocation by mutableStateOf<StorageLocationEntity?>(null)
        private set
    var shareUrl by mutableStateOf<String?>(null)
        private set
    var serverBaseUrl by mutableStateOf<String?>(null)
        private set
    var showAccessDialog by mutableStateOf(false)
        private set
    var isSavingAccess by mutableStateOf(false)
        private set
    var accessErrorMessage by mutableStateOf<String?>(null)
        private set

    private var refreshed = false

    init {
        viewModelScope.launch {
            val instanceId = activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()
            if (!refreshed) {
                val baseUrl = locationRepository.baseUrl(instanceId)
                serverBaseUrl = baseUrl
                if (parentServerId != null) {
                    currentLocation = locationRepository.getLocation(instanceId, parentServerId)
                    shareUrl = CupcakeScanPayloadParser.shareUrlForStorageObject(baseUrl, parentServerId)
                    reagentRepository.refetchStoredReagents(instanceId, parentServerId)
                }
                locationRepository.refetchChildren(instanceId, parentServerId)
                refreshed = true
            }
        }
    }

    fun openAccessDialog() {
        showAccessDialog = true
    }

    fun dismissAccessDialog() {
        showAccessDialog = false
    }

    fun saveLocationAccess(labGroupIds: List<Long>) {
        val locationId = parentServerId ?: return
        viewModelScope.launch {
            isSavingAccess = true
            accessErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            locationRepository.updateLocationAccess(instanceId, locationId, labGroupIds)
                .onSuccess {
                    currentLocation = locationRepository.getLocation(instanceId, locationId)
                    showAccessDialog = false
                }
                .onFailure { error ->
                    accessErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            isSavingAccess = false
        }
    }

    val isTutorialNotebook: Boolean
        get() = TutorialNotebook.isTutorialKey(activeContext.value.instanceIdOrNull())

    fun dismissAccessError() {
        accessErrorMessage = null
    }

    fun bindBarcodeToReagent(reagent: StoredReagentEntity, barcode: String, onDone: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = reagentRepository.updateStoredReagent(
                instanceId = instanceId,
                clientId = reagent.clientId,
                storageLocationServerId = reagent.storageLocationServerId,
                molecularWeight = reagent.molecularWeight,
                notes = reagent.notes,
                barcode = barcode.trim(),
                shareable = reagent.shareable,
                accessAll = reagent.accessAll,
                accessUsers = CupcakeScanPayloadParser.parseIdCsv(reagent.accessUsersCsv),
                accessLabGroups = CupcakeScanPayloadParser.parseIdCsv(reagent.accessLabGroupsCsv),
                pngBase64 = reagent.pngBase64,
                expirationDate = reagent.expirationDate,
                lowStockThreshold = reagent.lowStockThreshold,
                notifyOnLowStock = reagent.notifyOnLowStock
            )
            onDone(result)
        }
    }

    fun resolveScannedPayload(raw: String, onResult: (StorageScanResult) -> Unit) {
        val payload = CupcakeScanPayloadParser.parse(raw) ?: return
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            when (payload) {
                is CupcakeScanPayload.StoredReagent -> {
                    val entity = reagentRepository.fetchStoredReagentByServerId(instanceId, payload.serverId)
                    if (entity != null) {
                        onResult(StorageScanResult.OpenReagent(entity.clientId))
                    } else if (payload.storageObjectServerId != null) {
                        onResult(StorageScanResult.OpenLocation(payload.storageObjectServerId))
                    }
                }
                is CupcakeScanPayload.StorageObject -> {
                    onResult(StorageScanResult.OpenLocation(payload.serverId))
                }
                is CupcakeScanPayload.Instrument -> {
                    onResult(StorageScanResult.OpenInstrument(payload.serverId))
                }
                is CupcakeScanPayload.Barcode -> {
                    val matches = reagentRepository.findByBarcode(instanceId, payload.value)
                    if (matches.size == 1) {
                        onResult(StorageScanResult.OpenReagent(matches.first().clientId))
                    } else {
                        onResult(StorageScanResult.FilterByBarcode(payload.value, unmatched = matches.isEmpty()))
                    }
                }
                is CupcakeScanPayload.BenchAction,
                is CupcakeScanPayload.SessionAnnotation -> Unit
            }
        }
    }
}
