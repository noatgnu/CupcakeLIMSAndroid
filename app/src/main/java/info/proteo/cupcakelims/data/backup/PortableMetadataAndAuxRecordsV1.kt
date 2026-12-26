package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableEntity
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionEntity
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.protocol.data.ProtocolRatingEntity
import info.proteo.cupcakelims.session.data.StepVariationEntity
import info.proteo.cupcakelims.transcription.data.TranscriptionTermEntity
import info.proteo.cupcakelims.transcription.data.TranscriptionTermScope
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableMetadataTableRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val cacheKey: String? = null,
    val name: String,
    val description: String? = null,
    val sampleCount: Int,
    val version: String? = null,
    val ownerUsername: String? = null,
    val labGroupName: String? = null,
    val isPublished: Boolean? = null,
    val canEdit: Boolean,
    val instrumentJobId: String? = null,
    val sessionAnnotationId: String? = null,
    val columns: List<Column>
) {
    @Serializable
    data class Modifier(
        val samples: String,
        val value: String
    )

    @Serializable
    data class Column(
        val id: String,
        val sourceServerId: String? = null,
        val localTempColumnId: String? = null,
        val name: String,
        val displayName: String? = null,
        val type: String,
        val columnPosition: Int,
        val value: String? = null,
        val notApplicable: Boolean = false,
        val notAvailable: Boolean = false,
        val mandatory: Boolean = false,
        val hidden: Boolean = false,
        val readonly: Boolean = false,
        val ontologyType: String? = null,
        val staffOnly: Boolean = false,
        val modifiers: List<Modifier> = emptyList()
    )

    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                instrumentJobId?.let(PortableRecordValuesV1::isLocalId) != false &&
                sessionAnnotationId?.let(PortableRecordValuesV1::isLocalId) != false &&
                sourceServerId?.let(PortableRecordValuesV1::isServerId) != false
        ) { "Invalid metadata table ID" }
        require(sampleCount >= 0) { "Invalid metadata sample count" }
        val seen = mutableSetOf<String>()
        for (col in columns) {
            require(
                PortableRecordValuesV1.isLocalId(col.id) &&
                    col.sourceServerId?.let(PortableRecordValuesV1::isServerId) != false
            ) { "Invalid metadata column ID" }
            col.localTempColumnId?.let { temp ->
                val parsed = temp.toLongOrNull()
                require(parsed != null && parsed <= 0 && parsed.toString() == temp) { "Invalid temp column ID" }
            }
            require(seen.add(col.id)) { "Duplicate metadata column ID" }
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun localId(cacheKey: String): String =
            UUID.nameUUIDFromBytes("cupcake:portable:v1:metadata-table:$cacheKey".encodeToByteArray()).toString()

        fun columnLocalId(columnId: Long, cacheKey: String): String {
            val seed = if (columnId > 0) {
                "cupcake:portable:v1:metadata-column:$columnId"
            } else {
                "cupcake:portable:v1:metadata-column-local:$cacheKey:$columnId"
            }
            return UUID.nameUUIDFromBytes(seed.encodeToByteArray()).toString()
        }

        fun decode(line: String): PortableMetadataTableRecordV1 =
            json.decodeFromString<PortableMetadataTableRecordV1>(line).also { it.validate() }

        fun from(entity: CachedMetadataTableEntity): PortableMetadataTableRecordV1 {
            val dto = json.decodeFromString<MetadataTableDto>(entity.payloadJson)
            val tableServerId = dto.id.takeIf { it > 0 } ?: entity.tableId.takeIf { it > 0 }
            val cols = dto.columns
                .sortedWith(compareBy({ it.columnPosition }, { it.id }))
                .map { col ->
                    Column(
                        id = columnLocalId(col.id, entity.cacheKey),
                        sourceServerId = col.id.takeIf { it > 0 }?.toString(),
                        localTempColumnId = col.id.takeIf { it <= 0 }?.toString(),
                        name = col.name,
                        displayName = col.displayName,
                        type = col.type,
                        columnPosition = col.columnPosition,
                        value = col.value,
                        notApplicable = col.notApplicable,
                        notAvailable = col.notAvailable,
                        mandatory = col.mandatory,
                        hidden = col.hidden,
                        readonly = col.readonly,
                        ontologyType = col.ontologyType,
                        staffOnly = col.staffOnly,
                        modifiers = col.modifiers.map { Modifier(samples = it.samples, value = it.value) }
                    )
                }
            return PortableMetadataTableRecordV1(
                id = localId(entity.cacheKey),
                sourceServerId = tableServerId?.toString(),
                cacheKey = entity.cacheKey,
                name = dto.name.orEmpty(),
                sampleCount = dto.sampleCount,
                canEdit = dto.canEdit,
                sessionAnnotationId = MetadataTableCacheStore.sessionAnnotationClientId(entity.cacheKey)
                    ?.let(PortableRecordValuesV1::canonicalId),
                columns = cols
            ).also { it.validate() }
        }
    }
}

@Serializable
internal data class PortableMetadataTableTemplateRecordV1(
    val id: String,
    val sourceServerId: String,
    val name: String,
    val description: String? = null,
    val ownerUsername: String? = null,
    val visibility: String,
    val isDefault: Boolean,
    val columnCount: Int,
    val labGroupId: String? = null,
    val labGroupServerId: String? = null,
    val canEdit: Boolean,
    val canDelete: Boolean,
    val schemaNames: List<String>,
    val createdAtUnixMs: Long? = null,
    val updatedAtUnixMs: Long? = null
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                labGroupId?.let(PortableRecordValuesV1::isLocalId) != false &&
                PortableRecordValuesV1.isServerId(sourceServerId) &&
                labGroupServerId?.let(PortableRecordValuesV1::isServerId) != false
        ) { "Invalid metadata table template ID" }
        require(columnCount >= 0) { "Invalid template column count" }
        require(
            listOfNotNull(createdAtUnixMs, updatedAtUnixMs).all { it in PortableRecordValuesV1.timestampRange }
        ) { "Invalid template timestamp" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableMetadataTableTemplateRecordV1 =
            json.decodeFromString<PortableMetadataTableTemplateRecordV1>(line).also { it.validate() }
    }
}

@Serializable
internal data class PortableFavouriteMetadataOptionRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val name: String,
    val type: String,
    val value: String? = null,
    val displayValue: String? = null,
    val userServerId: String? = null,
    val userUsername: String? = null,
    val labGroupId: String? = null,
    val labGroupServerId: String? = null,
    val labGroupName: String? = null,
    val isGlobal: Boolean,
    val pendingDeletion: Boolean
) {
    private fun validate() {
        val serverIds = listOfNotNull(sourceServerId, userServerId, labGroupServerId)
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                labGroupId?.let(PortableRecordValuesV1::isLocalId) != false &&
                serverIds.all(PortableRecordValuesV1::isServerId)
        ) { "Invalid favourite metadata option ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableFavouriteMetadataOptionRecordV1 =
            json.decodeFromString<PortableFavouriteMetadataOptionRecordV1>(line).also { it.validate() }

        fun from(
            entity: FavouriteMetadataOptionEntity,
            resolvedLabGroupId: String? = null
        ): PortableFavouriteMetadataOptionRecordV1 = PortableFavouriteMetadataOptionRecordV1(
            id = PortableRecordValuesV1.canonicalId(entity.clientId),
            sourceServerId = entity.serverId?.toString(),
            name = entity.name,
            type = entity.type,
            value = entity.value,
            displayValue = entity.displayValue,
            userServerId = entity.userId?.toString(),
            userUsername = entity.userUsername,
            labGroupId = resolvedLabGroupId,
            labGroupServerId = entity.labGroupId?.toString(),
            labGroupName = entity.labGroupName,
            isGlobal = entity.isGlobal,
            pendingDeletion = entity.pendingDeletion
        ).also { it.validate() }
    }
}

@Serializable
internal data class PortableSamplePoolRecordV1(
    val id: String,
    val sourceServerId: String,
    val metadataTableId: String? = null,
    val metadataTableServerId: String,
    val poolName: String,
    val poolDescription: String? = null,
    val pooledOnlySamples: List<Int>,
    val pooledAndIndependentSamples: List<Int>,
    val isReference: Boolean,
    val sdrfValue: String? = null,
    val totalSamples: Int
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                metadataTableId?.let(PortableRecordValuesV1::isLocalId) != false &&
                listOf(sourceServerId, metadataTableServerId).all(PortableRecordValuesV1::isServerId)
        ) { "Invalid sample pool ID" }
        require(
            totalSamples >= 0 &&
                pooledOnlySamples.all { it >= 0 } &&
                pooledAndIndependentSamples.all { it >= 0 }
        ) { "Invalid sample pool count" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableSamplePoolRecordV1 =
            json.decodeFromString<PortableSamplePoolRecordV1>(line).also { it.validate() }
    }
}

@Serializable
internal data class PortableStepVariationRecordV1(
    val id: String,
    val sourceServerId: String,
    val stepId: String? = null,
    val stepServerId: String,
    val sessionId: String? = null,
    val sessionServerId: String? = null,
    val description: String,
    val durationSeconds: Int
) {
    private fun validate() {
        val localIds = listOf(id) + listOfNotNull(stepId, sessionId)
        val serverIds = listOf(sourceServerId, stepServerId) + listOfNotNull(sessionServerId)
        require(localIds.all(PortableRecordValuesV1::isLocalId) && serverIds.all(PortableRecordValuesV1::isServerId)) {
            "Invalid step variation ID"
        }
        require(durationSeconds >= 0) { "Invalid step variation duration" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableStepVariationRecordV1 =
            json.decodeFromString<PortableStepVariationRecordV1>(line).also { it.validate() }

        fun localId(serverId: Long): String {
            val text = serverId.toString()
            require(PortableRecordValuesV1.isServerId(text)) { "Invalid step variation server ID" }
            return UUID.nameUUIDFromBytes("cupcake:portable:v1:step-variation:$text".encodeToByteArray()).toString()
        }

        fun from(
            entity: StepVariationEntity,
            resolvedStepId: String? = null,
            resolvedSessionId: String? = null
        ): PortableStepVariationRecordV1 = PortableStepVariationRecordV1(
            id = localId(entity.serverId),
            sourceServerId = entity.serverId.toString(),
            stepId = resolvedStepId,
            stepServerId = entity.stepServerId.toString(),
            sessionId = resolvedSessionId,
            sessionServerId = entity.sessionServerId?.toString(),
            description = entity.variationDescription,
            durationSeconds = entity.variationDuration
        ).also { it.validate() }
    }
}

@Serializable
internal data class PortableProtocolRatingRecordV1(
    val id: String,
    val sourceServerId: String,
    val protocolId: String? = null,
    val protocolServerId: String,
    val complexityRating: Int,
    val durationRating: Int
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                protocolId?.let(PortableRecordValuesV1::isLocalId) != false &&
                listOf(sourceServerId, protocolServerId).all(PortableRecordValuesV1::isServerId)
        ) { "Invalid protocol rating ID" }
        require(complexityRating >= 0 && durationRating >= 0) { "Invalid protocol rating" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun localId(serverId: Long): String {
            val text = serverId.toString()
            require(PortableRecordValuesV1.isServerId(text)) { "Invalid protocol rating server ID" }
            return UUID.nameUUIDFromBytes("cupcake:portable:v1:protocol-rating:$text".encodeToByteArray()).toString()
        }

        fun decode(line: String): PortableProtocolRatingRecordV1 =
            json.decodeFromString<PortableProtocolRatingRecordV1>(line).also { it.validate() }

        fun from(
            entity: ProtocolRatingEntity,
            resolvedProtocolId: String? = null
        ): PortableProtocolRatingRecordV1 = PortableProtocolRatingRecordV1(
            id = localId(entity.serverId),
            sourceServerId = entity.serverId.toString(),
            protocolId = resolvedProtocolId,
            protocolServerId = entity.protocolServerId.toString(),
            complexityRating = entity.complexityRating,
            durationRating = entity.durationRating
        ).also { it.validate() }
    }
}

@Serializable
internal data class PortableAnnotationFolderRecordV1(
    val id: String,
    val sourceServerId: String,
    val folderName: String,
    val parentFolderId: String? = null,
    val parentFolderServerId: String? = null,
    val sessionId: String? = null,
    val sessionServerId: String? = null,
    val childFoldersCount: Int,
    val annotationsCount: Int,
    val canEdit: Boolean,
    val canDelete: Boolean,
    val createdByServerId: String? = null,
    val createdByUsername: String? = null
) {
    private fun validate() {
        val localIds = listOf(id) + listOfNotNull(parentFolderId, sessionId)
        val serverIds = listOf(sourceServerId) + listOfNotNull(parentFolderServerId, sessionServerId)
        require(localIds.all(PortableRecordValuesV1::isLocalId) && serverIds.all(PortableRecordValuesV1::isServerId)) {
            "Invalid annotation folder ID"
        }
        require(childFoldersCount >= 0 && annotationsCount >= 0) { "Invalid folder counts" }
        require(createdByServerId?.let(PortableRecordValuesV1::isServerId) != false) { "Invalid author ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableAnnotationFolderRecordV1 =
            json.decodeFromString<PortableAnnotationFolderRecordV1>(line).also { it.validate() }
    }
}

@Serializable
internal data class PortableFolderAnnotationRecordV1(
    val id: String,
    val sourceServerId: String,
    val folderId: String? = null,
    val folderServerId: String,
    val text: String,
    val type: String,
    val transcribed: Boolean,
    val transcription: String? = null,
    val language: String? = null,
    val translation: String? = null,
    val createdByServerId: String? = null,
    val createdByUsername: String? = null
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                folderId?.let(PortableRecordValuesV1::isLocalId) != false &&
                listOf(sourceServerId, folderServerId).all(PortableRecordValuesV1::isServerId)
        ) { "Invalid folder annotation ID" }
        require(createdByServerId?.let(PortableRecordValuesV1::isServerId) != false) { "Invalid author ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableFolderAnnotationRecordV1 =
            json.decodeFromString<PortableFolderAnnotationRecordV1>(line).also { it.validate() }
    }
}

@Serializable
internal data class PortableNotebookProvenanceRecordV1(
    val id: String,
    val baseUrl: String? = null,
    val currentUserServerId: String? = null,
    val username: String? = null,
    val email: String? = null,
    val firstName: String? = null,
    val lastName: String? = null,
    val isStaff: Boolean,
    val defaultSdrfSchema: String? = null
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                currentUserServerId?.let(PortableRecordValuesV1::isServerId) != false
        ) { "Invalid notebook provenance ID" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        val canonicalId: String =
            UUID.nameUUIDFromBytes("cupcake:portable:v1:notebook-provenance".encodeToByteArray()).toString()

        fun decode(line: String): PortableNotebookProvenanceRecordV1 =
            json.decodeFromString<PortableNotebookProvenanceRecordV1>(line).also { it.validate() }

        fun from(entity: InstanceMetadataEntity): PortableNotebookProvenanceRecordV1 =
            PortableNotebookProvenanceRecordV1(
                id = canonicalId,
                baseUrl = entity.baseUrlString,
                currentUserServerId = entity.currentUserId?.toString(),
                username = entity.username,
                email = entity.email,
                firstName = entity.firstName,
                lastName = entity.lastName,
                isStaff = entity.isStaff
            ).also { it.validate() }
    }
}

@Serializable
internal data class PortableTranscriptionTermRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val text: String,
    val spokenForm: String,
    val scope: String,
    val projectId: String? = null,
    val projectServerId: String? = null,
    val protocolId: String? = null,
    val protocolServerId: String? = null,
    val canEdit: Boolean,
    val pendingDeletion: Boolean,
    val pendingUpdate: Boolean,
    val createdAtUnixMs: Long
) {
    private fun validate() {
        val serverIds = listOfNotNull(sourceServerId, projectServerId, protocolServerId)
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                projectId?.let(PortableRecordValuesV1::isLocalId) != false &&
                protocolId?.let(PortableRecordValuesV1::isLocalId) != false &&
                serverIds.all(PortableRecordValuesV1::isServerId) &&
                createdAtUnixMs in PortableRecordValuesV1.timestampRange
        ) { "Invalid transcription term ID" }
        require(text.isNotBlank() && text.length <= 255 && spokenForm.length <= 255) { "Invalid transcription term text" }
        val hasProject = projectId != null || projectServerId != null
        val hasProtocol = protocolId != null || protocolServerId != null
        val consistent = when (scope) {
            TranscriptionTermScope.GLOBAL.wireValue -> !hasProject && !hasProtocol
            TranscriptionTermScope.PROJECT.wireValue -> hasProject && !hasProtocol
            TranscriptionTermScope.PROTOCOL.wireValue -> hasProtocol && !hasProject
            else -> false
        }
        require(consistent) { "Transcription term scope does not match its parent" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(line: String): PortableTranscriptionTermRecordV1 =
            json.decodeFromString<PortableTranscriptionTermRecordV1>(line).also { it.validate() }

        fun from(
            entity: TranscriptionTermEntity,
            resolvedProjectId: String?,
            resolvedProtocolId: String?
        ): PortableTranscriptionTermRecordV1 {
            val scope = entity.termScope
            return PortableTranscriptionTermRecordV1(
                id = PortableRecordValuesV1.canonicalId(entity.clientId),
                sourceServerId = entity.serverId?.toString(),
                text = entity.text,
                spokenForm = entity.spokenForm,
                scope = scope.wireValue,
                projectId = resolvedProjectId.takeIf { scope == TranscriptionTermScope.PROJECT },
                projectServerId = entity.projectServerId?.toString().takeIf { scope == TranscriptionTermScope.PROJECT },
                protocolId = resolvedProtocolId.takeIf { scope == TranscriptionTermScope.PROTOCOL },
                protocolServerId = entity.protocolServerId?.toString().takeIf { scope == TranscriptionTermScope.PROTOCOL },
                canEdit = entity.canEdit,
                pendingDeletion = entity.pendingDeletion,
                pendingUpdate = entity.pendingUpdate,
                createdAtUnixMs = entity.createdAt
            ).also { it.validate() }
        }
    }
}
