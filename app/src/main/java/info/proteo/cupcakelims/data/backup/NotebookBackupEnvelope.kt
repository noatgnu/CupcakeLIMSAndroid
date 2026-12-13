package info.proteo.cupcakelims.data.backup

import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal object NotebookBackupEnvelope {
    private val magic = "CUPCAKEB".encodeToByteArray()
    private val keyInfo = "Cupcake notebook backup v1".encodeToByteArray()
    private val random = SecureRandom()
    private const val version: Byte = 1
    private const val rounds = 600_000
    private const val maxRounds = 2_000_000
    private const val headerSize = 37
    private const val chunkSize = 1_048_576
    private const val tagSize = 16
    private const val keySize = 32
    private const val maxPayloadBytes = 64L * 1024 * 1024 * 1024

    internal enum class Failure {
        InvalidPassphrase, UnsupportedFormat, MalformedFile, AuthenticationFailed, SizeLimitExceeded
    }

    internal class EnvelopeException(val failure: Failure, cause: Throwable? = null) : IOException(failure.name, cause)

    fun encrypt(source: File, destination: File, passphrase: String, checkCancelled: () -> Unit = {}) {
        val entropy = ByteArray(24).also(random::nextBytes)
        val header = Header(magic + byteArrayOf(version) + encode(rounds) + entropy)
        val key = header.key(passphrase, checkCancelled)
        transform(source, destination, checkCancelled) { input, output ->
            output.write(header.bytes)
            val buffer = ByteArray(chunkSize)
            var index = 0
            var remaining = maxPayloadBytes
            try {
                while (true) {
                    checkCancelled()
                    val length = input.readChunk(buffer)
                    if (length.toLong() > remaining) throw EnvelopeException(Failure.SizeLimitExceeded)
                    remaining -= length
                    val lengthBytes = encode(length)
                    val cipher = header.cipher(Cipher.ENCRYPT_MODE, key, index, lengthBytes)
                    output.write(lengthBytes)
                    output.write(cipher.doFinal(buffer, 0, length))
                    if (length == 0) break
                    index++
                }
            } finally {
                buffer.fill(0)
            }
        }
    }

    fun decrypt(
        source: File, destination: File, passphrase: String, maximumPlaintextBytes: Long,
        checkCancelled: () -> Unit = {}
    ) {
        require(maximumPlaintextBytes >= 0)
        transform(source, destination, checkCancelled) { input, output ->
            val header = Header(input.readExactly(headerSize))
            val key = header.key(passphrase, checkCancelled)
            var index = 0
            var remaining = minOf(maxPayloadBytes, maximumPlaintextBytes)
            var sawShortFrame = false
            while (true) {
                checkCancelled()
                val lengthBytes = input.readExactly(4)
                val length = ByteBuffer.wrap(lengthBytes).int
                if (length !in 0..chunkSize || (sawShortFrame && length != 0)) {
                    throw EnvelopeException(Failure.MalformedFile)
                }
                if (length.toLong() > remaining) throw EnvelopeException(Failure.SizeLimitExceeded)
                val sealed = input.readExactly(length + tagSize)
                val cipher = header.cipher(Cipher.DECRYPT_MODE, key, index, lengthBytes)
                val plaintext = try {
                    cipher.doFinal(sealed)
                } catch (error: AEADBadTagException) {
                    throw EnvelopeException(Failure.AuthenticationFailed, error)
                }
                if (length == 0) {
                    if (input.read() != -1) throw EnvelopeException(Failure.MalformedFile)
                    break
                }
                try {
                    output.write(plaintext)
                } finally {
                    plaintext.fill(0)
                }
                remaining -= length
                sawShortFrame = length < chunkSize
                index++
            }
        }
    }

    private class Header(val bytes: ByteArray) {
        private val iterations = ByteBuffer.wrap(bytes, 9, 4).int

        init {
            if (!bytes.copyOfRange(0, 8).contentEquals(magic) || bytes[8] != version || iterations !in rounds..maxRounds) {
                throw EnvelopeException(Failure.UnsupportedFormat)
            }
        }

        fun cipher(mode: Int, key: SecretKeySpec, index: Int, length: ByteArray): Cipher {
            val frameIndex = encode(index)
            val nonce = bytes.copyOfRange(29, headerSize) + frameIndex
            return Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, key, GCMParameterSpec(tagSize * 8, nonce))
                updateAAD(bytes)
                updateAAD(frameIndex)
                updateAAD(length)
            }
        }

        fun key(passphrase: String, checkCancelled: () -> Unit): SecretKeySpec {
            val normalized = Normalizer.normalize(passphrase, Normalizer.Form.NFC)
            if (!Charsets.UTF_8.newEncoder().canEncode(normalized)) throw EnvelopeException(Failure.InvalidPassphrase)
            val password = normalized.encodeToByteArray()
            try {
                if (password.size !in 1..1024) throw EnvelopeException(Failure.InvalidPassphrase)
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec(password, "HmacSHA256"))
                val root = pbkdf2Block(mac, bytes.copyOfRange(13, 29), iterations, checkCancelled)
                try {
                    mac.init(SecretKeySpec(ByteArray(keySize), "HmacSHA256"))
                    val extracted = mac.doFinal(root)
                    try {
                        mac.init(SecretKeySpec(extracted, "HmacSHA256"))
                        val expanded = mac.doFinal(keyInfo + byteArrayOf(1))
                        try {
                            return SecretKeySpec(expanded, "AES")
                        } finally {
                            expanded.fill(0)
                        }
                    } finally {
                        extracted.fill(0)
                    }
                } finally {
                    root.fill(0)
                }
            } finally {
                password.fill(0)
            }
        }
    }

    private fun pbkdf2Block(mac: Mac, salt: ByteArray, iterations: Int, checkCancelled: () -> Unit): ByteArray {
        var current = mac.doFinal(salt + encode(1))
        var next = ByteArray(keySize)
        val block = current.copyOf()
        try {
            for (iteration in 1 until iterations) {
                if (iteration % 16_384 == 0) checkCancelled()
                mac.update(current)
                mac.doFinal(next, 0)
                for (index in block.indices) {
                    block[index] = (block[index].toInt() xor next[index].toInt()).toByte()
                }
                val previous = current
                current = next
                next = previous
            }
            return block
        } catch (error: Exception) {
            block.fill(0)
            throw error
        } finally {
            current.fill(0)
            next.fill(0)
        }
    }

    private fun encode(value: Int): ByteArray = ByteBuffer.allocate(4).putInt(value).array()

    private fun DataInputStream.readChunk(bytes: ByteArray): Int {
        var total = 0
        while (total < bytes.size) {
            val count = read(bytes, total, bytes.size - total)
            if (count == -1) break
            total += count
        }
        return total
    }

    private fun DataInputStream.readExactly(count: Int): ByteArray {
        val bytes = ByteArray(count)
        try {
            readFully(bytes)
        } catch (error: EOFException) {
            throw EnvelopeException(Failure.MalformedFile, error)
        }
        return bytes
    }

    private fun transform(
        source: File, destination: File, checkCancelled: () -> Unit,
        work: (DataInputStream, OutputStream) -> Unit
    ) {
        checkCancelled()
        val staging = NotebookBackupFiles.createStagingFile(destination)
        try {
            DataInputStream(source.inputStream().buffered()).use { input ->
                FileOutputStream(staging).use { file ->
                    val output = file.buffered()
                    work(input, output)
                    checkCancelled()
                    output.flush()
                    file.fd.sync()
                }
            }
            checkCancelled()
            NotebookBackupFiles.publish(staging, destination)
        } finally {
            staging.delete()
        }
    }
}
