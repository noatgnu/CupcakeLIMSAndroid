package info.proteo.cupcakelims.transcription.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArmCpuFeaturesTest {
    private val arm64 = listOf("arm64-v8a", "armeabi-v7a")

    @Test
    fun allCoresWithDotProdAndHalfPrecisionUseFastLibrary() {
        val cpuInfo = """
            processor : 0
            Features : fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm lrcpc dcpop asimddp
            processor : 1
            Features : fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm lrcpc dcpop asimddp
        """.trimIndent()
        assertTrue(ArmCpuFeatures.supportsDotProdAndFp16(cpuInfo, arm64))
    }

    @Test
    fun armV80CoresUseBaselineLibrary() {
        val cpuInfo = "processor : 0\nFeatures : fp asimd evtstrm aes pmull sha1 sha2 crc32 cpuid"
        assertFalse(ArmCpuFeatures.supportsDotProdAndFp16(cpuInfo, arm64))
    }

    @Test
    fun mixedCoresUseBaselineLibrary() {
        val cpuInfo = """
            processor : 0
            Features : fp asimd fphp asimdhp asimddp
            processor : 1
            Features : fp asimd
        """.trimIndent()
        assertFalse(ArmCpuFeatures.supportsDotProdAndFp16(cpuInfo, arm64))
    }

    @Test
    fun x86UsesBaselineLibrary() {
        assertFalse(ArmCpuFeatures.supportsDotProdAndFp16("Features : asimddp fphp", listOf("x86_64")))
    }

    @Test
    fun missingCpuInfoUsesBaselineLibrary() {
        assertFalse(ArmCpuFeatures.supportsDotProdAndFp16(null, arm64))
    }
}
