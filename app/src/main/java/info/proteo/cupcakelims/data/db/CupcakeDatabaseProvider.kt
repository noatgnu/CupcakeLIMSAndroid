package info.proteo.cupcakelims.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

internal val projectMembershipMigration = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE jobs ADD COLUMN projectId INTEGER")
        db.execSQL("ALTER TABLE sessions ADD COLUMN projectIds TEXT NOT NULL DEFAULT '[]'")
    }
}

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
            .addMigrations(projectMembershipMigration)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
        current = db
        currentFileName = fileName
        return db
    }
}
