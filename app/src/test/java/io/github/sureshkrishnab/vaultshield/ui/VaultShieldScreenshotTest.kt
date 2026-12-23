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
}
