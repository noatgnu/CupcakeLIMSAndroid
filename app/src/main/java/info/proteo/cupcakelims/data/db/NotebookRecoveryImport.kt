package info.proteo.cupcakelims.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import info.proteo.cupcakelims.BuildConfig
import info.proteo.cupcakelims.data.backup.NotebookBackupFiles
import info.proteo.cupcakelims.data.backup.NotebookBackupPayload
import info.proteo.cupcakelims.data.backup.NotebookBackupRestore
import info.proteo.cupcakelims.data.backup.PortablePendingOperationV1
import info.proteo.cupcakelims.data.backup.RestoredNotebookMetadata
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object NotebookRecoveryImport {
    enum class Failure {
        InvalidArchive,
        UnsupportedArchive,
        UnreadableStore,
        SizeLimitExceeded
    }

    class RecoveryImportException(
        val failure: Failure,
        val detail: String? = null,
        cause: Throwable? = null
    ) : IOException(detail ?: failure.name, cause)

    suspend fun recover(
        context: Context,
        zipFile: File,
        databaseDirectory: File = context.getDatabasePath("cupcake-standalone.db").parentFile
            ?: File(context.filesDir, "databases"),
        label: String? = null,
        maximumExtractedBytes: Long = 2L * 1024 * 1024 * 1024
    ): NotebookBackupRestore.Result = withContext(Dispatchers.IO) {
        val checkCancelled: () -> Unit = { ensureActive() }
        if (!zipFile.isFile) {
            throw RecoveryImportException(Failure.InvalidArchive, "Recovery ZIP file does not exist")
        }

        databaseDirectory.mkdirs()
        val stagingRoot = NotebookBackupFiles.createStagingDirectory(File(context.cacheDir, "cupcake-recovery-import"))
        val notebookId = UUID.randomUUID().toString().lowercase()
        val storageKey = "${RestoredNotebookSummary.RESTORED_KEY_PREFIX}$notebookId"
        val databaseFileName = "cupcake-$storageKey.db"
        val finalDatabaseFile = File(databaseDirectory, databaseFileName)
        val attachmentContextKey = PendingAnnotationFileStorage.contextKey(storageKey)
        val attachmentStorage = PendingAnnotationFileStorage(context)
        var published = false

        try {
            val extractedDir = File(stagingRoot, "extracted").apply { mkdirs() }
            extractZip(zipFile, extractedDir, maximumExtractedBytes, checkCancelled)

            val manifestFile = File(extractedDir, "manifest.json")
            if (!manifestFile.isFile) {
                throw RecoveryImportException(Failure.InvalidArchive, "Recovery ZIP is missing manifest.json")
            }
            val manifest = runCatching { JSONObject(manifestFile.readText(Charsets.UTF_8)) }.getOrNull()
                ?: throw RecoveryImportException(Failure.InvalidArchive, "Recovery manifest is malformed")
            if (manifest.optInt("formatVersion", -1) != 1) {
                throw RecoveryImportException(Failure.UnsupportedArchive, "Unsupported recovery ZIP format")
            }
            val storesArray = manifest.optJSONArray("stores")
            if (storesArray == null || storesArray.length() == 0) {
                throw RecoveryImportException(Failure.InvalidArchive, "Recovery ZIP contains no stores")
            }

            val activeDirName = manifest.optString("activeStoreDirectory", "").takeIf { it.isNotBlank() && it != "null" }
            var chosenStore: JSONObject? = null
            for (i in 0 until storesArray.length()) {
                val item = storesArray.optJSONObject(i) ?: continue
                if (activeDirName != null && item.optString("directory") == activeDirName) {
                    chosenStore = item
                    break
                }
                chosenStore = item
            }
            val storeObj = chosenStore ?: throw RecoveryImportException(Failure.InvalidArchive, "No valid store entry found")
            val storeDirRel = storeObj.optString("directory")
            val databaseName = storeObj.optString("databaseName")
            if (storeDirRel.isBlank() || databaseName.isBlank()) {
                throw RecoveryImportException(Failure.InvalidArchive, "Invalid store entry in manifest")
            }

            val sourceStoreDir = File(extractedDir, storeDirRel)
            val sourceDb = File(sourceStoreDir, databaseName)
            if (!sourceDb.isFile) {
                throw RecoveryImportException(Failure.InvalidArchive, "Recovery database file is missing")
            }

            val stagedDbFile = File(stagingRoot, "staged-recovery.db")
            sourceDb.copyTo(stagedDbFile, overwrite = true)
            for (suffix in listOf("-wal", "-shm", "-journal")) {
                val companion = File(sourceDb.path + suffix)
                if (companion.isFile) {
                    companion.copyTo(File(stagedDbFile.path + suffix), overwrite = true)
                }
            }

            try {
                openNotebookReadOnly(stagedDbFile).close()
            } catch (e: Throwable) {
                throw RecoveryImportException(Failure.UnreadableStore, "Recovery database header is unreadable", e)
            }

            var pausedOperations = emptyList<PortablePendingOperationV1>()
            var sourceBaseUrl: String? = null
            var sourceUsername: String? = null
            val recordCounts = mutableMapOf<String, Int>()
            var schemaVersion = "25"

            val stagedDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, stagedDbFile.absolutePath)
                .addMigrations(*notebookMigrations)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .build()
            try {
                stagedDb.withTransaction {
                    schemaVersion = stagedDb.openHelper.readableDatabase.version.toString()
                    stagedDb.instanceMetadataDao().get()?.let { meta ->
                        sourceBaseUrl = meta.baseUrlString
                        sourceUsername = meta.username
                        stagedDb.instanceMetadataDao().upsert(meta.copy(isForceOffline = true))
                    }
                    val outboxRows = stagedDb.outboxDao().fetchPending()
                    pausedOperations = outboxRows.mapNotNull { entry ->
                        runCatching { PortablePendingOperationV1.from(entry) }.getOrNull()
                    }
                    for (entry in outboxRows) {
                        stagedDb.outboxDao().delete(entry.id)
                    }
                    val sessions = stagedDb.sessionDao().all().size
                    val protocols = stagedDb.protocolDao().allWithSectionsAndSteps().size
                    val annotations = stagedDb.stepAnnotationDao().all().size
                    if (sessions > 0) recordCounts["sessions"] = sessions
                    if (protocols > 0) recordCounts["protocols"] = protocols
                    if (annotations > 0) recordCounts["annotations"] = annotations
                    if (pausedOperations.isNotEmpty()) recordCounts["pending_operations"] = pausedOperations.size
                }
            } catch (e: Throwable) {
                throw RecoveryImportException(Failure.UnreadableStore, "Could not open or migrate recovery store: ${e.message}", e)
            } finally {
                stagedDb.close()
            }

            copyAttachments(File(sourceStoreDir, "PendingAnnotationFiles"), context, attachmentContextKey)
            val retainedRoot = File(extractedDir, "RetainedAttachments")
            if (retainedRoot.isDirectory) {
                retainedRoot.listFiles().orEmpty().filter { it.isDirectory }.forEach { dir ->
                    copyAttachments(dir, context, attachmentContextKey)
                }
            }

            deleteCompanions(finalDatabaseFile)
            NotebookBackupFiles.publish(stagedDbFile, finalDatabaseFile)
            deleteCompanions(finalDatabaseFile)

            val host = sourceBaseUrl?.let { raw ->
                runCatching { URI(raw).host }.getOrNull()?.takeIf { it.isNotBlank() }
            }
            val defaultLabel = if (host != null) "Recovered $host" else "Recovered Notebook"
            val resolvedLabel = label?.trim()?.takeIf { it.isNotEmpty() } ?: defaultLabel

            val metadata = RestoredNotebookMetadata(
                id = notebookId,
                label = resolvedLabel,
                databaseFileName = databaseFileName,
                restoredAtEpochMillis = System.currentTimeMillis(),
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                sourceAppVersion = BuildConfig.VERSION_NAME,
                sourceSchemaVersion = schemaVersion,
                sourceBaseUrl = sourceBaseUrl,
                sourceUsername = sourceUsername,
                excludedAttachmentIds = emptyList(),
                pausedPendingOperations = pausedOperations,
                recordCounts = recordCounts
            )
            metadata.save(finalDatabaseFile)
            published = true
            NotebookBackupRestore.Result(finalDatabaseFile, metadata)
        } finally {
            stagingRoot.deleteRecursively()
            if (!published) {
                attachmentStorage.removeContext(attachmentContextKey)
                finalDatabaseFile.delete()
                deleteCompanions(finalDatabaseFile)
                RestoredNotebookMetadata.sidecarFile(finalDatabaseFile).delete()
            }
        }
    }

    private fun copyAttachments(sourceDir: File, context: Context, contextKey: String) {
        if (!sourceDir.isDirectory) return
        val targetDir = PendingAnnotationFileStorage.directory(context, contextKey)
        sourceDir.listFiles().orEmpty().filter { it.isFile }.forEach { file ->
            targetDir.mkdirs()
            val dest = File(targetDir, file.name)
            if (!dest.exists()) {
                file.copyTo(dest)
            }
        }
    }

    private fun extractZip(
        zipFile: File,
        destination: File,
        maximumExtractedBytes: Long,
        checkCancelled: () -> Unit
    ) {
        val canonicalDest = destination.canonicalFile
        var entryCount = 0
        var remaining = maximumExtractedBytes
        val buffer = ByteArray(64 * 1024)
        ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
            while (true) {
                checkCancelled()
                val entry = zip.nextEntry ?: break
                entryCount++
                if (entryCount > 8_192) {
                    throw RecoveryImportException(Failure.SizeLimitExceeded, "Too many entries in recovery ZIP")
                }
                val name = entry.name
                if (name.isBlank() || name.startsWith("/") || '\\' in name || name.split('/').contains("..")) {
                    throw RecoveryImportException(Failure.InvalidArchive, "Invalid entry path in recovery ZIP")
                }
                val outFile = canonicalDest.resolve(name).canonicalFile
                if (outFile.path != canonicalDest.path && !outFile.path.startsWith(canonicalDest.path + File.separator)) {
                    throw RecoveryImportException(Failure.InvalidArchive, "Recovery ZIP entry escapes destination")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().buffered().use { out ->
                        while (true) {
                            checkCancelled()
                            val read = zip.read(buffer)
                            if (read == -1) break
                            remaining -= read
                            if (remaining < 0) {
                                throw RecoveryImportException(Failure.SizeLimitExceeded, "Recovery ZIP exceeds maximum size")
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun deleteCompanions(dbFile: File) {
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        File(dbFile.path + "-journal").delete()
    }
}
