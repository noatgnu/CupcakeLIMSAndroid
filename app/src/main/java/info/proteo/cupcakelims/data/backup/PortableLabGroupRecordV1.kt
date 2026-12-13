package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PortableLabGroupRecordV1(
    val id: String,
    val sourceServerId: String,
    val name: String,
    val description: String? = null,
    val parentGroupId: String? = null,
    val parentGroupServerId: String? = null,
    val parentGroupName: String? = null,
    val fullPathNames: List<String>? = null,
    val creatorServerId: String? = null,
    val creatorName: String? = null,
    val isActive: Boolean,
    val allowMemberInvites: Boolean,
    val allowProcessJobs: Boolean,
    val memberCount: Int,
    val subGroupsCount: Int,
    val isCreator: Boolean,
    val isMember: Boolean,
    val canInvite: Boolean,
    val canManage: Boolean,
    val canProcessJobs: Boolean,
    val createdAtUnixMs: Long? = null,
    val updatedAtUnixMs: Long? = null
) {
    private fun validate() {
        require(
            PortableRecordValuesV1.isLocalId(id) &&
                parentGroupId?.let(PortableRecordValuesV1::isLocalId) != false &&
                PortableRecordValuesV1.isServerId(sourceServerId) &&
                parentGroupServerId?.let(PortableRecordValuesV1::isServerId) != false &&
                creatorServerId?.let(PortableRecordValuesV1::isServerId) != false
        ) { "Invalid lab group ID" }
        require(memberCount >= 0 && subGroupsCount >= 0) { "Invalid lab group count" }
        require(
            listOfNotNull(createdAtUnixMs, updatedAtUnixMs).all { it in PortableRecordValuesV1.timestampRange }
        ) { "Invalid lab group timestamp" }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun localId(serverId: Long): String {
            val text = serverId.toString()
            require(PortableRecordValuesV1.isServerId(text)) { "Invalid lab group server ID" }
            return UUID.nameUUIDFromBytes("cupcake:portable:v1:lab-group:$text".encodeToByteArray()).toString()
        }

        fun decode(line: String): PortableLabGroupRecordV1 =
            json.decodeFromString<PortableLabGroupRecordV1>(line).also { it.validate() }

        fun from(entity: LabGroupEntity, resolvedParentId: String? = null): PortableLabGroupRecordV1 =
            PortableLabGroupRecordV1(
                id = localId(entity.serverId),
                sourceServerId = entity.serverId.toString(),
                name = entity.name,
                description = entity.description,
                parentGroupId = resolvedParentId,
                parentGroupServerId = entity.parentGroupId?.toString(),
                parentGroupName = entity.parentGroupName,
                isActive = entity.isActive,
                allowMemberInvites = entity.allowMemberInvites,
                allowProcessJobs = entity.allowProcessJobs,
                memberCount = entity.memberCount,
                subGroupsCount = entity.subGroupsCount,
                isCreator = entity.isCreator,
                isMember = entity.isMember,
                canInvite = entity.canInvite,
                canManage = entity.canManage,
                canProcessJobs = entity.canProcessJobs
            ).also { it.validate() }
    }
}
