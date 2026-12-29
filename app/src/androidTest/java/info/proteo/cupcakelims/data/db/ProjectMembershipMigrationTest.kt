package info.proteo.cupcakelims.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import java.io.File
import java.io.IOException
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectMembershipMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), CupcakeDatabase::class.java)

    @Test
    fun unsupportedDowngradePreservesTheNewerSchemaAndOutbox() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val instanceId = "unsupported-downgrade-test"
        val databaseName = "cupcake-$instanceId.db"
        context.deleteDatabase(databaseName)
        try {
            helper.createDatabase(databaseName, 30).use { db ->
                db.execSQL("PRAGMA user_version = 35")
                db.execSQL(
                    "INSERT INTO outbox (id, operationType, relatedClientId, status, retryCount, createdAt, sequence) " +
                        "VALUES ('operation', 'CREATE_JOB', 'job', 'pending', 0, 1, 1)"
                )
            }
            val room = CupcakeDatabaseProvider(context).databaseFor(instanceId)
            try {
                assertThrows(IllegalStateException::class.java) {
                    room.openHelper.writableDatabase
                }
            } finally {
                room.close()
            }
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(databaseName).path,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { db ->
                assertEquals(35, db.version)
                db.rawQuery("SELECT relatedClientId FROM outbox WHERE id = 'operation'", null).use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("job", row.getString(0))
                }
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun everyHistoricalSchemaUpgradesThroughTheProductionProvider() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (version in 1..24) {
            val instanceId = "historical-migration-$version-${UUID.randomUUID()}"
            val databaseName = "cupcake-$instanceId.db"
            context.deleteDatabase(databaseName)
            try {
                helper.createDatabase(databaseName, version).use { db ->
                    db.execSQL(
                        "INSERT INTO instance_metadata (id, isStaff, username, isForceOffline) VALUES (0, 0, 'offline-user', 1)"
                    )
                    if (version >= 2) {
                        db.execSQL(
                            "INSERT INTO outbox (id, operationType, relatedClientId, status, retryCount, createdAt, sequence) " +
                                "VALUES ('operation', 'CREATE_JOB', 'job', 'pending', 0, 1, 1)"
                        )
                    }
                    if (version in 19..22) {
                        db.execSQL(
                            "INSERT INTO time_keepers (serverId, sessionClientId, stepClientId, started, currentDuration, originalDuration) " +
                                "VALUES (42, 'session', 'step', 1, 10, 60)"
                        )
                    }
                }

                val room = CupcakeDatabaseProvider(context).databaseFor(instanceId)
                try {
                    val db = room.openHelper.writableDatabase
                    assertEquals("Schema starting at $version", 34, db.version)
                    db.query("SELECT username, isForceOffline FROM instance_metadata WHERE id = 0").use { row ->
                        assertTrue("Metadata starting at $version", row.moveToFirst())
                        assertEquals("offline-user", row.getString(0))
                        assertEquals(1, row.getInt(1))
                    }
                    if (version >= 2) {
                        db.query("SELECT relatedClientId, status FROM outbox WHERE id = 'operation'").use { row ->
                            assertTrue("Outbox starting at $version", row.moveToFirst())
                            assertEquals("job", row.getString(0))
                            assertEquals("pending", row.getString(1))
                        }
                    }
                    if (version in 19..22) {
                        db.query("SELECT clientId, sessionClientId, stepClientId, started, currentDuration, originalDuration FROM time_keepers WHERE serverId = 42").use { row ->
                            assertTrue("Timer starting at $version", row.moveToFirst())
                            assertEquals("legacy-time-keeper-42", row.getString(0))
                            assertEquals("session", row.getString(1))
                            assertEquals("step", row.getString(2))
                            assertEquals(1, row.getInt(3))
                            assertEquals(10, row.getInt(4))
                            assertEquals(60, row.getInt(5))
                        }
                    }
                } finally {
                    room.close()
                }
            } finally {
                context.deleteDatabase(databaseName)
                context.getDatabasePath("$databaseName.generations").deleteRecursively()
            }
        }
    }

    @Test
    fun stagedUpgradePreservesTheOldDatabaseAndAttachmentAndReopensThePublishedGeneration() {
        withAttachmentFixture { context, instanceId, original, sourceAttachment, bytes ->
            sourceAttachment.writeBytes(bytes)
            val generations = original.resolveSibling("${original.name}.generations")

            val first = CupcakeDatabaseProvider(context).databaseFor(instanceId)
            try {
                val database = first.openHelper.writableDatabase
                assertEquals(34, database.version)
                database.execSQL("UPDATE sessions SET name = 'Edited after upgrade' WHERE clientId = 'session'")
                database.execSQL("UPDATE step_annotations SET pendingFileName = NULL WHERE clientId = 'annotation'")
            } finally {
                first.close()
            }

            assertOriginalSession(original)
            assertArrayEquals(bytes, generations.resolve("recovery-24").resolve(sourceAttachment.name).readBytes())
            assertArrayEquals(bytes, sourceAttachment.readBytes())
            sourceAttachment.delete()
            assertArrayEquals(bytes, generations.resolve("recovery-24").resolve(sourceAttachment.name).readBytes())

            val reopened = CupcakeDatabaseProvider(context).databaseFor(instanceId)
            try {
                reopened.openHelper.writableDatabase.query("SELECT name FROM sessions WHERE clientId = 'session'").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("Edited after upgrade", row.getString(0))
                }
            } finally {
                reopened.close()
            }
        }
    }

    @Test
    fun stagedUpgradeIncludesCommitsInTheSourceWriteAheadLog() {
        withAttachmentFixture { context, instanceId, original, sourceAttachment, bytes ->
            sourceAttachment.writeBytes(bytes)
            val cloneId = "$instanceId-wal"
            val clone = context.getDatabasePath("cupcake-$cloneId.db")
            val cloneWal = clone.resolveSibling("${clone.name}-wal")
            try {
                SQLiteDatabase.openDatabase(original.path, null, SQLiteDatabase.OPEN_READWRITE).use { writer ->
                    assertTrue(writer.enableWriteAheadLogging())
                    writer.rawQuery("PRAGMA wal_autocheckpoint = 0", null).use { it.moveToFirst() }
                    writer.execSQL("UPDATE sessions SET name = 'Committed in WAL' WHERE clientId = 'session'")
                    val originalWal = original.resolveSibling("${original.name}-wal")
                    assertTrue(originalWal.length() > 32)
                    original.copyTo(clone)
                    originalWal.copyTo(cloneWal)
                }

                val upgraded = CupcakeDatabaseProvider(context).databaseFor(cloneId)
                try {
                    upgraded.openHelper.writableDatabase.query("SELECT name FROM sessions WHERE clientId = 'session'").use { row ->
                        assertTrue(row.moveToFirst())
                        assertEquals("Committed in WAL", row.getString(0))
                    }
                } finally {
                    upgraded.close()
                }
            } finally {
                context.deleteDatabase(clone.name)
                clone.resolveSibling("${clone.name}.generations").deleteRecursively()
            }
        }
    }

    @Test
    fun aFailedStagedMigrationLeavesTheSourceAndRecoveryAttachmentAvailable() {
        withAttachmentFixture { context, instanceId, original, sourceAttachment, bytes ->
            sourceAttachment.writeBytes(bytes)
            val generations = original.resolveSibling("${original.name}.generations")

            assertThrows(IOException::class.java) {
                NotebookMigrationStorage(context).prepare(original, 34) { staged ->
                    staged.writeText("interrupted migration")
                    throw IOException("Simulated interrupted migration")
                }
            }

            assertOriginalSession(original)
            assertFalse(generations.resolve("34").exists())
            assertArrayEquals(bytes, generations.resolve("recovery-24").resolve(sourceAttachment.name).readBytes())

            val retry = CupcakeDatabaseProvider(context).databaseFor(instanceId)
            try {
                assertEquals(34, retry.openHelper.writableDatabase.version)
            } finally {
                retry.close()
            }
        }
    }

    @Test
    fun aMissingPendingAttachmentBlocksPublicationAndAllowsRetry() {
        withAttachmentFixture { context, instanceId, original, sourceAttachment, bytes ->
            val room = CupcakeDatabaseProvider(context).databaseFor(instanceId)
            try {
                assertThrows(IOException::class.java) {
                    room.openHelper.writableDatabase
                }
                assertOriginalSession(original)
                assertFalse(original.resolveSibling("${original.name}.generations").resolve("34").exists())

                sourceAttachment.writeBytes(bytes)
                assertEquals(34, room.openHelper.writableDatabase.version)
            } finally {
                room.close()
            }
        }
    }

    @Test
    fun jobProjectClientIdMigrationLinksSyncedProjectsAndKeepsLocalJobs() {
        val name = "job-project-client-id-${UUID.randomUUID()}.db"
        helper.createDatabase(name, 25).use { db ->
            db.execSQL(
                "INSERT INTO projects (clientId, serverId, projectName, sessionCount, createdAt) VALUES ('project-a', 7, 'Synced project', 0, 1)"
            )
            db.execSQL(
                "INSERT INTO jobs (clientId, serverId, jobName, jobType, status, staffUsernames, canEditStaffOnlyColumns, " +
                    "isLocallyAuthored, createdAt, updatedAt, projectId) VALUES ('linked', 3, 'Linked job', 'analysis', 'draft', '[]', 0, 0, 1, 1, 7)"
            )
            db.execSQL(
                "INSERT INTO jobs (clientId, jobName, jobType, status, staffUsernames, canEditStaffOnlyColumns, " +
                    "isLocallyAuthored, createdAt, updatedAt, projectId) VALUES ('orphan', 'Orphan job', 'analysis', 'draft', '[]', 0, 1, 1, 1, 99)"
            )
            db.execSQL(
                "INSERT INTO jobs (clientId, jobName, jobType, status, staffUsernames, canEditStaffOnlyColumns, " +
                    "isLocallyAuthored, createdAt, updatedAt) VALUES ('local', 'Local job', 'analysis', 'draft', '[]', 0, 1, 1, 1)"
            )
        }
        try {
            helper.runMigrationsAndValidate(name, 26, true, jobProjectClientIdMigration).use { db ->
                db.query("SELECT clientId, projectId, projectClientId FROM jobs ORDER BY clientId").use { row ->
                    assertTrue(row.moveToNext())
                    assertEquals("linked", row.getString(0))
                    assertEquals(7, row.getLong(1))
                    assertEquals("project-a", row.getString(2))
                    assertTrue(row.moveToNext())
                    assertEquals("local", row.getString(0))
                    assertTrue(row.isNull(1))
                    assertTrue(row.isNull(2))
                    assertTrue(row.moveToNext())
                    assertEquals("orphan", row.getString(0))
                    assertEquals(99, row.getLong(1))
                    assertTrue(row.isNull(2))
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    @Test
    fun recordAuthorsMigrationAddsAnEmptyAuthorTableAndKeepsSessions() {
        val name = "record-authors-${UUID.randomUUID()}.db"
        helper.createDatabase(name, 26).use { db ->
            db.execSQL(
                "INSERT INTO sessions (clientId, serverId, name, enabled, status, protocolServerIds, protocolClientIds, " +
                    "isLocallyAuthored, createdAt, projectIds) VALUES ('session', 70, 'Synced session', 0, 'draft', '[]', '[]', 0, 1, '[]')"
            )
        }
        try {
            helper.runMigrationsAndValidate(name, 27, true, recordAuthorsMigration).use { db ->
                db.query("SELECT COUNT(*) FROM record_authors").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals(0, row.getInt(0))
                }
                db.execSQL("INSERT INTO record_authors (kind, recordServerId, authorServerId, authorUsername) VALUES ('session', 70, 3, 'jane.doe')")
                db.query("SELECT s.name, a.authorUsername FROM sessions s JOIN record_authors a ON a.kind = 'session' AND a.recordServerId = s.serverId").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("Synced session", row.getString(0))
                    assertEquals("jane.doe", row.getString(1))
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    @Test
    fun transcriptionTermsMigrationAddsAnEmptyTermTableAndKeepsSessions() {
        val name = "transcription-terms-${UUID.randomUUID()}.db"
        helper.createDatabase(name, 27).use { db ->
            db.execSQL(
                "INSERT INTO sessions (clientId, serverId, name, enabled, status, protocolServerIds, protocolClientIds, " +
                    "isLocallyAuthored, createdAt, projectIds) VALUES ('session', 71, 'Synced session', 0, 'draft', '[]', '[]', 0, 1, '[9]')"
            )
        }
        try {
            helper.runMigrationsAndValidate(name, 28, true, transcriptionTermsMigration).use { db ->
                db.query("SELECT COUNT(*) FROM transcription_terms").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals(0, row.getInt(0))
                }
                db.execSQL(
                    "INSERT INTO transcription_terms (clientId, text, spokenForm, scope, projectServerId, canEdit, pendingDeletion, " +
                        "pendingUpdate, createdAt) VALUES ('term', 'RAB8A', 'rab eight a', 'project', 9, 1, 0, 0, 1)"
                )
                db.query("SELECT s.name, t.text FROM sessions s JOIN transcription_terms t ON t.projectServerId = 9").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("Synced session", row.getString(0))
                    assertEquals("RAB8A", row.getString(1))
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    @Test
    fun transcriptionJobsMigrationAddsTheQueueAndKeepsAnnotations() {
        val name = "transcription-jobs-${UUID.randomUUID()}.db"
        helper.createDatabase(name, 28).use { db ->
            db.execSQL(
                "INSERT INTO sessions (clientId, serverId, name, enabled, status, protocolServerIds, protocolClientIds, " +
                    "isLocallyAuthored, createdAt, projectIds) VALUES ('session', 71, 'Synced session', 0, 'draft', '[]', '[]', 0, 1, '[]')"
            )
            db.execSQL(
                "INSERT INTO step_annotations (clientId, serverId, sessionClientId, stepClientId, annotationText, annotationType, " +
                    "transcription, scratched, `order`, createdAt) VALUES ('note', 5, 'session', 'step', '', 'audio', 'WEBVTT', 0, 0, 1)"
            )
        }
        try {
            helper.runMigrationsAndValidate(name, 29, true, transcriptionJobsMigration).use { db ->
                db.query("SELECT transcription, transcriptionLanguage, translation FROM step_annotations WHERE clientId = 'note'").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("WEBVTT", row.getString(0))
                    assertTrue(row.isNull(1))
                    assertTrue(row.isNull(2))
                }
                db.execSQL(
                    "INSERT INTO transcription_jobs (annotationClientId, audioFileName, languageCode, engineKind, vocabularyJson, " +
                        "spokenFormsJson, translateToEnglish, clipDurationSeconds, state, attempts, createdAt) " +
                        "VALUES ('note', 'note.m4a', 'fr-FR', 'WHISPER', '[]', '{}', 1, 8.0, 'QUEUED', 0, 1)"
                )
                db.query("SELECT COUNT(*) FROM transcription_jobs").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals(1, row.getInt(0))
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    @Test
    fun missingSinceMigrationAddsTheFlagAndKeepsCachedRecords() {
        val name = "missing-since-${UUID.randomUUID()}.db"
        helper.createDatabase(name, 31).use { db ->
            db.execSQL("INSERT INTO instruments (serverId, name, enabled, acceptsBookings, allowOverlappingBookings, maintenanceOverdue) VALUES (4, 'Exploris 480', 1, 1, 0, 0)")
            db.execSQL("INSERT INTO projects (clientId, serverId, projectName, sessionCount, createdAt) VALUES ('project', 12, 'HEp-3 dormancy', 0, 1)")
            db.execSQL("INSERT INTO protocols (clientId, serverId, protocolTitle, enabled, isLocallyAuthored, createdAt, updatedAt) VALUES ('protocol', 42, 'Rab10 starter culture', 1, 0, 1, 1)")
            db.execSQL("INSERT INTO storage_locations (serverId, name, objectType, canDelete, accessLabGroupsCsv) VALUES (7, 'Freezer A', 'freezer', 0, '')")
            db.execSQL(
                "INSERT INTO stored_reagents (clientId, serverId, storageLocationServerId, reagentName, reagentUnit, quantity, shareable, accessAll, " +
                    "accessUsersCsv, accessLabGroupsCsv, notifyOnLowStock, createdAt) VALUES ('stock', 55, 7, 'Trypsin Gold', 'ug', 100, 1, 0, '', '', 0, 1)"
            )
        }
        try {
            helper.runMigrationsAndValidate(name, 32, true, missingSinceMigration).use { db ->
                for ((table, key) in listOf("instruments" to "serverId = 4", "projects" to "serverId = 12", "protocols" to "serverId = 42", "stored_reagents" to "serverId = 55")) {
                    db.query("SELECT missingSince FROM $table WHERE $key").use { row ->
                        assertTrue(table, row.moveToFirst())
                        assertTrue(table, row.isNull(0))
                    }
                }
                db.execSQL("UPDATE projects SET missingSince = 1700000000000 WHERE serverId = 12")
                db.query("SELECT projectName, missingSince FROM projects WHERE serverId = 12").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("HEp-3 dormancy", row.getString(0))
                    assertEquals(1700000000000L, row.getLong(1))
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    @Test
    fun bookingAnnotationUsageMigrationAddsTheUsageLinkAndKeepsAnnotations() {
        val name = "booking-usage-${UUID.randomUUID()}.db"
        helper.createDatabase(name, 32).use { db ->
            db.execSQL("INSERT INTO sessions (clientId, serverId, name, enabled, status, protocolServerIds, protocolClientIds, isLocallyAuthored, createdAt) VALUES ('session', 8, 'Rab10', 1, 'active', '[]', '[]', 0, 1)")
            db.execSQL("INSERT INTO step_annotations (clientId, serverId, sessionClientId, stepClientId, annotationText, annotationType, scratched, `order`, createdAt) VALUES ('booking', 31, 'session', 'step', 'Instrument booking: Exploris 480', 'booking', 0, 0, 1)")
        }
        try {
            helper.runMigrationsAndValidate(name, 33, true, bookingAnnotationUsageMigration).use { db ->
                db.query("SELECT annotationText, instrumentUsageServerId FROM step_annotations WHERE clientId = 'booking'").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("Instrument booking: Exploris 480", row.getString(0))
                    assertTrue(row.isNull(1))
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    @Test
    fun jobBookingsMigrationAddsTheJobInstrumentAndBookingsTableAndKeepsJobs() {
        val name = "job-bookings-${UUID.randomUUID()}.db"
        helper.createDatabase(name, 33).use { db ->
            db.execSQL(
                "INSERT INTO jobs (clientId, serverId, jobName, jobType, status, staffUsernames, canEditStaffOnlyColumns, " +
                    "isLocallyAuthored, createdAt, updatedAt) VALUES ('job', 3, 'HEp-3', 'analysis', 'submitted', '[]', 0, 0, 1, 1)"
            )
        }
        try {
            helper.runMigrationsAndValidate(name, 34, true, jobBookingsMigration).use { db ->
                db.query("SELECT jobName, instrumentServerId FROM jobs WHERE clientId = 'job'").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals("HEp-3", row.getString(0))
                    assertTrue(row.isNull(1))
                }
                db.execSQL("PRAGMA foreign_keys = ON")
                db.execSQL("INSERT INTO job_bookings (clientId, serverId, jobClientId, annotationText, `order`) VALUES ('b', 81, 'job', 'Instrument booking for Exploris 480', 0)")
                db.execSQL("DELETE FROM jobs WHERE clientId = 'job'")
                db.query("SELECT COUNT(*) FROM job_bookings").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals(0, row.getInt(0))
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    @Test
    fun jobNotesMigrationAddsNotesTableAndOwnerAndKeepsJobs() {
        val name = "job-notes-${UUID.randomUUID()}.db"
        helper.createDatabase(name, 30).use { db ->
            db.execSQL(
                "INSERT INTO jobs (clientId, serverId, jobName, jobType, status, staffUsernames, canEditStaffOnlyColumns, " +
                    "isLocallyAuthored, createdAt, updatedAt) VALUES ('job', 3, 'HEp-3', 'analysis', 'submitted', '[]', 0, 0, 1, 1)"
            )
        }
        try {
            helper.runMigrationsAndValidate(name, 31, true, jobNotesMigration).use { db ->
                db.query("SELECT serverId, ownerUsername FROM jobs WHERE clientId = 'job'").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals(3L, row.getLong(0))
                    assertTrue(row.isNull(1))
                }
                db.execSQL(
                    "INSERT INTO job_notes (clientId, jobClientId, annotationText, annotationType, role, `order`, transcribed, " +
                        "scratched, canEdit, canDelete, createdAt) VALUES ('note', 'job', 'Rack B', 'text', 'user', 0, 0, 0, 1, 1, 1)"
                )
                db.execSQL("PRAGMA foreign_keys = ON")
                db.execSQL("DELETE FROM jobs WHERE clientId = 'job'")
                db.query("SELECT COUNT(*) FROM job_notes").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals(0, row.getInt(0))
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    @Test
    fun stepVariationsMigrationAddsAnEmptyVariationTableAndKeepsSessions() {
        val name = "step-variations-${UUID.randomUUID()}.db"
        helper.createDatabase(name, 29).use { db ->
            db.execSQL(
                "INSERT INTO sessions (clientId, serverId, name, enabled, status, protocolServerIds, protocolClientIds, " +
                    "isLocallyAuthored, createdAt, projectIds) VALUES ('session', 48, 'Synced session', 0, 'draft', '[]', '[]', 0, 1, '[]')"
            )
        }
        try {
            helper.runMigrationsAndValidate(name, 30, true, stepVariationsMigration).use { db ->
                db.query("SELECT serverId FROM sessions WHERE clientId = 'session'").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals(48L, row.getLong(0))
                }
                db.execSQL(
                    "INSERT INTO step_variations (serverId, stepServerId, sessionServerId, variationDescription, variationDuration) " +
                        "VALUES (5, 31, 48, 'Shaken at 200 rpm', 5400)"
                )
                db.query("SELECT variationDuration FROM step_variations WHERE sessionServerId = 48").use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals(5400, row.getInt(0))
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    private fun withAttachmentFixture(action: (Context, String, File, File, ByteArray) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val instanceId = "staged-${UUID.randomUUID()}"
        val databaseName = "cupcake-$instanceId.db"
        val original = context.getDatabasePath(databaseName)
        val pendingDirectory = PendingAnnotationFileStorage.directory(context).apply { mkdirs() }
        val attachment = pendingDirectory.resolve("$instanceId.png")
        try {
            helper.createDatabase(databaseName, 24).use { db ->
                db.execSQL(
                    "INSERT INTO sessions (clientId, name, enabled, status, protocolServerIds, protocolClientIds, " +
                        "isLocallyAuthored, createdAt) VALUES ('session', 'Local session', 0, 'draft', '[]', '[]', 1, 1)"
                )
                db.execSQL(
                    "INSERT INTO step_annotations (clientId, sessionClientId, stepClientId, annotationText, annotationType, " +
                        "pendingFileName, scratched, `order`, createdAt) VALUES ('annotation', 'session', 'step', '', 'image', ?, 0, 0, 1)",
                    arrayOf(attachment.name)
                )
            }
            action(context, instanceId, original, attachment, byteArrayOf(1, 3, 5, 7))
        } finally {
            context.deleteDatabase(databaseName)
            original.resolveSibling("${original.name}.generations").deleteRecursively()
            attachment.delete()
        }
    }

    private fun assertOriginalSession(original: File) {
        SQLiteDatabase.openDatabase(original.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
            assertEquals(24, database.version)
            database.rawQuery("SELECT name FROM sessions WHERE clientId = 'session'", null).use { row ->
                assertTrue(row.moveToFirst())
                assertEquals("Local session", row.getString(0))
            }
        }
    }

    @Test
    fun upgradesExistingJobsSessionsAndOutbox() {
        val databaseName = "project-membership-migration-test"
        helper.createDatabase(databaseName, 24).use { db ->
            db.execSQL(
                "INSERT INTO jobs (clientId, jobName, jobType, status, staffUsernames, canEditStaffOnlyColumns, " +
                    "isLocallyAuthored, createdAt, updatedAt) VALUES ('job', 'Local job', 'analysis', 'draft', '[]', 0, 1, 1, 1)"
            )
            db.execSQL(
                "INSERT INTO sessions (clientId, name, enabled, status, protocolServerIds, protocolClientIds, " +
                    "isLocallyAuthored, createdAt) VALUES ('session', 'Local session', 0, 'draft', '[]', '[]', 1, 1)"
            )
            db.execSQL(
                "INSERT INTO outbox (id, operationType, relatedClientId, status, retryCount, createdAt, sequence) " +
                    "VALUES ('operation', 'CREATE_JOB', 'job', 'pending', 0, 1, 1)"
            )
        }

        helper.runMigrationsAndValidate(databaseName, 25, true, projectMembershipMigration).use { db ->
            db.query("SELECT jobName, projectId FROM jobs WHERE clientId = 'job'").use { row ->
                assertTrue(row.moveToFirst())
                assertEquals("Local job", row.getString(0))
                assertTrue(row.isNull(1))
            }
            db.query("SELECT name, projectIds FROM sessions WHERE clientId = 'session'").use { row ->
                assertTrue(row.moveToFirst())
                assertEquals("Local session", row.getString(0))
                assertEquals("[]", row.getString(1))
            }
            db.query("SELECT relatedClientId FROM outbox WHERE id = 'operation'").use { row ->
                assertTrue(row.moveToFirst())
                assertEquals("job", row.getString(0))
            }
        }
    }
}
