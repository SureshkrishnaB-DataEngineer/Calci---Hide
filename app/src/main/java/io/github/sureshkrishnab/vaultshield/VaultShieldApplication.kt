package io.github.sureshkrishnab.vaultshield

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import io.github.sureshkrishnab.vaultshield.apphide.AppHideDecisionEngine
import io.github.sureshkrishnab.vaultshield.apphide.ShizukuAppHideManager
import io.github.sureshkrishnab.vaultshield.data.local.EncryptedPrefsStore
import io.github.sureshkrishnab.vaultshield.data.local.ManagedVaultDatabase
import io.github.sureshkrishnab.vaultshield.data.local.VaultDatabase
import io.github.sureshkrishnab.vaultshield.data.local.VaultDatabaseDiagnostics
import io.github.sureshkrishnab.vaultshield.data.local.VaultOpenResult
import io.github.sureshkrishnab.vaultshield.security.IntruderCameraCapture
import io.github.sureshkrishnab.vaultshield.security.KeyHierarchyManager
import io.github.sureshkrishnab.vaultshield.security.SessionLockManager
import io.github.sureshkrishnab.vaultshield.security.UnlockedVaultKeys
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import io.github.sureshkrishnab.vaultshield.vault.MediaExportManager
import io.github.sureshkrishnab.vaultshield.vault.MediaImportManager
import io.github.sureshkrishnab.vaultshield.vault.TrashPurgeWorker
import io.github.sureshkrishnab.vaultshield.vault.createZeroLeakImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/**
 * Isolated per-vault runtime context (S1/S3):
 * Real and Decoy each have their OWN blob directory, SQLCipher database, media key,
 * VaultStreamCipher, MediaImportManager, MediaExportManager, and RAM-only Coil ImageLoader.
 */
class ActiveVaultSession(
    val mode: VaultMode,
    val managedDb: ManagedVaultDatabase,
    val blobsDir: File,
    val streamCipher: VaultStreamCipher,
    val mediaImportManager: MediaImportManager,
    val mediaExportManager: MediaExportManager,
    val imageLoader: ImageLoader
) {
    val database: VaultDatabase
        get() = managedDb.database
}

sealed interface VaultSessionOpenResult {
    data class Success(val session: ActiveVaultSession) : VaultSessionOpenResult
    data class Failure(
        val mode: VaultMode,
        val failure: VaultOpenResult.Failure
    ) : VaultSessionOpenResult
}

class VaultShieldApplication : Application() {

    val keyHierarchyManager: KeyHierarchyManager by lazy {
        KeyHierarchyManager(this)
    }

    val prefsStore: EncryptedPrefsStore by lazy {
        EncryptedPrefsStore(this, keyHierarchyManager.getAead())
    }

    val sessionLockManager: SessionLockManager = SessionLockManager()

    /** Isolated directories (S3): Real and Decoy never share blob folders. */
    val realBlobsDir: File by lazy {
        File(filesDir, "vault_blobs_real").apply { mkdirs() }
    }

    val decoyBlobsDir: File by lazy {
        File(filesDir, "vault_blobs_decoy").apply { mkdirs() }
    }

    /** Locked-state intruder selfies go strictly into Real vault's encrypted folder. */
    val intruderBlobsDir: File by lazy {
        File(filesDir, "vault_intruder_blobs").apply { mkdirs() }
    }

    val intruderCameraCapture: IntruderCameraCapture by lazy {
        IntruderCameraCapture(this, intruderBlobsDir)
    }

    val appHideManager: ShizukuAppHideManager by lazy {
        ShizukuAppHideManager(this)
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val dbBackupRootDir: File by lazy {
        File(filesDir, VaultDatabaseDiagnostics.BACKUP_DIR_NAME).apply { mkdirs() }
    }
    @Volatile
    private var activeSession: ActiveVaultSession? = null

    private val backgroundHandler = Handler(Looper.getMainLooper())
    private val backgroundAutoLockRunnable = Runnable {
        lockVault()
    }

    @Volatile
    var externalPickerGraceActive: Boolean = false

    override fun onCreate() {
        super.onCreate()
        runCatching { TrashPurgeWorker.schedule(this) }
        runCatching {
            ProcessLifecycleOwner.get().lifecycle.addObserver(
                object : DefaultLifecycleObserver {
                    override fun onStop(owner: LifecycleOwner) {
                        // S9: Always auto-lock after 60 s in the background even if a picker was opened.
                        backgroundHandler.removeCallbacks(backgroundAutoLockRunnable)
                        val delayMs = if (externalPickerGraceActive) EXTERNAL_PICKER_TIMEOUT_MS else 0L
                        if (delayMs == 0L) {
                            lockVault()
                        } else {
                            backgroundHandler.postDelayed(backgroundAutoLockRunnable, delayMs)
                        }
                    }

                    override fun onStart(owner: LifecycleOwner) {
                        backgroundHandler.removeCallbacks(backgroundAutoLockRunnable)
                        externalPickerGraceActive = false
                    }
                }
            )
        }
    }

    @Synchronized
    fun openVault(mode: VaultMode, keys: UnlockedVaultKeys): VaultSessionOpenResult {
        require(mode != VaultMode.LOCKED) { "Cannot open vault in LOCKED mode" }
        closeActiveSession()
        val dbName = VaultDatabase.dbNameFor(mode)
        val backupCount = prefsStore.findRecoverablePrefsBackups().size
        return when (val openResult = VaultDatabase.openAndVerifyEncrypted(this, dbName, keys.dbPassphrase, backupCount)) {
            is VaultOpenResult.Failure -> {
                sessionLockManager.lock()
                VaultSessionOpenResult.Failure(mode = mode, failure = openResult)
            }
            is VaultOpenResult.Success -> {
                val targetBlobsDir = if (mode == VaultMode.REAL) realBlobsDir else decoyBlobsDir
                targetBlobsDir.mkdirs()
                val cipher = VaultStreamCipher.fromRawKey(keys.mediaMasterKey)
                val session = ActiveVaultSession(
                    mode = mode,
                    managedDb = openResult.managed,
                    blobsDir = targetBlobsDir,
                    streamCipher = cipher,
                    mediaImportManager = MediaImportManager(this, cipher, targetBlobsDir),
                    mediaExportManager = MediaExportManager(this, cipher, targetBlobsDir),
                    imageLoader = createZeroLeakImageLoader(this, targetBlobsDir, cipher)
                )
                activeSession = session
                sessionLockManager.unlock(mode, keys)
                VaultSessionOpenResult.Success(session)
            }
        }
    }

    fun backupDatabaseForRecovery(mode: VaultMode): File? {
        if (mode == VaultMode.LOCKED) return null
        val dbFile = getDatabasePath(VaultDatabase.dbNameFor(mode))
        return VaultDatabaseDiagnostics.createSafetyBackup(dbFile, dbBackupRootDir)
    }

    @Synchronized
    fun archiveAndResetDatabase(mode: VaultMode): File? {
        if (mode == VaultMode.LOCKED) return null
        if (activeSession?.mode == mode) {
            closeActiveSession()
            sessionLockManager.lock()
        }
        val dbFile = getDatabasePath(VaultDatabase.dbNameFor(mode))
        return VaultDatabaseDiagnostics.archiveDatabaseAndSidecars(dbFile, dbBackupRootDir)
    }

    @Synchronized
    fun activeSessionOrNull(): ActiveVaultSession? {
        return if (sessionLockManager.isUnlocked) activeSession else null
    }

    @Synchronized
    fun activeDatabaseOrNull(): VaultDatabase? {
        return activeSessionOrNull()?.database
    }

    @Synchronized
    fun lockVault() {
        backgroundHandler.removeCallbacks(backgroundAutoLockRunnable)
        externalPickerGraceActive = false
        closeActiveSession()
        sessionLockManager.lock()
    }

    /**
     * Re-hides temporarily opened Shizuku-hidden apps and updates `vault_prefs.pb`
     * (and `hidden_apps` DB table when Real vault is currently unlocked).
     */
    suspend fun rehidePackages(packages: List<String>): Int {
        if (packages.isEmpty()) return 0
        var hiddenCount = 0
        val succeeded = mutableSetOf<String>()
        for (pkg in packages) {
            if (!AppHideDecisionEngine.isValidPackageName(pkg)) continue
            val res = appHideManager.setAppHidden(pkg, true)
            if (res.isSuccess) {
                succeeded += pkg
                hiddenCount++
            }
        }
        if (succeeded.isNotEmpty()) {
            prefsStore.update { curr ->
                curr.copy(
                    temporarilyUnhiddenPackages = curr.temporarilyUnhiddenPackages - succeeded
                )
            }
            val realSession = activeSessionOrNull()?.takeIf { it.mode == VaultMode.REAL }
            if (realSession != null) {
                for (pkg in succeeded) {
                    runCatching { realSession.database.hiddenAppDao().setHiddenState(pkg, true) }
                }
            }
        }
        return hiddenCount
    }

    fun rehidePackagesAsync(packages: List<String>) {
        if (packages.isEmpty()) return
        appScope.launch { rehidePackages(packages) }
    }

    /**
     * S4: Removes unreferenced orphan `.enc` files inside the active vault's blob directory
     * older than [graceMillis] (never touches active pending imports or referenced items/logs).
     */
    suspend fun cleanupOrphanBlobs(session: ActiveVaultSession, graceMillis: Long = ORPHAN_GRACE_MS) {
        runCatching {
            val referenced = buildSet {
                addAll(session.database.vaultItemDao().getAllBlobFileNames())
                addAll(session.database.vaultItemDao().getAllThumbFileNames())
                if (session.mode == VaultMode.REAL) {
                    addAll(session.database.intruderLogDao().getAllPhotoBlobNames())
                    val prefs = prefsStore.prefsFlow.first()
                    prefs.pendingImports.forEach { imp ->
                        add(imp.blobFileName)
                        imp.thumbFileName?.let { add(it) }
                    }
                    prefs.pendingIntruderLogs.forEach { log ->
                        log.photoBlobName?.let { add(it) }
                    }
                }
            }
            val cutoff = System.currentTimeMillis() - graceMillis
            session.blobsDir.listFiles().orEmpty().forEach { file ->
                if (file.isFile &&
                    file.name.endsWith(".enc") &&
                    file.name !in referenced &&
                    file.lastModified() < cutoff
                ) {
                    file.delete()
                }
            }
        }
    }

    @Synchronized
    private fun closeActiveSession() {
        activeSession?.managedDb?.closeAndZeroize()
        activeSession = null
    }

    companion object {
        const val EXTERNAL_PICKER_TIMEOUT_MS = 60_000L
        const val ORPHAN_GRACE_MS = 10 * 60_000L
    }
}
