package io.github.sureshkrishnab.vaultshield.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sureshkrishnab.vaultshield.data.local.RelockPolicy
import io.github.sureshkrishnab.vaultshield.data.local.ThemeMode
import io.github.sureshkrishnab.vaultshield.permissions.VaultPermissionsState
import io.github.sureshkrishnab.vaultshield.ui.applock.AppLockScreen
import io.github.sureshkrishnab.vaultshield.ui.calculator.CalculatorGateScreen
import io.github.sureshkrishnab.vaultshield.ui.calllock.CallLockScreen
import io.github.sureshkrishnab.vaultshield.ui.lock.AppLockOverlayScreen
import io.github.sureshkrishnab.vaultshield.ui.theme.VaultShieldTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel7, sdk = [35])
class VaultShieldScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun calculatorGate_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.DARK) {
                CalculatorGateScreen(
                    isSetupComplete = true,
                    lockoutRemainingSeconds = 0L,
                    statusHint = null,
                    onEqualsCandidatePin = {},
                    onRecoverWithKey = { _, _ -> },
                    onCompleteInitialSetup = { _, _, _ -> }
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun initialSetup_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                CalculatorGateScreen(
                    isSetupComplete = false,
                    lockoutRemainingSeconds = 0L,
                    statusHint = null,
                    onEqualsCandidatePin = {},
                    onRecoverWithKey = { _, _ -> },
                    onCompleteInitialSetup = { _, _, _ -> }
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun appLockOverlay_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.DARK) {
                AppLockOverlayScreen(
                    appName = "Banking App",
                    packageName = "com.example.bank",
                    errorMessage = null,
                    showPatternOption = true,
                    usePinMode = true,
                    canUseBiometric = true,
                    lockoutUntilMillis = 0L,
                    onToggleMode = {},
                    onBiometricClick = {},
                    onCancelToHome = {},
                    onSubmitSecret = { _, _ -> }
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun callLockScreen_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                CallLockScreen(
                    callLockEnabled = true,
                    permissionsState = VaultPermissionsState(
                        hasUsageAccess = true,
                        hasOverlayPermission = true,
                        hasPhoneStatePermission = false,
                        hasNotificationPermission = true,
                        hasCameraPermission = false,
                        isBatteryUnrestricted = true
                    ),
                    onToggleCallLock = {},
                    onRequestPhoneStatePermission = {},
                    onOpenOverlaySettings = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun appLockScreen_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                AppLockScreen(
                    appLockEnabled = true,
                    relockPolicy = RelockPolicy.ONE_MINUTE,
                    lockedPackages = setOf("com.android.settings"),
                    permissionsState = VaultPermissionsState(
                        hasUsageAccess = true,
                        hasOverlayPermission = true,
                        hasPhoneStatePermission = true,
                        hasNotificationPermission = true,
                        hasCameraPermission = false,
                        isBatteryUnrestricted = true
                    ),
                    onToggleAppLockEnabled = {},
                    onSelectRelockPolicy = {},
                    onTogglePackageLocked = { _, _ -> },
                    onOpenPermissions = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun settingsScreen_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                io.github.sureshkrishnab.vaultshield.ui.settings.SettingsScreen(
                    prefs = io.github.sureshkrishnab.vaultshield.data.local.VaultPrefsData(
                        isSetupComplete = true,
                        biometricEnabled = true,
                        intruderSelfieEnabled = true
                    ),
                    permissionsState = VaultPermissionsState(
                        hasUsageAccess = true,
                        hasOverlayPermission = true,
                        hasPhoneStatePermission = true,
                        hasNotificationPermission = true,
                        hasCameraPermission = true,
                        isBatteryUnrestricted = false
                    ),
                    intruderLogs = listOf(
                        io.github.sureshkrishnab.vaultshield.data.local.IntruderLogEntity(
                            id = 1L,
                            timestampMillis = 1_735_000_000_000L,
                            targetSurface = "CalculatorGate",
                            failedAttempts = 3,
                            photoBlobName = "intruder_demo.enc"
                        )
                    ),
                    backupStatusMessage = null,
                    imageLoader = null,
                    onSelectDisguiseAlias = {},
                    onSelectThemeMode = {},
                    onToggleBiometric = {},
                    onToggleIntruderSelfie = {},
                    onSetDecoyPin = {},
                    onSetPattern = {},
                    onClearIntruderLogs = {},
                    onExportBackup = { _, _ -> },
                    onImportBackup = { _, _ -> },
                    onRequestPermissionsAction = {},
                    onLockVaultNow = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun calculatorGate_fontScale130_screenshot() {
        composeRule.setContent {
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density = baseDensity.density,
                    fontScale = 1.3f
                )
            ) {
                VaultShieldTheme(themeMode = ThemeMode.DARK) {
                    CalculatorGateScreen(
                        isSetupComplete = true,
                        lockoutRemainingSeconds = 0L,
                        statusHint = null,
                        onEqualsCandidatePin = {},
                        onRecoverWithKey = { _, _ -> },
                        onCompleteInitialSetup = { _, _, _ -> }
                    )
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun callLockScreen_fontScale130_screenshot() {
        composeRule.setContent {
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density = baseDensity.density,
                    fontScale = 1.3f
                )
            ) {
                VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                    CallLockScreen(
                        callLockEnabled = true,
                        permissionsState = VaultPermissionsState(
                            hasUsageAccess = true,
                            hasOverlayPermission = true,
                            hasPhoneStatePermission = false,
                            hasNotificationPermission = true,
                            hasCameraPermission = false,
                            isBatteryUnrestricted = true
                        ),
                        onToggleCallLock = {},
                        onRequestPhoneStatePermission = {},
                        onOpenOverlaySettings = {}
                    )
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun vaultScreen_screenshot() {
        com.google.crypto.tink.streamingaead.StreamingAeadConfig.register()
        val keyset = com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.KeyTemplates.get("AES256_GCM_HKDF_4KB")
        )
        val streamingAead = keyset.getPrimitive(
            com.google.crypto.tink.RegistryConfiguration.get(),
            com.google.crypto.tink.StreamingAead::class.java
        )
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val imageLoader = coil3.ImageLoader.Builder(context).build()

        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                io.github.sureshkrishnab.vaultshield.ui.vault.VaultScreen(
                    vaultMode = io.github.sureshkrishnab.vaultshield.security.VaultMode.REAL,
                    activeItems = listOf(
                        io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity(
                            id = 1L,
                            mediaType = io.github.sureshkrishnab.vaultshield.data.local.VaultMediaType.DOCUMENT,
                            originalName = "passport_scan.pdf",
                            mimeType = "application/pdf",
                            blobFileName = "doc-1.enc",
                            sizeBytes = 512_000L
                        )
                    ),
                    trashedItems = emptyList(),
                    notes = listOf(
                        io.github.sureshkrishnab.vaultshield.data.local.SecretNoteEntity(
                            id = 1L,
                            title = "Backup Recovery",
                            body = "Stored securely inside SQLCipher"
                        )
                    ),
                    folders = listOf(
                        io.github.sureshkrishnab.vaultshield.data.local.VaultFolderEntity(
                            id = 1L,
                            name = "ID Documents"
                        )
                    ),
                    imageLoader = imageLoader,
                    blobsDir = java.io.File(context.filesDir, "vault_blobs"),
                    streamCipher = io.github.sureshkrishnab.vaultshield.security.VaultStreamCipher(streamingAead),
                    onImportUris = { _, _, _ -> },
                    onMoveToTrash = {},
                    onRestoreFromTrash = {},
                    onDeletePermanently = {},
                    onUnhideItem = {},
                    onSaveNote = { _, _, _ -> },
                    onDeleteNote = {},
                    onCreateFolder = {},
                    onDeleteFolder = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun corruptedPrefsRecovery_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                io.github.sureshkrishnab.vaultshield.ui.settings.CorruptedPrefsRecoveryScreen(
                    reason = "Unable to decrypt vault_prefs.pb",
                    hasShadowKeys = true,
                    onRecoverFromShadow = {},
                    onConfirmReset = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun settingsDecoyMode_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                io.github.sureshkrishnab.vaultshield.ui.settings.SettingsScreen(
                    prefs = io.github.sureshkrishnab.vaultshield.data.local.VaultPrefsData(
                        isSetupComplete = true
                    ),
                    permissionsState = VaultPermissionsState(
                        hasUsageAccess = true,
                        hasOverlayPermission = true,
                        hasPhoneStatePermission = true,
                        hasNotificationPermission = true,
                        hasCameraPermission = true,
                        isBatteryUnrestricted = true
                    ),
                    intruderLogs = emptyList(),
                    backupStatusMessage = null,
                    vaultMode = io.github.sureshkrishnab.vaultshield.security.VaultMode.DECOY,
                    imageLoader = null,
                    onSelectDisguiseAlias = {},
                    onSelectThemeMode = {},
                    onToggleBiometric = {},
                    onToggleIntruderSelfie = {},
                    onSetDecoyPin = {},
                    onSetPattern = {},
                    onClearIntruderLogs = {},
                    onExportBackup = { _, _ -> },
                    onImportBackup = { _, _ -> },
                    onRequestPermissionsAction = {},
                    onLockVaultNow = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun hideAppsScreen_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                io.github.sureshkrishnab.vaultshield.ui.apphide.HideAppsScreen(
                    shizukuStatus = io.github.sureshkrishnab.vaultshield.apphide.ShizukuStatus.READY,
                    hiddenApps = listOf(
                        io.github.sureshkrishnab.vaultshield.data.local.HiddenAppEntity(
                            packageName = "com.whatsapp",
                            displayLabel = "WhatsApp",
                            isHidden = true
                        ),
                        io.github.sureshkrishnab.vaultshield.data.local.HiddenAppEntity(
                            packageName = "org.telegram.messenger",
                            displayLabel = "Telegram",
                            isHidden = false
                        )
                    ),
                    autoRehideEnabled = true,
                    statusMessage = null,
                    onRefreshShizuku = {},
                    onRequestShizukuPermission = {},
                    onOpenShizuku = {},
                    onToggleAutoRehide = {},
                    onHideApp = { _, _ -> },
                    onUnhideApp = {},
                    onOpenHiddenApp = {},
                    onRehideAllNow = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun databaseErrorRecovery_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                io.github.sureshkrishnab.vaultshield.ui.settings.DatabaseErrorRecoveryScreen(
                    vaultLabel = "Real Vault",
                    diagnostics = io.github.sureshkrishnab.vaultshield.data.local.DatabaseDiagnostics(
                        dbName = "vault_real.db",
                        fileExists = true,
                        sizeBytes = 40960L,
                        headerFormat = io.github.sureshkrishnab.vaultshield.data.local.DatabaseFileFormat.ENCRYPTED_OR_UNKNOWN,
                        hasWalFile = true,
                        hasShmFile = false,
                        hasJournalFile = false,
                        failureReason = io.github.sureshkrishnab.vaultshield.data.local.DatabaseFailureReason.WRONG_KEY_OR_VERSION_MISMATCH,
                        errorClass = "SQLiteNotADatabaseException",
                        errorMessage = "file is not a database (code 26)",
                        legacyPrefsBackupCount = 1
                    ),
                    hasRecoverableLegacyBackup = true,
                    onRetry = {},
                    onCreateSafetyBackup = {},
                    onAttemptLegacyKeyRecovery = {},
                    onBackToCalculator = {},
                    onConfirmBackupAndReset = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun hideAppsSetupWizard_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                io.github.sureshkrishnab.vaultshield.ui.apphide.HideAppsScreen(
                    shizukuStatus = io.github.sureshkrishnab.vaultshield.apphide.ShizukuStatus.NOT_RUNNING,
                    hiddenApps = emptyList(),
                    autoRehideEnabled = true,
                    statusMessage = null,
                    wasPreviouslyReady = false,
                    androidSdkInt = 35,
                    onRefreshShizuku = {},
                    onRequestShizukuPermission = {},
                    onOpenShizuku = {},
                    onToggleAutoRehide = {},
                    onHideApp = { _, _ -> },
                    onUnhideApp = {},
                    onOpenHiddenApp = {},
                    onRehideAllNow = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun hideAppsPostReboot_screenshot() {
        composeRule.setContent {
            VaultShieldTheme(themeMode = ThemeMode.LIGHT) {
                io.github.sureshkrishnab.vaultshield.ui.apphide.HideAppsScreen(
                    shizukuStatus = io.github.sureshkrishnab.vaultshield.apphide.ShizukuStatus.NOT_RUNNING,
                    hiddenApps = listOf(
                        io.github.sureshkrishnab.vaultshield.data.local.HiddenAppEntity(
                            packageName = "com.whatsapp",
                            displayLabel = "WhatsApp",
                            isHidden = true
                        )
                    ),
                    autoRehideEnabled = true,
                    statusMessage = null,
                    wasPreviouslyReady = true,
                    androidSdkInt = 34,
                    onRefreshShizuku = {},
                    onRequestShizukuPermission = {},
                    onOpenShizuku = {},
                    onToggleAutoRehide = {},
                    onHideApp = { _, _ -> },
                    onUnhideApp = {},
                    onOpenHiddenApp = {},
                    onRehideAllNow = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
