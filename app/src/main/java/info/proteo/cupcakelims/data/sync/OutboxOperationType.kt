package info.proteo.cupcakelims.data.sync

enum class OutboxOperationType(val wireValue: String) {
    CREATE_PROTOCOL("createProtocol"),
    CREATE_SECTION("createSection"),
    CREATE_STEP("createStep"),
    CREATE_SESSION("createSession"),
    CREATE_JOB("createJob"),
    CREATE_BOOKING("createBooking"),
    CREATE_STORED_REAGENT("createStoredReagent"),
    UPDATE_STORED_REAGENT("updateStoredReagent"),
    DELETE_STORED_REAGENT("deleteStoredReagent"),
    UPDATE_STORAGE_LOCATION_ACCESS("updateStorageLocationAccess"),
    CREATE_REAGENT_ACTION("createReagentAction"),
    CREATE_TEXT_ANNOTATION("createTextAnnotation"),
    CREATE_FILE_ANNOTATION("createFileAnnotation"),
    CREATE_PROJECT("createProject"),
    CREATE_STEP_REAGENT("createStepReagent"),
    SYNC_TIME_KEEPER_ACTION("syncTimeKeeperAction"),
    CREATE_FAVOURITE_METADATA_OPTION("createFavouriteMetadataOption"),
    DELETE_FAVOURITE_METADATA_OPTION("deleteFavouriteMetadataOption"),
    UPDATE_METADATA_COLUMN_VALUE("updateMetadataColumnValue"),
    BULK_UPDATE_METADATA_COLUMN_VALUES("bulkUpdateMetadataColumnValues"),
    ADD_METADATA_COLUMN("addMetadataColumn"),
    CREATE_SESSION_TEXT_ANNOTATION("createSessionTextAnnotation"),
    SET_SESSION_ANNOTATION_METADATA_VALUE("setSessionAnnotationMetadataValue"),
    CREATE_TRANSCRIPTION_TERM("createTranscriptionTerm"),
    UPDATE_TRANSCRIPTION_TERM("updateTranscriptionTerm"),
    DELETE_TRANSCRIPTION_TERM("deleteTranscriptionTerm"),
    UPDATE_ANNOTATION_TRANSCRIPTION("updateAnnotationTranscription"),
    REQUEST_SERVER_TRANSCRIPTION("requestServerTranscription"),
    CREATE_JOB_TEXT_NOTE("createInstrumentJobTextNote"),
    CREATE_JOB_FILE_NOTE("createInstrumentJobFileNote"),
    UPDATE_JOB_NOTE_TRANSCRIPTION("updateInstrumentJobNoteTranscription"),
    REQUEST_JOB_NOTE_TRANSCRIPTION("requestInstrumentJobNoteTranscription"),
    ATTACH_LOCAL_SDRF_TO_JOB("attachLocalSdrfToJob");

    companion object {
        fun fromWireValue(value: String): OutboxOperationType =
            entries.first { it.wireValue == value }
    }
}
