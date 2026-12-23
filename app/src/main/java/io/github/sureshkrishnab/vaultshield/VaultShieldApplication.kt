package io.github.sureshkrishnab.vaultshield

import android.app.Application
import coil3.ImageLoader
import io.github.sureshkrishnab.vaultshield.data.local.EncryptedPrefsStore
import io.github.sureshkrishnab.vaultshield.data.local.VaultDatabase
import io.github.sureshkrishnab.vaultshield.security.IntruderCameraCapture
import io.github.sureshkrishnab.vaultshield.security.KeyHierarchyManager
import io.github.sureshkrishnab.vaultshield.security.SessionLockManager
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import io.github.sureshkrishnab.vaultshield.vault.MediaExportManager
import io.github.sureshkrishnab.vaultshield.vault.MediaImportManager
import io.github.sureshkrishnab.vaultshield.vault.TrashPurgeWorker
import io.github.sureshkrishnab.vaultshield.vault.createZeroLeakImageLoader
import java.io.File

class VaultShieldApplication : Application() {

    val keyHierarchyManager: KeyHierarchyManager by lazy {
        KeyHierarchyManager(this)
    }

    val streamCipher: VaultStreamCipher by lazy {
        VaultStreamCipher(keyHierarchyManager.getStreamingAead())
    }

    val prefsStore: EncryptedPrefsStore by lazy {
        EncryptedPrefsStore(this, keyHierarchyManager.getAead())
    }

    val sessionLockManager: SessionLockManager = SessionLockManager()

    val blobsDir: File by lazy {
        File(filesDir, "vault_blobs").apply { mkdirs() }
    }

    val mediaImportManager: MediaImportManager by lazy {
        MediaImportManager(this, streamCipher, blobsDir)
    }

    val mediaExportManager: MediaExportManager by lazy {
        MediaExportManager(this, streamCipher, blobsDir)
    }

    val zeroLeakImageLoader: ImageLoader by lazy {
        createZeroLeakImageLoader(this, blobsDir, streamCipher)
    }

    val intruderCameraCapture: IntruderCameraCapture by lazy {
        IntruderCameraCapture(this, streamCipher, blobsDir)
    }

    @Volatile
    private var openDatabase: VaultDatabase? = null

    @Volatile
    private var openDatabaseMode: VaultMode = VaultMode.LOCKED

    override fun onCreate() {
        super.onCreate()
        runCatching { TrashPurgeWorker.schedule(this) }
    }

    @Synchronized
    fun openVault(mode: VaultMode, dbPassphrase: ByteArray): VaultDatabase {
        require(mode != VaultMode.LOCKED) { "Cannot open vault in LOCKED mode" }
        closeActiveDatabase()
        val dbName = VaultDatabase.dbNameFor(mode)
        val db = VaultDatabase.openEncrypted(this, dbName, dbPassphrase)
        openDatabase = db
        openDatabaseMode = mode
        sessionLockManager.unlock(mode, dbPassphrase)
        return db
    }

    @Synchronized
    fun activeDatabaseOrNull(): VaultDatabase? {
        return if (sessionLockManager.isUnlocked) openDatabase else null
    }

    @Synchronized
    fun lockVault() {
        closeActiveDatabase()
        sessionLockManager.lock()
    }

    @Synchronized
    private fun closeActiveDatabase() {
        runCatching { openDatabase?.close() }
        openDatabase = null
        openDatabaseMode = VaultMode.LOCKED
    }
}
