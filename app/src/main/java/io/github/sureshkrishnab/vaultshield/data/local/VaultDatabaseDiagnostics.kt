package io.github.sureshkrishnab.vaultshield.data.local

import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets

/**
 * Classification of a database file's leading header bytes.
 * Inspected strictly read-only — never modifies or deletes the file.
 */
enum class DatabaseFileFormat {
    DOES_NOT_EXIST,
    EMPTY,
    PLAIN_SQLITE,
    ENCRYPTED_OR_UNKNOWN
}

/**
 * Typed failure category for SQLCipher / Room database open errors.
 */
enum class DatabaseFailureReason(val displayTitle: String, val userSummary: String) {
    WRONG_KEY_OR_VERSION_MISMATCH(
        displayTitle = "Encryption Key Mismatch",
        userSummary = "The existing database file could not be decrypted with the current key (SQLITE_NOTADB code 26). This commonly happens if settings were reset or upgraded from v1.0.x while the previous database file remained on disk."
    ),
    PLAIN_SQLITE_DETECTED(
        displayTitle = "Unencrypted SQLite File Detected",
        userSummary = "The database file has a standard unencrypted SQLite header, so SQLCipher refused to open it as encrypted. The file was left untouched."
    ),
    CORRUPTED_OR_SIDECAR_MISMATCH(
        displayTitle = "Database Integrity or Sidecar Error",
        userSummary = "The database file or its WAL/journal sidecar files appear damaged or mismatched. No files were deleted."
    ),
    INVALID_KEY(
        displayTitle = "Missing or Empty Database Key",
        userSummary = "VaultShield refused to open the database because the derived database key was empty."
    ),
    UNEXPECTED_ERROR(
        displayTitle = "Database Initialization Failed",
        userSummary = "SQLCipher encountered an unexpected error while opening the database. No files were deleted."
    )
}

/**
 * Non-sensitive diagnostic snapshot describing the state of a VaultShield database file.
 * Intentionally excludes encryption keys, salts, PINs, or database contents.
 */
data class DatabaseDiagnostics(
    val dbName: String,
    val fileExists: Boolean,
    val sizeBytes: Long,
    val headerFormat: DatabaseFileFormat,
    val hasWalFile: Boolean,
    val hasShmFile: Boolean,
    val hasJournalFile: Boolean,
    val failureReason: DatabaseFailureReason,
    val errorClass: String,
    val errorMessage: String,
    val legacyPrefsBackupCount: Int = 0
) {
    val hasSidecarFiles: Boolean
        get() = hasWalFile || hasShmFile || hasJournalFile

    fun toSafeLogLine(): String {
        return "db=$dbName exists=$fileExists size=$sizeBytes format=$headerFormat " +
            "wal=$hasWalFile shm=$hasShmFile journal=$hasJournalFile " +
            "reason=$failureReason err=$errorClass legacyBackups=$legacyPrefsBackupCount"
    }
}

/**
 * Pure JVM/Android read-only SQLCipher diagnostics and non-destructive backup helpers.
 * Zero UI imports; zero secrets logged or returned.
 */
object VaultDatabaseDiagnostics {

    /** Standard 16-byte SQLite 3 unencrypted header: "SQLite format 3\0". */
    private val PLAIN_SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(StandardCharsets.US_ASCII)
    const val BACKUP_DIR_NAME = "recovery_backups"

    fun isPlainSqliteHeader(headerBytes: ByteArray): Boolean {
        if (headerBytes.size < PLAIN_SQLITE_MAGIC.size) return false
        for (i in PLAIN_SQLITE_MAGIC.indices) {
            if (headerBytes[i] != PLAIN_SQLITE_MAGIC[i]) return false
        }
        return true
    }

    fun classifyFileHeader(dbFile: File): DatabaseFileFormat {
        if (!dbFile.exists() || !dbFile.isFile) return DatabaseFileFormat.DOES_NOT_EXIST
        val length = dbFile.length()
        if (length == 0L) return DatabaseFileFormat.EMPTY
        return runCatching {
            val header = ByteArray(PLAIN_SQLITE_MAGIC.size)
            val bytesRead = FileInputStream(dbFile).use { input ->
                var total = 0
                while (total < header.size) {
                    val read = input.read(header, total, header.size - total)
                    if (read <= 0) break
                    total += read
                }
                total
            }
            if (bytesRead == 0) {
                DatabaseFileFormat.EMPTY
            } else if (bytesRead == PLAIN_SQLITE_MAGIC.size && isPlainSqliteHeader(header)) {
                DatabaseFileFormat.PLAIN_SQLITE
            } else {
                DatabaseFileFormat.ENCRYPTED_OR_UNKNOWN
            }
        }.getOrDefault(DatabaseFileFormat.ENCRYPTED_OR_UNKNOWN)
    }

    fun sidecarFiles(dbFile: File): List<File> {
        val parent = dbFile.parentFile ?: return emptyList()
        val name = dbFile.name
        return listOf(
            File(parent, "$name-wal"),
            File(parent, "$name-shm"),
            File(parent, "$name-journal")
        )
    }

    fun classifyFailureReason(
        headerFormat: DatabaseFileFormat,
        error: Throwable,
        hasSidecars: Boolean = false
    ): DatabaseFailureReason {
        if (error is IllegalArgumentException && error.message?.contains("empty", ignoreCase = true) == true) {
            return DatabaseFailureReason.INVALID_KEY
        }
        if (headerFormat == DatabaseFileFormat.PLAIN_SQLITE) {
            return DatabaseFailureReason.PLAIN_SQLITE_DETECTED
        }
        val simpleName = error.javaClass.simpleName
        val message = error.message.orEmpty()
        val isNotADb = simpleName == "SQLiteNotADatabaseException" ||
            message.contains("file is not a database", ignoreCase = true) ||
            message.contains("(code 26)", ignoreCase = true)
        if (isNotADb) {
            return when {
                headerFormat == DatabaseFileFormat.EMPTY -> DatabaseFailureReason.CORRUPTED_OR_SIDECAR_MISMATCH
                hasSidecars && error.message?.contains("wal", ignoreCase = true) == true ->
                    DatabaseFailureReason.CORRUPTED_OR_SIDECAR_MISMATCH
                else -> DatabaseFailureReason.WRONG_KEY_OR_VERSION_MISMATCH
            }
        }
        val isCorrupt = simpleName == "SQLiteDatabaseCorruptException" ||
            message.contains("malformed", ignoreCase = true) ||
            message.contains("corrupt", ignoreCase = true)
        if (isCorrupt) {
            return DatabaseFailureReason.CORRUPTED_OR_SIDECAR_MISMATCH
        }
        return DatabaseFailureReason.UNEXPECTED_ERROR
    }

    fun inspectDatabaseFile(
        dbFile: File,
        error: Throwable,
        legacyPrefsBackupCount: Int = 0
    ): DatabaseDiagnostics {
        val format = classifyFileHeader(dbFile)
        val sidecars = sidecarFiles(dbFile)
        val hasWal = sidecars.getOrNull(0)?.exists() == true
        val hasShm = sidecars.getOrNull(1)?.exists() == true
        val hasJournal = sidecars.getOrNull(2)?.exists() == true
        val reason = classifyFailureReason(
            headerFormat = format,
            error = error,
            hasSidecars = hasWal || hasShm || hasJournal
        )
        return DatabaseDiagnostics(
            dbName = dbFile.name,
            fileExists = dbFile.exists() && dbFile.isFile,
            sizeBytes = if (dbFile.exists() && dbFile.isFile) dbFile.length() else 0L,
            headerFormat = format,
            hasWalFile = hasWal,
            hasShmFile = hasShm,
            hasJournalFile = hasJournal,
            failureReason = reason,
            errorClass = error.javaClass.simpleName,
            errorMessage = sanitizeErrorMessage(error.message),
            legacyPrefsBackupCount = legacyPrefsBackupCount
        )
    }

    /**
     * Copies the existing database file and any WAL/SHM/journal sidecars into a timestamped
     * recovery directory WITHOUT deleting or modifying the originals.
     * Returns the backup directory if at least one file was backed up and verified, or null.
     */
    fun createSafetyBackup(
        dbFile: File,
        backupRootDir: File,
        timestampMillis: Long = System.currentTimeMillis()
    ): File? {
        val filesToCopy = (listOf(dbFile) + sidecarFiles(dbFile)).filter { it.exists() && it.isFile }
        if (filesToCopy.isEmpty()) return null
        val backupDir = File(backupRootDir, "${dbFile.name}_$timestampMillis")
        if (!backupDir.mkdirs() && !backupDir.isDirectory) return null
        return try {
            for (src in filesToCopy) {
                val dest = File(backupDir, src.name)
                src.copyTo(dest, overwrite = true)
                check(dest.exists() && dest.length() == src.length()) {
                    "Backup size verification failed for ${src.name}"
                }
            }
            backupDir
        } catch (_: Throwable) {
            runCatching { backupDir.deleteRecursively() }
            null
        }
    }

    /**
     * Creates and size-verifies a full safety backup of the database and its sidecars FIRST,
     * and ONLY if verification succeeds removes the originals (including stale `-wal`/`-shm`/`-journal`)
     * so a fresh database cannot collide with leftover sidecar files.
     */
    fun archiveDatabaseAndSidecars(
        dbFile: File,
        backupRootDir: File,
        timestampMillis: Long = System.currentTimeMillis()
    ): File? {
        val existingFiles = (listOf(dbFile) + sidecarFiles(dbFile)).filter { it.exists() && it.isFile }
        if (existingFiles.isEmpty()) return null
        val backupDir = createSafetyBackup(dbFile, backupRootDir, timestampMillis) ?: return null
        for (file in existingFiles) {
            file.delete()
        }
        return backupDir
    }

    private fun sanitizeErrorMessage(message: String?): String {
        if (message.isNullOrBlank()) return "Unknown SQLite error"
        return message.replace(Regex("x'[0-9a-fA-F]+'"), "x'[HIDDEN]'").take(240)
    }
}
