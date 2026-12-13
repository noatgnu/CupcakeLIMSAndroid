package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.ProtocolWithSectionsAndSteps
import info.proteo.cupcakelims.protocol.data.SectionWithSteps
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PortableProtocolRecordV1Test {
    @Test
    fun exportsOrderedSectionsAndStepsWithExactDescriptionsAndDurations() {
        val protocol = ProtocolEntity(protocolId, Long.MAX_VALUE, "Example", enabled = true, createdAt = 0, updatedAt = 1)
        val preparation = ProtocolSectionEntity(sectionId, protocolClientId = protocolId, order = 0)
        val final = ProtocolSectionEntity("00000000-0000-0000-0000-000000000005", protocolClientId = protocolId, order = 1)
        val steps = listOf(
            ProtocolStepEntity(secondStepId, sectionClientId = sectionId, stepDescription = "Finish", order = 2),
            ProtocolStepEntity(firstStepId, 20, sectionId, "<p>Prepare %5.quantity%</p>", 1, 90)
        )
        val graph = ProtocolWithSectionsAndSteps(protocol, listOf(SectionWithSteps(final, emptyList()), SectionWithSteps(preparation, steps)))

        val record = PortableProtocolRecordV1.from(graph)
        assertEquals(listOf(0, 1), record.sections.map { it.order })
        assertEquals(listOf(1, 2), record.sections.first().steps.map { it.order })
        assertEquals("<p>Prepare %5.quantity%</p>", record.sections.first().steps.first().description)
        assertEquals(90, record.sections.first().steps.first().durationSeconds)
        assertEquals("20", record.sections.first().steps.first().sourceServerId)
        assertEquals("9223372036854775807", record.source.serverId)
        assertEquals(record, PortableProtocolRecordV1.decode(Json.encodeToString(record)))

        val detachedStep = steps.first().copy(sectionClientId = final.clientId)
        val invalidGraph = graph.copy(sections = listOf(SectionWithSteps(preparation, listOf(detachedStep))))
        assertThrows(IllegalArgumentException::class.java) { PortableProtocolRecordV1.from(invalidGraph) }
    }

    @Test
    fun readsOptionalSourceFieldsAndRejectsDuplicateStepIds() {
        val fixture = """{"id":"$protocolId","title":"Example","enabled":true,"isLocallyAuthored":false,"createdAtUnixMs":0,"updatedAtUnixMs":1,"source":{},"sections":[{"id":"$sectionId","order":0,"steps":[{"id":"$firstStepId","description":"Prepare","order":0},{"id":"$secondStepId","description":"Finish","order":0,"durationSeconds":0}]}]}"""
        val record = PortableProtocolRecordV1.decode(fixture)
        assertNull(record.source.editorServerIds)
        assertEquals(listOf(null, 0), record.sections.first().steps.map { it.durationSeconds })

        val duplicate = fixture.replace(secondStepId, firstStepId)
        assertThrows(IllegalArgumentException::class.java) { PortableProtocolRecordV1.decode(duplicate) }
    }

    private companion object {
        const val protocolId = "00000000-0000-0000-0000-000000000001"
        const val sectionId = "00000000-0000-0000-0000-000000000002"
        const val firstStepId = "00000000-0000-0000-0000-000000000003"
        const val secondStepId = "00000000-0000-0000-0000-000000000004"
    }
}
