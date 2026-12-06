package info.proteo.cupcakelims.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstrumentDaoTest {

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

    private fun instrument(serverId: Long, name: String) = InstrumentEntity(serverId = serverId, name = name)

    private fun booking(clientId: String, instrumentServerId: Long, serverId: Long? = null) = BookingEntity(
        clientId = clientId,
        serverId = serverId,
        instrumentServerId = instrumentServerId,
        timeStarted = 1000L,
        description = "Booking $clientId",
        createdAt = System.currentTimeMillis()
    )

    @Test
    fun upsertInsertsAndReplacesInstrumentByServerId() = runTest {
        db.instrumentDao().upsert(instrument(1L, "Original"))
        db.instrumentDao().upsert(instrument(1L, "Updated"))

        assertEquals("Updated", db.instrumentDao().getByServerId(1L)?.name)
    }

    @Test
    fun observeAllEmitsOnWrite() = runTest {
        db.instrumentDao().observeAll().test {
            assertEquals(emptyList<InstrumentEntity>(), awaitItem())

            db.instrumentDao().upsert(instrument(2L, "Centrifuge"))

            assertEquals(1, awaitItem().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun deleteByServerIdsRemovesInstrument() = runTest {
        db.instrumentDao().upsert(instrument(3L, "To Delete"))

        db.instrumentDao().deleteByServerIds(listOf(3L))

        assertNull(db.instrumentDao().getByServerId(3L))
    }

    @Test
    fun bookingUpsertInsertsAndReplacesByClientId() = runTest {
        db.instrumentDao().upsert(instrument(10L, "Instrument"))
        db.bookingDao().upsert(booking("client-1", instrumentServerId = 10L))

        val stored = db.bookingDao().getByClientId("client-1")
        assertEquals("Booking client-1", stored?.description)
    }

    @Test
    fun observeForInstrumentEmitsOnlyMatchingBookings() = runTest {
        db.instrumentDao().upsert(instrument(11L, "Instrument A"))
        db.instrumentDao().upsert(instrument(12L, "Instrument B"))
        db.bookingDao().upsert(booking("client-a", instrumentServerId = 11L))
        db.bookingDao().upsert(booking("client-b", instrumentServerId = 12L))

        db.bookingDao().observeForInstrument(11L).test {
            val items = awaitItem()
            assertEquals(1, items.size)
            assertEquals("client-a", items[0].clientId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun deletingInstrumentCascadesToItsBookings() = runTest {
        db.instrumentDao().upsert(instrument(13L, "Instrument"))
        db.bookingDao().upsert(booking("client-c", instrumentServerId = 13L))

        db.instrumentDao().deleteByServerIds(listOf(13L))

        assertNull(db.bookingDao().getByClientId("client-c"))
    }

    @Test
    fun allSyncedForInstrumentReturnsOnlyRowsWithServerId() = runTest {
        db.instrumentDao().upsert(instrument(14L, "Instrument"))
        db.bookingDao().upsert(booking("client-local", instrumentServerId = 14L, serverId = null))
        db.bookingDao().upsert(booking("client-synced", instrumentServerId = 14L, serverId = 99L))

        val synced = db.bookingDao().allSyncedForInstrument(14L)
        assertEquals(1, synced.size)
        assertEquals("client-synced", synced[0].clientId)
    }
}
