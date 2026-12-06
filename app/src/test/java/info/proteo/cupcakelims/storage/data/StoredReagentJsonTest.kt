package info.proteo.cupcakelims.storage.data

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoredReagentJsonTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun `decodes molecular_weight sent as a decimal string`() {
        val payload = """
            {"id":2,"reagent":1,"reagent_name":"NaOH","reagent_unit":"g",
             "storage_object":null,"quantity":10.0,"current_quantity":10.0,
             "molecular_weight":"40.0000","notes":null,"barcode":null,
             "shareable":true,"expiration_date":null,"low_stock_threshold":null,
             "notify_on_low_stock":false}
        """.trimIndent()

        val dto = json.decodeFromString<StoredReagentDto>(payload)

        assertEquals(2L, dto.id)
        assertEquals("NaOH", dto.reagentName)
        assertEquals(40.0, dto.molecularWeight!!, 1e-9)
    }

    @Test
    fun `decodes molecular_weight sent as a bare number`() {
        val payload = """{"id":3,"molecular_weight":58.44}"""
        assertEquals(58.44, json.decodeFromString<StoredReagentDto>(payload).molecularWeight!!, 1e-9)
    }

    @Test
    fun `decodes a null molecular_weight`() {
        val payload = """{"id":4,"molecular_weight":null}"""
        assertNull(json.decodeFromString<StoredReagentDto>(payload).molecularWeight)
    }

    @Test
    fun `decodes an absent molecular_weight`() {
        assertNull(json.decodeFromString<StoredReagentDto>("""{"id":5}""").molecularWeight)
    }

    @Test(expected = SerializationException::class)
    fun `quoted numeric coercion does not extend to non numeric text`() {
        json.decodeFromString<StoredReagentDto>("""{"id":6,"molecular_weight":"not-a-number"}""")
    }
}
