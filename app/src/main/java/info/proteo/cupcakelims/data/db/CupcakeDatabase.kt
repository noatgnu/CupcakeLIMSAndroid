package info.proteo.cupcakelims.data.db

import androidx.room.AutoMigration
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
import info.proteo.cupcakelims.job.data.JobBookingDao
import info.proteo.cupcakelims.job.data.JobBookingEntity
import info.proteo.cupcakelims.job.data.JobNoteDao
import info.proteo.cupcakelims.job.data.JobNoteEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupDao
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableDao
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableEntity
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionDao
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolDao
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionDao
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepDao
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRatingDao
import info.proteo.cupcakelims.protocol.data.ProtocolRatingEntity
import info.proteo.cupcakelims.protocol.data.StepReagentDao
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.session.data.SessionDao
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.StepAnnotationDao
import info.proteo.cupcakelims.project.data.ProjectDao
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.session.data.StepVariationDao
import info.proteo.cupcakelims.session.data.StepVariationEntity
import info.proteo.cupcakelims.session.data.TimeKeeperDao
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import info.proteo.cupcakelims.storage.data.ReagentActionDao
import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.StorageLocationDao
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentDao
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import info.proteo.cupcakelims.transcription.data.TranscriptionTermDao
import info.proteo.cupcakelims.transcription.data.TranscriptionTermEntity
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobDao
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobEntity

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
        StepAnnotationEntity::class,
        ProjectEntity::class,
        TimeKeeperEntity::class,
        StepReagentEntity::class,
        ProtocolRatingEntity::class,
        FavouriteMetadataOptionEntity::class,
        CachedMetadataTableEntity::class,
        RecordAuthorEntity::class,
        TranscriptionTermEntity::class,
        TranscriptionJobEntity::class,
        StepVariationEntity::class,
        JobNoteEntity::class,
        JobBookingEntity::class
    ],
    version = 34,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
        AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13),
        AutoMigration(from = 13, to = 14),
        AutoMigration(from = 14, to = 15),
        AutoMigration(from = 16, to = 17),
        AutoMigration(from = 17, to = 18),
        AutoMigration(from = 18, to = 19),
        AutoMigration(from = 19, to = 20),
        AutoMigration(from = 20, to = 21)
    ]
)
@TypeConverters(Converters::class)
abstract class CupcakeDatabase : RoomDatabase() {
    abstract fun instanceMetadataDao(): InstanceMetadataDao
    abstract fun outboxDao(): OutboxDao
    abstract fun protocolDao(): ProtocolDao

    abstract fun stepReagentDao(): StepReagentDao
    abstract fun protocolRatingDao(): ProtocolRatingDao
    abstract fun protocolSectionDao(): ProtocolSectionDao
    abstract fun protocolStepDao(): ProtocolStepDao
    abstract fun sessionDao(): SessionDao
    abstract fun jobDao(): JobDao
    abstract fun labGroupDao(): LabGroupDao
    abstract fun instrumentDao(): InstrumentDao
    abstract fun bookingDao(): BookingDao
    abstract fun storageLocationDao(): StorageLocationDao

    abstract fun projectDao(): ProjectDao

    abstract fun timeKeeperDao(): TimeKeeperDao
    abstract fun storedReagentDao(): StoredReagentDao
    abstract fun reagentActionDao(): ReagentActionDao
    abstract fun stepAnnotationDao(): StepAnnotationDao
    abstract fun favouriteMetadataOptionDao(): FavouriteMetadataOptionDao
    abstract fun cachedMetadataTableDao(): CachedMetadataTableDao
    abstract fun recordAuthorDao(): RecordAuthorDao
    abstract fun transcriptionTermDao(): TranscriptionTermDao
    abstract fun transcriptionJobDao(): TranscriptionJobDao
    abstract fun stepVariationDao(): StepVariationDao
    abstract fun jobNoteDao(): JobNoteDao
    abstract fun jobBookingDao(): JobBookingDao
}
