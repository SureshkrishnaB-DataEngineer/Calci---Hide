package io.github.sureshkrishnab.vaultshield.calllock

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.biometric.BiometricManager
import io.github.sureshkrishnab.vaultshield.VaultShieldApplication
import io.github.sureshkrishnab.vaultshield.security.LockoutClock
import io.github.sureshkrishnab.vaultshield.security.PinHasher
import io.github.sureshkrishnab.vaultshield.security.VaultKeyEnvelope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.Base64

/**
 * Manages the full-screen TYPE_APPLICATION_OVERLAY lock screen shown during RINGING state.
 * Enforces S1 PIN-bound unwrap verification, S6 monotonic lockout, S7 biometric CryptoObject
 * trampoline, and immediate auto-dismiss on IDLE / OFFHOOK.
 */
object CallLockOverlayManager {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var overlayViewRef: WeakReference<View>? = null

    val isShowing: Boolean
        get() = overlayViewRef?.get() != null

    fun showOverlay(context: Context) {
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) return

        mainHandler.post {
            if (overlayViewRef?.get() != null) return@post
            val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                ?: return@post

            val view = buildOverlayView(appContext)
            @Suppress("DEPRECATION")
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }

            runCatching {
                windowManager.addView(view, params)
                overlayViewRef = WeakReference(view)
            }
        }
    }

    fun dismissOverlay(context: Context) {
        val appContext = context.applicationContext
        mainHandler.post {
            val existing = overlayViewRef?.get()
            overlayViewRef = null
            if (existing == null) return@post
            val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            runCatching { windowManager?.removeViewImmediate(existing) }
        }
    }

    private fun buildOverlayView(context: Context): View {
        val enteredPin = StringBuilder()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(48, 96, 48, 64)
        }

        val badge = TextView(context).apply {
            text = "PRIVATE INCOMING CALL"
            setTextColor(Color.parseColor("#4DB6AC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.14f
            gravity = Gravity.CENTER
        }
        root.addView(badge)

        val title = TextView(context).apply {
            text = "Caller ID Hidden"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 8)
        }
        root.addView(title)

        val subtitle = TextView(context).apply {
            text = "Enter your PIN or use biometrics to answer"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 32)
        }
        root.addView(subtitle)

        val dots = TextView(context).apply {
            text = "Enter PIN"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            letterSpacing = 0.25f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 28)
        }
        root.addView(dots)

        fun updateDots(error: String? = null) {
            if (error != null) {
                dots.text = error
                dots.setTextColor(Color.parseColor("#F87171"))
            } else {
                dots.setTextColor(Color.WHITE)
                dots.text = if (enteredPin.isEmpty()) "Enter PIN" else "●".repeat(enteredPin.length)
            }
        }

        val keypad = GridLayout(context).apply {
            columnCount = 3
            rowCount = 4
            alignmentMode = GridLayout.ALIGN_MARGINS
        }

        val buttons = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK")
        val buttonBg = GradientDrawable().apply {
            setColor(Color.parseColor("#1E293B"))
            cornerRadius = 40f
        }
        val okBg = GradientDrawable().apply {
            setColor(Color.parseColor("#4DB6AC"))
            cornerRadius = 40f
        }

        buttons.forEach { label ->
            val btn = Button(context).apply {
                text = label
                setTextColor(if (label == "OK") Color.parseColor("#0F172A") else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                typeface = Typeface.DEFAULT_BOLD
                background = if (label == "OK") okBg.constantState?.newDrawable() else buttonBg.constantState?.newDrawable()
                contentDescription = when (label) {
                    "⌫" -> "Delete digit"
                    "OK" -> "Unlock call overlay"
                    else -> "Digit $label"
                }
                setOnClickListener {
                    when (label) {
                        "⌫" -> {
                            if (enteredPin.isNotEmpty()) {
                                enteredPin.deleteCharAt(enteredPin.lastIndex)
                            }
                            updateDots()
                        }
                        "OK" -> {
                            val candidate = enteredPin.toString()
                            if (candidate.length < PinHasher.MIN_PIN_LENGTH) {
                                updateDots("Min ${PinHasher.MIN_PIN_LENGTH} digits")
                                return@setOnClickListener
                            }
                            val app = context.applicationContext as? VaultShieldApplication ?: return@setOnClickListener
                            CoroutineScope(Dispatchers.Main).launch {
                                val prefs = app.prefsStore.prefsFlow.first()
                                val rem = LockoutClock.remainingMillis(
                                    lockoutDurationMs = prefs.lockoutDurationMs,
                                    lockoutStartedElapsedMs = prefs.lockoutStartedElapsedMs,
                                    lockoutBootCount = prefs.lockoutBootCount,
                                    nowElapsedMs = LockoutClock.currentElapsedMs(),
                                    nowBootCount = LockoutClock.currentBootCount(context)
                                )
                                if (rem > 0L) {
                                    enteredPin.clear()
                                    updateDots("Locked out (${(rem / 1000L).coerceAtLeast(1L)}s)")
                                    return@launch
                                }

                                val valid = withContext(Dispatchers.Default) {
                                    val saltBytes = runCatching {
                                        Base64.getDecoder().decode(prefs.vaultPinSaltBase64)
                                    }.getOrNull() ?: return@withContext false
                                    val derived = PinHasher.deriveKeyFromString(
                                        candidate,
                                        saltBytes,
                                        prefs.vaultPinIterations.coerceAtLeast(1)
                                    )
                                    try {
                                        val unwrapped = VaultKeyEnvelope.unwrapBundle(
                                            envelopeBase64 = prefs.realVaultEnvelopeBase64,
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
                                if (valid) {
                                    app.prefsStore.update {
                                        it.copy(
                                            failedAttempts = 0,
                                            lockoutDurationMs = 0L,
                                            lockoutStartedElapsedMs = 0L,
                                            lockoutBootCount = 0
                                        )
                                    }
                                    dismissOverlay(context)
                                } else {
                                    enteredPin.clear()
                                    val nextFails = prefs.failedAttempts + 1
                                    val lockoutMs = PinHasher.calculateLockoutDurationMillis(nextFails)
                                    val lockoutState = LockoutClock.createLockout(
                                        durationMs = lockoutMs,
                                        bootCount = LockoutClock.currentBootCount(context)
                                    )
                                    app.prefsStore.update {
                                        it.copy(
                                            failedAttempts = nextFails,
                                            lockoutDurationMs = lockoutState.lockoutRemainingDurationMs,
                                            lockoutStartedElapsedMs = lockoutState.lockoutStartedElapsedMs,
                                            lockoutBootCount = lockoutState.lockoutBootCount
                                        )
                                    }
                                    updateDots(
                                        if (lockoutMs > 0L) "Locked (${lockoutMs / 1000L}s)" else "Wrong PIN"
                                    )
                                }
                            }
                        }
                        else -> {
                            if (enteredPin.length < PinHasher.MAX_PIN_LENGTH) {
                                enteredPin.append(label)
                                updateDots()
                            }
                        }
                    }
                }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 210
                height = 148
                setMargins(16, 16, 16, 16)
            }
            keypad.addView(btn, lp)
        }
        root.addView(keypad)

        val biometricReady = BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
        if (biometricReady) {
            val bioBtn = Button(context).apply {
                text = "Unlock with Biometric"
                setTextColor(Color.parseColor("#062320"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
                background = okBg.constantState?.newDrawable()
                contentDescription = "Unlock incoming call with biometric"
                visibility = View.GONE
                setOnClickListener {
                    val intent = Intent(context, CallLockBiometricActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    }
                    runCatching { context.startActivity(intent) }
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 32
            }
            root.addView(bioBtn, lp)

            val app = context.applicationContext as? VaultShieldApplication
            if (app != null) {
                CoroutineScope(Dispatchers.Main).launch {
                    val enabled = runCatching { app.prefsStore.prefsFlow.first().biometricEnabled }.getOrDefault(false)
                    if (enabled && overlayViewRef?.get() === root) {
                        bioBtn.visibility = View.VISIBLE
                    }
                }
            }
        }

        val dismissHint = TextView(context).apply {
            text = "Emergency-safe: auto-clears if call is missed or ended"
            setTextColor(Color.parseColor("#64748B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
        }
        root.addView(dismissHint)

        return root
    }
}
