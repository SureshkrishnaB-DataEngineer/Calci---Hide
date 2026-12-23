package io.github.sureshkrishnab.vaultshield.data.local

import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import io.github.sureshkrishnab.vaultshield.security.VaultKeyEnvelope
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException

class PrefsMigrationAndRecoveryTest {

    private fun newTestAead(): Aead {
        AeadConfig.register()
        val handle = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
        return handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    @Test
    fun decryptPrefsBytes_fallsBackToV1AadAndPreservesLegacyDbKeys() {
        val aead = newTestAead()
        val legacyJson = """
            {
              "isSetupComplete": true,
              "primaryPinHash": "hash123",
              "primaryPinSalt": "salt123",
              "primaryPinIterations": 210000,
              "wrappedRealDbKeyBase64": "cmVhbGtleQ==",
              "wrappedDecoyDbKeyBase64": "ZGVjb3lrZXk="
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val encryptedV1 = aead.encrypt(legacyJson, PrefsCryptoCodec.PREFS_AAD_V1)
        val decoded = PrefsCryptoCodec.decryptPrefsBytes(encryptedV1, aead)

        assertTrue(decoded.hasLegacyV1Vault())
        assertEquals("hash123", decoded.primaryPinHash)
        assertEquals("salt123", decoded.primaryPinSalt)
        assertEquals(210_000, decoded.primaryPinIterations)
        assertEquals("cmVhbGtleQ==", decoded.wrappedRealDbKeyBase64)
        assertEquals("ZGVjb3lrZXk=", decoded.wrappedDecoyDbKeyBase64)
    }

    @Test
    fun decryptPrefsBytes_roundTripsV2Format() {
        val aead = newTestAead()
        val v2 = VaultPrefsData(
            isSetupComplete = true,
            vaultPinSaltBase64 = "c2FsdA==",
            realVaultEnvelopeBase64 = "ZW52ZWxvcGU="
        )
        val encrypted = PrefsCryptoCodec.encryptPrefsBytes(v2, aead)
        val decoded = PrefsCryptoCodec.decryptPrefsBytes(encrypted, aead)

        assertFalse(decoded.hasLegacyV1Vault())
        assertEquals("ZW52ZWxvcGU=", decoded.realVaultEnvelopeBase64)
    }

    @Test(expected = GeneralSecurityException::class)
    fun decryptPrefsBytes_rejectsTamperedOrWrongKeyPayload() {
        val aead1 = newTestAead()
        val aead2 = newTestAead()
        val encrypted = PrefsCryptoCodec.encryptPrefsBytes(VaultPrefsData(isSetupComplete = true), aead1)
        PrefsCryptoCodec.decryptPrefsBytes(encrypted, aead2)
    }

    @Test
    fun publicKeysetFromPrivate_matchesPrivateKeyForHybridSealAndOpen() {
        val pair = VaultKeyEnvelope.generateHybridKeyPair()
        val derivedPub = VaultKeyEnvelope.publicKeysetFromPrivate(pair.privateKeysetJson)
        val secretDek = ByteArray(32) { (it + 11).toByte() }
        val context = "blob-test.enc".toByteArray(StandardCharsets.UTF_8)

        val sealed = VaultKeyEnvelope.sealWithPublicKey(derivedPub, secretDek, context)
        val opened = VaultKeyEnvelope.openWithPrivateKey(pair.privateKeysetJson, sealed, context)
        assertArrayEquals(secretDek, opened)
    }
}
