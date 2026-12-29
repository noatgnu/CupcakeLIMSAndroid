package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import java.io.File
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableAnnotationRecordV1(
    val id: String,
    val sourceServerId: String? = null,
    val sessionId: String,
    val stepId: String? = null,
    val annotationType: String,
    val text: String,
    val order: Int,
    val scratched: Boolean,
    val createdAtUnixMs: Long,
    val transcription: String? = null,
    val language: String? = null,
    val translation: String? = null,
    val sourceInstrumentUsageId: String? = null,
    val attachment: Attachment? = null,
    val createdByServerId: String? = null,
    val createdByUsername: String? = null
) {
    @Serializable
    data class Attachment(val id: String, val origin: Origin, val fileExtension: String? = null) {
        @Serializable
        enum class Origin {
            @SerialName("pendingLocal") PendingLocal,
            @SerialName("server") Server
        }
    }

    fun validateAttachmentCoverage(included: Set<String>, excluded: Set<String>) {
        val reference = attachment ?: return
        val hasBytes = reference.id in included
        val reportedMissing = reference.id in excluded
        require(!hasBytes || !reportedMissing) { "Annotation attachment is both present and excluded" }
        require(hasBytes || (reference.origin == Attachment.Origin.Server && reportedMissing)) {
            "Notebook backup is missing annotation attachment bytes"
        }
    }

    private fun validate() {
        require(listOfNotNull(id, sessionId, stepId).all(PortableRecordValuesV1::isLocalId) &&
            listOfNotNull(sourceServerId, sourceInstrumentUsageId).all(PortableRecordValuesV1::isServerId)
        ) { "Invalid annotation ID" }
        require(createdAtUnixMs in PortableRecordValuesV1.timestampRange) { "Invalid annotation timestamp" }
        require(createdByServerId?.let(PortableRecordValuesV1::isServerId) != false) { "Invalid author ID" }
        if (attachment != null) {
            require(attachment.id == id && attachment.fileExtension?.let(extension::matches) != false &&
                (attachment.origin != Attachment.Origin.Server || sourceServerId != null)) {
                "Invalid annotation attachment"
            }
        } else {
            require(annotationType !in mediaTypes) { "Media annotation is missing its attachment reference" }
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val mediaTypes = setOf("audio", "video", "image", "sketch", "file")
        private val extension = Regex("[a-z0-9]{1,12}")

        fun decode(line: String): PortableAnnotationRecordV1 =
            json.decodeFromString<PortableAnnotationRecordV1>(line).also { it.validate() }

        fun from(entity: StepAnnotationEntity): PortableAnnotationRecordV1 {
            val id = PortableRecordValuesV1.canonicalId(entity.clientId)
            val attachment = when {
                entity.pendingFileName != null -> {
                    val suffix = File(entity.pendingFileName).extension.lowercase(Locale.ROOT).takeIf(extension::matches)
                    Attachment(id, Attachment.Origin.PendingLocal, suffix)
                }
                !entity.fileUrl.isNullOrBlank() || entity.annotationType in mediaTypes -> {
                    require(entity.serverId != null) { "Local annotation is missing its attachment" }
                    Attachment(id, Attachment.Origin.Server)
                }
                else -> null
            }
            return PortableAnnotationRecordV1(
                id = id,
                sourceServerId = entity.serverId?.toString(),
                sessionId = PortableRecordValuesV1.canonicalId(entity.sessionClientId),
                stepId = entity.stepClientId.takeIf { it.isNotEmpty() }?.let(PortableRecordValuesV1::canonicalId),
                annotationType = entity.annotationType,
                text = entity.annotationText,
                order = entity.order,
                scratched = entity.scratched,
                createdAtUnixMs = entity.createdAt,
                transcription = entity.transcription,
                language = entity.transcriptionLanguage,
                translation = entity.translation,
                sourceInstrumentUsageId = entity.instrumentUsageServerId?.toString(),
                attachment = attachment
            ).also { it.validate() }
        }
    }
}
