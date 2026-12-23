package io.github.sureshkrishnab.vaultshield.applock

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import io.github.sureshkrishnab.vaultshield.VaultShieldApplication
import io.github.sureshkrishnab.vaultshield.data.local.IntruderLogEntity
import io.github.sureshkrishnab.vaultshield.data.local.LockType
import io.github.sureshkrishnab.vaultshield.security.PinHasher
import io.github.sureshkrishnab.vaultshield.ui.lock.AppLockOverlayScreen
import io.github.sureshkrishnab.vaultshield.ui.theme.VaultShieldTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * FLAG_SECURE lock shield launched over locked apps.
 * Pressing Back routes directly to the Home screen so the locked app cannot be bypassed.
 */
class AppLockOverlayActivity : AppCompatActivity() {

    private var targetPackage: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        targetPackage = intent?.getStringExtra(EXTRA_TARGET_PACKAGE).orEmpty()

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    goHomeAndFinish()
                }
            }
        )

        val app = application as VaultShieldApplication
        val targetLabel = resolveAppLabel(targetPackage)

        setContent {
            val prefs by app.prefsStore.prefsFlow.collectAsState(initial = null)
            val currentPrefs = prefs
            VaultShieldTheme(themeMode = currentPrefs?.themeMode ?: io.github.sureshkrishnab.vaultshield.data.local.ThemeMode.SYSTEM) {
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var usePinMode by remember { mutableStateOf(true) }
                val scope = rememberCoroutineScope()

                LaunchedEffect(currentPrefs?.lockType) {
                    usePinMode = currentPrefs?.lockType != LockType.PATTERN
                }

                val canBiometric = remember(currentPrefs?.biometricEnabled) {
                    currentPrefs?.biometricEnabled == true &&
                        BiometricManager.from(this@AppLockOverlayActivity)
                            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
                        BiometricManager.BIOMETRIC_SUCCESS
                }

                AppLockOverlayScreen(
                    appName = targetLabel,
                    packageName = targetPackage,
                    errorMessage = errorMessage,
                    showPatternOption = !currentPrefs?.patternHash.isNullOrBlank(),
                    usePinMode = usePinMode,
                    canUseBiometric = canBiometric,
                    lockoutUntilMillis = currentPrefs?.lockoutUntilMillis ?: 0L,
                    onToggleMode = { usePinMode = !usePinMode },
                    onBiometricClick = {
                        promptBiometric(
                            title = "Unlock $targetLabel",
                            onSuccess = { onUnlockSuccess() }
                        )
                    },
                    onCancelToHome = { goHomeAndFinish() },
                    onSubmitSecret = { secret, isPattern ->
                        val p = currentPrefs ?: return@AppLockOverlayScreen
                        val now = System.currentTimeMillis()
                        if (p.lockoutUntilMillis > now) {
                            val sec = ((p.lockoutUntilMillis - now) / 1000L).coerceAtLeast(1L)
                            errorMessage = "Locked out. Try again in ${sec}s."
                            return@AppLockOverlayScreen
                        }
                        scope.launch {
                            val matched = withContext(Dispatchers.Default) {
                                if (isPattern) {
                                    PinHasher.verifySecret(
                                        secret,
                                        PinHasher.PinHashRecord(p.patternHash, p.patternSalt, p.patternIterations)
                                    )
                                } else {
                                    PinHasher.verifySecret(
                                        secret,
                                        PinHasher.PinHashRecord(p.primaryPinHash, p.primaryPinSalt, p.primaryPinIterations)
                                    )
                                }
                            }
                            if (matched) {
                                app.prefsStore.update { it.copy(failedAttempts = 0, lockoutUntilMillis = 0L) }
                                onUnlockSuccess()
                            } else {
                                val nextFails = p.failedAttempts + 1
                                val lockoutMs = PinHasher.calculateLockoutDurationMillis(nextFails)
                                val lockoutUntil = if (lockoutMs > 0L) System.currentTimeMillis() + lockoutMs else 0L
                                app.prefsStore.update {
                                    it.copy(failedAttempts = nextFails, lockoutUntilMillis = lockoutUntil)
                                }
                                errorMessage = if (lockoutMs > 0L) {
                                    "Too many attempts. Wait ${lockoutMs / 1000L}s."
                                } else {
                                    "Incorrect ${if (isPattern) "pattern" else "PIN"} ($nextFails)"
                                }
                                if (p.intruderSelfieEnabled && PinHasher.shouldCaptureIntruderSelfie(nextFails)) {
                                    app.intruderCameraCapture.captureEncryptedSelfie(this@AppLockOverlayActivity) { blob ->
                                        scope.launch(Dispatchers.IO) {
                                            val nowTs = System.currentTimeMillis()
                                            val active = app.activeDatabaseOrNull()
                                            if (active != null && app.sessionLockManager.vaultMode.value == io.github.sureshkrishnab.vaultshield.security.VaultMode.REAL) {
                                                active.intruderLogDao().insert(
                                                    IntruderLogEntity(
                                                        timestampMillis = nowTs,
                                                        targetSurface = "AppLock:$targetLabel",
                                                        failedAttempts = nextFails,
                                                        photoBlobName = blob
                                                    )
                                                )
                                            } else {
                                                app.prefsStore.update { curr ->
                                                    curr.copy(
                                                        pendingIntruderLogs = curr.pendingIntruderLogs +
                                                            io.github.sureshkrishnab.vaultshield.data.local.PendingIntruderLog(
                                                                timestampMillis = nowTs,
                                                                targetSurface = "AppLock:$targetLabel",
                                                                failedAttempts = nextFails,
                                                                photoBlobName = blob
                                                            )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                )
            }
        }
    }

    private fun promptBiometric(title: String, onSuccess: () -> Unit) {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("Verify identity to open app")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Use PIN")
            .build()
        prompt.authenticate(info)
    }

    private fun onUnlockSuccess() {
        if (targetPackage.isNotBlank()) {
            AppLockMonitorService.markAppUnlocked(targetPackage)
        }
        finish()
        disableExitTransition()
    }

    private fun goHomeAndFinish() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { startActivity(homeIntent) }
        finish()
        disableExitTransition()
    }

    private fun disableExitTransition() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        if (pkg.isBlank()) return "Locked App"
        return runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
    }

    companion object {
        const val EXTRA_TARGET_PACKAGE = "extra_target_package"
    }
}
