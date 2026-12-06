package info.proteo.cupcakelims.session.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PendingAnnotationFileStorage @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val directory: File
        get() = File(context.filesDir, "pending_annotation_files").apply { mkdirs() }

    fun persist(bytes: ByteArray, clientId: String, fileExtension: String): String {
        val fileName = "$clientId.$fileExtension"
        File(directory, fileName).writeBytes(bytes)
        return fileName
    }

    fun file(fileName: String): File = File(directory, fileName)

    fun remove(fileName: String) {
        file(fileName).delete()
    }
}
