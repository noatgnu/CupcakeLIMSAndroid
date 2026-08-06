package info.proteo.cupcakelims.data.db

import android.content.Context
import androidx.room.Room
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Each known server instance (plus "standalone") gets its own isolated Room
 * database file — mirrors `KnownInstance.storeFileName` (doc 01, doc 07 §1).
 * Callers always ask for "the current DB" rather than holding a fixed DAO,
 * since the active instance can change at runtime.
 */
@Singleton
class CupcakeDatabaseProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var current: CupcakeDatabase? = null
    private var currentFileName: String? = null

    @Synchronized
    fun databaseFor(instanceId: String?): CupcakeDatabase {
        val fileName = "cupcake-${instanceId ?: "standalone"}.db"
        current?.let { if (fileName == currentFileName) return it }

        current?.close()
        val db = Room.databaseBuilder(context, CupcakeDatabase::class.java, fileName)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
        current = db
        currentFileName = fileName
        return db
    }
}
