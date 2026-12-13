package info.proteo.cupcakelims.data.db

import android.content.ContentResolver
import android.content.Context
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.provider.DocumentsContract
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object NotebookRecoveryArchive {
    const val suggestedFileName = "Cupcake Notebook Recovery.zip"

    fun stage(context: Context, original: File): File = synchronized(NotebookMigrationStorage.fileAccessLock) {
        val staging = context.cacheDir.resolve("notebook-recovery-${UUID.randomUUID()}")
        if (!staging.mkdir()) throw IOException("Could not prepare the recovery copy.")
        try {
            collect(context, original, staging)
            staging
        } catch (error: Exception) {
            staging.deleteRecursively()
            throw error
        }
    }

    fun compress(staging: File, cacheDir: File): File = try {
        val archive = File.createTempFile("cupcake-notebook-recovery-", ".zip", cacheDir)
        try {
            ZipOutputStream(archive.outputStream().buffered()).use { zip ->
                for (file in staging.walkTopDown().filter { it.isFile }) {
                    zip.putNextEntry(ZipEntry(file.relativeTo(staging).invariantSeparatorsPath))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            archive
        } catch (error: Exception) {
            archive.delete()
            throw error
        }
    } finally {
        staging.deleteRecursively()
    }

    fun writeTo(archive: File, destination: Uri, resolver: ContentResolver) {
        try {
            val output = resolver.openOutputStream(destination, "w")
                ?: throw IOException("Could not open the selected destination.")
            output.use { stream -> archive.inputStream().use { it.copyTo(stream) } }
        } catch (error: Exception) {
            val removed = runCatching { DocumentsContract.deleteDocument(resolver, destination) }.getOrDefault(false)
            val message = if (removed) {
                "The recovery ZIP could not be saved. Try another location."
            } else {
                "The recovery ZIP could not be saved. An incomplete file may remain at the selected location."
            }
            throw IOException(message, error)
        }
    }

    private fun collect(context: Context, original: File, staging: File) {
        val generations = original.resolveSibling("${original.name}.generations")
        val directories = if (generations.isDirectory) {
            generations.listFiles() ?: throw IOException("Could not read the saved notebook generations.")
        } else {
            emptyArray()
        }
        val published = directories.mapNotNull { directory ->
            val version = directory.name.toIntOrNull()
            if (version != null && version > 0 && directory.name == version.toString() && isLocalDirectory(directory)) version to directory else null
        }.sortedBy { it.first }
        val active = published.lastOrNull()?.let { "Generations/${it.first}" } ?: "Original"
        val candidates = listOf("Original" to original) +
            published.map { (version, directory) -> "Generations/$version" to directory.resolve(original.name) }

        val stores = JSONArray()
        var activeIncluded = false
        for ((path, database) in candidates) {
            val files = listOf(database) + listOf("-wal", "-shm", "-journal").map { suffix ->
                database.resolveSibling(database.name + suffix)
            }
            val existing = files.filter(::isLocalFile)
            if (existing.isEmpty()) continue

            val target = staging.resolve(path)
            val sizesAndTimes = existing.map { it.length() to it.lastModified() }
            for (file in existing) {
                file.copyTo(target.resolve(file.name))
            }
            if (existing.map { it.length() to it.lastModified() } != sizesAndTimes || files.filter(::isLocalFile) != existing) {
                throw IOException("The notebook changed while the recovery copy was being prepared. Try again.")
            }

            val references = readReferences(target.resolve(database.name))
            val contextKey = PendingAnnotationFileStorage.contextKeyForDatabaseFile(original)
            val missing = copyPendingAttachments(context, references?.names.orEmpty(), target.resolve("PendingAnnotationFiles"), contextKey)
            stores.put(JSONObject()
                .put("directory", path)
                .put("databaseName", database.name)
                .put("schemaVersion", references?.version ?: JSONObject.NULL)
                .put("storage", "originalFiles")
                .put("pendingAttachmentsIdentified", references?.identified == true)
                .put("missingPendingAttachments", JSONArray(missing.sorted())))
            if (path == active) activeIncluded = true
        }
        if (stores.length() == 0) throw IOException("No notebook files were found to save.")

        for (directory in directories) {
            if (!isLocalDirectory(directory) || !retainedDirectory.matches(directory.name)) continue
            val files = directory.listFiles() ?: throw IOException("Could not read the retained notebook attachments.")
            for (file in files.filter(::isLocalFile)) {
                file.copyTo(staging.resolve("RetainedAttachments/${directory.name}/${file.name}"))
            }
        }
        staging.resolve("manifest.json").writeText(
            JSONObject()
                .put("formatVersion", 1)
                .put("activeStoreDirectory", if (activeIncluded) active else JSONObject.NULL)
                .put("stores", stores)
                .toString(2)
        )
    }

    private fun readReferences(database: File): References? {
        if (!isLocalFile(database)) return null
        return try {
            openNotebookReadOnly(database).use { source ->
                val version = source.version
                val hasPendingColumn = source.rawQuery("PRAGMA table_info(step_annotations)", null).use { row ->
                    var present = false
                    while (row.moveToNext()) {
                        if (row.getString(1) == "pendingFileName") present = true
                    }
                    present
                }
                val names = buildSet {
                    if (hasPendingColumn) {
                        source.rawQuery(
                            "SELECT DISTINCT pendingFileName FROM step_annotations WHERE pendingFileName IS NOT NULL", null
                        ).use { rows ->
                            while (rows.moveToNext()) add(rows.getString(0))
                        }
                    }
                }
                References(version, names, hasPendingColumn || version in 1..15)
            }
        } catch (_: SQLiteException) {
            null
        }
    }

    private fun copyPendingAttachments(
        context: Context,
        names: Set<String>,
        destination: File,
        contextKey: String? = null
    ): Set<String> =
        PendingAnnotationFileStorage.withStableFiles {
            names.filterTo(mutableSetOf()) { name ->
                val source = PendingAnnotationFileStorage.resolveExistingFile(context, name, contextKey)
                if (source == null) {
                    true
                } else {
                    source.copyTo(destination.resolve(name))
                    false
                }
            }
        }

    private fun isLocalDirectory(file: File): Boolean =
        file.isDirectory && file.canonicalFile == file.parentFile?.canonicalFile?.resolve(file.name)

    private fun isLocalFile(file: File): Boolean =
        file.isFile && file.canonicalFile == file.parentFile?.canonicalFile?.resolve(file.name)

    private data class References(val version: Int, val names: Set<String>, val identified: Boolean)

    private val retainedDirectory = Regex("recovery-[1-9][0-9]*")
}
