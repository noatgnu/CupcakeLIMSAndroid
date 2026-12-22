package info.proteo.cupcakelims.ui.theme

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchInputConfiguration
import info.proteo.cupcakelims.core.storage.AppearanceStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppThemeViewModel @Inject constructor(
    instanceRepository: InstanceRepository,
    appearanceStore: AppearanceStore
) : ViewModel() {

    val appearance: StateFlow<String> = instanceRepository.activeContext
        .flatMapLatest { ctx -> appearanceStore.effectiveAppearance(ctx) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "system")

    val protocolLineSpacing: StateFlow<String> = appearanceStore.protocolLineSpacing
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "normal")

    val useAtkinsonHyperlegible: StateFlow<Boolean> = appearanceStore.useAtkinsonHyperlegible
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val useFixedStepTextSize: StateFlow<Boolean> = appearanceStore.useFixedStepTextSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val stepTextSize: StateFlow<Int> = appearanceStore.stepTextSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 16)

    val largerTapTargets: StateFlow<Boolean> = appearanceStore.largerTapTargets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val benchInputConfig: StateFlow<BenchInputConfiguration> = appearanceStore.benchInputConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BenchInputConfiguration.DEFAULT)
}
