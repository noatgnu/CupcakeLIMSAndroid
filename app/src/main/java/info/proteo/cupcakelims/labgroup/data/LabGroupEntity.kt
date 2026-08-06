package info.proteo.cupcakelims.labgroup.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lab_groups")
data class LabGroupEntity(
    @PrimaryKey val serverId: Long,
    val name: String,
    val description: String? = null,
    val parentGroupId: Long? = null,
    val parentGroupName: String? = null,
    val isActive: Boolean = true,
    val allowMemberInvites: Boolean = true,
    val allowProcessJobs: Boolean = false,
    val memberCount: Int = 0,
    val subGroupsCount: Int = 0,
    val isCreator: Boolean = false,
    val isMember: Boolean = false,
    val canInvite: Boolean = false,
    val canManage: Boolean = false,
    val canProcessJobs: Boolean = false
)
