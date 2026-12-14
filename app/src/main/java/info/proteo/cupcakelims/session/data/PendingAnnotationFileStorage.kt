package info.proteo.cupcakelims.session.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PendingAnnotationFileStorage @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun persist(
        bytes: ByteArray,
        clientId: String,
        fileExtension: String,
        contextKey: String? = null
    ): String = synchronized(storageLock) {
        val targetDir = directory(context, contextKey)
        val fileName = "$clientId.$fileExtension"
        targetDir.mkdirs()
        File(targetDir, fileName).writeBytes(bytes)
        fileName
    }

    fun file(
        fileName: String,
        contextKey: String? = null,
        allowLegacyFallback: Boolean = true
    ): File {
        if (contextKey.isNullOrBlank()) {
            return File(directory(context), fileName)
        }
        val scoped = File(directory(context, contextKey), fileName)
        if (scoped.exists() || !allowLegacyFallback) {
            return scoped
        }
        val legacy = File(directory(context), fileName)
        return if (legacy.exists()) legacy else scoped
    }

    fun remove(
        fileName: String,
        contextKey: String? = null,
        allowLegacyFallback: Boolean = true
    ) {
        synchronized(storageLock) {
            if (contextKey.isNullOrBlank()) {
                File(directory(context), fileName).delete()
                return
            }
            val scoped = File(directory(context, contextKey), fileName)
            if (scoped.exists()) {
                scoped.delete()
                return
            }
            if (allowLegacyFallback) {
                val legacy = File(directory(context), fileName)
                if (legacy.exists()) {
                    legacy.delete()
                }
            }
        }
    }

    fun removeContext(contextKey: String) {
        synchronized(storageLock) {
            directory(context, contextKey).deleteRecursively()
        }
    }

    fun removeDatabaseContext(databaseFile: File) {
        synchronized(storageLock) {
            val base = File(File(context.filesDir, "pending_annotation_files"), "contexts")
            File(base, contextKeyForDatabaseFile(databaseFile)).deleteRecursively()
        }
    }

    companion object {
        private val storageLock = Any()

        fun contextKey(instanceId: String?): String = "cupcake-${sanitizeKey(instanceId ?: "standalone")}"

        fun contextKeyForDatabaseFile(databaseFile: File): String =
            sanitizeKey(databaseFile.name.removeSuffix(".db"))

        internal fun directory(context: Context, contextKey: String? = null): File {
            val base = File(context.filesDir, "pending_annotation_files")
            if (contextKey.isNullOrBlank()) return base
            val resolvedKey = if (contextKey == TutorialNotebook.attachmentContextKey()) {
                contextKeyForDatabaseFile(TutorialNotebook.databaseFile(context))
            } else {
                contextKey
            }
            return File(File(base, "contexts"), sanitizeKey(resolvedKey))
        }

        internal fun resolveExistingFile(
            context: Context,
            fileName: String,
            contextKey: String? = null,
            allowLegacyFallback: Boolean = true
        ): File? {
            if (fileName.isBlank() || fileName == "." || fileName == ".." || File(fileName).name != fileName || '\\' in fileName) {
                return null
            }
            val candidates = buildList {
                if (!contextKey.isNullOrBlank()) {
                    add(directory(context, contextKey))
                }
                if (contextKey.isNullOrBlank() || allowLegacyFallback) {
                    add(directory(context))
                }
            }
            for (dir in candidates) {
                val canonicalDir = dir.canonicalFile
                val candidate = canonicalDir.resolve(fileName)
                if (candidate.isFile && candidate.canonicalFile == canonicalDir.resolve(fileName)) {
                    return candidate
                }
            }
            return null
        }

        internal fun <T> withStableFiles(action: () -> T): T = synchronized(storageLock, action)

        private fun sanitizeKey(raw: String): String {
            val cleaned = buildString(raw.length) {
                for (ch in raw) {
                    val ok = ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '.' || ch == '_' || ch == '-'
                    append(if (ok) ch else '_')
                }
            }
            return if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") "default" else cleaned
        }
    }
}
