package io.github.sureshkrishnab.vaultshield.permissions

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

data class VaultPermissionsState(
    val hasUsageAccess: Boolean,
    val hasOverlayPermission: Boolean,
    val hasPhoneStatePermission: Boolean,
    val hasNotificationPermission: Boolean,
    val hasCameraPermission: Boolean,
    val isBatteryUnrestricted: Boolean
) {
    val isAppLockReady: Boolean
        get() = hasUsageAccess && hasOverlayPermission

    val isCallLockReady: Boolean
        get() = hasPhoneStatePermission && hasOverlayPermission
}

data class OemBatteryHint(
    val manufacturer: String,
    val title: String,
    val instructions: String
)

/**
 * Checks all Play-Store-safe VaultShield permissions and builds OS Settings intents + OEM hints.
 */
object VaultPermissionChecker {

    fun check(context: Context): VaultPermissionsState {
        return VaultPermissionsState(
            hasUsageAccess = hasUsageStatsPermission(context),
            hasOverlayPermission = Settings.canDrawOverlays(context),
            hasPhoneStatePermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED,
            hasNotificationPermission = hasNotificationsPermission(context),
            hasCameraPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED,
            isBatteryUnrestricted = isIgnoringBatteryOptimizations(context)
        )
    }

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun hasNotificationsPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun usageAccessIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

    fun overlaySettingsIntent(context: Context): Intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    )

    fun appDetailsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    )

    fun notificationSettingsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APP_NOTIFICATION_SETTINGS
    ).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

    fun ignoreBatteryOptimizationIntent(context: Context): Intent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    )

    fun oemBatteryHint(): OemBatteryHint {
        val mfr = Build.MANUFACTURER.orEmpty().lowercase()
        return when {
            mfr.contains("xiaomi") || mfr.contains("redmi") || mfr.contains("poco") -> OemBatteryHint(
                manufacturer = "Xiaomi / HyperOS",
                title = "Enable Autostart & Pop-up Permissions",
                instructions = "Open Settings → Apps → VaultShield → Autostart (ON), Battery saver → No restrictions, and Other permissions → Display pop-up windows while running in the background."
            )
            mfr.contains("oppo") || mfr.contains("realme") || mfr.contains("oneplus") -> OemBatteryHint(
                manufacturer = "Oppo / Realme / OnePlus",
                title = "Allow Background Activity",
                instructions = "Open App info → Battery usage → enable Allow background activity and Allow auto-launch so App Lock stays active."
            )
            mfr.contains("vivo") || mfr.contains("iqoo") -> OemBatteryHint(
                manufacturer = "Vivo / iQOO",
                title = "High Background Power Consumption",
                instructions = "Open Settings → Battery → Background power consumption management → allow VaultShield to run freely."
            )
            mfr.contains("samsung") -> OemBatteryHint(
                manufacturer = "Samsung One UI",
                title = "Add to Never Sleeping Apps",
                instructions = "Open Settings → Battery → Background usage limits → Never sleeping apps and add VaultShield."
            )
            else -> OemBatteryHint(
                manufacturer = Build.MANUFACTURER ?: "Android",
                title = "Unrestricted Battery Recommended",
                instructions = "Set VaultShield battery usage to Unrestricted so App Lock and Call Lock respond instantaneously (<500ms)."
            )
        }
    }
}
