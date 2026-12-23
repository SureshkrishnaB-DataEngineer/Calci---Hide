package io.github.sureshkrishnab.vaultshield.disguise

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import io.github.sureshkrishnab.vaultshield.data.local.DisguiseAlias

/**
 * Switches the active launcher `<activity-alias>` so exactly one icon/name is visible at a time.
 */
object AppIconSwitcher {
    fun applyAlias(context: Context, selected: DisguiseAlias) {
        val pm = context.packageManager
        val pkg = context.packageName
        for (alias in DisguiseAlias.entries) {
            val componentName = ComponentName(pkg, "$pkg${alias.aliasClassSuffix}")
            val desiredState = if (alias == selected) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            pm.setComponentEnabledSetting(
                componentName,
                desiredState,
                PackageManager.DONT_KILL_APP
            )
        }
    }
}
