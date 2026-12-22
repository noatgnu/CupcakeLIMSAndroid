package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.session.data.SessionEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableSessionRecordV1(
    val id: String,
    val name: String? = null,
    val enabled: Boolean,
    val isRunning: Boolean? = null,
    val isLocallyAuthored: Boolean? = null,
    val status: String,
    val createdAtUnixMs: Long,
    val protocolIds: List<String>,
    val completedStepIds: List<String>? = null,
    val completedStepReagentIds: List<String>? = null,
    val source: Source
) {
    @Serializable
    data class Source(
        val serverId: String? = null,
        val uniqueId: String? = null,
        val protocolServerIds: List<String>,
        val projectServerIds: List<String>? = null,
        val ownerServerId: String? = null,
        val editorServerIds: List<String>? = null,
        val viewerServerIds: List<String>? = null,
        val ownerUsername: String? = null
    )

    private fun validate() {
        require(createdAtUnixMs in PortableRecordValuesV1.timestampRange) { "Invalid session timestamp" }
        val localIds = listOf(id) + protocolIds + completedStepIds.orEmpty() + completedStepReagentIds.orEmpty()
        require(localIds.all(PortableRecordValuesV1::isLocalId)) { "Invalid session or protocol ID" }

        val sourceIds = listOfNotNull(source.serverId, source.ownerServerId) +
            source.protocolServerIds + source.projectServerIds.orEmpty() +
            source.editorServerIds.orEmpty() + source.viewerServerIds.orEmpty()
        require(sourceIds.all(PortableRecordValuesV1::isServerId)) { "Invalid session source ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableSessionRecordV1 =
            json.decodeFromString<PortableSessionRecordV1>(line).also { it.validate() }

        fun from(
            session: SessionEntity,
            resolvedProtocols: List<String> = emptyList(),
            completedStepIds: Collection<String> = emptyList(),
            completedStepReagentIds: Collection<String> = emptyList()
        ): PortableSessionRecordV1 {
            val linked = session.protocolClientIds.map(PortableRecordValuesV1::canonicalId)
            val seen = linked.toMutableSet()
            val inferred = resolvedProtocols.map(PortableRecordValuesV1::canonicalId).filter(seen::add)
            val normalizedSteps = completedStepIds.map(PortableRecordValuesV1::canonicalId).distinct().sorted().ifEmpty { null }
            val normalizedReagents = completedStepReagentIds.map(PortableRecordValuesV1::canonicalId).distinct().sorted().ifEmpty { null }
            return PortableSessionRecordV1(
                id = PortableRecordValuesV1.canonicalId(session.clientId),
                name = session.name,
                enabled = session.enabled,
                isLocallyAuthored = session.isLocallyAuthored,
                status = session.status,
                createdAtUnixMs = session.createdAt,
                protocolIds = linked + inferred,
                completedStepIds = normalizedSteps,
                completedStepReagentIds = normalizedReagents,
                source = Source(
                    serverId = session.serverId?.toString(),
                    protocolServerIds = session.protocolServerIds.map(Long::toString),
                    projectServerIds = session.projectIds.map(Long::toString)
                )
            ).also { it.validate() }
        }
    }
}
