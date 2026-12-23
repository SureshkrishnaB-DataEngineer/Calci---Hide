package io.github.sureshkrishnab.vaultshield.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        VaultFolderEntity::class,
        VaultItemEntity::class,
        SecretNoteEntity::class,
        LockedAppEntity::class,
        IntruderLogEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun vaultFolderDao(): VaultFolderDao
    abstract fun vaultItemDao(): VaultItemDao
    abstract fun secretNoteDao(): SecretNoteDao
    abstract fun lockedAppDao(): LockedAppDao
    abstract fun intruderLogDao(): IntruderLogDao

    companion object {
        const val REAL_DB_NAME = "vault_real.db"
        const val DECOY_DB_NAME = "vault_decoy.db"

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
                .build()
        }
    }
}
