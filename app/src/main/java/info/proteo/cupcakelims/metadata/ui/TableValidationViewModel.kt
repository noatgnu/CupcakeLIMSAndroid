package info.proteo.cupcakelims.metadata.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.asynctask.data.AsyncTaskRepository
import info.proteo.cupcakelims.asynctask.data.TableValidationReport
import info.proteo.cupcakelims.asynctask.data.TableValidationRequestDto
import info.proteo.cupcakelims.asynctask.data.ValidationSchemaDto
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface TableValidationPhase {
    data object Setup : TableValidationPhase
    data class Running(val percent: Int, val description: String?) : TableValidationPhase
    data class Finished(val report: TableValidationReport) : TableValidationPhase
    data class Failed(val message: String) : TableValidationPhase
}

@HiltViewModel
class TableValidationViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val asyncTaskRepository: AsyncTaskRepository
) : ViewModel() {
    var schemas by mutableStateOf<List<ValidationSchemaDto>>(emptyList())
        private set
    var isLoadingSchemas by mutableStateOf(false)
        private set
    var schemaQuery by mutableStateOf("")
    var selectedSchemas by mutableStateOf(setOf(DEFAULT_SCHEMA))
        private set
    var skipOntology by mutableStateOf(false)
    var includePools by mutableStateOf(true)
    var validateSdrfFormat by mutableStateOf(true)
    var phase by mutableStateOf<TableValidationPhase>(TableValidationPhase.Setup)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set

    private var started = false
    private var pollJob: Job? = null

    val visibleSchemas: List<ValidationSchemaDto>
        get() {
            val query = schemaQuery.trim()
            return schemas
                .filter { query.isEmpty() || it.name.contains(query, true) || (it.displayName?.contains(query, true) ?: false) }
                .sortedWith(compareByDescending<ValidationSchemaDto> { it.name in selectedSchemas }.thenBy { it.displayName ?: it.name })
        }

    private suspend fun instanceId(): String? =
        instanceRepository.activeContext.first { it is ActiveContext.Instance }.instanceIdOrNull()

    fun prepare() {
        if (started) return
        started = true
        viewModelScope.launch {
            isLoadingSchemas = true
            asyncTaskRepository.availableValidationSchemas(instanceId()).fold(
                onSuccess = { list ->
                    schemas = list
                    val known = list.map { it.name }.toSet()
                    selectedSchemas = selectedSchemas.filter { it in known }.toSet()
                        .ifEmpty { listOfNotNull(list.firstOrNull()?.name).toSet() }
                },
                onFailure = { loadError = message(it) }
            )
            isLoadingSchemas = false
        }
    }

    fun toggleSchema(name: String) {
        selectedSchemas = if (name in selectedSchemas) selectedSchemas - name else selectedSchemas + name
    }

    fun validate(tableId: Long) {
        if (selectedSchemas.isEmpty() || phase is TableValidationPhase.Running) return
        phase = TableValidationPhase.Running(0, "Queuing validation")
        pollJob = viewModelScope.launch {
            val instanceId = instanceId()
            val request = TableValidationRequestDto(
                metadataTableId = tableId,
                schemaNames = selectedSchemas.sorted(),
                skipOntology = skipOntology,
                includePools = includePools,
                validateSdrfFormat = validateSdrfFormat
            )
            asyncTaskRepository.queueTableValidation(instanceId, request).fold(
                onSuccess = { follow(instanceId, it.taskId) },
                onFailure = { phase = TableValidationPhase.Failed(message(it)) }
            )
        }
    }

    fun showReport(taskId: String) {
        if (started) return
        started = true
        phase = TableValidationPhase.Running(0, "Loading report")
        pollJob = viewModelScope.launch { follow(instanceId(), taskId) }
    }

    fun startOver() {
        pollJob?.cancel()
        phase = TableValidationPhase.Setup
    }

    private suspend fun follow(instanceId: String?, taskId: String) {
        while (true) {
            val task = asyncTaskRepository.task(instanceId, taskId).getOrElse {
                phase = TableValidationPhase.Failed(message(it))
                return
            }
            when (task.status) {
                "SUCCESS" -> {
                    phase = TableValidationReport.from(task.result)?.let { TableValidationPhase.Finished(it) }
                        ?: TableValidationPhase.Failed("The server returned no validation report.")
                    return
                }
                "FAILURE" -> {
                    phase = TableValidationPhase.Failed(task.errorMessage ?: "Validation failed on the server.")
                    return
                }
                "CANCELLED" -> {
                    phase = TableValidationPhase.Failed("Validation was cancelled.")
                    return
                }
                else -> phase = TableValidationPhase.Running(
                    task.progressPercentage.toInt().coerceIn(0, 100),
                    task.progressDescription ?: "Validating"
                )
            }
            delay(POLL_INTERVAL_MS)
        }
    }

    private fun message(error: Throwable): String = (error as? ApiError)?.userFacingMessage ?: error.message ?: "Request failed"

    companion object {
        const val DEFAULT_SCHEMA = "ms-proteomics"
        private const val POLL_INTERVAL_MS = 1500L
    }
}
