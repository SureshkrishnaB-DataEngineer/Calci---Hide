package io.github.sureshkrishnab.vaultshield.security

import com.google.crypto.tink.StreamingAead
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.channels.SeekableByteChannel
import java.nio.charset.StandardCharsets
import java.nio.file.StandardOpenOption

/**
 * Streams large media files through Google Tink StreamingAead (AES256_GCM_HKDF_4KB)
 * so zero plaintext temp files are ever written to cache or external storage.
 */
class VaultStreamCipher(
    private val streamingAead: StreamingAead
) {
    fun encryptStream(
        input: InputStream,
        destinationFile: File,
        associatedDataId: String
    ): Long {
        destinationFile.parentFile?.mkdirs()
        val aad = associatedDataId.toByteArray(StandardCharsets.UTF_8)
        var totalPlaintextBytes = 0L
        FileOutputStream(destinationFile).use { fos ->
            streamingAead.newEncryptingStream(fos, aad).use { encryptingOut ->
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    encryptingOut.write(buffer, 0, read)
                    totalPlaintextBytes += read
                }
                encryptingOut.flush()
            }
        }
        return totalPlaintextBytes
    }

    fun encryptBytes(
        plaintext: ByteArray,
        destinationFile: File,
        associatedDataId: String
    ) {
        destinationFile.parentFile?.mkdirs()
        val aad = associatedDataId.toByteArray(StandardCharsets.UTF_8)
        FileOutputStream(destinationFile).use { fos ->
            streamingAead.newEncryptingStream(fos, aad).use { out ->
                out.write(plaintext)
                out.flush()
            }
        }
    }

    fun decryptToOutputStream(
        encryptedFile: File,
        output: OutputStream,
        associatedDataId: String
    ): Long {
        val aad = associatedDataId.toByteArray(StandardCharsets.UTF_8)
        var totalBytes = 0L
        FileInputStream(encryptedFile).use { fis ->
            streamingAead.newDecryptingStream(fis, aad).use { decryptingIn ->
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                while (true) {
                    val read = decryptingIn.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    totalBytes += read
                }
                output.flush()
            }
        }
        return totalBytes
    }

    fun decryptToMemory(
        encryptedFile: File,
        associatedDataId: String,
        maxBytes: Int = MAX_RAM_IMAGE_BYTES
    ): ByteArray {
        val aad = associatedDataId.toByteArray(StandardCharsets.UTF_8)
        val baos = ByteArrayOutputStream()
        FileInputStream(encryptedFile).use { fis ->
            streamingAead.newDecryptingStream(fis, aad).use { decryptingIn ->
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var total = 0
                while (true) {
                    val read = decryptingIn.read(buffer)
                    if (read <= 0) break
                    total += read
                    require(total <= maxBytes) { "Blob exceeds in-memory decode cap ($maxBytes bytes)" }
                    baos.write(buffer, 0, read)
                }
            }
        }
        return baos.toByteArray()
    }

    fun openSeekableDecryptChannel(
        encryptedFile: File,
        associatedDataId: String
    ): SeekableByteChannel {
        val aad = associatedDataId.toByteArray(StandardCharsets.UTF_8)
        val rawChannel = FileChannel.open(encryptedFile.toPath(), StandardOpenOption.READ)
        return try {
            streamingAead.newSeekableDecryptingChannel(rawChannel, aad)
        } catch (t: Throwable) {
            runCatching { rawChannel.close() }
            throw t
        }
    }

    fun openDecryptingStream(
        encryptedFile: File,
        associatedDataId: String
    ): InputStream {
        val aad = associatedDataId.toByteArray(StandardCharsets.UTF_8)
        val fis = FileInputStream(encryptedFile)
        return try {
            streamingAead.newDecryptingStream(fis, aad)
        } catch (t: Throwable) {
            runCatching { fis.close() }
            throw t
        }
    }

    companion object {
        const val STREAM_BUFFER_BYTES = 64 * 1024
        const val MAX_RAM_IMAGE_BYTES = 32 * 1024 * 1024
    }
}
