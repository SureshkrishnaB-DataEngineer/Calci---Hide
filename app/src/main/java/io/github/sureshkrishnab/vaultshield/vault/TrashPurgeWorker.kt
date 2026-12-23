package io.github.sureshkrishnab.vaultshield.vault

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.sureshkrishnab.vaultshield.VaultShieldApplication
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Periodic 30-day Recycle Bin auto-purge worker.
 * Runs safely only when the vault database passphrase is available in session (or skips quietly
 * while locked so no key is ever left exposed on disk for background purge).
 */
class TrashPurgeWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? VaultShieldApplication ?: return Result.success()
        val db = app.activeDatabaseOrNull() ?: return Result.success()
        val cutoffMillis = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(RETENTION_DAYS)
        val expired = db.vaultItemDao().getExpiredTrashedItems(cutoffMillis)
        for (item in expired) {
            File(app.blobsDir, item.blobFileName).delete()
            item.thumbFileName?.let { File(app.blobsDir, it).delete() }
            db.vaultItemDao().deleteById(item.id)
        }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "vaultshield_trash_purge"
        const val RETENTION_DAYS = 30L

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<TrashPurgeWorker>(24, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
