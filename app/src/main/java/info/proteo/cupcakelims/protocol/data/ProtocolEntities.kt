package info.proteo.cupcakelims.protocol.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * Dual-ID pattern (doc 01): `clientId` is minted on-device and is the local
 * primary key; `serverId` is filled in once the outbox pushes the record.
 * Protocol -> Section -> Step is the one real cascade-delete object graph
 * (doc 01), ported as real Room foreign keys.
 */
@Entity(tableName = "protocols")
data class ProtocolEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val protocolTitle: String,
    val protocolDescription: String? = null,
    val enabled: Boolean = false,
    val isLocallyAuthored: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "protocol_sections",
    foreignKeys = [
        ForeignKey(
            entity = ProtocolEntity::class,
            parentColumns = ["clientId"],
            childColumns = ["protocolClientId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("protocolClientId")]
)
data class ProtocolSectionEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val protocolClientId: String,
    val sectionDescription: String? = null,
    val order: Int = 0,
    val sectionDuration: Int? = null
)

@Entity(
    tableName = "protocol_steps",
    foreignKeys = [
        ForeignKey(
            entity = ProtocolSectionEntity::class,
            parentColumns = ["clientId"],
            childColumns = ["sectionClientId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sectionClientId")]
)
data class ProtocolStepEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val sectionClientId: String,
    val stepDescription: String,
    val order: Int = 0,
    val stepDuration: Int? = null
)

data class SectionWithSteps(
    @Embedded val section: ProtocolSectionEntity,
    @Relation(parentColumn = "clientId", entityColumn = "sectionClientId")
    val steps: List<ProtocolStepEntity>
)

data class ProtocolWithSections(
    @Embedded val protocol: ProtocolEntity,
    @Relation(parentColumn = "clientId", entityColumn = "protocolClientId")
    val sections: List<ProtocolSectionEntity>
)

data class ProtocolWithSectionsAndSteps(
    @Embedded val protocol: ProtocolEntity,
    @Relation(
        entity = ProtocolSectionEntity::class,
        parentColumn = "clientId",
        entityColumn = "protocolClientId"
    )
    val sections: List<SectionWithSteps>
)
