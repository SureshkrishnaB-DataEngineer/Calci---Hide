package io.github.sureshkrishnab.vaultshield.applock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.sureshkrishnab.vaultshield.VaultShieldApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Re-arms AppLockMonitorService after device reboot or app update.
 */
class VaultBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val pendingResult = goAsync()
        val app = context.applicationContext as? VaultShieldApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = app?.prefsStore?.prefsFlow?.first()
                if (prefs != null && prefs.appLockEnabled && prefs.lockedPackagesSnapshot.isNotEmpty()) {
                    AppLockMonitorService.start(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
