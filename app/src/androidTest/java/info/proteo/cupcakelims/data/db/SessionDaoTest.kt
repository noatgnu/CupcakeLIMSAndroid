package info.proteo.cupcakelims.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import info.proteo.cupcakelims.session.data.SessionEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionDaoTest {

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

    private fun session(clientId: String, name: String, serverId: Long? = null) = SessionEntity(
        clientId = clientId,
        serverId = serverId,
        name = name,
        isLocallyAuthored = serverId == null,
        createdAt = System.currentTimeMillis()
    )

    @Test
    fun upsertInsertsNewRowByClientId() = runTest {
        db.sessionDao().upsert(session("client-1", "Session A"))

        val stored = db.sessionDao().getByClientId("client-1")
        assertEquals("Session A", stored?.name)
    }

    @Test
    fun upsertReplacesExistingRowWithSameClientId() = runTest {
        db.sessionDao().upsert(session("client-1", "Original"))
        db.sessionDao().upsert(session("client-1", "Updated"))

        assertEquals("Updated", db.sessionDao().getByClientId("client-1")?.name)
        db.sessionDao().observeAll().test {
            assertEquals(1, awaitItem().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeAllEmitsOnWrite() = runTest {
        db.sessionDao().observeAll().test {
            assertEquals(emptyList<SessionEntity>(), awaitItem())

            db.sessionDao().upsert(session("client-2", "Session B"))

            val afterInsert = awaitItem()
            assertEquals(1, afterInsert.size)
            assertEquals("Session B", afterInsert[0].name)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun getByServerIdFindsSyncedRow() = runTest {
        db.sessionDao().upsert(session("client-3", "Synced", serverId = 55L))

        assertEquals("Synced", db.sessionDao().getByServerId(55L)?.name)
    }

    @Test
    fun allSyncedReturnsOnlyRowsWithServerId() = runTest {
        db.sessionDao().upsert(session("client-4", "Local", serverId = null))
        db.sessionDao().upsert(session("client-5", "Synced", serverId = 99L))

        val synced = db.sessionDao().allSynced()
        assertEquals(1, synced.size)
        assertEquals("client-5", synced[0].clientId)
    }

    @Test
    fun deleteByClientIdsRemovesRow() = runTest {
        db.sessionDao().upsert(session("client-6", "To Delete"))

        db.sessionDao().deleteByClientIds(listOf("client-6"))

        assertNull(db.sessionDao().getByClientId("client-6"))
    }

    @Test
    fun upsertPersistsProtocolIdListsThroughTypeConverters() = runTest {
        db.sessionDao().upsert(
            session("client-7", "With Protocols").copy(
                protocolClientIds = listOf("proto-a", "proto-b"),
                protocolServerIds = listOf(1L, 2L)
            )
        )

        val stored = db.sessionDao().getByClientId("client-7")
        assertEquals(listOf("proto-a", "proto-b"), stored?.protocolClientIds)
        assertEquals(listOf(1L, 2L), stored?.protocolServerIds)
    }
}
