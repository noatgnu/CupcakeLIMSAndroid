package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.data.sync.OutboxEntity
import kotlin.io.encoding.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortablePendingOperationV1(
    val id: String,
    val sourcePlatform: NotebookBackupPayload.Platform,
    val operation: String,
    val targetKind: TargetKind,
    val relatedId: String,
    val payloadBase64: String? = null,
    val sourceState: SourceState,
    val dispatch: Dispatch,
    val retryCount: Int,
    val createdAtUnixMs: Long,
    val sequence: String
) {
    @Serializable
    enum class TargetKind {
        @SerialName("local") Local,
        @SerialName("server") Server
    }

    @Serializable
    enum class SourceState {
        @SerialName("pending") Pending,
        @SerialName("failed") Failed
    }

    @Serializable
    enum class Dispatch {
        @SerialName("paused") Paused
    }

    fun requireAttachments(included: Set<String>) {
        val requiresBytes = when (sourcePlatform) {
            NotebookBackupPayload.Platform.Apple,
            NotebookBackupPayload.Platform.Windows -> operation in appleUploadOperations
            NotebookBackupPayload.Platform.Android -> operation in androidUploadOperations
        }
        require(!requiresBytes || targetKind == TargetKind.Local && relatedId in included) {
            "Pending upload is missing its annotation attachment bytes"
        }
    }

    private fun validate() {
        val validTarget = when (targetKind) {
            TargetKind.Local -> PortableRecordValuesV1.isLocalId(relatedId)
            TargetKind.Server -> PortableRecordValuesV1.isServerId(relatedId)
        }
        val nativeSequence = sequence.toLongOrNull()
        require(PortableRecordValuesV1.isLocalId(id) && validTarget && operationName.matches(operation) &&
            createdAtUnixMs in PortableRecordValuesV1.timestampRange && retryCount >= 0 &&
            nativeSequence != null && nativeSequence >= 0 && nativeSequence.toString() == sequence
        ) { "Invalid pending operation" }

        if (payloadBase64 != null) {
            require(payloadBase64.length <= ((maximumPayloadBytes + 2) / 3) * 4) { "Pending operation payload is too large" }
            val bytes = Base64.decode(payloadBase64)
            require(bytes.size <= maximumPayloadBytes && Base64.encode(bytes) == payloadBase64) {
                "Invalid pending operation payload encoding"
            }
        }
    }

    companion object {
        private const val maximumPayloadBytes = 16 * 1024 * 1024
        private val operationName = Regex("[A-Za-z0-9_]{1,100}")
        private val json = Json { ignoreUnknownKeys = true }
        private val appleUploadOperations = setOf(
            "createStepAudioAnnotation", "createSessionAudioAnnotation",
            "createStepImageAnnotation", "createSessionImageAnnotation",
            "createStepVideoAnnotation", "createSessionVideoAnnotation",
            "createStepSketchAnnotation", "createSessionSketchAnnotation",
            "createInstrumentJobFileNote"
        )
        private val androidUploadOperations = setOf("createFileAnnotation", "createInstrumentJobFileNote")

        fun from(entry: OutboxEntity): PortablePendingOperationV1 {
            val payload = entry.payloadJson?.encodeToByteArray(throwOnInvalidSequence = true)?.let {
                require(it.size <= maximumPayloadBytes) { "Pending operation payload is too large" }
                Base64.encode(it)
            }
            val isServerId = PortableRecordValuesV1.isServerId(entry.relatedClientId)
            return PortablePendingOperationV1(
                id = PortableRecordValuesV1.canonicalId(entry.id),
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                operation = entry.operationType,
                targetKind = if (isServerId) TargetKind.Server else TargetKind.Local,
                relatedId = if (isServerId) entry.relatedClientId else PortableRecordValuesV1.canonicalId(entry.relatedClientId),
                payloadBase64 = payload,
                sourceState = when (entry.status) {
                    "pending" -> SourceState.Pending
                    "failed", "rejected", "conflict" -> SourceState.Failed
                    else -> throw IllegalArgumentException("Invalid pending operation state")
                },
                dispatch = Dispatch.Paused,
                retryCount = entry.retryCount,
                createdAtUnixMs = entry.createdAt,
                sequence = entry.sequence.toString()
            ).also { it.validate() }
        }

        fun decode(line: String): PortablePendingOperationV1 =
            json.decodeFromString<PortablePendingOperationV1>(line).also { it.validate() }
    }
}
