package info.proteo.cupcakelims.access.data

import kotlinx.serialization.Serializable

@Serializable
data class UserDto(
    val id: Long,
    val username: String,
    val firstName: String? = null,
    val lastName: String? = null
)

@Serializable
data class UpdateAccessRequest(
    val editors: List<Long>,
    val viewers: List<Long>
)

data class Grantee(val id: Long, val username: String)

data class AccessState(
    val ownerUsername: String? = null,
    val editors: List<Grantee> = emptyList(),
    val viewers: List<Grantee> = emptyList()
)

enum class AccessRole { EDITOR, VIEWER }

sealed class AccessTarget {
    abstract val serverId: Long

    data class Protocol(override val serverId: Long) : AccessTarget()
    data class Session(override val serverId: Long) : AccessTarget()
}

fun buildGrantees(ids: List<Long>, usernames: List<String>): List<Grantee> =
    ids.mapIndexed { index, id -> Grantee(id, usernames.getOrNull(index) ?: "User $id") }

fun applyRoleAssignment(
    current: AccessState,
    userId: Long,
    role: AccessRole
): UpdateAccessRequest {
    val editorIds = current.editors.map { it.id }.toMutableList()
    val viewerIds = current.viewers.map { it.id }.toMutableList()

    when (role) {
        AccessRole.EDITOR -> {
            viewerIds.remove(userId)
            if (userId !in editorIds) editorIds.add(userId)
        }

        AccessRole.VIEWER -> {
            editorIds.remove(userId)
            if (userId !in viewerIds) viewerIds.add(userId)
        }
    }
    return UpdateAccessRequest(editorIds, viewerIds)
}

fun applyRemoval(current: AccessState, userId: Long, role: AccessRole): UpdateAccessRequest {
    val editorIds = current.editors.map { it.id }.filterNot { role == AccessRole.EDITOR && it == userId }
    val viewerIds = current.viewers.map { it.id }.filterNot { role == AccessRole.VIEWER && it == userId }
    return UpdateAccessRequest(editorIds, viewerIds)
}
