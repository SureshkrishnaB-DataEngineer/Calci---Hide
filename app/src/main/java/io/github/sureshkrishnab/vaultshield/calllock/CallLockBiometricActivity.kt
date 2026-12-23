package io.github.sureshkrishnab.vaultshield.calllock

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import io.github.sureshkrishnab.vaultshield.VaultShieldApplication
import io.github.sureshkrishnab.vaultshield.security.BiometricCryptoHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Lightweight translucent Activity trampoline launched from CallLockOverlayManager
 * to present a CryptoObject-bound Class 3 BiometricPrompt over incoming calls (S7).
 */
class CallLockBiometricActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val canAuth = BiometricManager.from(this)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

        if (!canAuth) {
            finish()
            return
        }

        val crypto = BiometricCryptoHelper.createCryptoObject()
        if (crypto !is BiometricCryptoHelper.CryptoObjectResult.Ready) {
            if (crypto is BiometricCryptoHelper.CryptoObjectResult.KeyInvalidated) {
                val app = application as? VaultShieldApplication
                CoroutineScope(Dispatchers.IO).launch {
                    app?.prefsStore?.update {
                        it.copy(biometricEnabled = false, biometricInvalidatedNotice = true)
                    }
                }
                Toast.makeText(
                    this,
                    "New biometric enrolled. Enter PIN to unlock.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            finish()
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    CallLockOverlayManager.dismissOverlay(this@CallLockBiometricActivity)
                    finish()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    finish()
                }

                override fun onAuthenticationFailed() {
                    // Allow retry or cancel back to PIN overlay
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Incoming Call")
            .setSubtitle("Verify identity to view caller & answer")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Use PIN")
            .build()
        prompt.authenticate(info, crypto.cryptoObject)
    }
}
