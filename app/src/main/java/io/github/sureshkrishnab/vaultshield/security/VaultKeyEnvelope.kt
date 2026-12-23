package io.github.sureshkrishnab.vaultshield.security

import com.google.crypto.tink.Aead
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkJsonProtoKeysetFormat
import com.google.crypto.tink.hybrid.HybridConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class VaultKeyBundle(
    val dbPassphraseBase64: String,
    val mediaMasterKeyBase64: String,
    val hybridPrivateKeysetJson: String? = null
)

data class UnlockedVaultKeys(
    val dbPassphrase: ByteArray,
    val mediaMasterKey: ByteArray,
    val hybridPrivateKeysetJson: String?
) {
    fun zeroize() {
        dbPassphrase.fill(0)
        mediaMasterKey.fill(0)
    }
}

data class HybridKeyPairJson(
    val publicKeysetJson: String,
    val privateKeysetJson: String
)

/**
 * Two-factor key wrapping (S1):
 * Vault keys (SQLCipher DB passphrase + per-vault media key + Real vault hybrid private key)
 * are wrapped FIRST with a PIN-derived (or Recovery-Key-derived) AES-256-GCM key, and SECOND
 * with the Android Keystore Tink Aead.
 *
 * Result: Neither Keystore alone (root/code-as-app) NOR the PIN alone can decrypt the vault.
 * A successful unwrap IS the PIN check — no separate vault PIN hash is stored.
 */
object VaultKeyEnvelope {
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val KEY_BYTES = 32
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    init {
        runCatching { HybridConfig.register() }
    }

    fun generateRandomKey(bytes: Int = KEY_BYTES): ByteArray {
        return ByteArray(bytes).also { SecureRandom().nextBytes(it) }
    }

    fun generateHybridKeyPair(): HybridKeyPairJson {
        HybridConfig.register()
        val privateHandle = KeysetHandle.generateNew(
            KeyTemplates.get("ECIES_P256_HKDF_HMAC_SHA256_AES128_GCM")
        )
        val publicHandle = privateHandle.publicKeysetHandle
        val privJson = TinkJsonProtoKeysetFormat.serializeKeyset(
            privateHandle,
            InsecureSecretKeyAccess.get()
        )
        val pubJson = TinkJsonProtoKeysetFormat.serializeKeysetWithoutSecret(publicHandle)
        return HybridKeyPairJson(publicKeysetJson = pubJson, privateKeysetJson = privJson)
    }

    fun publicKeysetFromPrivate(privateKeysetJson: String): String {
        HybridConfig.register()
        val privateHandle = TinkJsonProtoKeysetFormat.parseKeyset(
            privateKeysetJson,
            InsecureSecretKeyAccess.get()
        )
        return TinkJsonProtoKeysetFormat.serializeKeysetWithoutSecret(privateHandle.publicKeysetHandle)
    }

    fun sealWithPublicKey(publicKeysetJson: String, plaintext: ByteArray, contextInfo: ByteArray): String {
        HybridConfig.register()
        val pubHandle = TinkJsonProtoKeysetFormat.parseKeysetWithoutSecret(publicKeysetJson)
        val hybridEncrypt = pubHandle.getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java)
        val sealed = hybridEncrypt.encrypt(plaintext, contextInfo)
        return Base64.getEncoder().encodeToString(sealed)
    }

    fun openWithPrivateKey(privateKeysetJson: String, sealedBase64: String, contextInfo: ByteArray): ByteArray {
        HybridConfig.register()
        val privHandle = TinkJsonProtoKeysetFormat.parseKeyset(
            privateKeysetJson,
            InsecureSecretKeyAccess.get()
        )
        val hybridDecrypt = privHandle.getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java)
        return hybridDecrypt.decrypt(Base64.getDecoder().decode(sealedBase64), contextInfo)
    }

    /**
     * Wraps a vault's key bundle using the PIN-derived key (inner AES-GCM) and optional Keystore Aead (outer).
     */
    fun wrapBundle(
        bundle: VaultKeyBundle,
        pinDerivedKey: ByteArray,
        aadLabel: String,
        keystoreAead: Aead?
    ): String {
        val aad = aadLabel.toByteArray(StandardCharsets.UTF_8)
        val plain = json.encodeToString(VaultKeyBundle.serializer(), bundle)
            .toByteArray(StandardCharsets.UTF_8)
        val innerCiphertext = try {
            aesGcmEncrypt(plain, pinDerivedKey, aad)
        } finally {
            plain.fill(0)
        }
        val finalBytes = keystoreAead?.encrypt(innerCiphertext, aad) ?: innerCiphertext
        return Base64.getEncoder().encodeToString(finalBytes)
    }

    /**
     * Attempts to unwrap a vault's key bundle. Returns null on wrong PIN/key or tampered ciphertext.
     */
    fun unwrapBundle(
        envelopeBase64: String,
        pinDerivedKey: ByteArray,
        aadLabel: String,
        keystoreAead: Aead?
    ): UnlockedVaultKeys? {
        if (envelopeBase64.isBlank()) return null
        val aad = aadLabel.toByteArray(StandardCharsets.UTF_8)
        return try {
            val outer = Base64.getDecoder().decode(envelopeBase64)
            val inner = keystoreAead?.decrypt(outer, aad) ?: outer
            val plain = aesGcmDecrypt(inner, pinDerivedKey, aad)
            val bundle = try {
                json.decodeFromString(VaultKeyBundle.serializer(), String(plain, StandardCharsets.UTF_8))
            } finally {
                plain.fill(0)
            }
            UnlockedVaultKeys(
                dbPassphrase = Base64.getDecoder().decode(bundle.dbPassphraseBase64),
                mediaMasterKey = Base64.getDecoder().decode(bundle.mediaMasterKeyBase64),
                hybridPrivateKeysetJson = bundle.hybridPrivateKeysetJson
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun aesGcmEncrypt(plaintext: ByteArray, key: ByteArray, aad: ByteArray): ByteArray {
        val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            updateAAD(aad)
        }
        val ct = cipher.doFinal(plaintext)
        return ByteArray(GCM_IV_BYTES + ct.size).apply {
            System.arraycopy(iv, 0, this, 0, GCM_IV_BYTES)
            System.arraycopy(ct, 0, this, GCM_IV_BYTES, ct.size)
        }
    }

    private fun aesGcmDecrypt(ivAndCiphertext: ByteArray, key: ByteArray, aad: ByteArray): ByteArray {
        require(ivAndCiphertext.size > GCM_IV_BYTES + 16) { "Ciphertext too short" }
        val iv = ivAndCiphertext.copyOfRange(0, GCM_IV_BYTES)
        val ct = ivAndCiphertext.copyOfRange(GCM_IV_BYTES, ivAndCiphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            updateAAD(aad)
        }
        return cipher.doFinal(ct)
    }
}
