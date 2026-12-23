package io.github.sureshkrishnab.vaultshield.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class EncryptedBackupManagerTest {

    @Test
    fun exportAndImport_roundTripsManifestAndBlobs() {
        val tempRoot = Files.createTempDirectory("pvault_test").toFile()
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
                iterations = 1_000
            )

            val parsed = EncryptedBackupManager.importToStaging(
                passphrase = "StrongPassword123!",
                inputStream = ByteArrayInputStream(out.toByteArray()),
                cacheParentDir = tempRoot
            ) { _, stream, dest ->
                dest.writeBytes(stream.readBytes())
            }

            assertEquals(1, parsed.manifest.folders.size)
            assertEquals("Private Docs", parsed.manifest.folders.first().name)
            assertEquals("passport.pdf", parsed.manifest.items.first().originalName)
            assertEquals("WiFi", parsed.manifest.notes.first().title)

            val targetDir = File(tempRoot, "vault_blobs")
            EncryptedBackupManager.commitStagedBlobs(parsed, targetDir)
            assertArrayEquals(blobPayload, File(targetDir, "abc-123.enc").readBytes())
        } finally {
            tempRoot.deleteRecursively()
        }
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
                iterations = 1_000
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
            val leftovers = tempRoot.listFiles().orEmpty()
            assertTrue("Staging directory should be cleaned up", leftovers.isEmpty())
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
            iterations = 1_000
        )
    }

    @Test
    fun exportBackup_withTinkStreamingAead_roundTripsCleanly() {
        val tempRoot = Files.createTempDirectory("pvault_tink_test").toFile()
        try {
            com.google.crypto.tink.streamingaead.StreamingAeadConfig.register()
            val handle = com.google.crypto.tink.KeysetHandle.generateNew(
                com.google.crypto.tink.KeyTemplates.get("AES256_GCM_HKDF_4KB")
            )
            val streamingAead = handle.getPrimitive(
                com.google.crypto.tink.RegistryConfiguration.get(),
                com.google.crypto.tink.StreamingAead::class.java
            )
            val cipher = io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher(streamingAead)
            val blobsDir = File(tempRoot, "blobs").apply { mkdirs() }
            val payload = ByteArray(150_000) { (it % 251).toByte() }
            val blobName = "video_test.enc"
            cipher.encryptBytes(payload, File(blobsDir, blobName), blobName)

            val item = io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity(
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
                iterations = 1_000
            )

            val restoreDir = File(tempRoot, "restored").apply { mkdirs() }
            val parsed = EncryptedBackupManager.importToStaging(
                passphrase = "StrongPassword123!",
                inputStream = ByteArrayInputStream(out.toByteArray()),
                cacheParentDir = tempRoot
            ) { name, stream, dest ->
                cipher.encryptStream(stream, dest, name)
            }
            EncryptedBackupManager.commitStagedBlobs(parsed, restoreDir)
            val decrypted = cipher.decryptToMemory(File(restoreDir, blobName), blobName)
            assertArrayEquals(payload, decrypted)
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
