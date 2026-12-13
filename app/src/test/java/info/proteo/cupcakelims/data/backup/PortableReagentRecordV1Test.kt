package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PortableReagentRecordV1Test {
    @Test
    fun exportsDenormalizedDefinitionsWithoutConflatingSourceIds() {
        val entity = StepReagentEntity(
            clientId = "00000000-0000-0000-0000-000000000001",
            serverId = 15,
            stepClientId = "00000000-0000-0000-0000-000000000002",
            reagentServerId = Long.MAX_VALUE,
            reagentName = "Buffer",
            reagentUnit = "µL",
            quantity = 5.25,
            scalable = true,
            scalableFactor = 1.5
        )
        val (reagent, link) = PortableStepReagentRecordV1.from(entity)
        assertEquals("465b10fd-2fd4-39b3-a609-121d1113f3f5", reagent.id)
        assertEquals(reagent.id, link.reagentId)
        assertEquals("15", link.sourceServerId)
        assertEquals("9223372036854775807", reagent.sourceServerId)
        assertEquals("µL", reagent.unit)
        assertEquals(1.5, link.scalableFactor, 0.0)
        assertNull(reagent.createdAtUnixMs)
        assertEquals(reagent, PortableReagentRecordV1.decode(Json.encodeToString(reagent)))
        assertEquals(link, PortableStepReagentRecordV1.decode(Json.encodeToString(link)))
        assertEquals(reagent.id, PortableStepReagentRecordV1.from(entity).reagent.id)

        val other = entity.copy(clientId = "00000000-0000-0000-0000-000000000003", reagentUnit = "mL")
        val otherReagent = PortableStepReagentRecordV1.from(other).reagent
        assertNotEquals(reagent.id, otherReagent.id)
        assertEquals("mL", otherReagent.unit)
        assertThrows(IllegalArgumentException::class.java) {
            PortableStepReagentRecordV1.from(entity.copy(quantity = Double.NaN))
        }
    }

    @Test
    fun readsARecordPairWithIndependentLinkAndDefinitionIds() {
        val reagent = PortableReagentRecordV1.decode(
            """{"id":"465b10fd-2fd4-39b3-a609-121d1113f3f5","sourceServerId":"9223372036854775807","name":"Buffer","unit":"µL"}"""
        )
        val line = """{"id":"00000000-0000-0000-0000-000000000001","sourceServerId":"15","stepId":"00000000-0000-0000-0000-000000000002","reagentId":"465b10fd-2fd4-39b3-a609-121d1113f3f5","quantity":5.25,"scalable":true,"scalableFactor":1.5}"""
        val link = PortableStepReagentRecordV1.decode(line)
        assertEquals(reagent.id, link.reagentId)
        assertEquals(5.25, link.quantity, 0.0)
        assertThrows(IllegalArgumentException::class.java) {
            PortableStepReagentRecordV1.decode(line.replace("\"15\"", "\"015\""))
        }
    }
}
