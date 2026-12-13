package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PortableProjectLabGroupTimeKeeperV1Test {

    @Test
    fun projectRoundTripsAndRejectsNonPositiveServerId() {
        val id = UUID.randomUUID().toString()
        val record = PortableProjectRecordV1.from(
            ProjectEntity(
                clientId = id,
                serverId = 42L,
                projectName = "Proteomics Study",
                projectDescription = "Benchmark cohort",
                createdAt = 1_733_678_400_000L
            )
        )
        val decoded = PortableProjectRecordV1.decode(Json.encodeToString(record))
        assertEquals(record, decoded)
        assertEquals("42", decoded.sourceServerId)

        assertThrows(IllegalArgumentException::class.java) {
            PortableProjectRecordV1.from(
                ProjectEntity(clientId = id, serverId = 0L, projectName = "Bad", createdAt = 1L)
            )
        }
    }

    @Test
    fun labGroupUsesDeterministicUuidV3AndResolvesParent() {
        val parentId = PortableLabGroupRecordV1.localId(10L)
        assertTrue(PortableRecordValuesV1.isLocalId(parentId))
        val expectedV3 = UUID.nameUUIDFromBytes("cupcake:portable:v1:lab-group:10".encodeToByteArray()).toString()
        assertEquals(expectedV3, parentId)

        val record = PortableLabGroupRecordV1.from(
            LabGroupEntity(
                serverId = 11L,
                name = "Mass Spec Core",
                description = "Core facility",
                parentGroupId = 10L,
                parentGroupName = "Proteomics",
                allowProcessJobs = true,
                memberCount = 6,
                isMember = true
            ),
            resolvedParentId = parentId
        )
        val decoded = PortableLabGroupRecordV1.decode(Json.encodeToString(record))
        assertEquals(record, decoded)
        assertEquals(parentId, decoded.parentGroupId)
        assertEquals("11", decoded.sourceServerId)
    }

    @Test
    fun timeKeeperRoundTripsAndRejectsNegativeDuration() {
        val sessionId = UUID.randomUUID().toString()
        val stepId = UUID.randomUUID().toString()
        val record = PortableTimeKeeperRecordV1.from(
            TimeKeeperEntity(
                clientId = UUID.randomUUID().toString(),
                serverId = 88L,
                sessionClientId = sessionId,
                stepClientId = stepId,
                started = true,
                startTime = "2026-12-13T12:00:00Z",
                currentDuration = 240,
                originalDuration = 300
            )
        )
        val decoded = PortableTimeKeeperRecordV1.decode(Json.encodeToString(record))
        assertEquals(record, decoded)
        assertEquals(sessionId, decoded.sessionId)
        assertEquals(stepId, decoded.stepId)

        assertThrows(IllegalArgumentException::class.java) {
            PortableTimeKeeperRecordV1.from(
                TimeKeeperEntity(
                    clientId = UUID.randomUUID().toString(),
                    sessionClientId = sessionId,
                    stepClientId = null,
                    currentDuration = -5,
                    originalDuration = 300
                )
            )
        }
    }
}
