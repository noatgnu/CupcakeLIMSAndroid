package info.proteo.cupcakelims.data.backup

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.IOException
import java.util.UUID

internal object NotebookBackupFiles {
    const val stagingPrefix = ".cupcake-"
    private val publicationLock = Any()

    fun createStagingFile(destination: File): File {
        val staging = File.createTempFile(stagingPrefix, ".tmp", destination.absoluteFile.parentFile)
        try {
            Os.chmod(staging.path, OsConstants.S_IRUSR or OsConstants.S_IWUSR)
            return staging
        } catch (error: ErrnoException) {
            staging.delete()
            throw IOException("Could not protect the temporary backup file", error)
        }
    }

    fun createStagingDirectory(destination: File): File {
        val parent = checkNotNull(destination.absoluteFile.parentFile)
        val staging = parent.resolve("$stagingPrefix${UUID.randomUUID()}")
        try {
            Os.mkdir(staging.path, OsConstants.S_IRUSR or OsConstants.S_IWUSR or OsConstants.S_IXUSR)
        } catch (error: ErrnoException) {
            throw IOException("Could not create the temporary backup directory", error)
        }
        return staging
    }

    fun replace(staging: File, destination: File) = synchronized(publicationLock) {
        try {
            Os.rename(staging.path, destination.absolutePath)
        } catch (error: ErrnoException) {
            throw IOException("Could not save the notebook backup details", error)
        }
    }

    fun publish(staging: File, destination: File) = synchronized(publicationLock) {
        try {
            try {
                Os.lstat(destination.absolutePath)
                throw FileAlreadyExistsException(destination)
            } catch (error: ErrnoException) {
                if (error.errno != OsConstants.ENOENT) throw error
            }
            Os.rename(staging.path, destination.absolutePath)
        } catch (error: ErrnoException) {
            throw IOException("Could not publish the notebook backup", error)
        }
    }
}
