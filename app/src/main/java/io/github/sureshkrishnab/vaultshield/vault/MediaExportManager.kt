package io.github.sureshkrishnab.vaultshield.vault

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemDao
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultMediaType
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Safely unhides an encrypted vault item back to MediaStore or a user-chosen SAF destination.
 */
class MediaExportManager(
    private val context: Context,
    private val streamCipher: VaultStreamCipher,
    private val blobsDir: File
) {
    suspend fun unhideToMediaStore(
        item: VaultItemEntity,
        itemDao: VaultItemDao,
        removeFromVault: Boolean = true
    ): Uri? = withContext(Dispatchers.IO) {
        val encFile = File(blobsDir, item.blobFileName)
        if (!encFile.isFile) return@withContext null

        val resolver = context.contentResolver
        val (collection, relativePath) = when (item.mediaType) {
            VaultMediaType.PHOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_PICTURES}/VaultShield"
            VaultMediaType.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MOVIES}/VaultShield"
            VaultMediaType.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MUSIC}/VaultShield"
            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/VaultShield"
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.originalName)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val targetUri = resolver.insert(collection, values) ?: return@withContext null
        try {
            resolver.openOutputStream(targetUri)?.use { out ->
                streamCipher.decryptToOutputStream(encFile, out, item.blobFileName)
            } ?: error("Failed to open output stream for unhide.")

            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(targetUri, done, null, null)

            if (removeFromVault) {
                itemDao.deleteById(item.id)
                encFile.delete()
                item.thumbFileName?.let { File(blobsDir, it).delete() }
            }
            targetUri
        } catch (t: Throwable) {
            runCatching { resolver.delete(targetUri, null, null) }
            throw t
        }
    }
}
