package info.proteo.cupcakelims.metadata.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ColumnOverrideMappingTest {
    private val suggestion = columnOverrideJson.decodeFromString(
        ColumnOverrideSuggestion.serializer(),
        """
        {"fileHeaders": [{"fileColIndex": 0, "header": "source name"}, {"fileColIndex": 1, "header": "characteristics[organism]"}, {"fileColIndex": 2, "header": "comment[instrument]"}],
         "tableColumns": [{"columnId": 1652, "columnName": "source name", "columnPosition": 0}, {"columnId": 1653, "columnName": "characteristics[organism]", "columnPosition": 1}],
         "suggestedMapping": [{"fileColIndex": 0, "columnId": 1652}, {"fileColIndex": 1, "columnId": 1653}, {"fileColIndex": 2, "columnId": null}],
         "fileRowCount": 2, "tableSampleCount": 2}
        """.trimIndent()
    )

    @Test
    fun readsTheServerSuggestion() {
        val mapping = ColumnOverrideMapping.from(suggestion)

        assertEquals(ColumnOverrideChoice.Existing(1652), mapping.choiceFor(0))
        assertEquals(ColumnOverrideChoice.CreateNew, mapping.choiceFor(2))
        assertEquals(3, mapping.mappedCount)
        assertEquals(1, mapping.newColumnCount)
    }

    @Test
    fun wireFormatKeepsCamelCaseLeavesOutIgnoredColumnsAndSendsNullForNewOnes() {
        val mapping = ColumnOverrideMapping.from(suggestion).with(0, ColumnOverrideChoice.Ignore)

        assertEquals(
            """[{"fileColIndex":1,"columnId":1653},{"fileColIndex":2,"columnId":null}]""",
            mapping.toWire()
        )
    }

    @Test
    fun mappingTwoFileColumnsToOneTableColumnKeepsOnlyTheLatest() {
        val mapping = ColumnOverrideMapping.from(suggestion).with(2, ColumnOverrideChoice.Existing(1653))

        assertEquals(ColumnOverrideChoice.Ignore, mapping.choiceFor(1))
        assertEquals(ColumnOverrideChoice.Existing(1653), mapping.choiceFor(2))
    }

    @Test
    fun suggestedColumnsTheTableNoLongerHasAreIgnored() {
        val stale = suggestion.copy(suggestedMapping = listOf(ColumnOverrideMappingEntry(0, 9999)))

        assertEquals(ColumnOverrideChoice.Ignore, ColumnOverrideMapping.from(stale).choiceFor(0))
    }
}
