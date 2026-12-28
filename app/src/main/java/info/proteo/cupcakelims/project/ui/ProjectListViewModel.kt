package info.proteo.cupcakelims.project.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.sync.SyncTrigger
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.project.data.ProjectRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProjectListViewModel @Inject constructor(
    instanceRepository: InstanceRepository,
    projectRepository: ProjectRepository,
    private val syncTrigger: SyncTrigger
) : ViewModel() {

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val projects: StateFlow<List<ProjectEntity>> = activeContext
        .flatMapLatest { ctx -> projectRepository.observeAvailableProjects(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val isSignedIn: StateFlow<Boolean> = activeContext
        .map { it is ActiveContext.Instance }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun syncNow() {
        syncTrigger.enqueue(pullAll = true)
    }
}
