package info.proteo.cupcakelims.settings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.AppearanceStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppearanceSettingsViewModel @Inject constructor(
    instanceRepository: InstanceRepository,
    private val appearanceStore: AppearanceStore
) : ViewModel() {

    val activeContext: StateFlow<ActiveContext> = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val globalAppearance: StateFlow<String> = appearanceStore.globalAppearance
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "system")

    val instanceOverrideEnabled: StateFlow<Boolean> = activeContext
        .flatMapLatest { ctx ->
            val instanceId = ctx.instanceIdOrNull()
            if (instanceId != null) appearanceStore.instanceOverrideEnabled(instanceId) else flowOf(false)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val instanceAppearance: StateFlow<String> = activeContext
        .flatMapLatest { ctx ->
            val instanceId = ctx.instanceIdOrNull()
            if (instanceId != null) appearanceStore.instanceAppearance(instanceId) else flowOf("system")
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "system")

    val useFixedStepTextSize: StateFlow<Boolean> = appearanceStore.useFixedStepTextSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val stepTextSize: StateFlow<Int> = appearanceStore.stepTextSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 16)

    val keepScreenOn: StateFlow<Boolean> = appearanceStore.keepScreenOn
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setGlobalAppearance(value: String) {
        viewModelScope.launch { appearanceStore.setGlobalAppearance(value) }
    }

    fun setInstanceOverrideEnabled(enabled: Boolean) {
        val instanceId = activeContext.value.instanceIdOrNull() ?: return
        viewModelScope.launch { appearanceStore.setInstanceOverrideEnabled(instanceId, enabled) }
    }

    fun setInstanceAppearance(value: String) {
        val instanceId = activeContext.value.instanceIdOrNull() ?: return
        viewModelScope.launch { appearanceStore.setInstanceAppearance(instanceId, value) }
    }

    fun setUseFixedStepTextSize(value: Boolean) {
        viewModelScope.launch { appearanceStore.setUseFixedStepTextSize(value) }
    }

    fun setStepTextSize(value: Int) {
        viewModelScope.launch { appearanceStore.setStepTextSize(value) }
    }

    fun setKeepScreenOn(value: Boolean) {
        viewModelScope.launch { appearanceStore.setKeepScreenOn(value) }
    }
}
