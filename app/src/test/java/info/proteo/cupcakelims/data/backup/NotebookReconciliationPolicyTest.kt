package info.proteo.cupcakelims.data.backup

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotebookReconciliationPolicyTest {

    @Test
    fun classifiesServerIdentityAccuratelyAcrossUrlVariantsAndAccounts() {
        assertEquals(
            ServerIdentityMatch.ExactMatch,
            NotebookReconciliation.classifyServerMatch(
                sourceBaseUrl = "https://LAB.example.org/api/v1/",
                sourceUsername = "Researcher",
                targetBaseUrl = "https://lab.example.org",
                targetUsername = "researcher"
            )
        )
        assertEquals(
            ServerIdentityMatch.SameServerDifferentAccount("alice", "bob"),
            NotebookReconciliation.classifyServerMatch(
                sourceBaseUrl = "https://lab.example.org",
                sourceUsername = "alice",
                targetBaseUrl = "https://lab.example.org/api/v1/",
                targetUsername = "bob"
            )
        )
        assertEquals(
            ServerIdentityMatch.StandaloneSource,
            NotebookReconciliation.classifyServerMatch(
                sourceBaseUrl = null,
                sourceUsername = null,
                targetBaseUrl = "https://lab.example.org",
                targetUsername = "alice"
            )
        )
        assertTrue(
            NotebookReconciliation.classifyServerMatch(
                sourceBaseUrl = "https://server-a.example.org",
                sourceUsername = "alice",
                targetBaseUrl = "https://server-b.example.org",
                targetUsername = "alice"
            ) is ServerIdentityMatch.DifferentServer
        )
    }

    @Test
    fun copiesOnlyNeverSyncedRecordsWhoseParentsCanBeLinked() {
        val existing = UUID.randomUUID().toString()
        val syncedSession = UUID.randomUUID().toString()
        val syncedChild = UUID.randomUUID().toString()
        val localProtocol = UUID.randomUUID().toString()
        val localStep = UUID.randomUUID().toString()
        val localSession = UUID.randomUUID().toString()
        val localChild = UUID.randomUUID().toString()
        val selection = NotebookReconciliation.selectRecordsToCopy(
            targetIds = setOf(existing),
            restored = listOf(
                NotebookReconciliation.RestoredRecord(existing, serverId = 3),
                NotebookReconciliation.RestoredRecord(syncedSession, serverId = 501),
                NotebookReconciliation.RestoredRecord(localProtocol, serverId = null, children = listOf(localStep)),
                NotebookReconciliation.RestoredRecord(localSession, serverId = null, parents = listOf(localProtocol)),
                NotebookReconciliation.RestoredRecord(syncedChild, serverId = null, parents = listOf(syncedSession, localStep)),
                NotebookReconciliation.RestoredRecord(localChild, serverId = null, parents = listOf(localSession, localStep))
            )
        )
        assertEquals(setOf(localProtocol, localSession, localChild), selection.toCopy)
        assertEquals(2, selection.skippedCount)

        val base = PortablePendingOperationV1(
            id = UUID.randomUUID().toString(),
            sourcePlatform = NotebookBackupPayload.Platform.Android,
            operation = "createSession",
            targetKind = PortablePendingOperationV1.TargetKind.Local,
            relatedId = syncedChild,
            payloadBase64 = null,
            sourceState = PortablePendingOperationV1.SourceState.Pending,
            dispatch = PortablePendingOperationV1.Dispatch.Paused,
            retryCount = 0,
            createdAtUnixMs = 1_700_000_000_000L,
            sequence = "1"
        )
        val match = ServerIdentityMatch.ExactMatch
        val blocked = NotebookReconciliation.classifyOperation(base, match, selection) { true }
        assertEquals(ReconciliationDisposition.BlockedUnlinkedRecord, blocked.disposition)
        val ready = NotebookReconciliation.classifyOperation(base.copy(relatedId = localChild), match, selection) { true }
        assertEquals(ReconciliationDisposition.Ready, ready.disposition)
        val untouched = NotebookReconciliation.classifyOperation(base.copy(relatedId = existing), match, selection) { true }
        assertEquals(ReconciliationDisposition.Ready, untouched.disposition)
    }

    @Test
    fun blocksServerBoundCrossPlatformAndMissingAttachmentOperations() {
        val deleteOp = PortablePendingOperationV1(
            id = UUID.randomUUID().toString(),
            sourcePlatform = NotebookBackupPayload.Platform.Android,
            operation = "deleteStoredReagent",
            targetKind = PortablePendingOperationV1.TargetKind.Local,
            relatedId = UUID.randomUUID().toString(),
            payloadBase64 = null,
            sourceState = PortablePendingOperationV1.SourceState.Pending,
            dispatch = PortablePendingOperationV1.Dispatch.Paused,
            retryCount = 0,
            createdAtUnixMs = 1_700_000_000_000L,
            sequence = "1"
        )
        val uploadOp = deleteOp.copy(id = UUID.randomUUID().toString(), operation = "createFileAnnotation")
        val createSessionOp = deleteOp.copy(id = UUID.randomUUID().toString(), operation = "createSession")
        val appleOp = createSessionOp.copy(
            id = UUID.randomUUID().toString(),
            sourcePlatform = NotebookBackupPayload.Platform.Apple
        )

        val diffMatch = ServerIdentityMatch.DifferentServer("https://a.example.org", "https://b.example.org")
        val deleteRow = NotebookReconciliation.classifyOperation(deleteOp, diffMatch) { true }
        assertEquals(ReconciliationDisposition.BlockedServerMismatch, deleteRow.disposition)
        assertFalse(deleteRow.isEligibleForReplay)

        val sessionOnDiff = NotebookReconciliation.classifyOperation(createSessionOp, diffMatch) { true }
        assertEquals(ReconciliationDisposition.Ready, sessionOnDiff.disposition)
        assertTrue(sessionOnDiff.isEligibleForReplay)

        val missingAttachmentRow = NotebookReconciliation.classifyOperation(uploadOp, ServerIdentityMatch.ExactMatch) { false }
        assertEquals(ReconciliationDisposition.BlockedMissingAttachment, missingAttachmentRow.disposition)
        assertFalse(missingAttachmentRow.isEligibleForReplay)

        val crossPlatformRow = NotebookReconciliation.classifyOperation(appleOp, ServerIdentityMatch.ExactMatch) { true }
        assertEquals(ReconciliationDisposition.UnsupportedCrossPlatform, crossPlatformRow.disposition)
        assertFalse(crossPlatformRow.isEligibleForReplay)
    }
}
