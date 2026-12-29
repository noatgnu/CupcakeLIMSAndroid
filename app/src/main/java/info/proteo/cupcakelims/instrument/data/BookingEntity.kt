package info.proteo.cupcakelims.instrument.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "instrument_bookings",
    foreignKeys = [
        ForeignKey(
            entity = InstrumentEntity::class,
            parentColumns = ["serverId"],
            childColumns = ["instrumentServerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("instrumentServerId")]
)
data class BookingEntity(
    @PrimaryKey val clientId: String,
    val serverId: Long? = null,
    val instrumentServerId: Long,
    val timeStarted: Long,
    val timeEnded: Long? = null,
    val description: String,
    val maintenance: Boolean = false,
    val approved: Boolean = false,
    val createdAt: Long
)

@Dao
interface BookingDao {
    @Query("SELECT * FROM instrument_bookings WHERE instrumentServerId = :instrumentServerId ORDER BY timeStarted DESC")
    fun observeForInstrument(instrumentServerId: Long): Flow<List<BookingEntity>>

    @Query("SELECT * FROM instrument_bookings")
    suspend fun all(): List<BookingEntity>

    @Query("SELECT * FROM instrument_bookings WHERE serverId IS NOT NULL")
    fun observeSynced(): Flow<List<BookingEntity>>

    @Query("SELECT * FROM instrument_bookings WHERE clientId = :clientId")
    suspend fun getByClientId(clientId: String): BookingEntity?

    @Query("SELECT * FROM instrument_bookings WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: Long): BookingEntity?

    @Query("SELECT * FROM instrument_bookings WHERE instrumentServerId = :instrumentServerId AND serverId IS NOT NULL")
    suspend fun allSyncedForInstrument(instrumentServerId: Long): List<BookingEntity>

    @Upsert
    suspend fun upsert(entity: BookingEntity)

    @Query("DELETE FROM instrument_bookings WHERE clientId IN (:clientIds)")
    suspend fun deleteByClientIds(clientIds: List<String>)
}

internal fun bookingEntityFrom(dto: BookingDto, existingClientId: String?) = BookingEntity(
    clientId = existingClientId ?: UUID.randomUUID().toString(),
    serverId = dto.id,
    instrumentServerId = dto.instrument,
    timeStarted = dto.timeStarted?.let(::parseBookingTime) ?: System.currentTimeMillis(),
    timeEnded = dto.timeEnded?.let(::parseBookingTime),
    description = dto.description.orEmpty(),
    maintenance = dto.maintenance,
    approved = dto.approved,
    createdAt = System.currentTimeMillis()
)

internal fun parseBookingTime(value: String): Long {
    val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
    for (pattern in patterns) {
        try {
            val sdf = SimpleDateFormat(pattern, Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            return sdf.parse(value)?.time ?: continue
        } catch (e: Exception) {
        }
    }
    return System.currentTimeMillis()
}
