package io.github.sureshkrishnab.vaultshield.calllock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.telephony.TelephonyManager
import io.github.sureshkrishnab.vaultshield.VaultShieldApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Receives android.intent.action.PHONE_STATE using READ_PHONE_STATE (zero READ_CALL_LOG / READ_CONTACTS).
 */
class IncomingCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val extraState = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
        val phoneState = CallLockDecisionEngine.parseTelephonyState(extraState)

        // Immediate dismissal path for safety when call ends or is answered
        if (phoneState == CallLockDecisionEngine.PhoneCallState.IDLE ||
            phoneState == CallLockDecisionEngine.PhoneCallState.OFFHOOK
        ) {
            CallLockOverlayManager.dismissOverlay(context)
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as? VaultShieldApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = app?.prefsStore?.prefsFlow?.first()
                val action = CallLockDecisionEngine.evaluate(
                    callLockEnabled = prefs?.callLockEnabled == true,
                    hasOverlayPermission = Settings.canDrawOverlays(context),
                    state = phoneState,
                    isOverlayCurrentlyShown = CallLockOverlayManager.isShowing
                )
                if (action == CallLockDecisionEngine.CallAction.SHOW_OVERLAY) {
                    CallLockOverlayManager.showOverlay(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
