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
        OutboxOperationType.UPDATE_STORED_REAGENT -> "Update reagent"
        OutboxOperationType.DELETE_STORED_REAGENT -> "Delete stored reagent"
        OutboxOperationType.UPDATE_STORAGE_LOCATION_ACCESS -> "Update storage access"
        OutboxOperationType.CREATE_REAGENT_ACTION -> "Record reagent action"
        OutboxOperationType.CREATE_TEXT_ANNOTATION -> "Add note"
        OutboxOperationType.CREATE_FILE_ANNOTATION -> "Upload attachment"
        OutboxOperationType.CREATE_PROJECT -> "Create project"
        OutboxOperationType.CREATE_STEP_REAGENT -> "Attach reagent to step"
        OutboxOperationType.SYNC_TIME_KEEPER_ACTION -> "Sync timer"
        OutboxOperationType.CREATE_FAVOURITE_METADATA_OPTION -> "Save favourite metadata value"
        OutboxOperationType.DELETE_FAVOURITE_METADATA_OPTION -> "Delete favourite metadata value"
        OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE -> "Update metadata value"
        OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES -> "Update metadata values"
        OutboxOperationType.ADD_METADATA_COLUMN -> "Add metadata column"
        OutboxOperationType.CREATE_SESSION_TEXT_ANNOTATION -> "Add session note"
        OutboxOperationType.SET_SESSION_ANNOTATION_METADATA_VALUE -> "Set bench value"
        OutboxOperationType.CREATE_TRANSCRIPTION_TERM -> "Add dictation term"
        OutboxOperationType.UPDATE_TRANSCRIPTION_TERM -> "Edit dictation term"
        OutboxOperationType.DELETE_TRANSCRIPTION_TERM -> "Remove dictation term"
        OutboxOperationType.UPDATE_ANNOTATION_TRANSCRIPTION -> "Save transcript"
        OutboxOperationType.REQUEST_SERVER_TRANSCRIPTION -> "Request server transcription"
        OutboxOperationType.CREATE_JOB_TEXT_NOTE -> "Add job note"
        OutboxOperationType.CREATE_JOB_FILE_NOTE -> "Upload job note file"
        OutboxOperationType.UPDATE_JOB_NOTE_TRANSCRIPTION -> "Save job note transcript"
        OutboxOperationType.REQUEST_JOB_NOTE_TRANSCRIPTION -> "Request job note transcription"
        OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB -> "Attach SDRF to job"
        null -> "Pending change"
    }

internal fun statusLabel(status: String, retryCount: Int): String {
    val base = when (status) {
        "conflict" -> "Conflict with server"
        "rejected" -> "Rejected by the server"
        "failed" -> "Failed"
        else -> "Waiting to sync"
    }
    if (retryCount <= 0) return base
    val plural = if (retryCount == 1) "retry" else "retries"
    return "$base · $retryCount $plural"
}
