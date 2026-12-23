package io.github.sureshkrishnab.vaultshield.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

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

        fun openEncrypted(
            context: Context,
            dbName: String,
            passphrase: ByteArray
        ): VaultDatabase {
            ensureSqlCipherLoaded()
            val passphraseCopy = passphrase.copyOf()
            val factory = SupportOpenHelperFactory(passphraseCopy)
            return Room.databaseBuilder(
                context.applicationContext,
                VaultDatabase::class.java,
                dbName
            )
                .openHelperFactory(factory)
                .addMigrations(MIGRATION_1_2)
                .build()
        }
    }
}
