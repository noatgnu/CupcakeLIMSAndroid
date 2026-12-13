package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.project.data.ProjectEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableProjectRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val name: String,
    val description: String? = null,
    val createdAtUnixMs: Long,
    val updatedAtUnixMs: Long? = null
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                sourceServerId?.let(PortableRecordValuesV1::isServerId) != false
        ) { "Invalid project ID" }
        require(
            listOfNotNull(createdAtUnixMs, updatedAtUnixMs).all { it in PortableRecordValuesV1.timestampRange }
        ) { "Invalid project timestamp" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableProjectRecordV1 =
            json.decodeFromString<PortableProjectRecordV1>(line).also { it.validate() }

        fun from(entity: ProjectEntity): PortableProjectRecordV1 = PortableProjectRecordV1(
            id = PortableRecordValuesV1.canonicalId(entity.clientId),
            sourceServerId = entity.serverId?.toString(),
            name = entity.projectName,
            description = entity.projectDescription,
            createdAtUnixMs = entity.createdAt
        ).also { it.validate() }
    }
}
