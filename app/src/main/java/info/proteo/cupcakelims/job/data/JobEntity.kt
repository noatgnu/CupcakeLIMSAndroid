package info.proteo.cupcakelims.job.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "jobs")
data class JobEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val jobName: String? = null,
    val jobType: String = "analysis",
    val status: String = "draft",
    val submittedAt: String? = null,
    val completedAt: String? = null,
    val funder: String? = null,
    val costCenter: String? = null,
    val labGroupId: Long? = null,
    val labGroupName: String? = null,
    val staffUsernames: List<String> = emptyList(),
    val metadataTableId: Long? = null,
    val metadataTableName: String? = null,
    val canEditStaffOnlyColumns: Boolean = false,
    val isLocallyAuthored: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val projectId: Long? = null,
    val projectClientId: String? = null,
    val ownerUsername: String? = null,
    val instrumentServerId: Long? = null
)
