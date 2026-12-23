package io.github.sureshkrishnab.vaultshield

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.room.withTransaction
import io.github.sureshkrishnab.vaultshield.applock.AppLockMonitorService
import io.github.sureshkrishnab.vaultshield.data.backup.EncryptedBackupManager
import io.github.sureshkrishnab.vaultshield.data.local.HiddenAppEntity
import io.github.sureshkrishnab.vaultshield.data.local.IntruderLogEntity
import io.github.sureshkrishnab.vaultshield.data.local.LockType
import io.github.sureshkrishnab.vaultshield.data.local.LockedAppEntity
import io.github.sureshkrishnab.vaultshield.data.local.PendingIntruderLog
import io.github.sureshkrishnab.vaultshield.data.local.PrefsLoadState
import io.github.sureshkrishnab.vaultshield.data.local.SecretNoteEntity
import io.github.sureshkrishnab.vaultshield.data.local.ThemeMode
import io.github.sureshkrishnab.vaultshield.data.local.VaultDatabase
import io.github.sureshkrishnab.vaultshield.data.local.VaultFolderEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultPrefsData
import io.github.sureshkrishnab.vaultshield.disguise.AppIconSwitcher
import io.github.sureshkrishnab.vaultshield.permissions.VaultPermissionChecker
import io.github.sureshkrishnab.vaultshield.security.BiometricCryptoHelper
import io.github.sureshkrishnab.vaultshield.security.LockoutClock
import io.github.sureshkrishnab.vaultshield.security.PinHasher
import io.github.sureshkrishnab.vaultshield.security.UnlockedVaultKeys
import io.github.sureshkrishnab.vaultshield.security.VaultKeyBundle
import io.github.sureshkrishnab.vaultshield.security.VaultKeyEnvelope
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher
import io.github.sureshkrishnab.vaultshield.ui.apphide.HideAppsScreen
import io.github.sureshkrishnab.vaultshield.ui.applock.AppLockScreen
import io.github.sureshkrishnab.vaultshield.ui.calculator.CalculatorGateScreen
import io.github.sureshkrishnab.vaultshield.ui.calllock.CallLockScreen
import io.github.sureshkrishnab.vaultshield.ui.settings.CorruptedPrefsRecoveryScreen
import io.github.sureshkrishnab.vaultshield.ui.settings.DatabaseErrorRecoveryScreen
import io.github.sureshkrishnab.vaultshield.ui.settings.PermissionAction
import io.github.sureshkrishnab.vaultshield.ui.settings.SettingsScreen
import io.github.sureshkrishnab.vaultshield.ui.theme.VaultShieldTheme
import io.github.sureshkrishnab.vaultshield.ui.vault.VaultScreen
import io.github.sureshkrishnab.vaultshield.vault.MediaImportWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    private var permissionRefreshTick by mutableIntStateOf(0)
    private var suppressNextAutoLock: Boolean = false
    private val importScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val unlockInFlight = AtomicBoolean(false)
    private var pendingRetryKeysRef: Pair<VaultMode, UnlockedVaultKeys>? = null
    private var pendingCandidatePinRef: CharArray? = null

    private val phoneStateLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionRefreshTick++ }

    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionRefreshTick++ }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionRefreshTick++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Strict screenshot and Recents thumbnail blocking on calculator & vault screens
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        val app = application as VaultShieldApplication
        app.appHideManager.registerListeners()

        setContent {
            val prefsState by app.prefsStore.prefsStateFlow.collectAsState(initial = PrefsLoadState.Loading)
            val vaultMode by app.sessionLockManager.vaultMode.collectAsState()
            val shizukuStatus by app.appHideManager.status.collectAsState()
            val scope = rememberCoroutineScope()

            var activeSession by remember { mutableStateOf<ActiveVaultSession?>(null) }
            var selectedTab by remember { mutableIntStateOf(0) }
            var statusHint by remember { mutableStateOf<String?>(null) }
            var backupStatusMessage by remember { mutableStateOf<String?>(null) }
            var hideAppsStatusMessage by remember { mutableStateOf<String?>(null) }
            var rotatedRecoveryKey by remember { mutableStateOf<String?>(null) }
            var showLeftoverOriginalsWarning by remember { mutableStateOf(false) }
            var recoveryError by remember { mutableStateOf<String?>(null) }
            var dbErrorState by remember { mutableStateOf<VaultSessionOpenResult.Failure?>(null) }
            var dbRecoveryStatus by remember { mutableStateOf<String?>(null) }
            var hasRecoverableLegacyBackup by remember { mutableStateOf(false) }
            var nowElapsedMs by remember { mutableLongStateOf(LockoutClock.currentElapsedMs()) }

            val permissionsState = remember(permissionRefreshTick) {
                VaultPermissionChecker.check(this@MainActivity)
            }

            fun markExternalLaunch() {
                suppressNextAutoLock = true
                app.externalPickerGraceActive = true
            }

            // S5: Handle Loading / Corrupted states safely without overwriting prefs
            when (val state = prefsState) {
                PrefsLoadState.Loading -> {
                    VaultShieldTheme(themeMode = ThemeMode.SYSTEM) {
                        Surface(modifier = Modifier.fillMaxSize()) {}
                    }
                }

                is PrefsLoadState.Corrupted -> {
                    VaultShieldTheme(themeMode = ThemeMode.SYSTEM) {
                        CorruptedPrefsRecoveryScreen(
                            reason = state.reason,
                            hasShadowKeys = state.hasShadowKeys,
                            recoveryError = recoveryError,
                            onRecoverFromShadow = {
                                scope.launch(Dispatchers.IO) {
                                    val res = runCatching { app.prefsStore.recoverFromShadowOrThrow() }
                                    withContext(Dispatchers.Main) {
                                        if (res.isSuccess) {
                                            recoveryError = null
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Shadow keys restored. Enter your PIN to unlock.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        } else {
                                            recoveryError = res.exceptionOrNull()?.message
                                                ?: "Failed to restore shadow keys."
                                        }
                                    }
                                }
                            },
                            onConfirmReset = {
                                scope.launch(Dispatchers.IO) {
                                    app.prefsStore.resetCorruptedStoreForReSetup()
                                    withContext(Dispatchers.Main) {
                                        recoveryError = null
                                        Toast.makeText(
                                            this@MainActivity,
                                            "Settings reset. Create a new vault PIN.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        )
                    }
                }

                is PrefsLoadState.Ready -> {
                    val prefs = state.data
                    val bootCount = remember { LockoutClock.currentBootCount(this@MainActivity) }

                    LaunchedEffect(prefs.lockoutDurationMs, prefs.lockoutStartedElapsedMs, prefs.lockoutBootCount) {
                        while (LockoutClock.remainingMillis(
                                prefs.lockoutDurationMs,
                                prefs.lockoutStartedElapsedMs,
                                prefs.lockoutBootCount,
                                LockoutClock.currentElapsedMs(),
                                bootCount
                            ) > 0L
                        ) {
                            nowElapsedMs = LockoutClock.currentElapsedMs()
                            delay(500L)
                        }
                        nowElapsedMs = LockoutClock.currentElapsedMs()
                    }

                    // Keep UI in lockstep if ProcessLifecycleOwner auto-locked the vault
                    LaunchedEffect(vaultMode) {
                        if (vaultMode == VaultMode.LOCKED) {
                            activeSession = null
                        }
                    }

                    VaultShieldTheme(themeMode = prefs.themeMode) {
                        val session = activeSession
                        val currentDbError = dbErrorState
                        if (currentDbError != null) {
                            val errMode = currentDbError.mode
                            val vaultLabel = if (errMode == VaultMode.REAL) "Real Vault" else "Decoy Vault"
                            DatabaseErrorRecoveryScreen(
                                vaultLabel = vaultLabel,
                                diagnostics = currentDbError.failure.diagnostics,
                                statusMessage = dbRecoveryStatus,
                                hasRecoverableLegacyBackup = hasRecoverableLegacyBackup,
                                onRetry = {
                                    val pending = pendingRetryKeysRef ?: return@DatabaseErrorRecoveryScreen
                                    scope.launch(Dispatchers.IO) {
                                        when (val openRes = app.openVault(pending.first, pending.second)) {
                                            is VaultSessionOpenResult.Success -> {
                                                if (pending.first == VaultMode.REAL) {
                                                    flushPendingRealQueues(app, openRes.session, pending.second.hybridPrivateKeysetJson)
                                                    app.cleanupOrphanBlobs(openRes.session)
                                                }
                                                clearPendingRetryKeys()
                                                withContext(Dispatchers.Main) {
                                                    dbErrorState = null
                                                    dbRecoveryStatus = null
                                                    hasRecoverableLegacyBackup = false
                                                    activeSession = openRes.session
                                                    selectedTab = 0
                                                }
                                            }
                                            is VaultSessionOpenResult.Failure -> {
                                                withContext(Dispatchers.Main) {
                                                    dbErrorState = openRes
                                                    dbRecoveryStatus = "Retry failed: ${openRes.failure.diagnostics.failureReason.displayTitle}."
                                                }
                                            }
                                        }
                                    }
                                },
                                onCreateSafetyBackup = {
                                    scope.launch(Dispatchers.IO) {
                                        val backupDir = app.backupDatabaseForRecovery(errMode)
                                        withContext(Dispatchers.Main) {
                                            dbRecoveryStatus = if (backupDir != null) {
                                                "Verified safety backup saved in recovery_backups/${backupDir.name}."
                                            } else {
                                                "No existing database files found to back up."
                                            }
                                        }
                                    }
                                },
                                onAttemptLegacyKeyRecovery = {
                                    val pending = pendingRetryKeysRef ?: return@DatabaseErrorRecoveryScreen
                                    scope.launch(Dispatchers.IO) {
                                        val aadLabel = if (errMode == VaultMode.REAL) LEGACY_REAL_KEY_AAD else LEGACY_DECOY_KEY_AAD
                                        var recoveredSession: ActiveVaultSession? = null
                                        var recoveredDbKey: ByteArray? = null
                                        for (backupFile in app.prefsStore.findRecoverablePrefsBackups()) {
                                            val oldPrefs = app.prefsStore.tryRecoverPrefsFromFile(backupFile) ?: continue
                                            val wrapped = if (errMode == VaultMode.REAL) {
                                                oldPrefs.wrappedRealDbKeyBase64
                                            } else {
                                                oldPrefs.wrappedDecoyDbKeyBase64
                                            }
                                            val legacyKey = app.keyHierarchyManager.unwrapLegacyPassphrase(wrapped, aadLabel)
                                                ?: continue
                                            val candidateKeys = UnlockedVaultKeys(
                                                dbPassphrase = legacyKey,
                                                mediaMasterKey = pending.second.mediaMasterKey.copyOf(),
                                                hybridPrivateKeysetJson = pending.second.hybridPrivateKeysetJson
                                            )
                                            when (val openRes = app.openVault(errMode, candidateKeys)) {
                                                is VaultSessionOpenResult.Success -> {
                                                    recoveredSession = openRes.session
                                                    recoveredDbKey = legacyKey
                                                    break
                                                }
                                                is VaultSessionOpenResult.Failure -> {
                                                    candidateKeys.zeroize()
                                                }
                                            }
                                        }
                                        if (recoveredSession != null && recoveredDbKey != null) {
                                            val finalKey = recoveredDbKey
                                            val mediaCopy = pending.second.mediaMasterKey.copyOf()
                                            val hybridPriv = pending.second.hybridPrivateKeysetJson
                                            val pinChars = pendingCandidatePinRef?.copyOf()
                                            try {
                                                // Re-wrap the verified legacy DB key into the current v1.1.0 envelope
                                                // so future unlocks & restarts open the recovered database seamlessly.
                                                val encoder = Base64.getEncoder()
                                                val saltBytes = runCatching {
                                                    Base64.getDecoder().decode(prefs.vaultPinSaltBase64)
                                                }.getOrNull()
                                                if (pinChars != null && saltBytes != null && prefs.realVaultEnvelopeBase64.isNotBlank()) {
                                                    val vaultWrapAead = app.keyHierarchyManager.getVaultWrapAead()
                                                    val newPinDerived = PinHasher.deriveKey(
                                                        pinChars,
                                                        saltBytes,
                                                        prefs.vaultPinIterations.coerceAtLeast(1)
                                                    )
                                                    try {
                                                        val migratedBundle = VaultKeyBundle(
                                                            dbPassphraseBase64 = encoder.encodeToString(finalKey),
                                                            mediaMasterKeyBase64 = encoder.encodeToString(mediaCopy),
                                                            hybridPrivateKeysetJson = hybridPriv
                                                        )
                                                        val aad = if (errMode == VaultMode.REAL) REAL_BUNDLE_AAD else DECOY_BUNDLE_AAD
                                                        val newEnvelope = VaultKeyEnvelope.wrapBundle(
                                                            bundle = migratedBundle,
                                                            pinDerivedKey = newPinDerived,
                                                            aadLabel = aad,
                                                            keystoreAead = vaultWrapAead
                                                        )
                                                        app.prefsStore.update { curr ->
                                                            if (errMode == VaultMode.REAL) {
                                                                curr.copy(
                                                                    realVaultEnvelopeBase64 = newEnvelope,
                                                                    failedAttempts = 0,
                                                                    lockoutDurationMs = 0L,
                                                                    lockoutStartedElapsedMs = 0L,
                                                                    lockoutBootCount = 0
                                                                )
                                                            } else {
                                                                curr.copy(decoyVaultEnvelopeBase64 = newEnvelope)
                                                            }
                                                        }
                                                    } finally {
                                                        newPinDerived.fill(0)
                                                    }
                                                }
                                            } finally {
                                                pinChars?.fill('\u0000')
                                                finalKey.fill(0)
                                                mediaCopy.fill(0)
                                            }
                                            clearPendingRetryKeys()
                                            withContext(Dispatchers.Main) {
                                                dbErrorState = null
                                                dbRecoveryStatus = null
                                                hasRecoverableLegacyBackup = false
                                                activeSession = recoveredSession
                                                selectedTab = 0
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    "Legacy database key recovered & migrated! Export a .pvault backup.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        } else {
                                            withContext(Dispatchers.Main) {
                                                dbRecoveryStatus = "No preserved prefs backup contained a matching key for ${currentDbError.failure.diagnostics.dbName}."
                                                hasRecoverableLegacyBackup = false
                                            }
                                        }
                                    }
                                },
                                onBackToCalculator = {
                                    clearPendingRetryKeys()
                                    dbErrorState = null
                                    dbRecoveryStatus = null
                                    hasRecoverableLegacyBackup = false
                                },
                                onConfirmBackupAndReset = {
                                    val pending = pendingRetryKeysRef ?: return@DatabaseErrorRecoveryScreen
                                    scope.launch(Dispatchers.IO) {
                                        val archivedDir = app.archiveAndResetDatabase(errMode)
                                        when (val openRes = app.openVault(pending.first, pending.second)) {
                                            is VaultSessionOpenResult.Success -> {
                                                clearPendingRetryKeys()
                                                withContext(Dispatchers.Main) {
                                                    dbErrorState = null
                                                    dbRecoveryStatus = null
                                                    hasRecoverableLegacyBackup = false
                                                    activeSession = openRes.session
                                                    selectedTab = 0
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        if (archivedDir != null) {
                                                            "Old DB backed up to recovery_backups/${archivedDir.name}. Fresh DB opened."
                                                        } else {
                                                            "Fresh encrypted database initialized."
                                                        },
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                            is VaultSessionOpenResult.Failure -> {
                                                withContext(Dispatchers.Main) {
                                                    dbErrorState = openRes
                                                    dbRecoveryStatus = "Failed to initialize fresh database: ${openRes.failure.diagnostics.errorMessage}"
                                                }
                                            }
                                        }
                                    }
                                }
                            )
                        } else if (vaultMode == VaultMode.LOCKED || session == null) {
                            val lockoutMs = LockoutClock.remainingMillis(
                                prefs.lockoutDurationMs,
                                prefs.lockoutStartedElapsedMs,
                                prefs.lockoutBootCount,
                                nowElapsedMs,
                                bootCount
                            )
                            val lockoutSec = (lockoutMs / 1000L).coerceAtLeast(0L)

                            CalculatorGateScreen(
                                isSetupComplete = prefs.isSetupComplete,
                                lockoutRemainingSeconds = lockoutSec,
                                statusHint = statusHint,
                                rotatedRecoveryKey = rotatedRecoveryKey,
                                onDismissRotatedRecoveryKey = { rotatedRecoveryKey = null },
                                onCompleteInitialSetup = { masterPin, decoyPin, recoveryKey ->
                                    scope.launch(Dispatchers.IO) {
                                        val vaultWrapAead = app.keyHierarchyManager.getVaultWrapAead()
                                        val sharedSalt = PinHasher.generateSalt()
                                        val recoverySalt = PinHasher.generateSalt()
                                        val encoder = Base64.getEncoder()

                                        val realDbKey = VaultKeyEnvelope.generateRandomKey()
                                        val realMediaKey = VaultKeyEnvelope.generateRandomKey()
                                        val hybridPair = VaultKeyEnvelope.generateHybridKeyPair()
                                        val realBundle = VaultKeyBundle(
                                            dbPassphraseBase64 = encoder.encodeToString(realDbKey),
                                            mediaMasterKeyBase64 = encoder.encodeToString(realMediaKey),
                                            hybridPrivateKeysetJson = hybridPair.privateKeysetJson
                                        )
                                        realDbKey.fill(0)
                                        realMediaKey.fill(0)

                                        val pinDerived = PinHasher.deriveKeyFromString(
                                            masterPin,
                                            sharedSalt,
                                            PinHasher.ITERATIONS
                                        )
                                        val realEnvelope = try {
                                            VaultKeyEnvelope.wrapBundle(
                                                bundle = realBundle,
                                                pinDerivedKey = pinDerived,
                                                aadLabel = REAL_BUNDLE_AAD,
                                                keystoreAead = vaultWrapAead
                                            )
                                        } finally {
                                            pinDerived.fill(0)
                                        }

                                        val recoveryDerived = PinHasher.deriveKeyFromString(
                                            PinHasher.normalizeRecoveryKey(recoveryKey),
                                            recoverySalt,
                                            PinHasher.ITERATIONS
                                        )
                                        val recoveryEnvelope = try {
                                            VaultKeyEnvelope.wrapBundle(
                                                bundle = realBundle,
                                                pinDerivedKey = recoveryDerived,
                                                aadLabel = RECOVERY_BUNDLE_AAD,
                                                keystoreAead = vaultWrapAead
                                            )
                                        } finally {
                                            recoveryDerived.fill(0)
                                        }

                                        val decoyEnvelope = if (!decoyPin.isNullOrBlank()) {
                                            val decoyDbKey = VaultKeyEnvelope.generateRandomKey()
                                            val decoyMediaKey = VaultKeyEnvelope.generateRandomKey()
                                            val decoyBundle = VaultKeyBundle(
                                                dbPassphraseBase64 = encoder.encodeToString(decoyDbKey),
                                                mediaMasterKeyBase64 = encoder.encodeToString(decoyMediaKey),
                                                hybridPrivateKeysetJson = null
                                            )
                                            decoyDbKey.fill(0)
                                            decoyMediaKey.fill(0)
                                            val decoyDerived = PinHasher.deriveKeyFromString(
                                                decoyPin,
                                                sharedSalt,
                                                PinHasher.ITERATIONS
                                            )
                                            try {
                                                VaultKeyEnvelope.wrapBundle(
                                                    bundle = decoyBundle,
                                                    pinDerivedKey = decoyDerived,
                                                    aadLabel = DECOY_BUNDLE_AAD,
                                                    keystoreAead = vaultWrapAead
                                                )
                                            } finally {
                                                decoyDerived.fill(0)
                                            }
                                        } else ""

                                        app.prefsStore.update {
                                            it.copy(
                                                isSetupComplete = true,
                                                vaultPinSaltBase64 = encoder.encodeToString(sharedSalt),
                                                vaultPinIterations = PinHasher.ITERATIONS,
                                                recoveryKeySaltBase64 = encoder.encodeToString(recoverySalt),
                                                recoveryKeyIterations = PinHasher.ITERATIONS,
                                                realVaultEnvelopeBase64 = realEnvelope,
                                                decoyVaultEnvelopeBase64 = decoyEnvelope,
                                                recoveryVaultEnvelopeBase64 = recoveryEnvelope,
                                                hybridPublicKeysetJson = hybridPair.publicKeysetJson,
                                                failedAttempts = 0,
                                                lockoutDurationMs = 0L,
                                                lockoutStartedElapsedMs = 0L,
                                                lockoutBootCount = 0
                                            )
                                        }
                                    }
                                },
                                onRecoverWithKey = { rawKey, newPin ->
                                    scope.launch(Dispatchers.IO) {
                                        val vaultWrapAead = app.keyHierarchyManager.getVaultWrapAead()
                                        val encoder = Base64.getEncoder()
                                        val decoder = Base64.getDecoder()
                                        val recoverySalt = runCatching {
                                            decoder.decode(prefs.recoveryKeySaltBase64)
                                        }.getOrNull()
                                        val vaultSalt = runCatching {
                                            decoder.decode(prefs.vaultPinSaltBase64)
                                        }.getOrNull()
                                        if (recoverySalt == null || vaultSalt == null) {
                                            withContext(Dispatchers.Main) {
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    "Missing recovery metadata.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            return@launch
                                        }
                                        val normalized = PinHasher.normalizeRecoveryKey(rawKey)
                                        val recDerived = PinHasher.deriveKeyFromString(
                                            normalized,
                                            recoverySalt,
                                            prefs.recoveryKeyIterations.coerceAtLeast(1)
                                        )
                                        val recoveredKeys = try {
                                            VaultKeyEnvelope.unwrapBundle(
                                                envelopeBase64 = prefs.recoveryVaultEnvelopeBase64,
                                                pinDerivedKey = recDerived,
                                                aadLabel = RECOVERY_BUNDLE_AAD,
                                                keystoreAead = vaultWrapAead
                                            )
                                        } finally {
                                            recDerived.fill(0)
                                        }
                                        if (recoveredKeys == null) {
                                            withContext(Dispatchers.Main) {
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    "Invalid recovery key",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            return@launch
                                        }
                                        try {
                                            // Prevent colliding with an existing Decoy PIN
                                            if (prefs.decoyVaultEnvelopeBase64.isNotBlank()) {
                                                val checkKey = PinHasher.deriveKeyFromString(
                                                    newPin,
                                                    vaultSalt,
                                                    prefs.vaultPinIterations.coerceAtLeast(1)
                                                )
                                                val hitsDecoy = try {
                                                    VaultKeyEnvelope.unwrapBundle(
                                                        prefs.decoyVaultEnvelopeBase64,
                                                        checkKey,
                                                        DECOY_BUNDLE_AAD,
                                                        vaultWrapAead
                                                    ) != null
                                                } finally {
                                                    checkKey.fill(0)
                                                }
                                                if (hitsDecoy) {
                                                    withContext(Dispatchers.Main) {
                                                        Toast.makeText(
                                                            this@MainActivity,
                                                            "Choose a PIN different from your Decoy PIN.",
                                                            Toast.LENGTH_LONG
                                                        ).show()
                                                    }
                                                    return@launch
                                                }
                                            }

                                            val bundle = VaultKeyBundle(
                                                dbPassphraseBase64 = encoder.encodeToString(recoveredKeys.dbPassphrase),
                                                mediaMasterKeyBase64 = encoder.encodeToString(recoveredKeys.mediaMasterKey),
                                                hybridPrivateKeysetJson = recoveredKeys.hybridPrivateKeysetJson
                                            )
                                            val newPinDerived = PinHasher.deriveKeyFromString(
                                                newPin,
                                                vaultSalt,
                                                prefs.vaultPinIterations.coerceAtLeast(1)
                                            )
                                            val newRealEnv = try {
                                                VaultKeyEnvelope.wrapBundle(
                                                    bundle = bundle,
                                                    pinDerivedKey = newPinDerived,
                                                    aadLabel = REAL_BUNDLE_AAD,
                                                    keystoreAead = vaultWrapAead
                                                )
                                            } finally {
                                                newPinDerived.fill(0)
                                            }
                                            // F2: Rotate Recovery Key immediately after use
                                            val freshRecoveryKey = PinHasher.generateRecoveryKey()
                                            val freshRecoverySalt = PinHasher.generateSalt()
                                            val freshRecDerived = PinHasher.deriveKeyFromString(
                                                PinHasher.normalizeRecoveryKey(freshRecoveryKey),
                                                freshRecoverySalt,
                                                PinHasher.ITERATIONS
                                            )
                                            val newRecoveryEnv = try {
                                                VaultKeyEnvelope.wrapBundle(
                                                    bundle = bundle,
                                                    pinDerivedKey = freshRecDerived,
                                                    aadLabel = RECOVERY_BUNDLE_AAD,
                                                    keystoreAead = vaultWrapAead
                                                )
                                            } finally {
                                                freshRecDerived.fill(0)
                                            }

                                            app.prefsStore.update {
                                                it.copy(
                                                    realVaultEnvelopeBase64 = newRealEnv,
                                                    recoveryVaultEnvelopeBase64 = newRecoveryEnv,
                                                    recoveryKeySaltBase64 = encoder.encodeToString(freshRecoverySalt),
                                                    recoveryKeyIterations = PinHasher.ITERATIONS,
                                                    failedAttempts = 0,
                                                    lockoutDurationMs = 0L,
                                                    lockoutStartedElapsedMs = 0L,
                                                    lockoutBootCount = 0
                                                )
                                            }
                                            withContext(Dispatchers.Main) {
                                                rotatedRecoveryKey = freshRecoveryKey
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    "Master PIN reset. Save your new Recovery Key.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        } finally {
                                            recoveredKeys.zeroize()
                                        }
                                    }
                                },
                                onEqualsCandidatePin = { candidate ->
                                    val currLockout = LockoutClock.remainingMillis(
                                        prefs.lockoutDurationMs,
                                        prefs.lockoutStartedElapsedMs,
                                        prefs.lockoutBootCount,
                                        LockoutClock.currentElapsedMs(),
                                        LockoutClock.currentBootCount(this@MainActivity)
                                    )
                                    if (currLockout > 0L) return@CalculatorGateScreen
                                    if (!unlockInFlight.compareAndSet(false, true)) return@CalculatorGateScreen

                                    scope.launch(Dispatchers.Default) {
                                        try {
                                            var unlockedMode: VaultMode? = null
                                            var unlockedKeys: UnlockedVaultKeys? = null
                                            var isLegacyV1Unlock = false

                                            if (prefs.hasLegacyV1Vault()) {
                                                // Seamless non-destructive unlock & upgrade for v1.0.x vaults
                                                val realMatch = PinHasher.verifySecret(
                                                    candidate,
                                                    PinHasher.PinHashRecord(
                                                        prefs.primaryPinHash,
                                                        prefs.primaryPinSalt,
                                                        prefs.primaryPinIterations
                                                    )
                                                )
                                                val decoyMatch = !realMatch &&
                                                    prefs.decoyPinHash.isNotBlank() &&
                                                    prefs.wrappedDecoyDbKeyBase64.isNotBlank() &&
                                                    PinHasher.verifySecret(
                                                        candidate,
                                                        PinHasher.PinHashRecord(
                                                            prefs.decoyPinHash,
                                                            prefs.decoyPinSalt,
                                                            prefs.decoyPinIterations
                                                        )
                                                    )
                                                if (realMatch || decoyMatch) {
                                                    val mode = if (realMatch) VaultMode.REAL else VaultMode.DECOY
                                                    val wrapped = if (realMatch) prefs.wrappedRealDbKeyBase64 else prefs.wrappedDecoyDbKeyBase64
                                                    val aad = if (realMatch) LEGACY_REAL_KEY_AAD else LEGACY_DECOY_KEY_AAD
                                                    val dbKey = app.keyHierarchyManager.unwrapLegacyPassphrase(wrapped, aad)
                                                    if (dbKey != null) {
                                                        val mediaKey = VaultKeyEnvelope.generateRandomKey()
                                                        val hybridPriv = if (mode == VaultMode.REAL) {
                                                            VaultKeyEnvelope.generateHybridKeyPair()
                                                        } else null
                                                        unlockedMode = mode
                                                        unlockedKeys = UnlockedVaultKeys(
                                                            dbPassphrase = dbKey,
                                                            mediaMasterKey = mediaKey,
                                                            hybridPrivateKeysetJson = hybridPriv?.privateKeysetJson
                                                        )
                                                        isLegacyV1Unlock = true
                                                    }
                                                }
                                            } else {
                                                val saltBytes = runCatching {
                                                    Base64.getDecoder().decode(prefs.vaultPinSaltBase64)
                                                }.getOrNull() ?: return@launch
                                                val vaultWrapAead = app.keyHierarchyManager.getVaultWrapAead()
                                                // U1: Derive candidate key ONCE using the single shared salt
                                                val pinKey = PinHasher.deriveKeyFromString(
                                                    candidate,
                                                    saltBytes,
                                                    prefs.vaultPinIterations.coerceAtLeast(1)
                                                )
                                                try {
                                                    val realKeys = VaultKeyEnvelope.unwrapBundle(
                                                        envelopeBase64 = prefs.realVaultEnvelopeBase64,
                                                        pinDerivedKey = pinKey,
                                                        aadLabel = REAL_BUNDLE_AAD,
                                                        keystoreAead = vaultWrapAead
                                                    )
                                                    if (realKeys != null) {
                                                        unlockedMode = VaultMode.REAL
                                                        unlockedKeys = realKeys
                                                    } else if (prefs.decoyVaultEnvelopeBase64.isNotBlank()) {
                                                        val decoyKeys = VaultKeyEnvelope.unwrapBundle(
                                                            envelopeBase64 = prefs.decoyVaultEnvelopeBase64,
                                                            pinDerivedKey = pinKey,
                                                            aadLabel = DECOY_BUNDLE_AAD,
                                                            keystoreAead = vaultWrapAead
                                                        )
                                                        if (decoyKeys != null) {
                                                            unlockedMode = VaultMode.DECOY
                                                            unlockedKeys = decoyKeys
                                                        }
                                                    }
                                                } finally {
                                                    pinKey.fill(0)
                                                }
                                            }

                                            if (unlockedMode != null && unlockedKeys != null) {
                                                withContext(Dispatchers.IO) {
                                                    when (val openRes = app.openVault(unlockedMode, unlockedKeys)) {
                                                        is VaultSessionOpenResult.Success -> {
                                                            val opened = openRes.session
                                                            var migratedRecoveryKey: String? = null
                                                            if (isLegacyV1Unlock && unlockedMode == VaultMode.REAL) {
                                                                app.prefsStore.backupCurrentPrefsFile("v1_backup")
                                                                migratedRecoveryKey = migrateLegacyV1RealVaultPrefs(app, candidate, unlockedKeys)
                                                            }
                                                            if (unlockedMode == VaultMode.REAL) {
                                                                flushPendingRealQueues(app, opened, unlockedKeys.hybridPrivateKeysetJson)
                                                                app.cleanupOrphanBlobs(opened)
                                                                val latestPrefs = app.prefsStore.prefsFlow.first()
                                                                for (h in opened.database.hiddenAppDao().getAll()) {
                                                                    val shouldBeHidden = h.packageName !in latestPrefs.temporarilyUnhiddenPackages
                                                                    if (h.isHidden != shouldBeHidden) {
                                                                        opened.database.hiddenAppDao().setHiddenState(h.packageName, shouldBeHidden)
                                                                    }
                                                                }
                                                            }
                                                            app.prefsStore.update {
                                                                it.copy(
                                                                    failedAttempts = 0,
                                                                    lockoutDurationMs = 0L,
                                                                    lockoutStartedElapsedMs = 0L,
                                                                    lockoutBootCount = 0,
                                                                    pendingIntruderLogs = if (unlockedMode == VaultMode.REAL) emptyList() else it.pendingIntruderLogs,
                                                                    pendingImports = if (unlockedMode == VaultMode.REAL) emptyList() else it.pendingImports
                                                                )
                                                            }
                                                            unlockedKeys.zeroize()
                                                            withContext(Dispatchers.Main) {
                                                                dbErrorState = null
                                                                dbRecoveryStatus = null
                                                                hasRecoverableLegacyBackup = false
                                                                if (migratedRecoveryKey != null) {
                                                                    rotatedRecoveryKey = migratedRecoveryKey
                                                                    Toast.makeText(
                                                                        this@MainActivity,
                                                                        "Migrated v1.0 vault safely! Save your new Recovery Key when you lock.",
                                                                        Toast.LENGTH_LONG
                                                                    ).show()
                                                                }
                                                                activeSession = opened
                                                                selectedTab = 0
                                                                statusHint = null
                                                            }
                                                        }
                                                        is VaultSessionOpenResult.Failure -> {
                                                            clearPendingRetryKeys()
                                                            pendingRetryKeysRef = unlockedMode to unlockedKeys
                                                            pendingCandidatePinRef = candidate.toCharArray()
                                                            val hasBackup = app.prefsStore.findRecoverablePrefsBackups().any { file ->
                                                                val p = app.prefsStore.tryRecoverPrefsFromFile(file) ?: return@any false
                                                                val wrapped = if (unlockedMode == VaultMode.REAL) p.wrappedRealDbKeyBase64 else p.wrappedDecoyDbKeyBase64
                                                                wrapped.isNotBlank()
                                                            }
                                                            withContext(Dispatchers.Main) {
                                                                hasRecoverableLegacyBackup = hasBackup
                                                                dbRecoveryStatus = null
                                                                dbErrorState = openRes
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                withContext(Dispatchers.IO) {
                                                    val nextFails = prefs.failedAttempts + 1
                                                    val penaltyMs = PinHasher.calculateLockoutDurationMillis(nextFails)
                                                    val lockoutState = LockoutClock.createLockout(
                                                        durationMs = penaltyMs,
                                                        bootCount = LockoutClock.currentBootCount(this@MainActivity)
                                                    )
                                                    app.prefsStore.update {
                                                        it.copy(
                                                            failedAttempts = nextFails,
                                                            lockoutDurationMs = lockoutState.lockoutRemainingDurationMs,
                                                            lockoutStartedElapsedMs = lockoutState.lockoutStartedElapsedMs,
                                                            lockoutBootCount = lockoutState.lockoutBootCount
                                                        )
                                                    }
                                                    if (prefs.intruderSelfieEnabled &&
                                                        PinHasher.shouldCaptureIntruderSelfie(nextFails) &&
                                                        prefs.hybridPublicKeysetJson.isNotBlank()
                                                    ) {
                                                        withContext(Dispatchers.Main) {
                                                            app.intruderCameraCapture.captureEncryptedSelfie(
                                                                lifecycleOwner = this@MainActivity,
                                                                targetBlobsDir = app.intruderBlobsDir,
                                                                streamCipher = null,
                                                                hybridPublicKeysetJson = prefs.hybridPublicKeysetJson
                                                            ) { blob, sealedDek ->
                                                                val nowTs = System.currentTimeMillis()
                                                                importScope.launch {
                                                                    app.prefsStore.update { curr ->
                                                                        curr.copy(
                                                                            pendingIntruderLogs = curr.pendingIntruderLogs +
                                                                                PendingIntruderLog(
                                                                                    timestampMillis = nowTs,
                                                                                    targetSurface = "CalculatorGate",
                                                                                    failedAttempts = nextFails,
                                                                                    photoBlobName = blob,
                                                                                    sealedDekBase64 = sealedDek
                                                                                )
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        } finally {
                                            unlockInFlight.set(false)
                                        }
                                    }
                                }
                            )
                        } else {
                            val db = session.database
                            val isDecoy = vaultMode == VaultMode.DECOY
                            val activeItems by remember(db) { db.vaultItemDao().observeActiveItems() }
                                .collectAsState(initial = emptyList())
                            val trashedItems by remember(db) { db.vaultItemDao().observeTrashedItems() }
                                .collectAsState(initial = emptyList())
                            val notes by remember(db) { db.secretNoteDao().observeAll() }
                                .collectAsState(initial = emptyList())
                            val folders by remember(db) { db.vaultFolderDao().observeAll() }
                                .collectAsState(initial = emptyList())
                            val lockedPkgList by remember(db) { db.lockedAppDao().observeLockedPackageNames() }
                                .collectAsState(initial = emptyList())
                            val intruderLogs by remember(db) { db.intruderLogDao().observeAll() }
                                .collectAsState(initial = emptyList())
                            val hiddenApps by remember(db) { db.hiddenAppDao().observeAll() }
                                .collectAsState(initial = emptyList())

                            // S3: Keep Decoy strictly on Vault (0) or Settings (4) — zero App Hide / Lock hints
                            val effectiveTab = if (isDecoy && selectedTab in 1..3) 0 else selectedTab

                            Scaffold(
                                bottomBar = {
                                    NavigationBar {
                                        NavigationBarItem(
                                            selected = effectiveTab == 0,
                                            onClick = { selectedTab = 0 },
                                            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                                            label = { Text("Vault") }
                                        )
                                        if (!isDecoy) {
                                            NavigationBarItem(
                                                selected = effectiveTab == 1,
                                                onClick = { selectedTab = 1 },
                                                icon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                                                label = { Text("Hide") }
                                            )
                                            NavigationBarItem(
                                                selected = effectiveTab == 2,
                                                onClick = { selectedTab = 2 },
                                                icon = { Icon(Icons.Default.Lock, contentDescription = null) },
                                                label = { Text("Lock") }
                                            )
                                            NavigationBarItem(
                                                selected = effectiveTab == 3,
                                                onClick = { selectedTab = 3 },
                                                icon = { Icon(Icons.Default.Call, contentDescription = null) },
                                                label = { Text("Calls") }
                                            )
                                        }
                                        NavigationBarItem(
                                            selected = effectiveTab == 4,
                                            onClick = { selectedTab = 4 },
                                            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                            label = { Text("Settings") }
                                        )
                                    }
                                }
                            ) { padding ->
                                Box(modifier = Modifier.padding(padding)) {
                                    when (effectiveTab) {
                                        0 -> VaultScreen(
                                            vaultMode = vaultMode,
                                            activeItems = activeItems,
                                            trashedItems = trashedItems,
                                            notes = notes,
                                            folders = folders,
                                            imageLoader = session.imageLoader,
                                            blobsDir = session.blobsDir,
                                            streamCipher = session.streamCipher,
                                            showLeftoverOriginalsWarning = showLeftoverOriginalsWarning,
                                            onDismissLeftoverOriginalsWarning = { showLeftoverOriginalsWarning = false },
                                            onImportUris = { uris, folderId, onDeleteIntent ->
                                                if (onDeleteIntent == null) {
                                                    MediaImportWorker.enqueue(this@MainActivity, uris, folderId)
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        "Encrypting ${uris.size} file(s) in background…",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                } else {
                                                    importScope.launch {
                                                        val importedDeletableUris = mutableListOf<android.net.Uri>()
                                                        var importedCount = 0
                                                        var leftoverCount = 0
                                                        for (uri in uris) {
                                                            runCatching {
                                                                val out = session.mediaImportManager.importUri(
                                                                    uri,
                                                                    db.vaultItemDao(),
                                                                    folderId
                                                                )
                                                                importedCount++
                                                                if (out.canRequestDelete) {
                                                                    importedDeletableUris += out.sourceUri
                                                                } else {
                                                                    leftoverCount++
                                                                }
                                                            }
                                                        }
                                                        withContext(Dispatchers.Main) {
                                                            if (importedDeletableUris.isNotEmpty()) {
                                                                session.mediaImportManager
                                                                    .createDeleteRequestIntent(importedDeletableUris)
                                                                    ?.let(onDeleteIntent)
                                                            } else if (leftoverCount > 0) {
                                                                // U4: Warn user to delete leftover originals manually
                                                                showLeftoverOriginalsWarning = true
                                                            }
                                                            Toast.makeText(
                                                                this@MainActivity,
                                                                "Encrypted $importedCount item(s)",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    }
                                                }
                                            },
                                            onBeforeExternalLaunch = { markExternalLaunch() },
                                            onMoveToTrash = { item ->
                                                scope.launch(Dispatchers.IO) {
                                                    db.vaultItemDao().setTrashedAt(item.id, System.currentTimeMillis())
                                                }
                                            },
                                            onTrashItems = { ids ->
                                                scope.launch(Dispatchers.IO) {
                                                    db.vaultItemDao().trashItems(ids, System.currentTimeMillis())
                                                }
                                            },
                                            onMoveItemsToFolder = { ids, folderId ->
                                                scope.launch(Dispatchers.IO) {
                                                    db.vaultItemDao().moveItemsToFolder(ids, folderId)
                                                }
                                            },
                                            onRestoreFromTrash = { item ->
                                                scope.launch(Dispatchers.IO) {
                                                    db.vaultItemDao().setTrashedAt(item.id, null)
                                                }
                                            },
                                            onDeletePermanently = { item ->
                                                scope.launch(Dispatchers.IO) {
                                                    File(session.blobsDir, item.blobFileName).delete()
                                                    item.thumbFileName?.let { File(session.blobsDir, it).delete() }
                                                    db.vaultItemDao().deleteById(item.id)
                                                }
                                            },
                                            onUnhideItem = { item ->
                                                scope.launch {
                                                    val res = runCatching {
                                                        session.mediaExportManager.unhideToMediaStore(item, db.vaultItemDao())
                                                    }.getOrNull()
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        if (res != null) "Unhidden to device storage" else "Failed to unhide",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            },
                                            onSaveNote = { id, title, body ->
                                                scope.launch(Dispatchers.IO) {
                                                    db.secretNoteDao().upsert(
                                                        SecretNoteEntity(
                                                            id = id,
                                                            title = title,
                                                            body = body,
                                                            updatedAtMillis = System.currentTimeMillis()
                                                        )
                                                    )
                                                }
                                            },
                                            onDeleteNote = { note ->
                                                scope.launch(Dispatchers.IO) { db.secretNoteDao().delete(note) }
                                            },
                                            onCreateFolder = { name ->
                                                scope.launch(Dispatchers.IO) {
                                                    db.vaultFolderDao().insert(VaultFolderEntity(name = name))
                                                }
                                            },
                                            onDeleteFolder = { folder ->
                                                scope.launch(Dispatchers.IO) { db.vaultFolderDao().delete(folder) }
                                            }
                                        )

                                        1 -> {
                                            LaunchedEffect(shizukuStatus) {
                                                if (shizukuStatus == io.github.sureshkrishnab.vaultshield.apphide.ShizukuStatus.READY &&
                                                    !prefs.shizukuSetupCompletedOnce
                                                ) {
                                                    app.prefsStore.update { it.copy(shizukuSetupCompletedOnce = true) }
                                                }
                                            }
                                            HideAppsScreen(
                                                shizukuStatus = shizukuStatus,
                                                hiddenApps = hiddenApps,
                                                autoRehideEnabled = prefs.autoRehideHiddenApps,
                                                statusMessage = hideAppsStatusMessage,
                                                wasPreviouslyReady = prefs.shizukuSetupCompletedOnce,
                                                defaultLauncherPackage = remember { app.appHideManager.getDefaultLauncherPackage() },
                                                onRefreshShizuku = {
                                                    app.appHideManager.refreshStatus()
                                                    hideAppsStatusMessage = null
                                                },
                                                onInstallShizuku = {
                                                    markExternalLaunch()
                                                    if (!app.appHideManager.openInstallShizuku()) {
                                                        hideAppsStatusMessage = "Could not open Play Store or browser."
                                                    }
                                                },
                                                onOpenDeveloperOptions = {
                                                    markExternalLaunch()
                                                    if (!app.appHideManager.openDeveloperOptions()) {
                                                        hideAppsStatusMessage = "Tap About Phone → Build Number 7× to unlock Developer Options."
                                                    }
                                                },
                                                onOpenAboutPhone = {
                                                    markExternalLaunch()
                                                    app.appHideManager.openAboutPhone()
                                                },
                                                onOpenSecuritySettings = {
                                                    markExternalLaunch()
                                                    app.appHideManager.openSecuritySettings()
                                                },
                                                onRequestShizukuPermission = {
                                                    val requested = app.appHideManager.requestPermission()
                                                    if (!requested) {
                                                        hideAppsStatusMessage = "Start Shizuku first, then tap Allow Hide Apps."
                                                    }
                                                },
                                                onOpenShizuku = {
                                                    markExternalLaunch()
                                                    if (!app.appHideManager.openShizukuApp()) {
                                                        hideAppsStatusMessage = "Could not open Shizuku app."
                                                    }
                                                },
                                            onToggleAutoRehide = { enabled ->
                                                scope.launch {
                                                    app.prefsStore.update { it.copy(autoRehideHiddenApps = enabled) }
                                                    if (enabled && prefs.temporarilyUnhiddenPackages.isNotEmpty() &&
                                                        VaultPermissionChecker.check(this@MainActivity).hasUsageAccess
                                                    ) {
                                                        AppLockMonitorService.start(this@MainActivity)
                                                    }
                                                }
                                            },
                                            onHideApp = { pkg, label ->
                                                scope.launch(Dispatchers.IO) {
                                                    val res = app.appHideManager.setAppHidden(pkg, true)
                                                    if (res.isSuccess) {
                                                        db.hiddenAppDao().upsert(
                                                            HiddenAppEntity(
                                                                packageName = pkg,
                                                                displayLabel = label,
                                                                isHidden = true
                                                            )
                                                        )
                                                        val updated = db.hiddenAppDao().getHiddenPackageNames().toSet()
                                                        app.prefsStore.update { curr ->
                                                            curr.copy(
                                                                hiddenPackagesSnapshot = updated,
                                                                temporarilyUnhiddenPackages = curr.temporarilyUnhiddenPackages - pkg
                                                            )
                                                        }
                                                    }
                                                    withContext(Dispatchers.Main) {
                                                        hideAppsStatusMessage = res.fold(
                                                            onSuccess = { "$label is now hidden from your launcher." },
                                                            onFailure = { "Could not hide $label: ${it.message}" }
                                                        )
                                                    }
                                                }
                                            },
                                            onUnhideApp = { pkg ->
                                                scope.launch(Dispatchers.IO) {
                                                    val res = app.appHideManager.setAppHidden(pkg, false)
                                                    if (res.isSuccess) {
                                                        db.hiddenAppDao().deleteByPackage(pkg)
                                                        val updated = db.hiddenAppDao().getHiddenPackageNames().toSet()
                                                        app.prefsStore.update { curr ->
                                                            curr.copy(
                                                                hiddenPackagesSnapshot = updated,
                                                                temporarilyUnhiddenPackages = curr.temporarilyUnhiddenPackages - pkg
                                                            )
                                                        }
                                                    }
                                                    withContext(Dispatchers.Main) {
                                                        hideAppsStatusMessage = res.fold(
                                                            onSuccess = { "App restored to your home screen." },
                                                            onFailure = { "Could not unhide app: ${it.message}" }
                                                        )
                                                    }
                                                }
                                            },
                                            onOpenHiddenApp = { pkg ->
                                                scope.launch(Dispatchers.IO) {
                                                    val res = app.appHideManager.setAppHidden(pkg, false)
                                                    if (res.isSuccess) {
                                                        val now = System.currentTimeMillis()
                                                        db.hiddenAppDao().setHiddenState(pkg, false)
                                                        db.hiddenAppDao().updateLastOpened(pkg, now)
                                                        app.prefsStore.update { curr ->
                                                            curr.copy(
                                                                temporarilyUnhiddenPackages = curr.temporarilyUnhiddenPackages + (pkg to now)
                                                            )
                                                        }
                                                        val latest = app.prefsStore.prefsFlow.first()
                                                        if (latest.autoRehideHiddenApps &&
                                                            VaultPermissionChecker.check(this@MainActivity).hasUsageAccess
                                                        ) {
                                                            withContext(Dispatchers.Main) {
                                                                AppLockMonitorService.start(this@MainActivity)
                                                            }
                                                        }
                                                        val launched = app.appHideManager.launchApp(pkg)
                                                        if (!launched) {
                                                            app.rehidePackages(listOf(pkg))
                                                            withContext(Dispatchers.Main) {
                                                                hideAppsStatusMessage = "Could not launch app; it was re-hidden."
                                                            }
                                                        }
                                                    } else {
                                                        withContext(Dispatchers.Main) {
                                                            hideAppsStatusMessage = "Could not open app: ${res.exceptionOrNull()?.message}"
                                                        }
                                                    }
                                                }
                                            },
                                            onRehideAllNow = {
                                                scope.launch(Dispatchers.IO) {
                                                    val toHide = hiddenApps.filter { !it.isHidden }.map { it.packageName }
                                                    val count = app.rehidePackages(toHide)
                                                    withContext(Dispatchers.Main) {
                                                        hideAppsStatusMessage = "Re-hidden $count app(s)."
                                                    }
                                                }
                                            },
                                            onUnhideAllNow = {
                                                scope.launch(Dispatchers.IO) {
                                                    var restored = 0
                                                    for (h in hiddenApps) {
                                                        if (app.appHideManager.setAppHidden(h.packageName, false).isSuccess) {
                                                            db.hiddenAppDao().deleteByPackage(h.packageName)
                                                            restored++
                                                        }
                                                    }
                                                    val remaining = db.hiddenAppDao().getHiddenPackageNames().toSet()
                                                    val remainingOpen = hiddenApps
                                                        .filter { it.packageName in remaining && !it.isHidden }
                                                        .map { it.packageName }
                                                        .toSet()
                                                    app.prefsStore.update { curr ->
                                                        curr.copy(
                                                            hiddenPackagesSnapshot = remaining,
                                                            temporarilyUnhiddenPackages = curr.temporarilyUnhiddenPackages.filterKeys { it in remainingOpen }
                                                        )
                                                    }
                                                    withContext(Dispatchers.Main) {
                                                        hideAppsStatusMessage = "Restored $restored app(s) to your home screen."
                                                    }
                                                }
                                            }
                                            )
                                        }

                                        2 -> AppLockScreen(
                                            appLockEnabled = prefs.appLockEnabled,
                                            relockPolicy = prefs.relockPolicy,
                                            lockedPackages = lockedPkgList.toSet(),
                                            permissionsState = permissionsState,
                                            onToggleAppLockEnabled = { enabled ->
                                                scope.launch {
                                                    app.prefsStore.update {
                                                        it.copy(
                                                            appLockEnabled = enabled,
                                                            lockedPackagesSnapshot = lockedPkgList.toSet()
                                                        )
                                                    }
                                                    if (enabled && lockedPkgList.isNotEmpty() && VaultPermissionChecker.check(this@MainActivity).isAppLockReady) {
                                                        AppLockMonitorService.start(this@MainActivity)
                                                    } else {
                                                        AppLockMonitorService.stop(this@MainActivity)
                                                    }
                                                }
                                            },
                                            onSelectRelockPolicy = { policy ->
                                                scope.launch { app.prefsStore.update { it.copy(relockPolicy = policy) } }
                                            },
                                            onTogglePackageLocked = { pkg, locked ->
                                                scope.launch(Dispatchers.IO) {
                                                    if (locked) {
                                                        db.lockedAppDao().upsert(LockedAppEntity(pkg, isLocked = true))
                                                    } else {
                                                        db.lockedAppDao().deleteByPackage(pkg)
                                                    }
                                                    val updated = db.lockedAppDao().getLockedPackageNames().toSet()
                                                    app.prefsStore.update { it.copy(lockedPackagesSnapshot = updated) }
                                                    if (prefs.appLockEnabled && updated.isNotEmpty() && VaultPermissionChecker.check(this@MainActivity).isAppLockReady) {
                                                        withContext(Dispatchers.Main) { AppLockMonitorService.start(this@MainActivity) }
                                                    } else if (updated.isEmpty()) {
                                                        withContext(Dispatchers.Main) { AppLockMonitorService.stop(this@MainActivity) }
                                                    }
                                                }
                                            },
                                            onOpenPermissions = { selectedTab = 4 }
                                        )

                                        3 -> CallLockScreen(
                                            callLockEnabled = prefs.callLockEnabled,
                                            permissionsState = permissionsState,
                                            onToggleCallLock = { enabled ->
                                                scope.launch { app.prefsStore.update { it.copy(callLockEnabled = enabled) } }
                                            },
                                            onRequestPhoneStatePermission = {
                                                markExternalLaunch()
                                                phoneStateLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                                            },
                                            onOpenOverlaySettings = {
                                                markExternalLaunch()
                                                runCatching { startActivity(VaultPermissionChecker.overlaySettingsIntent(this@MainActivity)) }
                                            }
                                        )

                                        4 -> SettingsScreen(
                                            prefs = prefs,
                                            permissionsState = permissionsState,
                                            intruderLogs = if (isDecoy) emptyList() else intruderLogs,
                                            backupStatusMessage = backupStatusMessage,
                                            vaultMode = vaultMode,
                                            imageLoader = session.imageLoader,
                                            onBeforeExternalLaunch = { markExternalLaunch() },
                                            onSelectDisguiseAlias = { alias ->
                                                scope.launch {
                                                    app.prefsStore.update { it.copy(activeDisguiseAlias = alias) }
                                                    AppIconSwitcher.applyAlias(this@MainActivity, alias)
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        "Icon switched to ${alias.displayName}",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            },
                                            onSelectThemeMode = { mode ->
                                                scope.launch { app.prefsStore.update { it.copy(themeMode = mode) } }
                                            },
                                            onToggleBiometric = { enabled ->
                                                scope.launch {
                                                    if (enabled) {
                                                        val ok = BiometricCryptoHelper.recreateBiometricKey()
                                                        app.prefsStore.update {
                                                            it.copy(
                                                                biometricEnabled = ok,
                                                                biometricInvalidatedNotice = false
                                                            )
                                                        }
                                                        Toast.makeText(
                                                            this@MainActivity,
                                                            if (ok) "Biometric unlock enabled"
                                                            else "No Class 3 biometric available on this device.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    } else {
                                                        app.prefsStore.update {
                                                            it.copy(
                                                                biometricEnabled = false,
                                                                biometricInvalidatedNotice = false
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                            onToggleIntruderSelfie = { enabled ->
                                                scope.launch {
                                                    if (enabled && !permissionsState.hasCameraPermission) {
                                                        markExternalLaunch()
                                                        cameraLauncher.launch(Manifest.permission.CAMERA)
                                                    }
                                                    app.prefsStore.update { it.copy(intruderSelfieEnabled = enabled) }
                                                }
                                            },
                                            onChangeMasterPin = { currentPin, newPin ->
                                                scope.launch(Dispatchers.IO) {
                                                    val vaultWrapAead = app.keyHierarchyManager.getVaultWrapAead()
                                                    val decoder = Base64.getDecoder()
                                                    val encoder = Base64.getEncoder()
                                                    val saltBytes = runCatching {
                                                        decoder.decode(prefs.vaultPinSaltBase64)
                                                    }.getOrNull() ?: return@launch

                                                    val currKey = PinHasher.deriveKeyFromString(
                                                        currentPin,
                                                        saltBytes,
                                                        prefs.vaultPinIterations.coerceAtLeast(1)
                                                    )
                                                    val unwrapped = try {
                                                        VaultKeyEnvelope.unwrapBundle(
                                                            prefs.realVaultEnvelopeBase64,
                                                            currKey,
                                                            REAL_BUNDLE_AAD,
                                                            vaultWrapAead
                                                        )
                                                    } finally {
                                                        currKey.fill(0)
                                                    }
                                                    if (unwrapped == null) {
                                                        withContext(Dispatchers.Main) {
                                                            Toast.makeText(
                                                                this@MainActivity,
                                                                "Current Master PIN is incorrect.",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                        return@launch
                                                    }
                                                    try {
                                                        // Guard against collision with Decoy PIN
                                                        if (prefs.decoyVaultEnvelopeBase64.isNotBlank()) {
                                                            val checkKey = PinHasher.deriveKeyFromString(
                                                                newPin,
                                                                saltBytes,
                                                                prefs.vaultPinIterations.coerceAtLeast(1)
                                                            )
                                                            val collidesDecoy = try {
                                                                VaultKeyEnvelope.unwrapBundle(
                                                                    prefs.decoyVaultEnvelopeBase64,
                                                                    checkKey,
                                                                    DECOY_BUNDLE_AAD,
                                                                    vaultWrapAead
                                                                ) != null
                                                            } finally {
                                                                checkKey.fill(0)
                                                            }
                                                            if (collidesDecoy) {
                                                                withContext(Dispatchers.Main) {
                                                                    Toast.makeText(
                                                                        this@MainActivity,
                                                                        "New PIN must differ from your Decoy PIN.",
                                                                        Toast.LENGTH_LONG
                                                                    ).show()
                                                                }
                                                                return@launch
                                                            }
                                                        }
                                                        val bundle = VaultKeyBundle(
                                                            dbPassphraseBase64 = encoder.encodeToString(unwrapped.dbPassphrase),
                                                            mediaMasterKeyBase64 = encoder.encodeToString(unwrapped.mediaMasterKey),
                                                            hybridPrivateKeysetJson = unwrapped.hybridPrivateKeysetJson
                                                        )
                                                        val newKey = PinHasher.deriveKeyFromString(
                                                            newPin,
                                                            saltBytes,
                                                            prefs.vaultPinIterations.coerceAtLeast(1)
                                                        )
                                                        val newEnvelope = try {
                                                            VaultKeyEnvelope.wrapBundle(
                                                                bundle,
                                                                newKey,
                                                                REAL_BUNDLE_AAD,
                                                                vaultWrapAead
                                                            )
                                                        } finally {
                                                            newKey.fill(0)
                                                        }
                                                        app.prefsStore.update {
                                                            it.copy(realVaultEnvelopeBase64 = newEnvelope)
                                                        }
                                                        withContext(Dispatchers.Main) {
                                                            Toast.makeText(
                                                                this@MainActivity,
                                                                "Master PIN updated securely.",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    } finally {
                                                        unwrapped.zeroize()
                                                    }
                                                }
                                            },
                                            onSetDecoyPin = { decoyPin ->
                                                scope.launch(Dispatchers.IO) {
                                                    val vaultWrapAead = app.keyHierarchyManager.getVaultWrapAead()
                                                    val decoder = Base64.getDecoder()
                                                    val encoder = Base64.getEncoder()
                                                    val saltBytes = runCatching {
                                                        decoder.decode(prefs.vaultPinSaltBase64)
                                                    }.getOrNull() ?: return@launch

                                                    val derived = PinHasher.deriveKeyFromString(
                                                        decoyPin,
                                                        saltBytes,
                                                        prefs.vaultPinIterations.coerceAtLeast(1)
                                                    )
                                                    try {
                                                        val collidesReal = VaultKeyEnvelope.unwrapBundle(
                                                            prefs.realVaultEnvelopeBase64,
                                                            derived,
                                                            REAL_BUNDLE_AAD,
                                                            vaultWrapAead
                                                        ) != null
                                                        if (collidesReal) {
                                                            withContext(Dispatchers.Main) {
                                                                Toast.makeText(
                                                                    this@MainActivity,
                                                                    "Decoy PIN must differ from Master PIN.",
                                                                    Toast.LENGTH_LONG
                                                                ).show()
                                                            }
                                                            return@launch
                                                        }
                                                        val decoyDbKey = VaultKeyEnvelope.generateRandomKey()
                                                        val decoyMediaKey = VaultKeyEnvelope.generateRandomKey()
                                                        val decoyBundle = VaultKeyBundle(
                                                            dbPassphraseBase64 = encoder.encodeToString(decoyDbKey),
                                                            mediaMasterKeyBase64 = encoder.encodeToString(decoyMediaKey),
                                                            hybridPrivateKeysetJson = null
                                                        )
                                                        decoyDbKey.fill(0)
                                                        decoyMediaKey.fill(0)

                                                        // Safely back up & archive old decoy DB (including -wal/-shm/-journal sidecars)
                                                        // so stale sidecar pages cannot trigger SQLiteNotADatabaseException (code 26).
                                                        runCatching {
                                                            app.archiveAndResetDatabase(VaultMode.DECOY)
                                                            app.decoyBlobsDir.listFiles().orEmpty().forEach { it.delete() }
                                                        }

                                                        val newDecoyEnv = VaultKeyEnvelope.wrapBundle(
                                                            decoyBundle,
                                                            derived,
                                                            DECOY_BUNDLE_AAD,
                                                            vaultWrapAead
                                                        )
                                                        app.prefsStore.update {
                                                            it.copy(decoyVaultEnvelopeBase64 = newDecoyEnv)
                                                        }
                                                        withContext(Dispatchers.Main) {
                                                            Toast.makeText(
                                                                this@MainActivity,
                                                                "Decoy PIN saved with isolated keys.",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    } finally {
                                                        derived.fill(0)
                                                    }
                                                }
                                            },
                                            onSetPattern = { seq ->
                                                scope.launch(Dispatchers.IO) {
                                                    val hash = PinHasher.hashSecret(seq)
                                                    app.prefsStore.update {
                                                        it.copy(
                                                            patternHash = hash.hashBase64,
                                                            patternSalt = hash.saltBase64,
                                                            patternIterations = hash.iterations,
                                                            lockType = LockType.PATTERN
                                                        )
                                                    }
                                                    withContext(Dispatchers.Main) {
                                                        Toast.makeText(
                                                            this@MainActivity,
                                                            "App Lock pattern saved",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            },
                                            onClearIntruderLogs = {
                                                scope.launch(Dispatchers.IO) {
                                                    val photos = db.intruderLogDao().getAllPhotoBlobNames()
                                                    photos.forEach { runCatching { File(session.blobsDir, it).delete() } }
                                                    db.intruderLogDao().clearAll()
                                                }
                                            },
                                            onExportBackup = { uri, passphrase ->
                                                scope.launch(Dispatchers.IO) {
                                                    val result = runCatching {
                                                        val allFolders = db.vaultFolderDao().getAll()
                                                        val allItems = db.vaultItemDao().getAll()
                                                        val allNotes = db.secretNoteDao().getAll()
                                                        contentResolver.openOutputStream(uri)?.use { out ->
                                                            EncryptedBackupManager.exportBackup(
                                                                passphrase = passphrase,
                                                                outputStream = out,
                                                                folders = allFolders,
                                                                items = allItems,
                                                                notes = allNotes,
                                                                blobsDir = session.blobsDir,
                                                                streamCipher = session.streamCipher
                                                            )
                                                        } ?: error("Cannot open backup destination.")
                                                        app.prefsStore.update {
                                                            it.copy(lastBackupAtMillis = System.currentTimeMillis())
                                                        }
                                                    }
                                                    withContext(Dispatchers.Main) {
                                                        backupStatusMessage = if (result.isSuccess) {
                                                            "Encrypted .pvault v2 backup exported successfully."
                                                        } else {
                                                            "Backup failed: ${result.exceptionOrNull()?.message}"
                                                        }
                                                    }
                                                }
                                            },
                                            onVerifyBackup = { uri, passphrase ->
                                                scope.launch(Dispatchers.IO) {
                                                    val result = runCatching {
                                                        contentResolver.openInputStream(uri)?.use { input ->
                                                            EncryptedBackupManager.verifyBackup(passphrase, input)
                                                        } ?: error("Cannot read backup file.")
                                                    }
                                                    withContext(Dispatchers.Main) {
                                                        backupStatusMessage = result.fold(
                                                            onSuccess = { s ->
                                                                "Backup verified (v${s.formatVersion}): ${s.itemCount} item(s), ${s.folderCount} folder(s), ${s.noteCount} note(s), ${s.blobCount} blob(s)."
                                                            },
                                                            onFailure = { err ->
                                                                "Backup verification failed: ${err.message}"
                                                            }
                                                        )
                                                    }
                                                }
                                            },
                                            onImportBackup = { uri, passphrase ->
                                                scope.launch(Dispatchers.IO) {
                                                    val result = runCatching {
                                                        val parsed = contentResolver.openInputStream(uri)?.use { input ->
                                                            EncryptedBackupManager.importToStaging(
                                                                passphrase = passphrase,
                                                                inputStream = input,
                                                                cacheParentDir = cacheDir
                                                            ) { blobName, stream, dest ->
                                                                session.streamCipher.encryptStream(stream, dest, blobName)
                                                            }
                                                        } ?: error("Cannot read backup file.")

                                                        var movedFiles: List<File> = emptyList()
                                                        var insertedCount = 0
                                                        try {
                                                            val existingBlobs = db.vaultItemDao().getAllBlobFileNames().toSet()
                                                            movedFiles = EncryptedBackupManager.promoteNonDuplicateBlobs(
                                                                parsed,
                                                                session.blobsDir,
                                                                existingBlobs
                                                            )
                                                            // S4: Atomic DB commit with blob rollback on failure
                                                            try {
                                                                db.withTransaction {
                                                                    val folderMap = mutableMapOf<Long, Long>()
                                                                    for (f in parsed.manifest.folders) {
                                                                        val newId = db.vaultFolderDao().insert(
                                                                            VaultFolderEntity(
                                                                                name = f.name,
                                                                                createdAtMillis = f.createdAtMillis
                                                                            )
                                                                        )
                                                                        folderMap[f.id] = newId
                                                                    }
                                                                    for (i in parsed.manifest.items) {
                                                                        if (i.blobFileName in existingBlobs) continue
                                                                        val rowId = db.vaultItemDao().insert(
                                                                            VaultItemEntity(
                                                                                folderId = i.folderId?.let { folderMap[it] },
                                                                                mediaType = i.mediaType,
                                                                                originalName = i.originalName,
                                                                                mimeType = i.mimeType,
                                                                                blobFileName = i.blobFileName,
                                                                                sizeBytes = i.sizeBytes,
                                                                                durationMillis = i.durationMillis,
                                                                                addedAtMillis = i.addedAtMillis,
                                                                                trashedAtMillis = i.trashedAtMillis
                                                                            )
                                                                        )
                                                                        if (rowId != -1L) insertedCount++
                                                                    }
                                                                    for (n in parsed.manifest.notes) {
                                                                        db.secretNoteDao().upsert(
                                                                            SecretNoteEntity(
                                                                                title = n.title,
                                                                                body = n.body,
                                                                                updatedAtMillis = n.updatedAtMillis
                                                                            )
                                                                        )
                                                                    }
                                                                }
                                                            } catch (txErr: Throwable) {
                                                                movedFiles.forEach { runCatching { it.delete() } }
                                                                throw txErr
                                                            }
                                                            app.cleanupOrphanBlobs(session)
                                                        } finally {
                                                            EncryptedBackupManager.cleanupStaging(parsed)
                                                        }
                                                        insertedCount
                                                    }
                                                    withContext(Dispatchers.Main) {
                                                        backupStatusMessage = if (result.isSuccess) {
                                                            "Restored ${result.getOrDefault(0)} new item(s) atomically."
                                                        } else {
                                                            "Restore failed (rolled back): ${result.exceptionOrNull()?.message}"
                                                        }
                                                    }
                                                }
                                            },
                                            onRequestPermissionsAction = { action ->
                                                markExternalLaunch()
                                                when (action) {
                                                    PermissionAction.USAGE_ACCESS -> runCatching {
                                                        startActivity(VaultPermissionChecker.usageAccessIntent())
                                                    }
                                                    PermissionAction.OVERLAY -> runCatching {
                                                        startActivity(VaultPermissionChecker.overlaySettingsIntent(this@MainActivity))
                                                    }
                                                    PermissionAction.PHONE_STATE -> phoneStateLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                                                    PermissionAction.NOTIFICATIONS -> {
                                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                        } else {
                                                            runCatching {
                                                                startActivity(VaultPermissionChecker.notificationSettingsIntent(this@MainActivity))
                                                            }
                                                        }
                                                    }
                                                    PermissionAction.BATTERY -> runCatching {
                                                        startActivity(VaultPermissionChecker.ignoreBatteryOptimizationIntent(this@MainActivity))
                                                    }
                                                }
                                            },
                                            onLockVaultNow = {
                                                if (!isDecoy && prefs.autoRehideHiddenApps && prefs.temporarilyUnhiddenPackages.isNotEmpty()) {
                                                    app.rehidePackagesAsync(prefs.temporarilyUnhiddenPackages.keys.toList())
                                                }
                                                app.lockVault()
                                                activeSession = null
                                                backupStatusMessage = null
                                                hideAppsStatusMessage = null
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Unseals hybrid-encrypted locked-state intruder selfies and background media imports (S1)
     * strictly on REAL vault unlock, re-encrypting each into the Real vault's media master key.
     */
    private suspend fun flushPendingRealQueues(
        app: VaultShieldApplication,
        session: ActiveVaultSession,
        hybridPrivateKeysetJson: String?
    ) {
        val latest = app.prefsStore.prefsFlow.first()
        for (log in latest.pendingIntruderLogs) {
            var finalBlobName = log.photoBlobName
            if (log.photoBlobName != null && log.sealedDekBase64 != null && !hybridPrivateKeysetJson.isNullOrBlank()) {
                val srcFile = File(app.intruderBlobsDir, log.photoBlobName).takeIf { it.isFile }
                    ?: File(app.realBlobsDir, log.photoBlobName).takeIf { it.isFile }
                val destFile = File(session.blobsDir, log.photoBlobName)
                if (srcFile != null) {
                    val reencrypted = reencryptHybridBlob(
                        srcFile = srcFile,
                        destFile = destFile,
                        blobName = log.photoBlobName,
                        sealedDekBase64 = log.sealedDekBase64,
                        hybridPrivateKeysetJson = hybridPrivateKeysetJson,
                        targetCipher = session.streamCipher
                    )
                    if (!reencrypted) finalBlobName = null
                } else {
                    finalBlobName = null
                }
            }
            session.database.intruderLogDao().insert(
                IntruderLogEntity(
                    timestampMillis = log.timestampMillis,
                    targetSurface = log.targetSurface,
                    failedAttempts = log.failedAttempts,
                    photoBlobName = finalBlobName
                )
            )
        }

        for (imp in latest.pendingImports) {
            val file = File(session.blobsDir, imp.blobFileName)
            var ok = file.isFile
            if (ok && imp.sealedFileDekBase64 != null && !hybridPrivateKeysetJson.isNullOrBlank()) {
                ok = reencryptHybridBlob(
                    srcFile = file,
                    destFile = file,
                    blobName = imp.blobFileName,
                    sealedDekBase64 = imp.sealedFileDekBase64,
                    hybridPrivateKeysetJson = hybridPrivateKeysetJson,
                    targetCipher = session.streamCipher
                )
            }
            if (ok) {
                session.database.vaultItemDao().insert(
                    VaultItemEntity(
                        folderId = imp.folderId,
                        mediaType = imp.mediaType,
                        originalName = imp.originalName,
                        mimeType = imp.mimeType,
                        blobFileName = imp.blobFileName,
                        thumbFileName = imp.thumbFileName,
                        sizeBytes = imp.sizeBytes,
                        durationMillis = imp.durationMillis,
                        addedAtMillis = imp.addedAtMillis
                    )
                )
            }
        }
    }

    private fun reencryptHybridBlob(
        srcFile: File,
        destFile: File,
        blobName: String,
        sealedDekBase64: String,
        hybridPrivateKeysetJson: String,
        targetCipher: VaultStreamCipher
    ): Boolean {
        val fileKey = runCatching {
            VaultKeyEnvelope.openWithPrivateKey(
                hybridPrivateKeysetJson,
                sealedDekBase64,
                blobName.toByteArray(StandardCharsets.UTF_8)
            )
        }.getOrNull() ?: return false
        val tempOut = File(destFile.parentFile, "${destFile.name}.reenc.tmp")
        return try {
            val srcCipher = VaultStreamCipher.fromRawKey(fileKey)
            srcCipher.openDecryptingStream(srcFile, blobName).use { decIn ->
                targetCipher.encryptStream(decIn, tempOut, blobName)
            }
            srcFile.delete()
            if (!tempOut.renameTo(destFile)) {
                tempOut.copyTo(destFile, overwrite = true)
                tempOut.delete()
            }
            true
        } catch (_: Throwable) {
            runCatching { tempOut.delete() }
            false
        } finally {
            fileKey.fill(0)
        }
    }

    private fun clearPendingRetryKeys() {
        pendingRetryKeysRef?.second?.zeroize()
        pendingRetryKeysRef = null
        pendingCandidatePinRef?.fill('\u0000')
        pendingCandidatePinRef = null
    }

    /**
     * Upgrades a verified v1.0.x Real vault's prefs into the v1.1.0 two-factor `VaultKeyEnvelope`
     * while preserving the EXACT same SQLCipher DB passphrase so `vault_real.db` stays intact.
     */
    private suspend fun migrateLegacyV1RealVaultPrefs(
        app: VaultShieldApplication,
        verifiedMasterPin: String,
        keys: UnlockedVaultKeys
    ): String {
        val vaultWrapAead = app.keyHierarchyManager.getVaultWrapAead()
        val encoder = Base64.getEncoder()
        val sharedSalt = PinHasher.generateSalt()
        val recoverySalt = PinHasher.generateSalt()
        val bundle = VaultKeyBundle(
            dbPassphraseBase64 = encoder.encodeToString(keys.dbPassphrase),
            mediaMasterKeyBase64 = encoder.encodeToString(keys.mediaMasterKey),
            hybridPrivateKeysetJson = keys.hybridPrivateKeysetJson
        )
        val pinDerived = PinHasher.deriveKeyFromString(verifiedMasterPin, sharedSalt, PinHasher.ITERATIONS)
        val realEnvelope = try {
            VaultKeyEnvelope.wrapBundle(bundle, pinDerived, REAL_BUNDLE_AAD, vaultWrapAead)
        } finally {
            pinDerived.fill(0)
        }
        val freshRecoveryKey = PinHasher.generateRecoveryKey()
        val recDerived = PinHasher.deriveKeyFromString(
            PinHasher.normalizeRecoveryKey(freshRecoveryKey),
            recoverySalt,
            PinHasher.ITERATIONS
        )
        val recoveryEnvelope = try {
            VaultKeyEnvelope.wrapBundle(bundle, recDerived, RECOVERY_BUNDLE_AAD, vaultWrapAead)
        } finally {
            recDerived.fill(0)
        }
        val matchingPubKeyJson = keys.hybridPrivateKeysetJson?.let {
            VaultKeyEnvelope.publicKeysetFromPrivate(it)
        }.orEmpty()
        app.prefsStore.update { curr ->
            curr.copy(
                vaultPinSaltBase64 = encoder.encodeToString(sharedSalt),
                vaultPinIterations = PinHasher.ITERATIONS,
                recoveryKeySaltBase64 = encoder.encodeToString(recoverySalt),
                recoveryKeyIterations = PinHasher.ITERATIONS,
                realVaultEnvelopeBase64 = realEnvelope,
                recoveryVaultEnvelopeBase64 = recoveryEnvelope,
                hybridPublicKeysetJson = matchingPubKeyJson.ifBlank { curr.hybridPublicKeysetJson },
                primaryPinHash = "",
                primaryPinSalt = "",
                wrappedRealDbKeyBase64 = ""
            )
        }
        return freshRecoveryKey
    }

    override fun onResume() {
        super.onResume()
        suppressNextAutoLock = false
        permissionRefreshTick++
        (application as VaultShieldApplication).appHideManager.refreshStatus()
    }

    override fun onStop() {
        super.onStop()
        if (suppressNextAutoLock) {
            return
        }
        // Auto-lock and zeroize DB passphrases from RAM when leaving the app (skipping config changes)
        if (!isChangingConfigurations) {
            clearPendingRetryKeys()
            (application as VaultShieldApplication).lockVault()
        }
    }

    override fun onDestroy() {
        (application as VaultShieldApplication).appHideManager.unregisterListeners()
        super.onDestroy()
    }

    companion object {
        private const val REAL_BUNDLE_AAD = "vault_real_bundle_v2"
        private const val DECOY_BUNDLE_AAD = "vault_decoy_bundle_v2"
        private const val RECOVERY_BUNDLE_AAD = "vault_recovery_bundle_v2"
        private const val LEGACY_REAL_KEY_AAD = "vault_real_db_key"
        private const val LEGACY_DECOY_KEY_AAD = "vault_decoy_db_key"
    }
}
