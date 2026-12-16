package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.protocol.data.ProtocolWithSectionsAndSteps
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableProtocolRecordV1(
    val id: String,
    val title: String,
    val description: String? = null,
    val enabled: Boolean,
    val isLocallyAuthored: Boolean,
    val createdAtUnixMs: Long,
    val updatedAtUnixMs: Long,
    val source: Source,
    val sections: List<Section>
) {
    @Serializable
    data class Source(
        val serverId: String? = null,
        val ownerServerId: String? = null,
        val editorServerIds: List<String>? = null,
        val viewerServerIds: List<String>? = null,
        val ownerUsername: String? = null
    )

    @Serializable
    data class Section(
        val id: String,
        val sourceServerId: String? = null,
        val description: String? = null,
        val order: Int,
        val durationSeconds: Int? = null,
        val steps: List<Step>
    )

    @Serializable
    data class Step(
        val id: String,
        val sourceServerId: String? = null,
        val description: String,
        val order: Int,
        val durationSeconds: Int? = null
    )

    private fun validate() {
        require(createdAtUnixMs in PortableRecordValuesV1.timestampRange && updatedAtUnixMs in PortableRecordValuesV1.timestampRange) {
            "Invalid protocol timestamp"
        }
        require(PortableRecordValuesV1.isLocalId(id)) { "Invalid protocol ID" }
        val sourceIds = listOfNotNull(source.serverId, source.ownerServerId) +
            source.editorServerIds.orEmpty() + source.viewerServerIds.orEmpty()
        require(sourceIds.all(PortableRecordValuesV1::isServerId)) { "Invalid protocol source ID" }

        val sectionIds = mutableSetOf<String>()
        val stepIds = mutableSetOf<String>()
        for (section in sections) {
            validateChild(section.id, section.sourceServerId, sectionIds)
            for (step in section.steps) validateChild(step.id, step.sourceServerId, stepIds)
        }
    }

    private fun validateChild(id: String, sourceId: String?, seen: MutableSet<String>) {
        require(PortableRecordValuesV1.isLocalId(id) && (sourceId == null || PortableRecordValuesV1.isServerId(sourceId))) {
            "Invalid protocol child ID"
        }
        require(seen.add(id)) { "Duplicate protocol child ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableProtocolRecordV1 =
            json.decodeFromString<PortableProtocolRecordV1>(line).also { it.validate() }

        fun from(graph: ProtocolWithSectionsAndSteps): PortableProtocolRecordV1 {
            val protocol = graph.protocol
            val sections = graph.sections.map { entry ->
                val section = entry.section
                require(section.protocolClientId == protocol.clientId) { "Section belongs to a different protocol" }
                val steps = entry.steps.map { step ->
                    require(step.sectionClientId == section.clientId) { "Step belongs to a different section" }
                    Step(
                        id = PortableRecordValuesV1.canonicalId(step.clientId),
                        sourceServerId = step.serverId?.toString(),
                        description = step.stepDescription,
                        order = step.order,
                        durationSeconds = step.stepDuration
                    )
                }.sortedWith(compareBy(Step::order, Step::id))
                Section(
                    id = PortableRecordValuesV1.canonicalId(section.clientId),
                    sourceServerId = section.serverId?.toString(),
                    description = section.sectionDescription,
                    order = section.order,
                    durationSeconds = section.sectionDuration,
                    steps = steps
                )
            }.sortedWith(compareBy(Section::order, Section::id))

            return PortableProtocolRecordV1(
                id = PortableRecordValuesV1.canonicalId(protocol.clientId),
                title = protocol.protocolTitle,
                description = protocol.protocolDescription,
                enabled = protocol.enabled,
                isLocallyAuthored = protocol.isLocallyAuthored,
                createdAtUnixMs = protocol.createdAt,
                updatedAtUnixMs = protocol.updatedAt,
                source = Source(serverId = protocol.serverId?.toString()),
                sections = sections
            ).also { it.validate() }
        }
    }
}
