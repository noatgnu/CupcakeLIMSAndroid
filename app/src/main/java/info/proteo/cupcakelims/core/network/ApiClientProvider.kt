package info.proteo.cupcakelims.core.network

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import info.proteo.cupcakelims.access.data.AccessApi
import info.proteo.cupcakelims.asynctask.data.AsyncTaskApi
import info.proteo.cupcakelims.auth.data.AuthApi
import info.proteo.cupcakelims.data.backup.BackupReplayApi
import info.proteo.cupcakelims.instrument.data.InstrumentApi
import info.proteo.cupcakelims.instrument.data.InstrumentManagementApi
import info.proteo.cupcakelims.job.data.JobApi
import info.proteo.cupcakelims.notification.data.SystemNotificationApi
import info.proteo.cupcakelims.project.data.ProjectApi
import info.proteo.cupcakelims.labgroup.data.LabGroupApi
import info.proteo.cupcakelims.metadata.data.MetadataApi
import info.proteo.cupcakelims.ontology.data.OntologyApi
import info.proteo.cupcakelims.protocol.data.ProtocolApi
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIOApi
import info.proteo.cupcakelims.vocabulary.data.VocabularyApi
import info.proteo.cupcakelims.session.data.AnnotationFolderApi
import info.proteo.cupcakelims.session.data.SessionApi
import info.proteo.cupcakelims.storage.data.ReagentApi
import info.proteo.cupcakelims.storage.data.StorageLocationApi
import info.proteo.cupcakelims.transcription.data.TranscriptionTermApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ApiClientProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private var cachedBaseUrl: String? = null
    private var cachedRetrofit: Retrofit? = null

    private fun retrofitFor(baseUrl: String): Retrofit {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val existing = cachedRetrofit
        if (existing != null && normalized == cachedBaseUrl) return existing

        val retrofit = Retrofit.Builder()
            .baseUrl(normalized)
            .callFactory(IdempotencyKey.callFactory(okHttpClient))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        cachedRetrofit = retrofit
        cachedBaseUrl = normalized
        return retrofit
    }

    fun authApi(baseUrl: String): AuthApi = retrofitFor(baseUrl).create(AuthApi::class.java)

    fun backupReplayApi(baseUrl: String): BackupReplayApi = retrofitFor(baseUrl).create(BackupReplayApi::class.java)

    fun protocolApi(baseUrl: String): ProtocolApi = retrofitFor(baseUrl).create(ProtocolApi::class.java)

    fun sessionApi(baseUrl: String): SessionApi = retrofitFor(baseUrl).create(SessionApi::class.java)

    fun jobApi(baseUrl: String): JobApi = retrofitFor(baseUrl).create(JobApi::class.java)

    fun projectApi(baseUrl: String): ProjectApi = retrofitFor(baseUrl).create(ProjectApi::class.java)

    fun labGroupApi(baseUrl: String): LabGroupApi = retrofitFor(baseUrl).create(LabGroupApi::class.java)

    fun instrumentApi(baseUrl: String): InstrumentApi = retrofitFor(baseUrl).create(InstrumentApi::class.java)
    fun instrumentManagementApi(baseUrl: String): InstrumentManagementApi = retrofitFor(baseUrl).create(InstrumentManagementApi::class.java)

    fun storageLocationApi(baseUrl: String): StorageLocationApi = retrofitFor(baseUrl).create(StorageLocationApi::class.java)

    fun reagentApi(baseUrl: String): ReagentApi = retrofitFor(baseUrl).create(ReagentApi::class.java)

    fun metadataApi(baseUrl: String): MetadataApi = retrofitFor(baseUrl).create(MetadataApi::class.java)

    fun transcriptionTermApi(baseUrl: String): TranscriptionTermApi = retrofitFor(baseUrl).create(TranscriptionTermApi::class.java)

    fun asyncTaskApi(baseUrl: String): AsyncTaskApi = retrofitFor(baseUrl).create(AsyncTaskApi::class.java)

    fun accessApi(baseUrl: String): AccessApi = retrofitFor(baseUrl).create(AccessApi::class.java)

    fun ontologyApi(baseUrl: String): OntologyApi = retrofitFor(baseUrl).create(OntologyApi::class.java)

    fun annotationFolderApi(baseUrl: String): AnnotationFolderApi = retrofitFor(baseUrl).create(AnnotationFolderApi::class.java)

    fun protocolsIOApi(baseUrl: String): ProtocolsIOApi = retrofitFor(baseUrl).create(ProtocolsIOApi::class.java)

    fun vocabularyApi(baseUrl: String): VocabularyApi = retrofitFor(baseUrl).create(VocabularyApi::class.java)

    fun systemNotificationApi(baseUrl: String): SystemNotificationApi = retrofitFor(baseUrl).create(SystemNotificationApi::class.java)
}
