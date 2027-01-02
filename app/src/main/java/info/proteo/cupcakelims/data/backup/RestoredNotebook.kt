package info.proteo.cupcakelims.data.backup

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class RestoredNotebookSummary(
    val id: String,
    val label: String,
    val restoredAtEpochMillis: Long,
    val sourcePlatform: String,
    val sourceAppVersion: String,
    val sourceBaseUrl: String? = null,
    val sourceUsername: String? = null,
    val excludedAttachmentCount: Int = 0,
    val pausedOperationCount: Int = 0
) {
    val storageKey: String
        get() = "$RESTORED_KEY_PREFIX$id"

    val databaseFileName: String
        get() = "cupcake-$storageKey.db"

    companion object {
        const val RESTORED_KEY_PREFIX = "restored-"

        fun isRestoredKey(instanceId: String?): Boolean =
            instanceId?.startsWith(RESTORED_KEY_PREFIX) == true
    }
}

@Serializable
internal data class RestoredNotebookMetadata(
    val id: String,
    val label: String,
    val databaseFileName: String,
    val restoredAtEpochMillis: Long,
    val sourcePlatform: NotebookBackupPayload.Platform,
    val sourceAppVersion: String,
    val sourceSchemaVersion: String,
    val sourceBaseUrl: String? = null,
    val sourceUsername: String? = null,
    val excludedAttachmentIds: List<String> = emptyList(),
    val pausedPendingOperations: List<PortablePendingOperationV1> = emptyList(),
    val recordCounts: Map<String, Int> = emptyMap()
) {
    val summary: RestoredNotebookSummary
        get() = RestoredNotebookSummary(
            id = id,
            label = label,
            restoredAtEpochMillis = restoredAtEpochMillis,
            sourcePlatform = when (sourcePlatform) {
                NotebookBackupPayload.Platform.Apple -> "apple"
                NotebookBackupPayload.Platform.Android -> "android"
                NotebookBackupPayload.Platform.Windows -> "windows"
            },
            sourceAppVersion = sourceAppVersion,
            sourceBaseUrl = sourceBaseUrl,
            sourceUsername = sourceUsername,
            excludedAttachmentCount = excludedAttachmentIds.size,
            pausedOperationCount = pausedPendingOperations.size
        )

    fun save(databaseFile: File) {
        val sidecar = sidecarFile(databaseFile)
        val staging = NotebookBackupFiles.createStagingFile(sidecar)
        try {
            staging.writeText(json.encodeToString(this), Charsets.UTF_8)
            NotebookBackupFiles.replace(staging, sidecar)
        } finally {
            staging.delete()
        }
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
        }

        fun sidecarFile(databaseFile: File): File =
            File(databaseFile.path + ".restored-meta.json")

        fun load(databaseFile: File): RestoredNotebookMetadata? {
            val file = sidecarFile(databaseFile)
            if (!file.isFile) return null
            return runCatching {
                json.decodeFromString<RestoredNotebookMetadata>(file.readText(Charsets.UTF_8))
            }.getOrNull()
        }
    }
}
