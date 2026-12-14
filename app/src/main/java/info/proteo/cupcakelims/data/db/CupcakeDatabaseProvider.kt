package info.proteo.cupcakelims.data.db

import android.content.Context
import androidx.room.Room
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CupcakeDatabaseProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var current: CupcakeDatabase? = null
    private var currentFileName: String? = null
    private var tutorialDatabase: CupcakeDatabase? = null

    @Synchronized
    fun databaseFor(instanceId: String?): CupcakeDatabase {
        val fileName = notebookFileName(instanceId)
        if (TutorialNotebook.isTutorialKey(instanceId)) {
            tutorialDatabase?.let { return it }
            val db = buildManagedDatabase(fileName)
            tutorialDatabase = db
            return db
        }
        current?.let { if (fileName == currentFileName) return it }

        current?.close()
        val db = buildManagedDatabase(fileName)
        current = db
        currentFileName = fileName
        return db
    }

    @Synchronized
    fun closeDatabase(instanceId: String?) {
        val fileName = notebookFileName(instanceId)
        if (TutorialNotebook.isTutorialKey(instanceId)) {
            tutorialDatabase?.close()
            tutorialDatabase = null
            return
        }
        if (currentFileName == fileName) {
            current?.close()
            current = null
            currentFileName = null
        }
    }

    @Synchronized
    internal fun stageRecoveryCopy(instanceId: String?): File {
        val fileName = notebookFileName(instanceId)
        if (TutorialNotebook.isTutorialKey(instanceId)) {
            tutorialDatabase?.let { existing ->
                check(!existing.isOpen) { "Close the notebook before saving a recovery copy." }
                existing.close()
                tutorialDatabase = null
            }
        } else if (currentFileName == fileName) {
            check(current?.isOpen != true) { "Close the notebook before saving a recovery copy." }
            current?.close()
            current = null
            currentFileName = null
        }
        return NotebookRecoveryArchive.stage(context, context.getDatabasePath(fileName))
    }

    @Synchronized
    fun databaseFile(instanceId: String?): File = context.getDatabasePath(notebookFileName(instanceId))

    fun openDetachedDatabase(instanceId: String?): CupcakeDatabase =
        buildManagedDatabase(notebookFileName(instanceId))

    @Synchronized
    fun deleteNotebookFiles(instanceId: String?) {
        closeDatabase(instanceId)
        val fileName = notebookFileName(instanceId)
        val dbFile = context.getDatabasePath(fileName)
        dbFile.delete()
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        File(dbFile.path + "-journal").delete()
        File(dbFile.path + ".restored-meta.json").delete()
        File(dbFile.path + ".generations").deleteRecursively()
    }

    private fun buildManagedDatabase(fileName: String): CupcakeDatabase =
        builder(fileName)
            .openHelperFactory { configuration ->
                NotebookMigrationOpenHelper(configuration) { staged ->
                    val verification = builder(staged.absolutePath).build()
                    try {
                        verification.openHelper.writableDatabase
                    } finally {
                        verification.close()
                    }
                }
            }
            .build()

    internal fun validateTutorialGeneration(file: File) {
        val database = buildManagedDatabase(file.name)
        try {
            check(database.openHelper.writableDatabase.isOpen)
        } finally {
            database.close()
        }
    }

    private fun notebookFileName(instanceId: String?): String =
        if (TutorialNotebook.isTutorialKey(instanceId)) TutorialNotebook.selectedDatabaseName(context)
        else "cupcake-${instanceId ?: "standalone"}.db"

    private fun builder(fileName: String) =
        Room.databaseBuilder(context, CupcakeDatabase::class.java, fileName).addMigrations(*notebookMigrations)
}
