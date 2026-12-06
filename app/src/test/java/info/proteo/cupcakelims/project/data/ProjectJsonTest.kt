package info.proteo.cupcakelims.project.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectJsonTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun `decodes a project captured verbatim from the real backend`() {
        val payload = """
            {"id":274,"project_name":"Edit Value Test Project 1785697850",
             "project_description":null,"owner":1,"owner_username":"testuser",
             "owner_display_name":"testuser","sessions":[],"session_count":0,
             "active_session_count":0,"remote_id":null,"remote_host":null,
             "remote_host_info":null,"is_vaulted":false,
             "created_at":"2026-08-02T19:10:50.945594Z","updated_at":"2026-08-02T19:10:50.945600Z"}
        """.trimIndent()

        val dto = json.decodeFromString<ProjectDto>(payload)

        assertEquals(274L, dto.id)
        assertEquals("Edit Value Test Project 1785697850", dto.projectName)
        assertNull(dto.projectDescription)
        assertEquals("testuser", dto.ownerUsername)
        assertEquals(0, dto.sessionCount)
    }

    @Test
    fun `created_at parses to epoch millis so list order reflects real creation time`() {
        val dto = json.decodeFromString<ProjectDto>(
            """{"id":1,"project_name":"p","created_at":"2026-08-02T19:10:50.945594Z"}"""
        )
        val millis = java.time.Instant.parse(dto.createdAt).toEpochMilli()
        assertEquals(1785697850945L, millis)
    }

    @Test
    fun `create request serialises to the snake_case keys the server expects`() {
        val encoded = json.encodeToString(CreateProjectRequest("My Project", "Some notes"))
        assertEquals("""{"project_name":"My Project","project_description":"Some notes"}""", encoded)
    }

    @Test
    fun `a null description is omitted rather than sent as the string null`() {
        val encoded = json.encodeToString(CreateProjectRequest("My Project", null))
        assertEquals("""{"project_name":"My Project"}""", encoded)
    }
}
