package info.proteo.cupcakelims.bench

import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.bench.data.BenchWakeWordTarBz2Extractor
import info.proteo.cupcakelims.bench.data.BenchWakeWordTokenizer
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class BenchWakeWordTest {
    @Test
    fun tokenizesHeyCupcakeAgainstGigaSpeechVocab() {
        val tokensTxt = """
            <blk> 0
            ▁HE 49
            Y 12
            ▁C 30
            U 31
            P 32
            CA 33
            KE 214
        """.trimIndent()
        val vocab = BenchWakeWordTokenizer.loadVocab(tokensTxt)
        val tokenized = BenchWakeWordTokenizer.tokenize("Hey, Cupcake!", vocab)
        assertEquals("▁HE Y ▁C U P CA KE", tokenized)
    }

    @Test
    fun buildsKeywordsFileWithSensitivityThresholds() {
        val vocab = setOf("▁HE", "Y", "▁C", "U", "P", "CA", "KE")
        val content = BenchWakeWordTokenizer.buildKeywordsFileContent(
            phrases = listOf("Hey Cupcake"),
            vocab = vocab,
            sensitivity = BenchWakeWordSensitivity.NOISY_LAB
        )
        assertEquals("▁HE Y ▁C U P CA KE :1.20 #0.35 @HEY CUPCAKE\n", content)
    }

    @Test
    fun extractsRequestedFilesFromTarStream() {
        val payload = "hello tokens\n".toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream()
        TarArchiveOutputStream(baos).use { tar ->
            val entry = TarArchiveEntry("model-dir/tokens.txt")
            entry.size = payload.size.toLong()
            tar.putArchiveEntry(entry)
            tar.write(payload)
            tar.closeArchiveEntry()
        }
        val destDir = Files.createTempDirectory("cupcake_kws_test_").toFile()
        try {
            BenchWakeWordTarBz2Extractor.extractFilesFromTarStream(
                tarStream = ByteArrayInputStream(baos.toByteArray()),
                matchingBasenames = setOf("tokens.txt"),
                destinationDir = destDir
            )
            assertEquals("hello tokens\n", File(destDir, "tokens.txt").readText(Charsets.UTF_8))
        } finally {
            destDir.deleteRecursively()
        }
    }
}
