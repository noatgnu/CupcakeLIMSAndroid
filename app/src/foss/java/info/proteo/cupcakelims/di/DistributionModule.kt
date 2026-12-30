package info.proteo.cupcakelims.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import info.proteo.cupcakelims.bench.data.BenchOCREngine
import info.proteo.cupcakelims.bench.data.OcrTextBackend
import info.proteo.cupcakelims.bench.data.OnDeviceLanguageModel
import info.proteo.cupcakelims.bench.data.StubOnDeviceLanguageModel
import info.proteo.cupcakelims.bench.data.StubWakeWordDetector
import info.proteo.cupcakelims.bench.data.TesseractOcrBackend
import info.proteo.cupcakelims.bench.data.TextRecognizer
import info.proteo.cupcakelims.bench.data.WakeWordDetector
import info.proteo.cupcakelims.storage.data.BarcodeScanner
import info.proteo.cupcakelims.storage.data.ZxingBarcodeScanner
import info.proteo.cupcakelims.transcription.data.StubTranslator
import info.proteo.cupcakelims.transcription.data.Translator
import info.proteo.cupcakelims.wear.StubWatchSync
import info.proteo.cupcakelims.wear.WatchSync

@Module
@InstallIn(SingletonComponent::class)
abstract class DistributionModule {
    @Binds
    abstract fun bindBarcodeScanner(impl: ZxingBarcodeScanner): BarcodeScanner

    @Binds
    abstract fun bindOcrTextBackend(impl: TesseractOcrBackend): OcrTextBackend

    @Binds
    abstract fun bindTextRecognizer(impl: BenchOCREngine): TextRecognizer

    @Binds
    abstract fun bindTranslator(impl: StubTranslator): Translator

    @Binds
    abstract fun bindWatchSync(impl: StubWatchSync): WatchSync

    @Binds
    abstract fun bindOnDeviceLanguageModel(impl: StubOnDeviceLanguageModel): OnDeviceLanguageModel

    @Binds
    abstract fun bindWakeWordDetector(impl: StubWakeWordDetector): WakeWordDetector
}
