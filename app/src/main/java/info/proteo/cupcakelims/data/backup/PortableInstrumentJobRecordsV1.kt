package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.job.data.JobBookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.job.data.JobEntity
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableInstrumentRecordV1(
    val id: String,
    val sourceServerId: String,
    val name: String,
    val description: String? = null,
    val enabled: Boolean,
    val acceptsBookings: Boolean,
    val allowOverlappingBookings: Boolean,
    val maintenanceOverdue: Boolean,
    val metadataTableServerId: String? = null,
    val ownerServerId: String? = null,
    val ownerUsername: String? = null,
    val isVaulted: Boolean? = null,
    val createdAtUnixMs: Long? = null,
    val updatedAtUnixMs: Long? = null
) {
    private fun validate() {
        val serverIds = listOf(sourceServerId) + listOfNotNull(metadataTableServerId, ownerServerId)
        require(PortableRecordValuesV1.isLocalId(id) && serverIds.all(PortableRecordValuesV1::isServerId)) {
            "Invalid instrument ID"
        }
        require(
            listOfNotNull(createdAtUnixMs, updatedAtUnixMs).all { it in PortableRecordValuesV1.timestampRange }
        ) { "Invalid instrument timestamp" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun localId(serverId: Long): String {
            val text = serverId.toString()
            require(PortableRecordValuesV1.isServerId(text)) { "Invalid instrument server ID" }
            return UUID.nameUUIDFromBytes("cupcake:portable:v1:instrument:$text".encodeToByteArray()).toString()
        }

        fun decode(line: String): PortableInstrumentRecordV1 =
            json.decodeFromString<PortableInstrumentRecordV1>(line).also { it.validate() }

        fun from(entity: InstrumentEntity): PortableInstrumentRecordV1 = PortableInstrumentRecordV1(
            id = localId(entity.serverId),
            sourceServerId = entity.serverId.toString(),
            name = entity.name,
            description = entity.description,
            enabled = entity.enabled,
            acceptsBookings = entity.acceptsBookings,
            allowOverlappingBookings = entity.allowOverlappingBookings,
            maintenanceOverdue = entity.maintenanceOverdue,
            metadataTableServerId = entity.metadataTableId?.toString(),
            ownerUsername = entity.ownerUsername
        ).also { it.validate() }
    }
}

@Serializable
internal data class PortableInstrumentUsageRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val instrumentId: String? = null,
    val instrumentServerId: String,
    val instrumentName: String? = null,
    val timeStartedIso: String? = null,
    val timeEndedIso: String? = null,
    val timeStartedUnixMs: Long? = null,
    val timeEndedUnixMs: Long? = null,
    val description: String,
    val approved: Boolean,
    val maintenance: Boolean,
    val createdAtUnixMs: Long? = null,
    val createdByServerId: String? = null,
    val createdByUsername: String? = null
) {
    private fun validate() {
        val localIds = listOf(id) + listOfNotNull(instrumentId)
        val serverIds = listOf(instrumentServerId) + listOfNotNull(sourceServerId)
        require(localIds.all(PortableRecordValuesV1::isLocalId) && serverIds.all(PortableRecordValuesV1::isServerId)) {
            "Invalid instrument usage ID"
        }
        require(
            listOfNotNull(timeStartedUnixMs, timeEndedUnixMs, createdAtUnixMs).all { it in PortableRecordValuesV1.timestampRange }
        ) { "Invalid instrument usage timestamp" }
        require(createdByServerId?.let(PortableRecordValuesV1::isServerId) != false) { "Invalid author ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableInstrumentUsageRecordV1 =
            json.decodeFromString<PortableInstrumentUsageRecordV1>(line).also { it.validate() }

        fun from(entity: BookingEntity, resolvedInstrumentId: String? = null): PortableInstrumentUsageRecordV1 =
            PortableInstrumentUsageRecordV1(
                id = PortableRecordValuesV1.canonicalId(entity.clientId),
                sourceServerId = entity.serverId?.toString(),
                instrumentId = resolvedInstrumentId,
                instrumentServerId = entity.instrumentServerId.toString(),
                timeStartedUnixMs = entity.timeStarted,
                timeEndedUnixMs = entity.timeEnded,
                description = entity.description,
                approved = entity.approved,
                maintenance = entity.maintenance,
                createdAtUnixMs = entity.createdAt
            ).also { it.validate() }
    }
}

@Serializable
internal data class PortableMaintenanceLogRecordV1(
    val id: String,
    val sourceServerId: String,
    val instrumentId: String? = null,
    val instrumentServerId: String,
    val instrumentName: String,
    val maintenanceDate: String? = null,
    val maintenanceType: String,
    val status: String,
    val description: String? = null,
    val notes: String? = null,
    val isTemplate: Boolean
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                instrumentId?.let(PortableRecordValuesV1::isLocalId) != false &&
                listOf(sourceServerId, instrumentServerId).all(PortableRecordValuesV1::isServerId)
        ) { "Invalid maintenance log ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableMaintenanceLogRecordV1 =
            json.decodeFromString<PortableMaintenanceLogRecordV1>(line).also { it.validate() }
    }
}

@Serializable
internal data class PortableInstrumentJobRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val jobName: String? = null,
    val jobType: String,
    val status: String,
    val projectId: String? = null,
    val projectServerId: String? = null,
    val instrumentId: String? = null,
    val instrumentServerId: String? = null,
    val labGroupId: String? = null,
    val labGroupServerId: String? = null,
    val labGroupName: String? = null,
    val submittedAt: String? = null,
    val completedAt: String? = null,
    val metadataTableServerId: String? = null,
    val metadataTableName: String? = null,
    val staffServerIds: List<String>,
    val staffUsernames: List<String>,
    val canEditStaffOnlyColumns: Boolean,
    val funder: String? = null,
    val costCenter: String? = null,
    val ownerServerId: String? = null,
    val ownerUsername: String? = null,
    val isLocallyAuthored: Boolean? = null,
    val createdAtUnixMs: Long,
    val updatedAtUnixMs: Long
) {
    private fun validate() {
        val localIds = listOf(id) + listOfNotNull(projectId, instrumentId, labGroupId)
        val serverIds = listOfNotNull(
            sourceServerId, projectServerId, instrumentServerId, labGroupServerId, metadataTableServerId, ownerServerId
        ) + staffServerIds
        require(localIds.all(PortableRecordValuesV1::isLocalId) && serverIds.all(PortableRecordValuesV1::isServerId)) {
            "Invalid instrument job ID"
        }
        require(
            listOf(createdAtUnixMs, updatedAtUnixMs).all { it in PortableRecordValuesV1.timestampRange }
        ) { "Invalid instrument job timestamp" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableInstrumentJobRecordV1 =
            json.decodeFromString<PortableInstrumentJobRecordV1>(line).also { it.validate() }

        fun from(
            entity: JobEntity,
            resolvedProjectId: String? = null,
            resolvedLabGroupId: String? = null,
            resolvedInstrumentId: String? = null
        ): PortableInstrumentJobRecordV1 = PortableInstrumentJobRecordV1(
            id = PortableRecordValuesV1.canonicalId(entity.clientId),
            sourceServerId = entity.serverId?.toString(),
            jobName = entity.jobName,
            jobType = entity.jobType,
            status = entity.status,
            projectId = resolvedProjectId,
            projectServerId = entity.projectId?.toString(),
            instrumentId = resolvedInstrumentId,
            instrumentServerId = entity.instrumentServerId?.toString(),
            labGroupId = resolvedLabGroupId,
            labGroupServerId = entity.labGroupId?.toString(),
            labGroupName = entity.labGroupName,
            submittedAt = entity.submittedAt,
            completedAt = entity.completedAt,
            metadataTableServerId = entity.metadataTableId?.toString(),
            metadataTableName = entity.metadataTableName,
            staffServerIds = emptyList(),
            staffUsernames = entity.staffUsernames,
            canEditStaffOnlyColumns = entity.canEditStaffOnlyColumns,
            funder = entity.funder,
            costCenter = entity.costCenter,
            isLocallyAuthored = entity.isLocallyAuthored,
            ownerUsername = entity.ownerUsername,
            createdAtUnixMs = entity.createdAt,
            updatedAtUnixMs = entity.updatedAt
        ).also { it.validate() }
    }
}

@Serializable
internal data class PortableInstrumentJobAnnotationRecordV1(
    val id: String,
    val sourceServerId: String,
    val instrumentJobId: String,
    val text: String? = null,
    val type: String? = null,
    val role: String,
    val order: Int,
    val instrumentUsageId: String? = null,
    val instrumentUsageServerId: String? = null
) {
    private fun validate() {
        val localIds = listOf(id, instrumentJobId) + listOfNotNull(instrumentUsageId)
        val serverIds = listOf(sourceServerId) + listOfNotNull(instrumentUsageServerId)
        require(localIds.all(PortableRecordValuesV1::isLocalId) && serverIds.all(PortableRecordValuesV1::isServerId)) {
            "Invalid instrument job annotation ID"
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableInstrumentJobAnnotationRecordV1 =
            json.decodeFromString<PortableInstrumentJobAnnotationRecordV1>(line).also { it.validate() }

        fun from(entity: JobBookingEntity, resolvedUsageId: String? = null): PortableInstrumentJobAnnotationRecordV1 =
            PortableInstrumentJobAnnotationRecordV1(
                id = PortableRecordValuesV1.canonicalId(entity.clientId),
                sourceServerId = entity.serverId.toString(),
                instrumentJobId = PortableRecordValuesV1.canonicalId(entity.jobClientId),
                text = entity.annotationText,
                type = "booking",
                role = "user",
                order = entity.order,
                instrumentUsageId = resolvedUsageId,
                instrumentUsageServerId = entity.instrumentUsageServerId?.toString()
            ).also { it.validate() }
    }
}
