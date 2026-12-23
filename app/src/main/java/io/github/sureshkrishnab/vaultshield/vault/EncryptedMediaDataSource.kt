package io.github.sureshkrishnab.vaultshield.vault

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import java.io.EOFException
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/**
 * Custom Media3 DataSource backed by Tink StreamingAead SeekableByteChannel.
 * Plays and scrubs encrypted videos/audio with zero plaintext temp files.
 */
@OptIn(UnstableApi::class)
class EncryptedMediaDataSource(
    private val blobsDir: File,
    private val streamCipher: VaultStreamCipher
) : BaseDataSource(/* isNetwork = */ false) {

    private var channel: SeekableByteChannel? = null
    private var openedUri: Uri? = null
    private var bytesRemaining: Long = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        val blobFileName = uri.lastPathSegment
            ?: throw IllegalArgumentException("Missing encrypted blob name in URI: $uri")
        val file = File(blobsDir, blobFileName)
        check(file.isFile) { "Encrypted media blob missing: $blobFileName" }

        val ch = streamCipher.openSeekableDecryptChannel(file, blobFileName)
        channel = ch
        openedUri = uri

        // Tink's SeekableByteChannelDecrypter requires at least one read() before size() is known.
        val primeBuf = ByteBuffer.allocate(1)
        val primed = ch.read(primeBuf)
        val totalSize = if (primed <= 0) 0L else ch.size()
        if (dataSpec.position > totalSize) {
            throw EOFException("Position ${dataSpec.position} past end $totalSize")
        }
        ch.position(dataSpec.position)

        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else {
            totalSize - dataSpec.position
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val ch = channel ?: return C.RESULT_END_OF_INPUT

        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        val byteBuffer = ByteBuffer.wrap(buffer, offset, toRead)
        val read = ch.read(byteBuffer)
        if (read <= 0) {
            return C.RESULT_END_OF_INPUT
        }
        bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = openedUri

    override fun close() {
        openedUri = null
        try {
            channel?.close()
        } finally {
            channel = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    class Factory(
        private val blobsDir: File,
        private val streamCipher: VaultStreamCipher
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource {
            return EncryptedMediaDataSource(blobsDir, streamCipher)
        }
    }

    companion object {
        fun buildBlobUri(blobFileName: String): Uri {
            return Uri.parse("vaultblob://blobs/$blobFileName")
        }
    }
}
