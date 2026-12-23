package io.github.sureshkrishnab.vaultshield.vault

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemDao
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultMediaType
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

data class ImportOutcome(
    val entity: VaultItemEntity,
    val sourceUri: Uri,
    val canRequestDelete: Boolean
)

/**
 * Zero-permission streaming media/file importer using Android Photo Picker / SAF URIs.
 * Encrypts bytes directly into filesDir/vault_blobs/<uuid>.enc + encrypted thumbnail
 * with zero plaintext temp files written to disk.
 */
class MediaImportManager(
    private val context: Context,
    private val streamCipher: VaultStreamCipher,
    private val blobsDir: File
) {
    suspend fun importUri(
        uri: Uri,
        itemDao: VaultItemDao,
        folderId: Long? = null
    ): ImportOutcome = withContext(Dispatchers.IO) {
        blobsDir.mkdirs()
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        val displayName = resolveDisplayName(uri) ?: "vault_item_${System.currentTimeMillis()}"
        val mediaType = classifyMediaType(mimeType)

        val blobFileName = "${UUID.randomUUID()}.enc"
        val blobFile = File(blobsDir, blobFileName)

        val encryptedPlainSize = resolver.openInputStream(uri)?.use { input ->
            streamCipher.encryptStream(input, blobFile, blobFileName)
        } ?: error("Unable to open selected file stream.")

        check(blobFile.exists() && blobFile.length() > 0L) {
            "Encrypted blob integrity check failed."
        }

        val thumbFileName = generateEncryptedThumbnail(uri, mediaType)
        val durationMillis = if (mediaType == VaultMediaType.VIDEO || mediaType == VaultMediaType.AUDIO) {
            resolveDurationMillis(uri)
        } else {
            0L
        }

        val entity = VaultItemEntity(
            folderId = folderId,
            mediaType = mediaType,
            originalName = displayName,
            mimeType = mimeType,
            blobFileName = blobFileName,
            thumbFileName = thumbFileName,
            sizeBytes = encryptedPlainSize,
            durationMillis = durationMillis
        )
        val insertedId = itemDao.insert(entity)

        val canRequestDelete = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            uri.authority == MediaStore.AUTHORITY

        ImportOutcome(
            entity = entity.copy(id = insertedId),
            sourceUri = uri,
            canRequestDelete = canRequestDelete
        )
    }

    /**
     * Builds an OS-confirmed MediaStore delete prompt (API 30+) so originals are safely removed.
     * Returns null on older APIs or if the OEM Photo Picker URI is not directly deletable.
     */
    fun createDeleteRequestIntent(uris: List<Uri>): PendingIntent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
        return runCatching {
            val mediaUris = uris.filter { it.authority == MediaStore.AUTHORITY }
            if (mediaUris.isEmpty()) return null
            MediaStore.createDeleteRequest(context.contentResolver, mediaUris)
        }.getOrNull()
    }

    private fun generateEncryptedThumbnail(uri: Uri, mediaType: String): String? {
        val bitmap: Bitmap = when (mediaType) {
            VaultMediaType.PHOTO -> runCatching {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, boundsOpts)
                }
                val sample = calculateSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, 360)
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                }
            }.getOrNull()

            VaultMediaType.VIDEO -> runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally {
                    retriever.release()
                }
            }.getOrNull()

            else -> null
        } ?: return null

        return try {
            val thumbBytes = ByteArrayOutputStream().use { baos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                baos.toByteArray()
            }
            val thumbName = "thumb_${UUID.randomUUID()}.enc"
            streamCipher.encryptBytes(thumbBytes, File(blobsDir, thumbName), thumbName)
            thumbBytes.fill(0)
            thumbName
        } catch (_: Throwable) {
            null
        } finally {
            bitmap.recycle()
        }
    }

    private fun resolveDurationMillis(uri: Uri): Long {
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            } finally {
                retriever.release()
            }
        }.getOrDefault(0L)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun calculateSampleSize(width: Int, height: Int, targetPx: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        while (width / (sample * 2) >= targetPx && height / (sample * 2) >= targetPx) {
            sample *= 2
        }
        return sample
    }

    companion object {
        fun classifyMediaType(mimeType: String): String {
            return when {
                mimeType.startsWith("image/") -> VaultMediaType.PHOTO
                mimeType.startsWith("video/") -> VaultMediaType.VIDEO
                mimeType.startsWith("audio/") -> VaultMediaType.AUDIO
                else -> VaultMediaType.DOCUMENT
            }
        }
    }
}
