package info.proteo.cupcakelims.protocol

import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.protocol.data.CreateReagentRequest
import info.proteo.cupcakelims.protocol.data.CreateStepReagentRequest
import info.proteo.cupcakelims.protocol.data.StepReagentDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepReagentJsonTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun `decodes the real step-reagents payload including its nested reagent`() {
        val payload = """
            {
              "id": 19, "step": 252,
              "reagent": {
                "id": 49, "name": "LB Broth Medium", "unit": "mL",
                "created_at": "2026-07-19T18:27:18.149340Z",
                "updated_at": "2026-07-19T18:27:18.149345Z"
              },
              "reagent_name": "LB Broth Medium", "reagent_unit": "mL",
              "quantity": 300.0, "scalable": false, "scalable_factor": 1.0,
              "scaled_quantity": 300.0, "remote_id": null
            }
        """.trimIndent()

        val dto = json.decodeFromString<StepReagentDto>(payload)

        assertEquals(19L, dto.id)
        assertEquals(252L, dto.step)
        assertEquals(49L, dto.reagent.id)
        assertEquals("LB Broth Medium", dto.reagent.name)
        assertEquals("mL", dto.reagent.unit)
        assertEquals(300.0, dto.quantity, 0.0001)
        assertEquals(1.0, dto.scalableFactor, 0.0001)
    }

    @Test
    fun `the create request serialises reagent_id and scalable_factor in snake case`() {
        val body = json.encodeToString(
            CreateStepReagentRequest(
                step = 252,
                reagentId = 49,
                quantity = 300.0,
                scalable = false,
                scalableFactor = 1.0
            )
        )

        assertTrue(body.contains("\"reagent_id\":49"))
        assertTrue(body.contains("\"scalable_factor\":1.0"))
        assertTrue(body.contains("\"step\":252"))
    }

    @Test
    fun `a reagent unit keeps the micro sign the server sends`() {
        val payload = """
            {"id":1,"step":2,"reagent":{"id":3,"name":"ATP (0.2M)","unit":"µL"},
             "quantity":5.0,"scalable":false,"scalable_factor":1.0}
        """.trimIndent()

        val dto = json.decodeFromString<StepReagentDto>(payload)

        assertEquals("µL", dto.reagent.unit)
        assertEquals(0xb5, dto.reagent.unit[0].code)
    }

    @Test
    fun `a create request carries the unit the server requires to be non-blank`() {
        val body = json.encodeToString(CreateReagentRequest(name = "LB Broth", unit = "mL"))
        assertTrue(body.contains("\"unit\":\"mL\""))
        assertTrue(body.contains("\"name\":\"LB Broth\""))
    }

    @Test
    fun `the new outbox operation round-trips its wire value`() {
        assertEquals("createStepReagent", OutboxOperationType.CREATE_STEP_REAGENT.wireValue)
        assertEquals(
            OutboxOperationType.CREATE_STEP_REAGENT,
            OutboxOperationType.fromWireValue("createStepReagent")
        )
    }
}
