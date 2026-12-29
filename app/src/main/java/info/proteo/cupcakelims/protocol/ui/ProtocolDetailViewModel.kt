package info.proteo.cupcakelims.protocol.ui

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
import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import info.proteo.cupcakelims.data.backup.DeletedResourceQuery
import info.proteo.cupcakelims.protocol.data.ProtocolRatingEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolWithSections
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIOExportDto
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIORepository
import info.proteo.cupcakelims.session.data.SessionRepository
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = ProtocolDetailViewModel.Factory::class)
class ProtocolDetailViewModel @AssistedInject constructor(
    @Assisted val clientId: String,
    private val instanceRepository: InstanceRepository,
    private val protocolRepository: ProtocolRepository,
    private val protocolsIORepository: ProtocolsIORepository,
    private val sessionRepository: SessionRepository,
    private val backupReplayRepository: BackupReplayRepository
) : ViewModel() {

    suspend fun lookupDeletion(): List<DeletedResourceDto> {
        val serverId = protocolWithSections.value?.protocol?.serverId ?: return emptyList()
        return backupReplayRepository.lookupDeletedResources(listOf(DeletedResourceQuery("protocol", serverId)))
    }

    @AssistedFactory
    interface Factory {
        fun create(clientId: String): ProtocolDetailViewModel
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val protocolWithSections: StateFlow<ProtocolWithSections?> = activeContext
        .flatMapLatest { ctx -> protocolRepository.observeProtocolWithSections(ctx.instanceIdOrNull(), clientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isSignedIn: StateFlow<Boolean> = activeContext
        .map { it is ActiveContext.Instance }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    var showStartSessionDialog by mutableStateOf(false)
        private set
    var startSessionName by mutableStateOf("")
        private set
    var isStartingSession by mutableStateOf(false)
        private set
    var startSessionError by mutableStateOf<String?>(null)
        private set

    fun openStartSessionDialog() {
        val title = protocolWithSections.value?.protocol?.protocolTitle.orEmpty()
        val now = LocalDateTime.now().format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
        startSessionName = if (title.isBlank()) now else "$title, $now"
        startSessionError = null
        showStartSessionDialog = true
    }

    fun onStartSessionNameChange(value: String) {
        startSessionName = value
    }

    fun dismissStartSessionDialog() {
        if (!isStartingSession) showStartSessionDialog = false
    }

    fun startSession(onStarted: (String) -> Unit) {
        val name = startSessionName.trim()
        if (name.isEmpty() || isStartingSession) return
        viewModelScope.launch {
            isStartingSession = true
            startSessionError = null
            val result = sessionRepository.createSession(
                instanceId = activeContext.value.instanceIdOrNull(),
                name = name,
                enabled = false,
                protocolClientIds = listOf(clientId)
            )
            isStartingSession = false
            result.fold(
                onSuccess = { sessionClientId ->
                    showStartSessionDialog = false
                    onStarted(sessionClientId)
                },
                onFailure = { error ->
                    startSessionError = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
        }
    }

    var showAddSectionDialog by mutableStateOf(false)
        private set
    var newSectionDescription by mutableStateOf("")
        private set
    var editingSectionClientId by mutableStateOf<String?>(null)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun openAddSectionDialog() {
        editingSectionClientId = null
        newSectionDescription = ""
        showAddSectionDialog = true
    }

    fun openEditSectionDialog(section: ProtocolSectionEntity) {
        editingSectionClientId = section.clientId
        newSectionDescription = section.sectionDescription.orEmpty()
        showAddSectionDialog = true
    }

    fun dismissAddSectionDialog() {
        showAddSectionDialog = false
    }

    fun onNewSectionDescriptionChange(value: String) {
        newSectionDescription = value
    }

    var isExporting by mutableStateOf(false)
        private set

    fun exportHtml(onReady: (String) -> Unit) {
        val serverId = protocolWithSections.value?.protocol?.serverId ?: return
        viewModelScope.launch {
            isExporting = true
            errorMessage = null
            protocolRepository.exportUrl(activeContext.value.instanceIdOrNull(), serverId).fold(
                onSuccess = onReady,
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            isExporting = false
        }
    }

    fun saveSection() {
        if (newSectionDescription.isBlank()) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val editingClientId = editingSectionClientId
            val result = if (editingClientId != null) {
                protocolRepository.updateSection(instanceId, editingClientId, newSectionDescription.trim())
            } else {
                protocolRepository.createSection(instanceId, clientId, newSectionDescription.trim())
            }
            isSaving = false
            result.fold(
                onSuccess = { showAddSectionDialog = false },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    fun deleteSection(sectionClientId: String) {
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            protocolRepository.deleteSection(instanceId, sectionClientId).onFailure { error ->
                errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
            }
        }
    }

    var showDeleteProtocolDialog by mutableStateOf(false)
        private set
    var isDeletingProtocol by mutableStateOf(false)
        private set

    fun openDeleteProtocolDialog() {
        showDeleteProtocolDialog = true
    }

    fun dismissDeleteProtocolDialog() {
        showDeleteProtocolDialog = false
    }

    fun deleteProtocol(onDeleted: () -> Unit) {
        viewModelScope.launch {
            isDeletingProtocol = true
            errorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = protocolRepository.deleteProtocol(instanceId, clientId)
            isDeletingProtocol = false
            showDeleteProtocolDialog = false
            result.fold(
                onSuccess = { onDeleted() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }

    var showRatingDialog by mutableStateOf(false)
        private set
    var complexityRating by mutableStateOf(0)
        private set
    var durationRating by mutableStateOf(0)
        private set
    var isSavingRating by mutableStateOf(false)
        private set
    var ratingErrorMessage by mutableStateOf<String?>(null)
        private set

    fun openRatingDialog() {
        val protocolServerId = protocolWithSections.value?.protocol?.serverId ?: return
        ratingErrorMessage = null
        complexityRating = 0
        durationRating = 0
        showRatingDialog = true
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            runCatching { protocolRepository.refetchMyRatings(instanceId) }
            applyExistingRating(protocolRepository.observeRating(instanceId, protocolServerId).first())
        }
    }

    private fun applyExistingRating(rating: ProtocolRatingEntity?) {
        if (rating == null) return
        complexityRating = rating.complexityRating
        durationRating = rating.durationRating
    }

    fun dismissRatingDialog() {
        showRatingDialog = false
    }

    fun onComplexityRatingChange(value: Int) {
        complexityRating = value
    }

    fun onDurationRatingChange(value: Int) {
        durationRating = value
    }

    fun saveRating() {
        val protocolServerId = protocolWithSections.value?.protocol?.serverId ?: return
        viewModelScope.launch {
            isSavingRating = true
            ratingErrorMessage = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val result = protocolRepository.rateProtocol(
                instanceId,
                protocolServerId,
                complexityRating,
                durationRating
            )
            isSavingRating = false
            result.fold(
                onSuccess = { showRatingDialog = false },
                onFailure = { error ->
                    ratingErrorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
        }
    }

    var showProtocolsIOExportDialog by mutableStateOf(false)
        private set
    var protocolsIOExportTarget by mutableStateOf("")
        private set
    var protocolsIOExportScalingFactor by mutableStateOf("1")
        private set
    var isExportingToProtocolsIO by mutableStateOf(false)
        private set
    var protocolsIOExportMessage by mutableStateOf<String?>(null)
        private set
    var protocolsIOExportError by mutableStateOf<String?>(null)
        private set
    var protocolsIOPastExports by mutableStateOf<List<ProtocolsIOExportDto>>(emptyList())
        private set

    fun openProtocolsIOExportDialog() {
        protocolsIOExportTarget = ""
        protocolsIOExportScalingFactor = "1"
        protocolsIOExportMessage = null
        protocolsIOExportError = null
        showProtocolsIOExportDialog = true
        val protocolServerId = protocolWithSections.value?.protocol?.serverId ?: return
        viewModelScope.launch {
            val instanceId = activeContext.value.instanceIdOrNull()
            protocolsIORepository.exports(instanceId, protocolServerId).fold(
                onSuccess = { protocolsIOPastExports = it },
                onFailure = { protocolsIOPastExports = emptyList() }
            )
        }
    }

    fun dismissProtocolsIOExportDialog() {
        showProtocolsIOExportDialog = false
    }

    fun onProtocolsIOExportTargetChange(value: String) {
        protocolsIOExportTarget = value
    }

    fun onProtocolsIOExportScalingFactorChange(value: String) {
        protocolsIOExportScalingFactor = value
    }

    fun exportToProtocolsIO() {
        val protocolServerId = protocolWithSections.value?.protocol?.serverId ?: return
        if (protocolsIOExportTarget.isBlank()) return
        viewModelScope.launch {
            isExportingToProtocolsIO = true
            protocolsIOExportError = null
            val instanceId = activeContext.value.instanceIdOrNull()
            val scalingFactor = protocolsIOExportScalingFactor.toDoubleOrNull() ?: 1.0
            protocolsIORepository.exportProtocol(instanceId, protocolServerId, protocolsIOExportTarget.trim(), scalingFactor).fold(
                onSuccess = { taskId ->
                    protocolsIOExportMessage = "Export queued (task ${taskId.take(8)}…). Check Async Tasks for progress."
                },
                onFailure = { error ->
                    protocolsIOExportError = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
            isExportingToProtocolsIO = false
        }
    }
}
