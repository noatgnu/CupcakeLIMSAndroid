package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.data.db.RecordAuthorEntity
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
    fun sessionAudioNoteKeepsItsTranscriptPendingFileAndNoStep() {
        val record = PortableAnnotationRecordV1.from(
            StepAnnotationEntity(
                clientId = id, sessionClientId = session, stepClientId = "", annotationText = "",
                annotationType = "audio", pendingFileName = "$id.m4a", transcription = "WEBVTT",
                transcriptionLanguage = "fr-FR", translation = "Keep the supernatant on ice.", createdAt = 1_234
            )
        )
        assertEquals(null, record.stepId)
        assertEquals(session, record.sessionId)
        assertEquals("audio", record.annotationType)
        assertEquals("WEBVTT", record.transcription)
        assertEquals("fr-FR", record.language)
        assertEquals("Keep the supernatant on ice.", record.translation)
        assertEquals("m4a", record.attachment?.fileExtension)
        assertEquals(record, PortableAnnotationRecordV1.decode(Json.encodeToString(record)))
    }

    @Test
    fun authorshipRoundTripsAndAnUnknownAuthorStaysOutOfTheRecord() {
        val entity = StepAnnotationEntity(
            clientId = id, serverId = 9, sessionClientId = session, stepClientId = step,
            annotationText = "Spun", annotationType = "text", createdAt = 1_234
        )
        val plain = PortableAnnotationRecordV1.from(entity)
        assertFalse(Json.encodeToString(plain).contains("createdBy"))
        assertEquals(plain, plain.withAuthor(null))

        val authored = plain.withAuthor(RecordAuthorEntity("step_annotation", 9, 4, "john.doe"))
        assertEquals("4", authored.createdByServerId)
        assertEquals("john.doe", authored.createdByUsername)
        assertEquals(authored, PortableAnnotationRecordV1.decode(Json.encodeToString(authored)))

        assertThrows(IllegalArgumentException::class.java) {
            PortableAnnotationRecordV1.decode(Json.encodeToString(authored.copy(createdByServerId = "0")))
        }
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
