package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.job.data.JobEntity
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class PortableInstrumentJobRecordsV1Test {

    @Test
    fun instrumentBookingAndJobRoundTrip() {
        val instrument = PortableInstrumentRecordV1.from(
            InstrumentEntity(
                serverId = 50L,
                name = "Orbitrap Mass Spec",
                description = "High-res MS",
                enabled = true,
                acceptsBookings = true,
                allowOverlappingBookings = false,
                maintenanceOverdue = false,
                ownerUsername = "lead",
                metadataTableId = 77L
            )
        )
        val expectedId = UUID.nameUUIDFromBytes("cupcake:portable:v1:instrument:50".encodeToByteArray()).toString()
        assertEquals(expectedId, instrument.id)
        assertEquals(instrument, PortableInstrumentRecordV1.decode(Json.encodeToString(instrument)))

        val usage = PortableInstrumentUsageRecordV1.from(
            BookingEntity(
                clientId = UUID.randomUUID().toString(),
                serverId = 51L,
                instrumentServerId = 50L,
                timeStarted = 1_733_678_400_000L,
                timeEnded = 1_733_685_600_000L,
                description = "Sample batch A",
                maintenance = false,
                approved = true,
                createdAt = 1_733_678_000_000L
            ),
            resolvedInstrumentId = instrument.id
        )
        assertEquals(usage, PortableInstrumentUsageRecordV1.decode(Json.encodeToString(usage)))

        val projectId = UUID.randomUUID().toString()
        val groupId = PortableLabGroupRecordV1.localId(10L)
        val job = PortableInstrumentJobRecordV1.from(
            JobEntity(
                clientId = UUID.randomUUID().toString(),
                serverId = 60L,
                jobName = "Phospho Run 1",
                jobType = "analysis",
                status = "submitted",
                submittedAt = "2026-12-13T10:00:00Z",
                funder = "MRC",
                costCenter = "CC-100",
                labGroupId = 10L,
                labGroupName = "MS Facility",
                staffUsernames = listOf("alice", "bob"),
                metadataTableId = 78L,
                metadataTableName = "Run 1 SDRF",
                canEditStaffOnlyColumns = true,
                isLocallyAuthored = false,
                createdAt = 1_733_678_400_000L,
                updatedAt = 1_733_678_900_000L,
                projectId = 7L
            ),
            resolvedProjectId = projectId,
            resolvedLabGroupId = groupId
        )
        val decodedJob = PortableInstrumentJobRecordV1.decode(Json.encodeToString(job))
        assertEquals(job, decodedJob)
        assertEquals(projectId, decodedJob.projectId)
        assertEquals("7", decodedJob.projectServerId)
    }

    @Test
    fun decodesAppleMaintenanceLogAndJobAnnotationRecords() {
        val logJson = """{"id":"${UUID.randomUUID()}","sourceServerId":"52","instrumentId":"${PortableInstrumentRecordV1.localId(50L)}","instrumentServerId":"50","instrumentName":"LC-MS","maintenanceType":"calibration","status":"completed","isTemplate":false}"""
        val log = PortableMaintenanceLogRecordV1.decode(logJson)
        assertEquals("calibration", log.maintenanceType)

        val annJson = """{"id":"${UUID.randomUUID()}","sourceServerId":"61","instrumentJobId":"${UUID.randomUUID()}","text":"QC passed","type":"text","role":"staff","order":0}"""
        val ann = PortableInstrumentJobAnnotationRecordV1.decode(annJson)
        assertEquals("QC passed", ann.text)
    }
}
