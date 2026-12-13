package info.proteo.cupcakelims.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class SyncedServerAttachmentCandidate(
    val clientId: String,
    val fileUrl: String,
    val annotationType: String
) {
    val attachmentId: String
        get() = PortableRecordValuesV1.canonicalId(clientId)
}

internal object NotebookBackupExport {
    const val BACKUP_MIME_TYPE = "application/octet-stream"

    sealed class Stage(open val label: String) {
        data class DownloadingAttachments(
            val completed: Int,
            val total: Int,
            val downloadedBytes: Long
        ) : Stage(
            "Downloading server attachments ($completed/$total, ${maxOf(1L, downloadedBytes / 1024L)} KB)…"
        )
        data object Snapshotting : Stage("Snapshotting notebook records and attachments…")
        data object Encrypting : Stage("Encrypting backup archive…")
        data object Verifying : Stage("Verifying encrypted backup integrity…")
        data object Saving : Stage("Saving encrypted backup file…")
        data object VerifyingSaved : Stage("Verifying saved backup copy…")
    }

    enum class ReadBackResult {
        Verified,
        SkippedUnavailable,
        Mismatch
    }

    data class Summary(
        val byteCount: Long,
        val sha256: String,
        val excludedAttachmentCount: Int,
        val recordEntryCount: Int,
        val attachmentEntryCount: Int,
        val downloadedServerAttachmentCount: Int = 0,
        val failedServerAttachmentCount: Int = 0
    )

    data class StagedExport(
        val stagingDirectory: File,
        val archiveFile: File,
        val summary: Summary
    ) {
        fun discard() {
            stagingDirectory.deleteRecursively()
        }
    }

    suspend fun syncedServerAttachments(database: CupcakeDatabase): List<SyncedServerAttachmentCandidate> =
        withContext(Dispatchers.IO) {
            database.stepAnnotationDao().all()
                .filter { it.pendingFileName == null && it.serverId != null && !it.fileUrl.isNullOrBlank() }
                .map { SyncedServerAttachmentCandidate(it.clientId, it.fileUrl!!, it.annotationType) }
                .sortedBy { it.attachmentId }
        }

    suspend fun prepareVerified(
        context: Context,
        database: CupcakeDatabase,
        attachmentContextKey: String,
        allowLegacyAttachmentFallback: Boolean,
        passphrase: String,
        appVersion: String,
        serverAttachmentsToDownload: List<SyncedServerAttachmentCandidate> = emptyList(),
        downloadServerAttachment: (suspend (SyncedServerAttachmentCandidate, File) -> Unit)? = null,
        onStage: (Stage) -> Unit
    ): StagedExport = withContext(Dispatchers.IO) {
        val checkCancelled: () -> Unit = { ensureActive() }
        val stagingDir = NotebookBackupFiles.createStagingDirectory(File(context.cacheDir, "cupcake-export"))
        var keepStaging = false
        try {
            val downloadedMap = mutableMapOf<String, File>()
            var downloadedCount = 0
            var failedDownloadCount = 0
            if (serverAttachmentsToDownload.isNotEmpty() && downloadServerAttachment != null) {
                val downloadDir = File(stagingDir, "downloaded").apply { mkdirs() }
                var totalBytes = 0L
                val totalCount = serverAttachmentsToDownload.size
                onStage(Stage.DownloadingAttachments(0, totalCount, 0L))
                serverAttachmentsToDownload.forEachIndexed { index, candidate ->
                    checkCancelled()
                    val target = File(downloadDir, "${candidate.attachmentId}.bin")
                    try {
                        downloadServerAttachment(candidate, target)
                        if (target.isFile && target.length() > 0L) {
                            downloadedMap[candidate.attachmentId] = target
                            downloadedCount++
                            totalBytes += target.length()
                        } else {
                            target.delete()
                            failedDownloadCount++
                        }
                    } catch (e: CancellationException) {
                        target.delete()
                        throw e
                    } catch (_: Throwable) {
                        target.delete()
                        failedDownloadCount++
                    }
                    onStage(Stage.DownloadingAttachments(index + 1, totalCount, totalBytes))
                }
            }

            val payloadFile = File(stagingDir, "payload.bin")
            val archiveFile = File(stagingDir, "notebook.cupcakebackup")

            onStage(Stage.Snapshotting)
            NotebookBackupSnapshot.writeSupportedPayload(
                context = context,
                database = database,
                destination = payloadFile,
                appVersion = appVersion,
                attachmentContextKey = attachmentContextKey,
                allowLegacyAttachmentFallback = allowLegacyAttachmentFallback,
                downloadedServerAttachments = downloadedMap
            )
            File(stagingDir, "downloaded").deleteRecursively()
            checkCancelled()

            onStage(Stage.Encrypting)
            NotebookBackupEnvelope.encrypt(
                source = payloadFile,
                destination = archiveFile,
                passphrase = passphrase,
                checkCancelled = checkCancelled
            )
            payloadFile.delete()
            checkCancelled()

            onStage(Stage.Verifying)
            val verifyDir = File(stagingDir, "verify").apply { mkdirs() }
            val manifest = try {
                val decrypted = File(verifyDir, "decrypted.bin")
                val extracted = File(verifyDir, "extracted")
                NotebookBackupEnvelope.decrypt(
                    source = archiveFile,
                    destination = decrypted,
                    passphrase = passphrase,
                    maximumPlaintextBytes = 4L * 1024 * 1024 * 1024,
                    checkCancelled = checkCancelled
                )
                NotebookBackupPayload.extract(
                    source = decrypted,
                    destination = extracted,
                    maximumExtractedBytes = 4L * 1024 * 1024 * 1024,
                    checkCancelled = checkCancelled
                )
            } finally {
                verifyDir.deleteRecursively()
            }

            val (byteCount, sha256) = hashFile(archiveFile, checkCancelled)
            val summary = Summary(
                byteCount = byteCount,
                sha256 = sha256,
                excludedAttachmentCount = manifest.metadata.excludedAttachments.size,
                recordEntryCount = manifest.entries.count { it.kind == NotebookBackupPayload.EntryKind.Records },
                attachmentEntryCount = manifest.entries.count { it.kind == NotebookBackupPayload.EntryKind.Attachment },
                downloadedServerAttachmentCount = downloadedCount,
                failedServerAttachmentCount = failedDownloadCount
            )
            keepStaging = true
            StagedExport(stagingDir, archiveFile, summary)
        } finally {
            if (!keepStaging) {
                stagingDir.deleteRecursively()
            }
        }
    }

    suspend fun writeAndVerifyToUri(
        context: Context,
        staged: StagedExport,
        destinationUri: Uri,
        onStage: (Stage) -> Unit
    ): ReadBackResult = withContext(Dispatchers.IO) {
        val checkCancelled: () -> Unit = { ensureActive() }
        onStage(Stage.Saving)
        try {
            val output = context.contentResolver.openOutputStream(destinationUri, "w")
                ?: throw IOException("Could not open destination for writing")
            output.use { out ->
                staged.archiveFile.inputStream().buffered().use { input ->
                    val buffer = ByteArray(1_048_576)
                    while (true) {
                        checkCancelled()
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
        } catch (e: Throwable) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, destinationUri) }
            throw e
        }

        onStage(Stage.VerifyingSaved)
        val readBack = verifySavedUri(context, destinationUri, staged.summary.sha256, staged.summary.byteCount, checkCancelled)
        if (readBack == ReadBackResult.Mismatch) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, destinationUri) }
        }
        readBack
    }

    internal fun verifySavedUri(
        context: Context,
        uri: Uri,
        expectedSha256: String,
        expectedByteCount: Long,
        checkCancelled: () -> Unit = {}
    ): ReadBackResult {
        val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            ?: return ReadBackResult.SkippedUnavailable
        return runCatching {
            input.use { stream ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(1_048_576)
                var total = 0L
                while (true) {
                    checkCancelled()
                    val read = stream.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                    total += read
                }
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (total == expectedByteCount && actualHex == expectedSha256) {
                    ReadBackResult.Verified
                } else {
                    ReadBackResult.Mismatch
                }
            }
        }.getOrDefault(ReadBackResult.SkippedUnavailable)
    }

    fun defaultBackupFileName(now: Date = Date()): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US)
        return "Cupcake-Backup-${formatter.format(now)}.cupcakebackup"
    }

    private fun hashFile(file: File, checkCancelled: () -> Unit): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(1_048_576)
            while (true) {
                checkCancelled()
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
                total += read
            }
        }
        return total to digest.digest().joinToString("") { "%02x".format(it) }
    }
}
