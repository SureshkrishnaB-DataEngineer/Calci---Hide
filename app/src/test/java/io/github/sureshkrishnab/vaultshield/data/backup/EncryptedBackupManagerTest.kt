package io.github.sureshkrishnab.vaultshield.data.backup

import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity
import io.github.sureshkrishnab.vaultshield.security.PinHasher
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class EncryptedBackupManagerTest {

    @Test
    fun exportVerifyAndImport_v2StreamingRoundTripsAndSkipsDuplicates() {
        val tempRoot = Files.createTempDirectory("pvault_v2_test").toFile()
        try {
            val manifest = VaultBackupManifest(
                schemaVersion = 1,
                createdAtMillis = 1_700_000_000_000L,
                folders = listOf(VaultBackupFolder(1L, "Private Docs", 1_700_000_000_000L)),
                items = listOf(
                    VaultBackupItem(
                        folderId = 1L,
                        mediaType = "DOCUMENT",
                        originalName = "passport.pdf",
                        mimeType = "application/pdf",
                        blobFileName = "abc-123.enc",
                        sizeBytes = 12L,
                        durationMillis = 0L,
                        addedAtMillis = 1_700_000_000_000L,
                        trashedAtMillis = null
                    )
                ),
                notes = listOf(VaultBackupNote("WiFi", "secret-pass", 1_700_000_000_000L))
            )
            val blobPayload = "hello-secret".toByteArray()
            val out = ByteArrayOutputStream()

            EncryptedBackupManager.exportPlainPayloadForTest(
                passphrase = "StrongPassword123!",
                outputStream = out,
                manifest = manifest,
                blobs = mapOf("abc-123.enc" to blobPayload),
                iterations = PinHasher.MIN_BACKUP_ITERATIONS
            )
            val archiveBytes = out.toByteArray()

            // Verify backup summary without mutating disk (F1)
            val summary = EncryptedBackupManager.verifyBackup(
                passphrase = "StrongPassword123!",
                inputStream = ByteArrayInputStream(archiveBytes)
            )
            assertEquals(2, summary.formatVersion)
            assertEquals(PinHasher.MIN_BACKUP_ITERATIONS, summary.iterations)
            assertEquals(1, summary.folderCount)
            assertEquals(1, summary.itemCount)
            assertEquals(1, summary.noteCount)
            assertEquals(1, summary.blobCount)
            assertEquals(blobPayload.size.toLong(), summary.totalPlaintextBytes)

            val parsed = EncryptedBackupManager.importToStaging(
                passphrase = "StrongPassword123!",
                inputStream = ByteArrayInputStream(archiveBytes),
                cacheParentDir = tempRoot
            ) { _, stream, dest ->
                dest.writeBytes(stream.readBytes())
            }

            val targetDir = File(tempRoot, "vault_blobs")
            val moved = EncryptedBackupManager.promoteNonDuplicateBlobs(parsed, targetDir, emptySet())
            assertEquals(1, moved.size)
            assertArrayEquals(blobPayload, File(targetDir, "abc-123.enc").readBytes())
            EncryptedBackupManager.cleanupStaging(parsed)

            // Duplicate blob must be skipped on re-import (S4)
            val parsedDup = EncryptedBackupManager.importToStaging(
                passphrase = "StrongPassword123!",
                inputStream = ByteArrayInputStream(archiveBytes),
                cacheParentDir = tempRoot
            ) { _, stream, dest ->
                dest.writeBytes(stream.readBytes())
            }
            val skipped = EncryptedBackupManager.promoteNonDuplicateBlobs(
                parsedDup,
                targetDir,
                setOf("abc-123.enc")
            )
            assertTrue(skipped.isEmpty())
            EncryptedBackupManager.cleanupStaging(parsedDup)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun export_rejectsShortPassphraseUnder12Chars() {
        EncryptedBackupManager.exportPlainPayloadForTest(
            passphrase = "shortpass11",
            outputStream = ByteArrayOutputStream(),
            manifest = VaultBackupManifest(),
            blobs = emptyMap(),
            iterations = PinHasher.MIN_BACKUP_ITERATIONS
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun export_rejectsIterationsBelow600k() {
        EncryptedBackupManager.exportPlainPayloadForTest(
            passphrase = "StrongPassword123!",
            outputStream = ByteArrayOutputStream(),
            manifest = VaultBackupManifest(),
            blobs = emptyMap(),
            iterations = 100_000
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun import_rejectsInvalidMagicHeader() {
        val tempRoot = Files.createTempDirectory("pvault_bad_hdr").toFile()
        try {
            EncryptedBackupManager.importToStaging(
                passphrase = "StrongPassword123!",
                inputStream = ByteArrayInputStream("NOT_A_PVAULT_FILE".toByteArray()),
                cacheParentDir = tempRoot
            ) { _, _, _ -> }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun import_wrongPassphrase_failsAndCleansUpStaging() {
        val tempRoot = Files.createTempDirectory("pvault_wrong_pw").toFile()
        try {
            val out = ByteArrayOutputStream()
            EncryptedBackupManager.exportPlainPayloadForTest(
                passphrase = "CorrectPassword!",
                outputStream = out,
                manifest = VaultBackupManifest(),
                blobs = emptyMap(),
                iterations = PinHasher.MIN_BACKUP_ITERATIONS
            )

            var failed = false
            try {
                EncryptedBackupManager.importToStaging(
                    passphrase = "WrongPassword!!",
                    inputStream = ByteArrayInputStream(out.toByteArray()),
                    cacheParentDir = tempRoot
                ) { _, _, _ -> }
            } catch (_: Throwable) {
                failed = true
            }
            assertTrue("Expected wrong passphrase to fail", failed)
            assertTrue("Staging directory should be cleaned up", tempRoot.listFiles().orEmpty().isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun export_rejectsOversizedManifestOver5Mb() {
        val hugeBody = "A".repeat(EncryptedBackupManager.MAX_MANIFEST_BYTES + 1024)
        val manifest = VaultBackupManifest(
            notes = listOf(VaultBackupNote("huge", hugeBody, 1_700_000_000_000L))
        )
        EncryptedBackupManager.exportPlainPayloadForTest(
            passphrase = "StrongPassword123!",
            outputStream = ByteArrayOutputStream(),
            manifest = manifest,
            blobs = emptyMap(),
            iterations = PinHasher.MIN_BACKUP_ITERATIONS
        )
    }

    @Test
    fun exportBackup_withTinkStreamingAead_roundTripsCleanly() {
        val tempRoot = Files.createTempDirectory("pvault_tink_test").toFile()
        try {
            StreamingAeadConfig.register()
            val handle = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM_HKDF_4KB"))
            val streamingAead = handle.getPrimitive(RegistryConfiguration.get(), StreamingAead::class.java)
            val cipher = VaultStreamCipher(streamingAead)
            val blobsDir = File(tempRoot, "blobs").apply { mkdirs() }
            val payload = ByteArray(150_000) { (it % 251).toByte() }
            val blobName = "video_test.enc"
            cipher.encryptBytes(payload, File(blobsDir, blobName), blobName)

            val item = VaultItemEntity(
                id = 1L,
                mediaType = "VIDEO",
                originalName = "clip.mp4",
                mimeType = "video/mp4",
                blobFileName = blobName,
                sizeBytes = payload.size.toLong()
            )
            val out = ByteArrayOutputStream()
            EncryptedBackupManager.exportBackup(
                passphrase = "StrongPassword123!",
                outputStream = out,
                folders = emptyList(),
                items = listOf(item),
                notes = emptyList(),
                blobsDir = blobsDir,
                streamCipher = cipher,
                iterations = PinHasher.MIN_BACKUP_ITERATIONS
            )

            val restoreDir = File(tempRoot, "restored").apply { mkdirs() }
            val parsed = EncryptedBackupManager.importToStaging(
                passphrase = "StrongPassword123!",
                inputStream = ByteArrayInputStream(out.toByteArray()),
                cacheParentDir = tempRoot
            ) { name, stream, dest ->
                cipher.encryptStream(stream, dest, name)
            }
            val moved = EncryptedBackupManager.promoteNonDuplicateBlobs(parsed, restoreDir, emptySet())
            assertFalse(moved.isEmpty())
            val decrypted = cipher.decryptToMemory(File(restoreDir, blobName), blobName)
            assertArrayEquals(payload, decrypted)
            EncryptedBackupManager.cleanupStaging(parsed)
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
