package info.proteo.cupcakelims.metadata.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.metadata.data.LocalSdrfAttachCoordinator
import info.proteo.cupcakelims.metadata.data.LocalSdrfBundledTemplate
import info.proteo.cupcakelims.metadata.data.LocalSdrfDocument
import info.proteo.cupcakelims.metadata.data.LocalSdrfDocumentStore
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LocalSdrfBrowserViewModel @Inject constructor(
    private val store: LocalSdrfDocumentStore,
    private val attachCoordinator: LocalSdrfAttachCoordinator,
    private val instanceRepository: InstanceRepository
) : ViewModel() {

    val documents: StateFlow<List<LocalSdrfDocument>> = store.documents
    val bundledTemplates: List<LocalSdrfBundledTemplate> get() = store.bundledTemplates

    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun reload() {
        store.reload()
    }

    fun clearError() {
        errorMessage = null
    }

    fun createFromTemplate(
        template: LocalSdrfBundledTemplate,
        name: String,
        sampleCount: Int
    ): LocalSdrfDocument? = runCatching {
        store.createFromTemplate(template, name.trim().ifEmpty { template.name }, sampleCount)
    }.onFailure { error ->
        errorMessage = error.message ?: "Failed to create SDRF document"
    }.getOrNull()

    fun createBlank(name: String, sampleCount: Int): LocalSdrfDocument? = runCatching {
        store.createBlank(name.trim().ifEmpty { "Untitled SDRF" }, sampleCount)
    }.onFailure { error ->
        errorMessage = error.message ?: "Failed to create blank SDRF document"
    }.getOrNull()

    fun importFromUri(uri: Uri): LocalSdrfDocument? = runCatching {
        store.importFromUri(uri)
    }.onFailure { error ->
        errorMessage = error.message ?: "Failed to import SDRF file"
    }.getOrNull()

    fun delete(documentId: String) {
        viewModelScope.launch {
            attachCoordinator.deleteDocument(instanceRepository.currentContext().instanceIdOrNull(), documentId)
        }
    }
}
