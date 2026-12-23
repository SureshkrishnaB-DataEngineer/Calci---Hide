package io.github.sureshkrishnab.vaultshield.vault

import android.content.Context
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.CachePolicy
import coil3.request.Options
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import okio.Buffer
import okio.FileSystem
import java.io.File

data class EncryptedBlobRef(
    val blobFileName: String,
    val mimeType: String = "image/jpeg"
)

/**
 * Custom Coil 3 Fetcher that decrypts thumbnails and full photos directly into RAM
 * using okio.Buffer — disk cache is strictly disabled so zero plaintext hits storage.
 */
class EncryptedCoilFetcher(
    private val ref: EncryptedBlobRef,
    private val options: Options,
    private val blobsDir: File,
    private val streamCipher: VaultStreamCipher
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val file = File(blobsDir, ref.blobFileName)
        check(file.isFile) { "Encrypted blob missing: ${ref.blobFileName}" }
        val decryptedBytes = streamCipher.decryptToMemory(file, ref.blobFileName)
        val buffer = Buffer().write(decryptedBytes)
        decryptedBytes.fill(0)
        return SourceFetchResult(
            source = ImageSource(
                source = buffer,
                fileSystem = FileSystem.SYSTEM
            ),
            mimeType = ref.mimeType,
            dataSource = DataSource.MEMORY
        )
    }

    class Factory(
        private val blobsDir: File,
        private val streamCipher: VaultStreamCipher
    ) : Fetcher.Factory<EncryptedBlobRef> {
        override fun create(
            data: EncryptedBlobRef,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher {
            return EncryptedCoilFetcher(data, options, blobsDir, streamCipher)
        }
    }
}

/**
 * Creates a zero-disk-cache Coil ImageLoader strictly serving encrypted blobs in RAM.
 */
fun createZeroLeakImageLoader(
    context: Context,
    blobsDir: File,
    streamCipher: VaultStreamCipher
): ImageLoader {
    return ImageLoader.Builder(context.applicationContext)
        .diskCachePolicy(CachePolicy.DISABLED)
        .diskCache(null)
        .components {
            add(EncryptedCoilFetcher.Factory(blobsDir, streamCipher))
        }
        .build()
}
