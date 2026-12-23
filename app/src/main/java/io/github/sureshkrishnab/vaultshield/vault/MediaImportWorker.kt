package io.github.sureshkrishnab.vaultshield.vault

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.sureshkrishnab.vaultshield.R
import io.github.sureshkrishnab.vaultshield.VaultShieldApplication
import io.github.sureshkrishnab.vaultshield.data.local.PendingVaultItemImport
import io.github.sureshkrishnab.vaultshield.security.VaultKeyEnvelope
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Crash-safe WorkManager worker for background SAF imports (S1/U4):
 *  - When unlocked in REAL mode: encrypts directly with the Real vault's media key and inserts into DB.
 *  - When locked: generates a per-file random 32-byte DEK, encrypts with Tink AesGcmHkdfStreaming,
 *    seals the DEK to the Real vault's ECIES hybrid public key, and queues metadata in `vault_prefs.pb`.
 *  - Emits a discreet completion notification and retries up to 3 times on transient I/O errors.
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

        val activeSession = app.activeSessionOrNull()?.takeIf { it.mode == VaultMode.REAL }
        val prefs = app.prefsStore.prefsFlow.first()
        var importedCount = 0
        var failedCount = 0

        for (rawUri in uriStrings) {
            val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: continue
            try {
                if (activeSession != null) {
                    activeSession.mediaImportManager.importUri(uri, activeSession.database.vaultItemDao(), folderId)
                    importedCount++
                } else {
                    val pubKeyJson = prefs.hybridPublicKeysetJson
                    if (pubKeyJson.isBlank()) {
                        failedCount++
                        continue
                    }
                    val pending = encryptWithHybridPublicKey(app, uri, folderId, pubKeyJson)
                    if (pending != null) {
                        app.prefsStore.update { curr ->
                            curr.copy(pendingImports = curr.pendingImports + pending)
                        }
                        importedCount++
                    } else {
                        failedCount++
                    }
                }
            } catch (_: IOException) {
                if (runAttemptCount < MAX_RETRIES) return@withContext Result.retry()
                failedCount++
            } catch (_: Throwable) {
                failedCount++
            }
        }

        postStatusNotification(importedCount, failedCount)
        Result.success(
            workDataOf(
                KEY_IMPORTED_COUNT to importedCount,
                KEY_FAILED_COUNT to failedCount
            )
        )
    }

    private fun encryptWithHybridPublicKey(
        app: VaultShieldApplication,
        uri: Uri,
        folderId: Long?,
        publicKeysetJson: String
    ): PendingVaultItemImport? {
        val resolver = app.contentResolver
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        val displayName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "vault_item_${System.currentTimeMillis()}"
        val mediaType = MediaImportManager.classifyMediaType(mimeType)
        val blobFileName = "${UUID.randomUUID()}.enc"
        val blobFile = File(app.realBlobsDir, blobFileName)

        val fileKey = VaultKeyEnvelope.generateRandomKey()
        return try {
            val cipher = VaultStreamCipher.fromRawKey(fileKey)
            val size = resolver.openInputStream(uri)?.use { input ->
                cipher.encryptStream(input, blobFile, blobFileName)
            } ?: return null
            val sealedDek = VaultKeyEnvelope.sealWithPublicKey(
                publicKeysetJson,
                fileKey,
                blobFileName.toByteArray(StandardCharsets.UTF_8)
            )
            PendingVaultItemImport(
                folderId = folderId,
                mediaType = mediaType,
                originalName = displayName,
                mimeType = mimeType,
                blobFileName = blobFileName,
                thumbFileName = null,
                sizeBytes = size,
                durationMillis = 0L,
                sealedFileDekBase64 = sealedDek
            )
        } catch (t: Throwable) {
            runCatching { blobFile.delete() }
            throw t
        } finally {
            fileKey.fill(0)
        }
    }

    private fun postStatusNotification(imported: Int, failed: Int) {
        runCatching {
            val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Background Tasks",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
            val text = if (failed == 0) {
                "Finished encrypting $imported item(s)."
            } else {
                "Encrypted $imported item(s); $failed failed."
            }
            val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle("Vault import complete")
                .setContentText(text)
                .setAutoCancel(true)
                .setSilent(true)
                .build()
            manager.notify(NOTIFICATION_ID, notif)
        }
    }

    companion object {
        const val KEY_URIS = "key_uris"
        const val KEY_FOLDER_ID = "key_folder_id"
        const val KEY_IMPORTED_COUNT = "key_imported_count"
        const val KEY_FAILED_COUNT = "key_failed_count"
        private const val MAX_RETRIES = 3
        private const val CHANNEL_ID = "vaultshield_import"
        private const val NOTIFICATION_ID = 4102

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
