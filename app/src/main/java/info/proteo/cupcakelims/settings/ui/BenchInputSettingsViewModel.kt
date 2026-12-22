package info.proteo.cupcakelims.settings.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.bench.data.BenchConfigurableAction
import info.proteo.cupcakelims.bench.data.BenchGameControllerButton
import info.proteo.cupcakelims.bench.data.BenchInputConfiguration
import info.proteo.cupcakelims.bench.data.BenchMediaButton
import info.proteo.cupcakelims.bench.data.BenchRemappableKey
import info.proteo.cupcakelims.bench.data.BenchShortcutBinding
import info.proteo.cupcakelims.core.storage.AppearanceStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BenchInputSettingsViewModel @Inject constructor(
    private val appearanceStore: AppearanceStore
) : ViewModel() {

    val config: StateFlow<BenchInputConfiguration> = appearanceStore.benchInputConfig
        .stateIn(viewModelScope, SharingStarted.Eagerly, BenchInputConfiguration.DEFAULT)

    var shortcutConflictMessage by mutableStateOf<String?>(null)
        private set

    fun setSingleKeyShortcutsEnabled(enabled: Boolean) {
        shortcutConflictMessage = null
        val updated = config.value.copy(singleKeyShortcutsEnabled = enabled)
        viewModelScope.launch { appearanceStore.setBenchInputConfig(updated) }
    }

    fun setTimerShortcut(binding: BenchShortcutBinding) {
        val updated = config.value.withTimerShortcut(binding)
        if (updated == null) {
            shortcutConflictMessage = "Timer and Confirm cannot share the same shortcut."
            return
        }
        shortcutConflictMessage = null
        viewModelScope.launch { appearanceStore.setBenchInputConfig(updated) }
    }

    fun setConfirmShortcut(binding: BenchShortcutBinding) {
        val updated = config.value.withConfirmShortcut(binding)
        if (updated == null) {
            shortcutConflictMessage = "Timer and Confirm cannot share the same shortcut."
            return
        }
        shortcutConflictMessage = null
        viewModelScope.launch { appearanceStore.setBenchInputConfig(updated) }
    }

    fun setMediaAction(button: BenchMediaButton, action: BenchConfigurableAction) {
        val updated = config.value.withAction(button, action)
        viewModelScope.launch { appearanceStore.setBenchInputConfig(updated) }
    }

    fun setKeyAction(key: BenchRemappableKey, action: BenchConfigurableAction) {
        val updated = config.value.withAction(key, action)
        viewModelScope.launch { appearanceStore.setBenchInputConfig(updated) }
    }

    fun setGameControllerAction(button: BenchGameControllerButton, action: BenchConfigurableAction) {
        val updated = config.value.withAction(button, action)
        viewModelScope.launch { appearanceStore.setBenchInputConfig(updated) }
    }

    fun resetToDefaults() {
        shortcutConflictMessage = null
        viewModelScope.launch { appearanceStore.resetBenchInputConfig() }
    }
}
