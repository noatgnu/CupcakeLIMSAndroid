package info.proteo.cupcakelims.storage.data

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MlKitBarcodeScanner @Inject constructor() : BarcodeScanner {
    override val isAvailable: Boolean = true

    @OptIn(ExperimentalGetImage::class)
    override fun createAnalyzer(onBarcodesDetected: (List<String>) -> Unit): BarcodeAnalyzerHandle {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        val client = BarcodeScanning.getClient(options)
        val imageAnalyzer = ImageAnalysis.Analyzer { imageProxy ->
            val mediaImage = imageProxy.image
            if (mediaImage == null) {
                imageProxy.close()
                return@Analyzer
            }
            val inputImage = InputImage.fromMediaImage(
                mediaImage,
                imageProxy.imageInfo.rotationDegrees
            )
            client.process(inputImage)
                .addOnSuccessListener { barcodes ->
                    val payloads = barcodes.mapNotNull { it.rawValue?.takeIf(String::isNotBlank) }
                    if (payloads.isNotEmpty()) {
                        onBarcodesDetected(payloads)
                    }
                }
                .addOnCompleteListener {
                    imageProxy.close()
                }
        }
        return object : BarcodeAnalyzerHandle {
            override val analyzer: ImageAnalysis.Analyzer = imageAnalyzer
            override fun close() {
                client.close()
            }
        }
    }
}
