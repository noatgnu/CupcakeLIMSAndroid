package info.proteo.cupcakelims.job.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import info.proteo.cupcakelims.project.data.ProjectRepository
import kotlinx.coroutines.flow.map
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.job.data.JobRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

val JOB_TYPE_OPTIONS = listOf("analysis", "maintenance", "other")

@HiltViewModel
class CreateJobViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val jobRepository: JobRepository,
    projectRepository: ProjectRepository
) : ViewModel() {
    val availableProjects = instanceRepository.activeContext
        .flatMapLatest { projectRepository.observeProjects(it.instanceIdOrNull()) }
        .map { projects -> projects.filter { it.serverId != null } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())


    var selectedProjectId by mutableStateOf<Long?>(null)
        private set

    fun selectProject(id: Long?) {
        selectedProjectId = id
    }

    var jobName by mutableStateOf("")
        private set
    var jobType by mutableStateOf(JOB_TYPE_OPTIONS.first())
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val canSave: Boolean get() = jobName.isNotBlank()

    fun onJobNameChange(value: String) {
        jobName = value
    }

    fun onJobTypeChange(value: String) {
        jobType = value
    }

    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val result = jobRepository.createJob(
                instanceId = instanceId,
                jobName = jobName.trim(),
                jobType = jobType,
                projectId = selectedProjectId
            )
            isSaving = false
            result.fold(
                onSuccess = { onSaved() },
                onFailure = { error ->
                    val message = (error as? ApiError)?.userFacingMessage ?: error.message
                    errorMessage = "Saved locally, but couldn't sync: $message"
                }
            )
        }
    }
}
