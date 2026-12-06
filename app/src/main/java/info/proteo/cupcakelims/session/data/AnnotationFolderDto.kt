package info.proteo.cupcakelims.session.data

import kotlinx.serialization.Serializable

@Serializable
data class AnnotationFolderDto(
    val id: Long,
    val folderName: String,
    val parentFolder: Long? = null,
    val childFoldersCount: Int = 0,
    val annotationsCount: Int = 0
)

@Serializable
data class CreateAnnotationFolderRequest(
    val folderName: String,
    val parentFolder: Long? = null
)

@Serializable
data class RenameAnnotationFolderRequest(
    val folderName: String
)

@Serializable
data class MoveAnnotationFolderRequest(
    val parentFolder: Long?
)

@Serializable
data class FolderChildrenResponse(
    val folders: List<AnnotationFolderDto> = emptyList(),
    val annotations: List<FolderAnnotationDto> = emptyList()
)

@Serializable
data class FolderAnnotationDto(
    val id: Long,
    val annotation: String? = null,
    val annotationType: String = "text",
    val fileUrl: String? = null,
    val transcription: String? = null,
    val folder: Long? = null,
    val scratched: Boolean = false
)

@Serializable
data class CreateFolderAnnotationRequest(
    val annotation: String,
    val annotationType: String = "text",
    val folder: Long
)

@Serializable
data class SessionAnnotationFolderDto(
    val id: Long,
    val session: Long,
    val folder: Long
)

@Serializable
data class AttachSessionAnnotationFolderRequest(
    val session: Long,
    val folder: Long
)
