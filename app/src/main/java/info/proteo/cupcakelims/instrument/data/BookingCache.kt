package info.proteo.cupcakelims.instrument.data

import info.proteo.cupcakelims.data.db.CupcakeDatabase

internal suspend fun cacheBookingWithInstrument(database: CupcakeDatabase, api: InstrumentApi, auth: String, usage: BookingDto) {
    val instrumentDao = database.instrumentDao()
    if (instrumentDao.getByServerId(usage.instrument) == null) {
        instrumentDao.upsert(instrumentEntityFrom(api.getInstrument(auth, usage.instrument)))
    }
    val bookingDao = database.bookingDao()
    bookingDao.upsert(bookingEntityFrom(usage, bookingDao.getByServerId(usage.id)?.clientId))
}
