package info.proteo.cupcakelims.tutorial

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.bench.data.BenchOCRTextBox
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.bench.data.OcrTextBackend
import info.proteo.cupcakelims.core.network.ForceOfflineController
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import info.proteo.cupcakelims.transcription.data.Translator
import info.proteo.cupcakelims.transcription.data.WhisperModelStore
import info.proteo.cupcakelims.tutorial.data.AndroidTutorialCapabilityProvider
import info.proteo.cupcakelims.tutorial.data.TutorialCatalog
import info.proteo.cupcakelims.tutorial.data.TutorialCompletion
import info.proteo.cupcakelims.tutorial.data.TutorialCompletionEvaluator
import info.proteo.cupcakelims.tutorial.data.TutorialEngine
import info.proteo.cupcakelims.tutorial.data.TutorialFieldValue
import info.proteo.cupcakelims.tutorial.data.TutorialPredicate
import info.proteo.cupcakelims.tutorial.data.TutorialProgressStore
import info.proteo.cupcakelims.wear.WatchSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TutorialEngineTest {

    private lateinit var context: Context
    private lateinit var knownInstanceStore: KnownInstanceStore
    private lateinit var databaseProvider: CupcakeDatabaseProvider
    private lateinit var secureTokenStore: SecureTokenStore
    private lateinit var pendingStorage: PendingAnnotationFileStorage
    private lateinit var forceOfflineController: ForceOfflineController
    private lateinit var instanceRepository: InstanceRepository
    private val createdInstanceIds = mutableListOf<String>()

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        val json = Json { ignoreUnknownKeys = true }
        knownInstanceStore = KnownInstanceStore(context, json)
        databaseProvider = CupcakeDatabaseProvider(context)
        secureTokenStore = SecureTokenStore(context)
        pendingStorage = PendingAnnotationFileStorage(context)
        forceOfflineController = ForceOfflineController()
        instanceRepository = InstanceRepository(
            context = context,
            knownInstanceStore = knownInstanceStore,
            databaseProvider = databaseProvider,
            secureTokenStore = secureTokenStore,
            pendingAnnotationFileStorage = pendingStorage,
            forceOfflineController = forceOfflineController,
            benchChecklistStore = BenchChecklistStore(context)
        )
        TutorialNotebook.clearProgress(context)
        databaseProvider.deleteNotebookFiles(TutorialNotebook.STORAGE_KEY)
        pendingStorage.removeContext(TutorialNotebook.attachmentContextKey())
    }

    @After
    fun tearDown() = runBlocking {
        if (knownInstanceStore.isTutorialActive()) {
            instanceRepository.exitTutorial()
        }
        TutorialNotebook.clearProgress(context)
        databaseProvider.deleteNotebookFiles(TutorialNotebook.STORAGE_KEY)
        pendingStorage.removeContext(TutorialNotebook.attachmentContextKey())
        for (id in createdInstanceIds) {
            databaseProvider.deleteNotebookFiles(id)
            pendingStorage.removeContext(PendingAnnotationFileStorage.contextKey(id))
            knownInstanceStore.remove(id)
        }
        createdInstanceIds.clear()
        knownInstanceStore.clearActive()
    }

    @Test
    fun loadsAllBundledTutorialsFromAssets() {
        val tutorials = TutorialCatalog.loadBundled(context)
        assertEquals(
            listOf(
                "find-your-way-around",
                "back-up-your-notebook",
                "run-a-session",
                "active-timers",
                "lab-annotations",
                "rich-media-notes",
                "author-a-protocol",
                "template-reagents",
                "edit-a-protocol",
                "use-a-reagent",
                "manage-inventory",
                "scan-a-reagent",
                "bench-mode",
                "bench-mode-commands",
                "accessible-bench",
                "explore-instruments",
                "project-and-job",
                "describe-job-samples"
            ),
            tutorials.map { it.id }
        )
    }

    @Test
    fun migratesLegacyProgressUsingFrozenOrderAndChecksCompletedVersions() {
        val files = File(context.cacheDir, "tutorial-progress-${UUID.randomUUID()}").apply { mkdirs() }
        val legacyContext = object : ContextWrapper(context) {
            override fun getFilesDir(): File = files
        }
        val legacyOrder = listOf("run-a-session", "use-a-reagent", "project-and-job")
        val tutorials = TutorialCatalog.loadBundled(legacyContext).sortedBy { tutorial ->
            legacyOrder.indexOf(tutorial.id).takeIf { it >= 0 } ?: legacyOrder.size
        }
        val first = tutorials[0]
        val second = tutorials[1]
        val reordered = first.copy(steps = first.steps.reversed())
        val prefs = context.getSharedPreferences(TutorialNotebook.PROGRESS_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString("progress_v1", """
            {
              "activeTutorialId": "${first.id}",
              "stepIndexByTutorial": {"${first.id}": 1},
              "completedTutorialIds": ["${second.id}", "${tutorials[2].id}"]
            }
        """.trimIndent()).apply()
        try {
            val store = TutorialProgressStore(legacyContext)
            val migrated = store.load(listOf(reordered, second, tutorials[2]))
            assertEquals(first.steps.size - 2, migrated.stepIndexByTutorial[first.id])
            assertEquals(listOf(second.id, tutorials[2].id), migrated.completedTutorialIds)
            val resumed = store.load(listOf(reordered, second.copy(version = second.version + 1), tutorials[2]))
            assertEquals(migrated.stepIndexByTutorial, resumed.stepIndexByTutorial)
            assertEquals(listOf(tutorials[2].id), resumed.completedTutorialIds)
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun evaluatesAllFiveCompletionKindsAgainstInMemoryDatabase() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, CupcakeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val screenCompletion = TutorialCompletion.ScreenVisible("protocolList")
            assertFalse(TutorialCompletionEvaluator.isComplete(screenCompletion, emptySet(), null, db))
            assertTrue(TutorialCompletionEvaluator.isComplete(screenCompletion, setOf("protocolList"), null, db))

            val stepId = "11111111-0002-4000-8000-000000010002"
            val sessionId = UUID.randomUUID().toString()
            val protocolId = "11111111-0000-4000-8000-000000000001"
            val recordExistsCompletion = TutorialCompletion.RecordExists(
                entity = "time_keepers",
                whereConditions = mapOf(
                    "stepId" to TutorialPredicate.Equals(TutorialFieldValue.StringValue(stepId)),
                    "started" to TutorialPredicate.Equals(TutorialFieldValue.BoolValue(true))
                )
            )
            assertFalse(TutorialCompletionEvaluator.isComplete(recordExistsCompletion, emptySet(), null, db))

            val tkId = UUID.randomUUID().toString()
            db.timeKeeperDao().upsert(
                TimeKeeperEntity(
                    clientId = tkId,
                    sessionClientId = sessionId,
                    stepClientId = stepId,
                    started = true,
                    currentDuration = 14400,
                    originalDuration = 14400
                )
            )
            assertTrue(TutorialCompletionEvaluator.isComplete(recordExistsCompletion, emptySet(), null, db))

            val countCompletion = TutorialCompletion.RecordCount(
                entity = "sessions",
                whereConditions = mapOf("protocolIds" to TutorialPredicate.Contains(protocolId)),
                delta = 1
            )
            val baseline = TutorialCompletionEvaluator.countMatching(
                "sessions",
                countCompletion.whereConditions,
                db
            )
            assertEquals(0, baseline)
            assertFalse(TutorialCompletionEvaluator.isComplete(countCompletion, emptySet(), baseline, db))

            db.sessionDao().upsert(
                SessionEntity(
                    clientId = sessionId,
                    name = "Test Session",
                    protocolClientIds = listOf(protocolId),
                    createdAt = System.currentTimeMillis()
                )
            )
            assertTrue(TutorialCompletionEvaluator.isComplete(countCompletion, emptySet(), baseline, db))

            val fieldCompletion = TutorialCompletion.FieldEquals(
                entity = "time_keepers",
                id = tkId,
                field = "started",
                value = TutorialFieldValue.BoolValue(false)
            )
            assertFalse(TutorialCompletionEvaluator.isComplete(fieldCompletion, emptySet(), null, db))

            db.timeKeeperDao().upsert(
                TimeKeeperEntity(
                    clientId = tkId,
                    sessionClientId = sessionId,
                    stepClientId = stepId,
                    started = false,
                    currentDuration = 14300,
                    originalDuration = 14400
                )
            )
            assertTrue(TutorialCompletionEvaluator.isComplete(fieldCompletion, emptySet(), null, db))

            val protoId = UUID.randomUUID().toString()
            val secId = UUID.randomUUID().toString()
            val templateStepId = UUID.randomUUID().toString()
            val srId = UUID.randomUUID().toString()
            db.protocolDao().upsert(ProtocolEntity(clientId = protoId, protocolTitle = "Rab10", createdAt = 1L, updatedAt = 1L))
            db.protocolSectionDao().upsert(ProtocolSectionEntity(clientId = secId, protocolClientId = protoId, sectionDescription = "Phosphorylation"))
            db.protocolStepDao().upsert(ProtocolStepEntity(clientId = templateStepId, sectionClientId = secId, stepDescription = "<p>Plain</p>"))
            db.stepReagentDao().upsert(
                StepReagentEntity(
                    clientId = srId,
                    stepClientId = templateStepId,
                    reagentName = "His-MST3 protein",
                    reagentUnit = "mg",
                    quantity = 4.0,
                    scalable = true,
                    scalableFactor = 1.0
                )
            )
            val scaleCompletion = TutorialCompletion.FieldEquals(
                entity = "step_reagents",
                id = srId,
                field = "scalableFactor",
                value = TutorialFieldValue.NumberValue(2.0)
            )
            assertFalse(TutorialCompletionEvaluator.isComplete(scaleCompletion, emptySet(), null, db))
            db.stepReagentDao().upsert(
                StepReagentEntity(
                    clientId = srId,
                    stepClientId = templateStepId,
                    reagentName = "His-MST3 protein",
                    reagentUnit = "mg",
                    quantity = 4.0,
                    scalable = true,
                    scalableFactor = 2.0
                )
            )
            assertTrue(TutorialCompletionEvaluator.isComplete(scaleCompletion, emptySet(), null, db))

            val tokenCompletion = TutorialCompletion.FieldEquals(
                entity = "steps",
                id = templateStepId,
                field = "hasReagentToken",
                value = TutorialFieldValue.BoolValue(true)
            )
            assertFalse(TutorialCompletionEvaluator.isComplete(tokenCompletion, emptySet(), null, db))
            db.protocolStepDao().upsert(
                ProtocolStepEntity(
                    clientId = templateStepId,
                    sectionClientId = secId,
                    stepDescription = "<p>Add %$srId.scaled_quantity% mg</p>"
                )
            )
            assertTrue(TutorialCompletionEvaluator.isComplete(tokenCompletion, emptySet(), null, db))

            assertTrue(
                TutorialCompletionEvaluator.isComplete(
                    TutorialCompletion.RecordExists("protocols", mapOf("title" to TutorialPredicate.Equals(TutorialFieldValue.StringValue("Rab10")))),
                    emptySet(),
                    null,
                    db
                )
            )
            assertTrue(
                TutorialCompletionEvaluator.isComplete(
                    TutorialCompletion.RecordExists("sections", mapOf("protocolId" to TutorialPredicate.Equals(TutorialFieldValue.StringValue(protoId)))),
                    emptySet(),
                    null,
                    db
                )
            )
            val timedStepCompletion = TutorialCompletion.RecordExists(
                "steps",
                mapOf("durationSeconds" to TutorialPredicate.NotNull(true))
            )
            assertFalse(TutorialCompletionEvaluator.isComplete(timedStepCompletion, emptySet(), null, db))
            db.protocolStepDao().upsert(
                ProtocolStepEntity(
                    clientId = templateStepId,
                    sectionClientId = secId,
                    stepDescription = "<p>Timed</p>",
                    stepDuration = 900
                )
            )
            assertTrue(TutorialCompletionEvaluator.isComplete(timedStepCompletion, emptySet(), null, db))

            db.storageLocationDao().upsert(StorageLocationEntity(serverId = 900000001L, name = "Cold Room Shelf A", objectType = "shelf"))
            db.storedReagentDao().upsert(
                StoredReagentEntity(
                    clientId = UUID.randomUUID().toString(),
                    storageLocationServerId = 900000001L,
                    reagentName = "Imidazole",
                    reagentUnit = "g",
                    quantity = 250.0,
                    currentQuantity = 250.0,
                    createdAt = 1L
                )
            )
            assertTrue(
                TutorialCompletionEvaluator.isComplete(
                    TutorialCompletion.RecordExists(
                        "stored_reagents",
                        mapOf("storageLocationServerId" to TutorialPredicate.Equals(TutorialFieldValue.StringValue("900000001")))
                    ),
                    emptySet(),
                    null,
                    db
                )
            )

            db.stepAnnotationDao().upsert(
                StepAnnotationEntity(
                    clientId = UUID.randomUUID().toString(),
                    sessionClientId = sessionId,
                    stepClientId = templateStepId,
                    annotationText = "Variation: Incubated at 30 C",
                    annotationType = "text",
                    createdAt = 1L
                )
            )
            db.stepAnnotationDao().upsert(
                StepAnnotationEntity(
                    clientId = UUID.randomUUID().toString(),
                    sessionClientId = sessionId,
                    stepClientId = "",
                    annotationText = "Bench Values",
                    annotationType = "text",
                    createdAt = 2L
                )
            )
            assertTrue(
                TutorialCompletionEvaluator.isComplete(
                    TutorialCompletion.RecordExists(
                        "annotations",
                        mapOf("isVariation" to TutorialPredicate.Equals(TutorialFieldValue.BoolValue(true)))
                    ),
                    emptySet(),
                    null,
                    db
                )
            )
            assertTrue(
                TutorialCompletionEvaluator.isComplete(
                    TutorialCompletion.RecordExists(
                        "session_annotations",
                        mapOf(
                            "sessionId" to TutorialPredicate.Equals(TutorialFieldValue.StringValue(sessionId)),
                            "annotationType" to TutorialPredicate.Equals(TutorialFieldValue.StringValue("text"))
                        )
                    ),
                    emptySet(),
                    null,
                    db
                )
            )

            assertTrue(
                TutorialCompletionEvaluator.isComplete(
                    TutorialCompletion.RecordExists(
                        "bench_checklist",
                        mapOf(
                            "sessionId" to TutorialPredicate.Equals(TutorialFieldValue.StringValue(sessionId)),
                            "hasCheckedItems" to TutorialPredicate.Equals(TutorialFieldValue.BoolValue(true))
                        )
                    ),
                    emptySet(),
                    null,
                    db,
                    checklistProgress = mapOf(
                        sessionId.lowercase() to BenchSessionChecklistProgress(completedStepIds = setOf(templateStepId.lowercase()))
                    )
                )
            )

            assertFalse(TutorialCompletionEvaluator.isComplete(TutorialCompletion.Manual, emptySet(), null, db))
        } finally {
            db.close()
        }
    }

    @Test
    fun finishDialogBackToNotebookAndKeepExploringBehavePerD6() = runBlocking {
        val instance = instanceRepository.addInstance("Lab Server", "https://lab.example/api/v1/")
        createdInstanceIds.add(instance.id)
        forceOfflineController.setForceOffline(true)

        val engine = TutorialEngine(
            context = context,
            instanceRepository = instanceRepository,
            databaseProvider = databaseProvider,
            benchChecklistStore = BenchChecklistStore(context),
            capabilityProvider = capabilityProvider()
        )

        engine.startOrResume("project-and-job")
        assertTrue(instanceRepository.activeContext.first() is ActiveContext.Tutorial)
        assertTrue(forceOfflineController.isForceOffline.value)
        assertEquals(0, engine.uiState.value.currentStepIndex)

        engine.setScreenVisible("projectList", true)
        engine.evaluateNow()
        assertEquals(1, engine.uiState.value.currentStepIndex)

        engine.setScreenVisible("projectDetail:44444444-0000-4000-8000-000000000001", true)
        engine.evaluateNow()
        assertEquals(2, engine.uiState.value.currentStepIndex)

        engine.setScreenVisible("jobList", true)
        engine.evaluateNow()
        assertEquals(3, engine.uiState.value.currentStepIndex)

        val tutorialDb = databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY)
        tutorialDb.jobDao().upsert(
            JobEntity(
                clientId = UUID.randomUUID().toString(),
                jobName = "Tutorial Draft Job",
                jobType = "analysis",
                status = "draft",
                projectClientId = "44444444-0000-4000-8000-000000000001",
                isLocallyAuthored = true,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        )
        engine.evaluateNow()
        assertEquals(4, engine.uiState.value.currentStepIndex)

        engine.completeManualStepNow()
        assertNotNull(engine.uiState.value.completedDialogTutorial)
        assertEquals("project-and-job", engine.uiState.value.completedDialogTutorial?.id)
        assertTrue(engine.uiState.value.isCompleted("project-and-job"))

        engine.finishKeepExploring()
        assertTrue(instanceRepository.activeContext.first() is ActiveContext.Tutorial)
        assertTrue(engine.uiState.value.isExploringAfterCompletion)
        assertNull(engine.uiState.value.completedDialogTutorial)

        engine.startOrResume("project-and-job")
        repeat(5) {
            engine.skipStepNow()
        }
        assertNotNull(engine.uiState.value.completedDialogTutorial)

        val restored = engine.finishBackToNotebook()
        assertEquals(ActiveContext.Instance(instance), restored)
        assertTrue(forceOfflineController.isForceOffline.value)
        assertFalse(engine.uiState.value.isTutorialContextActive)
        assertTrue("project-and-job" in TutorialProgressStore(context).load(TutorialCatalog.loadBundled(context)).completedTutorialIds)
    }

    @Test
    fun switchingNotebooksMidTutorialNeverReopensTheTutorialStore() = runBlocking {
        val instance = instanceRepository.addInstance("Switch Lab", "https://switch.example/api/v1/")
        createdInstanceIds.add(instance.id)
        val engine = TutorialEngine(
            context = context,
            instanceRepository = instanceRepository,
            databaseProvider = databaseProvider,
            benchChecklistStore = BenchChecklistStore(context),
            capabilityProvider = capabilityProvider()
        )
        engine.startOrResume("project-and-job")

        instanceRepository.switchToInstance(instance)
        val userDb = databaseProvider.databaseFor(instance.id)
        assertEquals(0, userDb.projectDao().all().size)
        assertTrue(userDb.isOpen)
        engine.setScreenVisible("projectList", true)
        engine.evaluateNow()

        assertTrue(userDb.isOpen)
        assertEquals(0, engine.uiState.value.currentStepIndex)
        assertEquals(0, userDb.projectDao().all().size)
    }

    private fun capabilityProvider() = AndroidTutorialCapabilityProvider(
        context = context,
        whisperModelStore = WhisperModelStore(context),
        translator = object : Translator {
            override val isAvailable = false
            override suspend fun translateToEnglish(text: String, sourceLanguageCode: String): Result<String> =
                Result.failure(UnsupportedOperationException())
        },
        ocrTextBackend = object : OcrTextBackend {
            override val isAvailable = false
            override suspend fun recognizeBoxes(bitmap: Bitmap): List<BenchOCRTextBox> = emptyList()
        },
        watchSync = object : WatchSync {
            override val isAvailable = false
            override val pinnedSessionIds: StateFlow<List<String>> = MutableStateFlow(emptyList())
            override fun isPinned(sessionClientId: String) = false
            override fun togglePinned(sessionClientId: String) = Unit
            override fun requestSnapshotPush(activeSessionClientId: String?, activeStepIndex: Int?) = Unit
        }
    )
}
