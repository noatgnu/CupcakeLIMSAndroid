package info.proteo.cupcakelims.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import info.proteo.cupcakelims.bench.data.BenchOCREngine
import info.proteo.cupcakelims.bench.data.BenchSLMEngine
import info.proteo.cupcakelims.bench.data.BenchWakeWordEngine
import info.proteo.cupcakelims.bench.data.MlKitOcrBackend
import info.proteo.cupcakelims.bench.data.OcrTextBackend
import info.proteo.cupcakelims.bench.data.OnDeviceLanguageModel
import info.proteo.cupcakelims.bench.data.TextRecognizer
import info.proteo.cupcakelims.bench.data.WakeWordDetector
import info.proteo.cupcakelims.storage.data.BarcodeScanner
import info.proteo.cupcakelims.storage.data.MlKitBarcodeScanner
import info.proteo.cupcakelims.transcription.data.OnDeviceTranslator
import info.proteo.cupcakelims.transcription.data.Translator
import info.proteo.cupcakelims.wear.WatchSync
import info.proteo.cupcakelims.wear.WearBenchSyncManager

@Module
@InstallIn(SingletonComponent::class)
abstract class DistributionModule {
    @Binds
    abstract fun bindBarcodeScanner(impl: MlKitBarcodeScanner): BarcodeScanner

    @Binds
    abstract fun bindOcrTextBackend(impl: MlKitOcrBackend): OcrTextBackend

    @Binds
    abstract fun bindTextRecognizer(impl: BenchOCREngine): TextRecognizer

    @Binds
    abstract fun bindTranslator(impl: OnDeviceTranslator): Translator

    @Binds
    abstract fun bindWatchSync(impl: WearBenchSyncManager): WatchSync

    @Binds
    abstract fun bindOnDeviceLanguageModel(impl: BenchSLMEngine): OnDeviceLanguageModel

    @Binds
    abstract fun bindWakeWordDetector(impl: BenchWakeWordEngine): WakeWordDetector
}
