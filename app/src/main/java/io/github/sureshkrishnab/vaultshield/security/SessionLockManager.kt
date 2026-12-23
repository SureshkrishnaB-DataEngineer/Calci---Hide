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
 * Tracks the active vault session and holds the decrypted SQLCipher passphrase strictly
 * in volatile memory while unlocked. Zeroizes (`fill(0)`) immediately on lock/background.
 */
class SessionLockManager {
    private val _vaultMode = MutableStateFlow(VaultMode.LOCKED)
    val vaultMode: StateFlow<VaultMode> = _vaultMode.asStateFlow()

    @Volatile
    private var activePassphrase: ByteArray? = null

    @Synchronized
    fun unlock(mode: VaultMode, dbPassphrase: ByteArray) {
        require(mode != VaultMode.LOCKED) { "Cannot unlock into LOCKED mode" }
        zeroizeCurrentPassphrase()
        activePassphrase = dbPassphrase.copyOf()
        _vaultMode.value = mode
    }

    @Synchronized
    fun getActivePassphraseCopy(): ByteArray? {
        return activePassphrase?.copyOf()
    }

    @Synchronized
    fun lock() {
        zeroizeCurrentPassphrase()
        _vaultMode.value = VaultMode.LOCKED
    }

    @Synchronized
    private fun zeroizeCurrentPassphrase() {
        activePassphrase?.fill(0)
        activePassphrase = null
    }

    val isUnlocked: Boolean
        get() = _vaultMode.value != VaultMode.LOCKED
}
