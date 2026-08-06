package info.proteo.cupcakelims.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtocolDaoTest {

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

    private fun protocol(clientId: String, title: String, serverId: Long? = null) = ProtocolEntity(
        clientId = clientId,
        serverId = serverId,
        protocolTitle = title,
        protocolDescription = null,
        enabled = false,
        isLocallyAuthored = serverId == null,
        createdAt = System.currentTimeMillis(),
        updatedAt = System.currentTimeMillis()
    )

    @Test
    fun upsertInsertsNewRowByClientId() = runTest {
        db.protocolDao().upsert(protocol("client-1", "Protocol A"))

        val stored = db.protocolDao().getByClientId("client-1")
        assertEquals("Protocol A", stored?.protocolTitle)
    }

    @Test
    fun upsertReplacesExistingRowWithSameClientId() = runTest {
        db.protocolDao().upsert(protocol("client-1", "Original Title"))
        db.protocolDao().upsert(protocol("client-1", "Updated Title"))

        val stored = db.protocolDao().getByClientId("client-1")
        assertEquals("Updated Title", stored?.protocolTitle)

        db.protocolDao().observeAll().test {
            assertEquals(1, awaitItem().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeAllEmitsOnWrite() = runTest {
        db.protocolDao().observeAll().test {
            assertEquals(emptyList<ProtocolEntity>(), awaitItem())

            db.protocolDao().upsert(protocol("client-2", "Protocol B"))

            val afterInsert = awaitItem()
            assertEquals(1, afterInsert.size)
            assertEquals("Protocol B", afterInsert[0].protocolTitle)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeWithSectionsAndStepsEmitsNestedRelation() = runTest {
        db.protocolDao().upsert(protocol("client-3", "Protocol C"))
        db.protocolSectionDao().upsert(
            ProtocolSectionEntity(
                clientId = "section-1",
                protocolClientId = "client-3",
                sectionDescription = "Section One",
                order = 0
            )
        )
        db.protocolStepDao().upsert(
            ProtocolStepEntity(
                clientId = "step-1",
                sectionClientId = "section-1",
                stepDescription = "Step One",
                order = 0
            )
        )

        db.protocolDao().observeWithSectionsAndSteps("client-3").test {
            val item = awaitItem()
            assertEquals(1, item?.sections?.size)
            assertEquals(1, item?.sections?.get(0)?.steps?.size)
            assertEquals("Step One", item?.sections?.get(0)?.steps?.get(0)?.stepDescription)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun getByServerIdReturnsNullWhenNotSynced() = runTest {
        db.protocolDao().upsert(protocol("client-4", "Local Only"))

        assertNull(db.protocolDao().getByServerId(999L))
    }

    @Test
    fun getByServerIdFindsSyncedRow() = runTest {
        db.protocolDao().upsert(protocol("client-4b", "Synced", serverId = 77L))

        assertEquals("Synced", db.protocolDao().getByServerId(77L)?.protocolTitle)
    }

    @Test
    fun deleteByClientIdsRemovesRow() = runTest {
        db.protocolDao().upsert(protocol("client-5", "To Delete"))

        db.protocolDao().deleteByClientIds(listOf("client-5"))

        assertNull(db.protocolDao().getByClientId("client-5"))
    }
}
