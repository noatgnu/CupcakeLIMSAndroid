package info.proteo.cupcakelims.job.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.sync.SyncTrigger
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.job.data.JobRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

enum class JobStatusFilter(val label: String, val wireValue: String?) {
    ALL("All", null),
    DRAFT("Draft", "draft"),
    SUBMITTED("Submitted", "submitted"),
    IN_PROGRESS("In Progress", "in_progress"),
    COMPLETED("Completed", "completed"),
    CANCELLED("Cancelled", "cancelled")
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class JobListViewModel @Inject constructor(
    instanceRepository: InstanceRepository,
    private val jobRepository: JobRepository,
    private val syncTrigger: SyncTrigger
) : ViewModel() {

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    private val allJobs: StateFlow<List<JobEntity>> = activeContext
        .flatMapLatest { ctx -> jobRepository.observeJobs(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var statusFilter by mutableStateOf(JobStatusFilter.ALL)
        private set
    private val statusFilterFlow = MutableStateFlow(JobStatusFilter.ALL)

    var searchQuery by mutableStateOf("")
        private set
    private val searchQueryFlow = MutableStateFlow("")

    val jobs: StateFlow<List<JobEntity>> = combine(allJobs, statusFilterFlow, searchQueryFlow) { jobs, status, query ->
        jobs
            .filter { status.wireValue == null || it.status == status.wireValue }
            .filter { query.isBlank() || it.jobName.orEmpty().contains(query, ignoreCase = true) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val isSignedIn: StateFlow<Boolean> = activeContext
        .map { it is ActiveContext.Instance }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun onStatusFilterChange(value: JobStatusFilter) {
        statusFilter = value
        statusFilterFlow.value = value
    }

    fun onSearchQueryChange(value: String) {
        searchQuery = value
        searchQueryFlow.value = value
    }

    fun syncNow() {
        syncTrigger.enqueue(pullAll = true)
    }
}
