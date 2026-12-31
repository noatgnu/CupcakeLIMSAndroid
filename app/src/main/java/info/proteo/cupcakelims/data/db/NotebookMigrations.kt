package info.proteo.cupcakelims.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val projectMembershipMigration = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE jobs ADD COLUMN projectId INTEGER")
        db.execSQL("ALTER TABLE sessions ADD COLUMN projectIds TEXT NOT NULL DEFAULT '[]'")
    }
}

internal val jobProjectClientIdMigration = object : Migration(25, 26) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE jobs ADD COLUMN projectClientId TEXT")
        db.execSQL(
            "UPDATE jobs SET projectClientId = (SELECT clientId FROM projects WHERE projects.serverId = jobs.projectId LIMIT 1) " +
                "WHERE projectId IS NOT NULL"
        )
    }
}

internal val recordAuthorsMigration = object : Migration(26, 27) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `record_authors` (`kind` TEXT NOT NULL, `recordServerId` INTEGER NOT NULL, " +
                "`authorServerId` INTEGER, `authorUsername` TEXT, PRIMARY KEY(`kind`, `recordServerId`))"
        )
    }
}

internal val transcriptionTermsMigration = object : Migration(27, 28) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `transcription_terms` (`clientId` TEXT NOT NULL, `serverId` INTEGER, " +
                "`text` TEXT NOT NULL, `spokenForm` TEXT NOT NULL, `scope` TEXT NOT NULL, `projectClientId` TEXT, " +
                "`projectServerId` INTEGER, `protocolClientId` TEXT, `protocolServerId` INTEGER, `canEdit` INTEGER NOT NULL, " +
                "`pendingDeletion` INTEGER NOT NULL, `pendingUpdate` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`clientId`))"
        )
    }
}

internal val transcriptionJobsMigration = object : Migration(28, 29) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `transcription_jobs` (`annotationClientId` TEXT NOT NULL, `audioFileName` TEXT NOT NULL, " +
                "`languageCode` TEXT NOT NULL, `engineKind` TEXT NOT NULL, `vocabularyJson` TEXT NOT NULL, " +
                "`spokenFormsJson` TEXT NOT NULL, `translateToEnglish` INTEGER NOT NULL, `clipDurationSeconds` REAL NOT NULL, " +
                "`state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `lastError` TEXT, `createdAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`annotationClientId`))"
        )
        db.execSQL("ALTER TABLE step_annotations ADD COLUMN transcriptionLanguage TEXT")
        db.execSQL("ALTER TABLE step_annotations ADD COLUMN translation TEXT")
    }
}

internal val stepVariationsMigration = object : Migration(29, 30) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `step_variations` (`serverId` INTEGER NOT NULL, `stepServerId` INTEGER NOT NULL, " +
                "`sessionServerId` INTEGER, `variationDescription` TEXT NOT NULL, `variationDuration` INTEGER NOT NULL, " +
                "PRIMARY KEY(`serverId`))"
        )
    }
}

internal val jobNotesMigration = object : Migration(30, 31) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE jobs ADD COLUMN ownerUsername TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `job_notes` (`clientId` TEXT NOT NULL, `serverId` INTEGER, `annotationServerId` INTEGER, " +
                "`jobClientId` TEXT NOT NULL, `annotationText` TEXT NOT NULL, `annotationType` TEXT NOT NULL, `role` TEXT NOT NULL, " +
                "`order` INTEGER NOT NULL, `authorUsername` TEXT, `transcription` TEXT, `transcriptionLanguage` TEXT, " +
                "`translation` TEXT, `transcribed` INTEGER NOT NULL, `pendingFileName` TEXT, `fileUrl` TEXT, " +
                "`scratched` INTEGER NOT NULL, `canEdit` INTEGER NOT NULL, `canDelete` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`clientId`), FOREIGN KEY(`jobClientId`) REFERENCES `jobs`(`clientId`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_job_notes_jobClientId` ON `job_notes` (`jobClientId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_job_notes_serverId` ON `job_notes` (`serverId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_job_notes_annotationServerId` ON `job_notes` (`annotationServerId`)")
    }
}

internal val missingSinceMigration = object : Migration(31, 32) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE instruments ADD COLUMN missingSince INTEGER")
        db.execSQL("ALTER TABLE projects ADD COLUMN missingSince INTEGER")
        db.execSQL("ALTER TABLE protocols ADD COLUMN missingSince INTEGER")
        db.execSQL("ALTER TABLE stored_reagents ADD COLUMN missingSince INTEGER")
    }
}

internal val bookingAnnotationUsageMigration = object : Migration(32, 33) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE step_annotations ADD COLUMN instrumentUsageServerId INTEGER")
    }
}

internal val jobBookingsMigration = object : Migration(33, 34) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE jobs ADD COLUMN instrumentServerId INTEGER")
        db.execSQL("CREATE TABLE IF NOT EXISTS `job_bookings` (`clientId` TEXT NOT NULL, `serverId` INTEGER NOT NULL, `jobClientId` TEXT NOT NULL, `annotationText` TEXT NOT NULL, `order` INTEGER NOT NULL, `instrumentUsageServerId` INTEGER, PRIMARY KEY(`clientId`), FOREIGN KEY(`jobClientId`) REFERENCES `jobs`(`clientId`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_job_bookings_jobClientId` ON `job_bookings` (`jobClientId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_job_bookings_serverId` ON `job_bookings` (`serverId`)")
    }
}

internal val annotationServerIdMigration = object : Migration(34, 35) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE step_annotations ADD COLUMN annotationServerId INTEGER")
    }
}

internal val notebookMigrations = arrayOf(
    migration(6, 7,
        "ALTER TABLE jobs ADD COLUMN labGroupId INTEGER",
        "ALTER TABLE jobs ADD COLUMN labGroupName TEXT",
        "ALTER TABLE jobs ADD COLUMN staffUsernames TEXT NOT NULL DEFAULT '[]'"
    ),
    migration(15, 16,
        "ALTER TABLE step_annotations ADD COLUMN pendingFileName TEXT",
        "ALTER TABLE step_annotations ADD COLUMN annotationType TEXT NOT NULL DEFAULT 'text'",
        "ALTER TABLE step_annotations ADD COLUMN fileUrl TEXT"
    ),
    migration(21, 22,
        "ALTER TABLE jobs ADD COLUMN canEditStaffOnlyColumns INTEGER NOT NULL DEFAULT 0"
    ),
    migration(22, 23,
        "ALTER TABLE outbox ADD COLUMN payloadJson TEXT",
        "CREATE TABLE IF NOT EXISTS `time_keepers_migrating` (`clientId` TEXT NOT NULL, `serverId` INTEGER, `sessionClientId` TEXT NOT NULL, `stepClientId` TEXT, `started` INTEGER NOT NULL, `startTime` TEXT, `currentDuration` INTEGER NOT NULL, `originalDuration` INTEGER NOT NULL, PRIMARY KEY(`clientId`))",
        "INSERT INTO time_keepers_migrating (clientId, serverId, sessionClientId, stepClientId, started, startTime, currentDuration, originalDuration) SELECT 'legacy-time-keeper-' || serverId, serverId, sessionClientId, stepClientId, started, startTime, currentDuration, originalDuration FROM time_keepers",
        "DROP TABLE time_keepers",
        "ALTER TABLE time_keepers_migrating RENAME TO time_keepers",
        "CREATE TABLE IF NOT EXISTS `cached_metadata_tables` (`cacheKey` TEXT NOT NULL, `tableId` INTEGER NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`cacheKey`))",
        "CREATE TABLE IF NOT EXISTS `favourite_metadata_options` (`clientId` TEXT NOT NULL, `serverId` INTEGER, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `value` TEXT, `displayValue` TEXT, `userId` INTEGER, `userUsername` TEXT, `labGroupId` INTEGER, `labGroupName` TEXT, `isGlobal` INTEGER NOT NULL, `pendingDeletion` INTEGER NOT NULL, PRIMARY KEY(`clientId`))"
    ),
    migration(23, 24,
        "ALTER TABLE reagent_actions ADD COLUMN sessionServerId INTEGER",
        "ALTER TABLE reagent_actions ADD COLUMN stepServerId INTEGER",
        "ALTER TABLE reagent_actions ADD COLUMN stepReagentServerId INTEGER",
        "ALTER TABLE storage_locations ADD COLUMN accessLabGroupsCsv TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE storage_locations ADD COLUMN pngBase64 TEXT",
        "ALTER TABLE stored_reagents ADD COLUMN accessLabGroupsCsv TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE stored_reagents ADD COLUMN accessAll INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE stored_reagents ADD COLUMN accessUsersCsv TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE stored_reagents ADD COLUMN pngBase64 TEXT"
    ),
    projectMembershipMigration,
    jobProjectClientIdMigration,
    recordAuthorsMigration,
    transcriptionTermsMigration,
    transcriptionJobsMigration,
    stepVariationsMigration,
    jobNotesMigration,
    missingSinceMigration,
    bookingAnnotationUsageMigration,
    jobBookingsMigration,
    annotationServerIdMigration
)

private fun migration(from: Int, to: Int, vararg statements: String): Migration = object : Migration(from, to) {
    override fun migrate(db: SupportSQLiteDatabase) {
        statements.forEach { db.execSQL(it) }
    }
}
