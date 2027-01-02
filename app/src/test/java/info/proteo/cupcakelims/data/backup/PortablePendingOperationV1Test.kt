package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import kotlin.io.encoding.Base64
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PortablePendingOperationV1Test {
    @Test
    fun retainsServerTargetsAndSequenceWithoutLosingIntegerPrecision() {
        val entry = OutboxEntity(
            id = "00000000-0000-0000-0000-000000000001",
            operationType = OutboxOperationType.UPDATE_STORAGE_LOCATION_ACCESS.wireValue,
            relatedClientId = Long.MAX_VALUE.toString(),
            createdAt = 1,
            sequence = Long.MAX_VALUE
        )
        val record = PortablePendingOperationV1.from(entry)
        assertEquals(PortablePendingOperationV1.TargetKind.Server, record.targetKind)
        assertEquals("9223372036854775807", record.relatedId)
        assertEquals("9223372036854775807", record.sequence)
        assertEquals(record, PortablePendingOperationV1.decode(Json.encodeToString(record)))
    }

    @Test
    fun readsAnAppleDeleteAsPausedAndRejectsAnActiveDispatch() {
        val apple = """{"id":"00000000-0000-0000-0000-000000000001","sourcePlatform":"apple","operation":"deleteStoredReagent","targetKind":"local","relatedId":"00000000-0000-0000-0000-000000000002","payloadBase64":"eyJzZXJ2ZXJJRCI6NDJ9","sourceState":"failed","dispatch":"paused","retryCount":2,"createdAtUnixMs":10,"sequence":"7"}"""
        val record = PortablePendingOperationV1.decode(apple)
        assertEquals(PortablePendingOperationV1.Dispatch.Paused, record.dispatch)
        assertEquals("{\"serverID\":42}", Base64.decode(checkNotNull(record.payloadBase64)).decodeToString())
        assertThrows(SerializationException::class.java) {
            PortablePendingOperationV1.decode(apple.replace("\"paused\"", "\"pending\""))
        }
    }

    @Test
    fun readsAWindowsUploadWithTheAppleAttachmentRule() {
        val windows = """{"id":"00000000-0000-0000-0000-000000000005","sourcePlatform":"windows","operation":"createStepAudioAnnotation","targetKind":"local","relatedId":"00000000-0000-0000-0000-000000000006","sourceState":"pending","dispatch":"paused","retryCount":0,"createdAtUnixMs":10,"sequence":"1"}"""
        val record = PortablePendingOperationV1.decode(windows)
        assertEquals(NotebookBackupPayload.Platform.Windows, record.sourcePlatform)
        record.requireAttachments(setOf("00000000-0000-0000-0000-000000000006"))
        assertThrows(IllegalArgumentException::class.java) { record.requireAttachments(emptySet()) }
    }

    @Test
    fun exportsARejectedEntryAsFailed() {
        val entry = OutboxEntity(
            id = "00000000-0000-0000-0000-000000000003",
            operationType = OutboxOperationType.CREATE_SESSION.wireValue,
            relatedClientId = "00000000-0000-0000-0000-000000000004",
            status = "rejected",
            createdAt = 1,
            sequence = 1
        )
        assertEquals(PortablePendingOperationV1.SourceState.Failed, PortablePendingOperationV1.from(entry).sourceState)
    }
}
