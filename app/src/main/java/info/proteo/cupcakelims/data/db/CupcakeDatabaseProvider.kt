package info.proteo.cupcakelims.data.db

import android.content.Context
import androidx.room.Room
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CupcakeDatabaseProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var current: CupcakeDatabase? = null
    private var currentFileName: String? = null

    @Synchronized
    fun databaseFor(instanceId: String?): CupcakeDatabase {
        val fileName = notebookFileName(instanceId)
        current?.let { if (fileName == currentFileName) return it }

        current?.close()
        val db = builder(fileName)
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
        current = db
        currentFileName = fileName
        return db
    }

    @Synchronized
    internal fun stageRecoveryCopy(instanceId: String?): File {
        val fileName = notebookFileName(instanceId)
        if (currentFileName == fileName) {
            check(current?.isOpen != true) { "Close the notebook before saving a recovery copy." }
            current?.close()
            current = null
            currentFileName = null
        }
        return NotebookRecoveryArchive.stage(context, context.getDatabasePath(fileName))
    }

    @Synchronized
    fun databaseFile(instanceId: String?): File = context.getDatabasePath(notebookFileName(instanceId))

    fun openDetachedDatabase(instanceId: String?): CupcakeDatabase {
        val fileName = notebookFileName(instanceId)
        return builder(fileName)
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
    }

    @Synchronized
    fun deleteNotebookFiles(instanceId: String?) {
        val fileName = notebookFileName(instanceId)
        if (currentFileName == fileName) {
            current?.close()
            current = null
            currentFileName = null
        }
        val dbFile = context.getDatabasePath(fileName)
        dbFile.delete()
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        File(dbFile.path + "-journal").delete()
        File(dbFile.path + ".restored-meta.json").delete()
    }

    private fun notebookFileName(instanceId: String?): String = "cupcake-${instanceId ?: "standalone"}.db"

    private fun builder(fileName: String) =
        Room.databaseBuilder(context, CupcakeDatabase::class.java, fileName).addMigrations(*notebookMigrations)
}
