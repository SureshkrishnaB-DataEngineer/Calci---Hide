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
}
