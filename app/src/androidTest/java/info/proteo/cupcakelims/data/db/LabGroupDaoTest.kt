package info.proteo.cupcakelims.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LabGroupDaoTest {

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

    private fun labGroup(serverId: Long, name: String) = LabGroupEntity(serverId = serverId, name = name)

    @Test
    fun upsertInsertsNewRowByServerId() = runTest {
        db.labGroupDao().upsert(labGroup(1L, "Group A"))

        assertEquals("Group A", db.labGroupDao().getByServerId(1L)?.name)
    }

    @Test
    fun upsertReplacesExistingRowWithSameServerId() = runTest {
        db.labGroupDao().upsert(labGroup(1L, "Original"))
        db.labGroupDao().upsert(labGroup(1L, "Updated"))

        assertEquals("Updated", db.labGroupDao().getByServerId(1L)?.name)
        db.labGroupDao().observeAll().test {
            assertEquals(1, awaitItem().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeAllEmitsOnWrite() = runTest {
        db.labGroupDao().observeAll().test {
            assertEquals(emptyList<LabGroupEntity>(), awaitItem())

            db.labGroupDao().upsert(labGroup(2L, "Group B"))

            val afterInsert = awaitItem()
            assertEquals(1, afterInsert.size)
            assertEquals("Group B", afterInsert[0].name)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun allServerIdsReturnsEveryStoredId() = runTest {
        db.labGroupDao().upsert(labGroup(3L, "Group C"))
        db.labGroupDao().upsert(labGroup(4L, "Group D"))

        assertEquals(setOf(3L, 4L), db.labGroupDao().allServerIds().toSet())
    }

    @Test
    fun deleteByServerIdsRemovesRow() = runTest {
        db.labGroupDao().upsert(labGroup(5L, "To Delete"))

        db.labGroupDao().deleteByServerIds(listOf(5L))

        assertNull(db.labGroupDao().getByServerId(5L))
    }
}
