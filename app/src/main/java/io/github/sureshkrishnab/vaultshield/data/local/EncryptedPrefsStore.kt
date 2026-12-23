package io.github.sureshkrishnab.vaultshield.data.local

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.dataStoreFile
import com.google.crypto.tink.Aead
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

@Serializable
enum class LockType {
    PIN,
    PATTERN
}

@Serializable
enum class RelockPolicy(val label: String, val graceMillis: Long) {
    IMMEDIATE("Immediate", 0L),
    SCREEN_OFF("On Screen Off", -1L),
    ONE_MINUTE("After 1 min", 60_000L),
    FIVE_MINUTES("After 5 min", 300_000L)
}

@Serializable
enum class DisguiseAlias(
    val aliasClassSuffix: String,
    val displayName: String,
    val subtitle: String
) {
    DEFAULT(".LauncherDefault", "VaultShield", "Original shield icon"),
    CALCULATOR(".LauncherCalculator", "Calculator", "Classic calculator icon"),
    NOTES(".LauncherNotes", "Notes", "Minimalist notepad icon"),
    WEATHER(".LauncherWeather", "Weather", "Sun & cloud icon")
}

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

@Serializable
data class PendingIntruderLog(
    val timestampMillis: Long,
    val targetSurface: String,
    val failedAttempts: Int,
    val photoBlobName: String? = null,
    val sealedDekBase64: String? = null
)

@Serializable
data class PendingVaultItemImport(
    val folderId: Long? = null,
    val mediaType: String,
    val originalName: String,
    val mimeType: String,
    val blobFileName: String,
    val thumbFileName: String? = null,
    val sizeBytes: Long = 0L,
    val durationMillis: Long = 0L,
    val addedAtMillis: Long = System.currentTimeMillis(),
    val sealedFileDekBase64: String? = null,
    val sealedThumbDekBase64: String? = null
)

/**
 * Redundant shadow backup of wrapped vault key envelopes (`vault_keys_shadow.pb`)
 * so a damaged `vault_prefs.pb` never silently destroys access to the vault (S5).
 */
@Serializable
data class ShadowKeysData(
    val vaultPinSaltBase64: String = "",
    val vaultPinIterations: Int = 600_000,
    val recoveryKeySaltBase64: String = "",
    val recoveryKeyIterations: Int = 600_000,
    val realVaultEnvelopeBase64: String = "",
    val decoyVaultEnvelopeBase64: String = "",
    val recoveryVaultEnvelopeBase64: String = "",
    val hybridPublicKeysetJson: String = "",
    val savedAtMillis: Long = 0L
)

/**
 * Tink Aead-encrypted settings (`vault_prefs.pb`).
 *
 * Security model (S1/U1):
 *  - NO separate vault PIN hash is stored. A successful two-factor unwrap of
 *    `realVaultEnvelopeBase64` / `decoyVaultEnvelopeBase64` (using the single shared
 *    `vaultPinSaltBase64` + Android Keystore `vaultWrapAead`) IS the PIN check.
 *  - `recoveryVaultEnvelopeBase64` wraps a second copy of the REAL vault keys under
 *    the offline Recovery Key.
 *  - `hybridPublicKeysetJson` allows locked-state `MediaImportWorker` to seal per-file
 *    keys without holding the vault's private/PIN keys.
 */
@Serializable
data class VaultPrefsData(
    val isSetupComplete: Boolean = false,
    val vaultPinSaltBase64: String = "",
    val vaultPinIterations: Int = 600_000,
    val recoveryKeySaltBase64: String = "",
    val recoveryKeyIterations: Int = 600_000,
    val realVaultEnvelopeBase64: String = "",
    val decoyVaultEnvelopeBase64: String = "",
    val recoveryVaultEnvelopeBase64: String = "",
    val hybridPublicKeysetJson: String = "",
    val lockType: LockType = LockType.PIN,
    val patternHash: String = "",
    val patternSalt: String = "",
    val patternIterations: Int = 600_000,
    val appLockPinHash: String = "",
    val appLockPinSalt: String = "",
    val appLockPinIterations: Int = 600_000,
    val biometricEnabled: Boolean = false,
    val biometricInvalidatedNotice: Boolean = false,
    val activeDisguiseAlias: DisguiseAlias = DisguiseAlias.DEFAULT,
    val appLockEnabled: Boolean = false,
    val relockPolicy: RelockPolicy = RelockPolicy.IMMEDIATE,
    val lockedPackagesSnapshot: Set<String> = emptySet(),
    val hiddenPackagesSnapshot: Set<String> = emptySet(),
    val temporarilyUnhiddenPackages: Map<String, Long> = emptyMap(),
    val autoRehideHiddenApps: Boolean = true,
    val callLockEnabled: Boolean = false,
    val intruderSelfieEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val lastBackupAtMillis: Long = 0L,
    val failedAttempts: Int = 0,
    val lockoutDurationMs: Long = 0L,
    val lockoutStartedElapsedMs: Long = 0L,
    val lockoutBootCount: Int = 0,
    val lastScreenOffMillis: Long = 0L,
    val pendingIntruderLogs: List<PendingIntruderLog> = emptyList(),
    val pendingImports: List<PendingVaultItemImport> = emptyList()
)

sealed interface PrefsLoadState {
    data object Loading : PrefsLoadState
    data class Ready(val data: VaultPrefsData) : PrefsLoadState
    data class Corrupted(val reason: String, val hasShadowKeys: Boolean) : PrefsLoadState
}

private class EncryptedVaultPrefsSerializer(
    private val aead: Aead
) : Serializer<VaultPrefsData> {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override val defaultValue: VaultPrefsData = VaultPrefsData()

    override suspend fun readFrom(input: InputStream): VaultPrefsData {
        return try {
            val encrypted = input.readBytes()
            if (encrypted.isEmpty()) return defaultValue
            val decrypted = aead.decrypt(encrypted, PREFS_AAD)
            json.decodeFromString(
                VaultPrefsData.serializer(),
                String(decrypted, StandardCharsets.UTF_8)
            )
        } catch (e: Exception) {
            throw CorruptionException("Unable to decrypt vault_prefs.pb", e)
        }
    }

    override suspend fun writeTo(t: VaultPrefsData, output: OutputStream) {
        val raw = json.encodeToString(VaultPrefsData.serializer(), t)
            .toByteArray(StandardCharsets.UTF_8)
        val encrypted = aead.encrypt(raw, PREFS_AAD)
        raw.fill(0)
        output.write(encrypted)
    }

    companion object {
        private val PREFS_AAD = "vaultshield_prefs_v2".toByteArray(StandardCharsets.UTF_8)
    }
}

/**
 * Tink Aead-encrypted Jetpack DataStore (`vault_prefs.pb`) with shadow key backup (`vault_keys_shadow.pb`).
 * Never silently replaces a corrupted preferences file with defaults (S5).
 */
class EncryptedPrefsStore(
    context: Context,
    private val aead: Aead
) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val shadowFile = File(appContext.filesDir, SHADOW_FILE_NAME)

    private val dataStore: DataStore<VaultPrefsData> = DataStoreFactory.create(
        serializer = EncryptedVaultPrefsSerializer(aead),
        produceFile = { appContext.dataStoreFile(FILE_NAME) }
    )

    val prefsStateFlow: Flow<PrefsLoadState> = dataStore.data
        .map<VaultPrefsData, PrefsLoadState> { PrefsLoadState.Ready(it) }
        .catch { err ->
            emit(PrefsLoadState.Corrupted(err.message ?: "Encrypted settings damaged", hasShadowKeys()))
        }

    val prefsFlow: Flow<VaultPrefsData> = dataStore.data.catch {
        // Non-destructive fallback only for background receivers reading non-destructive settings
        emit(VaultPrefsData())
    }

    suspend fun update(transform: (VaultPrefsData) -> VaultPrefsData): VaultPrefsData {
        val updated = dataStore.updateData(transform)
        if (updated.isSetupComplete && updated.realVaultEnvelopeBase64.isNotBlank()) {
            saveShadowKeys(updated)
        }
        return updated
    }

    fun hasShadowKeys(): Boolean = shadowFile.isFile && shadowFile.length() > 0L

    fun loadShadowKeys(): ShadowKeysData? {
        if (!hasShadowKeys()) return null
        return runCatching {
            val encrypted = shadowFile.readBytes()
            val decrypted = aead.decrypt(encrypted, SHADOW_AAD)
            json.decodeFromString(ShadowKeysData.serializer(), String(decrypted, StandardCharsets.UTF_8))
        }.getOrNull()
    }

    private fun saveShadowKeys(data: VaultPrefsData) {
        runCatching {
            val shadow = ShadowKeysData(
                vaultPinSaltBase64 = data.vaultPinSaltBase64,
                vaultPinIterations = data.vaultPinIterations,
                recoveryKeySaltBase64 = data.recoveryKeySaltBase64,
                recoveryKeyIterations = data.recoveryKeyIterations,
                realVaultEnvelopeBase64 = data.realVaultEnvelopeBase64,
                decoyVaultEnvelopeBase64 = data.decoyVaultEnvelopeBase64,
                recoveryVaultEnvelopeBase64 = data.recoveryVaultEnvelopeBase64,
                hybridPublicKeysetJson = data.hybridPublicKeysetJson,
                savedAtMillis = System.currentTimeMillis()
            )
            val raw = json.encodeToString(ShadowKeysData.serializer(), shadow)
                .toByteArray(StandardCharsets.UTF_8)
            val encrypted = aead.encrypt(raw, SHADOW_AAD)
            raw.fill(0)
            val tmp = File(appContext.filesDir, "$SHADOW_FILE_NAME.tmp")
            tmp.writeBytes(encrypted)
            if (!tmp.renameTo(shadowFile)) {
                tmp.copyTo(shadowFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    /**
     * Explicit user-triggered recovery from `vault_keys_shadow.pb` — preserves wrapped vault keys.
     */
    suspend fun recoverFromShadowOrThrow(): VaultPrefsData {
        val shadow = loadShadowKeys() ?: error("No intact shadow key backup found.")
        val prefsFile = appContext.dataStoreFile(FILE_NAME)
        val corruptBackup = File(prefsFile.parentFile, "$FILE_NAME.corrupt_${System.currentTimeMillis()}")
        if (prefsFile.exists()) {
            prefsFile.copyTo(corruptBackup, overwrite = true)
            prefsFile.delete()
        }
        return dataStore.updateData {
            VaultPrefsData(
                isSetupComplete = true,
                vaultPinSaltBase64 = shadow.vaultPinSaltBase64,
                vaultPinIterations = shadow.vaultPinIterations,
                recoveryKeySaltBase64 = shadow.recoveryKeySaltBase64,
                recoveryKeyIterations = shadow.recoveryKeyIterations,
                realVaultEnvelopeBase64 = shadow.realVaultEnvelopeBase64,
                decoyVaultEnvelopeBase64 = shadow.decoyVaultEnvelopeBase64,
                recoveryVaultEnvelopeBase64 = shadow.recoveryVaultEnvelopeBase64,
                hybridPublicKeysetJson = shadow.hybridPublicKeysetJson
            )
        }
    }

    /**
     * Only invoked after explicit user confirmation (`RESET`). Never called automatically (S5).
     */
    suspend fun resetCorruptedStoreForReSetup() {
        val prefsFile = appContext.dataStoreFile(FILE_NAME)
        if (prefsFile.exists()) prefsFile.delete()
        dataStore.updateData { VaultPrefsData() }
    }

    companion object {
        const val FILE_NAME = "vault_prefs.pb"
        const val SHADOW_FILE_NAME = "vault_keys_shadow.pb"
        private val SHADOW_AAD = "vaultshield_shadow_keys_v1".toByteArray(StandardCharsets.UTF_8)
    }
}
