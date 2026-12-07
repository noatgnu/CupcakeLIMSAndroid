package info.proteo.cupcakelims.storage.ui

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
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.navigation.CreateStoredReagentRoute
import info.proteo.cupcakelims.storage.data.ReagentDto
import info.proteo.cupcakelims.storage.data.ReagentRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

val REAGENT_UNIT_OPTIONS = listOf(
    "nL", "uL", "mL", "L", "ng", "ug", "mg", "g", "kg", "nM", "uM", "mM", "M", "ea", "pieces", "other"
)

@HiltViewModel
class CreateStoredReagentViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val instanceRepository: InstanceRepository,
    private val reagentRepository: ReagentRepository
) : ViewModel() {

    private val route: CreateStoredReagentRoute = savedStateHandle.toRoute<CreateStoredReagentRoute>()
    private val locationServerId: Long = route.locationServerId

    var name by mutableStateOf("")
        private set
    var nameSuggestions by mutableStateOf<List<ReagentDto>>(emptyList())
        private set
    var unit by mutableStateOf(REAGENT_UNIT_OPTIONS.first())
        private set
    var quantity by mutableStateOf("")
        private set
    var molecularWeight by mutableStateOf("")
        private set
    var barcode by mutableStateOf(route.initialBarcode.orEmpty())
        private set
    var hasExpirationDate by mutableStateOf(false)
        private set
    var expirationDate by mutableStateOf("")
        private set
    var lowStockThreshold by mutableStateOf("")
        private set
    var notes by mutableStateOf("")
        private set
    var notifyOnLowStock by mutableStateOf(false)
        private set
    var shareable by mutableStateOf(true)
        private set
    var accessAll by mutableStateOf(false)
        private set
    var pngBase64 by mutableStateOf<String?>(null)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    private var suggestionJob: Job? = null

    val canSave: Boolean
        get() = name.isNotBlank() && unit.isNotBlank() && (quantity.toDoubleOrNull()?.let { it > 0 } == true)

    fun onNameChange(value: String) {
        name = value
        suggestionJob?.cancel()
        if (value.trim().length < 2) {
            nameSuggestions = emptyList()
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(200)
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            nameSuggestions = reagentRepository.searchCatalogReagents(instanceId, value.trim())
        }
    }

    fun selectReagentSuggestion(suggestion: ReagentDto) {
        suggestionJob?.cancel()
        name = suggestion.name
        if (suggestion.unit in REAGENT_UNIT_OPTIONS) {
            unit = suggestion.unit
        }
        nameSuggestions = emptyList()
    }

    fun onUnitChange(value: String) {
        unit = value
    }

    fun onQuantityChange(value: String) {
        if (value.isEmpty() || value.matches(Regex("^\\d*\\.?\\d*$"))) quantity = value
    }

    fun onMolecularWeightChange(value: String) {
        if (value.isEmpty() || value.matches(Regex("^\\d*\\.?\\d*$"))) molecularWeight = value
    }

    fun onBarcodeChange(value: String) {
        barcode = value
    }

    fun onHasExpirationDateChange(value: Boolean) {
        hasExpirationDate = value
    }

    fun onExpirationDateChange(value: String) {
        expirationDate = value
    }

    fun onLowStockThresholdChange(value: String) {
        if (value.isEmpty() || value.matches(Regex("^\\d*\\.?\\d*$"))) lowStockThreshold = value
    }

    fun onNotesChange(value: String) {
        notes = value
    }

    fun onNotifyOnLowStockChange(value: Boolean) {
        notifyOnLowStock = value
    }

    fun onShareableChange(value: Boolean) {
        shareable = value
        if (!value) accessAll = false
    }

    fun onAccessAllChange(value: Boolean) {
        accessAll = value
    }

    fun onPngBase64Change(value: String?) {
        pngBase64 = value
    }

    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val result = reagentRepository.createStoredReagent(
                instanceId = instanceId,
                locationServerId = locationServerId,
                name = name.trim(),
                unit = unit,
                quantity = quantity.toDouble(),
                molecularWeight = molecularWeight.toDoubleOrNull(),
                notes = notes.trim().ifBlank { null },
                barcode = barcode.trim().ifBlank { null },
                shareable = shareable,
                accessAll = if (shareable) accessAll else false,
                pngBase64 = pngBase64,
                expirationDate = if (hasExpirationDate) expirationDate.ifBlank { null } else null,
                lowStockThreshold = lowStockThreshold.toDoubleOrNull(),
                notifyOnLowStock = notifyOnLowStock
            )
            isSaving = false
            result.fold(
                onSuccess = { onSaved() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}
