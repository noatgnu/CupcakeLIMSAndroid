package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableReagentRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val name: String,
    val unit: String,
    val createdAtUnixMs: Long? = null,
    val updatedAtUnixMs: Long? = null
) {
    fun validate() {
        require(PortableRecordValuesV1.isLocalId(id) && sourceServerId?.let(PortableRecordValuesV1::isServerId) != false) {
            "Invalid reagent ID"
        }
        require(listOfNotNull(createdAtUnixMs, updatedAtUnixMs).all { it in PortableRecordValuesV1.timestampRange }) {
            "Invalid reagent timestamp"
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableReagentRecordV1 =
            json.decodeFromString<PortableReagentRecordV1>(line).also { it.validate() }
    }
}

@Serializable
internal data class PortableStepReagentRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val stepId: String,
    val reagentId: String,
    val quantity: Double,
    val scalable: Boolean,
    val scalableFactor: Double
) {
    data class Export(val reagent: PortableReagentRecordV1, val stepReagent: PortableStepReagentRecordV1)

    private fun validate() {
        require(listOf(id, stepId, reagentId).all(PortableRecordValuesV1::isLocalId) &&
            sourceServerId?.let(PortableRecordValuesV1::isServerId) != false
        ) { "Invalid step reagent ID" }
        require(quantity.isFinite() && scalableFactor.isFinite()) { "Invalid step reagent quantity or scaling factor" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableStepReagentRecordV1 =
            json.decodeFromString<PortableStepReagentRecordV1>(line).also { it.validate() }

        fun from(entity: StepReagentEntity): Export {
            val id = PortableRecordValuesV1.canonicalId(entity.clientId)
            val reagentId = UUID.nameUUIDFromBytes("cupcake:portable:v1:android:step-reagent:$id".encodeToByteArray()).toString()
            val reagent = PortableReagentRecordV1(
                id = reagentId,
                sourceServerId = entity.reagentServerId?.toString(),
                name = entity.reagentName,
                unit = entity.reagentUnit
            ).also { it.validate() }
            val link = PortableStepReagentRecordV1(
                id = id,
                sourceServerId = entity.serverId?.toString(),
                stepId = PortableRecordValuesV1.canonicalId(entity.stepClientId),
                reagentId = reagentId,
                quantity = entity.quantity,
                scalable = entity.scalable,
                scalableFactor = entity.scalableFactor
            ).also { it.validate() }
            return Export(reagent, link)
        }
    }
}
