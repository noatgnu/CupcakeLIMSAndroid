package info.proteo.cupcakelims.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import info.proteo.cupcakelims.job.data.JobEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JobDaoTest {

    private lateinit var db: CupcakeDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CupcakeDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun job(clientId: String, name: String, serverId: Long? = null) = JobEntity(
        clientId = clientId,
        serverId = serverId,
        jobName = name,
        jobType = "analysis",
        status = "draft",
        isLocallyAuthored = serverId == null,
        createdAt = System.currentTimeMillis(),
        updatedAt = System.currentTimeMillis()
    )

    @Test
    fun upsertInsertsNewRowByClientId() = runTest {
        db.jobDao().upsert(job("client-1", "Job A"))

        val stored = db.jobDao().getByClientId("client-1")
        assertEquals("Job A", stored?.jobName)
    }

    @Test
    fun upsertReplacesExistingRowWithSameClientId() = runTest {
        db.jobDao().upsert(job("client-1", "Original Name"))
        db.jobDao().upsert(job("client-1", "Updated Name"))

        val stored = db.jobDao().getByClientId("client-1")
        assertEquals("Updated Name", stored?.jobName)

        db.jobDao().observeAll().test {
            assertEquals(1, awaitItem().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeAllEmitsOnWrite() = runTest {
        db.jobDao().observeAll().test {
            assertEquals(emptyList<JobEntity>(), awaitItem())

            db.jobDao().upsert(job("client-2", "Job B"))

            val afterInsert = awaitItem()
            assertEquals(1, afterInsert.size)
            assertEquals("Job B", afterInsert[0].jobName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeByClientIdEmitsOnWrite() = runTest {
        db.jobDao().observeByClientId("client-3").test {
            assertNull(awaitItem())

            db.jobDao().upsert(job("client-3", "Job C"))

            assertEquals("Job C", awaitItem()?.jobName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun getByServerIdReturnsNullWhenNotSynced() = runTest {
        db.jobDao().upsert(job("client-4", "Local Only"))

        assertNull(db.jobDao().getByServerId(999L))
    }

    @Test
    fun getByServerIdFindsSyncedRow() = runTest {
        db.jobDao().upsert(job("client-4b", "Synced", serverId = 77L))

        assertEquals("Synced", db.jobDao().getByServerId(77L)?.jobName)
    }

    @Test
    fun allSyncedReturnsOnlyRowsWithServerId() = runTest {
        db.jobDao().upsert(job("client-5", "Local", serverId = null))
        db.jobDao().upsert(job("client-6", "Synced", serverId = 42L))

        val synced = db.jobDao().allSynced()
        assertEquals(1, synced.size)
        assertEquals("client-6", synced[0].clientId)
    }

    @Test
    fun deleteByClientIdsRemovesRow() = runTest {
        db.jobDao().upsert(job("client-7", "To Delete"))

        db.jobDao().deleteByClientIds(listOf("client-7"))

        assertNull(db.jobDao().getByClientId("client-7"))
    }

    @Test
    fun upsertPersistsStaffUsernamesList() = runTest {
        db.jobDao().upsert(job("client-8", "With Staff").copy(staffUsernames = listOf("alice", "bob")))

        val stored = db.jobDao().getByClientId("client-8")
        assertTrue(stored?.staffUsernames == listOf("alice", "bob"))
    }
}
