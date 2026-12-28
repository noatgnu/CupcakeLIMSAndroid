package info.proteo.cupcakelims.protocol.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProtocolDao {
    @Transaction
    @Query("SELECT * FROM protocols")
    suspend fun allWithSectionsAndSteps(): List<ProtocolWithSectionsAndSteps>

    @Query("SELECT * FROM protocols ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ProtocolEntity>>

    @Query("SELECT * FROM protocols WHERE missingSince IS NULL ORDER BY createdAt DESC")
    fun observeAvailable(): Flow<List<ProtocolEntity>>

    @Query("UPDATE protocols SET missingSince = :at WHERE serverId IN (:serverIds) AND missingSince IS NULL")
    suspend fun markMissing(serverIds: List<Long>, at: Long)

    @Query("SELECT * FROM protocols")
    suspend fun all(): List<ProtocolEntity>

    @Query("SELECT * FROM protocols WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): ProtocolEntity?

    @Query("SELECT * FROM protocols WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): ProtocolEntity?

    @Transaction
    @Query("SELECT * FROM protocols WHERE clientId = :clientId")
    fun observeWithSections(clientId: String): Flow<ProtocolWithSections?>

    @Transaction
    @Query("SELECT * FROM protocols WHERE clientId = :clientId")
    fun observeWithSectionsAndSteps(clientId: String): Flow<ProtocolWithSectionsAndSteps?>

    @Query("SELECT * FROM protocols WHERE serverId IS NOT NULL")
    suspend fun allSynced(): List<ProtocolEntity>

    @Upsert
    suspend fun upsert(entity: ProtocolEntity)

    @Query("DELETE FROM protocols WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}

@Dao
interface ProtocolSectionDao {
    @Query("SELECT * FROM protocol_sections")
    suspend fun all(): List<ProtocolSectionEntity>

    @Query("SELECT * FROM protocol_sections")
    fun observeAll(): Flow<List<ProtocolSectionEntity>>

    @Query("SELECT * FROM protocol_sections WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): ProtocolSectionEntity?

    @Query("SELECT * FROM protocol_sections WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): ProtocolSectionEntity?

    @Query("SELECT * FROM protocol_sections WHERE protocolClientId = :protocolClientId AND serverId IS NOT NULL")
    suspend fun allSyncedForProtocol(protocolClientId: String): List<ProtocolSectionEntity>

    @Query("SELECT COUNT(*) FROM protocol_sections WHERE protocolClientId = :protocolClientId")
    suspend fun countForProtocol(protocolClientId: String): Int

    @Upsert
    suspend fun upsert(entity: ProtocolSectionEntity)

    @Query("DELETE FROM protocol_sections WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}

@Dao
interface ProtocolStepDao {
    @Query("SELECT * FROM protocol_steps")
    suspend fun all(): List<ProtocolStepEntity>

    @Query("SELECT * FROM protocol_steps")
    fun observeAll(): Flow<List<ProtocolStepEntity>>

    @Transaction
    @Query("SELECT * FROM protocol_sections WHERE clientId = :sectionClientId")
    fun observeSectionWithSteps(sectionClientId: String): Flow<SectionWithSteps?>

    @Query("SELECT * FROM protocol_steps WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): ProtocolStepEntity?

    @Query("SELECT * FROM protocol_steps WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): ProtocolStepEntity?

    @Query("SELECT * FROM protocol_steps WHERE sectionClientId = :sectionClientId AND serverId IS NOT NULL")
    suspend fun allSyncedForSection(sectionClientId: String): List<ProtocolStepEntity>

    @Query("SELECT COUNT(*) FROM protocol_steps WHERE sectionClientId = :sectionClientId")
    suspend fun countForSection(sectionClientId: String): Int

    @Upsert
    suspend fun upsert(entity: ProtocolStepEntity)

    @Query("DELETE FROM protocol_steps WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}
