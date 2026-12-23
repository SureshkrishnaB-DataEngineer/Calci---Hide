package io.github.sureshkrishnab.vaultshield.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import java.security.KeyStore
import java.security.SecureRandom

/**
 * Manages the hardware-backed Android Keystore Master KEK (TEE/StrongBox when available)
 * wrapping Google Tink Aead (for DataStore/passphrases) and StreamingAead
 * (AES256_GCM_HKDF_4KB for vault media blobs).
 */
class KeyHierarchyManager(context: Context) {

    private val appContext = context.applicationContext

    @Volatile
    private var aeadInstance: Aead? = null

    @Volatile
    private var streamingAeadInstance: StreamingAead? = null

    init {
        AeadConfig.register()
        StreamingAeadConfig.register()
        ensureMasterKeyExists()
    }

    fun getAead(): Aead {
        return aeadInstance ?: synchronized(this) {
            aeadInstance ?: createAead().also { aeadInstance = it }
        }
    }

    fun getStreamingAead(): StreamingAead {
        return streamingAeadInstance ?: synchronized(this) {
            streamingAeadInstance ?: createStreamingAead().also { streamingAeadInstance = it }
        }
    }

    fun generateDatabasePassphrase(): ByteArray {
        val key = ByteArray(DB_PASSPHRASE_BYTES)
        SecureRandom().nextBytes(key)
        return key
    }

    fun wrapPassphrase(rawPassphrase: ByteArray, associatedData: ByteArray): ByteArray {
        return getAead().encrypt(rawPassphrase, associatedData)
    }

    fun unwrapPassphrase(wrapped: ByteArray, associatedData: ByteArray): ByteArray {
        return getAead().decrypt(wrapped, associatedData)
    }

    private fun createAead(): Aead {
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(appContext, AEAD_KEYSET_NAME, KEYSET_PREFS_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    private fun createStreamingAead(): StreamingAead {
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(appContext, STREAMING_KEYSET_NAME, KEYSET_PREFS_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM_HKDF_4KB"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), StreamingAead::class.java)
    }

    private fun ensureMasterKeyExists() {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(MASTER_KEY_ALIAS)) return

        val keyGenerator = javax.crypto.KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val hasStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)

        if (hasStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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
        private const val AEAD_KEYSET_NAME = "vaultshield_aead_keyset"
        private const val STREAMING_KEYSET_NAME = "vaultshield_streaming_keyset"
        private const val DB_PASSPHRASE_BYTES = 32
    }
}
