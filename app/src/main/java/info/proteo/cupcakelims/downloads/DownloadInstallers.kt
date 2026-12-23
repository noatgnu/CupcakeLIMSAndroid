package info.proteo.cupcakelims.downloads

import info.proteo.cupcakelims.bench.data.BenchSLMModelStore
import info.proteo.cupcakelims.bench.data.BenchWakeWordModelStore
import info.proteo.cupcakelims.ontology.data.OntologyBundleStore
import info.proteo.cupcakelims.transcription.data.WhisperModelStore
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadInstallers @Inject constructor(
    private val whisperModelStore: WhisperModelStore,
    private val slmModelStore: BenchSLMModelStore,
    private val wakeWordModelStore: BenchWakeWordModelStore,
    private val ontologyBundleStore: OntologyBundleStore
) {
    suspend fun install(request: DownloadRequest, file: File) {
        when (request.kind) {
            DownloadKind.WHISPER_MODEL -> whisperModelStore.install(request.target, file)
            DownloadKind.SLM_MODEL -> slmModelStore.install(file)
            DownloadKind.WAKE_WORD_MODEL -> wakeWordModelStore.install(file)
            DownloadKind.ONTOLOGY_BUNDLE -> ontologyBundleStore.install(request.target, file)
        }
    }
}
