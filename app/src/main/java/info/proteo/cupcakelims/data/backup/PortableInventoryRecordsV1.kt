package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private fun parseServerIdCsv(csv: String): List<String> = csv
    .split(',')
    .map { it.trim() }
    .filter { it.isNotEmpty() }

@Serializable
internal data class PortableStorageObjectRecordV1(
    val id: String,
    val sourceServerId: String,
    val objectType: String,
    val name: String,
    val description: String? = null,
    val parentStorageObjectId: String? = null,
    val parentStorageObjectServerId: String? = null,
    val parentStorageObjectName: String? = null,
    val accessLabGroupServerIds: List<String>,
    val canDelete: Boolean? = null,
    val ownerUsername: String? = null,
    val pngBase64: String? = null,
    val createdAtUnixMs: Long? = null,
    val updatedAtUnixMs: Long? = null
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                parentStorageObjectId?.let(PortableRecordValuesV1::isLocalId) != false &&
                PortableRecordValuesV1.isServerId(sourceServerId) &&
                parentStorageObjectServerId?.let(PortableRecordValuesV1::isServerId) != false &&
                accessLabGroupServerIds.all(PortableRecordValuesV1::isServerId)
        ) { "Invalid storage object ID" }
        require(
            listOfNotNull(createdAtUnixMs, updatedAtUnixMs).all { it in PortableRecordValuesV1.timestampRange }
        ) { "Invalid storage object timestamp" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun localId(serverId: Long): String {
            val text = serverId.toString()
            require(PortableRecordValuesV1.isServerId(text)) { "Invalid storage object server ID" }
            return UUID.nameUUIDFromBytes("cupcake:portable:v1:storage-object:$text".encodeToByteArray()).toString()
        }

        fun decode(line: String): PortableStorageObjectRecordV1 =
            json.decodeFromString<PortableStorageObjectRecordV1>(line).also { it.validate() }

        fun from(entity: StorageLocationEntity, resolvedParentId: String? = null): PortableStorageObjectRecordV1 =
            PortableStorageObjectRecordV1(
                id = localId(entity.serverId),
                sourceServerId = entity.serverId.toString(),
                objectType = entity.objectType,
                name = entity.name,
                description = entity.description,
                parentStorageObjectId = resolvedParentId,
                parentStorageObjectServerId = entity.parentId?.toString(),
                parentStorageObjectName = entity.parentName,
                accessLabGroupServerIds = parseServerIdCsv(entity.accessLabGroupsCsv),
                canDelete = entity.canDelete,
                ownerUsername = entity.userUsername,
                pngBase64 = entity.pngBase64
            ).also { it.validate() }
    }
}

@Serializable
internal data class PortableStoredReagentRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val reagentId: String? = null,
    val reagentServerId: String? = null,
    val reagentName: String? = null,
    val reagentUnit: String? = null,
    val storageObjectId: String? = null,
    val storageObjectServerId: String? = null,
    val storageObjectName: String? = null,
    val quantity: Double,
    val currentQuantity: Double? = null,
    val barcode: String? = null,
    val expirationDate: String? = null,
    val lowStockThreshold: Double? = null,
    val molecularWeight: Double? = null,
    val notes: String? = null,
    val shareable: Boolean,
    val accessAll: Boolean,
    val accessUserServerIds: List<String>,
    val accessLabGroupServerIds: List<String>,
    val notifyOnLowStock: Boolean,
    val pngBase64: String? = null,
    val metadataTableServerId: String? = null,
    val createdAtUnixMs: Long,
    val updatedAtUnixMs: Long? = null
) {
    private fun validate() {
        val localIds = listOf(id) + listOfNotNull(reagentId, storageObjectId)
        val serverIds = listOfNotNull(sourceServerId, reagentServerId, storageObjectServerId, metadataTableServerId) +
            accessUserServerIds + accessLabGroupServerIds
        require(localIds.all(PortableRecordValuesV1::isLocalId) && serverIds.all(PortableRecordValuesV1::isServerId)) {
            "Invalid stored reagent ID"
        }
        val numbers = listOf(quantity) + listOfNotNull(currentQuantity, lowStockThreshold, molecularWeight)
        require(numbers.all(Double::isFinite)) { "Invalid stored reagent quantity" }
        require(
            listOfNotNull(createdAtUnixMs, updatedAtUnixMs).all { it in PortableRecordValuesV1.timestampRange }
        ) { "Invalid stored reagent timestamp" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableStoredReagentRecordV1 =
            json.decodeFromString<PortableStoredReagentRecordV1>(line).also { it.validate() }

        fun from(entity: StoredReagentEntity, resolvedStorageObjectId: String? = null): PortableStoredReagentRecordV1 =
            PortableStoredReagentRecordV1(
                id = PortableRecordValuesV1.canonicalId(entity.clientId),
                sourceServerId = entity.serverId?.toString(),
                reagentServerId = entity.reagentServerId?.toString(),
                reagentName = entity.reagentName,
                reagentUnit = entity.reagentUnit,
                storageObjectId = resolvedStorageObjectId,
                storageObjectServerId = entity.storageLocationServerId.toString(),
                quantity = entity.quantity,
                currentQuantity = entity.currentQuantity,
                barcode = entity.barcode,
                expirationDate = entity.expirationDate,
                lowStockThreshold = entity.lowStockThreshold,
                molecularWeight = entity.molecularWeight,
                notes = entity.notes,
                shareable = entity.shareable,
                accessAll = entity.accessAll,
                accessUserServerIds = parseServerIdCsv(entity.accessUsersCsv),
                accessLabGroupServerIds = parseServerIdCsv(entity.accessLabGroupsCsv),
                notifyOnLowStock = entity.notifyOnLowStock,
                pngBase64 = entity.pngBase64,
                metadataTableServerId = entity.metadataTableId?.toString(),
                createdAtUnixMs = entity.createdAt
            ).also { it.validate() }
    }
}

@Serializable
internal data class PortableReagentActionRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val storedReagentId: String,
    val actionType: String,
    val quantity: Double,
    val notes: String? = null,
    val sessionServerId: String? = null,
    val stepServerId: String? = null,
    val stepReagentServerId: String? = null,
    val createdAtUnixMs: Long,
    val createdByServerId: String? = null,
    val createdByUsername: String? = null
) {
    private fun validate() {
        val serverIds = listOfNotNull(sourceServerId, sessionServerId, stepServerId, stepReagentServerId)
        require(
            listOf(id, storedReagentId).all(PortableRecordValuesV1::isLocalId) &&
                serverIds.all(PortableRecordValuesV1::isServerId)
        ) { "Invalid reagent action ID" }
        require(quantity.isFinite()) { "Invalid reagent action quantity" }
        require(createdAtUnixMs in PortableRecordValuesV1.timestampRange) { "Invalid reagent action timestamp" }
        require(createdByServerId?.let(PortableRecordValuesV1::isServerId) != false) { "Invalid author ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableReagentActionRecordV1 =
            json.decodeFromString<PortableReagentActionRecordV1>(line).also { it.validate() }

        fun from(entity: ReagentActionEntity): PortableReagentActionRecordV1 =
            PortableReagentActionRecordV1(
                id = PortableRecordValuesV1.canonicalId(entity.clientId),
                sourceServerId = entity.serverId?.toString(),
                storedReagentId = PortableRecordValuesV1.canonicalId(entity.storedReagentClientId),
                actionType = entity.actionType,
                quantity = entity.quantity,
                notes = entity.notes,
                sessionServerId = entity.sessionServerId?.toString(),
                stepServerId = entity.stepServerId?.toString(),
                stepReagentServerId = entity.stepReagentServerId?.toString(),
                createdAtUnixMs = entity.createdAt
            ).also { it.validate() }
    }
}

@Serializable
internal data class PortableStoredReagentAnnotationRecordV1(
    val id: String,
    val sourceServerId: String,
    val storedReagentId: String? = null,
    val storedReagentServerId: String,
    val folderServerId: String,
    val folderName: String,
    val text: String,
    val type: String,
    val scratched: Boolean,
    val createdByServerId: String? = null,
    val createdByUsername: String? = null
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                storedReagentId?.let(PortableRecordValuesV1::isLocalId) != false &&
                listOf(sourceServerId, storedReagentServerId, folderServerId).all(PortableRecordValuesV1::isServerId)
        ) { "Invalid stored reagent annotation ID" }
        require(createdByServerId?.let(PortableRecordValuesV1::isServerId) != false) { "Invalid author ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableStoredReagentAnnotationRecordV1 =
            json.decodeFromString<PortableStoredReagentAnnotationRecordV1>(line).also { it.validate() }
    }
}

@Serializable
internal data class PortableReagentSubscriptionRecordV1(
    val id: String,
    val sourceServerId: String,
    val storedReagentId: String? = null,
    val storedReagentServerId: String,
    val notifyOnLowStock: Boolean,
    val notifyOnExpiry: Boolean
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                storedReagentId?.let(PortableRecordValuesV1::isLocalId) != false &&
                listOf(sourceServerId, storedReagentServerId).all(PortableRecordValuesV1::isServerId)
        ) { "Invalid reagent subscription ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableReagentSubscriptionRecordV1 =
            json.decodeFromString<PortableReagentSubscriptionRecordV1>(line).also { it.validate() }
    }
}
