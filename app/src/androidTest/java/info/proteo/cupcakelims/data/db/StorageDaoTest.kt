package info.proteo.cupcakelims.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StorageDaoTest {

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

    private fun location(serverId: Long, name: String, parentId: Long? = null) =
        StorageLocationEntity(serverId = serverId, name = name, parentId = parentId)

    private fun storedReagent(clientId: String, locationServerId: Long, serverId: Long? = null) = StoredReagentEntity(
        clientId = clientId,
        serverId = serverId,
        storageLocationServerId = locationServerId,
        reagentName = "Reagent $clientId",
        reagentUnit = "mL",
        quantity = 10.0,
        createdAt = System.currentTimeMillis()
    )

    private fun reagentAction(clientId: String, storedReagentClientId: String) = ReagentActionEntity(
        clientId = clientId,
        storedReagentClientId = storedReagentClientId,
        actionType = "add",
        quantity = 1.0,
        createdAt = System.currentTimeMillis()
    )

    @Test
    fun storageLocationObserveChildrenFiltersByParentId() = runTest {
        db.storageLocationDao().upsert(location(1L, "Root A", parentId = null))
        db.storageLocationDao().upsert(location(2L, "Root B", parentId = null))
        db.storageLocationDao().upsert(location(3L, "Child of A", parentId = 1L))

        db.storageLocationDao().observeChildren(1L).test {
            val children = awaitItem()
            assertEquals(1, children.size)
            assertEquals("Child of A", children[0].name)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun storageLocationObserveChildrenWithNullParentReturnsOnlyRoots() = runTest {
        db.storageLocationDao().upsert(location(4L, "Root", parentId = null))
        db.storageLocationDao().upsert(location(5L, "Nested", parentId = 4L))

        db.storageLocationDao().observeChildren(null).test {
            val roots = awaitItem()
            assertEquals(1, roots.size)
            assertEquals("Root", roots[0].name)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun storageLocationDeleteByServerIdsRemovesRow() = runTest {
        db.storageLocationDao().upsert(location(6L, "To Delete"))

        db.storageLocationDao().deleteByServerIds(listOf(6L))

        assertNull(db.storageLocationDao().getByServerId(6L))
    }

    @Test
    fun storedReagentUpsertInsertsAndReplacesByClientId() = runTest {
        db.storageLocationDao().upsert(location(10L, "Shelf"))
        db.storedReagentDao().upsert(storedReagent("client-1", locationServerId = 10L))

        assertEquals("Reagent client-1", db.storedReagentDao().getByClientId("client-1")?.reagentName)
    }

    @Test
    fun storedReagentObserveForLocationEmitsOnlyMatchingRows() = runTest {
        db.storageLocationDao().upsert(location(11L, "Shelf A"))
        db.storageLocationDao().upsert(location(12L, "Shelf B"))
        db.storedReagentDao().upsert(storedReagent("client-a", locationServerId = 11L))
        db.storedReagentDao().upsert(storedReagent("client-b", locationServerId = 12L))

        db.storedReagentDao().observeForLocation(11L).test {
            val items = awaitItem()
            assertEquals(1, items.size)
            assertEquals("client-a", items[0].clientId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun deletingStorageLocationCascadesToItsStoredReagents() = runTest {
        db.storageLocationDao().upsert(location(13L, "Shelf"))
        db.storedReagentDao().upsert(storedReagent("client-c", locationServerId = 13L))

        db.storageLocationDao().deleteByServerIds(listOf(13L))

        assertNull(db.storedReagentDao().getByClientId("client-c"))
    }

    @Test
    fun allSyncedForLocationReturnsOnlyRowsWithServerId() = runTest {
        db.storageLocationDao().upsert(location(14L, "Shelf"))
        db.storedReagentDao().upsert(storedReagent("client-local", locationServerId = 14L, serverId = null))
        db.storedReagentDao().upsert(storedReagent("client-synced", locationServerId = 14L, serverId = 99L))

        val synced = db.storedReagentDao().allSyncedForLocation(14L)
        assertEquals(1, synced.size)
        assertEquals("client-synced", synced[0].clientId)
    }

    @Test
    fun reagentActionObserveForReagentEmitsOnWrite() = runTest {
        db.storageLocationDao().upsert(location(15L, "Shelf"))
        db.storedReagentDao().upsert(storedReagent("client-d", locationServerId = 15L))

        db.reagentActionDao().observeForReagent("client-d").test {
            assertEquals(emptyList<ReagentActionEntity>(), awaitItem())

            db.reagentActionDao().upsert(reagentAction("action-1", storedReagentClientId = "client-d"))

            assertEquals(1, awaitItem().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun deletingStoredReagentCascadesToItsActions() = runTest {
        db.storageLocationDao().upsert(location(16L, "Shelf"))
        db.storedReagentDao().upsert(storedReagent("client-e", locationServerId = 16L))
        db.reagentActionDao().upsert(reagentAction("action-2", storedReagentClientId = "client-e"))

        db.storedReagentDao().deleteByClientIds(listOf("client-e"))

        assertNull(db.reagentActionDao().getByClientId("action-2"))
    }
}
