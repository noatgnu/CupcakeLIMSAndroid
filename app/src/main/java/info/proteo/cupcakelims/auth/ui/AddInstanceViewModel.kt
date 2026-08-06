package info.proteo.cupcakelims.auth.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AddInstanceViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository
) : ViewModel() {

    var label by mutableStateOf("")
        private set
    var baseUrl by mutableStateOf("")
        private set

    val canSubmit: Boolean get() = baseUrl.isNotBlank()

    fun onLabelChange(value: String) {
        label = value
    }

    fun onBaseUrlChange(value: String) {
        baseUrl = value
    }

    fun submit(onAdded: (instanceId: String) -> Unit) {
        if (!canSubmit) return
        viewModelScope.launch {
            val trimmedUrl = baseUrl.trim()
            val instance = instanceRepository.addInstance(
                label = label.trim().ifBlank { trimmedUrl },
                baseUrl = trimmedUrl
            )
            onAdded(instance.id)
        }
    }
}
