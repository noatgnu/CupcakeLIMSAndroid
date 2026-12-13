package info.proteo.cupcakelims.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID

internal class NotebookMigrationStorage(private val context: Context) {
    fun prepare(original: File, targetVersion: Int, migrate: (File) -> Unit): File = synchronized(fileAccessLock) {
        val generations = original.resolveSibling("${original.name}.generations")
        val entries = if (generations.exists()) {
            generations.listFiles() ?: throw IOException("Could not read notebook generations")
        } else {
            emptyArray()
        }
        entries.filter { it.isDirectory && temporaryName.matches(it.name) }.forEach { it.deleteRecursively() }
        val published = entries.mapNotNull { directory ->
            directory.name.toIntOrNull()?.let { version -> version to directory }
        }.maxByOrNull { it.first }?.second
        val source = published?.resolve(original.name) ?: original
        if (!source.isFile) {
            if (published != null || source.exists() || companion(source, "-wal").exists()) {
                throw SQLiteException("Notebook database is missing")
            }
            return source
        }

        val before = openNotebookReadOnly(source).use { database ->
            val version = database.version
            if (version >= targetVersion) {
                if (published != null) {
                    pruneObsoleteGenerations(generations, published)
                }
                return source
            }
            if (version < 1) throw SQLiteException("Notebook schema version is unavailable")
            MigrationContents(version, pendingFiles(database), outboxCount(database))
        }
        ensureDirectory(generations)
        saveRecoveryAttachments(generations, original, before)

        val staging = createTemporaryDirectory(generations, "staging")
        try {
            val staged = staging.resolve(original.name)
            copyAndSync(source, staged)
            val wal = companion(source, "-wal")
            if (wal.exists()) copyAndSync(wal, companion(staged, "-wal"))
            migrate(staged)
            openNotebookReadOnly(staged).use { database ->
                database.rawQuery("PRAGMA quick_check", null).use { result ->
                    check(result.moveToFirst() && result.getString(0) == "ok" && !result.moveToNext()) {
                        "Migrated notebook failed its database integrity check"
                    }
                }
                check(database.version == targetVersion)
                check(pendingFiles(database) == before.pendingFiles) { "Migrated notebook lost pending attachment references" }
                check(outboxCount(database) == before.outboxCount) { "Migrated notebook lost pending changes" }
            }

            val destination = generations.resolve(targetVersion.toString())
            syncFile(staged)
            companion(staged, "-wal").takeIf { it.isFile }?.let(::syncFile)
            publishDirectory(staging, destination)
            return destination.resolve(original.name)
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private fun saveRecoveryAttachments(generations: File, original: File, before: MigrationContents) {
        val recovery = generations.resolve("recovery-${before.version}")
        val contextKey = PendingAnnotationFileStorage.contextKeyForDatabaseFile(original)
        PendingAnnotationFileStorage.withStableFiles {
            val resolved = before.pendingFiles.associateWith { name ->
                PendingAnnotationFileStorage.resolveExistingFile(context, name, contextKey)
                    ?: throw IOException("A pending notebook attachment is missing")
            }
            if (recovery.isDirectory) {
                for (name in before.pendingFiles) {
                    if (!recovery.resolve(name).isFile) throw IOException("A recovery attachment is missing")
                }
            } else {
                val temporary = createTemporaryDirectory(generations, "attachments")
                try {
                    for ((name, source) in resolved) {
                        copyAndSync(source, temporary.resolve(name))
                    }
                    publishDirectory(temporary, recovery)
                } finally {
                    if (temporary.exists()) temporary.deleteRecursively()
                }
            }
        }
    }

    private fun pendingFiles(database: SQLiteDatabase): Set<String> {
        if (!hasColumn(database, "step_annotations", "pendingFileName")) return emptySet()
        return buildSet {
            database.rawQuery("SELECT DISTINCT pendingFileName FROM step_annotations WHERE pendingFileName IS NOT NULL", null).use { rows ->
                while (rows.moveToNext()) {
                    val name = rows.getString(0)
                    if (name.isBlank() || name == "." || name == ".." || File(name).name != name) {
                        throw SQLiteException("Invalid pending notebook attachment name")
                    }
                    add(name)
                }
            }
        }
    }

    private fun outboxCount(database: SQLiteDatabase): Long {
        if (!hasColumn(database, "outbox", "id")) return 0
        return database.rawQuery("SELECT COUNT(*) FROM outbox", null).use { row ->
            check(row.moveToFirst())
            row.getLong(0)
        }
    }

    private fun hasColumn(database: SQLiteDatabase, table: String, column: String): Boolean =
        database.rawQuery("PRAGMA table_info($table)", null).use { rows ->
            val nameIndex = rows.getColumnIndexOrThrow("name")
            while (rows.moveToNext()) {
                if (rows.getString(nameIndex) == column) return true
            }
            false
        }

    private fun pruneObsoleteGenerations(generations: File, activeDirectory: File) {
        val marker = activeDirectory.resolve(".launch-verified")
        if (!marker.isFile) {
            runCatching { marker.writeText("ok", Charsets.UTF_8) }
            return
        }
        val entries = generations.listFiles() ?: return
        val published = entries.mapNotNull { directory ->
            val version = directory.name.toIntOrNull()
            if (version != null && version > 0 && directory.name == version.toString() && directory.isDirectory) {
                version to directory
            } else {
                null
            }
        }.sortedBy { it.first }
        if (published.size <= 2) return

        val toRemove = published.dropLast(2)
        val oldestRetainedVersion = published[published.size - 2].first
        for ((_, obsoleteDir) in toRemove) {
            obsoleteDir.deleteRecursively()
        }
        for (dir in entries) {
            if (!dir.isDirectory || !dir.name.startsWith("recovery-")) continue
            val version = dir.name.removePrefix("recovery-").toIntOrNull() ?: continue
            if (version < oldestRetainedVersion) {
                dir.deleteRecursively()
            }
        }
    }

    private fun companion(database: File, suffix: String): File = database.resolveSibling(database.name + suffix)

    private fun ensureDirectory(directory: File) {
        if (directory.isDirectory) return
        if (!directory.mkdirs()) throw IOException("Could not create notebook recovery directory")
        syncDirectory(checkNotNull(directory.parentFile))
    }

    private fun createTemporaryDirectory(parent: File, prefix: String): File =
        parent.resolve("$prefix-${UUID.randomUUID()}").also { directory ->
            if (!directory.mkdir()) throw IOException("Could not create notebook staging directory")
        }

    private fun publishDirectory(staging: File, destination: File) {
        syncDirectory(staging)
        if (destination.exists() || !staging.renameTo(destination)) {
            throw IOException("Could not publish notebook recovery data")
        }
        syncDirectory(checkNotNull(destination.parentFile))
    }

    private fun syncDirectory(directory: File) {
        try {
            val descriptor = Os.open(directory.path, OsConstants.O_RDONLY, 0)
            try {
                Os.fsync(descriptor)
            } finally {
                Os.close(descriptor)
            }
        } catch (error: ErrnoException) {
            throw IOException("Could not sync notebook recovery data", error)
        }
    }

    private fun syncFile(file: File) {
        RandomAccessFile(file, "rw").use { it.fd.sync() }
    }

    private fun copyAndSync(source: File, destination: File) {
        source.inputStream().use { input ->
            destination.outputStream().use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        }
    }

    private data class MigrationContents(val version: Int, val pendingFiles: Set<String>, val outboxCount: Long)

    companion object {
        internal val fileAccessLock = Any()
        private val temporaryName = Regex("(staging|attachments)-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    }
}
