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
                sourceUsername = "Jane.Doe",
                targetBaseUrl = "https://lab.example.org",
                targetUsername = "jane.doe"
            )
        )
        assertEquals(
            ServerIdentityMatch.SameServerDifferentAccount("jane.doe", "john.doe"),
            NotebookReconciliation.classifyServerMatch(
                sourceBaseUrl = "https://lab.example.org",
                sourceUsername = "jane.doe",
                targetBaseUrl = "https://lab.example.org/api/v1/",
                targetUsername = "john.doe"
            )
        )
        assertEquals(
            ServerIdentityMatch.StandaloneSource,
            NotebookReconciliation.classifyServerMatch(
                sourceBaseUrl = null,
                sourceUsername = null,
                targetBaseUrl = "https://lab.example.org",
                targetUsername = "jane.doe"
            )
        )
        assertTrue(
            NotebookReconciliation.classifyServerMatch(
                sourceBaseUrl = "https://server-a.example.org",
                sourceUsername = "jane.doe",
                targetBaseUrl = "https://server-b.example.org",
                targetUsername = "jane.doe"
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
        assertEquals("Created on Apple. Review and re-apply manually or discard.", crossPlatformRow.reason)

        val windowsOp = appleOp.copy(id = UUID.randomUUID().toString(), sourcePlatform = NotebookBackupPayload.Platform.Windows)
        val windowsRow = NotebookReconciliation.classifyOperation(windowsOp, ServerIdentityMatch.ExactMatch) { true }
        assertEquals(ReconciliationDisposition.UnsupportedCrossPlatform, windowsRow.disposition)
        assertEquals("Created on Windows. Review and re-apply manually or discard.", windowsRow.reason)
    }

    @Test
    fun treatsAMissingAccountOnEitherSideAsADifferentAccount() {
        assertEquals(
            ServerIdentityMatch.SameServerDifferentAccount("", "jane.doe"),
            NotebookReconciliation.classifyServerMatch("https://lab.example.org", null, "https://lab.example.org", "jane.doe")
        )
        assertEquals(
            ServerIdentityMatch.SameServerDifferentAccount("jane.doe", ""),
            NotebookReconciliation.classifyServerMatch("https://lab.example.org", "jane.doe", "https://lab.example.org", null)
        )
    }

    @Test
    fun differentAccountChangesNeedApprovalAndOnlyApprovedOnesBecomeReady() {
        fun row(id: String, disposition: ReconciliationDisposition) =
            ReconciliationCandidateRow(id, "createSession", "session", "rel-$id", "pending", disposition, "Ready")
        val plan = ReconciliationPlanSummary(
            serverMatch = ServerIdentityMatch.SameServerDifferentAccount("jane.doe", "john.doe"),
            candidates = listOf(
                row("a", ReconciliationDisposition.Ready),
                row("b", ReconciliationDisposition.Ready),
                row("c", ReconciliationDisposition.BlockedMissingAttachment)
            ),
            newLocalRecordCount = 0
        )
        val gated = NotebookReconciliation.gatedForAccount(plan, emptySet())
        assertEquals(listOf("a", "b"), NotebookReconciliation.operationsNeedingAccountApproval(gated).map { it.id })
        assertTrue(gated.candidates.none { it.isEligibleForReplay })
        assertEquals(ReconciliationDisposition.BlockedMissingAttachment, gated.candidates[2].disposition)

        val approved = NotebookReconciliation.gatedForAccount(plan, setOf("b"))
        assertEquals(listOf("b"), approved.candidates.filter { it.isEligibleForReplay }.map { it.id })

        val sameAccount = plan.copy(serverMatch = ServerIdentityMatch.ExactMatch)
        assertEquals(sameAccount, NotebookReconciliation.gatedForAccount(sameAccount, emptySet()))
    }

    @Test
    fun aReplacementApprovalRequestCoversEarlierChangesAndNewOnes() {
        fun row(id: String, disposition: ReconciliationDisposition) =
            ReconciliationCandidateRow(id, "createSession", "local", "rel-$id", "pending", disposition, "")
        val approvedNoteOnly = ReconciliationPlanSummary(
            serverMatch = ServerIdentityMatch.SameServerDifferentAccount("jane.doe", "john.doe"),
            candidates = listOf(
                row("recreate", ReconciliationDisposition.BlockedAccountApproval),
                row("note", ReconciliationDisposition.Ready),
                row("missing", ReconciliationDisposition.BlockedMissingAttachment)
            ),
            newLocalRecordCount = 0
        )
        val coverage = NotebookReconciliation.approvalCoverage(approvedNoteOnly, listOf("note"))
        assertEquals(listOf("recreate"), coverage.uncovered.map { it.id })
        assertEquals(listOf("recreate", "note"), coverage.replacement.map { it.id })

        val pending = approvedNoteOnly.copy(
            candidates = approvedNoteOnly.candidates.map {
                if (it.id == "note") it.copy(disposition = ReconciliationDisposition.BlockedAccountApproval) else it
            }
        )
        assertEquals(listOf("recreate"), NotebookReconciliation.approvalCoverage(pending, listOf("note")).uncovered.map { it.id })
        assertEquals(emptyList<String>(), NotebookReconciliation.approvalCoverage(pending, listOf("note", "recreate")).uncovered.map { it.id })
    }

    @Test
    fun blocksChangesWhoseServerParentIsGoneHiddenOrReadOnly() {
        val parents = mapOf(
            "note" to listOf(NotebookReconciliation.ServerParent("session", 501, needsChange = true)),
            "session" to listOf(
                NotebookReconciliation.ServerParent("protocol", 77, needsChange = false),
                NotebookReconciliation.ServerParent("protocol", 78, needsChange = false)
            )
        )
        val readOnly = NotebookReconciliation.parentBlockReasons(
            parents,
            listOf(
                ResourceAvailabilityDto("session", 501, "available", canChange = false),
                ResourceAvailabilityDto("protocol", 77, "available", canChange = false),
                ResourceAvailabilityDto("protocol", 78, "deleted", canChange = false, deletedAt = "2026-12-01T09:00:00Z", deletedBy = "john.doe")
            ),
            formatDate = { "1 Dec 2026" }
        )
        assertEquals("You can no longer add to the session this change belongs to.", readOnly["note"])
        assertEquals("The protocol this change belongs to was deleted on 1 Dec 2026 by john.doe.", readOnly["session"])

        val hidden = NotebookReconciliation.parentBlockReasons(
            parents,
            listOf(
                ResourceAvailabilityDto("session", 501, "unavailable", canChange = false),
                ResourceAvailabilityDto("protocol", 77, "available", canChange = false),
                ResourceAvailabilityDto("protocol", 78, "available", canChange = true)
            )
        )
        assertEquals(mapOf("note" to "The session this change belongs to is no longer available to you."), hidden)

        fun row(id: String, disposition: ReconciliationDisposition) =
            ReconciliationCandidateRow(id, "createSession", "session", "rel-$id", "pending", disposition, "")
        val plan = ReconciliationPlanSummary(
            serverMatch = ServerIdentityMatch.SameServerDifferentAccount("john.doe", "jane.doe"),
            candidates = listOf(
                row("note", ReconciliationDisposition.BlockedAccountApproval),
                row("session", ReconciliationDisposition.Ready),
                row("local", ReconciliationDisposition.BlockedMissingAttachment)
            ),
            newLocalRecordCount = 0
        )
        val gated = NotebookReconciliation.gatedForParents(plan, hidden + ("local" to "ignored"))
        assertEquals(
            listOf(
                ReconciliationDisposition.BlockedParentUnavailable,
                ReconciliationDisposition.Ready,
                ReconciliationDisposition.BlockedMissingAttachment
            ),
            gated.candidates.map { it.disposition }
        )
        assertTrue(NotebookReconciliation.operationsNeedingAccountApproval(gated).isEmpty())
    }
}
