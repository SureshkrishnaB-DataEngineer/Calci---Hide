package io.github.sureshkrishnab.vaultshield.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class VaultKeyEnvelopeTest {

    @Test
    fun wrapAndUnwrap_requiresExactPinKeyAndAad() {
        val dbKey = VaultKeyEnvelope.generateRandomKey()
        val mediaKey = VaultKeyEnvelope.generateRandomKey()
        val bundle = VaultKeyBundle(
            dbPassphraseBase64 = Base64.getEncoder().encodeToString(dbKey),
            mediaMasterKeyBase64 = Base64.getEncoder().encodeToString(mediaKey),
            hybridPrivateKeysetJson = null
        )
        val salt = PinHasher.generateSalt()
        val correctPinKey = PinHasher.deriveKeyFromString("258091", salt, iterations = 1_000)
        val wrongPinKey = PinHasher.deriveKeyFromString("999999", salt, iterations = 1_000)

        val envelope = VaultKeyEnvelope.wrapBundle(
            bundle = bundle,
            pinDerivedKey = correctPinKey,
            aadLabel = "vault_real_bundle_v2",
            keystoreAead = null
        )

        val ok = VaultKeyEnvelope.unwrapBundle(envelope, correctPinKey, "vault_real_bundle_v2", null)
        assertNotNull(ok)
        assertArrayEquals(dbKey, ok!!.dbPassphrase)
        assertArrayEquals(mediaKey, ok.mediaMasterKey)

        // Wrong PIN fails
        assertNull(VaultKeyEnvelope.unwrapBundle(envelope, wrongPinKey, "vault_real_bundle_v2", null))
        // Cross-vault AAD swap fails (S3 isolation)
        assertNull(VaultKeyEnvelope.unwrapBundle(envelope, correctPinKey, "vault_decoy_bundle_v2", null))
    }

    @Test
    fun hybridPublicKeySealAndPrivateOpen_roundTripsPerFileDek() {
        val pair = VaultKeyEnvelope.generateHybridKeyPair()
        val fileDek = VaultKeyEnvelope.generateRandomKey()
        val aad = "item-abc-123.enc".toByteArray(StandardCharsets.UTF_8)

        val sealed = VaultKeyEnvelope.sealWithPublicKey(pair.publicKeysetJson, fileDek, aad)
        val opened = VaultKeyEnvelope.openWithPrivateKey(pair.privateKeysetJson, sealed, aad)
        assertArrayEquals(fileDek, opened)

        // Wrong contextInfo must fail
        val failed = runCatching {
            VaultKeyEnvelope.openWithPrivateKey(
                pair.privateKeysetJson,
                sealed,
                "different-file.enc".toByteArray(StandardCharsets.UTF_8)
            )
        }.isFailure
        assert(failed)
    }

    @Test
    fun vaultStreamCipher_fromRawKey_isolatesKeys() {
        val k1 = VaultKeyEnvelope.generateRandomKey()
        val k2 = VaultKeyEnvelope.generateRandomKey()
        val c1 = VaultStreamCipher.fromRawKey(k1)
        val c2 = VaultStreamCipher.fromRawKey(k2)
        val tmp = java.io.File.createTempFile("vault_iso", ".enc")
        try {
            val data = "super-secret-real-vault-bytes".toByteArray(StandardCharsets.UTF_8)
            c1.encryptBytes(data, tmp, "blob.enc")
            assertArrayEquals(data, c1.decryptToMemory(tmp, "blob.enc"))

            val decoyReadFailed = runCatching { c2.decryptToMemory(tmp, "blob.enc") }.isFailure
            assert(decoyReadFailed)
        } finally {
            tmp.delete()
        }
    }
}
