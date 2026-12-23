package io.github.sureshkrishnab.vaultshield.applock

import android.content.Intent
import android.os.Build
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
import io.github.sureshkrishnab.vaultshield.data.local.PendingIntruderLog
import io.github.sureshkrishnab.vaultshield.data.local.ThemeMode
import io.github.sureshkrishnab.vaultshield.security.BiometricCryptoHelper
import io.github.sureshkrishnab.vaultshield.security.LockoutClock
import io.github.sureshkrishnab.vaultshield.security.PinHasher
import io.github.sureshkrishnab.vaultshield.security.VaultKeyEnvelope
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import io.github.sureshkrishnab.vaultshield.ui.lock.AppLockOverlayScreen
import io.github.sureshkrishnab.vaultshield.ui.theme.VaultShieldTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64

/**
 * FLAG_SECURE lock shield launched over locked apps.
 * Uses S1 two-factor PIN unwrap (no stored vault PIN hash), S6 monotonic reboot-aware lockout,
 * and S7 BiometricPrompt CryptoObject invalidated on new fingerprint enrollment.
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
            VaultShieldTheme(themeMode = currentPrefs?.themeMode ?: ThemeMode.SYSTEM) {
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

                val lockoutRemainingMs = currentPrefs?.let {
                    LockoutClock.remainingMillis(
                        lockoutDurationMs = it.lockoutDurationMs,
                        lockoutStartedElapsedMs = it.lockoutStartedElapsedMs,
                        lockoutBootCount = it.lockoutBootCount,
                        nowElapsedMs = LockoutClock.currentElapsedMs(),
                        nowBootCount = LockoutClock.currentBootCount(this@AppLockOverlayActivity)
                    )
                } ?: 0L

                AppLockOverlayScreen(
                    appName = targetLabel,
                    packageName = targetPackage,
                    errorMessage = errorMessage,
                    showPatternOption = !currentPrefs?.patternHash.isNullOrBlank(),
                    usePinMode = usePinMode,
                    canUseBiometric = canBiometric,
                    lockoutUntilMillis = if (lockoutRemainingMs > 0L) {
                        System.currentTimeMillis() + lockoutRemainingMs
                    } else 0L,
                    onToggleMode = { usePinMode = !usePinMode },
                    onBiometricClick = {
                        when (val crypto = BiometricCryptoHelper.createCryptoObject()) {
                            is BiometricCryptoHelper.CryptoObjectResult.Ready -> {
                                promptBiometric(
                                    title = "Unlock $targetLabel",
                                    cryptoObject = crypto.cryptoObject,
                                    onSuccess = { onUnlockSuccess() }
                                )
                            }
                            BiometricCryptoHelper.CryptoObjectResult.KeyInvalidated -> {
                                scope.launch {
                                    app.prefsStore.update {
                                        it.copy(
                                            biometricEnabled = false,
                                            biometricInvalidatedNotice = true
                                        )
                                    }
                                }
                                errorMessage = "New biometric enrolled. Enter PIN to re-enable."
                            }
                            BiometricCryptoHelper.CryptoObjectResult.Unavailable -> {
                                errorMessage = "Biometric unavailable. Use PIN."
                            }
                        }
                    },
                    onCancelToHome = { goHomeAndFinish() },
                    onSubmitSecret = { secret, isPattern ->
                        val p = currentPrefs ?: return@AppLockOverlayScreen
                        val rem = LockoutClock.remainingMillis(
                            lockoutDurationMs = p.lockoutDurationMs,
                            lockoutStartedElapsedMs = p.lockoutStartedElapsedMs,
                            lockoutBootCount = p.lockoutBootCount,
                            nowElapsedMs = LockoutClock.currentElapsedMs(),
                            nowBootCount = LockoutClock.currentBootCount(this@AppLockOverlayActivity)
                        )
                        if (rem > 0L) {
                            val sec = (rem / 1000L).coerceAtLeast(1L)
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
                                    val saltBytes = runCatching {
                                        Base64.getDecoder().decode(p.vaultPinSaltBase64)
                                    }.getOrNull() ?: return@withContext false
                                    val derived = PinHasher.deriveKeyFromString(
                                        secret,
                                        saltBytes,
                                        p.vaultPinIterations.coerceAtLeast(1)
                                    )
                                    try {
                                        val unwrapped = VaultKeyEnvelope.unwrapBundle(
                                            envelopeBase64 = p.realVaultEnvelopeBase64,
                                            pinDerivedKey = derived,
                                            aadLabel = "vault_real_bundle_v2",
                                            keystoreAead = app.keyHierarchyManager.getVaultWrapAead()
                                        )
                                        val ok = unwrapped != null
                                        unwrapped?.zeroize()
                                        ok
                                    } finally {
                                        derived.fill(0)
                                    }
                                }
                            }
                            if (matched) {
                                app.prefsStore.update {
                                    it.copy(
                                        failedAttempts = 0,
                                        lockoutDurationMs = 0L,
                                        lockoutStartedElapsedMs = 0L,
                                        lockoutBootCount = 0
                                    )
                                }
                                onUnlockSuccess()
                            } else {
                                val nextFails = p.failedAttempts + 1
                                val lockoutMs = PinHasher.calculateLockoutDurationMillis(nextFails)
                                val lockoutState = LockoutClock.createLockout(
                                    durationMs = lockoutMs,
                                    bootCount = LockoutClock.currentBootCount(this@AppLockOverlayActivity)
                                )
                                app.prefsStore.update {
                                    it.copy(
                                        failedAttempts = nextFails,
                                        lockoutDurationMs = lockoutState.lockoutRemainingDurationMs,
                                        lockoutStartedElapsedMs = lockoutState.lockoutStartedElapsedMs,
                                        lockoutBootCount = lockoutState.lockoutBootCount
                                    )
                                }
                                errorMessage = if (lockoutMs > 0L) {
                                    "Too many attempts. Wait ${lockoutMs / 1000L}s."
                                } else {
                                    "Incorrect ${if (isPattern) "pattern" else "PIN"} ($nextFails)"
                                }
                                if (p.intruderSelfieEnabled && PinHasher.shouldCaptureIntruderSelfie(nextFails)) {
                                    val session = app.activeSessionOrNull()?.takeIf { it.mode == VaultMode.REAL }
                                    app.intruderCameraCapture.captureEncryptedSelfie(
                                        lifecycleOwner = this@AppLockOverlayActivity,
                                        targetBlobsDir = session?.blobsDir ?: app.realBlobsDir,
                                        streamCipher = session?.streamCipher,
                                        hybridPublicKeysetJson = p.hybridPublicKeysetJson
                                    ) { blob, sealedDek ->
                                        scope.launch(Dispatchers.IO) {
                                            val nowTs = System.currentTimeMillis()
                                            if (session != null && sealedDek == null) {
                                                session.database.intruderLogDao().insert(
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
                                                            PendingIntruderLog(
                                                                timestampMillis = nowTs,
                                                                targetSurface = "AppLock:$targetLabel",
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
                    }
                )
            }
        }
    }

    private fun promptBiometric(
        title: String,
        cryptoObject: BiometricPrompt.CryptoObject,
        onSuccess: () -> Unit
    ) {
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
        prompt.authenticate(info, cryptoObject)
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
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
