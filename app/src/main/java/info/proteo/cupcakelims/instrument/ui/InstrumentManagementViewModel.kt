package info.proteo.cupcakelims.instrument.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.access.data.AccessRepository
import info.proteo.cupcakelims.access.data.UserDto
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.instrument.data.AttachmentFile
import info.proteo.cupcakelims.instrument.data.CreateContactDetailRequest
import info.proteo.cupcakelims.instrument.data.CreateInstrumentPermissionRequest
import info.proteo.cupcakelims.instrument.data.InstrumentFileDto
import info.proteo.cupcakelims.instrument.data.InstrumentManagementRepository
import info.proteo.cupcakelims.instrument.data.InstrumentPermissionDto
import info.proteo.cupcakelims.instrument.data.MaintenanceLogAnnotationDto
import info.proteo.cupcakelims.instrument.data.SupportInformationDraft
import info.proteo.cupcakelims.instrument.data.SupportInformationDto
import info.proteo.cupcakelims.instrument.data.UpdateInstrumentPermissionRequest
import info.proteo.cupcakelims.session.data.AnnotationFolderDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ContactDraft(
    val supportId: Long,
    val asVendor: Boolean,
    val name: String = "",
    val email: String = "",
    val phone: String = ""
) {
    val canSave: Boolean get() = name.isNotBlank()

    fun details(): List<CreateContactDetailRequest> = buildList {
        email.trim().takeIf { it.isNotEmpty() }?.let { add(CreateContactDetailRequest("Email", "email", it)) }
        phone.trim().takeIf { it.isNotEmpty() }?.let { add(CreateContactDetailRequest("Phone", "phone", it)) }
    }
}

@HiltViewModel(assistedFactory = InstrumentManagementViewModel.Factory::class)
class InstrumentManagementViewModel @AssistedInject constructor(
    @Assisted val instrumentId: Long,
    private val instanceRepository: InstanceRepository,
    private val repository: InstrumentManagementRepository,
    private val accessRepository: AccessRepository,
    private val databaseProvider: CupcakeDatabaseProvider
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(instrumentId: Long): InstrumentManagementViewModel
    }

    var isStaff by mutableStateOf(false)
        private set
    var canManageAccess by mutableStateOf(false)
        private set
    var supportInformation by mutableStateOf<List<SupportInformationDto>>(emptyList())
        private set
    var supportDraft by mutableStateOf<SupportInformationDraft?>(null)
        private set
    var contactDraft by mutableStateOf<ContactDraft?>(null)
        private set
    var permissions by mutableStateOf<List<InstrumentPermissionDto>>(emptyList())
        private set
    var userQuery by mutableStateOf("")
        private set
    var userResults by mutableStateOf<List<UserDto>>(emptyList())
        private set
    var openLogId by mutableStateOf<Long?>(null)
        private set
    var attachments by mutableStateOf<List<MaintenanceLogAnnotationDto>>(emptyList())
        private set
    var noteText by mutableStateOf("")
        private set
    var isShowingFiles by mutableStateOf(false)
        private set
    var fileFolders by mutableStateOf<List<AnnotationFolderDto>>(emptyList())
        private set
    var instrumentFiles by mutableStateOf<List<InstrumentFileDto>>(emptyList())
        private set
    var selectedFolderId by mutableStateOf<Long?>(null)
        private set
    var fileDescription by mutableStateOf("")
        private set
    var hasLoadedFolders by mutableStateOf(false)
        private set
    var isBusy by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    private var currentUserId: Long? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val instanceId = instanceId()
            val me = databaseProvider.databaseFor(instanceId).instanceMetadataDao().observe().first()
            isStaff = me?.isStaff == true
            currentUserId = me?.currentUserId
            repository.supportDetail(instanceId, instrumentId).fold(
                onSuccess = { detail ->
                    supportInformation = detail.supportInformation
                    canManageAccess = isStaff || (detail.user != null && detail.user == currentUserId) || ownManagePermission(instanceId)
                },
                onFailure = ::fail
            )
        }
    }

    private suspend fun ownManagePermission(instanceId: String?): Boolean {
        val me = currentUserId ?: return false
        return repository.permissions(instanceId, instrumentId, me).getOrNull().orEmpty().any { it.user == me && it.canManage }
    }

    private suspend fun instanceId(): String? =
        instanceRepository.activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()

    private fun fail(error: Throwable) {
        errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
    }

    fun dismissError() {
        errorMessage = null
    }

    private fun busy(block: suspend (String?) -> Unit) {
        viewModelScope.launch {
            isBusy = true
            block(instanceId())
            isBusy = false
        }
    }

    private suspend fun reloadSupport(instanceId: String?) {
        repository.supportDetail(instanceId, instrumentId).fold(onSuccess = { supportInformation = it.supportInformation }, onFailure = ::fail)
    }

    fun newSupport() {
        supportDraft = SupportInformationDraft()
    }

    fun editSupport(info: SupportInformationDto) {
        supportDraft = SupportInformationDraft.from(info)
    }

    fun updateSupportDraft(draft: SupportInformationDraft) {
        supportDraft = draft
    }

    fun dismissSupportDraft() {
        supportDraft = null
    }

    fun saveSupport() {
        val draft = supportDraft?.takeIf { it.canSave } ?: return
        busy { instanceId ->
            repository.saveSupportInformation(instanceId, instrumentId, draft, supportInformation.map { it.id }).fold(
                onSuccess = {
                    supportDraft = null
                    reloadSupport(instanceId)
                },
                onFailure = ::fail
            )
        }
    }

    fun deleteSupport(info: SupportInformationDto) {
        busy { instanceId ->
            repository.deleteSupportInformation(instanceId, info.id).fold(onSuccess = { reloadSupport(instanceId) }, onFailure = ::fail)
        }
    }

    fun newContact(info: SupportInformationDto, asVendor: Boolean) {
        contactDraft = ContactDraft(info.id, asVendor)
    }

    fun updateContactDraft(draft: ContactDraft) {
        contactDraft = draft
    }

    fun dismissContactDraft() {
        contactDraft = null
    }

    fun saveContact() {
        val draft = contactDraft?.takeIf { it.canSave } ?: return
        val support = supportInformation.firstOrNull { it.id == draft.supportId } ?: return
        busy { instanceId ->
            repository.addContact(instanceId, support, draft.asVendor, draft.name.trim(), draft.details()).fold(
                onSuccess = {
                    contactDraft = null
                    reloadSupport(instanceId)
                },
                onFailure = ::fail
            )
        }
    }

    fun removeContact(contactId: Long) {
        busy { instanceId ->
            repository.removeContact(instanceId, contactId).fold(onSuccess = { reloadSupport(instanceId) }, onFailure = ::fail)
        }
    }

    fun loadPermissions() {
        busy { instanceId ->
            repository.permissions(instanceId, instrumentId).fold(
                onSuccess = { permissions = it.filter { permission -> permission.instrument == instrumentId } },
                onFailure = ::fail
            )
        }
    }

    fun searchUsers(query: String) {
        userQuery = query
        searchJob?.cancel()
        if (query.isBlank()) {
            userResults = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            val granted = permissions.map { it.user }.toSet()
            userResults = accessRepository.searchUsers(instanceId(), query).filterNot { it.id in granted }
        }
    }

    fun grant(user: UserDto) {
        busy { instanceId ->
            repository.grantPermission(
                instanceId,
                CreateInstrumentPermissionRequest(user.id, instrumentId, canView = true, canBook = true, canManage = false)
            ).fold(
                onSuccess = { created ->
                    permissions = permissions + created
                    userQuery = ""
                    userResults = emptyList()
                },
                onFailure = ::fail
            )
        }
    }

    fun setPermission(permission: InstrumentPermissionDto, canView: Boolean, canBook: Boolean, canManage: Boolean) {
        val view = canView || canBook || canManage
        busy { instanceId ->
            repository.updatePermission(instanceId, permission.id, UpdateInstrumentPermissionRequest(view, canBook, canManage)).fold(
                onSuccess = { updated -> permissions = permissions.map { if (it.id == updated.id) updated else it } },
                onFailure = ::fail
            )
        }
    }

    fun revoke(permission: InstrumentPermissionDto) {
        busy { instanceId ->
            repository.revokePermission(instanceId, permission.id).fold(
                onSuccess = { permissions = permissions.filterNot { it.id == permission.id } },
                onFailure = ::fail
            )
        }
    }

    fun openAttachments(logId: Long) {
        openLogId = logId
        attachments = emptyList()
        noteText = ""
        busy { instanceId -> reloadAttachments(instanceId, logId) }
    }

    fun closeAttachments() {
        openLogId = null
    }

    private suspend fun reloadAttachments(instanceId: String?, logId: Long) {
        repository.maintenanceAttachments(instanceId, logId).fold(
            onSuccess = { attachments = it.filter { attachment -> attachment.maintenanceLog == logId } },
            onFailure = ::fail
        )
    }

    fun updateNoteText(value: String) {
        noteText = value
    }

    fun addNote() {
        val logId = openLogId ?: return
        val text = noteText.trim().takeIf { it.isNotEmpty() } ?: return
        busy { instanceId ->
            repository.addMaintenanceNote(instanceId, logId, text).fold(
                onSuccess = {
                    noteText = ""
                    reloadAttachments(instanceId, logId)
                },
                onFailure = ::fail
            )
        }
    }

    fun attachFile(read: () -> AttachmentFile?) {
        val logId = openLogId ?: return
        busy { instanceId ->
            val file = withContext(Dispatchers.IO) { runCatching { read() }.getOrNull() }
            if (file == null) {
                errorMessage = "Couldn't read the selected file"
                return@busy
            }
            repository.uploadMaintenanceAttachment(instanceId, logId, file).fold(
                onSuccess = { reloadAttachments(instanceId, logId) },
                onFailure = ::fail
            )
        }
    }

    fun deleteAttachment(attachment: MaintenanceLogAnnotationDto) {
        val logId = openLogId ?: return
        busy { instanceId ->
            repository.deleteMaintenanceAttachment(instanceId, attachment.id).fold(
                onSuccess = { reloadAttachments(instanceId, logId) },
                onFailure = ::fail
            )
        }
    }

    val canUploadToSelectedFolder: Boolean
        get() {
            val folder = fileFolders.firstOrNull { it.id == selectedFolderId } ?: return false
            return canManageAccess && (folder.folderName != "Maintenance" || isStaff)
        }

    fun openFiles() {
        isShowingFiles = true
        fileDescription = ""
        busy { instanceId ->
            if (fileFolders.isEmpty()) {
                repository.instrumentFolders(instanceId, instrumentId).fold(
                    onSuccess = { folders ->
                        fileFolders = folders
                        if (selectedFolderId == null) selectedFolderId = folders.firstOrNull()?.id
                    },
                    onFailure = ::fail
                )
            }
            hasLoadedFolders = true
            reloadFiles(instanceId)
        }
    }

    fun closeFiles() {
        isShowingFiles = false
    }

    fun selectFolder(folderId: Long) {
        selectedFolderId = folderId
    }

    fun updateFileDescription(value: String) {
        fileDescription = value
    }

    private suspend fun reloadFiles(instanceId: String?) {
        repository.instrumentFiles(instanceId, instrumentId).fold(onSuccess = { instrumentFiles = it }, onFailure = ::fail)
    }

    fun uploadFile(read: () -> AttachmentFile?) {
        val folderId = selectedFolderId ?: return
        busy { instanceId ->
            val file = withContext(Dispatchers.IO) { runCatching { read() }.getOrNull() }
            if (file == null) {
                errorMessage = "Couldn't read the selected file"
                return@busy
            }
            repository.uploadInstrumentFile(instanceId, instrumentId, folderId, fileDescription.trim(), file).fold(
                onSuccess = {
                    fileDescription = ""
                    errorMessage = null
                    reloadFiles(instanceId)
                },
                onFailure = ::fail
            )
        }
    }

    fun deleteFile(file: InstrumentFileDto) {
        busy { instanceId ->
            repository.deleteInstrumentFile(instanceId, file.id).fold(
                onSuccess = { instrumentFiles = instrumentFiles.filterNot { it.id == file.id } },
                onFailure = ::fail
            )
        }
    }
}
