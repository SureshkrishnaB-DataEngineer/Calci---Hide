package io.github.sureshkrishnab.vaultshield.data.backup

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import io.github.sureshkrishnab.vaultshield.data.local.SecretNoteEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultFolderEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity
import io.github.sureshkrishnab.vaultshield.security.PinHasher
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.UUID

@Serializable
data class VaultBackupFolder(
    val id: Long,
    val name: String,
    val createdAtMillis: Long
)

@Serializable
data class VaultBackupItem(
    val folderId: Long?,
    val mediaType: String,
    val originalName: String,
    val mimeType: String,
    val blobFileName: String,
    val sizeBytes: Long,
    val durationMillis: Long,
    val addedAtMillis: Long,
    val trashedAtMillis: Long?
)

@Serializable
data class VaultBackupNote(
    val title: String,
    val body: String,
    val updatedAtMillis: Long
)

@Serializable
data class VaultBackupManifest(
    val schemaVersion: Int = 1,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val folders: List<VaultBackupFolder> = emptyList(),
    val items: List<VaultBackupItem> = emptyList(),
    val notes: List<VaultBackupNote> = emptyList()
)

data class ParsedBackupResult(
    val manifest: VaultBackupManifest,
    val stagedBlobs: Map<String, File>,
    val stagingDir: File
)

data class BackupVerifySummary(
    val formatVersion: Int,
    val iterations: Int,
    val folderCount: Int,
    val itemCount: Int,
    val noteCount: Int,
    val blobCount: Int,
    val totalPlaintextBytes: Long
)

/**
 * Passphrase-encrypted streaming `.pvault` v2 backup/restore engine via SAF.
 *
 * Format v2 (S2 + S8):
 *   [4B magic "PVLT"][4B version=2][16B salt][4B iterations >= 600,000]
 *   [Tink AesGcmHkdfStreaming (AES256_GCM_HKDF_4KB) authenticated segment stream:
 *      [4B manifestLen <= 5MB][manifest UTF-8 JSON]
 *      [4B blobCount]
 *      repeated blobCount times: [4B nameLen][name UTF-8][8B plainLen][plainBytes]
 *   ]
 *
 * Uses constant 4 KB segment memory (zero OOM on multi-GB vaults) and zero plaintext temp files.
 */
object EncryptedBackupManager {
    val MAGIC_HEADER = byteArrayOf('P'.code.toByte(), 'V'.code.toByte(), 'L'.code.toByte(), 'T'.code.toByte())
    const val FORMAT_VERSION = 2
    const val MAX_MANIFEST_BYTES = 5 * 1024 * 1024 // 5 MB safety cap
    const val MAX_BLOB_NAME_BYTES = 256
    private const val SEGMENT_SIZE_BYTES = 4096
    private const val BUFFER_SIZE = 64 * 1024

    private val STREAM_AAD = "vaultshield_pvault_v2".toByteArray(StandardCharsets.UTF_8)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun newStreamingAead(keyBytes: ByteArray): AesGcmHkdfStreaming {
        return AesGcmHkdfStreaming(keyBytes, "HmacSha256", 32, SEGMENT_SIZE_BYTES, 0)
    }

    fun exportBackup(
        passphrase: String,
        outputStream: OutputStream,
        folders: List<VaultFolderEntity>,
        items: List<VaultItemEntity>,
        notes: List<SecretNoteEntity>,
        blobsDir: File,
        streamCipher: VaultStreamCipher,
        iterations: Int = PinHasher.BACKUP_ITERATIONS
    ) {
        require(PinHasher.isValidBackupPassphrase(passphrase)) {
            "Backup passphrase must be at least ${PinHasher.MIN_BACKUP_PASSPHRASE_LENGTH} characters."
        }
        require(iterations in PinHasher.MIN_BACKUP_ITERATIONS..PinHasher.MAX_BACKUP_ITERATIONS) {
            "Backup KDF iterations must be at least ${PinHasher.MIN_BACKUP_ITERATIONS}."
        }

        val manifest = VaultBackupManifest(
            schemaVersion = 1,
            createdAtMillis = System.currentTimeMillis(),
            folders = folders.map { VaultBackupFolder(it.id, it.name, it.createdAtMillis) },
            items = items.map {
                VaultBackupItem(
                    folderId = it.folderId,
                    mediaType = it.mediaType,
                    originalName = it.originalName,
                    mimeType = it.mimeType,
                    blobFileName = it.blobFileName,
                    sizeBytes = it.sizeBytes,
                    durationMillis = it.durationMillis,
                    addedAtMillis = it.addedAtMillis,
                    trashedAtMillis = it.trashedAtMillis
                )
            },
            notes = notes.map { VaultBackupNote(it.title, it.body, it.updatedAtMillis) }
        )

        val manifestBytes = json.encodeToString(VaultBackupManifest.serializer(), manifest)
            .toByteArray(StandardCharsets.UTF_8)
        require(manifestBytes.size <= MAX_MANIFEST_BYTES) {
            "Backup manifest exceeds 5 MB limit."
        }

        val salt = PinHasher.generateSalt()
        val keyBytes = PinHasher.deriveKeyFromString(passphrase, salt, iterations)

        try {
            val streamingAead = newStreamingAead(keyBytes)
            BufferedOutputStream(outputStream, BUFFER_SIZE).use { buffered ->
                val headerOut = DataOutputStream(buffered)
                headerOut.write(MAGIC_HEADER)
                headerOut.writeInt(FORMAT_VERSION)
                headerOut.write(salt)
                headerOut.writeInt(iterations)
                headerOut.flush()

                streamingAead.newEncryptingStream(buffered, STREAM_AAD).use { encOut ->
                    DataOutputStream(encOut).use { dos ->
                        dos.writeInt(manifestBytes.size)
                        dos.write(manifestBytes)

                        val availableItems = items.filter {
                            File(blobsDir, it.blobFileName).isFile
                        }
                        dos.writeInt(availableItems.size)

                        for (item in availableItems) {
                            val encFile = File(blobsDir, item.blobFileName)
                            val nameBytes = item.blobFileName.toByteArray(StandardCharsets.UTF_8)
                            dos.writeInt(nameBytes.size)
                            dos.write(nameBytes)

                            // Stream directly through Tink SeekableByteChannel (prime read before size()).
                            streamCipher.openSeekableDecryptChannel(encFile, item.blobFileName).use { channel ->
                                val rawBuf = ByteArray(BUFFER_SIZE)
                                val byteBuffer = ByteBuffer.wrap(rawBuf)
                                try {
                                    byteBuffer.clear()
                                    val firstRead = channel.read(byteBuffer)
                                    val exactLen = if (firstRead <= 0) 0L else channel.size()
                                    dos.writeLong(exactLen)
                                    if (firstRead > 0) {
                                        dos.write(rawBuf, 0, firstRead)
                                        while (true) {
                                            byteBuffer.clear()
                                            val read = channel.read(byteBuffer)
                                            if (read <= 0) break
                                            dos.write(rawBuf, 0, read)
                                        }
                                    }
                                } finally {
                                    rawBuf.fill(0)
                                }
                            }
                        }
                        dos.flush()
                    }
                }
            }
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * Pure-JVM helper for unit testing the v2 streaming format.
     */
    fun exportPlainPayloadForTest(
        passphrase: String,
        outputStream: OutputStream,
        manifest: VaultBackupManifest,
        blobs: Map<String, ByteArray>,
        iterations: Int = PinHasher.BACKUP_ITERATIONS
    ) {
        require(PinHasher.isValidBackupPassphrase(passphrase)) {
            "Backup passphrase must be at least ${PinHasher.MIN_BACKUP_PASSPHRASE_LENGTH} characters."
        }
        require(iterations in PinHasher.MIN_BACKUP_ITERATIONS..PinHasher.MAX_BACKUP_ITERATIONS) {
            "Backup KDF iterations must be at least ${PinHasher.MIN_BACKUP_ITERATIONS}."
        }
        val manifestBytes = json.encodeToString(VaultBackupManifest.serializer(), manifest)
            .toByteArray(StandardCharsets.UTF_8)
        require(manifestBytes.size <= MAX_MANIFEST_BYTES) {
            "Backup manifest exceeds 5 MB limit."
        }
        val salt = PinHasher.generateSalt()
        val keyBytes = PinHasher.deriveKeyFromString(passphrase, salt, iterations)
        try {
            val streamingAead = newStreamingAead(keyBytes)
            val headerOut = DataOutputStream(outputStream)
            headerOut.write(MAGIC_HEADER)
            headerOut.writeInt(FORMAT_VERSION)
            headerOut.write(salt)
            headerOut.writeInt(iterations)
            headerOut.flush()
            streamingAead.newEncryptingStream(outputStream, STREAM_AAD).use { encOut ->
                DataOutputStream(encOut).use { dos ->
                    dos.writeInt(manifestBytes.size)
                    dos.write(manifestBytes)
                    dos.writeInt(blobs.size)
                    for ((name, data) in blobs) {
                        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
                        dos.writeInt(nameBytes.size)
                        dos.write(nameBytes)
                        dos.writeLong(data.size.toLong())
                        dos.write(data)
                    }
                    dos.flush()
                }
            }
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * Validates header, decrypts streaming v2 archive into staging, checks 5 MB manifest cap,
     * and re-encrypts blobs into per-vault staging files (S2/S4/S8).
     */
    fun importToStaging(
        passphrase: String,
        inputStream: InputStream,
        cacheParentDir: File,
        reencryptBlob: (blobName: String, input: InputStream, destFile: File) -> Unit
    ): ParsedBackupResult {
        val stagingDir = File(cacheParentDir, "pvault_stage_${UUID.randomUUID()}").apply { mkdirs() }
        val stagedBlobs = mutableMapOf<String, File>()

        var keyBytes: ByteArray? = null
        return try {
            BufferedInputStream(inputStream, BUFFER_SIZE).use { buffered ->
                val headerIn = DataInputStream(buffered)
                val magic = ByteArray(4)
                headerIn.readFully(magic)
                require(magic.contentEquals(MAGIC_HEADER)) { "Invalid .pvault backup header." }

                val version = headerIn.readInt()
                require(version == FORMAT_VERSION) {
                    "Unsupported .pvault format version: $version (expected v$FORMAT_VERSION)."
                }

                val salt = ByteArray(PinHasher.SALT_BYTES)
                headerIn.readFully(salt)
                val iterations = headerIn.readInt()
                require(iterations in PinHasher.MIN_BACKUP_ITERATIONS..PinHasher.MAX_BACKUP_ITERATIONS) {
                    "Backup KDF iterations below required minimum (${PinHasher.MIN_BACKUP_ITERATIONS})."
                }

                keyBytes = PinHasher.deriveKeyFromString(passphrase, salt, iterations)
                val streamingAead = newStreamingAead(keyBytes!!)

                streamingAead.newDecryptingStream(buffered, STREAM_AAD).use { decIn ->
                    DataInputStream(decIn).use { dis ->
                        val manifestLen = dis.readInt()
                        require(manifestLen in 1..MAX_MANIFEST_BYTES) {
                            "Backup manifest size invalid or exceeds 5 MB cap ($manifestLen bytes)."
                        }
                        val manifestBytes = ByteArray(manifestLen)
                        dis.readFully(manifestBytes)
                        val manifest = json.decodeFromString(
                            VaultBackupManifest.serializer(),
                            String(manifestBytes, StandardCharsets.UTF_8)
                        )

                        val blobCount = dis.readInt()
                        require(blobCount in 0..100_000) { "Invalid blob count in backup." }

                        repeat(blobCount) {
                            val nameLen = dis.readInt()
                            require(nameLen in 1..MAX_BLOB_NAME_BYTES) { "Invalid blob name length." }
                            val nameBytes = ByteArray(nameLen)
                            dis.readFully(nameBytes)
                            val blobName = String(nameBytes, StandardCharsets.UTF_8)
                            require(!blobName.contains('/') && !blobName.contains('\\') && !blobName.contains("..")) {
                                "Unsafe blob path in backup archive."
                            }
                            val blobLen = dis.readLong()
                            require(blobLen >= 0L) { "Negative blob length in backup archive." }

                            val destFile = File(stagingDir, blobName)
                            val bounded = BoundedInputStream(dis, blobLen)
                            reencryptBlob(blobName, bounded, destFile)
                            bounded.drainRemaining()
                            stagedBlobs[blobName] = destFile
                        }

                        ParsedBackupResult(
                            manifest = manifest,
                            stagedBlobs = stagedBlobs,
                            stagingDir = stagingDir
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            stagingDir.deleteRecursively()
            throw t
        } finally {
            keyBytes?.fill(0)
        }
    }

    /**
     * Authenticates and reads every segment of a `.pvault` backup without modifying any vault data (F1).
     */
    fun verifyBackup(passphrase: String, inputStream: InputStream): BackupVerifySummary {
        var keyBytes: ByteArray? = null
        return try {
            BufferedInputStream(inputStream, BUFFER_SIZE).use { buffered ->
                val headerIn = DataInputStream(buffered)
                val magic = ByteArray(4)
                headerIn.readFully(magic)
                require(magic.contentEquals(MAGIC_HEADER)) { "Invalid .pvault backup header." }

                val version = headerIn.readInt()
                require(version == FORMAT_VERSION) {
                    "Unsupported .pvault format version: $version (expected v$FORMAT_VERSION)."
                }
                val salt = ByteArray(PinHasher.SALT_BYTES)
                headerIn.readFully(salt)
                val iterations = headerIn.readInt()
                require(iterations in PinHasher.MIN_BACKUP_ITERATIONS..PinHasher.MAX_BACKUP_ITERATIONS) {
                    "Backup KDF iterations below required minimum (${PinHasher.MIN_BACKUP_ITERATIONS})."
                }

                keyBytes = PinHasher.deriveKeyFromString(passphrase, salt, iterations)
                val streamingAead = newStreamingAead(keyBytes!!)

                streamingAead.newDecryptingStream(buffered, STREAM_AAD).use { decIn ->
                    DataInputStream(decIn).use { dis ->
                        val manifestLen = dis.readInt()
                        require(manifestLen in 1..MAX_MANIFEST_BYTES) {
                            "Backup manifest size invalid or exceeds 5 MB cap."
                        }
                        val manifestBytes = ByteArray(manifestLen)
                        dis.readFully(manifestBytes)
                        val manifest = json.decodeFromString(
                            VaultBackupManifest.serializer(),
                            String(manifestBytes, StandardCharsets.UTF_8)
                        )
                        val blobCount = dis.readInt()
                        require(blobCount in 0..100_000) { "Invalid blob count in backup." }
                        var totalBytes = 0L
                        val buf = ByteArray(BUFFER_SIZE)
                        repeat(blobCount) {
                            val nameLen = dis.readInt()
                            require(nameLen in 1..MAX_BLOB_NAME_BYTES) { "Invalid blob name length." }
                            val nameBytes = ByteArray(nameLen)
                            dis.readFully(nameBytes)
                            val blobLen = dis.readLong()
                            require(blobLen >= 0L) { "Negative blob length in backup archive." }
                            val bounded = BoundedInputStream(dis, blobLen)
                            while (true) {
                                val read = bounded.read(buf)
                                if (read <= 0) break
                                totalBytes += read
                            }
                        }
                        BackupVerifySummary(
                            formatVersion = version,
                            iterations = iterations,
                            folderCount = manifest.folders.size,
                            itemCount = manifest.items.size,
                            noteCount = manifest.notes.size,
                            blobCount = blobCount,
                            totalPlaintextBytes = totalBytes
                        )
                    }
                }
            }
        } finally {
            keyBytes?.fill(0)
        }
    }

    /**
     * Moves only non-duplicate staged blobs into [targetBlobsDir], returning the list of files
     * actually moved so the caller can roll them back if the Room DB transaction fails (S4).
     */
    fun promoteNonDuplicateBlobs(
        result: ParsedBackupResult,
        targetBlobsDir: File,
        existingBlobNames: Set<String>
    ): List<File> {
        targetBlobsDir.mkdirs()
        val moved = mutableListOf<File>()
        try {
            for ((name, stagedFile) in result.stagedBlobs) {
                if (name in existingBlobNames) continue
                val target = File(targetBlobsDir, name)
                if (target.exists()) continue
                if (!stagedFile.renameTo(target)) {
                    stagedFile.copyTo(target, overwrite = false)
                    stagedFile.delete()
                }
                moved += target
            }
            return moved
        } catch (t: Throwable) {
            moved.forEach { runCatching { it.delete() } }
            throw t
        }
    }

    fun cleanupStaging(result: ParsedBackupResult) {
        result.stagingDir.deleteRecursively()
    }

    private class BoundedInputStream(
        private val delegate: InputStream,
        private var remaining: Long
    ) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = delegate.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val count = delegate.read(b, off, toRead)
            if (count > 0) remaining -= count
            return count
        }

        fun drainRemaining() {
            val buf = ByteArray(4096)
            while (remaining > 0L) {
                if (read(buf) <= 0) break
            }
        }
    }
}
