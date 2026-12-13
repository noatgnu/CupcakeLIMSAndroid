package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PortableAnnotationRecordV1Test {
    @Test
    fun localPhotoRequiresBytesAndKeepsTheNotebookLinks() {
        val record = PortableAnnotationRecordV1.from(
            StepAnnotationEntity(
                clientId = id, sessionClientId = session, stepClientId = step, annotationText = "Photo",
                annotationType = "image", pendingFileName = "$id.JPG", scratched = true, createdAt = 1_234
            )
        )
        assertEquals(session, record.sessionId)
        assertEquals(step, record.stepId)
        assertEquals(true, record.scratched)
        assertEquals("jpg", record.attachment?.fileExtension)
        assertEquals(id, record.attachment?.id)
        record.validateAttachmentCoverage(setOf(id), emptySet())
        assertThrows(IllegalArgumentException::class.java) {
            record.validateAttachmentCoverage(emptySet(), setOf(id))
        }
        val encoded = Json.encodeToString(record)
        assertFalse(encoded.contains("$id.JPG"))
        assertEquals(record, PortableAnnotationRecordV1.decode(encoded))
    }

    @Test
    fun syncedAttachmentCanBeExcludedWithoutSavingItsUrl() {
        val record = PortableAnnotationRecordV1.from(
            StepAnnotationEntity(
                clientId = id, serverId = 7, sessionClientId = session, stepClientId = step,
                annotationText = "", annotationType = "audio", fileUrl = "https://example.org/media/sample",
                transcription = "Transcribed audio", createdAt = 1_234
            )
        )
        record.validateAttachmentCoverage(emptySet(), setOf(id))
        assertThrows(IllegalArgumentException::class.java) {
            record.validateAttachmentCoverage(setOf(id), setOf(id))
        }
        assertFalse(Json.encodeToString(record).contains("example.org"))
        assertEquals("Transcribed audio", record.transcription)
    }

    @Test
    fun readsSessionAnnotationWithOptionalAppleFields() {
        val fixture = """{"id":"$id","sessionId":"$session","annotationType":"text","text":"Note","order":2,"scratched":false,"createdAtUnixMs":1234,"language":"en","translation":"Translated note"}"""
        val record = PortableAnnotationRecordV1.decode(fixture)
        assertNull(record.stepId)
        assertNull(record.attachment)
        assertEquals("en", record.language)
        assertEquals("Translated note", record.translation)
        assertThrows(IllegalArgumentException::class.java) {
            PortableAnnotationRecordV1.decode(fixture.replace("\"text\",\"text\"", "\"image\",\"text\""))
        }
    }

    private companion object {
        const val id = "00000000-0000-0000-0000-000000000001"
        const val session = "00000000-0000-0000-0000-000000000002"
        const val step = "00000000-0000-0000-0000-000000000003"
    }
}
