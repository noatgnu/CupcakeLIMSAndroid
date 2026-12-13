package info.proteo.cupcakelims.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File

internal class NotebookMigrationOpenHelper(
    private val configuration: SupportSQLiteOpenHelper.Configuration,
    private val migrate: (File) -> Unit
) : SupportSQLiteOpenHelper {
    private var delegate: SupportSQLiteOpenHelper? = null
    private var writeAheadLogging = false

    override val databaseName: String? get() = configuration.name
    override val writableDatabase: SupportSQLiteDatabase get() = helper().writableDatabase
    override val readableDatabase: SupportSQLiteDatabase get() = helper().readableDatabase

    @Synchronized
    private fun helper(): SupportSQLiteOpenHelper {
        delegate?.let { return it }
        val name = checkNotNull(configuration.name)
        val original = configuration.context.getDatabasePath(name)
        val selected = NotebookMigrationStorage(configuration.context).prepare(original, configuration.callback.version, migrate)
        return FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
                .name(selected.absolutePath)
                .callback(preserveOnCorruption(configuration.callback))
                .allowDataLossOnRecovery(false)
                .build()
        ).also {
            it.setWriteAheadLoggingEnabled(writeAheadLogging)
            delegate = it
        }
    }

    private fun preserveOnCorruption(callback: SupportSQLiteOpenHelper.Callback): SupportSQLiteOpenHelper.Callback =
        object : SupportSQLiteOpenHelper.Callback(callback.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) = callback.onConfigure(db)
            override fun onCreate(db: SupportSQLiteDatabase) = callback.onCreate(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                callback.onUpgrade(db, oldVersion, newVersion)
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                callback.onDowngrade(db, oldVersion, newVersion)
            override fun onOpen(db: SupportSQLiteDatabase) = callback.onOpen(db)
            override fun onCorruption(db: SupportSQLiteDatabase) {
                throw unreadableNotebook()
            }
        }

    @Synchronized
    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        writeAheadLogging = enabled
        delegate?.setWriteAheadLoggingEnabled(enabled)
    }

    @Synchronized
    override fun close() {
        delegate?.close()
        delegate = null
    }
}
