package io.github.sureshkrishnab.vaultshield.data.local

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

/**
 * Wraps an open SQLCipher-backed [VaultDatabase] together with its isolated copy of the
 * passphrase so `passphraseCopy` is wiped (`fill(0)`) strictly AFTER Room/SQLCipher closes.
 */
class ManagedVaultDatabase(
    val database: VaultDatabase,
    private val passphraseCopy: ByteArray
) {
    @Synchronized
    fun closeAndZeroize() {
        try {
            runCatching { database.close() }
        } finally {
            passphraseCopy.fill(0)
        }
    }
}

sealed interface VaultOpenResult {
    data class Success(val managed: ManagedVaultDatabase) : VaultOpenResult
    data class Failure(
        val diagnostics: DatabaseDiagnostics,
        val cause: Throwable
    ) : VaultOpenResult
}

@Database(
    entities = [
        VaultFolderEntity::class,
        VaultItemEntity::class,
        SecretNoteEntity::class,
        LockedAppEntity::class,
        IntruderLogEntity::class,
        HiddenAppEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun vaultFolderDao(): VaultFolderDao
    abstract fun vaultItemDao(): VaultItemDao
    abstract fun secretNoteDao(): SecretNoteDao
    abstract fun lockedAppDao(): LockedAppDao
    abstract fun intruderLogDao(): IntruderLogDao
    abstract fun hiddenAppDao(): HiddenAppDao

    companion object {
        private const val TAG = "VaultDatabase"
        const val REAL_DB_NAME = "vault_real.db"
        const val DECOY_DB_NAME = "vault_decoy.db"

        /** Lossless migration adding `hidden_apps` for Shizuku-based app hiding (v1.2.0). */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hidden_apps` (
                        `packageName` TEXT NOT NULL,
                        `displayLabel` TEXT NOT NULL,
                        `isHidden` INTEGER NOT NULL,
                        `addedAtMillis` INTEGER NOT NULL,
                        `lastOpenedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var sqlCipherLoaded = false

        fun ensureSqlCipherLoaded() {
            if (!sqlCipherLoaded) {
                synchronized(this) {
                    if (!sqlCipherLoaded) {
                        System.loadLibrary("sqlcipher")
                        sqlCipherLoaded = true
                    }
                }
            }
        }

        fun dbNameFor(mode: VaultMode): String {
            return when (mode) {
                VaultMode.REAL -> REAL_DB_NAME
                VaultMode.DECOY -> DECOY_DB_NAME
                VaultMode.LOCKED -> error("Vault is locked")
            }
        }

        /**
         * Builds the Room + SQLCipher database AND eagerly probes `SELECT COUNT(*) FROM sqlite_schema;`
         * inside a controlled try/catch so `SQLiteNotADatabaseException` (code 26) or corruption errors
         * never crash Compose collectors and NEVER delete or overwrite the existing database file.
         */
        fun openAndVerifyEncrypted(
            context: Context,
            dbName: String,
            passphrase: ByteArray,
            legacyPrefsBackupCount: Int = 0
        ): VaultOpenResult {
            val appContext = context.applicationContext
            val dbFile: File = appContext.getDatabasePath(dbName)
            if (passphrase.isEmpty()) {
                val err = IllegalArgumentException("Database passphrase must not be empty.")
                val diag = VaultDatabaseDiagnostics.inspectDatabaseFile(dbFile, err, legacyPrefsBackupCount)
                Log.e(TAG, "Refusing to open DB with empty key: ${diag.toSafeLogLine()}")
                return VaultOpenResult.Failure(diag, err)
            }

            // Fail fast before opening if an unencrypted SQLite file occupies the vault DB path.
            val preFormat = VaultDatabaseDiagnostics.classifyFileHeader(dbFile)
            if (preFormat == DatabaseFileFormat.PLAIN_SQLITE) {
                val err = IllegalStateException("Plain unencrypted SQLite file detected at $dbName")
                val diag = VaultDatabaseDiagnostics.inspectDatabaseFile(dbFile, err, legacyPrefsBackupCount)
                Log.e(TAG, "Refusing to open plain SQLite file as encrypted: ${diag.toSafeLogLine()}")
                return VaultOpenResult.Failure(diag, err)
            }

            val passphraseCopy = passphrase.copyOf()
            var candidateDb: VaultDatabase? = null
            return try {
                ensureSqlCipherLoaded()
                val factory = SupportOpenHelperFactory(passphraseCopy)
                val db = Room.databaseBuilder(
                    appContext,
                    VaultDatabase::class.java,
                    dbName
                )
                    .openHelperFactory(factory)
                    .addMigrations(MIGRATION_1_2)
                    .build()
                candidateDb = db

                // Force SQLCipher open + sqlite_schema verification now (keyed SQLiteConnection.open()).
                val supportDb = db.openHelper.writableDatabase
                supportDb.query("SELECT COUNT(*) FROM sqlite_schema;").use { cursor ->
                    cursor.moveToFirst()
                }
                Log.i(TAG, "Opened encrypted DB db=$dbName keyBytes=${passphraseCopy.size} preFormat=$preFormat")
                VaultOpenResult.Success(ManagedVaultDatabase(db, passphraseCopy))
            } catch (t: Throwable) {
                runCatching { candidateDb?.close() }
                passphraseCopy.fill(0)
                val diag = VaultDatabaseDiagnostics.inspectDatabaseFile(dbFile, t, legacyPrefsBackupCount)
                Log.e(TAG, "Encrypted DB open failed (file preserved): ${diag.toSafeLogLine()}")
                VaultOpenResult.Failure(diag, t)
            }
        }

        fun openEncrypted(
            context: Context,
            dbName: String,
            passphrase: ByteArray
        ): VaultDatabase {
            return when (val result = openAndVerifyEncrypted(context, dbName, passphrase)) {
                is VaultOpenResult.Success -> result.managed.database
                is VaultOpenResult.Failure -> throw result.cause
            }
        }
    }
}
