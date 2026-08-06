package info.proteo.cupcakelims.instrument.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.instrument.data.MaintenanceLogDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.METADATA_COLUMN_TYPE_OPTIONS
import info.proteo.cupcakelims.navigation.InstrumentDetailRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

val MAINTENANCE_TYPE_OPTIONS = listOf("routine", "emergency", "other")
val MAINTENANCE_STATUS_OPTIONS = listOf("pending", "in_progress", "completed", "requested", "cancelled")

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InstrumentDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    instanceRepository: InstanceRepository,
    private val instrumentRepository: InstrumentRepository
) : ViewModel() {

    val serverId: Long = savedStateHandle.toRoute<InstrumentDetailRoute>().serverId

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveContext.None)

    val instrument: StateFlow<InstrumentEntity?> = activeContext
        .flatMapLatest { ctx -> instrumentRepository.observeInstrument(ctx.instanceIdOrNull(), serverId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val bookings: StateFlow<List<BookingEntity>> = activeContext
        .flatMapLatest { ctx -> instrumentRepository.observeBookings(ctx.instanceIdOrNull(), serverId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var bookingsRefreshed = false

    var maintenanceLogs by mutableStateOf<List<MaintenanceLogDto>>(emptyList())
        private set
    var isLoadingMaintenanceLogs by mutableStateOf(false)
        private set
    var maintenanceListErrorMessage by mutableStateOf<String?>(null)
        private set

    var showLogDialog by mutableStateOf(false)
        private set
    var logDate by mutableStateOf(System.currentTimeMillis())
        private set
    var logType by mutableStateOf(MAINTENANCE_TYPE_OPTIONS.first())
        private set
    var logStatus by mutableStateOf(MAINTENANCE_STATUS_OPTIONS.first())
        private set
    var logDescription by mutableStateOf("")
        private set
    var logNotes by mutableStateOf("")
        private set
    var isSavingLog by mutableStateOf(false)
        private set
    var logErrorMessage by mutableStateOf<String?>(null)
        private set

    var showBookingDialog by mutableStateOf(false)
        private set
    var bookingStartTime by mutableStateOf(System.currentTimeMillis())
        private set
    var bookingIsInProgress by mutableStateOf(true)
        private set
    var bookingEndTime by mutableStateOf(System.currentTimeMillis() + 60 * 60 * 1000)
        private set
    var bookingDescription by mutableStateOf("")
        private set
    var bookingMaintenance by mutableStateOf(false)
        private set
    var isSavingBooking by mutableStateOf(false)
        private set
    var bookingErrorMessage by mutableStateOf<String?>(null)
        private set

    val canSaveBooking: Boolean
        get() = bookingDescription.isNotBlank() && (bookingIsInProgress || bookingEndTime > bookingStartTime)

    private var maintenanceLogsRefreshed = false

    var metadataColumns by mutableStateOf<List<MetadataColumnDto>>(emptyList())
        private set
    var isLoadingMetadata by mutableStateOf(false)
        private set
    var metadataErrorMessage by mutableStateOf<String?>(null)
        private set
    var canEditMetadata by mutableStateOf(false)
        private set

    var showAddFieldDialog by mutableStateOf(false)
        private set
    var newFieldName by mutableStateOf("")
        private set
    var newFieldType by mutableStateOf(METADATA_COLUMN_TYPE_OPTIONS.first())
        private set
    var newFieldValue by mutableStateOf("")
        private set
    var isSavingField by mutableStateOf(false)
        private set
    var fieldDialogErrorMessage by mutableStateOf<String?>(null)
        private set

    var editingColumn by mutableStateOf<MetadataColumnDto?>(null)
        private set
    var editFieldValue by mutableStateOf("")
        private set

    private var metadataRefreshed = false

    init {
        viewModelScope.launch {
            val instanceId = activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()
            if (!bookingsRefreshed) {
                instrumentRepository.refetchBookings(instanceId, serverId)
                bookingsRefreshed = true
            }
            if (!maintenanceLogsRefreshed) {
                isLoadingMaintenanceLogs = true
                instrumentRepository.fetchMaintenanceLogs(instanceId, serverId).fold(
                    onSuccess = { maintenanceLogs = it },
                    onFailure = { error -> maintenanceListErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
                )
                isLoadingMaintenanceLogs = false
                maintenanceLogsRefreshed = true
            }
        }
        viewModelScope.launch {
            instrument.collect { entity ->
                if (entity?.metadataTableId != null && !metadataRefreshed) {
                    metadataRefreshed = true
                    reloadMetadata()
                }
            }
        }
    }

    private suspend fun reloadMetadata() {
        isLoadingMetadata = true
        metadataErrorMessage = null
        val instanceId = activeContext.value.instanceIdOrNull()
        instrumentRepository.fetchMetadataTable(instanceId, serverId).fold(
            onSuccess = { table -> metadataColumns = table.columns; canEditMetadata = table.canEdit },
            onFailure = { error -> metadataErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
        )
        isLoadingMetadata = false
    }

    fun openAddFieldDialog() {
        newFieldName = ""
        newFieldType = METADATA_COLUMN_TYPE_OPTIONS.first()
        newFieldValue = ""
        fieldDialogErrorMessage = null
        showAddFieldDialog = true
    }

    fun dismissAddFieldDialog() {
        showAddFieldDialog = false
    }

    fun onNewFieldNameChange(value: String) {
        newFieldName = value
    }

    fun onNewFieldTypeChange(value: String) {
        newFieldType = value
    }

    fun onNewFieldValueChange(value: String) {
        newFieldValue = value
    }

    fun saveNewField() {
        if (newFieldName.isBlank()) return
        viewModelScope.launch {
            isSavingField = true
            fieldDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = instrumentRepository.addMetadataColumn(
                instanceId, serverId, newFieldName.trim(), newFieldType, newFieldValue.trim().ifBlank { null }
            )
            isSavingField = false
            result.fold(
                onSuccess = { showAddFieldDialog = false; reloadMetadata() },
                onFailure = { error -> fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openEditFieldDialog(column: MetadataColumnDto) {
        editingColumn = column
        editFieldValue = column.value.orEmpty()
        fieldDialogErrorMessage = null
    }

    fun dismissEditFieldDialog() {
        editingColumn = null
    }

    fun onEditFieldValueChange(value: String) {
        editFieldValue = value
    }

    fun saveEditedFieldValue() {
        val column = editingColumn ?: return
        viewModelScope.launch {
            isSavingField = true
            fieldDialogErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = instrumentRepository.updateMetadataValue(instanceId, serverId, column.id, editFieldValue)
            isSavingField = false
            result.fold(
                onSuccess = { editingColumn = null; reloadMetadata() },
                onFailure = { error -> fieldDialogErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun deleteMetadataField(column: MetadataColumnDto) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            instrumentRepository.removeMetadataColumn(instanceId, serverId, column.id).fold(
                onSuccess = { reloadMetadata() },
                onFailure = { error -> metadataErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openBookingDialog() {
        bookingStartTime = System.currentTimeMillis()
        bookingIsInProgress = true
        bookingEndTime = bookingStartTime + 60 * 60 * 1000
        bookingDescription = ""
        bookingMaintenance = false
        bookingErrorMessage = null
        showBookingDialog = true
    }

    fun dismissBookingDialog() {
        showBookingDialog = false
    }

    fun onBookingStartTimeChange(value: Long) {
        bookingStartTime = value
    }

    fun onBookingIsInProgressChange(value: Boolean) {
        bookingIsInProgress = value
    }

    fun onBookingEndTimeChange(value: Long) {
        bookingEndTime = value
    }

    fun onBookingDescriptionChange(value: String) {
        bookingDescription = value
    }

    fun onBookingMaintenanceChange(value: Boolean) {
        bookingMaintenance = value
    }

    fun saveBooking() {
        if (!canSaveBooking) return
        viewModelScope.launch {
            isSavingBooking = true
            bookingErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = instrumentRepository.createBooking(
                instanceId,
                serverId,
                bookingStartTime,
                if (bookingIsInProgress) null else bookingEndTime,
                bookingDescription.trim(),
                bookingMaintenance
            )
            isSavingBooking = false
            result.fold(
                onSuccess = { showBookingDialog = false },
                onFailure = { error -> bookingErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun openLogDialog() {
        logDate = System.currentTimeMillis()
        logType = MAINTENANCE_TYPE_OPTIONS.first()
        logStatus = MAINTENANCE_STATUS_OPTIONS.first()
        logDescription = ""
        logNotes = ""
        logErrorMessage = null
        showLogDialog = true
    }

    fun dismissLogDialog() {
        showLogDialog = false
    }

    fun onLogDateChange(value: Long) {
        logDate = value
    }

    fun onLogTypeChange(value: String) {
        logType = value
    }

    fun onLogStatusChange(value: String) {
        logStatus = value
    }

    fun onLogDescriptionChange(value: String) {
        logDescription = value
    }

    fun onLogNotesChange(value: String) {
        logNotes = value
    }

    private suspend fun reloadMaintenanceLogs() {
        val instanceId = activeContext.value.instanceIdOrNull()
        instrumentRepository.fetchMaintenanceLogs(instanceId, serverId).onSuccess { maintenanceLogs = it }
    }

    fun saveMaintenanceLog() {
        viewModelScope.launch {
            isSavingLog = true
            logErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = instrumentRepository.createMaintenanceLog(
                instanceId,
                serverId,
                logDate,
                logType,
                logStatus,
                logDescription.trim().ifBlank { null },
                logNotes.trim().ifBlank { null }
            )
            isSavingLog = false
            result.fold(
                onSuccess = {
                    showLogDialog = false
                    reloadMaintenanceLogs()
                },
                onFailure = { error -> logErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun completeLog(logId: Long) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            instrumentRepository.completeMaintenanceLog(instanceId, logId).fold(
                onSuccess = { reloadMaintenanceLogs() },
                onFailure = { error -> maintenanceListErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
