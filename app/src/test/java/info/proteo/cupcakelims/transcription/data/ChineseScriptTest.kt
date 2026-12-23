package info.proteo.cupcakelims.transcription.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ChineseScriptTest {
    private val convert: (String) -> String? = { it.replace("離心", "离心") }

    @Test
    fun onlySimplifiedChineseRecordingsAreConverted() {
        assertEquals("离心10分钟", ChineseScript.simplified("離心10分钟", "zh-Hans", convert))
        assertEquals("离心", ChineseScript.simplified("離心", "zh-CN", convert))
        assertEquals("離心", ChineseScript.simplified("離心", "zh-Hant", convert))
        assertEquals("遠心分離", ChineseScript.simplified("遠心分離", "ja-JP", convert))
    }

    @Test
    fun aMissingConverterKeepsTheOriginalText() {
        assertEquals("離心", ChineseScript.simplified("離心", "zh-Hans") { null })
    }
}
