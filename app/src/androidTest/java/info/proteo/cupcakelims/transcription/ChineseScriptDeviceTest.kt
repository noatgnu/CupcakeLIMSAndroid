package info.proteo.cupcakelims.transcription

import androidx.test.ext.junit.runners.AndroidJUnit4
import info.proteo.cupcakelims.transcription.data.ChineseScript
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChineseScriptDeviceTest {
    @Test
    fun traditionalWhisperOutputBecomesSimplifiedOnTheDevice() {
        assertEquals(
            "将裂解液在4摄氏度下离心10分钟,然后把上清液放在冰上。",
            ChineseScript.simplified("將裂解液在4攝氏度下離心10分鐘,然後把上清液放在冰上。", "zh-Hans")
        )
        assertEquals("敲除细胞中的RAB8A条带较弱", ChineseScript.simplified("敲除細胞中的RAB8A條帶較弱", "zh-Hans"))
    }
}
