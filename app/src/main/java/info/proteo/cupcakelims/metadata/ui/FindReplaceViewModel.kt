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
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnRepository
import info.proteo.cupcakelims.metadata.data.canApplyReplacement
import info.proteo.cupcakelims.metadata.data.replaceValueSummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FindReplaceViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val metadataColumnRepository: MetadataColumnRepository
) : ViewModel() {

    var targetColumn by mutableStateOf<MetadataColumnDto?>(null)
        private set
    var oldValue by mutableStateOf("")
        private set
    var newValue by mutableStateOf("")
        private set
    var updatePools by mutableStateOf(true)
        private set
    var isApplying by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var resultMessage by mutableStateOf<String?>(null)
        private set

    val canApply: Boolean
        get() = canApplyReplacement(oldValue, newValue)

    fun open(column: MetadataColumnDto) {
        targetColumn = column
        oldValue = ""
        newValue = ""
        updatePools = true
        errorMessage = null
        resultMessage = null
    }

    fun dismiss() {
        targetColumn = null
        resultMessage = null
    }

    fun dismissResult() {
        resultMessage = null
        targetColumn = null
    }

    fun onOldValueChange(value: String) {
        oldValue = value
    }

    fun onNewValueChange(value: String) {
        newValue = value
    }

    fun onUpdatePoolsChange(value: Boolean) {
        updatePools = value
    }

    fun apply(onCompleted: () -> Unit) {
        val column = targetColumn ?: return
        if (!canApply) return
        viewModelScope.launch {
            isApplying = true
            errorMessage = null
            val result = metadataColumnRepository.replaceColumnValue(
                instanceRepository.activeContext.first().instanceIdOrNull(),
                column.id,
                oldValue,
                newValue,
                updatePools
            )
            isApplying = false
            result.fold(
                onSuccess = { response ->
                    resultMessage = replaceValueSummary(response)
                    onCompleted()
                },
                onFailure = { error ->
                    errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message
                }
            )
        }
    }
}
