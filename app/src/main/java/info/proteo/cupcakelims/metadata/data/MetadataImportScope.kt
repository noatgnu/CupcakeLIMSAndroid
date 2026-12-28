package info.proteo.cupcakelims.metadata.data

enum class MetadataImportScope(val wireValue: String, val label: String) {
    USER_METADATA("user_metadata", "User Columns Only"),
    STAFF_METADATA("staff_metadata", "Staff Columns Only"),
    BOTH("both", "All Columns");

    companion object {
        fun effective(selected: MetadataImportScope, canImportStaffColumns: Boolean): MetadataImportScope =
            if (canImportStaffColumns) selected else USER_METADATA
    }
}
