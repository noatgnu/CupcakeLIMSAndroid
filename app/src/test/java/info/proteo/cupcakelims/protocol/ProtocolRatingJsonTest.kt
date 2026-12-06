package info.proteo.cupcakelims.protocol

import info.proteo.cupcakelims.protocol.data.ProtocolRatingDto
import info.proteo.cupcakelims.protocol.data.RateProtocolRequest
import info.proteo.cupcakelims.protocol.data.RateProtocolResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolRatingJsonTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun `decodes a real rating row from my_ratings`() {
        val payload = """
            {"id":3,"protocol":274,"user":1,"user_username":"testuser",
             "user_display_name":"testuser","complexity_rating":7,"duration_rating":3,
             "created_at":"2026-07-12T18:12:51.922868Z","updated_at":"2026-08-03T14:34:08.364100Z",
             "remote_id":null,"remote_host":null}
        """.trimIndent()

        val dto = json.decodeFromString<ProtocolRatingDto>(payload)

        assertEquals(3L, dto.id)
        assertEquals(274L, dto.protocol)
        assertEquals(1L, dto.user)
        assertEquals(7, dto.complexityRating)
        assertEquals(3, dto.durationRating)
    }

    @Test
    fun `the rate request uses protocol_id, not protocol`() {
        val body = json.encodeToString(
            RateProtocolRequest(protocolId = 322, complexityRating = 6, durationRating = 2)
        )

        assertTrue(body.contains("\"protocol_id\":322"))
        assertTrue(body.contains("\"complexity_rating\":6"))
        assertTrue(body.contains("\"duration_rating\":2"))
    }

    @Test
    fun `a zero rating still goes on the wire`() {
        val body = json.encodeToString(
            RateProtocolRequest(protocolId = 1, complexityRating = 0, durationRating = 0)
        )

        assertTrue(body.contains("\"complexity_rating\":0"))
        assertTrue(body.contains("\"duration_rating\":0"))
    }

    @Test
    fun `rate_protocol wraps the rating under a rating key`() {
        val created = """
            {"message":"Rating created","rating":{"id":4,"protocol":322,"user":1,
             "complexity_rating":4,"duration_rating":9}}
        """.trimIndent()
        val updated = """
            {"message":"Rating updated","rating":{"id":4,"protocol":322,"user":1,
             "complexity_rating":6,"duration_rating":2}}
        """.trimIndent()

        assertEquals(4, json.decodeFromString<RateProtocolResponse>(created).rating.complexityRating)
        assertEquals("Rating updated", json.decodeFromString<RateProtocolResponse>(updated).message)
        assertEquals(4L, json.decodeFromString<RateProtocolResponse>(updated).rating.id)
    }
}
