package info.proteo.cupcakelims.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.AuthRepository
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class InstanceListViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    val knownInstances: StateFlow<List<KnownInstance>> = instanceRepository.knownInstances
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val restoredNotebooks: StateFlow<List<RestoredNotebookSummary>> = instanceRepository.restoredNotebooks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectInstance(instance: KnownInstance, onNeedsLogin: () -> Unit, onSignedIn: () -> Unit) {
        viewModelScope.launch {
            instanceRepository.switchToInstance(instance)
            val hasToken = withContext(Dispatchers.IO) {
                instanceRepository.deviceTokenFor(instance.id) != null
            }
            if (hasToken) onSignedIn() else onNeedsLogin()
        }
    }

    fun selectRestoredNotebook(notebook: RestoredNotebookSummary, onOpened: () -> Unit) {
        viewModelScope.launch {
            instanceRepository.switchToRestoredNotebook(notebook)
            onOpened()
        }
    }

    fun continueOffline(onDone: () -> Unit) {
        viewModelScope.launch {
            instanceRepository.switchToStandalone()
            onDone()
        }
    }

    fun removeInstance(instance: KnownInstance) {
        viewModelScope.launch {
            authRepository.revokeDeviceToken(instance.id)
            instanceRepository.removeInstance(instance)
        }
    }

    fun removeRestoredNotebook(notebook: RestoredNotebookSummary) {
        viewModelScope.launch { instanceRepository.removeRestoredNotebook(notebook) }
    }
}
