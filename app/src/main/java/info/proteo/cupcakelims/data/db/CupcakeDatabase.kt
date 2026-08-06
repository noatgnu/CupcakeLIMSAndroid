package info.proteo.cupcakelims.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import info.proteo.cupcakelims.data.sync.OutboxDao
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.instrument.data.BookingDao
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentDao
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.job.data.JobDao
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupDao
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.protocol.data.ProtocolDao
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionDao
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepDao
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.session.data.SessionDao
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.StepAnnotationDao
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.storage.data.ReagentActionDao
import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.StorageLocationDao
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentDao
import info.proteo.cupcakelims.storage.data.StoredReagentEntity

@Database(
    entities = [
        InstanceMetadataEntity::class,
        OutboxEntity::class,
        ProtocolEntity::class,
        ProtocolSectionEntity::class,
        ProtocolStepEntity::class,
        SessionEntity::class,
        JobEntity::class,
        LabGroupEntity::class,
        InstrumentEntity::class,
        BookingEntity::class,
        StorageLocationEntity::class,
        StoredReagentEntity::class,
        ReagentActionEntity::class,
        StepAnnotationEntity::class
    ],
    version = 15,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class CupcakeDatabase : RoomDatabase() {
    abstract fun instanceMetadataDao(): InstanceMetadataDao
    abstract fun outboxDao(): OutboxDao
    abstract fun protocolDao(): ProtocolDao
    abstract fun protocolSectionDao(): ProtocolSectionDao
    abstract fun protocolStepDao(): ProtocolStepDao
    abstract fun sessionDao(): SessionDao
    abstract fun jobDao(): JobDao
    abstract fun labGroupDao(): LabGroupDao
    abstract fun instrumentDao(): InstrumentDao
    abstract fun bookingDao(): BookingDao
    abstract fun storageLocationDao(): StorageLocationDao
    abstract fun storedReagentDao(): StoredReagentDao
    abstract fun reagentActionDao(): ReagentActionDao
    abstract fun stepAnnotationDao(): StepAnnotationDao
}
