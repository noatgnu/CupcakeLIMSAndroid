package info.proteo.cupcakelims.tutorial.data

import android.content.Context
import android.database.SQLException
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.core.storage.ActiveContext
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
    val activeResolvedTutorial: TutorialDefinition? = null,
    val currentStepIndex: Int = 0,
    val completedTutorialIds: Set<String> = emptySet(),
    val stepIdByTutorial: Map<String, String> = emptyMap(),
    val completedDialogTutorial: TutorialDefinition? = null,
    val isExploringAfterCompletion: Boolean = false,
    val isTutorialContextActive: Boolean = false
) {
    val activeTutorial: TutorialDefinition?
        get() = activeResolvedTutorial
            ?: activeTutorialId?.let { id -> tutorials.firstOrNull { it.id == id } }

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

    fun savedStepIndex(tutorialId: String): Int? {
        val stepId = stepIdByTutorial[tutorialId] ?: return null
        val tutorial = tutorials.firstOrNull { it.id == tutorialId } ?: return null
        val index = tutorial.steps.indexOfFirst { it.id == stepId }
        return index.takeIf { it > 0 }
    }
}

internal object TutorialProgressMapping {
    fun stepIdsFromRawIndices(
        rawIndices: Map<String, Int>,
        rawTutorials: List<TutorialDefinition>
    ): Map<String, String> = buildMap {
        for (tutorial in rawTutorials) {
            val index = rawIndices[tutorial.id] ?: continue
            val step = tutorial.steps.getOrNull(index) ?: continue
            put(tutorial.id, step.id)
        }
    }

    fun rawIndicesFromStepIds(
        stepIds: Map<String, String>,
        rawTutorials: List<TutorialDefinition>
    ): Map<String, Int> = buildMap {
        for (tutorial in rawTutorials) {
            val stepId = stepIds[tutorial.id] ?: continue
            val index = tutorial.steps.indexOfFirst { it.id == stepId }
            if (index >= 0) put(tutorial.id, index)
        }
    }

    fun resolveStartIndex(
        tutorialId: String,
        resolved: TutorialDefinition,
        completedTutorialIds: Set<String>,
        stepIdByTutorial: Map<String, String>
    ): Int {
        if (tutorialId in completedTutorialIds) return 0
        val savedStepId = stepIdByTutorial[tutorialId] ?: return 0
        val resolvedIndex = resolved.steps.indexOfFirst { it.id == savedStepId }
        return if (resolvedIndex >= 0) resolvedIndex else 0
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class TutorialEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val instanceRepository: InstanceRepository,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val benchChecklistStore: BenchChecklistStore,
    private val capabilityProvider: AndroidTutorialCapabilityProvider
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val evaluationMutex = Mutex()
    private val progressStore = TutorialProgressStore(context)
    private val visibleScreenCounts = mutableMapOf<String, Int>()
    private var stepBaselineCount: Int? = null
    private val tokenFallbacks: Map<String, String> =
        runCatching { TutorialCatalog.loadIndex(context).tokenFallbacks }.getOrDefault(emptyMap())
    private val rawTutorials: List<TutorialDefinition> =
        runCatching { TutorialCatalog.loadBundled(context) }.getOrDefault(emptyList())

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
                            activeResolvedTutorial = null,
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
        val snapshot = capabilityProvider.capture(tokenFallbacks)
        val resolvedCatalog = resolveCatalog(rawTutorials, snapshot)
        val saved = progressStore.load(rawTutorials)
        return TutorialUiState(
            tutorials = resolvedCatalog,
            completedTutorialIds = saved.completedTutorialIds.toSet(),
            stepIdByTutorial = TutorialProgressMapping.stepIdsFromRawIndices(
                saved.stepIndexByTutorial,
                rawTutorials
            )
        )
    }

    fun refreshCatalog() {
        val snapshot = capabilityProvider.capture(tokenFallbacks)
        val resolvedCatalog = resolveCatalog(rawTutorials, snapshot)
        _uiState.update { it.copy(tutorials = resolvedCatalog) }
    }

    suspend fun startOrResume(tutorialId: String) {
        val runSnapshot = capabilityProvider.capture(tokenFallbacks)
        val rawTutorial = rawTutorials.firstOrNull { it.id == tutorialId }
            ?: throw IllegalArgumentException("Unknown tutorial: $tutorialId")
        val resolved = resolveSingle(rawTutorial, runSnapshot)
            ?: throw IllegalArgumentException("Tutorial is unavailable on this device: $tutorialId")
        val resolvedCatalog = resolveCatalog(rawTutorials, runSnapshot)
        val currentContext = instanceRepository.activeContext.first()
        if (currentContext !is ActiveContext.Tutorial) {
            instanceRepository.enterTutorial()
            val saved = progressStore.load(rawTutorials)
            _uiState.update {
                it.copy(
                    tutorials = resolvedCatalog,
                    stepIdByTutorial = TutorialProgressMapping.stepIdsFromRawIndices(
                        saved.stepIndexByTutorial,
                        rawTutorials
                    ),
                    completedTutorialIds = saved.completedTutorialIds.toSet()
                )
            }
        } else {
            _uiState.update { it.copy(tutorials = resolvedCatalog) }
        }
        val state = _uiState.value
        val startIndex = TutorialProgressMapping.resolveStartIndex(
            tutorialId = tutorialId,
            resolved = resolved,
            completedTutorialIds = state.completedTutorialIds,
            stepIdByTutorial = state.stepIdByTutorial
        )
        val updatedSteps = resolved.steps.getOrNull(startIndex)?.let { step ->
            state.stepIdByTutorial + (tutorialId to step.id)
        } ?: state.stepIdByTutorial
        _uiState.value = state.copy(
            tutorials = resolvedCatalog,
            activeTutorialId = tutorialId,
            activeResolvedTutorial = resolved,
            currentStepIndex = startIndex,
            stepIdByTutorial = updatedSteps,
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
                val prevStepId = tutorial.steps[prev].id
                _uiState.value = state.copy(
                    currentStepIndex = prev,
                    stepIdByTutorial = state.stepIdByTutorial + (tutorial.id to prevStepId)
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
                    activeResolvedTutorial = null,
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
                activeResolvedTutorial = null,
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
                    activeResolvedTutorial = null,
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
            val runSnapshot = capabilityProvider.capture(tokenFallbacks)
            val resolvedCatalog = resolveCatalog(rawTutorials, runSnapshot)
            val resumedResolved = resumeId?.let { id ->
                rawTutorials.firstOrNull { it.id == id }?.let { resolveSingle(it, runSnapshot) }
            }
            val validResumeId = resumedResolved?.id
            val firstStepMap = resumedResolved?.steps?.firstOrNull()?.let { step ->
                mapOf(resumedResolved.id to step.id)
            } ?: emptyMap()
            _uiState.value = _uiState.value.copy(
                tutorials = resolvedCatalog,
                activeTutorialId = validResumeId,
                activeResolvedTutorial = resumedResolved,
                currentStepIndex = 0,
                completedTutorialIds = emptySet(),
                stepIdByTutorial = firstStepMap,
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
            val nextStepId = tutorial.steps[nextIndex].id
            _uiState.value = state.copy(
                currentStepIndex = nextIndex,
                stepIdByTutorial = state.stepIdByTutorial + (tutorial.id to nextStepId)
            )
            persistProgress()
            captureBaselineForCurrentStep()
        } else {
            _uiState.value = state.copy(
                completedTutorialIds = state.completedTutorialIds + tutorial.id,
                stepIdByTutorial = state.stepIdByTutorial - tutorial.id,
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
                stepIndexByTutorial = TutorialProgressMapping.rawIndicesFromStepIds(
                    state.stepIdByTutorial,
                    rawTutorials
                ),
                completedTutorialIds = state.completedTutorialIds.sorted()
            ),
            rawTutorials
        )
    }

    companion object {
        fun resolveSingle(
            tutorial: TutorialDefinition,
            snapshot: TutorialRuntimeSnapshot
        ): TutorialDefinition? {
            val resolved = TutorialResolver.resolve(
                tutorial = tutorial,
                targetId = snapshot.targetId,
                runtimeCapabilities = snapshot.runtimeCapabilities
            ) ?: return null
            return TutorialResolver.applyTokens(resolved, snapshot)
        }

        fun resolveCatalog(
            tutorials: List<TutorialDefinition>,
            snapshot: TutorialRuntimeSnapshot
        ): List<TutorialDefinition> = tutorials.mapNotNull { resolveSingle(it, snapshot) }
    }
}
