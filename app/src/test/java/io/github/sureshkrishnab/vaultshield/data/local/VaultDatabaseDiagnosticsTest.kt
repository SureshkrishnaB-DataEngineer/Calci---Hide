package io.github.sureshkrishnab.vaultshield.data.local

import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets

class VaultDatabaseDiagnosticsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun classifyFileHeader_detectsMissingEmptyPlainAndEncrypted() {
        val missing = File(tempFolder.root, "missing.db")
        assertEquals(DatabaseFileFormat.DOES_NOT_EXIST, VaultDatabaseDiagnostics.classifyFileHeader(missing))

        val empty = tempFolder.newFile("empty.db")
        assertEquals(DatabaseFileFormat.EMPTY, VaultDatabaseDiagnostics.classifyFileHeader(empty))

        val plain = tempFolder.newFile("plain.db").apply {
            writeBytes("SQLite format 3\u0000more-bytes".toByteArray(StandardCharsets.US_ASCII))
        }
        assertEquals(DatabaseFileFormat.PLAIN_SQLITE, VaultDatabaseDiagnostics.classifyFileHeader(plain))

        val encrypted = tempFolder.newFile("encrypted.db").apply {
            writeBytes(ByteArray(64) { (it * 7 + 3).toByte() })
        }
        assertEquals(DatabaseFileFormat.ENCRYPTED_OR_UNKNOWN, VaultDatabaseDiagnostics.classifyFileHeader(encrypted))
    }

    @Test
    fun inspectDatabaseFile_reportsSidecarsAndCode26WithoutExposingHexKeys() {
        val dbFile = tempFolder.newFile("vault_real.db").apply {
            writeBytes(ByteArray(128) { 0x5A.toByte() })
        }
        File(tempFolder.root, "vault_real.db-wal").writeBytes(byteArrayOf(1, 2, 3))
        File(tempFolder.root, "vault_real.db-shm").writeBytes(byteArrayOf(4, 5))

        val ex = SQLiteNotADatabaseException("file is not a database (code 26): key=x'deadbeef'")
        val diag = VaultDatabaseDiagnostics.inspectDatabaseFile(dbFile, ex, legacyPrefsBackupCount = 2)

        assertEquals("vault_real.db", diag.dbName)
        assertTrue(diag.fileExists)
        assertEquals(128L, diag.sizeBytes)
        assertEquals(DatabaseFileFormat.ENCRYPTED_OR_UNKNOWN, diag.headerFormat)
        assertTrue(diag.hasWalFile)
        assertTrue(diag.hasShmFile)
        assertFalse(diag.hasJournalFile)
        assertEquals(DatabaseFailureReason.WRONG_KEY_OR_VERSION_MISMATCH, diag.failureReason)
        assertEquals(2, diag.legacyPrefsBackupCount)
        assertFalse(diag.errorMessage.contains("deadbeef"))
        assertFalse(diag.toSafeLogLine().contains("deadbeef"))
    }

    @Test
    fun classifyFailureReason_distinguishesPlainSqliteEmptyAndInvalidKey() {
        assertEquals(
            DatabaseFailureReason.PLAIN_SQLITE_DETECTED,
            VaultDatabaseDiagnostics.classifyFailureReason(
                DatabaseFileFormat.PLAIN_SQLITE,
                SQLiteNotADatabaseException("file is not a database (code 26)")
            )
        )
        assertEquals(
            DatabaseFailureReason.CORRUPTED_OR_SIDECAR_MISMATCH,
            VaultDatabaseDiagnostics.classifyFailureReason(
                DatabaseFileFormat.EMPTY,
                SQLiteNotADatabaseException("file is not a database (code 26)")
            )
        )
        assertEquals(
            DatabaseFailureReason.INVALID_KEY,
            VaultDatabaseDiagnostics.classifyFailureReason(
                DatabaseFileFormat.ENCRYPTED_OR_UNKNOWN,
                IllegalArgumentException("Database passphrase must not be empty.")
            )
        )
    }

    @Test
    fun createSafetyBackup_preservesOriginalsAndCopiesAllSidecars() {
        val dbFile = tempFolder.newFile("vault_real.db").apply { writeBytes(byteArrayOf(10, 20, 30)) }
        val walFile = File(tempFolder.root, "vault_real.db-wal").apply { writeBytes(byteArrayOf(40, 50)) }
        val backupRoot = tempFolder.newFolder("recovery_backups")

        val backupDir = VaultDatabaseDiagnostics.createSafetyBackup(dbFile, backupRoot, timestampMillis = 12345L)
        assertNotNull(backupDir)
        assertTrue(dbFile.exists())
        assertTrue(walFile.exists())
        assertEquals(3L, File(backupDir, "vault_real.db").length())
        assertEquals(2L, File(backupDir, "vault_real.db-wal").length())
    }

    @Test
    fun archiveDatabaseAndSidecars_backsUpFirstThenRemovesOriginalsAndSidecars() {
        val dbFile = tempFolder.newFile("vault_decoy.db").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val walFile = File(tempFolder.root, "vault_decoy.db-wal").apply { writeBytes(byteArrayOf(5, 6)) }
        val shmFile = File(tempFolder.root, "vault_decoy.db-shm").apply { writeBytes(byteArrayOf(7, 8)) }
        val journalFile = File(tempFolder.root, "vault_decoy.db-journal").apply { writeBytes(byteArrayOf(9)) }
        val backupRoot = tempFolder.newFolder("recovery_backups")

        val archivedDir = VaultDatabaseDiagnostics.archiveDatabaseAndSidecars(dbFile, backupRoot, timestampMillis = 99999L)
        assertNotNull(archivedDir)
        assertFalse(dbFile.exists())
        assertFalse(walFile.exists())
        assertFalse(shmFile.exists())
        assertFalse(journalFile.exists())
        assertEquals(4L, File(archivedDir, "vault_decoy.db").length())
        assertEquals(2L, File(archivedDir, "vault_decoy.db-wal").length())
        assertEquals(2L, File(archivedDir, "vault_decoy.db-shm").length())
        assertEquals(1L, File(archivedDir, "vault_decoy.db-journal").length())
    }
}
