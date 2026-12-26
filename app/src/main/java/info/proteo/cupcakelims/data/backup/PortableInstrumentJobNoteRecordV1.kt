package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.job.data.JobNoteEntity
import java.io.File
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableInstrumentJobNoteRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val sourceAnnotationServerId: String? = null,
    val instrumentJobId: String,
    val annotationType: String,
    val text: String,
    val role: String,
    val order: Int,
    val scratched: Boolean,
    val transcribed: Boolean? = null,
    val transcription: String? = null,
    val language: String? = null,
    val translation: String? = null,
    val canEdit: Boolean? = null,
    val canDelete: Boolean? = null,
    val attachment: PortableAnnotationRecordV1.Attachment? = null,
    val createdAtUnixMs: Long,
    val createdByServerId: String? = null,
    val createdByUsername: String? = null
) {
    fun validateAttachmentCoverage(included: Set<String>, excluded: Set<String>) {
        val reference = attachment ?: return
        val hasBytes = reference.id in included
        val reportedMissing = reference.id in excluded
        require(!hasBytes || !reportedMissing) { "Job note attachment is both present and excluded" }
        require(hasBytes || (reference.origin == PortableAnnotationRecordV1.Attachment.Origin.Server && reportedMissing)) {
            "Notebook backup is missing job note attachment bytes"
        }
    }

    fun toEntity(jobClientId: String, pendingFileName: String?): JobNoteEntity = JobNoteEntity(
        clientId = id,
        serverId = sourceServerId?.toLong(),
        annotationServerId = sourceAnnotationServerId?.toLong(),
        jobClientId = jobClientId,
        annotationText = text,
        annotationType = annotationType,
        role = role,
        order = order,
        authorUsername = createdByUsername,
        transcription = transcription,
        transcriptionLanguage = language,
        translation = translation,
        transcribed = transcribed ?: (transcription != null),
        pendingFileName = pendingFileName,
        scratched = scratched,
        canEdit = canEdit ?: (sourceServerId == null),
        canDelete = canDelete ?: (sourceServerId == null),
        createdAt = createdAtUnixMs
    )

    internal fun validate() {
        require(listOf(id, instrumentJobId).all(PortableRecordValuesV1::isLocalId) &&
            listOfNotNull(sourceServerId, sourceAnnotationServerId).all(PortableRecordValuesV1::isServerId)
        ) { "Invalid job note ID" }
        require(role in roles) { "Invalid job note role" }
        require(createdAtUnixMs in PortableRecordValuesV1.timestampRange) { "Invalid job note timestamp" }
        require(createdByServerId?.let(PortableRecordValuesV1::isServerId) != false) { "Invalid author ID" }
        if (attachment != null) {
            require(attachment.id == id && attachment.fileExtension?.let(extension::matches) != false &&
                (attachment.origin != PortableAnnotationRecordV1.Attachment.Origin.Server || sourceServerId != null)) {
                "Invalid job note attachment"
            }
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val mediaTypes = setOf("audio", "video", "image", "sketch", "file")
        private val extension = Regex("[a-z0-9]{1,12}")
        private val roles = setOf("user", "staff", "")

        fun decode(line: String): PortableInstrumentJobNoteRecordV1 =
            json.decodeFromString<PortableInstrumentJobNoteRecordV1>(line).also { it.validate() }

        fun from(entity: JobNoteEntity): PortableInstrumentJobNoteRecordV1 {
            val id = PortableRecordValuesV1.canonicalId(entity.clientId)
            val attachment = when {
                entity.pendingFileName != null -> {
                    val suffix = File(entity.pendingFileName).extension.lowercase(Locale.ROOT).takeIf(extension::matches)
                    PortableAnnotationRecordV1.Attachment(id, PortableAnnotationRecordV1.Attachment.Origin.PendingLocal, suffix)
                }
                entity.serverId != null && entity.annotationType in mediaTypes ->
                    PortableAnnotationRecordV1.Attachment(id, PortableAnnotationRecordV1.Attachment.Origin.Server)
                else -> null
            }
            return PortableInstrumentJobNoteRecordV1(
                id = id,
                sourceServerId = entity.serverId?.toString(),
                sourceAnnotationServerId = entity.annotationServerId?.toString(),
                instrumentJobId = PortableRecordValuesV1.canonicalId(entity.jobClientId),
                annotationType = entity.annotationType,
                text = entity.annotationText,
                role = entity.role,
                order = entity.order,
                scratched = entity.scratched,
                transcribed = entity.transcribed,
                transcription = entity.transcription,
                language = entity.transcriptionLanguage,
                translation = entity.translation,
                canEdit = entity.canEdit,
                canDelete = entity.canDelete,
                attachment = attachment,
                createdAtUnixMs = entity.createdAt,
                createdByUsername = entity.authorUsername
            ).also { it.validate() }
        }
    }
}
