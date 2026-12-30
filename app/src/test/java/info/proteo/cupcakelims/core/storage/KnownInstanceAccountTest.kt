package info.proteo.cupcakelims.core.storage

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class KnownInstanceAccountTest {
    private val server = "https://lab.example.org/api/v1/"

    @Test
    fun theSelectedUnclaimedInstanceIsUsedForTheFirstSignIn() {
        val fresh = KnownInstance(id = "a", label = "Lab", baseUrl = server)

        val match = listOf(fresh).accountFor(server, 7, listOf("jane"), preferredId = "a")

        assertEquals("a", match?.id)
    }

    @Test
    fun aDifferentUserDoesNotGetTheSelectedInstance() {
        val jane = KnownInstance(id = "a", label = "Lab", baseUrl = server, lastUsername = "jane", userId = 7)

        assertNull(listOf(jane).accountFor(server, 8, listOf("john"), preferredId = "a"))
    }

    @Test
    fun aUserIsSentToTheirOwnInstanceOnTheSameServer() {
        val jane = KnownInstance(id = "a", label = "Lab", baseUrl = server, lastUsername = "jane", userId = 7)
        val john = KnownInstance(id = "b", label = "Lab", baseUrl = server, lastUsername = "john", userId = 8)

        val match = listOf(jane, john).accountFor(server, 8, listOf("john"), preferredId = "a")

        assertEquals("b", match?.id)
    }

    @Test
    fun aLegacyInstanceIsClaimedOnlyByItsLastUsername() {
        val legacy = KnownInstance(id = "a", label = "Lab", baseUrl = server, lastUsername = "Jane")

        assertEquals("a", listOf(legacy).accountFor(server, 7, listOf("jane"), preferredId = "a")?.id)
        assertNull(listOf(legacy).accountFor(server, 8, listOf("john"), preferredId = "a"))
    }

    @Test
    fun anOwnedInstanceIsNeverClaimedByUsernameAlone() {
        val jane = KnownInstance(id = "a", label = "Lab", baseUrl = server, lastUsername = "jane", userId = 7)

        assertFalse(jane.belongsTo(9, listOf("jane")))
    }

    @Test
    fun instancesSavedBeforeUserIdsStillDecode() {
        val raw = """[{"id":"a","label":"Lab","baseUrl":"$server","lastUsername":"jane"}]"""

        val decoded = Json.decodeFromString<List<KnownInstance>>(raw)

        assertNull(decoded.first().userId)
        assertEquals("jane", decoded.first().lastUsername)
    }
}
