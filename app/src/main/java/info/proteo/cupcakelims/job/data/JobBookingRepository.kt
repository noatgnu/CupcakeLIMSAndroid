package info.proteo.cupcakelims.job.data

import androidx.room.withTransaction
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.SyncDependencyException
import info.proteo.cupcakelims.instrument.data.CreateBookingRequest
import info.proteo.cupcakelims.instrument.data.cacheBookingWithInstrument
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class JobBookingRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    fun observeBookings(instanceId: String?, jobClientId: String): Flow<List<JobBookingEntity>> =
        databaseProvider.databaseFor(instanceId).jobBookingDao().observeForJob(jobClientId)

    suspend fun refresh(instanceId: String?, jobClientId: String): Result<Unit> = safeApiCall {
        val database = databaseProvider.databaseFor(instanceId)
        val jobServerId = database.jobDao().getByClientId(jobClientId)?.serverId ?: return@safeApiCall
        val baseUrl = resolveBaseUrl(instanceId) ?: return@safeApiCall
        val auth = authHeader(instanceId) ?: return@safeApiCall
        val api = apiClientProvider.jobApi(baseUrl)
        val annotations = mutableListOf<JobNoteDto>()
        var page = api.listJobNotes(auth, jobServerId)
        annotations += page.results
        while (true) {
            val next = page.next ?: break
            page = api.listJobNotesPage(next, auth)
            annotations += page.results
        }
        val bookings = annotations.filter { it.annotationType == BOOKING }
        val dao = database.jobBookingDao()
        database.withTransaction {
            val existing = dao.forJob(jobClientId)
            val byServerId = existing.associateBy { it.serverId }
            val fetched = bookings.map { it.id }.toSet()
            val removed = existing.filter { it.serverId !in fetched }.map { it.clientId }
            if (removed.isNotEmpty()) dao.deleteByClientIds(removed)
            for (dto in bookings) {
                val current = byServerId[dto.id]
                dao.upsert(
                    JobBookingEntity(
                        clientId = current?.clientId ?: UUID.randomUUID().toString(),
                        serverId = dto.id,
                        jobClientId = jobClientId,
                        annotationText = dto.annotationText.orEmpty(),
                        order = dto.order,
                        instrumentUsageServerId = current?.instrumentUsageServerId
                    )
                )
            }
        }
        linkBookings(instanceId, jobClientId, baseUrl, auth)
    }

    internal suspend fun linkBookings(instanceId: String?, jobClientId: String, baseUrl: String, auth: String) {
        val database = databaseProvider.databaseFor(instanceId)
        val dao = database.jobBookingDao()
        val jobApi = apiClientProvider.jobApi(baseUrl)
        val instrumentApi = apiClientProvider.instrumentApi(baseUrl)
        for (booking in dao.forJob(jobClientId).filter { it.instrumentUsageServerId == null }) {
            try {
                val link = jobApi.listInstrumentUsageJobAnnotations(auth, booking.serverId).results.firstOrNull() ?: continue
                val usage = instrumentApi.getBooking(auth, link.instrumentUsage)
                cacheBookingWithInstrument(database, instrumentApi, auth, usage)
                dao.getByServerId(booking.serverId)?.let { dao.upsert(it.copy(instrumentUsageServerId = usage.id)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                return
            } catch (e: Exception) {
                continue
            }
        }
    }

    suspend fun book(
        instanceId: String?,
        jobClientId: String,
        instrumentServerId: Long,
        instrumentName: String,
        timeStarted: String,
        timeEnded: String?,
        description: String
    ): Result<Unit> {
        val database = databaseProvider.databaseFor(instanceId)
        val job = database.jobDao().getByClientId(jobClientId)
        val jobServerId = job?.serverId
            ?: return Result.failure(IllegalStateException("Sync this job before booking an instrument"))
        val baseUrl = resolveBaseUrl(instanceId) ?: return Result.failure(SyncDependencyException("No server configured"))
        val auth = authHeader(instanceId) ?: return Result.failure(SyncDependencyException("Not signed in"))
        return safeApiCall {
            val jobApi = apiClientProvider.jobApi(baseUrl)
            val instrumentApi = apiClientProvider.instrumentApi(baseUrl)
            jobApi.updateInstrument(auth, jobServerId, UpdateJobInstrumentRequest(instrumentServerId))
            val usage = instrumentApi.createBooking(
                auth,
                CreateBookingRequest(
                    instrument = instrumentServerId,
                    timeStarted = timeStarted,
                    timeEnded = timeEnded,
                    description = description,
                    maintenance = false
                )
            )
            val annotation = jobApi.createJobNote(
                auth,
                CreateJobNoteRequest(jobServerId, JobNoteTextData(annotationType = BOOKING, annotation = "Instrument booking for $instrumentName"))
            )
            jobApi.linkInstrumentUsageJobAnnotation(
                auth,
                CreateInstrumentUsageJobAnnotationRequest(instrumentJobAnnotation = annotation.id, instrumentUsage = usage.id)
            )
            cacheBookingWithInstrument(database, instrumentApi, auth, usage)
            database.withTransaction {
                database.jobDao().getByClientId(jobClientId)?.let { database.jobDao().upsert(it.copy(instrumentServerId = instrumentServerId)) }
                database.jobBookingDao().upsert(
                    JobBookingEntity(
                        clientId = UUID.randomUUID().toString(),
                        serverId = annotation.id,
                        jobClientId = jobClientId,
                        annotationText = annotation.annotationText.orEmpty(),
                        order = annotation.order,
                        instrumentUsageServerId = usage.id
                    )
                )
            }
        }
    }

    private companion object {
        const val BOOKING = "booking"
    }
}
