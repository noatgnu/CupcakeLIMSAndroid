package info.proteo.cupcakelims.sync.ui

import info.proteo.cupcakelims.data.sync.OutboxOperationType

internal fun operationLabel(operationType: String): String =
    when (OutboxOperationType.entries.firstOrNull { it.wireValue == operationType }) {
        OutboxOperationType.CREATE_PROTOCOL -> "Create protocol"
        OutboxOperationType.CREATE_SECTION -> "Create section"
        OutboxOperationType.CREATE_STEP -> "Create step"
        OutboxOperationType.CREATE_SESSION -> "Create session"
        OutboxOperationType.CREATE_JOB -> "Create job"
        OutboxOperationType.CREATE_BOOKING -> "Book instrument"
        OutboxOperationType.CREATE_STORED_REAGENT -> "Add stock"
        OutboxOperationType.CREATE_REAGENT_ACTION -> "Record reagent action"
        OutboxOperationType.CREATE_TEXT_ANNOTATION -> "Add note"
        OutboxOperationType.CREATE_FILE_ANNOTATION -> "Upload attachment"
        OutboxOperationType.CREATE_PROJECT -> "Create project"
        OutboxOperationType.CREATE_STEP_REAGENT -> "Attach reagent to step"
        null -> "Pending change"
    }

internal fun statusLabel(status: String, retryCount: Int): String {
    val base = if (status == "failed") "Failed" else "Waiting to sync"
    if (retryCount <= 0) return base
    val plural = if (retryCount == 1) "retry" else "retries"
    return "$base · $retryCount $plural"
}
