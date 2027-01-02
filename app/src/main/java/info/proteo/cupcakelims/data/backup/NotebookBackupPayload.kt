package info.proteo.cupcakelims.data.backup

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal object NotebookBackupPayload {
    private const val recordSchemaVersion = 1
    private val magic = "CUPPAY01".encodeToByteArray()
    private const val bufferSize = 1_048_576
    private const val maxManifestBytes = 1_048_576
    private const val maxEntries = 8_192
    private const val maxPayloadBytes = 64L * 1024 * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true }
    private val recordName = Regex("[a-z0-9_]{1,64}")
    private val digest = Regex("[0-9a-f]{64}")

    enum class Failure { InvalidManifest, UnsupportedRecordSchema, SizeLimitExceeded, InvalidContents }
    class PayloadException(
        val failure: Failure, cause: Throwable? = null, val recordSchemaVersion: Int? = null
    ) : IOException(failure.name, cause)

    @Serializable
    enum class Platform(val displayName: String) {
        @SerialName("apple") Apple("Apple"),
        @SerialName("android") Android("Android"),
        @SerialName("windows") Windows("Windows")
    }

    @Serializable
    enum class EntryKind {
        @SerialName("records") Records,
        @SerialName("attachment") Attachment
    }

    @Serializable
    data class Metadata(val platform: Platform, val appVersion: String, val schemaVersion: String, val excludedAttachments: List<String>)

    data class Source(val kind: EntryKind, val identifier: String, val file: File)

    @Serializable
    data class Entry(val kind: EntryKind, val identifier: String, val byteCount: Long, val sha256: String) {
        val path: String
            get() = when (kind) {
                EntryKind.Records -> "records/$identifier.ndjson"
                EntryKind.Attachment -> "attachments/$identifier.bin"
            }
    }

    @Serializable
    data class Manifest(val version: Int, val recordSchemaVersion: Int, val metadata: Metadata, val entries: List<Entry>)

    fun write(metadata: Metadata, sources: List<Source>, destination: File, checkCancelled: () -> Unit = {}) {
        if (sources.size > maxEntries) throw PayloadException(Failure.SizeLimitExceeded)
        var remaining = maxPayloadBytes
        val entries = sources.map { source ->
            val file = source.file.absoluteFile
            if (!file.isFile || file.canonicalFile != file.parentFile?.canonicalFile?.resolve(file.name)) {
                throw PayloadException(Failure.InvalidContents)
            }
            val size = file.length()
            if (size > remaining) throw PayloadException(Failure.SizeLimitExceeded)
            remaining -= size
            val hash = DataInputStream(file.inputStream().buffered()).use { input ->
                val result = transfer(input, null, size, checkCancelled)
                if (input.read() != -1) throw PayloadException(Failure.InvalidContents)
                result
            }
            Entry(source.kind, source.identifier, size, hash)
        }
        val manifest = Manifest(1, recordSchemaVersion, metadata, entries)
        validate(manifest, maxPayloadBytes)
        val encoded = json.encodeToString(manifest).encodeToByteArray()
        if (encoded.size > maxManifestBytes || magic.size + 4L + encoded.size > remaining) {
            throw PayloadException(Failure.SizeLimitExceeded)
        }
        val staging = NotebookBackupFiles.createStagingFile(destination)
        try {
            DataOutputStream(staging.outputStream().buffered()).use { output ->
                output.write(magic)
                output.writeInt(encoded.size)
                output.write(encoded)
                for ((source, entry) in sources.zip(entries)) {
                    DataInputStream(source.file.inputStream().buffered()).use { input ->
                        val hash = transfer(input, output, entry.byteCount, checkCancelled)
                        if (hash != entry.sha256 || input.read() != -1) throw PayloadException(Failure.InvalidContents)
                    }
                }
            }
            checkCancelled()
            NotebookBackupFiles.publish(staging, destination)
        } finally {
            staging.delete()
        }
    }

    fun extract(
        source: File, destination: File, maximumExtractedBytes: Long, checkCancelled: () -> Unit = {}
    ): Manifest = DataInputStream(source.inputStream().buffered()).use { input ->
        require(maximumExtractedBytes >= 0)
        if (!input.readExactly(magic.size).contentEquals(magic)) throw PayloadException(Failure.InvalidManifest)
        val length = java.nio.ByteBuffer.wrap(input.readExactly(4)).int
        if (length !in 1..maxManifestBytes) throw PayloadException(Failure.SizeLimitExceeded)
        val manifest = try {
            json.decodeFromString<Manifest>(input.readExactly(length).decodeToString(throwOnInvalidSequence = true))
        } catch (error: SerializationException) {
            throw PayloadException(Failure.InvalidManifest, error)
        } catch (error: java.nio.charset.CharacterCodingException) {
            throw PayloadException(Failure.InvalidManifest, error)
        }
        validate(manifest, minOf(maximumExtractedBytes, maxPayloadBytes - magic.size - 4 - length))
        val staging = NotebookBackupFiles.createStagingDirectory(destination)
        try {
            for (entry in manifest.entries) {
                val file = staging.resolve(entry.path)
                file.parentFile?.mkdirs()
                file.outputStream().buffered().use { output ->
                    if (transfer(input, output, entry.byteCount, checkCancelled) != entry.sha256) {
                        throw PayloadException(Failure.InvalidContents)
                    }
                }
            }
            if (input.read() != -1) throw PayloadException(Failure.InvalidContents)
            checkCancelled()
            NotebookBackupFiles.publish(staging, destination)
            manifest
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun validate(manifest: Manifest, maximumEntryBytes: Long) {
        val metadata = manifest.metadata
        if (manifest.version != 1 || metadata.appVersion.encodeToByteArray().size !in 1..128 ||
            metadata.schemaVersion.encodeToByteArray().size !in 1..128
        ) throw PayloadException(Failure.InvalidManifest)
        if (manifest.recordSchemaVersion <= 0) throw PayloadException(Failure.InvalidManifest)
        if (manifest.recordSchemaVersion != recordSchemaVersion) {
            throw PayloadException(Failure.UnsupportedRecordSchema, recordSchemaVersion = manifest.recordSchemaVersion)
        }
        if (manifest.entries.size + metadata.excludedAttachments.size > maxEntries) throw PayloadException(Failure.SizeLimitExceeded)
        val excluded = metadata.excludedAttachments.toSet()
        if (excluded.size != metadata.excludedAttachments.size || !excluded.all(::isAttachmentId)) {
            throw PayloadException(Failure.InvalidManifest)
        }

        var remaining = maximumEntryBytes
        val paths = mutableSetOf<String>()
        for (entry in manifest.entries) {
            val validId = when (entry.kind) {
                EntryKind.Records -> recordName.matches(entry.identifier)
                EntryKind.Attachment -> isAttachmentId(entry.identifier) && entry.identifier !in excluded
            }
            if (!validId || !digest.matches(entry.sha256) || !paths.add(entry.path) || entry.byteCount < 0) {
                throw PayloadException(Failure.InvalidManifest)
            }
            if (entry.byteCount > remaining) throw PayloadException(Failure.SizeLimitExceeded)
            remaining -= entry.byteCount
        }
    }

    private fun isAttachmentId(value: String): Boolean =
        runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

    private fun transfer(input: DataInputStream, output: OutputStream?, count: Long, checkCancelled: () -> Unit): String {
        var remaining = count
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(minOf(bufferSize.toLong(), count).toInt())
        while (remaining > 0) {
            checkCancelled()
            val length = minOf(remaining, buffer.size.toLong()).toInt()
            input.readExactly(buffer, length)
            hash.update(buffer, 0, length)
            output?.write(buffer, 0, length)
            remaining -= length
        }
        return hash.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    private fun DataInputStream.readExactly(count: Int): ByteArray =
        ByteArray(count).also { readExactly(it, count) }

    private fun DataInputStream.readExactly(bytes: ByteArray, count: Int) {
        try {
            readFully(bytes, 0, count)
        } catch (error: EOFException) {
            throw PayloadException(Failure.InvalidContents, error)
        }
    }
}
