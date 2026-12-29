package info.proteo.cupcakelims.metadata.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MetadataColumnSettingsDraftTest {

    private val column = MetadataColumnDto(
        id = 12,
        name = "characteristics[organism]",
        type = "characteristics",
        mandatory = true,
        staffOnly = true,
        ontologyType = "species"
    )

    @Test
    fun `draft starts from the column and sends every field`() {
        val draft = MetadataColumnSettingsDraft.from(column).copy(name = "  characteristics[organism part] ", ontologyType = " ", readonly = true)

        assertEquals(
            UpdateMetadataColumnSettingsRequest(
                name = "characteristics[organism part]",
                type = "characteristics",
                mandatory = true,
                hidden = false,
                readonly = true,
                staffOnly = true,
                ontologyType = ""
            ),
            draft.toRequest()
        )
    }

    @Test
    fun `an unusual type stays selectable and a blank name cannot be saved`() {
        val draft = MetadataColumnSettingsDraft.from(column.copy(type = "assay name"))
        assertEquals(MetadataColumnSettingsDraft.COLUMN_TYPES + "assay name", draft.typeOptions)
        assertEquals(MetadataColumnSettingsDraft.COLUMN_TYPES, draft.copy(type = "comment").typeOptions)
        assertFalse(draft.copy(name = "  ").canSave)
    }
}
