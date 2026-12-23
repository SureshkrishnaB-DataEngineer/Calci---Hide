package io.github.sureshkrishnab.vaultshield.vault

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.sureshkrishnab.vaultshield.VaultShieldApplication
import io.github.sureshkrishnab.vaultshield.data.local.PendingVaultItemImport
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Crash-safe WorkManager worker that streams selected Photo Picker / SAF URIs through
 * Tink StreamingAead (`AES256_GCM_HKDF_4KB`). If the vault is currently unlocked in REAL mode,
 * metadata is inserted directly into SQLCipher; otherwise it is queued inside encrypted
 * `vault_prefs.pb` and flushed automatically on next REAL vault unlock.
 */
class MediaImportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as? VaultShieldApplication ?: return@withContext Result.failure()
        val uriStrings = inputData.getStringArray(KEY_URIS).orEmpty()
        val folderId = inputData.getLong(KEY_FOLDER_ID, -1L).takeIf { it >= 0L }
        if (uriStrings.isEmpty()) return@withContext Result.success()

        var importedCount = 0
        for (rawUri in uriStrings) {
            val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: continue
            val outcome = runCatching {
                val activeDb = app.activeDatabaseOrNull()
                if (activeDb != null && app.sessionLockManager.vaultMode.value == VaultMode.REAL) {
                    app.mediaImportManager.importUri(uri, activeDb.vaultItemDao(), folderId)
                } else {
                    // Encrypt blob directly with zero plaintext temp files and queue metadata securely
                    val tempItem = encryptOnly(app, uri, folderId) ?: return@runCatching null
                    app.prefsStore.update { prefs ->
                        prefs.copy(pendingImports = prefs.pendingImports + tempItem)
                    }
                    tempItem
                }
            }.getOrNull()
            if (outcome != null) importedCount++
        }

        Result.success(workDataOf(KEY_IMPORTED_COUNT to importedCount))
    }

    private suspend fun encryptOnly(
        app: VaultShieldApplication,
        uri: Uri,
        folderId: Long?
    ): PendingVaultItemImport? {
        var captured: VaultItemEntity? = null
        val holderDao = object : io.github.sureshkrishnab.vaultshield.data.local.VaultItemDao {
            override fun observeActiveItems() = throw UnsupportedOperationException()
            override fun observeActiveByType(mediaType: String) = throw UnsupportedOperationException()
            override fun observeByFolder(folderId: Long) = throw UnsupportedOperationException()
            override fun observeTrashedItems() = throw UnsupportedOperationException()
            override suspend fun getExpiredTrashedItems(cutoffMillis: Long) = emptyList<VaultItemEntity>()
            override suspend fun getAll() = emptyList<VaultItemEntity>()
            override suspend fun getById(id: Long) = null
            override suspend fun insert(item: VaultItemEntity): Long {
                captured = item
                return 0L
            }
            override suspend fun setTrashedAt(id: Long, trashedAtMillis: Long?) = Unit
            override suspend fun moveToFolder(id: Long, folderId: Long?) = Unit
            override suspend fun deleteById(id: Long) = Unit
        }
        app.mediaImportManager.importUri(uri, holderDao, folderId)
        val item = captured ?: return null
        return PendingVaultItemImport(
            folderId = item.folderId,
            mediaType = item.mediaType,
            originalName = item.originalName,
            mimeType = item.mimeType,
            blobFileName = item.blobFileName,
            thumbFileName = item.thumbFileName,
            sizeBytes = item.sizeBytes,
            durationMillis = item.durationMillis,
            addedAtMillis = item.addedAtMillis
        )
    }

    companion object {
        const val KEY_URIS = "key_uris"
        const val KEY_FOLDER_ID = "key_folder_id"
        const val KEY_IMPORTED_COUNT = "key_imported_count"

        fun enqueue(context: Context, uris: List<Uri>, folderId: Long?) {
            if (uris.isEmpty()) return
            val data = workDataOf(
                KEY_URIS to uris.map { it.toString() }.toTypedArray(),
                KEY_FOLDER_ID to (folderId ?: -1L)
            )
            val request = OneTimeWorkRequestBuilder<MediaImportWorker>()
                .setInputData(data)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueue(request)
        }
    }
}
