package info.proteo.cupcakelims.settings.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.ontology.data.SdrfSchema
import info.proteo.cupcakelims.ontology.data.SdrfSchemaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class MetadataSettingsViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val preferencesStore: OntologyPreferencesStore,
    private val sdrfSchemaStore: SdrfSchemaStore
) : ViewModel() {

    var schemas by mutableStateOf<List<SdrfSchema>>(emptyList())
        private set
    var defaultSchema by mutableStateOf("")
        private set
    var isInstance by mutableStateOf(false)
        private set
    var overrideEnabled by mutableStateOf(false)
        private set
    var instanceSchema by mutableStateOf("")
        private set
    var isSchemaDataAvailable by mutableStateOf(true)
        private set

    private var instanceId: String? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val context = withContext(Dispatchers.Main.immediate) { instanceRepository.activeContext.first() }
            instanceId = context.instanceIdOrNull()
            isInstance = context is ActiveContext.Instance
            isSchemaDataAvailable = sdrfSchemaStore.isAvailable()
            schemas = sdrfSchemaStore.schemas()
            defaultSchema = preferencesStore.defaultSdrfSchema.first()
            instanceId?.let { id ->
                overrideEnabled = preferencesStore.instanceOverrideEnabled(id).first()
                instanceSchema = preferencesStore.instanceSdrfSchema(id).first()
            }
        }
    }

    fun onDefaultSchemaChange(name: String) {
        defaultSchema = name
        viewModelScope.launch { preferencesStore.setDefaultSdrfSchema(name) }
    }

    fun onOverrideEnabledChange(enabled: Boolean) {
        val id = instanceId ?: return
        overrideEnabled = enabled
        viewModelScope.launch {
            preferencesStore.setInstanceOverrideEnabled(id, enabled)
            if (enabled && instanceSchema.isEmpty()) {
                instanceSchema = defaultSchema
                preferencesStore.setInstanceSdrfSchema(id, defaultSchema)
            }
        }
    }

    fun onInstanceSchemaChange(name: String) {
        val id = instanceId ?: return
        instanceSchema = name
        viewModelScope.launch { preferencesStore.setInstanceSdrfSchema(id, name) }
    }

    fun labelFor(name: String): String =
        if (name.isEmpty()) {
            "None (show all schemas)"
        } else {
            schemas.firstOrNull { it.name == name }?.label ?: name
        }
}
