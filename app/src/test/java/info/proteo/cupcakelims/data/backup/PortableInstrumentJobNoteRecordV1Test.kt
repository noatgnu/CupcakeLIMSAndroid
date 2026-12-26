package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.job.data.JobNoteEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PortableInstrumentJobNoteRecordV1Test {
    private val jobClientId = "10000000-0000-4000-8000-000000000010"

    @Test
    fun pendingAudioNoteRoundTripsWithRoleAuthorAndAttachment() {
        val entity = JobNoteEntity(
            clientId = "10000000-0000-4000-8000-000000000011",
            jobClientId = jobClientId,
            annotationType = "audio",
            role = "staff",
            order = 2,
            authorUsername = "testuser",
            transcription = "WEBVTT",
            transcriptionLanguage = "fr",
            transcribed = true,
            pendingFileName = "note.M4A",
            createdAt = 1_798_192_800_000
        )
        val record = PortableInstrumentJobNoteRecordV1.from(entity)
        assertEquals(record, PortableInstrumentJobNoteRecordV1.decode(Json.encodeToString(record)))
        assertEquals(jobClientId, record.instrumentJobId)
        assertEquals(
            PortableAnnotationRecordV1.Attachment(entity.clientId, PortableAnnotationRecordV1.Attachment.Origin.PendingLocal, "m4a"),
            record.attachment
        )
        assertEquals("testuser", record.createdByUsername)
        assertThrows(IllegalArgumentException::class.java) { record.validateAttachmentCoverage(emptySet(), emptySet()) }
        record.validateAttachmentCoverage(setOf(entity.clientId), emptySet())

        val restored = record.toEntity(jobClientId, "restored.m4a")
        assertEquals(entity.copy(pendingFileName = "restored.m4a"), restored)
    }

    @Test
    fun syncedMediaNoteReferencesTheServerAndTextNoteHasNoAttachment() {
        val image = JobNoteEntity(
            clientId = "10000000-0000-4000-8000-000000000012",
            serverId = 82,
            annotationServerId = 902,
            jobClientId = jobClientId,
            annotationType = "image",
            canEdit = false,
            canDelete = false,
            createdAt = 1
        )
        val record = PortableInstrumentJobNoteRecordV1.from(image)
        assertEquals(PortableAnnotationRecordV1.Attachment.Origin.Server, record.attachment?.origin)
        assertEquals("902", record.sourceAnnotationServerId)
        record.validateAttachmentCoverage(emptySet(), setOf(image.clientId))
        assertEquals(image, record.toEntity(jobClientId, null))

        val text = JobNoteEntity(clientId = "10000000-0000-4000-8000-000000000013", jobClientId = jobClientId, annotationText = "Rack B", role = "", createdAt = 1)
        assertNull(PortableInstrumentJobNoteRecordV1.from(text).attachment)
    }

    @Test
    fun readsAnAppleNoteWithoutOptionalFieldsAndRejectsAnUnknownRole() {
        val apple = """{"id":"10000000-0000-4000-8000-000000000014","instrumentJobId":"$jobClientId","annotationType":"text","text":"Hi","role":"user","order":0,"scratched":false,"createdAtUnixMs":5,"createdByUsername":"requester"}"""
        val entity = PortableInstrumentJobNoteRecordV1.decode(apple).toEntity(jobClientId, null)
        assertEquals("requester", entity.authorUsername)
        assertEquals(true, entity.canEdit)
        assertEquals(false, entity.transcribed)
        assertThrows(IllegalArgumentException::class.java) {
            PortableInstrumentJobNoteRecordV1.decode(apple.replace("\"role\":\"user\"", "\"role\":\"admin\""))
        }
    }
}
