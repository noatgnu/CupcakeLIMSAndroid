package info.proteo.cupcakelims.metadata.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.metadata.data.MetadataTableTemplateDto
import info.proteo.cupcakelims.metadata.data.NewTableTemplateDraft
import info.proteo.cupcakelims.metadata.data.TemplateManagementRepository
import info.proteo.cupcakelims.ontology.data.SdrfSchema
import info.proteo.cupcakelims.ontology.data.SdrfSchemaStore
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TableTemplatesViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val repository: TemplateManagementRepository,
    private val sdrfSchemaStore: SdrfSchemaStore,
    labGroupRepository: LabGroupRepository
) : ViewModel() {

    val labGroups: StateFlow<List<LabGroupEntity>> = instanceRepository.activeContext
        .flatMapLatest { ctx -> labGroupRepository.observeLabGroups(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var templates by mutableStateOf<List<MetadataTableTemplateDto>>(emptyList())
        private set
    var search by mutableStateOf("")
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorTitle by mutableStateOf("")
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var newDraft by mutableStateOf<NewTableTemplateDraft?>(null)
        private set
    var isCreating by mutableStateOf(false)
        private set
    var schemas by mutableStateOf<List<SdrfSchema>>(emptyList())
        private set
    var pendingDeletion by mutableStateOf<MetadataTableTemplateDto?>(null)
        private set

    val visibleTemplates: List<MetadataTableTemplateDto>
        get() = search.trim().let { query -> if (query.isEmpty()) templates else templates.filter { it.name.contains(query, true) } }

    private suspend fun instanceId(): String? =
        instanceRepository.activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()

    private fun fail(title: String, error: Throwable) {
        errorTitle = title
        errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
    }

    fun reload() {
        viewModelScope.launch {
            isLoading = true
            repository.editableTableTemplates(instanceId()).fold(
                onSuccess = { templates = it },
                onFailure = { fail("Couldn't load templates", it) }
            )
            isLoading = false
        }
    }

    fun onSearchChange(value: String) {
        search = value
    }

    fun dismissError() {
        errorMessage = null
    }

    fun openNewTemplate() {
        newDraft = NewTableTemplateDraft()
        viewModelScope.launch { schemas = runCatching { sdrfSchemaStore.schemas() }.getOrDefault(emptyList()) }
    }

    fun updateNewTemplate(transform: (NewTableTemplateDraft) -> NewTableTemplateDraft) {
        newDraft = newDraft?.let(transform)
    }

    fun dismissNewTemplate() {
        newDraft = null
    }

    fun createTemplate(onCreated: (Long) -> Unit) {
        val draft = newDraft ?: return
        if (!draft.canCreate || isCreating) return
        isCreating = true
        viewModelScope.launch {
            val instanceId = instanceId()
            val description = draft.description.trim().ifEmpty { null }
            val result = if (draft.fromSchemas) {
                repository.createTableTemplateFromSchemas(instanceId, draft.name.trim(), draft.selectedSchemas.sorted(), description, draft.labGroupId)
            } else {
                repository.createBlankTableTemplate(instanceId, draft.name.trim(), description, draft.labGroupId)
            }
            result.fold(
                onSuccess = { created ->
                    newDraft = null
                    templates = listOf(created) + templates
                    onCreated(created.id)
                },
                onFailure = { fail("Couldn't create template", it) }
            )
            isCreating = false
        }
    }

    fun duplicate(template: MetadataTableTemplateDto) {
        viewModelScope.launch {
            repository.duplicateTableTemplate(instanceId(), template.id).fold(
                onSuccess = { copy -> templates = listOf(copy) + templates },
                onFailure = { fail("Couldn't duplicate template", it) }
            )
        }
    }

    fun requestDelete(template: MetadataTableTemplateDto) {
        pendingDeletion = template
    }

    fun cancelDelete() {
        pendingDeletion = null
    }

    fun confirmDelete() {
        val template = pendingDeletion ?: return
        pendingDeletion = null
        viewModelScope.launch {
            repository.deleteTableTemplate(instanceId(), template.id).fold(
                onSuccess = { templates = templates.filterNot { it.id == template.id } },
                onFailure = { fail("Couldn't delete template", it) }
            )
        }
    }
}
