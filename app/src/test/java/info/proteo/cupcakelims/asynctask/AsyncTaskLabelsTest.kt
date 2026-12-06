package info.proteo.cupcakelims.asynctask

import info.proteo.cupcakelims.asynctask.data.AsyncTaskDto
import info.proteo.cupcakelims.asynctask.ui.applyAsyncTaskEvent
import info.proteo.cupcakelims.asynctask.ui.durationLabel
import info.proteo.cupcakelims.asynctask.ui.mergeAsyncTaskEvent
import info.proteo.cupcakelims.asynctask.ui.progressFraction
import info.proteo.cupcakelims.asynctask.ui.statusLabel
import info.proteo.cupcakelims.asynctask.ui.taskTypeLabel
import info.proteo.cupcakelims.core.network.AsyncTaskEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AsyncTaskLabelsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    private fun task(
        taskType: String = "EXPORT_SDRF",
        taskTypeDisplay: String? = null,
        status: String = "SUCCESS",
        statusDisplay: String? = null,
        progressPercentage: Double = 0.0,
        duration: Double? = null
    ) = AsyncTaskDto(
        id = "id",
        taskType = taskType,
        taskTypeDisplay = taskTypeDisplay,
        status = status,
        statusDisplay = statusDisplay,
        progressPercentage = progressPercentage,
        duration = duration
    )

    @Test
    fun `decodes the real list payload shape`() {
        val payload = """
            {
              "id": "6ec4d749-ed89-4921-bf61-47805b77a928",
              "task_type": "EXPORT_SDRF",
              "task_type_display": "Export SDRF File",
              "status": "SUCCESS",
              "status_display": "Success",
              "user": 1,
              "user_username": "testuser",
              "metadata_table": 654,
              "metadata_table_name": "Badge Count Table 1785695520",
              "progress_percentage": 100,
              "progress_description": "",
              "created_at": "2026-08-02T18:34:55.530647Z",
              "started_at": "2026-08-02T18:34:55.603317Z",
              "completed_at": "2026-08-02T18:34:55.656570Z",
              "duration": 0.053253,
              "error_message": ""
            }
        """.trimIndent()

        val dto = json.decodeFromString<AsyncTaskDto>(payload)

        assertEquals("EXPORT_SDRF", dto.taskType)
        assertEquals("Export SDRF File", dto.taskTypeDisplay)
        assertEquals(654L, dto.metadataTable)
        assertEquals(100.0, dto.progressPercentage, 0.0001)
        assertEquals(0.053253, dto.duration!!, 0.000001)
        assertTrue(dto.isTerminal)
    }

    @Test
    fun `progress_percentage decodes from an integer json number`() {
        val dto = json.decodeFromString<AsyncTaskDto>(
            """{"id":"a","task_type":"IMPORT_SDRF","status":"STARTED","progress_percentage":42}"""
        )
        assertEquals(42.0, dto.progressPercentage, 0.0001)
        assertFalse(dto.isTerminal)
    }

    @Test
    fun `prefers the server supplied display labels`() {
        val dto = task(taskTypeDisplay = "Export SDRF File", statusDisplay = "Success")
        assertEquals("Export SDRF File", taskTypeLabel(dto))
        assertEquals("Success", statusLabel(dto))
    }

    @Test
    fun `falls back to humanising the raw wire values`() {
        val dto = task(taskType = "EXPORT_MULTIPLE_SDRF", status = "CANCELLED")
        assertEquals("Export Multiple Sdrf", taskTypeLabel(dto))
        assertEquals("Cancelled", statusLabel(dto))
    }

    @Test
    fun `blank display labels fall back rather than rendering empty`() {
        val dto = task(taskType = "VALIDATE_TABLE", taskTypeDisplay = "  ", status = "QUEUED", statusDisplay = "")
        assertEquals("Validate Table", taskTypeLabel(dto))
        assertEquals("Queued", statusLabel(dto))
    }

    @Test
    fun `progress fraction is clamped to the zero to one range`() {
        assertEquals(0.42f, progressFraction(task(progressPercentage = 42.0)), 0.0001f)
        assertEquals(1f, progressFraction(task(progressPercentage = 140.0)), 0.0001f)
        assertEquals(0f, progressFraction(task(progressPercentage = -5.0)), 0.0001f)
    }

    @Test
    fun `duration label formats sub second minute and multi minute runs`() {
        assertNull(durationLabel(null))
        assertEquals("under 1s", durationLabel(0.053253))
        assertEquals("7s", durationLabel(7.4))
        assertEquals("2m 5s", durationLabel(125.0))
    }

    private fun event(
        taskId: String = "id",
        taskType: String? = null,
        status: String = "STARTED",
        progressPercentage: Double? = null,
        progressDescription: String? = null,
        errorMessage: String? = null
    ) = AsyncTaskEvent(
        taskId = taskId,
        taskType = taskType,
        status = status,
        progressPercentage = progressPercentage,
        progressDescription = progressDescription,
        errorMessage = errorMessage,
        downloadUrl = null
    )

    @Test
    fun `a live event advances status and progress`() {
        val existing = task(status = "QUEUED", statusDisplay = "Queued", progressPercentage = 0.0)
        val merged = mergeAsyncTaskEvent(
            existing,
            event(status = "STARTED", progressPercentage = 30.0, progressDescription = "Writing rows")
        )
        assertEquals("STARTED", merged.status)
        assertEquals(30.0, merged.progressPercentage, 0.0001)
        assertEquals("Writing rows", merged.progressDescription)
    }

    @Test
    fun `a status change drops the stale server display label`() {
        val existing = task(status = "QUEUED", statusDisplay = "Queued")
        val merged = mergeAsyncTaskEvent(existing, event(status = "SUCCESS"))
        assertNull(merged.statusDisplay)
        assertEquals("Success", statusLabel(merged))
    }

    @Test
    fun `an unchanged status keeps the server display label`() {
        val existing = task(status = "STARTED", statusDisplay = "Started")
        val merged = mergeAsyncTaskEvent(existing, event(status = "STARTED", progressPercentage = 55.0))
        assertEquals("Started", merged.statusDisplay)
    }

    @Test
    fun `fields absent from the event keep their previous values`() {
        val existing = task(status = "STARTED", progressPercentage = 60.0).copy(
            progressDescription = "Halfway",
            errorMessage = ""
        )
        val merged = mergeAsyncTaskEvent(existing, event(status = "STARTED"))
        assertEquals(60.0, merged.progressPercentage, 0.0001)
        assertEquals("Halfway", merged.progressDescription)
    }

    @Test
    fun `an event for an unknown task leaves the list untouched`() {
        val list = listOf(task().copy(id = "known"))
        val result = applyAsyncTaskEvent(list, event(taskId = "stranger", status = "SUCCESS"))
        assertSame(list, result)
    }

    @Test
    fun `an event only rewrites its own row`() {
        val list = listOf(
            task(status = "QUEUED").copy(id = "a"),
            task(status = "QUEUED").copy(id = "b")
        )
        val result = applyAsyncTaskEvent(list, event(taskId = "b", status = "FAILURE", errorMessage = "boom"))
        assertEquals("QUEUED", result[0].status)
        assertEquals("FAILURE", result[1].status)
        assertEquals("boom", result[1].errorMessage)
    }
}
