package info.proteo.cupcakelims.data.sync

enum class OutboxOperationType(val wireValue: String) {
    CREATE_PROTOCOL("createProtocol"),
    CREATE_SECTION("createSection"),
    CREATE_STEP("createStep"),
    CREATE_SESSION("createSession"),
    CREATE_JOB("createJob"),
    CREATE_BOOKING("createBooking"),
    CREATE_STORED_REAGENT("createStoredReagent"),
    CREATE_REAGENT_ACTION("createReagentAction"),
    CREATE_TEXT_ANNOTATION("createTextAnnotation"),
    CREATE_FILE_ANNOTATION("createFileAnnotation"),
    CREATE_PROJECT("createProject"),
    CREATE_STEP_REAGENT("createStepReagent");

    companion object {
        fun fromWireValue(value: String): OutboxOperationType =
            entries.first { it.wireValue == value }
    }
}
