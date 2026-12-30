package info.proteo.cupcakelims.storage.data

import androidx.camera.core.ImageAnalysis
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

interface BarcodeAnalyzerHandle : AutoCloseable {
    val analyzer: ImageAnalysis.Analyzer
    override fun close()
}

interface BarcodeScanner {
    val isAvailable: Boolean
    fun createAnalyzer(onBarcodesDetected: (List<String>) -> Unit): BarcodeAnalyzerHandle
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface BarcodeScannerEntryPoint {
    fun barcodeScanner(): BarcodeScanner
}
