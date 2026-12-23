package io.github.sureshkrishnab.vaultshield.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricPrompt
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Binds biometric authentication to an Android Keystore key configured with
 * `setUserAuthenticationRequired(true)` and `setInvalidatedByBiometricEnrollment(true)` (S7).
 * Adding a new fingerprint/face on a shared phone invalidates this key and forces PIN entry.
 */
object BiometricCryptoHelper {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val BIOMETRIC_KEY_ALIAS = "vaultshield_biometric_bound_key"

    sealed interface CryptoObjectResult {
        data class Ready(val cryptoObject: BiometricPrompt.CryptoObject) : CryptoObjectResult
        data object KeyInvalidated : CryptoObjectResult
        data object Unavailable : CryptoObjectResult
    }

    fun recreateBiometricKey(): Boolean {
        return runCatching {
            deleteKey()
            generateKey()
            true
        }.getOrDefault(false)
    }

    fun createCryptoObject(): CryptoObjectResult {
        return try {
            val key = getOrCreateKey() ?: return CryptoObjectResult.Unavailable
            val cipher = Cipher.getInstance(
                "${KeyProperties.KEY_ALGORITHM_AES}/${KeyProperties.BLOCK_MODE_CBC}/${KeyProperties.ENCRYPTION_PADDING_PKCS7}"
            )
            cipher.init(Cipher.ENCRYPT_MODE, key)
            CryptoObjectResult.Ready(BiometricPrompt.CryptoObject(cipher))
        } catch (_: KeyPermanentlyInvalidatedException) {
            runCatching { deleteKey() }
            CryptoObjectResult.KeyInvalidated
        } catch (_: Throwable) {
            CryptoObjectResult.Unavailable
        }
    }

    private fun getOrCreateKey(): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(BIOMETRIC_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        return runCatching { generateKey() }.getOrNull()
    }

    private fun generateKey(): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            BIOMETRIC_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_CBC)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_PKCS7)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun deleteKey() {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (ks.containsAlias(BIOMETRIC_KEY_ALIAS)) {
            ks.deleteEntry(BIOMETRIC_KEY_ALIAS)
        }
    }
}
