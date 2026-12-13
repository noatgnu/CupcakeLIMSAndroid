package info.proteo.cupcakelims.data.db

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import java.io.DataInputStream
import java.io.EOFException
import java.io.File

internal fun openNotebookReadOnly(file: File): SQLiteDatabase {
    val header = ByteArray(sqliteHeader.size)
    try {
        DataInputStream(file.inputStream()).use { it.readFully(header) }
    } catch (_: EOFException) {
        throw unreadableNotebook()
    }
    if (!header.contentEquals(sqliteHeader)) throw unreadableNotebook()

    return SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) {
        throw unreadableNotebook()
    }
}

internal fun unreadableNotebook(): SQLiteDatabaseCorruptException =
    SQLiteDatabaseCorruptException("The local notebook database cannot be read.")

private val sqliteHeader = "SQLite format 3\u0000".encodeToByteArray()
