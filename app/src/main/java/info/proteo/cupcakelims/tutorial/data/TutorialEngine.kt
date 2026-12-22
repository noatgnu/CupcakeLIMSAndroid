package info.proteo.cupcakelims.tutorial.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.core.storage.ActiveContext
import android.database.SQLException
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

data class TutorialUiState(
    val tutorials: List<TutorialDefinition> = emptyList(),
    val activeTutorialId: String? = null,
    val currentStepIndex: Int = 0,
    val completedTutorialIds: Set<String> = emptySet(),
    val stepIndexByTutorial: Map<String, Int> = emptyMap(),
    val completedDialogTutorial: TutorialDefinition? = null,
    val isExploringAfterCompletion: Boolean = false,
    val isTutorialContextActive: Boolean = false
) {
    val activeTutorial: TutorialDefinition?
        get() = activeTutorialId?.let { id -> tutorials.firstOrNull { it.id == id } }

    val currentStep: TutorialStep?
        get() {
            val tutorial = activeTutorial ?: return null
            return tutorial.steps.getOrNull(currentStepIndex)
        }

    val nextUncompletedTutorial: TutorialDefinition?
        get() = tutorials.firstOrNull { it.id !in completedTutorialIds }

    val isShowingOverlay: Boolean
        get() = isTutorialContextActive &&
            activeTutorial != null &&
            currentStep != null &&
            completedDialogTutorial == null &&
            !isExploringAfterCompletion

    fun isCompleted(tutorialId: String): Boolean = tutorialId in completedTutorialIds

    fun savedStepIndex(tutorialId: String): Int? =
        stepIndexByTutorial[tutorialId]?.takeIf { it > 0 }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class TutorialEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val instanceRepository: InstanceRepository,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val benchChecklistStore: BenchChecklistStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val evaluationMutex = Mutex()
    private val progressStore = TutorialProgressStore(context)
    private val visibleScreenCounts = mutableMapOf<String, Int>()
    private var stepBaselineCount: Int? = null

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<TutorialUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            instanceRepository.activeContext.collect { activeContext ->
                val isTutorial = activeContext is ActiveContext.Tutorial
                _uiState.update { state ->
                    if (isTutorial) {
                        state.copy(isTutorialContextActive = true)
                    } else {
                        state.copy(
                            isTutorialContextActive = false,
                            activeTutorialId = null,
                            completedDialogTutorial = null,
                            isExploringAfterCompletion = false
                        )
                    }
                }
            }
        }

        scope.launch {
            instanceRepository.activeContext
                .flatMapLatest { activeContext ->
                    val db = if (activeContext is ActiveContext.Tutorial) tutorialDatabaseOrNull() else null
                    if (db == null) {
                        emptyFlow()
                    } else {
                        merge(
                            db.sessionDao().observeAll().map { Unit },
                            db.stepAnnotationDao().observeAll().map { Unit },
                            db.timeKeeperDao().observeAll().map { Unit },
                            db.reagentActionDao().observeAll().map { Unit },
                            db.storedReagentDao().observeAll().map { Unit },
                            db.projectDao().observeAll().map { Unit },
                            db.jobDao().observeAll().map { Unit },
                            db.protocolDao().observeAll().map { Unit },
                            db.protocolSectionDao().observeAll().map { Unit },
                            db.stepReagentDao().observeAll().map { Unit },
                            db.protocolStepDao().observeAll().map { Unit },
                            db.cachedMetadataTableDao().observeAll().map { Unit },
                            benchChecklistStore.observeContext(TutorialNotebook.attachmentContextKey()).map { Unit }
                        ).catch { }
                    }
                }
                .collect {
                    evaluateNow()
                }
        }
    }

    private fun loadInitialState(): TutorialUiState {
        val tutorials = runCatching { TutorialCatalog.loadBundled(context) }.getOrDefault(emptyList())
        val saved = progressStore.load(tutorials)
        return TutorialUiState(
            tutorials = tutorials,
            completedTutorialIds = saved.completedTutorialIds.toSet(),
            stepIndexByTutorial = saved.stepIndexByTutorial
        )
    }

    suspend fun startOrResume(tutorialId: String) {
        val tutorial = _uiState.value.tutorials.firstOrNull { it.id == tutorialId }
            ?: throw IllegalArgumentException("Unknown tutorial: $tutorialId")
        val currentContext = instanceRepository.activeContext.first()
        if (currentContext !is ActiveContext.Tutorial) {
            instanceRepository.enterTutorial()
            val saved = progressStore.load(_uiState.value.tutorials)
            _uiState.update {
                it.copy(
                    stepIndexByTutorial = saved.stepIndexByTutorial,
                    completedTutorialIds = saved.completedTutorialIds.toSet()
                )
            }
        }
        val state = _uiState.value
        val startIndex = if (tutorialId in state.completedTutorialIds) {
            0
        } else {
            val saved = state.stepIndexByTutorial[tutorialId] ?: 0
            saved.coerceIn(0, (tutorial.steps.size - 1).coerceAtLeast(0))
        }
        val updatedSteps = state.stepIndexByTutorial + (tutorialId to startIndex)
        _uiState.value = state.copy(
            activeTutorialId = tutorialId,
            currentStepIndex = startIndex,
            stepIndexByTutorial = updatedSteps,
            completedDialogTutorial = null,
            isExploringAfterCompletion = false,
            isTutorialContextActive = true
        )
        persistProgress()
        captureBaselineForCurrentStep()
        evaluateNow()
    }

    fun setScreenVisible(screen: String, isVisible: Boolean) {
        synchronized(visibleScreenCounts) {
            val current = visibleScreenCounts[screen] ?: 0
            if (isVisible) {
                visibleScreenCounts[screen] = current + 1
            } else {
                val next = (current - 1).coerceAtLeast(0)
                if (next == 0) {
                    visibleScreenCounts.remove(screen)
                } else {
                    visibleScreenCounts[screen] = next
                }
            }
        }
        scope.launch { evaluateNow() }
    }

    suspend fun evaluateNow() {
        evaluationMutex.withLock {
            while (true) {
                val state = _uiState.value
                if (!state.isTutorialContextActive ||
                    state.completedDialogTutorial != null ||
                    state.isExploringAfterCompletion
                ) {
                    return
                }
                val step = state.currentStep ?: return
                val db = tutorialDatabaseOrNull() ?: return
                val visibleScreens = synchronized(visibleScreenCounts) {
                    visibleScreenCounts.filterValues { it > 0 }.keys.toSet()
                }
                val complete = readingTutorialStore {
                    TutorialCompletionEvaluator.isComplete(
                        completion = step.completion,
                        visibleScreens = visibleScreens,
                        baselineCount = stepBaselineCount,
                        database = db,
                        checklistProgress = benchChecklistStore.currentForContext(TutorialNotebook.attachmentContextKey())
                    )
                } ?: return
                if (!complete) return
                advanceStepLocked()
            }
        }
    }

    fun completeManualStep() {
        scope.launch { completeManualStepNow() }
    }

    suspend fun completeManualStepNow() {
        evaluationMutex.withLock {
            val step = _uiState.value.currentStep ?: return@withLock
            if (step.completion != TutorialCompletion.Manual) return@withLock
            advanceStepLocked()
        }
        evaluateNow()
    }

    fun skipStep() {
        scope.launch { skipStepNow() }
    }

    suspend fun skipStepNow() {
        evaluationMutex.withLock {
            if (_uiState.value.currentStep == null) return@withLock
            advanceStepLocked()
        }
        evaluateNow()
    }

    fun goBack() {
        scope.launch {
            evaluationMutex.withLock {
                val state = _uiState.value
                val tutorial = state.activeTutorial ?: return@withLock
                if (state.currentStepIndex <= 0) return@withLock
                val prev = state.currentStepIndex - 1
                _uiState.value = state.copy(
                    currentStepIndex = prev,
                    stepIndexByTutorial = state.stepIndexByTutorial + (tutorial.id to prev)
                )
                persistProgress()
                captureBaselineForCurrentStep()
            }
        }
    }

    suspend fun finishBackToNotebook(): ActiveContext {
        evaluationMutex.withLock {
            synchronized(visibleScreenCounts) { visibleScreenCounts.clear() }
            stepBaselineCount = null
            _uiState.update {
                it.copy(
                    activeTutorialId = null,
                    completedDialogTutorial = null,
                    isExploringAfterCompletion = false
                )
            }
            persistProgress()
        }
        instanceRepository.exitTutorial()
        return instanceRepository.activeContext.first()
    }

    fun finishKeepExploring() {
        _uiState.update {
            it.copy(
                activeTutorialId = null,
                completedDialogTutorial = null,
                isExploringAfterCompletion = true
            )
        }
        persistProgress()
    }

    suspend fun finishStartNextTutorial() {
        val next = _uiState.value.nextUncompletedTutorial
        if (next == null) {
            finishKeepExploring()
        } else {
            startOrResume(next.id)
        }
    }

    suspend fun exitPartWay(): ActiveContext {
        evaluationMutex.withLock {
            synchronized(visibleScreenCounts) { visibleScreenCounts.clear() }
            stepBaselineCount = null
            _uiState.update {
                it.copy(
                    activeTutorialId = null,
                    completedDialogTutorial = null,
                    isExploringAfterCompletion = false
                )
            }
            persistProgress()
        }
        instanceRepository.exitTutorial()
        return instanceRepository.activeContext.first()
    }

    suspend fun resetAll() {
        val resumeId = if (_uiState.value.isTutorialContextActive) _uiState.value.activeTutorialId else null
        instanceRepository.resetTutorial()
        benchChecklistStore.clearContext(TutorialNotebook.attachmentContextKey())
        progressStore.clear()
        evaluationMutex.withLock {
            val state = _uiState.value
            val validResumeId = resumeId?.takeIf { id -> state.tutorials.any { it.id == id } }
            _uiState.value = state.copy(
                activeTutorialId = validResumeId,
                currentStepIndex = 0,
                completedTutorialIds = emptySet(),
                stepIndexByTutorial = if (validResumeId != null) mapOf(validResumeId to 0) else emptyMap(),
                completedDialogTutorial = null,
                isExploringAfterCompletion = false
            )
            persistProgress()
            captureBaselineForCurrentStep()
        }
        evaluateNow()
    }

    private suspend fun advanceStepLocked() {
        val state = _uiState.value
        val tutorial = state.activeTutorial ?: return
        if (state.currentStepIndex + 1 < tutorial.steps.size) {
            val nextIndex = state.currentStepIndex + 1
            _uiState.value = state.copy(
                currentStepIndex = nextIndex,
                stepIndexByTutorial = state.stepIndexByTutorial + (tutorial.id to nextIndex)
            )
            persistProgress()
            captureBaselineForCurrentStep()
        } else {
            _uiState.value = state.copy(
                completedTutorialIds = state.completedTutorialIds + tutorial.id,
                stepIndexByTutorial = state.stepIndexByTutorial - tutorial.id,
                completedDialogTutorial = tutorial
            )
            stepBaselineCount = null
            persistProgress()
        }
    }

    private suspend fun captureBaselineForCurrentStep() {
        val step = _uiState.value.currentStep
        if (step == null || step.completion !is TutorialCompletion.RecordCount) {
            stepBaselineCount = null
            return
        }
        val db = tutorialDatabaseOrNull()
        stepBaselineCount = db?.let {
            readingTutorialStore {
                TutorialCompletionEvaluator.countMatching(
                    entity = step.completion.entity,
                    whereConditions = step.completion.whereConditions,
                    database = it,
                    checklistProgress = benchChecklistStore.currentForContext(TutorialNotebook.attachmentContextKey())
                )
            }
        }
    }

    private fun tutorialDatabaseOrNull(): CupcakeDatabase? =
        if (instanceRepository.isTutorialActive()) databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY) else null

    private suspend fun <T> readingTutorialStore(read: suspend () -> T): T? =
        try {
            read()
        } catch (_: IllegalStateException) {
            null
        } catch (_: SQLException) {
            null
        }

    private fun persistProgress() {
        val state = _uiState.value
        progressStore.save(
            TutorialProgress(
                activeTutorialId = state.activeTutorialId,
                stepIndexByTutorial = state.stepIndexByTutorial,
                completedTutorialIds = state.completedTutorialIds.sorted()
            ),
            state.tutorials
        )
    }
}
