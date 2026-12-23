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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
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
    val photoBlobName: String? = null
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
    val addedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class VaultPrefsData(
    val isSetupComplete: Boolean = false,
    val primaryPinHash: String = "",
    val primaryPinSalt: String = "",
    val primaryPinIterations: Int = 210_000,
    val decoyPinHash: String = "",
    val decoyPinSalt: String = "",
    val decoyPinIterations: Int = 210_000,
    val recoveryKeyHash: String = "",
    val recoveryKeySalt: String = "",
    val recoveryKeyIterations: Int = 210_000,
    val wrappedRealDbKeyBase64: String = "",
    val wrappedDecoyDbKeyBase64: String = "",
    val lockType: LockType = LockType.PIN,
    val patternHash: String = "",
    val patternSalt: String = "",
    val patternIterations: Int = 210_000,
    val biometricEnabled: Boolean = false,
    val activeDisguiseAlias: DisguiseAlias = DisguiseAlias.DEFAULT,
    val appLockEnabled: Boolean = false,
    val relockPolicy: RelockPolicy = RelockPolicy.IMMEDIATE,
    val lockedPackagesSnapshot: Set<String> = emptySet(),
    val callLockEnabled: Boolean = false,
    val intruderSelfieEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val failedAttempts: Int = 0,
    val lockoutUntilMillis: Long = 0L,
    val lastScreenOffMillis: Long = 0L,
    val pendingIntruderLogs: List<PendingIntruderLog> = emptyList(),
    val pendingImports: List<PendingVaultItemImport> = emptyList()
)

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
        private val PREFS_AAD = "vaultshield_prefs_v1".toByteArray(StandardCharsets.UTF_8)
    }
}

/**
 * Tink Aead-encrypted Jetpack DataStore (`vault_prefs.pb`).
 * Replaces deprecated androidx.security:security-crypto.
 */
class EncryptedPrefsStore(
    context: Context,
    aead: Aead
) {
    private val dataStore: DataStore<VaultPrefsData> = DataStoreFactory.create(
        serializer = EncryptedVaultPrefsSerializer(aead),
        produceFile = { context.applicationContext.dataStoreFile(FILE_NAME) }
    )

    val prefsFlow: Flow<VaultPrefsData> = dataStore.data.catch { exception ->
        if (exception is IOException) {
            emit(VaultPrefsData())
        } else {
            throw exception
        }
    }

    suspend fun update(transform: (VaultPrefsData) -> VaultPrefsData): VaultPrefsData {
        return dataStore.updateData(transform)
    }

    companion object {
        const val FILE_NAME = "vault_prefs.pb"
    }
}
