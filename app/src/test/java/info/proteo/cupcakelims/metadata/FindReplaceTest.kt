package info.proteo.cupcakelims.metadata

import info.proteo.cupcakelims.metadata.data.ReplaceColumnValueRequest
import info.proteo.cupcakelims.metadata.data.ReplaceColumnValueResponse
import info.proteo.cupcakelims.metadata.data.canApplyReplacement
import info.proteo.cupcakelims.metadata.data.replaceValueSummary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FindReplaceTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun `the request serialises the snake case keys the action reads`() {
        val body = json.encodeToString(
            ReplaceColumnValueRequest(oldValue = "HeLa", newValue = "HEK293", updatePools = true)
        )

        assertTrue(body.contains("\"old_value\":\"HeLa\""))
        assertTrue(body.contains("\"new_value\":\"HEK293\""))
        assertTrue(body.contains("\"update_pools\":true"))
    }

    @Test
    fun `decodes the real replace_value response`() {
        val payload = """
            {"message":"Value replacement completed","old_value":"HeLa","new_value":"HEK293",
             "default_value_updated":true,"modifiers_merged":2,"modifiers_deleted":1,
             "samples_reverted_to_default":3,"pool_columns_updated":4}
        """.trimIndent()

        val response = json.decodeFromString<ReplaceColumnValueResponse>(payload)

        assertTrue(response.defaultValueUpdated)
        assertEquals(2, response.modifiersMerged)
        assertEquals(1, response.modifiersDeleted)
        assertEquals(3, response.samplesRevertedToDefault)
        assertEquals(4, response.poolColumnsUpdated)
    }

    @Test
    fun `a summary lists every part that changed`() {
        val summary = replaceValueSummary(
            ReplaceColumnValueResponse(
                defaultValueUpdated = true,
                modifiersMerged = 2,
                modifiersDeleted = 1,
                samplesRevertedToDefault = 3,
                poolColumnsUpdated = 4
            )
        )

        assertEquals(
            "default value updated, 2 override(s) merged, 3 sample(s) reverted to default, " +
                "4 pool column(s) updated.",
            summary
        )
    }

    @Test
    fun `a no-op replacement says nothing was found`() {
        assertEquals("No matching values were found.", replaceValueSummary(ReplaceColumnValueResponse()))
    }

    @Test
    fun `the reverted-samples count is reported off modifiers_deleted, matching iOS`() {
        val summary = replaceValueSummary(
            ReplaceColumnValueResponse(modifiersDeleted = 1, samplesRevertedToDefault = 7)
        )
        assertEquals("7 sample(s) reverted to default.", summary)

        val noDeletes = replaceValueSummary(
            ReplaceColumnValueResponse(modifiersDeleted = 0, samplesRevertedToDefault = 7)
        )
        assertEquals("No matching values were found.", noDeletes)
    }

    @Test
    fun `apply is gated on two different non-empty values`() {
        assertTrue(canApplyReplacement("a", "b"))
        assertFalse(canApplyReplacement("", "b"))
        assertFalse(canApplyReplacement("a", ""))
        assertFalse(canApplyReplacement("a", "a"))
    }
}
