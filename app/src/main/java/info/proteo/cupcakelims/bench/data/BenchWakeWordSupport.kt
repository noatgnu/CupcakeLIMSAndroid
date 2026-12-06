package info.proteo.cupcakelims.bench.data

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale

enum class BenchWakeWordSensitivity(
    val wireValue: String,
    val label: String,
    val keywordsScore: Float,
    val keywordsThreshold: Float
) {
    QUIET_ROOM("quietRoom", "Quiet Room", 2.0f, 0.20f),
    NORMAL_LAB("normalLab", "Normal Lab", 1.5f, 0.25f),
    NOISY_LAB("noisyLab", "Noisy Fume Hood", 1.2f, 0.35f);

    companion object {
        fun fromWireValue(value: String?): BenchWakeWordSensitivity =
            entries.firstOrNull { it.wireValue == value } ?: NORMAL_LAB
    }
}

object BenchWakeWordTokenizer {
    fun loadVocab(tokensText: String): Set<String> =
        tokensText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { it.split(Regex("\\s+")).firstOrNull() }
            .toSet()

    fun normalizePhrase(phrase: String): String {
        val sb = StringBuilder(phrase.length)
        for (ch in phrase.uppercase(Locale.US)) {
            if (ch in 'A'..'Z') sb.append(ch) else sb.append(' ')
        }
        return sb.toString().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }

    fun tokenize(phrase: String, vocab: Set<String>): String {
        val normalized = normalizePhrase(phrase)
        if (normalized.isEmpty()) return ""
        val out = mutableListOf<String>()
        for (word in normalized.split(' ')) {
            val s = "▁$word"
            var index = 0
            while (index < s.length) {
                var matched: String? = null
                var end = s.length
                while (end > index) {
                    val candidate = s.substring(index, end)
                    if (vocab.contains(candidate)) {
                        matched = candidate
                        break
                    }
                    end -= 1
                }
                if (matched != null) {
                    out.add(matched)
                    index = end
                } else {
                    index += 1
                }
            }
        }
        return out.joinToString(" ")
    }

    fun buildKeywordsFileContent(
        phrases: List<String>,
        vocab: Set<String>,
        sensitivity: BenchWakeWordSensitivity
    ): String {
        val score = String.format(Locale.US, "%.2f", sensitivity.keywordsScore)
        val threshold = String.format(Locale.US, "%.2f", sensitivity.keywordsThreshold)
        val lines = mutableListOf<String>()
        for (raw in phrases) {
            val normalized = normalizePhrase(raw)
            if (normalized.isEmpty()) continue
            val tokenized = tokenize(normalized, vocab)
            if (tokenized.isEmpty()) continue
            lines.add("$tokenized :$score #$threshold @$normalized")
        }
        return if (lines.isEmpty()) "" else lines.joinToString("\n") + "\n"
    }
}

object BenchWakeWordTarBz2Extractor {
    fun extractFilesFromTarStream(
        tarStream: InputStream,
        matchingBasenames: Set<String>,
        destinationDir: File
    ) {
        destinationDir.mkdirs()
        val extracted = mutableSetOf<String>()
        TarArchiveInputStream(tarStream).use { tar ->
            while (true) {
                val entry = tar.nextEntry ?: break
                if (entry.isDirectory) continue
                val basename = File(entry.name).name
                if (matchingBasenames.contains(basename)) {
                    val tempFile = File(destinationDir, "$basename.part")
                    val finalFile = File(destinationDir, basename)
                    FileOutputStream(tempFile).use { out ->
                        tar.copyTo(out)
                    }
                    if (finalFile.exists()) finalFile.delete()
                    check(tempFile.renameTo(finalFile)) { "Could not move $basename into place." }
                    extracted.add(basename)
                }
            }
        }
        val missing = matchingBasenames - extracted
        require(missing.isEmpty()) {
            "Wake-word archive was missing required files: ${missing.sorted().joinToString(", ")}"
        }
    }

    fun extractFilesFromTarBz2(
        archiveFile: File,
        matchingBasenames: Set<String>,
        destinationDir: File
    ) {
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                BZip2CompressorInputStream(bis).use { bzip ->
                    extractFilesFromTarStream(bzip, matchingBasenames, destinationDir)
                }
            }
        }
    }
}
