package info.proteo.cupcakelims.metadata.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataEditorEngineTest {
    @Test
    fun enforcesLockedReadonlyHiddenAndStaffOnlyRules() {
        assertTrue(MetadataEditorEngine.canEditCell(true, false, true, false, false, false, false))
        assertFalse(MetadataEditorEngine.canEditCell(true, true, true, false, false, false, true))
        assertFalse(MetadataEditorEngine.canEditCell(true, false, true, true, false, false, true))
        assertFalse(MetadataEditorEngine.canEditCell(true, false, true, false, true, false, true))
        assertFalse(MetadataEditorEngine.canEditCell(true, false, true, false, false, true, false))
        assertTrue(MetadataEditorEngine.canEditCell(true, false, true, false, false, true, true))
    }

    @Test
    fun validatesSelectNumberWithUnitPatternSemverAndOntology() {
        val selectRules = MetadataEditorColumnRules(
            inputType = "select",
            possibleDefaultValues = listOf("male", "female")
        )
        assertNull(MetadataEditorEngine.validateValue("female", selectRules))
        assertNull(MetadataEditorEngine.validateValue("not applicable", selectRules))
        assertNotNull(MetadataEditorEngine.validateValue("other", selectRules))

        val unitRules = MetadataEditorColumnRules(
            inputType = "number_with_unit",
            units = listOf("mg", "ug")
        )
        assertNull(MetadataEditorEngine.validateValue("10 mg", unitRules))
        assertNull(MetadataEditorEngine.validateValue("2.5ug", unitRules))
        assertNotNull(MetadataEditorEngine.validateValue("10 kg", unitRules))
        assertNotNull(MetadataEditorEngine.validateValue("abc", unitRules))

        val patternRules = MetadataEditorColumnRules(
            inputType = "pattern",
            customPattern = """^S-\d{3}$"""
        )
        assertNull(MetadataEditorEngine.validateValue("S-001", patternRules))
        assertNotNull(MetadataEditorEngine.validateValue("BAD", patternRules))

        val semverRules = MetadataEditorColumnRules(inputType = "semver")
        assertNull(MetadataEditorEngine.validateValue("1.2.3", semverRules))
        assertNotNull(MetadataEditorEngine.validateValue("v1", semverRules))

        val ontologyRules = MetadataEditorColumnRules(
            ontologyType = "species",
            ontologyOptions = listOf("species"),
            inputType = "ontology"
        )
        assertNull(MetadataEditorEngine.validateValue("Homo sapiens", ontologyRules) { term, _ -> term == "Homo sapiens" })
        assertNotNull(MetadataEditorEngine.validateValue("Unknown", ontologyRules) { term, _ -> term == "Homo sapiens" })
    }

    @Test
    fun buildsValueGroupsAndCollapsesAllUniqueColumns() {
        val groupedColumn = MetadataColumnDto(
            id = 1L,
            name = "characteristics[organism]",
            type = "characteristics",
            columnPosition = 0,
            value = "Homo sapiens",
            mandatory = true,
            modifiers = listOf(MetadataColumnModifierDto(samples = "25-48", value = "Mus musculus"))
        )
        val summary = MetadataEditorEngine.buildGroups(
            column = groupedColumn,
            sampleCount = 48,
            canEdit = true,
            isPendingSync = false,
            hasSyncConflict = false,
            rules = MetadataEditorColumnRules.from(groupedColumn)
        )
        assertFalse(summary.isCollapsedUniquePerSample)
        assertEquals(2, summary.groups.size)
        assertEquals("Homo sapiens, samples 1 to 24", summary.groups[0].summaryLine)
        assertEquals("Mus musculus, samples 25 to 48", summary.groups[1].summaryLine)

        val uniqueColumn = MetadataColumnDto(
            id = 2L,
            name = "source name",
            type = "special",
            columnPosition = 1,
            value = null,
            modifiers = listOf(
                MetadataColumnModifierDto(samples = "1", value = "S1"),
                MetadataColumnModifierDto(samples = "2", value = "S2"),
                MetadataColumnModifierDto(samples = "3", value = "S3")
            )
        )
        val uniqueSummary = MetadataEditorEngine.buildGroups(
            column = uniqueColumn,
            sampleCount = 3,
            canEdit = true,
            isPendingSync = false,
            hasSyncConflict = false,
            rules = MetadataEditorColumnRules.from(uniqueColumn)
        )
        assertTrue(uniqueSummary.isCollapsedUniquePerSample)
        assertEquals("3 different values", uniqueSummary.collapsedLabel)
    }

    @Test
    fun flagsRequiredEmptyInvalidAndSyncConflictInNeedsAttentionAndAccessibilitySummary() {
        val column = MetadataColumnDto(
            id = 5L,
            name = "characteristics[organism]",
            type = "characteristics",
            columnPosition = 0,
            value = null,
            mandatory = true,
            modifiers = listOf(MetadataColumnModifierDto(samples = "1-2", value = "Homo sapiens"))
        )
        val summary = MetadataEditorEngine.buildGroups(
            column = column,
            sampleCount = 4,
            canEdit = true,
            isPendingSync = false,
            hasSyncConflict = false,
            rules = MetadataEditorColumnRules.from(column)
        )
        assertTrue(summary.needsAttention)
        assertEquals(2, summary.filledCount)
        assertEquals(2, summary.emptyRequiredCount)
        assertEquals("Organism: 4 samples, 2 filled, 2 required empty", summary.accessibilitySummary("Organism", 4))

        val conflictEval = MetadataEditorEngine.evaluateCell(
            value = "Homo sapiens",
            mandatory = false,
            hidden = false,
            canEdit = true,
            isPendingSync = false,
            hasSyncConflict = true,
            rules = MetadataEditorColumnRules.from(column)
        )
        assertEquals(MetadataCellVisualState.SYNC_CONFLICT, conflictEval.state)
        assertTrue(conflictEval.needsAttention)
    }

    @Test
    fun validatesRealTemplateAccessionSemverAndSpecialValues() {
        fun rules(validators: List<MetadataValidatorSpec>, input: String?) =
            MetadataEditorColumnRules(inputType = input, validators = validators)
        val biosample = rules(listOf(MetadataValidatorSpec(type = "accession", format = "biosample")), "accession")
        assertNull(MetadataEditorEngine.validateValue("SAMN12345678", biosample))
        assertNull(MetadataEditorEngine.validateValue("SAMEA12345678", biosample))
        assertNotNull(MetadataEditorEngine.validateValue("PXD000001", biosample))

        val cellosaurus = rules(listOf(MetadataValidatorSpec(type = "accession", format = "cellosaurus")), "accession")
        assertNull(MetadataEditorEngine.validateValue("CVCL_0030", cellosaurus))
        assertNotNull(MetadataEditorEngine.validateValue("HeLa", cellosaurus))

        val metagenome = rules(listOf(MetadataValidatorSpec(type = "accession", prefix = "[A-Z]+")), "accession")
        assertNull(MetadataEditorEngine.validateValue("MGYA00001234", metagenome))
        assertNull(MetadataEditorEngine.validateValue("SRP123456", metagenome))
        assertNotNull(MetadataEditorEngine.validateValue("mgya-1", metagenome))

        val unknownFormat = rules(listOf(MetadataValidatorSpec(type = "accession", format = "ena_run")), "accession")
        assertNull(MetadataEditorEngine.validateValue("ERR000001", unknownFormat))

        val sdrfVersion = rules(listOf(MetadataValidatorSpec(type = "semver", prefix = "v")), "semver")
        assertNull(MetadataEditorEngine.validateValue("v1.1.0", sdrfVersion))
        assertNull(MetadataEditorEngine.validateValue("v2.0.0-dev", sdrfVersion))
        assertNull(MetadataEditorEngine.validateValue("1.1.0", sdrfVersion))
        assertNotNull(MetadataEditorEngine.validateValue("version one", sdrfVersion))

        val cellIdentifier = MetadataEditorColumnRules(
            customPattern = "^\\d+$",
            customSpecialValues = listOf("carrier", "reference", "empty")
        )
        assertNull(MetadataEditorEngine.validateValue("12", cellIdentifier))
        assertNull(MetadataEditorEngine.validateValue("reference", cellIdentifier))
        assertNotNull(MetadataEditorEngine.validateValue("abc", cellIdentifier))
    }

    @Test
    fun perCellPendingScopeMarksOnlyEditedSamplesAndOntologyLookupFlagsInvalidCells() {
        val col = MetadataColumnDto(
            id = 99L,
            name = "characteristics[organism]",
            type = "characteristics",
            value = "Homo sapiens",
            modifiers = listOf(MetadataColumnModifierDto(samples = "3", value = "UnknownCreature")),
            ontologyType = "species"
        )
        val rules = MetadataEditorColumnRules(ontologyType = "species")
        val scope = MetadataPendingColumnScope.Samples(setOf(2))
        val lookup: (String, List<String>) -> Boolean = { value, _ -> value == "Homo sapiens" }

        val evals = MetadataEditorEngine.evaluateColumn(
            column = col,
            sampleCount = 4,
            canEdit = true,
            pendingScope = scope,
            hasSyncConflict = false,
            rules = rules,
            ontologyLookup = lookup
        )
        assertEquals(MetadataCellVisualState.FILLED, evals[1]?.state)
        assertEquals(MetadataCellVisualState.WAITING_TO_SYNC, evals[2]?.state)
        assertEquals(MetadataCellVisualState.INVALID, evals[3]?.state)
        assertEquals(MetadataCellVisualState.FILLED, evals[4]?.state)

        val summary = MetadataEditorEngine.buildGroups(
            column = col,
            sampleCount = 4,
            canEdit = true,
            pendingScope = scope,
            hasSyncConflict = false,
            rules = rules,
            ontologyLookup = lookup
        )
        assertEquals(1, summary.waitingToSyncCount)
        assertEquals(2, summary.filledCount)
        assertEquals(1, summary.invalidCount)
        assertTrue(summary.needsAttention)
        assertEquals(3, summary.groups.size)
    }
}
