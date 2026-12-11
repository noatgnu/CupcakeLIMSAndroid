package info.proteo.cupcakelims.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectMembershipMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), CupcakeDatabase::class.java)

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
