package info.proteo.cupcakelims.data.backup

import android.content.Context
import android.util.AtomicFile
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.tutorial.data.TutorialCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest
import java.util.UUID

object TutorialNotebook {
    const val STORAGE_KEY = "tutorial"
    const val DATABASE_FILE_NAME = "cupcake-tutorial.db"
    const val SEED_ASSET_PATH = "tutorial/tutorial-seed-v1.cupcakebackup"
    const val SEED_PASSPHRASE = "cupcake-tutorial-seed-v1"
    const val PROGRESS_PREFS_NAME = "cupcake_tutorial_progress"

    private val _simulatedNotice = MutableStateFlow<String?>(null)
    val simulatedNotice: StateFlow<String?> = _simulatedNotice.asStateFlow()

    fun reportSimulatedAction(detail: String) {
        _simulatedNotice.value = "Simulated in tutorial: $detail"
    }

    fun consumeSimulatedNotice() {
        _simulatedNotice.value = null
    }

    fun isTutorialKey(instanceId: String?): Boolean = instanceId == STORAGE_KEY

    fun attachmentContextKey(): String = PendingAnnotationFileStorage.contextKey(STORAGE_KEY)

    private val installationLock = Mutex()
    private val selectionLock = Any()

    private data class Selection(val generation: UUID, val seedVersion: Int) {
        val fileName: String get() = "cupcake-tutorial-$generation.db"
    }

    private fun selectionFile(context: Context) = AtomicFile(File(context.filesDir, "cupcake-tutorial-selection"))

    private fun selection(context: Context): Selection? = synchronized(selectionLock) {
        val parts = try {
            selectionFile(context).readFully().decodeToString().split(":")
        } catch (_: java.io.FileNotFoundException) {
            return@synchronized null
        }
        Selection(UUID.fromString(parts[0]), parts[1].toInt())
    }

    fun selectedDatabaseName(context: Context): String = selection(context)?.fileName ?: DATABASE_FILE_NAME

    fun databaseFile(context: Context): File = context.getDatabasePath(selectedDatabaseName(context))

    fun exists(context: Context): Boolean = databaseFile(context).isFile

    fun clearProgress(context: Context) {
        context.getSharedPreferences(PROGRESS_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }

    suspend fun prepare(
        context: Context,
        databaseProvider: CupcakeDatabaseProvider,
        pendingAnnotationFileStorage: PendingAnnotationFileStorage,
        forceReset: Boolean = false,
        seedVersion: Int? = null,
        seedBytes: ByteArray? = null
    ): Boolean = installationLock.withLock {
        withContext(Dispatchers.IO) {
            val index = TutorialCatalog.loadIndex(context)
            val bytes = seedBytes ?: context.assets.open(SEED_ASSET_PATH).use { it.readBytes() }
            if (seedBytes == null) {
                val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
                    .joinToString("") { "%02x".format(it) }
                check(index.seedSHA256 == digest) { "The bundled tutorial notebook could not be verified." }
            }
            val bundledVersion = seedVersion ?: index.seedVersion
            val installedVersion = selection(context)?.seedVersion ?: 1
            check(installedVersion <= bundledVersion) { "Open this tutorial notebook with a newer version of Cupcake." }
            if (!forceReset && exists(context) && installedVersion == bundledVersion) {
                pruneUnselectedGenerations(context, pendingAnnotationFileStorage)
                return@withContext false
            }
            val generation = UUID.randomUUID()
            val targetDbFile = context.getDatabasePath("cupcake-tutorial-$generation.db")
            install(context, databaseProvider, pendingAnnotationFileStorage, bytes, targetDbFile) {
                synchronized(selectionLock) {
                    val marker = selectionFile(context)
                    val stream = marker.startWrite()
                    try {
                        stream.write("$generation:$bundledVersion".encodeToByteArray())
                        marker.finishWrite(stream)
                    } catch (error: Exception) {
                        marker.failWrite(stream)
                        throw error
                    }
                    check(selection(context)?.generation == generation) {
                        "Could not select the tutorial notebook."
                    }
                }
            }
            if (!forceReset) {
                pruneUnselectedGenerations(context, pendingAnnotationFileStorage)
            }
            true
        }
    }

    internal fun pruneUnselectedGenerations(
        context: Context,
        pendingAnnotationFileStorage: PendingAnnotationFileStorage
    ) {
        val keep = selectedDatabaseName(context)
        val directory = context.getDatabasePath(keep).parentFile ?: return
        val names = directory.list().orEmpty().filter { it != keep && isTutorialDatabaseName(it) }
        for (name in names) {
            context.deleteDatabase(name)
            pendingAnnotationFileStorage.removeDatabaseContext(File(directory, name))
        }
    }

    private fun isTutorialDatabaseName(name: String): Boolean {
        if (name == DATABASE_FILE_NAME) return true
        val prefix = "cupcake-tutorial-"
        if (!name.startsWith(prefix) || !name.endsWith(".db")) return false
        return runCatching { UUID.fromString(name.removePrefix(prefix).removeSuffix(".db")) }.isSuccess
    }

    suspend fun reset(
        context: Context,
        databaseProvider: CupcakeDatabaseProvider,
        pendingAnnotationFileStorage: PendingAnnotationFileStorage
    ): File {
        prepare(context, databaseProvider, pendingAnnotationFileStorage, forceReset = true)
        return databaseFile(context)
    }

    private suspend fun install(
        context: Context,
        databaseProvider: CupcakeDatabaseProvider,
        pendingAnnotationFileStorage: PendingAnnotationFileStorage,
        seedBytes: ByteArray,
        targetDbFile: File,
        select: () -> Unit
    ) {
        val stagingRoot = File(context.cacheDir, "tutorial-stage-${UUID.randomUUID()}").apply { mkdirs() }
        val seedFile = File(stagingRoot, "tutorial-seed-v1.cupcakebackup")
        val stagingDbDir = File(stagingRoot, "db").apply { mkdirs() }
        var stagedContextKey: String? = null
        val targetContextKey = PendingAnnotationFileStorage.contextKeyForDatabaseFile(targetDbFile)
        var selected = false
        try {
            seedFile.writeBytes(seedBytes)

            val restored = NotebookBackupRestore.restore(
                context = context,
                backupFile = seedFile,
                passphrase = SEED_PASSPHRASE,
                databaseDirectory = stagingDbDir,
                label = "Tutorial Notebook"
            )
            stagedContextKey = PendingAnnotationFileStorage.contextKey(restored.metadata.summary.storageKey)

            targetDbFile.parentFile?.mkdirs()
            moveOrCopy(restored.databaseFile, targetDbFile)
            for (suffix in listOf("-wal", "-shm", "-journal")) {
                val stagedCompanion = File(restored.databaseFile.path + suffix)
                if (stagedCompanion.isFile) {
                    moveOrCopy(stagedCompanion, File(targetDbFile.path + suffix))
                }
            }

            val stagedAttachmentsDir = PendingAnnotationFileStorage.directory(context, stagedContextKey)
            if (stagedAttachmentsDir.isDirectory) {
                val targetAttachmentsDir = PendingAnnotationFileStorage.directory(context, targetContextKey)
                targetAttachmentsDir.parentFile?.mkdirs()
                if (!stagedAttachmentsDir.renameTo(targetAttachmentsDir)) {
                    check(stagedAttachmentsDir.copyRecursively(targetAttachmentsDir)) {
                        "Could not stage tutorial attachments."
                    }
                }
            }

            databaseProvider.validateTutorialGeneration(targetDbFile)
            select()
            selected = true
            databaseProvider.closeDatabase(STORAGE_KEY)
        } finally {
            if (!selected) {
                context.deleteDatabase(targetDbFile.name)
                pendingAnnotationFileStorage.removeContext(targetContextKey)
            }
            stagedContextKey?.let(pendingAnnotationFileStorage::removeContext)
            stagingRoot.deleteRecursively()
        }
    }

    private fun moveOrCopy(source: File, target: File) {
        if (target.exists()) target.delete()
        if (!source.renameTo(target)) {
            source.copyTo(target, overwrite = true)
            source.delete()
        }
    }
}
