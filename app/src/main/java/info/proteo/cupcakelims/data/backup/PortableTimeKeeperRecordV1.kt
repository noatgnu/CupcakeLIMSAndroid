package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableTimeKeeperRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val sessionId: String,
    val stepId: String? = null,
    val started: Boolean,
    val startTimeIso: String? = null,
    val currentDurationSeconds: Int,
    val originalDurationSeconds: Int,
    val createdByServerId: String? = null,
    val createdByUsername: String? = null
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                PortableRecordValuesV1.isLocalId(sessionId) &&
                stepId?.let(PortableRecordValuesV1::isLocalId) != false &&
                sourceServerId?.let(PortableRecordValuesV1::isServerId) != false
        ) { "Invalid time keeper ID" }
        require(currentDurationSeconds >= 0 && originalDurationSeconds >= 0) { "Invalid time keeper duration" }
        require(createdByServerId?.let(PortableRecordValuesV1::isServerId) != false) { "Invalid author ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableTimeKeeperRecordV1 =
            json.decodeFromString<PortableTimeKeeperRecordV1>(line).also { it.validate() }

        fun from(entity: TimeKeeperEntity): PortableTimeKeeperRecordV1 = PortableTimeKeeperRecordV1(
            id = PortableRecordValuesV1.canonicalId(entity.clientId),
            sourceServerId = entity.serverId?.toString(),
            sessionId = PortableRecordValuesV1.canonicalId(entity.sessionClientId),
            stepId = entity.stepClientId?.let(PortableRecordValuesV1::canonicalId),
            started = entity.started,
            startTimeIso = entity.startTime,
            currentDurationSeconds = entity.currentDuration,
            originalDurationSeconds = entity.originalDuration
        ).also { it.validate() }
    }
}
