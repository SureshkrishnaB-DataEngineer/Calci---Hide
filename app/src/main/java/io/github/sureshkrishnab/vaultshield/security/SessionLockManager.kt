package io.github.sureshkrishnab.vaultshield.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VaultMode {
    LOCKED,
    REAL,
    DECOY
}

/**
 * Tracks the active vault session and holds decrypted SQLCipher DB passphrase,
 * per-vault media key, and Real-only hybrid private key strictly in RAM while unlocked.
 * Zeroizes (`fill(0)`) immediately on lock/background.
 */
class SessionLockManager {
    private val _vaultMode = MutableStateFlow(VaultMode.LOCKED)
    val vaultMode: StateFlow<VaultMode> = _vaultMode.asStateFlow()

    @Volatile
    private var activeKeys: UnlockedVaultKeys? = null

    @Synchronized
    fun unlock(mode: VaultMode, keys: UnlockedVaultKeys) {
        require(mode != VaultMode.LOCKED) { "Cannot unlock into LOCKED mode" }
        zeroizeCurrentKeys()
        activeKeys = UnlockedVaultKeys(
            dbPassphrase = keys.dbPassphrase.copyOf(),
            mediaMasterKey = keys.mediaMasterKey.copyOf(),
            hybridPrivateKeysetJson = keys.hybridPrivateKeysetJson
        )
        _vaultMode.value = mode
    }

    @Synchronized
    fun getActivePassphraseCopy(): ByteArray? = activeKeys?.dbPassphrase?.copyOf()

    @Synchronized
    fun getActiveMediaKeyCopy(): ByteArray? = activeKeys?.mediaMasterKey?.copyOf()

    @Synchronized
    fun getActiveHybridPrivateKeyset(): String? = activeKeys?.hybridPrivateKeysetJson

    @Synchronized
    fun lock() {
        zeroizeCurrentKeys()
        _vaultMode.value = VaultMode.LOCKED
    }

    @Synchronized
    private fun zeroizeCurrentKeys() {
        activeKeys?.zeroize()
        activeKeys = null
    }

    val isUnlocked: Boolean
        get() = _vaultMode.value != VaultMode.LOCKED
}
