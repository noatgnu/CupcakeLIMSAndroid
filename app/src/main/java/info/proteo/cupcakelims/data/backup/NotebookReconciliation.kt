package info.proteo.cupcakelims.data.backup

import android.content.Context
import androidx.room.withTransaction
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import java.io.File
import java.net.URI
import kotlin.io.encoding.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface ServerIdentityMatch {
    data object ExactMatch : ServerIdentityMatch
    data class SameServerDifferentAccount(val sourceUser: String, val targetUser: String) : ServerIdentityMatch
    data object StandaloneSource : ServerIdentityMatch
    data class DifferentServer(val source: String, val target: String) : ServerIdentityMatch
}

internal val ServerIdentityMatch.sharesServer: Boolean
    get() = this is ServerIdentityMatch.ExactMatch || this is ServerIdentityMatch.SameServerDifferentAccount

enum class ReconciliationDisposition {
    Ready,
    BlockedServerMismatch,
    BlockedMissingAttachment,
    BlockedUnlinkedRecord,
    UnsupportedCrossPlatform,
    UnsupportedOperation
}

data class ReconciliationCandidateRow(
    val id: String,
    val operation: String,
    val targetKind: String,
    val relatedId: String,
    val sourceState: String,
    val disposition: ReconciliationDisposition,
    val reason: String
) {
    val isEligibleForReplay: Boolean
        get() = disposition == ReconciliationDisposition.Ready
}

data class ReconciliationPlanSummary(
    val serverMatch: ServerIdentityMatch,
    val candidates: List<ReconciliationCandidateRow>,
    val newLocalRecordCount: Int
)

data class ReconciliationApplySummary(
    val updatedSummary: RestoredNotebookSummary,
    val copiedRecordCount: Int,
    val skippedRecordCount: Int,
    val copiedAttachmentCount: Int,
    val enqueuedOperationCount: Int,
    val discardedOperationCount: Int,
    val remainingPausedCount: Int
)

internal object NotebookReconciliation {
    private val serverBoundOperations = setOf(
        OutboxOperationType.UPDATE_STORED_REAGENT,
        OutboxOperationType.DELETE_STORED_REAGENT,
        OutboxOperationType.UPDATE_STORAGE_LOCATION_ACCESS,
        OutboxOperationType.CREATE_REAGENT_ACTION,
        OutboxOperationType.CREATE_BOOKING,
        OutboxOperationType.DELETE_FAVOURITE_METADATA_OPTION,
        OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE,
        OutboxOperationType.ADD_METADATA_COLUMN,
        OutboxOperationType.SYNC_TIME_KEEPER_ACTION
    )

    fun classifyServerMatch(
        sourceBaseUrl: String?,
        sourceUsername: String?,
        targetBaseUrl: String,
        targetUsername: String?
    ): ServerIdentityMatch {
        val trimmedSource = sourceBaseUrl?.trim().orEmpty()
        if (trimmedSource.isEmpty()) {
            return ServerIdentityMatch.StandaloneSource
        }
        val normalizedSource = normalizeServerUrl(trimmedSource)
        val normalizedTarget = normalizeServerUrl(targetBaseUrl)
        if (normalizedSource != normalizedTarget) {
            return ServerIdentityMatch.DifferentServer(trimmedSource, targetBaseUrl)
        }
        val srcUser = sourceUsername?.trim().orEmpty()
        val tgtUser = targetUsername?.trim().orEmpty()
        if (srcUser.isNotEmpty() && tgtUser.isNotEmpty() && !srcUser.equals(tgtUser, ignoreCase = true)) {
            return ServerIdentityMatch.SameServerDifferentAccount(srcUser, tgtUser)
        }
        return ServerIdentityMatch.ExactMatch
    }

    internal fun classifyOperation(
        op: PortablePendingOperationV1,
        serverMatch: ServerIdentityMatch,
        selection: CopySelection = CopySelection(),
        attachmentExists: (String) -> Boolean
    ): ReconciliationCandidateRow {
        val baseRow = { disposition: ReconciliationDisposition, reason: String ->
            ReconciliationCandidateRow(
                id = op.id,
                operation = op.operation,
                targetKind = op.targetKind.name.lowercase(),
                relatedId = op.relatedId,
                sourceState = op.sourceState.name.lowercase(),
                disposition = disposition,
                reason = reason
            )
        }

        if (op.sourcePlatform != NotebookBackupPayload.Platform.Android) {
            return baseRow(
                ReconciliationDisposition.UnsupportedCrossPlatform,
                "Created on Apple. Review and re-apply manually or discard."
            )
        }
        val opType = runCatching { OutboxOperationType.fromWireValue(op.operation) }.getOrNull()
            ?: return baseRow(
                ReconciliationDisposition.UnsupportedOperation,
                "Unsupported operation type for automatic replay."
            )
        val relatedKey = PortableRecordValuesV1.canonicalId(op.relatedId)
        if (relatedKey in selection.restoredIds && relatedKey !in selection.linkableIds) {
            return baseRow(
                ReconciliationDisposition.BlockedUnlinkedRecord,
                "This change belongs to a record that already reached a server, or depends on one, so it cannot be linked in the target notebook. Re-create it manually or discard."
            )
        }
        if (serverMatch is ServerIdentityMatch.DifferentServer &&
            (opType in serverBoundOperations || op.targetKind == PortablePendingOperationV1.TargetKind.Server)
        ) {
            return baseRow(
                ReconciliationDisposition.BlockedServerMismatch,
                "Targets a server-scoped record from a different server. Blocked to prevent unintended edits."
            )
        }
        if (opType == OutboxOperationType.CREATE_FILE_ANNOTATION && !attachmentExists(op.relatedId)) {
            return baseRow(
                ReconciliationDisposition.BlockedMissingAttachment,
                "Required local attachment file is missing in this restored notebook."
            )
        }
        if (serverMatch is ServerIdentityMatch.DifferentServer) {
            return baseRow(
                ReconciliationDisposition.Ready,
                "Local creation ready to import to the selected server."
            )
        }
        return baseRow(
            ReconciliationDisposition.Ready,
            "Ready to enqueue into the target server outbox."
        )
    }

    suspend fun evaluate(
        context: Context,
        restoredMetadata: RestoredNotebookMetadata,
        restoredDb: CupcakeDatabase,
        targetInstance: KnownInstance,
        targetDb: CupcakeDatabase
    ): ReconciliationPlanSummary = withContext(Dispatchers.IO) {
        val serverMatch = classifyServerMatch(
            sourceBaseUrl = restoredMetadata.sourceBaseUrl,
            sourceUsername = restoredMetadata.sourceUsername,
            targetBaseUrl = targetInstance.baseUrl,
            targetUsername = targetInstance.lastUsername
        )
        val restoredContextKey = PendingAnnotationFileStorage.contextKey(restoredMetadata.summary.storageKey)
        val storage = PendingAnnotationFileStorage(context)

        val restoredAnns = restoredDb.stepAnnotationDao().all()
        val restoredAnnFileById = restoredAnns.mapNotNull { ann ->
            ann.pendingFileName?.let { PortableRecordValuesV1.canonicalId(ann.clientId) to it }
        }.toMap()

        val selection = selectRecordsToCopy(restoredDb, targetDb)

        val candidates = restoredMetadata.pausedPendingOperations.map { op ->
            classifyOperation(op, serverMatch, selection) { relatedId ->
                val fileName = restoredAnnFileById[relatedId] ?: return@classifyOperation false
                storage.file(fileName, restoredContextKey, allowLegacyFallback = false).isFile
            }
        }
        ReconciliationPlanSummary(
            serverMatch = serverMatch,
            candidates = candidates,
            newLocalRecordCount = selection.toCopy.size
        )
    }

    suspend fun apply(
        context: Context,
        restoredMetadata: RestoredNotebookMetadata,
        restoredDbFile: File,
        restoredDb: CupcakeDatabase,
        targetInstance: KnownInstance,
        targetDb: CupcakeDatabase,
        approvedOperationIds: Set<String>,
        discardedOperationIds: Set<String> = emptySet()
    ): ReconciliationApplySummary = withContext(Dispatchers.IO) {
        val plan = evaluate(context, restoredMetadata, restoredDb, targetInstance, targetDb)
        val eligibleIds = plan.candidates.filter { it.isEligibleForReplay }.map { it.id }.toSet()
        val toEnqueue = restoredMetadata.pausedPendingOperations.filter { it.id in approvedOperationIds && it.id in eligibleIds }

        val restoredContextKey = PendingAnnotationFileStorage.contextKey(restoredMetadata.summary.storageKey)
        val targetContextKey = PendingAnnotationFileStorage.contextKey(targetInstance.id)
        val storage = PendingAnnotationFileStorage(context)

        var copiedRecords = 0
        var skippedRecords = 0
        var copiedAttachments = 0
        var enqueuedCount = 0

        if (toEnqueue.isNotEmpty() || plan.newLocalRecordCount > 0) {
            val projects = restoredDb.projectDao().all()
            val protocolGraphs = restoredDb.protocolDao().allWithSectionsAndSteps()
            val stepReagents = restoredDb.stepReagentDao().all()
            val sessions = restoredDb.sessionDao().all()
            val annotations = restoredDb.stepAnnotationDao().all()
            val timeKeepers = restoredDb.timeKeeperDao().all()
            val jobs = restoredDb.jobDao().all()

            targetDb.withTransaction {
                val selection = selectRecordsToCopy(restoredDb, targetDb)
                skippedRecords = selection.skippedCount
                val keepRefs = plan.serverMatch.sharesServer
                fun copies(id: String) = PortableRecordValuesV1.canonicalId(id) in selection.toCopy

                for (project in projects.filter { copies(it.clientId) }) {
                    targetDb.projectDao().upsert(project.copy(serverId = null))
                    copiedRecords++
                }

                for (graph in protocolGraphs.filter { copies(it.protocol.clientId) }) {
                    targetDb.protocolDao().upsert(graph.protocol.copy(serverId = null))
                    for (secWithSteps in graph.sections) {
                        targetDb.protocolSectionDao().upsert(secWithSteps.section.copy(serverId = null))
                        for (step in secWithSteps.steps) {
                            targetDb.protocolStepDao().upsert(step.copy(serverId = null))
                        }
                    }
                    copiedRecords++
                }

                for (sr in stepReagents.filter { copies(it.clientId) }) {
                    targetDb.stepReagentDao().upsert(
                        sr.copy(serverId = null, reagentServerId = if (keepRefs) sr.reagentServerId else null)
                    )
                    copiedRecords++
                }

                for (session in sessions.filter { copies(it.clientId) }) {
                    targetDb.sessionDao().upsert(
                        session.copy(
                            serverId = null,
                            protocolServerIds = if (keepRefs) session.protocolServerIds else emptyList(),
                            projectIds = if (keepRefs) session.projectIds else emptyList()
                        )
                    )
                    copiedRecords++
                }

                for (ann in annotations.filter { copies(it.clientId) }) {
                    var copiedFileName: String? = null
                    val fileName = ann.pendingFileName
                    if (fileName != null) {
                        val srcFile = storage.file(fileName, restoredContextKey, allowLegacyFallback = false)
                        if (srcFile.isFile) {
                            val ext = fileName.substringAfterLast('.', "bin").ifBlank { "bin" }
                            copiedFileName = storage.persist(srcFile.readBytes(), ann.clientId, ext, targetContextKey)
                            copiedAttachments++
                        }
                    }
                    targetDb.stepAnnotationDao().upsert(
                        ann.copy(serverId = null, pendingFileName = copiedFileName, fileUrl = if (keepRefs) ann.fileUrl else null)
                    )
                    copiedRecords++
                }

                for (timer in timeKeepers.filter { copies(it.clientId) }) {
                    targetDb.timeKeeperDao().upsert(timer.copy(serverId = null))
                    copiedRecords++
                }

                for (job in jobs.filter { copies(it.clientId) }) {
                    targetDb.jobDao().upsert(
                        if (keepRefs) {
                            job.copy(serverId = null)
                        } else {
                            job.copy(
                                serverId = null,
                                labGroupId = null,
                                labGroupName = null,
                                staffUsernames = emptyList(),
                                metadataTableId = null,
                                metadataTableName = null,
                                projectId = null
                            )
                        }
                    )
                    copiedRecords++
                }

                val existingOutbox = targetDb.outboxDao().fetchPending()
                val existingOutboxIds = existingOutbox.map { it.id }.toMutableSet()
                var nextSequence = (targetDb.outboxDao().maxSequence() ?: 0L) + 1L

                for (op in toEnqueue) {
                    if (!existingOutboxIds.add(op.id)) continue
                    val payloadString = op.payloadBase64?.let { Base64.decode(it).decodeToString() }
                    targetDb.outboxDao().insert(
                        OutboxEntity(
                            id = op.id,
                            operationType = op.operation,
                            relatedClientId = op.relatedId,
                            payloadJson = payloadString,
                            status = "pending",
                            retryCount = 0,
                            lastError = null,
                            createdAt = op.createdAtUnixMs,
                            sequence = nextSequence++
                        )
                    )
                    enqueuedCount++
                }
            }
        }

        val enqueuedIds = toEnqueue.map { it.id }.toSet()
        val removedIds = enqueuedIds + discardedOperationIds
        val remainingOps = restoredMetadata.pausedPendingOperations.filterNot { it.id in removedIds }
        val updatedCounts = restoredMetadata.recordCounts.toMutableMap()
        if (remainingOps.isEmpty()) {
            updatedCounts.remove("pending_operations")
        } else {
            updatedCounts["pending_operations"] = remainingOps.size
        }
        val updatedMetadata = restoredMetadata.copy(
            pausedPendingOperations = remainingOps,
            recordCounts = updatedCounts
        )
        updatedMetadata.save(restoredDbFile)

        val actualDiscarded = (discardedOperationIds - enqueuedIds).count { id ->
            restoredMetadata.pausedPendingOperations.any { it.id == id }
        }

        ReconciliationApplySummary(
            updatedSummary = updatedMetadata.summary,
            copiedRecordCount = copiedRecords,
            skippedRecordCount = skippedRecords,
            copiedAttachmentCount = copiedAttachments,
            enqueuedOperationCount = enqueuedCount,
            discardedOperationCount = actualDiscarded,
            remainingPausedCount = remainingOps.size
        )
    }

    internal data class CopySelection(
        val toCopy: Set<String> = emptySet(),
        val restoredIds: Set<String> = emptySet(),
        val linkableIds: Set<String> = emptySet(),
        val skippedCount: Int = 0
    )

    internal data class RestoredRecord(
        val id: String,
        val serverId: Long?,
        val parents: List<String?> = emptyList(),
        val children: List<String> = emptyList()
    )

    internal fun selectRecordsToCopy(targetIds: Set<String>, restored: List<RestoredRecord>): CopySelection {
        fun key(id: String) = PortableRecordValuesV1.canonicalId(id)
        val present = targetIds.map(::key).toMutableSet()
        val toCopy = mutableSetOf<String>()
        val restoredIds = mutableSetOf<String>()
        var skipped = 0
        for (record in restored) {
            val k = key(record.id)
            val childKeys = record.children.map(::key)
            restoredIds += k
            restoredIds += childKeys
            if (k in present) continue
            val parentsLinked = record.parents.all { parent -> parent == null || key(parent) in present }
            if (record.serverId != null || !parentsLinked) {
                skipped++
                continue
            }
            toCopy += k
            present += k
            present += childKeys
        }
        return CopySelection(toCopy, restoredIds, present, skipped)
    }

    private suspend fun selectRecordsToCopy(restoredDb: CupcakeDatabase, targetDb: CupcakeDatabase): CopySelection {
        val targetIds = buildSet {
            addAll(targetDb.projectDao().all().map { it.clientId })
            targetDb.protocolDao().allWithSectionsAndSteps().forEach { graph ->
                add(graph.protocol.clientId)
                graph.sections.forEach { sec ->
                    add(sec.section.clientId)
                    sec.steps.forEach { add(it.clientId) }
                }
            }
            addAll(targetDb.stepReagentDao().all().map { it.clientId })
            addAll(targetDb.sessionDao().all().map { it.clientId })
            addAll(targetDb.stepAnnotationDao().all().map { it.clientId })
            addAll(targetDb.timeKeeperDao().all().map { it.clientId })
            addAll(targetDb.jobDao().all().map { it.clientId })
        }
        val restored = buildList {
            restoredDb.projectDao().all().forEach { add(RestoredRecord(it.clientId, it.serverId)) }
            restoredDb.protocolDao().allWithSectionsAndSteps().forEach { graph ->
                val children = graph.sections.flatMap { sec -> listOf(sec.section.clientId) + sec.steps.map { it.clientId } }
                add(RestoredRecord(graph.protocol.clientId, graph.protocol.serverId, children = children))
            }
            restoredDb.stepReagentDao().all().forEach { add(RestoredRecord(it.clientId, it.serverId, listOf(it.stepClientId))) }
            restoredDb.sessionDao().all().forEach { add(RestoredRecord(it.clientId, it.serverId, it.protocolClientIds)) }
            restoredDb.stepAnnotationDao().all().forEach {
                add(RestoredRecord(it.clientId, it.serverId, listOf(it.sessionClientId, it.stepClientId)))
            }
            restoredDb.timeKeeperDao().all().forEach {
                add(RestoredRecord(it.clientId, it.serverId, listOf(it.sessionClientId, it.stepClientId)))
            }
            restoredDb.jobDao().all().forEach { add(RestoredRecord(it.clientId, it.serverId, listOf(it.projectClientId))) }
        }
        return selectRecordsToCopy(targetIds, restored)
    }

    internal fun normalizeServerUrl(raw: String): String {
        val trimmed = raw.trim()
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return trimmed.lowercase()
            val host = uri.host?.lowercase() ?: return trimmed.lowercase()
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            var path = (uri.path ?: "").trimEnd('/')
            if (path.lowercase().endsWith("/api/v1")) {
                path = path.dropLast("/api/v1".length)
            }
            "$scheme://$host$portPart$path"
        }.getOrDefault(trimmed.lowercase())
    }
}
