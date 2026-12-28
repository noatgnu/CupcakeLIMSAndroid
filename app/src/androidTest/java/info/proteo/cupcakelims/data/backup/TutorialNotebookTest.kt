package info.proteo.cupcakelims.data.backup

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ForceOfflineController
import info.proteo.cupcakelims.core.network.ForceOfflineInterceptor
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncCoordinator
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionEntity
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TutorialNotebookTest {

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
        databaseProvider.deleteNotebookFiles(TutorialNotebook.STORAGE_KEY)
        pendingStorage.removeContext(TutorialNotebook.attachmentContextKey())
    }

    @After
    fun tearDown() = runBlocking {
        if (knownInstanceStore.isTutorialActive()) {
            instanceRepository.exitTutorial()
        }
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
    fun seedUpgradeReplacesPreviousGenerationAndFailedUpgradePreservesSelection() = runBlocking {
        val files = File(context.cacheDir, "tutorial-upgrade-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir(): File = files
        }
        val provider = CupcakeDatabaseProvider(isolated)
        val attachments = PendingAnnotationFileStorage(isolated)
        val generations = mutableListOf<File>()
        try {
            assertTrue(TutorialNotebook.prepare(isolated, provider, attachments, seedVersion = 1, forceReset = true))
            val first = TutorialNotebook.databaseFile(isolated).also(generations::add)
            assertTrue(TutorialNotebook.prepare(isolated, provider, attachments, seedVersion = 2))
            val upgraded = TutorialNotebook.databaseFile(isolated).also(generations::add)
            assertFalse(first.isFile)
            assertTrue(upgraded.isFile)
            assertFalse(upgraded == first)

            val failed = runCatching {
                TutorialNotebook.prepare(isolated, provider, attachments, seedVersion = 3, seedBytes = byteArrayOf(0))
            }
            assertTrue(failed.isFailure)
            assertEquals(upgraded, TutorialNotebook.databaseFile(isolated))
            assertTrue(upgraded.isFile)

            val downgrade = runCatching {
                TutorialNotebook.prepare(isolated, provider, attachments, seedVersion = 1)
            }
            assertTrue(downgrade.isFailure)
            assertEquals(upgraded, TutorialNotebook.databaseFile(isolated))
        } finally {
            provider.closeDatabase(TutorialNotebook.STORAGE_KEY)
            generations.forEach { context.deleteDatabase(it.name) }
            files.deleteRecursively()
        }
    }

    private fun sha256Hex(files: List<File>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for (file in files) {
            digest.update(file.name.toByteArray(Charsets.UTF_8))
            if (file.isFile) {
                digest.update(file.readBytes())
            } else {
                digest.update("NONE".toByteArray(Charsets.UTF_8))
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun hashDatabaseFiles(instanceId: String): String {
        val base = databaseProvider.databaseFile(instanceId)
        val candidates = listOf(
            base,
            File(base.path + "-wal"),
            File(base.path + "-shm"),
            File(base.path + "-journal")
        )
        return sha256Hex(candidates)
    }

    private fun hashDirectory(dir: File): String {
        if (!dir.exists()) return "MISSING"
        val digest = MessageDigest.getInstance("SHA-256")
        val allFiles = dir.walkTopDown().filter { it.isFile }.sortedBy { it.relativeTo(dir).path }.toList()
        for (file in allFiles) {
            digest.update(file.relativeTo(dir).path.toByteArray(Charsets.UTF_8))
            digest.update(file.readBytes())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun enteringCreatesTutorialStoreFromSeedWithExpectedCounts() = runBlocking {
        instanceRepository.switchToStandalone()
        instanceRepository.enterTutorial()

        assertTrue(instanceRepository.activeContext.first() is ActiveContext.Tutorial)
        assertTrue(forceOfflineController.isForceOffline.value)
        assertNull(instanceRepository.deviceTokenFor(TutorialNotebook.STORAGE_KEY))
        assertNull(secureTokenStore.deviceToken(TutorialNotebook.STORAGE_KEY))

        val db = databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY)
        assertEquals(1, db.protocolDao().allWithSectionsAndSteps().size)
        assertEquals(10, db.protocolDao().allWithSectionsAndSteps().first().sections.size)
        assertEquals(70, db.protocolDao().allWithSectionsAndSteps().first().sections.sumOf { it.steps.size })
        assertEquals(3, db.storageLocationDao().getAll().size)
        assertEquals(5, db.instrumentDao().all().size)
        assertEquals(14, db.storedReagentDao().getAll().size)
        assertEquals(1, db.reagentActionDao().all().size)
        assertEquals(24, db.stepReagentDao().all().size)
        assertEquals(1, db.sessionDao().all().size)
        assertEquals(3, db.stepAnnotationDao().all().size)
        assertEquals(1, db.timeKeeperDao().all().size)
        assertEquals(1, db.projectDao().all().size)
        assertEquals(1, db.jobDao().all().size)
    }

    @Test
    fun resetProducesFreshCopyAndDiscardsPriorChangesAndProgress() = runBlocking {
        instanceRepository.switchToStandalone()
        instanceRepository.enterTutorial()

        val db = databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY)
        db.projectDao().upsert(
            ProjectEntity(
                clientId = UUID.randomUUID().toString(),
                serverId = null,
                projectName = "Temporary Tutorial Project",
                createdAt = System.currentTimeMillis()
            )
        )
        assertEquals(2, db.projectDao().all().size)

        val prefs = context.getSharedPreferences(TutorialNotebook.PROGRESS_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString("current_step", "step-2").commit()
        assertEquals("step-2", prefs.getString("current_step", null))

        instanceRepository.resetTutorial()

        assertNull(prefs.getString("current_step", null))
        val refreshedDb = databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY)
        val projects = refreshedDb.projectDao().all()
        assertEquals(1, projects.size)
        assertEquals("Rab10 Structural Studies", projects.first().projectName)
    }

    @Test
    fun userStoreAndAttachmentsAreUntouchedAcrossTutorialChangesAndExit() = runBlocking {
        val instance = instanceRepository.addInstance("My Lab", "https://lab.example.org/api/v1/")
        createdInstanceIds += instance.id

        val userContextKey = PendingAnnotationFileStorage.contextKey(instance.id)
        pendingStorage.persist(byteArrayOf(1, 2, 3, 4, 5), UUID.randomUUID().toString(), "png", userContextKey)

        val userDb = databaseProvider.databaseFor(instance.id)
        userDb.projectDao().upsert(
            ProjectEntity(
                clientId = UUID.randomUUID().toString(),
                serverId = null,
                projectName = "Real User Project",
                createdAt = 1_700_000_000_000L
            )
        )
        userDb.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").close()
        databaseProvider.databaseFor(null)

        val dbHashBefore = hashDatabaseFiles(instance.id)
        val attachmentsDir = PendingAnnotationFileStorage.directory(context, userContextKey)
        val attachmentsHashBefore = hashDirectory(attachmentsDir)

        instanceRepository.switchToInstance(instance)
        instanceRepository.enterTutorial()

        assertEquals(ActiveContext.Instance(instance), knownInstanceStore.persistedContextSnapshot())

        val tutorialDb = databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY)
        tutorialDb.sessionDao().upsert(
            SessionEntity(
                clientId = UUID.randomUUID().toString(),
                name = "Tutorial Session Edit",
                enabled = true,
                status = "draft",
                isLocallyAuthored = true,
                createdAt = System.currentTimeMillis()
            )
        )
        pendingStorage.persist(
            byteArrayOf(9, 8, 7, 6),
            UUID.randomUUID().toString(),
            "jpg",
            TutorialNotebook.attachmentContextKey()
        )

        instanceRepository.exitTutorial()
        assertEquals(ActiveContext.Instance(instance), instanceRepository.activeContext.first())

        val reopenedUserDb = databaseProvider.databaseFor(instance.id)
        assertEquals(1, reopenedUserDb.projectDao().all().size)
        assertEquals("Real User Project", reopenedUserDb.projectDao().all().first().projectName)
        assertEquals(0, reopenedUserDb.sessionDao().all().size)
        reopenedUserDb.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").close()
        databaseProvider.databaseFor(null)

        val dbHashAfter = hashDatabaseFiles(instance.id)
        val attachmentsHashAfter = hashDirectory(attachmentsDir)
        assertEquals(dbHashBefore, dbHashAfter)
        assertEquals(attachmentsHashBefore, attachmentsHashAfter)
    }

    @Test
    fun syncIsNoOpAndMakesZeroNetworkRequestsInTutorialContext() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("{}"))
        server.start()
        try {
            val instance = instanceRepository.addInstance("Mock Lab", server.url("/api/v1/").toString())
            createdInstanceIds += instance.id

            instanceRepository.enterTutorial()

            val coordinator = SyncCoordinator(
                outboxRepository = OutboxRepository(databaseProvider),
                protocolRepository = mockk(relaxed = true),
                sessionRepository = mockk(relaxed = true),
                jobRepository = mockk(relaxed = true),
                labGroupRepository = mockk(relaxed = true),
                instrumentRepository = mockk(relaxed = true),
                reagentRepository = mockk(relaxed = true),
                storageLocationRepository = mockk(relaxed = true),
                projectRepository = mockk(relaxed = true),
                favouriteMetadataOptionRepository = mockk(relaxed = true),
                sessionNotesRepository = mockk(relaxed = true),
                transcriptionTermRepository = mockk(relaxed = true),
                jobNotesRepository = mockk(relaxed = true),
                localSdrfAttachCoordinator = mockk(relaxed = true)
            )
            coordinator.syncAll(TutorialNotebook.STORAGE_KEY, pullAll = true)

            val okHttp = OkHttpClient.Builder()
                .addInterceptor(ForceOfflineInterceptor(forceOfflineController))
                .build()
            var blocked = false
            try {
                okHttp.newCall(Request.Builder().url(server.url("/api/v1/protocols/")).build()).execute()
            } catch (_: IOException) {
                blocked = true
            }

            assertTrue(blocked)
            assertEquals(0, server.requestCount)
            secureTokenStore.save(TutorialNotebook.STORAGE_KEY, "should-not-save")
            assertNull(secureTokenStore.deviceToken(TutorialNotebook.STORAGE_KEY))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun exitingRestoresPreviousContextAndForceOfflineValue() = runBlocking {
        val instance = instanceRepository.addInstance("Offline Lab", "https://offline.example.org/api/v1/")
        createdInstanceIds += instance.id

        forceOfflineController.setForceOffline(false)
        instanceRepository.enterTutorial()
        assertTrue(instanceRepository.activeContext.first() is ActiveContext.Tutorial)
        assertTrue(forceOfflineController.isForceOffline.value)
        instanceRepository.exitTutorial()
        assertEquals(ActiveContext.Instance(instance), instanceRepository.activeContext.first())
        assertFalse(forceOfflineController.isForceOffline.value)

        forceOfflineController.setForceOffline(true)
        instanceRepository.enterTutorial()
        assertTrue(forceOfflineController.isForceOffline.value)
        instanceRepository.exitTutorial()
        assertEquals(ActiveContext.Instance(instance), instanceRepository.activeContext.first())
        assertTrue(forceOfflineController.isForceOffline.value)
    }

    @Test
    fun switchingAwayFromTheTutorialRestoresTheNetwork() = runBlocking {
        val instance = instanceRepository.addInstance("Switch Lab", "https://switch.example.org/api/v1/")
        createdInstanceIds += instance.id
        forceOfflineController.setForceOffline(false)

        instanceRepository.enterTutorial()
        assertTrue(forceOfflineController.isForceOffline.value)
        val tutorialDb = databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY)
        tutorialDb.projectDao().all()
        assertTrue(tutorialDb.isOpen)
        instanceRepository.switchToInstance(instance)
        assertFalse(tutorialDb.isOpen)

        assertEquals(ActiveContext.Instance(instance), instanceRepository.activeContext.first())
        assertFalse(knownInstanceStore.isTutorialActive())
        assertFalse(forceOfflineController.isForceOffline.value)
    }

    @Test
    fun resettingWhileActiveReloadsTheContextAndIgnoresOldGenerations() = runBlocking {
        instanceRepository.enterTutorial()
        val before = instanceRepository.activeContext.first() as ActiveContext.Tutorial
        val previous = TutorialNotebook.databaseFile(context)
        databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY).projectDao().upsert(
            ProjectEntity(clientId = "tutorial-extra", projectName = "Extra", createdAt = 1)
        )
        val stale = File(previous.path + ".generations/999")
        stale.mkdirs()
        previous.copyTo(File(stale, previous.name))

        instanceRepository.resetTutorial()

        val after = instanceRepository.activeContext.first() as ActiveContext.Tutorial
        assertTrue(after.generation > before.generation)
        assertTrue(previous.isFile)
        assertFalse(File(TutorialNotebook.databaseFile(context).path + ".generations/999").exists())
        stale.deleteRecursively()
        val projects = databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY).projectDao().all()
        assertEquals(listOf("Rab10 Structural Studies"), projects.map { it.projectName })
    }

    @Test
    fun screensOpenedInAServerNotebookKeepItsDatabaseOpen() = runBlocking {
        val instance = instanceRepository.addInstance("Seed Lab", "https://seed.example.org/api/v1/")
        createdInstanceIds += instance.id
        assertEquals(ActiveContext.Instance(instance), instanceRepository.currentContext())
        val userDb = databaseProvider.databaseFor(instance.id)
        userDb.projectDao().all()
        assertTrue(userDb.isOpen)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        try {
            val seeded = instanceRepository.activeContext
                .stateIn(scope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())
            val opened = seeded.map { databaseProvider.databaseFor(it.instanceIdOrNull()) }.first()
            assertTrue(opened === userDb)
            assertTrue(userDb.isOpen)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun reenteringTheTutorialRemovesGenerationsLeftByResets() = runBlocking {
        instanceRepository.enterTutorial()
        val firstGeneration = TutorialNotebook.databaseFile(context)
        instanceRepository.resetTutorial()
        instanceRepository.resetTutorial()
        val directory = firstGeneration.parentFile!!
        fun generations() = directory.list().orEmpty().filter { it.startsWith("cupcake-tutorial") && it.endsWith(".db") }
        assertTrue(generations().size >= 3)
        val oldAttachments = PendingAnnotationFileStorage.directory(
            context, PendingAnnotationFileStorage.contextKeyForDatabaseFile(firstGeneration)
        ).apply { mkdirs() }
        instanceRepository.exitTutorial()

        instanceRepository.enterTutorial()
        val selected = TutorialNotebook.databaseFile(context)
        val currentAttachments = PendingAnnotationFileStorage.directory(context, TutorialNotebook.attachmentContextKey())
        assertEquals(listOf(selected.name), generations())
        assertFalse(firstGeneration.exists())
        assertFalse(oldAttachments.exists())
        currentAttachments.mkdirs()
        File(currentAttachments, "kept.m4a").writeText("audio")
        TutorialNotebook.pruneUnselectedGenerations(context, pendingStorage)
        assertTrue(File(currentAttachments, "kept.m4a").isFile)
        val projects = databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY).projectDao().all()
        assertEquals(listOf("Rab10 Structural Studies"), projects.map { it.projectName })
    }
}
