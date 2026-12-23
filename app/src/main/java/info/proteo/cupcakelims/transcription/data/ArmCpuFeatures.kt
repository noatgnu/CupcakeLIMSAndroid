package info.proteo.cupcakelims.transcription.data

import android.os.Build
import java.io.File

object ArmCpuFeatures {
    private const val CPU_INFO_PATH = "/proc/cpuinfo"

    fun supportsDotProdAndFp16(cpuInfo: String? = readCpuInfo(), abis: List<String> = Build.SUPPORTED_ABIS.toList()): Boolean {
        if (abis.firstOrNull() != "arm64-v8a" || cpuInfo == null) return false
        val featureLines = cpuInfo.lineSequence()
            .filter { it.trimStart().startsWith("Features", ignoreCase = true) }
            .map { line -> line.substringAfter(':').trim().split(Regex("\\s+")).toSet() }
            .toList()
        if (featureLines.isEmpty()) return false
        return featureLines.all { features ->
            "asimddp" in features && ("fphp" in features || "asimdhp" in features)
        }
    }

    private fun readCpuInfo(): String? = runCatching { File(CPU_INFO_PATH).readText() }.getOrNull()
}
