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
 * Purges expired trashed items from the currently unlocked vault session (Real or Decoy)
 * without ever exposing database keys on disk while locked.
 */
class TrashPurgeWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? VaultShieldApplication ?: return Result.success()
        val session = app.activeSessionOrNull() ?: return Result.success()
        val cutoffMillis = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(RETENTION_DAYS)
        val expired = session.database.vaultItemDao().getExpiredTrashedItems(cutoffMillis)
        for (item in expired) {
            File(session.blobsDir, item.blobFileName).delete()
            item.thumbFileName?.let { File(session.blobsDir, it).delete() }
            session.database.vaultItemDao().deleteById(item.id)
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
