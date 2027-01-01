package info.proteo.cupcakelims.job.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.network.NotificationSocket
import info.proteo.cupcakelims.core.network.TranscriptionEvent
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.job.data.JobNoteEntity
import info.proteo.cupcakelims.job.data.JobNoteRole
import info.proteo.cupcakelims.job.data.JobNotesRepository
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.transcription.data.DictationTermContext
import info.proteo.cupcakelims.transcription.data.TranscriptionCoordinator
import info.proteo.cupcakelims.transcription.data.RecordingTranslation
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobEntity
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobRequest
import info.proteo.cupcakelims.transcription.queue.TranscriptionQueue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = JobNotesViewModel.Factory::class)
class JobNotesViewModel @AssistedInject constructor(
    @Assisted val jobClientId: String,
    instanceRepository: InstanceRepository,
    jobRepository: JobRepository,
    databaseProvider: CupcakeDatabaseProvider,
    notificationSocket: NotificationSocket,
    transcriptionStore: TranscriptionStore,
    private val repository: JobNotesRepository,
    private val transcriptionCoordinator: TranscriptionCoordinator,
    private val transcriptionQueue: TranscriptionQueue,
    private val sessionRepository: SessionRepository,
    private val recordingTranslation: RecordingTranslation
) : ViewModel() {

    val translationAvailable: Boolean
        get() = recordingTranslation.isAvailable

    @AssistedFactory
    interface Factory {
        fun create(jobClientId: String): JobNotesViewModel
    }

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.Eagerly, instanceRepository.currentContext())

    private val instanceId: String? get() = activeContext.value.instanceIdOrNull()

    val job: StateFlow<JobEntity?> = activeContext
        .flatMapLatest { ctx -> jobRepository.observeJob(ctx.instanceIdOrNull(), jobClientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val notes: StateFlow<List<JobNoteEntity>> = activeContext
        .flatMapLatest { ctx -> repository.observeNotes(ctx.instanceIdOrNull(), jobClientId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val account: StateFlow<InstanceMetadataEntity?> = activeContext
        .flatMapLatest { ctx -> databaseProvider.databaseFor(ctx.instanceIdOrNull()).instanceMetadataDao().observe() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val transcriptionJobs: StateFlow<Map<String, TranscriptionJobEntity>> = activeContext
        .flatMapLatest { ctx -> transcriptionQueue.observe(ctx.instanceIdOrNull()) }
        .map { jobs -> jobs.associateBy { it.annotationClientId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val transcribingAnnotationIds: StateFlow<Set<Long>> = activeContext
        .flatMapLatest { ctx -> notificationSocket.transcriptionEvents(ctx.instanceIdOrNull()) }
        .scan(emptySet<Long>()) { inFlight, event ->
            when (event) {
                is TranscriptionEvent.Started -> inFlight + event.annotationServerId
                is TranscriptionEvent.Completed, is TranscriptionEvent.Failed -> {
                    viewModelScope.launch { runCatching { repository.refreshTranscription(instanceId, event.annotationServerId) } }
                    inFlight - event.annotationServerId
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val spokenLanguage: StateFlow<String> = transcriptionStore.spokenLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "en-US")

    var postingRole by mutableStateOf(JobNoteRole.STAFF)
    var showsCrossedOut by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    var isShowingTextDialog by mutableStateOf(false)
        private set
    var noteText by mutableStateOf("")
    var isShowingAudioDialog by mutableStateOf(false)
        private set
    var isShowingSketchDialog by mutableStateOf(false)
        private set
    var isShowingVideoRecorder by mutableStateOf(false)
        private set
    var audioTranscribesOnDevice by mutableStateOf(false)
        private set
    var notePendingDelete by mutableStateOf<JobNoteEntity?>(null)
    var isSaving by mutableStateOf(false)
        private set
    var retranscribingClientId by mutableStateOf<String?>(null)
        private set

    fun refresh() {
        viewModelScope.launch {
            repository.refresh(instanceId, jobClientId).onFailure { error ->
                if (error !is ApiError.Transport) errorMessage = message(error)
            }
        }
    }

    fun isOwner(job: JobEntity, account: InstanceMetadataEntity?): Boolean =
        job.isLocallyAuthored || (account?.username != null && job.ownerUsername == account.username)

    fun isAssignedStaff(job: JobEntity, account: InstanceMetadataEntity?): Boolean =
        account?.username != null && job.staffUsernames.contains(account.username)

    fun runsJob(job: JobEntity, account: InstanceMetadataEntity?): Boolean =
        isAssignedStaff(job, account) || job.canEditStaffOnlyColumns

    fun canAdd(job: JobEntity, account: InstanceMetadataEntity?): Boolean =
        account?.username != null && (isOwner(job, account) || runsJob(job, account))

    fun effectiveRole(job: JobEntity, account: InstanceMetadataEntity?): JobNoteRole? {
        val owner = isOwner(job, account)
        val runs = runsJob(job, account)
        return when {
            owner && runs -> postingRole
            runs -> JobNoteRole.STAFF
            owner -> JobNoteRole.USER
            else -> null
        }
    }

    fun canRetranscribe(note: JobNoteEntity, account: InstanceMetadataEntity?): Boolean =
        note.serverId != null && note.annotationType in setOf("audio", "video") &&
            (account?.isStaff == true || (note.canEdit && !note.transcribed))

    fun openTextDialog() {
        noteText = ""
        isShowingTextDialog = true
    }

    fun dismissTextDialog() {
        isShowingTextDialog = false
    }

    fun openAudioDialog() {
        isShowingAudioDialog = true
        viewModelScope.launch { audioTranscribesOnDevice = transcriptionCoordinator.supportsSelectedLanguageOnDevice() }
    }

    fun dismissAudioDialog() {
        isShowingAudioDialog = false
    }

    fun openSketchDialog() {
        isShowingSketchDialog = true
    }

    fun dismissSketchDialog() {
        isShowingSketchDialog = false
    }

    fun openVideoRecorder() {
        isShowingVideoRecorder = true
    }

    fun dismissVideoRecorder() {
        isShowingVideoRecorder = false
    }

    private fun currentRole(): JobNoteRole? {
        val current = job.value ?: return null
        return effectiveRole(current, account.value)
    }

    private fun termContext(): DictationTermContext =
        DictationTermContext(projectServerIds = setOfNotNull(job.value?.projectId))

    fun saveText() {
        val text = noteText.trim()
        if (text.isEmpty()) return
        isShowingTextDialog = false
        launchSave { repository.addTextNote(instanceId, jobClientId, text, currentRole()) }
    }

    fun savePhoto(bytes: ByteArray) {
        launchSave { repository.addFileNote(instanceId, jobClientId, bytes, "jpg", "image", currentRole()) }
    }

    fun saveSketch(bytes: ByteArray) {
        isShowingSketchDialog = false
        launchSave { repository.addFileNote(instanceId, jobClientId, bytes, "json", "sketch", currentRole()) }
    }

    fun savePickedVideo(bytes: ByteArray, fileExtension: String) {
        launchSave { repository.addFileNote(instanceId, jobClientId, bytes, fileExtension, "video", currentRole()) }
    }

    fun saveRecordedVideo(bytes: ByteArray) {
        isShowingVideoRecorder = false
        launchSave {
            val instance = instanceId
            val snapshot = transcriptionCoordinator.snapshot(emptyList(), termContext())
            val videoFile = File.createTempFile("job_note_video_", ".mp4")
            try {
                videoFile.writeBytes(bytes)
                repository.addFileNote(
                    instance, jobClientId, bytes, "mp4", "video", currentRole(),
                    onPersisted = { noteClientId ->
                        if (snapshot != null) {
                            transcriptionQueue.enqueue(
                                instance, noteClientId, videoFile,
                                TranscriptionJobRequest(snapshot, translateToEnglish = false, clipDurationSeconds = 0.0)
                            )
                        }
                    }
                )
            } finally {
                videoFile.delete()
            }
        }
    }

    fun saveAudio(audioFile: File, clipDuration: Double, translateToEnglish: Boolean) {
        isShowingAudioDialog = false
        launchSave {
            val instance = instanceId
            val snapshot = transcriptionCoordinator.snapshot(emptyList(), termContext())
            try {
                repository.addFileNote(
                    instance, jobClientId, audioFile.readBytes(), "m4a", "audio", currentRole(),
                    onPersisted = { noteClientId ->
                        if (snapshot != null) {
                            transcriptionQueue.enqueue(
                                instance, noteClientId, audioFile,
                                TranscriptionJobRequest(snapshot, translateToEnglish && recordingTranslation.isAvailable, clipDuration)
                            )
                        }
                    }
                )
            } finally {
                audioFile.delete()
            }
        }
    }

    private fun launchSave(block: suspend () -> Result<String>) {
        viewModelScope.launch {
            isSaving = true
            val result = block()
            isSaving = false
            result.onFailure { error -> errorMessage = message(error) }
        }
    }

    fun toggleScratched(note: JobNoteEntity) {
        viewModelScope.launch {
            repository.setScratched(instanceId, note.clientId, !note.scratched).onFailure { errorMessage = message(it) }
        }
    }

    fun retranscribe(note: JobNoteEntity) {
        retranscribingClientId = note.clientId
        viewModelScope.launch {
            repository.retranscribe(instanceId, note.clientId).onFailure { errorMessage = message(it) }
            retranscribingClientId = null
        }
    }

    fun cancelDeviceTranscription(note: JobNoteEntity) {
        viewModelScope.launch {
            if (transcriptionQueue.remove(instanceId, note.clientId)) {
                repository.requestServerTranscription(instanceId, note.clientId).onFailure { errorMessage = message(it) }
            }
        }
    }

    fun confirmDelete() {
        val note = notePendingDelete ?: return
        notePendingDelete = null
        viewModelScope.launch {
            repository.delete(instanceId, note.clientId).onFailure { errorMessage = message(it) }
        }
    }

    var sketchPreview by mutableStateOf<String?>(null)
        private set
    var sketchPreviewErrorMessage by mutableStateOf<String?>(null)
        private set

    fun viewSketch(fileUrl: String) {
        viewModelScope.launch {
            sketchPreviewErrorMessage = null
            sessionRepository.fetchSketchData(fileUrl).fold(
                onSuccess = { sketchPreview = it },
                onFailure = { sketchPreviewErrorMessage = message(it) }
            )
        }
    }

    fun dismissSketchPreview() {
        sketchPreview = null
        sketchPreviewErrorMessage = null
    }

    fun localFile(note: JobNoteEntity): File? = repository.localFile(instanceId, note)

    private fun message(error: Throwable): String? = (error as? ApiError)?.userFacingMessage ?: error.message
}
