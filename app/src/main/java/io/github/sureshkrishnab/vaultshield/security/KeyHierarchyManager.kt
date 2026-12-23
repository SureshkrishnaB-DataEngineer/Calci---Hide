package io.github.sureshkrishnab.vaultshield.security

import android.content.Context
import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.security.KeyStore

/**
 * Manages the hardware-backed Android Keystore Master KEK (StrongBox preferred, TEE fallback)
 * wrapping TWO separate Tink Aead keysets:
 *  - `prefsAead`: background-service settings & lockout metadata (`vault_prefs.pb`).
 *  - `vaultWrapAead`: outer hardware-bound layer around PIN-derived vault key envelopes
 *    (so neither Keystore alone nor PIN alone can unwrap a vault — S1).
 *
 * Per-vault media encryption uses independent 32-byte keys stored inside each vault's
 * PIN-bound envelope (S3 isolation).
 */
class KeyHierarchyManager(context: Context) {

    private val appContext = context.applicationContext

    @Volatile
    private var prefsAeadInstance: Aead? = null

    @Volatile
    private var vaultWrapAeadInstance: Aead? = null

    init {
        AeadConfig.register()
        ensureMasterKeyExists()
    }

    /** Keyset strictly for background-readable settings & encrypted queue metadata. */
    fun getAead(): Aead {
        return prefsAeadInstance ?: synchronized(this) {
            prefsAeadInstance ?: createAead(PREFS_AEAD_KEYSET_NAME).also { prefsAeadInstance = it }
        }
    }

    /** Separate outer Keystore-bound keyset wrapping PIN-derived vault key envelopes (S1). */
    fun getVaultWrapAead(): Aead {
        return vaultWrapAeadInstance ?: synchronized(this) {
            vaultWrapAeadInstance ?: createAead(VAULT_WRAP_KEYSET_NAME).also { vaultWrapAeadInstance = it }
        }
    }

    /**
     * Non-destructive helper for recovering v1.0.x SQLCipher DB passphrases encrypted directly
     * under `prefsAead` with legacy domain-separated AAD (`vault_real_db_key` / `vault_decoy_db_key`).
     */
    fun unwrapLegacyPassphrase(wrappedBase64: String, aadLabel: String): ByteArray? {
        if (wrappedBase64.isBlank()) return null
        return runCatching {
            val cipherBytes = java.util.Base64.getDecoder().decode(wrappedBase64)
            val aad = aadLabel.toByteArray(java.nio.charset.StandardCharsets.UTF_8)
            getAead().decrypt(cipherBytes, aad)
        }.getOrNull()
    }

    private fun createAead(keysetName: String): Aead {
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(appContext, keysetName, KEYSET_PREFS_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    private fun ensureMasterKeyExists() {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(MASTER_KEY_ALIAS)) return

        val keyGenerator = javax.crypto.KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val hasStrongBox = appContext.packageManager.hasSystemFeature(
            PackageManager.FEATURE_STRONGBOX_KEYSTORE
        )

        if (hasStrongBox) {
            val strongBoxSpec = KeyGenParameterSpec.Builder(
                MASTER_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .setIsStrongBoxBacked(true)
                .build()
            runCatching {
                keyGenerator.init(strongBoxSpec)
                keyGenerator.generateKey()
                return
            }
        }

        val fallbackSpec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(fallbackSpec)
        keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "vaultshield_master_kek"
        private const val MASTER_KEY_URI = "android-keystore://$MASTER_KEY_ALIAS"
        private const val KEYSET_PREFS_NAME = "vaultshield_tink_keysets"
        private const val PREFS_AEAD_KEYSET_NAME = "vaultshield_aead_keyset"
        private const val VAULT_WRAP_KEYSET_NAME = "vaultshield_vault_wrap_keyset"
    }
}
