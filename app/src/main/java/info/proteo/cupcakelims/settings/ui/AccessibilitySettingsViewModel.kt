package info.proteo.cupcakelims.settings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.core.storage.AppearanceStore
import info.proteo.cupcakelims.ui.theme.ProtocolLineSpacing
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccessibilitySettingsViewModel @Inject constructor(
    private val appearanceStore: AppearanceStore
) : ViewModel() {

    val protocolLineSpacing: StateFlow<ProtocolLineSpacing> = appearanceStore.protocolLineSpacing
        .map { ProtocolLineSpacing.fromKey(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProtocolLineSpacing.NORMAL)

    val useAtkinsonHyperlegible: StateFlow<Boolean> = appearanceStore.useAtkinsonHyperlegible
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val largerTapTargets: StateFlow<Boolean> = appearanceStore.largerTapTargets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setProtocolLineSpacing(spacing: ProtocolLineSpacing) {
        viewModelScope.launch { appearanceStore.setProtocolLineSpacing(spacing.key) }
    }

    fun setUseAtkinsonHyperlegible(enabled: Boolean) {
        viewModelScope.launch { appearanceStore.setUseAtkinsonHyperlegible(enabled) }
    }

    fun setLargerTapTargets(enabled: Boolean) {
        viewModelScope.launch { appearanceStore.setLargerTapTargets(enabled) }
    }
}
