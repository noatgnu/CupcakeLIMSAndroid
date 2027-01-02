package info.proteo.cupcakelims.data.backup

import android.content.Context
import androidx.room.withTransaction
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableEntity
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.transcription.data.TranscriptionTermScope
import java.io.File
import java.net.URI
import kotlin.io.encoding.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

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
    BlockedAccountApproval,
    BlockedParentUnavailable,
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
    val reason: String,
    val recreation: SessionRecreation? = null
) {
    val isEligibleForReplay: Boolean
        get() = disposition == ReconciliationDisposition.Ready
}

data class SessionRecreation(
    val originalSessionClientId: String,
    val newSessionClientId: String,
    val operationId: String,
    val name: String
)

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
    val remainingPausedCount: Int,
    val relinkedOperationCount: Int = 0,
    val recreatedSessionCount: Int = 0,
    val enqueuedOperationIds: List<String> = emptyList()
)

internal object NotebookReconciliation {
    fun moveBack(
        operations: List<PortablePendingOperationV1>,
        restoredMetadata: RestoredNotebookMetadata,
        restoredDbFile: File
    ): RestoredNotebookMetadata {
        val current = RestoredNotebookMetadata.load(restoredDbFile) ?: restoredMetadata
        val existingIds = current.pausedPendingOperations.map { it.id }.toSet()
        val returning = operations.filterNot { it.id in existingIds }
        if (returning.isEmpty()) return current
        val merged = (current.pausedPendingOperations + returning).sortedBy { it.createdAtUnixMs }
        return withPausedOperations(current, merged).also { it.save(restoredDbFile) }
    }

    private fun withPausedOperations(
        metadata: RestoredNotebookMetadata,
        operations: List<PortablePendingOperationV1>
    ): RestoredNotebookMetadata {
        val counts = metadata.recordCounts.toMutableMap()
        if (operations.isEmpty()) counts.remove("pending_operations") else counts["pending_operations"] = operations.size
        return metadata.copy(pausedPendingOperations = operations, recordCounts = counts)
    }

    private val serverBoundOperations = setOf(
        OutboxOperationType.UPDATE_STORED_REAGENT,
        OutboxOperationType.DELETE_STORED_REAGENT,
        OutboxOperationType.UPDATE_STORAGE_LOCATION_ACCESS,
        OutboxOperationType.CREATE_REAGENT_ACTION,
        OutboxOperationType.CREATE_BOOKING,
        OutboxOperationType.DELETE_FAVOURITE_METADATA_OPTION,
        OutboxOperationType.UPDATE_TRANSCRIPTION_TERM,
        OutboxOperationType.DELETE_TRANSCRIPTION_TERM,
        OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE,
        OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES,
        OutboxOperationType.ADD_METADATA_COLUMN,
        OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB,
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
        if (srcUser.isEmpty() || tgtUser.isEmpty() || !srcUser.equals(tgtUser, ignoreCase = true)) {
            return ServerIdentityMatch.SameServerDifferentAccount(srcUser, tgtUser)
        }
        return ServerIdentityMatch.ExactMatch
    }

    data class ServerParent(val type: String, val id: Long, val needsChange: Boolean)

    private val parentKindNames = mapOf(
        "project" to "project",
        "protocol" to "protocol",
        "section" to "protocol section",
        "step" to "protocol step",
        "step_reagent" to "step reagent",
        "session" to "session",
        "time_keeper" to "timer",
        "reagent" to "reagent",
        "stored_reagent" to "stored reagent",
        "instrument" to "instrument",
        "instrument_job" to "instrument job"
    )

    data class ParentBlock(val parent: ServerParent, val reason: String)

    data class Relink(
        val parentClientId: String,
        val parent: ServerParent,
        val label: String,
        val replacedParent: ServerParent,
        val recreation: SessionRecreation? = null
    )

    data class RelinkOption(
        val parentClientId: String,
        val parent: ServerParent,
        val label: String,
        val recreation: SessionRecreation? = null,
        val requiredParents: List<ServerParent> = emptyList(),
        val requiredOwnerId: Long? = null
    ) {
        val checkedParents: List<ServerParent> get() = if (recreation == null) listOf(parent) else requiredParents
        val availabilityItems: List<ServerParent> get() = if (recreation == null) listOf(parent) else requiredParents + parent
    }

    const val RECOVERED_SESSION_SUFFIX = " (Recovered from backup)"

    fun recreation(restoredKey: String, sessionClientId: String, sessionName: String?): SessionRecreation {
        fun derived(purpose: String) = java.util.UUID.nameUUIDFromBytes(
            "$purpose:$restoredKey:${PortableRecordValuesV1.canonicalId(sessionClientId)}".toByteArray()
        ).toString()
        return SessionRecreation(
            originalSessionClientId = sessionClientId,
            newSessionClientId = derived("recreated-session"),
            operationId = derived("recreate-session-operation"),
            name = (sessionName?.takeIf(String::isNotBlank) ?: "Session") + RECOVERED_SESSION_SUFFIX
        )
    }

    private suspend fun recreationOption(
        blockedSessionId: Long,
        restoredKey: String,
        restoredDb: CupcakeDatabase,
        targetDb: CupcakeDatabase
    ): RelinkOption? {
        val session = restoredDb.sessionDao().all().firstOrNull { it.serverId == blockedSessionId } ?: return null
        val backupUserId = restoredDb.instanceMetadataDao().get()?.currentUserId ?: return null
        val restoredProtocols = restoredDb.protocolDao().allWithSectionsAndSteps().associate { it.protocol.clientId to it.protocol.serverId }
        val targetProtocols = targetDb.protocolDao().allWithSectionsAndSteps().map { it.protocol.clientId }.toSet()
        val required = mutableListOf<ServerParent>()
        for (protocolClientId in session.protocolClientIds) {
            val serverId = restoredProtocols[protocolClientId] ?: continue
            if (protocolClientId !in targetProtocols) return null
            required += ServerParent("protocol", serverId, false)
        }
        val recreation = recreation(restoredKey, session.clientId, session.name)
        return RelinkOption(
            parentClientId = recreation.newSessionClientId,
            parent = ServerParent("session", blockedSessionId, false),
            label = "New Session: ${recreation.name}",
            recreation = recreation,
            requiredParents = required,
            requiredOwnerId = backupUserId
        )
    }

    fun parentBlocks(
        parents: Map<String, List<ServerParent>>,
        availability: List<ResourceAvailabilityDto>,
        formatDate: (Long) -> String = { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it)) }
    ): Map<String, ParentBlock> {
        val byKey = availability.associateBy { "${it.type}:${it.id}" }
        val blocks = mutableMapOf<String, ParentBlock>()
        for ((operationId, operationParents) in parents) {
            for (parent in operationParents) {
                val row = byKey["${parent.type}:${parent.id}"] ?: continue
                val reason = parentBlockReason(parent, row, formatDate) ?: continue
                blocks[operationId] = ParentBlock(parent, reason)
                break
            }
        }
        return blocks
    }

    fun parentBlockReasons(
        parents: Map<String, List<ServerParent>>,
        availability: List<ResourceAvailabilityDto>,
        formatDate: (Long) -> String = { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it)) }
    ): Map<String, String> = parentBlocks(parents, availability, formatDate).mapValues { it.value.reason }

    fun relinkableParentType(operation: String, blockedBy: ServerParent): String? {
        val type = OutboxOperationType.entries.firstOrNull { it.wireValue == operation } ?: return null
        return when {
            (type == OutboxOperationType.CREATE_TEXT_ANNOTATION || type == OutboxOperationType.CREATE_FILE_ANNOTATION ||
                type == OutboxOperationType.CREATE_SESSION_TEXT_ANNOTATION) &&
                blockedBy.type == "session" -> "session"
            type == OutboxOperationType.CREATE_JOB && blockedBy.type == "project" -> "project"
            type == OutboxOperationType.CREATE_REAGENT_ACTION && blockedBy.type == "stored_reagent" -> "stored_reagent"
            else -> null
        }
    }

    suspend fun relinkOptions(
        candidate: ReconciliationCandidateRow,
        blockedBy: ServerParent,
        restoredDb: CupcakeDatabase,
        targetDb: CupcakeDatabase,
        restoredKey: String? = null
    ): List<RelinkOption> = withContext(Dispatchers.IO) {
        val recreationOptions = if (restoredKey != null && relinkableParentType(candidate.operation, blockedBy) == "session") {
            listOfNotNull(recreationOption(blockedBy.id, restoredKey, restoredDb, targetDb))
        } else {
            emptyList()
        }
        recreationOptions + when (relinkableParentType(candidate.operation, blockedBy)) {
            "session" -> {
                val note = restoredDb.stepAnnotationDao().all().firstOrNull { it.clientId == candidate.relatedId }
                    ?: return@withContext recreationOptions
                val database = restoredDb.openHelper.readableDatabase
                val requiredProtocol = database.query(
                    "SELECT p.serverId FROM protocol_steps s JOIN protocol_sections sec ON sec.clientId = s.sectionClientId " +
                        "JOIN protocols p ON p.clientId = sec.protocolClientId WHERE s.clientId = ?",
                    arrayOf(note.stepClientId)
                ).use { cursor -> if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null }
                    ?: return@withContext recreationOptions
                targetDb.sessionDao().all()
                    .filter { it.serverId != null && it.serverId != blockedBy.id && requiredProtocol in it.protocolServerIds }
                    .map { RelinkOption(it.clientId, ServerParent("session", it.serverId!!, true), it.name?.takeIf(String::isNotBlank) ?: "Session ${it.serverId}") }
            }
            "stored_reagent" -> targetDb.storedReagentDao().getAll()
                .filter { it.serverId != null && it.serverId != blockedBy.id }
                .map { stored ->
                    RelinkOption(
                        stored.clientId,
                        ServerParent("stored_reagent", stored.serverId!!, true),
                        stored.barcode?.let { "${stored.reagentName} ($it)" } ?: stored.reagentName
                    )
                }
            "project" -> targetDb.projectDao().all()
                .filter { it.serverId != null && it.serverId != blockedBy.id }
                .map { RelinkOption(it.clientId, ServerParent("project", it.serverId!!, false), it.projectName) }
            else -> emptyList()
        }.sortedBy { it.label.lowercase() }
    }

    fun confirmedRelinkOptions(
        options: List<RelinkOption>,
        availability: List<ResourceAvailabilityDto>,
        ownerMustBeConfirmed: Boolean = true
    ): List<RelinkOption> {
        val byKey = availability.associateBy { "${it.type}:${it.id}" }
        return options.filter { option ->
            if (option.recreation != null && ownerMustBeConfirmed) {
                val owner = byKey["${option.parent.type}:${option.parent.id}"]?.ownerId
                if (owner == null || owner != option.requiredOwnerId) return@filter false
            }
            option.checkedParents.all { parent ->
                val row = byKey["${parent.type}:${parent.id}"] ?: return@all false
                row.isAvailable && (!parent.needsChange || row.canChange)
            }
        }
    }

    fun recreations(relinks: Map<String, Relink>): List<SessionRecreation> =
        relinks.values.mapNotNull { it.recreation }.distinctBy { it.operationId }.sortedBy { it.operationId }

    private fun recreationRow(recreation: SessionRecreation) = ReconciliationCandidateRow(
        id = recreation.operationId,
        operation = OutboxOperationType.CREATE_SESSION.wireValue,
        targetKind = "local",
        relatedId = recreation.newSessionClientId,
        sourceState = "pending",
        disposition = ReconciliationDisposition.Ready,
        reason = "Creates the new session \"${recreation.name}\" from the backed-up copy, for the changes moved to it.",
        recreation = recreation
    )

    private fun gatedForRecreations(plan: ReconciliationPlanSummary, relinks: Map<String, Relink>): ReconciliationPlanSummary {
        val ready = plan.candidates.filter { it.recreation != null && it.isEligibleForReplay }.map { it.id }.toSet()
        return plan.copy(
            candidates = plan.candidates.map { candidate ->
                val recreation = relinks[candidate.id]?.recreation
                if (candidate.disposition != ReconciliationDisposition.Ready || recreation == null || recreation.operationId in ready) {
                    candidate
                } else {
                    candidate.copy(
                        disposition = ReconciliationDisposition.BlockedParentUnavailable,
                        reason = "Waits for the new session \"${recreation.name}\", which cannot be created yet."
                    )
                }
            }
        )
    }

    private fun parentOverrides(relinks: Map<String, Relink>, operations: List<PortablePendingOperationV1>): Map<String, String> =
        operations.mapNotNull { op -> relinks[op.id]?.let { PortableRecordValuesV1.canonicalId(op.relatedId) to it.parentClientId } }.toMap()

    private fun parentBlockReason(parent: ServerParent, row: ResourceAvailabilityDto, formatDate: (Long) -> String): String? {
        val kind = parentKindNames[parent.type] ?: "record"
        if (row.isDeleted) {
            val who = row.deletedBy?.let { " by $it" }.orEmpty()
            val date = BackupReplayRepository.parseMillis(row.deletedAt)?.let(formatDate)
            return if (date != null) {
                "The $kind this change belongs to was deleted on $date$who."
            } else {
                "The $kind this change belongs to was deleted$who."
            }
        }
        if (!row.isAvailable) return "The $kind this change belongs to is no longer available to you."
        if (parent.needsChange && !row.canChange) return "You can no longer add to the $kind this change belongs to."
        return null
    }

    fun gatedForParents(plan: ReconciliationPlanSummary, blockReasons: Map<String, String>): ReconciliationPlanSummary {
        if (blockReasons.isEmpty()) return plan
        return plan.copy(
            candidates = plan.candidates.map { candidate ->
                val reason = blockReasons[candidate.id]
                val gateable = candidate.disposition == ReconciliationDisposition.Ready ||
                    candidate.disposition == ReconciliationDisposition.BlockedAccountApproval ||
                    candidate.disposition == ReconciliationDisposition.BlockedUnlinkedRecord
                if (reason != null && gateable) {
                    candidate.copy(disposition = ReconciliationDisposition.BlockedParentUnavailable, reason = reason)
                } else {
                    candidate
                }
            }
        )
    }

    suspend fun serverParents(
        restoredDb: CupcakeDatabase,
        candidates: List<ReconciliationCandidateRow>
    ): Map<String, List<ServerParent>> = withContext(Dispatchers.IO) {
        val database = restoredDb.openHelper.readableDatabase
        fun column(sql: String, vararg args: String): List<String?> =
            database.query(sql, args).use { cursor ->
                if (!cursor.moveToFirst()) emptyList() else (0 until cursor.columnCount).map { if (cursor.isNull(it)) null else cursor.getString(it) }
            }
        fun serverId(table: String, clientId: String?): Long? =
            clientId?.let { column("SELECT serverId FROM $table WHERE clientId = ?", it).firstOrNull()?.toLongOrNull() }

        val result = mutableMapOf<String, List<ServerParent>>()
        for (candidate in candidates) {
            val type = OutboxOperationType.entries.firstOrNull { it.wireValue == candidate.operation } ?: continue
            val id = candidate.relatedId
            val parents = mutableListOf<ServerParent>()
            fun add(kind: String, serverId: Long?, change: Boolean) {
                if (serverId != null) parents += ServerParent(kind, serverId, change)
            }
            when (type) {
                OutboxOperationType.CREATE_SECTION ->
                    add("protocol", serverId("protocols", column("SELECT protocolClientId FROM protocol_sections WHERE clientId = ?", id).firstOrNull()), true)
                OutboxOperationType.CREATE_STEP ->
                    add("section", serverId("protocol_sections", column("SELECT sectionClientId FROM protocol_steps WHERE clientId = ?", id).firstOrNull()), true)
                OutboxOperationType.CREATE_SESSION -> {
                    val raw = column("SELECT protocolServerIds FROM sessions WHERE clientId = ?", id).firstOrNull()
                    val ids = raw?.let { runCatching { kotlinx.serialization.json.Json.decodeFromString<List<Long>>(it) }.getOrNull() }.orEmpty()
                    ids.forEach { add("protocol", it, false) }
                }
                OutboxOperationType.CREATE_STEP_REAGENT -> {
                    val row = column("SELECT stepClientId, reagentServerId FROM step_reagents WHERE clientId = ?", id)
                    add("step", serverId("protocol_steps", row.getOrNull(0)), true)
                    add("reagent", row.getOrNull(1)?.toLongOrNull(), false)
                }
                OutboxOperationType.CREATE_TEXT_ANNOTATION, OutboxOperationType.CREATE_FILE_ANNOTATION -> {
                    val row = column("SELECT sessionClientId, stepClientId FROM step_annotations WHERE clientId = ?", id)
                    add("session", serverId("sessions", row.getOrNull(0)), true)
                    add("step", serverId("protocol_steps", row.getOrNull(1)), false)
                }
                OutboxOperationType.CREATE_SESSION_TEXT_ANNOTATION,
                OutboxOperationType.SET_SESSION_ANNOTATION_METADATA_VALUE -> {
                    val row = column("SELECT sessionClientId FROM step_annotations WHERE clientId = ?", id)
                    add("session", serverId("sessions", row.getOrNull(0)), true)
                }
                OutboxOperationType.CREATE_STORED_REAGENT ->
                    add("reagent", column("SELECT reagentServerId FROM stored_reagents WHERE clientId = ?", id).firstOrNull()?.toLongOrNull(), false)
                OutboxOperationType.UPDATE_STORED_REAGENT, OutboxOperationType.DELETE_STORED_REAGENT ->
                    add("stored_reagent", serverId("stored_reagents", id), true)
                OutboxOperationType.CREATE_REAGENT_ACTION ->
                    add("stored_reagent", serverId("stored_reagents", column("SELECT storedReagentClientId FROM reagent_actions WHERE clientId = ?", id).firstOrNull()), true)
                OutboxOperationType.CREATE_JOB_TEXT_NOTE, OutboxOperationType.CREATE_JOB_FILE_NOTE ->
                    add("instrument_job", serverId("jobs", column("SELECT jobClientId FROM job_notes WHERE clientId = ?", id).firstOrNull()), false)
                OutboxOperationType.CREATE_JOB ->
                    add("project", serverId("projects", column("SELECT projectClientId FROM jobs WHERE clientId = ?", id).firstOrNull()), false)
                OutboxOperationType.CREATE_BOOKING ->
                    add("instrument", column("SELECT instrumentServerId FROM instrument_bookings WHERE clientId = ?", id).firstOrNull()?.toLongOrNull(), true)
                OutboxOperationType.SYNC_TIME_KEEPER_ACTION -> {
                    add("time_keeper", serverId("time_keepers", id), true)
                    val row = column("SELECT sessionClientId, stepClientId FROM time_keepers WHERE clientId = ?", id)
                    add("session", serverId("sessions", row.getOrNull(0)), true)
                    add("step", serverId("protocol_steps", row.getOrNull(1)), false)
                }
                else -> Unit
            }
            if (parents.isNotEmpty()) result[candidate.id] = parents
        }
        result
    }

    const val ACCOUNT_APPROVAL_REASON =
        "Made under another account. A staff member must approve this change before it can be sent."

    fun gatedForAccount(plan: ReconciliationPlanSummary, accountApprovedOperationIds: Set<String>): ReconciliationPlanSummary {
        if (plan.serverMatch !is ServerIdentityMatch.SameServerDifferentAccount) return plan
        return plan.copy(
            candidates = plan.candidates.map { candidate ->
                if (candidate.disposition != ReconciliationDisposition.Ready || candidate.id in accountApprovedOperationIds) {
                    candidate
                } else {
                    candidate.copy(disposition = ReconciliationDisposition.BlockedAccountApproval, reason = ACCOUNT_APPROVAL_REASON)
                }
            }
        )
    }

    fun operationsNeedingAccountApproval(plan: ReconciliationPlanSummary): List<ReconciliationCandidateRow> =
        plan.candidates.filter { it.disposition == ReconciliationDisposition.BlockedAccountApproval }

    data class ApprovalCoverage(val uncovered: List<ReconciliationCandidateRow>, val replacement: List<ReconciliationCandidateRow>)

    fun approvalCoverage(plan: ReconciliationPlanSummary, requestedOperationIds: Collection<String>): ApprovalCoverage {
        val requested = requestedOperationIds.toSet()
        val uncovered = operationsNeedingAccountApproval(plan).filter { it.id !in requested }
        val uncoveredIds = uncovered.map { it.id }.toSet()
        return ApprovalCoverage(uncovered, plan.candidates.filter { it.id in requested || it.id in uncoveredIds })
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
                "Created on ${op.sourcePlatform.displayName}. Review and re-apply manually or discard."
            )
        }
        val opType = runCatching { OutboxOperationType.fromWireValue(op.operation) }.getOrNull()
            ?: return baseRow(
                ReconciliationDisposition.UnsupportedOperation,
                "Unsupported operation type for automatic replay."
            )
        if (serverMatch is ServerIdentityMatch.DifferentServer &&
            (opType in serverBoundOperations || op.targetKind == PortablePendingOperationV1.TargetKind.Server)
        ) {
            return baseRow(
                ReconciliationDisposition.BlockedServerMismatch,
                "Targets a server-scoped record from a different server. Blocked to prevent unintended edits."
            )
        }
        val relatedKey = PortableRecordValuesV1.canonicalId(op.relatedId)
        if (relatedKey in selection.restoredIds && relatedKey !in selection.linkableIds) {
            return baseRow(
                ReconciliationDisposition.BlockedUnlinkedRecord,
                "This change belongs to a record that already reached a server, or depends on one, so it cannot be linked in the target notebook. Re-create it manually or discard."
            )
        }
        if ((opType == OutboxOperationType.CREATE_FILE_ANNOTATION || opType == OutboxOperationType.CREATE_JOB_FILE_NOTE) &&
            !attachmentExists(op.relatedId)
        ) {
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
        targetDb: CupcakeDatabase,
        accountApprovedOperationIds: Set<String> = emptySet(),
        parentBlockReasons: Map<String, String> = emptyMap(),
        relinks: Map<String, Relink> = emptyMap()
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
        }.toMap() + restoredDb.jobNoteDao().all().mapNotNull { note ->
            note.pendingFileName?.let { PortableRecordValuesV1.canonicalId(note.clientId) to it }
        }.toMap()

        val recreationList = if (serverMatch.sharesServer) recreations(relinks) else emptyList()
        val selection = selectRecordsToCopy(
            restoredDb,
            targetDb,
            parentOverrides(relinks, restoredMetadata.pausedPendingOperations),
            serverMatch.sharesServer,
            recreationList.map { it.newSessionClientId }.toSet()
        )

        val candidates = recreationList.map(::recreationRow) + restoredMetadata.pausedPendingOperations.map { op ->
            val row = classifyOperation(op, serverMatch, selection) { relatedId ->
                val fileName = restoredAnnFileById[relatedId] ?: return@classifyOperation false
                storage.file(fileName, restoredContextKey, allowLegacyFallback = false).isFile
            }
            val relink = relinks[op.id]
            if (relink != null && row.disposition == ReconciliationDisposition.Ready) row.copy(reason = "Moves to ${relink.label}.") else row
        }
        gatedForRecreations(
            gatedForParents(
                gatedForAccount(
                    ReconciliationPlanSummary(
                        serverMatch = serverMatch,
                        candidates = candidates,
                        newLocalRecordCount = selection.toCopy.size
                    ),
                    accountApprovedOperationIds
                ),
                parentBlockReasons
            ),
            relinks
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
        discardedOperationIds: Set<String> = emptySet(),
        accountApprovedOperationIds: Set<String> = emptySet(),
        parentBlockReasons: Map<String, String> = emptyMap(),
        relinks: Map<String, Relink> = emptyMap(),
        checklistStore: BenchChecklistStore = BenchChecklistStore(context)
    ): ReconciliationApplySummary = withContext(Dispatchers.IO) {
        val plan = evaluate(context, restoredMetadata, restoredDb, targetInstance, targetDb, accountApprovedOperationIds, parentBlockReasons, relinks)
        val eligibleIds = plan.candidates.filter { it.isEligibleForReplay }.map { it.id }.toSet()
        val recreationsToCreate = plan.candidates.mapNotNull { candidate ->
            candidate.recreation?.takeIf { candidate.isEligibleForReplay && candidate.id in approvedOperationIds }
        }
        val createdRecreationIds = recreationsToCreate.map { it.operationId }.toSet()
        val toEnqueue = restoredMetadata.pausedPendingOperations.filter { op ->
            if (op.id !in approvedOperationIds || op.id !in eligibleIds) return@filter false
            val recreation = relinks[op.id]?.recreation ?: return@filter true
            recreation.operationId in createdRecreationIds
        }
        var recreatedCount = 0

        val restoredContextKey = PendingAnnotationFileStorage.contextKey(restoredMetadata.summary.storageKey)
        val targetContextKey = PendingAnnotationFileStorage.contextKey(targetInstance.id)
        val storage = PendingAnnotationFileStorage(context)

        var copiedRecords = 0
        var skippedRecords = 0
        var copiedAttachments = 0
        var enqueuedCount = 0
        val enqueuedOperationIds = mutableListOf<String>()
        val enqueuedRelinks = relinks.filterKeys { id -> toEnqueue.any { it.id == id } }
        val overrides = parentOverrides(enqueuedRelinks, toEnqueue)
        fun overridden(id: String) = overrides[PortableRecordValuesV1.canonicalId(id)]

        if (toEnqueue.isNotEmpty() || recreationsToCreate.isNotEmpty() || plan.newLocalRecordCount > 0) {
            val projects = restoredDb.projectDao().all()
            val protocolGraphs = restoredDb.protocolDao().allWithSectionsAndSteps()
            val stepReagents = restoredDb.stepReagentDao().all()
            val sessions = restoredDb.sessionDao().all()
            val annotations = restoredDb.stepAnnotationDao().all()
            val timeKeepers = restoredDb.timeKeeperDao().all()
            val jobs = restoredDb.jobDao().all()
            val jobNotes = restoredDb.jobNoteDao().all()
            val storedReagents = restoredDb.storedReagentDao().getAll()
            val reagentActions = restoredDb.reagentActionDao().all()
            val bookings = restoredDb.bookingDao().all()
            val favourites = restoredDb.favouriteMetadataOptionDao().getAll()
            val transcriptionTerms = restoredDb.transcriptionTermDao().all()

            targetDb.withTransaction {
                val selection = selectRecordsToCopy(
                    restoredDb,
                    targetDb,
                    overrides,
                    plan.serverMatch.sharesServer,
                    recreationsToCreate.map { it.newSessionClientId }.toSet()
                )
                skippedRecords = selection.skippedCount
                val keepRefs = plan.serverMatch.sharesServer
                fun copies(id: String) = PortableRecordValuesV1.canonicalId(id) in selection.toCopy
                val targetSessionIds = targetDb.sessionDao().all().map { it.clientId }.toSet()
                val cachedProjectIds = targetDb.projectDao().all().mapNotNull { it.serverId }.toSet()
                val createdRecreations = recreationsToCreate.filter { recreation ->
                    val original = sessions.firstOrNull { it.clientId == recreation.originalSessionClientId } ?: return@filter false
                    if (recreation.newSessionClientId in targetSessionIds) return@filter false
                    targetDb.sessionDao().upsert(
                        original.copy(
                            clientId = recreation.newSessionClientId,
                            serverId = null,
                            name = recreation.name,
                            isLocallyAuthored = true,
                            createdAt = System.currentTimeMillis(),
                            projectIds = original.projectIds.filter { it in cachedProjectIds }
                        )
                    )
                    true
                }
                for (ann in targetDb.stepAnnotationDao().all()) {
                    val parent = overridden(ann.clientId) ?: continue
                    if (!copies(ann.clientId)) targetDb.stepAnnotationDao().upsert(ann.copy(sessionClientId = parent))
                }
                for (job in targetDb.jobDao().all()) {
                    val parent = overridden(job.clientId) ?: continue
                    if (!copies(job.clientId)) targetDb.jobDao().upsert(job.copy(projectClientId = parent))
                }
                for (action in targetDb.reagentActionDao().all()) {
                    val parent = overridden(action.clientId) ?: continue
                    if (!copies(action.clientId)) targetDb.reagentActionDao().upsert(action.copy(storedReagentClientId = parent))
                }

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
                        ann.copy(
                            serverId = null,
                            sessionClientId = overridden(ann.clientId) ?: ann.sessionClientId,
                            pendingFileName = copiedFileName,
                            fileUrl = if (keepRefs) ann.fileUrl else null
                        )
                    )
                    if (ann.stepClientId.isEmpty()) copyLocalNoteTable(ann.clientId, restoredDb, targetDb)
                    copiedRecords++
                }

                for (timer in timeKeepers.filter { copies(it.clientId) }) {
                    targetDb.timeKeeperDao().upsert(timer.copy(serverId = null))
                    copiedRecords++
                }

                for (job in jobs.filter { copies(it.clientId) }) {
                    targetDb.jobDao().upsert(
                        if (keepRefs) {
                            job.copy(serverId = null, projectClientId = overridden(job.clientId) ?: job.projectClientId)
                        } else {
                            job.copy(
                                serverId = null,
                                projectClientId = overridden(job.clientId) ?: job.projectClientId,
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

                for (note in jobNotes.filter { copies(it.clientId) }) {
                    var copiedFileName: String? = null
                    val fileName = note.pendingFileName
                    if (fileName != null) {
                        val srcFile = storage.file(fileName, restoredContextKey, allowLegacyFallback = false)
                        if (srcFile.isFile) {
                            val ext = fileName.substringAfterLast('.', "bin").ifBlank { "bin" }
                            copiedFileName = storage.persist(srcFile.readBytes(), note.clientId, ext, targetContextKey)
                            copiedAttachments++
                        }
                    }
                    targetDb.jobNoteDao().upsert(
                        note.copy(serverId = null, annotationServerId = null, pendingFileName = copiedFileName, fileUrl = null)
                    )
                    copiedRecords++
                }

                for (stored in storedReagents.filter { copies(it.clientId) }) {
                    targetDb.storedReagentDao().upsert(stored.copy(serverId = null))
                    copiedRecords++
                }

                for (action in reagentActions.filter { copies(it.clientId) }) {
                    targetDb.reagentActionDao().upsert(
                        action.copy(serverId = null, storedReagentClientId = overridden(action.clientId) ?: action.storedReagentClientId)
                    )
                    copiedRecords++
                }

                for (booking in bookings.filter { copies(it.clientId) }) {
                    targetDb.bookingDao().upsert(booking.copy(serverId = null))
                    copiedRecords++
                }

                for (favourite in favourites.filter { copies(it.clientId) }) {
                    targetDb.favouriteMetadataOptionDao().upsert(
                        if (keepRefs) {
                            favourite.copy(serverId = null, pendingDeletion = false)
                        } else {
                            favourite.copy(serverId = null, pendingDeletion = false, userId = null, labGroupId = null, labGroupName = null)
                        }
                    )
                    copiedRecords++
                }

                for (term in transcriptionTerms.filter { copies(it.clientId) }) {
                    targetDb.transcriptionTermDao().upsert(
                        term.copy(
                            serverId = null,
                            projectServerId = if (keepRefs) term.projectServerId else null,
                            protocolServerId = if (keepRefs) term.protocolServerId else null,
                            canEdit = true,
                            pendingDeletion = false,
                            pendingUpdate = false
                        )
                    )
                    copiedRecords++
                }

                val existingOutbox = targetDb.outboxDao().fetchAll()
                val existingOutboxIds = existingOutbox.map { it.id }.toMutableSet()
                var nextSequence = (targetDb.outboxDao().maxSequence() ?: 0L) + 1L

                for (recreation in createdRecreations) {
                    if (!existingOutboxIds.add(recreation.operationId)) continue
                    targetDb.outboxDao().insert(
                        OutboxEntity(
                            id = recreation.operationId,
                            operationType = OutboxOperationType.CREATE_SESSION.wireValue,
                            relatedClientId = recreation.newSessionClientId,
                            payloadJson = "{}",
                            status = "pending",
                            retryCount = 0,
                            lastError = null,
                            createdAt = System.currentTimeMillis(),
                            sequence = nextSequence++
                        )
                    )
                    enqueuedCount++
                    enqueuedOperationIds += recreation.operationId
                    recreatedCount++
                }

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
                    enqueuedOperationIds += op.id
                }
            }
        }

        val enqueuedIds = toEnqueue.map { it.id }.toSet()
        val removedIds = enqueuedIds + discardedOperationIds
        val remainingOps = restoredMetadata.pausedPendingOperations.filterNot { it.id in removedIds }
        val updatedMetadata = withPausedOperations(restoredMetadata, remainingOps)
        updatedMetadata.save(restoredDbFile)

        transferChecklistProgress(
            restoredDb = restoredDb,
            targetDb = targetDb,
            recreations = recreationsToCreate,
            sharesServer = plan.serverMatch.sharesServer,
            sourceContextKey = restoredContextKey,
            targetContextKey = targetContextKey,
            checklistStore = checklistStore
        )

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
            remainingPausedCount = remainingOps.size,
            relinkedOperationCount = enqueuedRelinks.size,
            recreatedSessionCount = recreatedCount,
            enqueuedOperationIds = enqueuedOperationIds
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

    private fun serverParentKey(kind: String, serverId: Long): String =
        java.util.UUID.nameUUIDFromBytes("$kind:$serverId".toByteArray()).toString()

    private suspend fun selectRecordsToCopy(
        restoredDb: CupcakeDatabase,
        targetDb: CupcakeDatabase,
        overrides: Map<String, String> = emptyMap(),
        sharesServer: Boolean = true,
        extraPresent: Set<String> = emptySet()
    ): CopySelection {
        fun parentOf(id: String, original: String?) = overrides[PortableRecordValuesV1.canonicalId(id)] ?: original
        val targetIds = buildSet {
            addAll(extraPresent)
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
            addAll(targetDb.jobNoteDao().all().map { it.clientId })
            addAll(targetDb.storedReagentDao().getAll().map { it.clientId })
            addAll(targetDb.reagentActionDao().all().map { it.clientId })
            addAll(targetDb.bookingDao().all().map { it.clientId })
            addAll(targetDb.favouriteMetadataOptionDao().getAll().map { it.clientId })
            addAll(targetDb.transcriptionTermDao().all().map { it.clientId })
            if (sharesServer) {
                targetDb.storageLocationDao().getAll().forEach { add(serverParentKey("storage", it.serverId)) }
                targetDb.instrumentDao().all().forEach { add(serverParentKey("instrument", it.serverId)) }
            }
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
                add(RestoredRecord(it.clientId, it.serverId, listOf(parentOf(it.clientId, it.sessionClientId), it.stepClientId)))
            }
            restoredDb.timeKeeperDao().all().forEach {
                add(RestoredRecord(it.clientId, it.serverId, listOf(it.sessionClientId, it.stepClientId)))
            }
            restoredDb.jobDao().all().forEach { add(RestoredRecord(it.clientId, it.serverId, listOf(parentOf(it.clientId, it.projectClientId)))) }
            restoredDb.jobNoteDao().all().forEach { add(RestoredRecord(it.clientId, it.serverId, listOf(it.jobClientId))) }
            restoredDb.storedReagentDao().getAll().forEach {
                add(RestoredRecord(it.clientId, it.serverId, listOf(serverParentKey("storage", it.storageLocationServerId))))
            }
            restoredDb.reagentActionDao().all().forEach {
                add(RestoredRecord(it.clientId, it.serverId, listOf(parentOf(it.clientId, it.storedReagentClientId))))
            }
            restoredDb.bookingDao().all().forEach {
                add(RestoredRecord(it.clientId, it.serverId, listOf(serverParentKey("instrument", it.instrumentServerId))))
            }
            restoredDb.favouriteMetadataOptionDao().getAll().forEach { add(RestoredRecord(it.clientId, it.serverId)) }
            restoredDb.transcriptionTermDao().all().forEach { term ->
                val serverOnlyParent = (term.termScope == TranscriptionTermScope.PROJECT && term.projectClientId == null) ||
                    (term.termScope == TranscriptionTermScope.PROTOCOL && term.protocolClientId == null)
                val unlinkable = if (serverOnlyParent && !sharesServer) listOf(serverParentKey("unlinkable", 0)) else emptyList()
                add(RestoredRecord(term.clientId, term.serverId, listOf(term.projectClientId, term.protocolClientId) + unlinkable))
            }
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

    private val noteTableJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private suspend fun copyLocalNoteTable(noteClientId: String, source: CupcakeDatabase, target: CupcakeDatabase) {
        val key = MetadataTableCacheStore.sessionAnnotationKey(noteClientId)
        val entity = source.cachedMetadataTableDao().getByKey(key) ?: return
        val table = runCatching { noteTableJson.decodeFromString<MetadataTableDto>(entity.payloadJson) }.getOrNull() ?: return
        val existing = target.cachedMetadataTableDao().getAll()
            .mapNotNull { runCatching { noteTableJson.decodeFromString<MetadataTableDto>(it.payloadJson) }.getOrNull() }
        val tableId = minOf(existing.minOfOrNull { it.id } ?: 0L, 0L) - 1L
        var columnId = minOf(existing.flatMap { it.columns }.minOfOrNull { it.id } ?: 0L, 0L) - 1L
        val columns = table.columns.sortedBy { it.columnPosition }.map { column ->
            column.copy(id = columnId).also { columnId -= 1 }
        }
        val copy = table.copy(id = tableId, columns = columns, canEdit = true, shareToken = null)
        target.cachedMetadataTableDao().upsert(
            CachedMetadataTableEntity(cacheKey = key, tableId = tableId, payloadJson = noteTableJson.encodeToString(copy))
        )
    }

    private suspend fun transferChecklistProgress(
        restoredDb: CupcakeDatabase,
        targetDb: CupcakeDatabase,
        recreations: List<SessionRecreation>,
        sharesServer: Boolean,
        sourceContextKey: String,
        targetContextKey: String,
        checklistStore: BenchChecklistStore
    ) {
        val sourceProgress = checklistStore.currentForContext(sourceContextKey)
        if (sourceProgress.isEmpty()) return

        val restoredSessions = restoredDb.sessionDao().all()
        val targetSessions = targetDb.sessionDao().all()
        val targetSessionIds = targetSessions.mapTo(mutableSetOf()) { PortableRecordValuesV1.canonicalId(it.clientId) }
        val targetSessionByServerId = targetSessions
            .mapNotNull { s -> s.serverId?.let { it to PortableRecordValuesV1.canonicalId(s.clientId) } }
            .toMap()

        val restoredSteps = restoredDb.protocolDao().allWithSectionsAndSteps()
            .flatMap { it.sections }
            .flatMap { it.steps }
        val targetSteps = targetDb.protocolDao().allWithSectionsAndSteps()
            .flatMap { it.sections }
            .flatMap { it.steps }
        val targetStepIds = targetSteps.mapTo(mutableSetOf()) { PortableRecordValuesV1.canonicalId(it.clientId) }
        val targetStepByServerId = targetSteps
            .mapNotNull { s -> s.serverId?.let { it to PortableRecordValuesV1.canonicalId(s.clientId) } }
            .toMap()
        val stepIdMap = buildMap {
            for (step in restoredSteps) {
                val srcKey = PortableRecordValuesV1.canonicalId(step.clientId)
                when {
                    srcKey in targetStepIds -> put(srcKey, srcKey)
                    sharesServer && step.serverId != null -> targetStepByServerId[step.serverId]?.let { put(srcKey, it) }
                }
            }
        }

        val restoredStepReagents = restoredDb.stepReagentDao().all()
        val targetStepReagents = targetDb.stepReagentDao().all()
        val targetReagentIds = targetStepReagents.mapTo(mutableSetOf()) { PortableRecordValuesV1.canonicalId(it.clientId) }
        val targetReagentByServerId = targetStepReagents
            .mapNotNull { sr -> sr.serverId?.let { it to PortableRecordValuesV1.canonicalId(sr.clientId) } }
            .toMap()
        val reagentIdMap = buildMap {
            for (sr in restoredStepReagents) {
                val srcKey = PortableRecordValuesV1.canonicalId(sr.clientId)
                when {
                    srcKey in targetReagentIds -> put(srcKey, srcKey)
                    sharesServer && sr.serverId != null -> targetReagentByServerId[sr.serverId]?.let { put(srcKey, it) }
                }
            }
        }

        val recreatedTargetByOriginal = recreations.associate {
            PortableRecordValuesV1.canonicalId(it.originalSessionClientId) to PortableRecordValuesV1.canonicalId(it.newSessionClientId)
        }

        for (session in restoredSessions) {
            val srcKey = PortableRecordValuesV1.canonicalId(session.clientId)
            val progress = sourceProgress[srcKey] ?: continue
            val mappedSteps = progress.completedStepIds.mapNotNullTo(mutableSetOf()) { stepIdMap[it.lowercase()] }
            val mappedReagents = progress.completedReagentIds.mapNotNullTo(mutableSetOf()) { reagentIdMap[it.lowercase()] }
            if (mappedSteps.isEmpty() && mappedReagents.isEmpty()) continue
            val mappedProgress = BenchSessionChecklistProgress(
                completedStepIds = mappedSteps,
                completedReagentIds = mappedReagents
            )
            val targetIds = buildSet {
                recreatedTargetByOriginal[srcKey]?.takeIf { it in targetSessionIds }?.let(::add)
                if (srcKey in targetSessionIds) add(srcKey)
                if (sharesServer && session.serverId != null) {
                    targetSessionByServerId[session.serverId]?.let(::add)
                }
            }
            for (targetSessionId in targetIds) {
                checklistStore.mergeProgress(targetContextKey, targetSessionId, mappedProgress)
            }
        }
    }
}
