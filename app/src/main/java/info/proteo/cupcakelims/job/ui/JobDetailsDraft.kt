package info.proteo.cupcakelims.job.ui

import info.proteo.cupcakelims.job.data.JobDetailsDto
import info.proteo.cupcakelims.job.data.JobDetailsUpdate

data class JobDetailsDraft(
    val jobName: String = "",
    val sampleNumber: String = "",
    val searchEngine: String = "",
    val searchEngineVersion: String = "",
    val method: String = "",
    val location: String = ""
) {
    fun toUpdate(): JobDetailsUpdate? {
        val name = jobName.trim()
        val samples = sampleNumber.trim().toIntOrNull()?.takeIf { it >= 1 }
        if (name.isEmpty() || samples == null) return null
        return JobDetailsUpdate(
            jobName = name,
            sampleNumber = samples,
            searchEngine = searchEngine.trim().ifEmpty { null },
            searchEngineVersion = searchEngineVersion.trim().ifEmpty { null },
            method = method.trim().ifEmpty { null },
            location = location.trim().ifEmpty { null }
        )
    }

    companion object {
        fun from(details: JobDetailsDto) = JobDetailsDraft(
            jobName = details.jobName.orEmpty(),
            sampleNumber = details.sampleNumber?.toString().orEmpty(),
            searchEngine = details.searchEngine.orEmpty(),
            searchEngineVersion = details.searchEngineVersion.orEmpty(),
            method = details.method.orEmpty(),
            location = details.location.orEmpty()
        )
    }
}
