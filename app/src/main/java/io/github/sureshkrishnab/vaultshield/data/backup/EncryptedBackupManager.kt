package io.github.sureshkrishnab.vaultshield.data.backup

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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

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

/**
 * Passphrase-encrypted streaming `.pvault` backup/restore engine via SAF.
 * Format:
 *   [4B magic "PVLT"][4B version=1][16B salt][12B GCM IV][4B iterations]
 *   [AES-256-GCM encrypted payload stream:
 *      [4B manifestLen <= 5MB][manifest UTF-8 JSON]
 *      [4B blobCount]
 *      repeated blobCount times: [4B nameLen][name UTF-8][8B plainLen][plainBytes]
 *   ]
 * Uses streaming I/O and atomic staging directory swap on restore to prevent OOM and partial writes.
 */
object EncryptedBackupManager {
    val MAGIC_HEADER = byteArrayOf('P'.code.toByte(), 'V'.code.toByte(), 'L'.code.toByte(), 'T'.code.toByte())
    const val FORMAT_VERSION = 1
    const val MAX_MANIFEST_BYTES = 5 * 1024 * 1024 // 5 MB safety cap
    const val MAX_BLOB_NAME_BYTES = 256
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val BUFFER_SIZE = 64 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportBackup(
        passphrase: String,
        outputStream: OutputStream,
        folders: List<VaultFolderEntity>,
        items: List<VaultItemEntity>,
        notes: List<SecretNoteEntity>,
        blobsDir: File,
        streamCipher: VaultStreamCipher,
        iterations: Int = PinHasher.ITERATIONS
    ) {
        require(passphrase.length >= 8) { "Backup passphrase must be at least 8 characters." }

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
        val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
        val chars = passphrase.toCharArray()
        val keyBytes = try {
            PinHasher.deriveKey(chars, salt, iterations)
        } finally {
            chars.fill('\u0000')
        }

        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(
                    Cipher.ENCRYPT_MODE,
                    SecretKeySpec(keyBytes, "AES"),
                    GCMParameterSpec(GCM_TAG_BITS, iv)
                )
                updateAAD(MAGIC_HEADER)
            }

            BufferedOutputStream(outputStream, BUFFER_SIZE).use { buffered ->
                val headerOut = DataOutputStream(buffered)
                headerOut.write(MAGIC_HEADER)
                headerOut.writeInt(FORMAT_VERSION)
                headerOut.write(salt)
                headerOut.write(iv)
                headerOut.writeInt(iterations)
                headerOut.flush()

                CipherOutputStream(buffered, cipher).use { cos ->
                    DataOutputStream(cos).use { dos ->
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

                            // Stream directly through Tink SeekableByteChannel so zero plaintext temp files hit disk.
                            // Tink requires one read() call before SeekableByteChannelDecrypter.size() can be queried.
                            streamCipher.openSeekableDecryptChannel(encFile, item.blobFileName).use { channel ->
                                val rawBuf = ByteArray(BUFFER_SIZE)
                                val byteBuffer = java.nio.ByteBuffer.wrap(rawBuf)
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
     * Variant for pure-JVM backup export/verification without StreamingAead wrapper.
     */
    fun exportPlainPayloadForTest(
        passphrase: String,
        outputStream: OutputStream,
        manifest: VaultBackupManifest,
        blobs: Map<String, ByteArray>,
        iterations: Int = 1_000
    ) {
        require(passphrase.length >= 8) { "Backup passphrase must be at least 8 characters." }
        val manifestBytes = json.encodeToString(VaultBackupManifest.serializer(), manifest)
            .toByteArray(StandardCharsets.UTF_8)
        require(manifestBytes.size <= MAX_MANIFEST_BYTES) {
            "Backup manifest exceeds 5 MB limit."
        }
        val salt = PinHasher.generateSalt()
        val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
        val chars = passphrase.toCharArray()
        val keyBytes = try {
            PinHasher.deriveKey(chars, salt, iterations)
        } finally {
            chars.fill('\u0000')
        }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
                updateAAD(MAGIC_HEADER)
            }
            val headerOut = DataOutputStream(outputStream)
            headerOut.write(MAGIC_HEADER)
            headerOut.writeInt(FORMAT_VERSION)
            headerOut.write(salt)
            headerOut.write(iv)
            headerOut.writeInt(iterations)
            headerOut.flush()
            CipherOutputStream(outputStream, cipher).use { cos ->
                DataOutputStream(cos).use { dos ->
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
     * Validates header, decrypts into a staging directory, verifies the 5 MB manifest cap,
     * and returns re-encrypted blob staging files ready for atomic swap into vault_blobs/.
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
                require(version == FORMAT_VERSION) { "Unsupported .pvault version: $version" }

                val salt = ByteArray(PinHasher.SALT_BYTES)
                headerIn.readFully(salt)
                val iv = ByteArray(GCM_IV_BYTES)
                headerIn.readFully(iv)
                val iterations = headerIn.readInt()
                require(iterations in 1_000..1_000_000) { "Invalid backup KDF iterations." }

                val chars = passphrase.toCharArray()
                keyBytes = try {
                    PinHasher.deriveKey(chars, salt, iterations)
                } finally {
                    chars.fill('\u0000')
                }

                val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(
                        Cipher.DECRYPT_MODE,
                        SecretKeySpec(keyBytes, "AES"),
                        GCMParameterSpec(GCM_TAG_BITS, iv)
                    )
                    updateAAD(MAGIC_HEADER)
                }

                CipherInputStream(buffered, cipher).use { cis ->
                    DataInputStream(cis).use { dis ->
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
                            require(!blobName.contains('/') && !blobName.contains("..")) {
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
     * Atomically promotes staged encrypted blobs into [targetBlobsDir] and cleans up staging.
     */
    fun commitStagedBlobs(result: ParsedBackupResult, targetBlobsDir: File) {
        targetBlobsDir.mkdirs()
        try {
            for ((name, stagedFile) in result.stagedBlobs) {
                val target = File(targetBlobsDir, name)
                if (!stagedFile.renameTo(target)) {
                    stagedFile.copyTo(target, overwrite = true)
                    stagedFile.delete()
                }
            }
        } finally {
            result.stagingDir.deleteRecursively()
        }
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
