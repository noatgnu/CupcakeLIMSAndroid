package info.proteo.cupcakelims.asynctask.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableValidationReportTest {
    @Test
    fun parsesColumnIssueWithCodeLevelAndSuggestion() {
        val issue = ValidationIssue.parse(
            "[Column 'assay name'] Required column 'assay name' is missing from the SDRF file (MISSING_REQUIRED_COLUMN) [ERROR]\n" +
                "  → Suggestion: Add the column 'assay name' to your SDRF file with appropriate values",
            "ms-proteomics"
        )

        assertEquals("ms-proteomics", issue.schema)
        assertEquals("assay name", issue.column)
        assertNull(issue.row)
        assertEquals("Required column 'assay name' is missing from the SDRF file", issue.message)
        assertEquals("MISSING_REQUIRED_COLUMN", issue.code)
        assertEquals("ERROR", issue.level)
        assertEquals("Add the column 'assay name' to your SDRF file with appropriate values", issue.suggestion)
    }

    @Test
    fun parsesRowColumnValueAndSchemaPrefix() {
        val issue = ValidationIssue.parse(
            "[cell-lines] [Row 3, Column 'characteristics[cell line]'] Value: \"HEp3\" Term not found in CLO (ONTOLOGY_TERM_NOT_FOUND) [WARNING]"
        )

        assertEquals("cell-lines", issue.schema)
        assertEquals(3, issue.row)
        assertEquals("characteristics[cell line]", issue.column)
        assertEquals("HEp3", issue.value)
        assertEquals("Term not found in CLO", issue.message)
        assertEquals("WARNING", issue.level)
        assertEquals("Row 3, characteristics[cell line]", issue.location)
    }

    @Test
    fun keepsPlainMessagesWhole() {
        val issue = ValidationIssue.parse("Schema 'default' not found: Schema 'default' not found in registry")

        assertNull(issue.schema)
        assertNull(issue.code)
        assertNull(issue.level)
        assertEquals("Schema 'default' not found: Schema 'default' not found in registry", issue.message)
    }

    @Test
    fun buildsReportFromTaskResult() {
        val result = Json.parseToJsonElement(
            """
            {
              "errors": ["[ms-proteomics] SDRF has 4 columns but requires at least 12 (INSUFFICIENT_COLUMNS) [ERROR]"],
              "success": false,
              "summary": {"total_schemas": 2, "failed_schemas": 1, "passed_schemas": 1},
              "warnings": [],
              "schema_results": [
                {"errors": ["SDRF has 4 columns but requires at least 12 (INSUFFICIENT_COLUMNS) [ERROR]"], "success": false, "warnings": [], "schema_name": "ms-proteomics"},
                {"errors": [], "success": true, "warnings": ["[Column 'characteristics[cell line]'] Value looks unusual [WARNING]"], "schema_name": "cell-lines"}
              ],
              "metadata_table_name": "HEp-3 validation probe",
              "validation_timestamp": "2026-12-29T16:25:23.051678+00:00"
            }
            """.trimIndent()
        )

        val report = TableValidationReport.from(result)!!

        assertFalse(report.success)
        assertEquals(2, report.totalSchemas)
        assertEquals(1, report.passedSchemas)
        assertEquals(1, report.errorCount)
        assertEquals(1, report.warningCount)
        assertTrue(report.generalErrors.isEmpty())
        assertEquals("INSUFFICIENT_COLUMNS", report.schemas[0].errors[0].code)
        assertEquals("characteristics[cell line]", report.schemas[1].warnings[0].column)
        assertEquals("HEp-3 validation probe", report.tableName)
    }

    @Test
    fun usesTopLevelErrorsWhenNoSchemaResults() {
        val result = Json.parseToJsonElement("""{"success": false, "errors": ["Validation failed: no columns"], "warnings": []}""")

        val report = TableValidationReport.from(result)!!

        assertEquals(1, report.generalErrors.size)
        assertEquals(1, report.errorCount)
    }
}
