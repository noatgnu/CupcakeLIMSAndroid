package info.proteo.cupcakelims.protocolsio.data

import kotlinx.serialization.Serializable

@Serializable
data class ProtocolsIOAccountStatusDto(
    val connected: Boolean,
    val username: String? = null,
    val name: String? = null,
    val connectedAt: String? = null,
    val lastUsedAt: String? = null
)

@Serializable
data class ProtocolsIOConnectRequest(val accessToken: String)

@Serializable
data class ProtocolsIOPage<T>(
    val items: List<T>,
    val page: Int,
    val totalPages: Int,
    val totalResults: Int,
    val hasNext: Boolean
)

@Serializable
data class ProtocolsIOWorkspaceDto(
    val uri: String,
    val title: String,
    val description: String
)

@Serializable
data class ProtocolsIOWorkspaceRefDto(
    val id: Int? = null,
    val title: String
)

@Serializable
data class ProtocolsIOBrowseItemDto(
    val kind: String,
    val title: String,
    val guid: String? = null,
    val parentGuid: String? = null,
    val hasSubfolders: Boolean? = null,
    val id: Long? = null,
    val uri: String? = null,
    val protocolType: String? = null,
    val importable: Boolean? = null,
    val workspace: ProtocolsIOWorkspaceRefDto? = null
) {
    val isFolder: Boolean get() = kind == "folder"

    val rowKey: String
        get() = if (isFolder) "folder:${guid ?: title}" else "protocol:${uri ?: (id ?: 0L).toString()}"
}

@Serializable
data class ImportProtocolFromAccountRequest(val protocol: String)

@Serializable
data class ProtocolsIOExportDto(
    val id: Int,
    val protocol: Long,
    val session: Long? = null,
    val variationHash: String,
    val exportedBy: Long? = null,
    val exportedByUsername: String? = null,
    val protocolsIoId: Int,
    val protocolsIoGuid: String,
    val protocolsIoUri: String,
    val protocolsIoUrl: String,
    val stepIds: List<Int>,
    val exportedAt: String
)

@Serializable
data class ProtocolsIORunDto(
    val id: Int,
    val session: Long,
    val protocol: Long,
    val protocolTitle: String,
    val protocolExport: ProtocolsIOExportDto? = null,
    val exportedBy: Long? = null,
    val exportedByUsername: String? = null,
    val recordId: Int,
    val recordGuid: String,
    val recordUrl: String,
    val itemId: Int,
    val title: String,
    val commentCount: Int,
    val createdAt: String,
    val exportedAt: String
)

@Serializable
data class ProtocolsIOSessionExportStatusEntryDto(
    val protocol: Long,
    val protocolTitle: String,
    val protocolExport: ProtocolsIOExportDto? = null,
    val variedSteps: Int,
    val run: ProtocolsIORunDto? = null,
    val runIsCurrent: Boolean
)

@Serializable
data class ProtocolsIOExportQueuedResponse(val taskId: String, val message: String)

@Serializable
data class ProtocolsIOExportProtocolRequest(val target: String, val scalingFactor: Double = 1.0)

@Serializable
data class ProtocolsIOExportSessionRequest(
    val protocols: List<Long>? = null,
    val newRuns: Boolean = false,
    val folder: String? = null,
    val sessionUrl: String? = null
)
