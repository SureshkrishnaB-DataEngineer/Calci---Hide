package io.github.sureshkrishnab.vaultshield.applock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Listens for ACTION_SCREEN_OFF / ACTION_SCREEN_ON so AppLockMonitorService pauses
 * foreground polling immediately while the screen is off (zero idle CPU drain).
 */
class ScreenStateReceiver(
    private val onScreenOff: (Long) -> Unit,
    private val onScreenOn: () -> Unit
) : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SCREEN_OFF -> onScreenOff(System.currentTimeMillis())
            Intent.ACTION_SCREEN_ON,
            Intent.ACTION_USER_PRESENT -> onScreenOn()
        }
    }
}
