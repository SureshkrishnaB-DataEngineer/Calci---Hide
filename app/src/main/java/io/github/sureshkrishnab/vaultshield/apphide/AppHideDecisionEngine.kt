package io.github.sureshkrishnab.vaultshield.apphide

/**
 * Pure Kotlin policy engine for Shizuku-based app hiding (v1.2.0).
 * Keeps package validation, safety blocklists, and auto-rehide decisions
 * 100% JVM unit-testable with zero Android dependencies.
 */
object AppHideDecisionEngine {

    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val DEFAULT_LAUNCH_GRACE_MILLIS = 5_000L

    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")

    private val PROTECTED_PACKAGES = setOf(
        "android",
        SHIZUKU_PACKAGE,
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.shell",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.server.telecom",
        "com.android.inputmethod.latin",
        "com.google.android.inputmethod.latin"
    )

    private val PROTECTED_PREFIXES = listOf(
        "com.android.providers.",
        "com.android.launcher"
    )

    /** Strict package-name check preventing malformed inputs from ever reaching `pm`. */
    fun isValidPackageName(packageName: String): Boolean {
        return packageName.length in 3..255 && PACKAGE_NAME_REGEX.matches(packageName)
    }

    /** Ensures VaultShield never hides itself, Shizuku, the launcher, or critical OS packages. */
    fun canHidePackage(
        packageName: String,
        ownPackageName: String,
        defaultLauncherPackage: String? = null
    ): Boolean {
        if (!isValidPackageName(packageName)) return false
        if (packageName == ownPackageName) return false
        if (defaultLauncherPackage != null && packageName == defaultLauncherPackage) return false
        if (packageName in PROTECTED_PACKAGES) return false
        if (PROTECTED_PREFIXES.any { packageName.startsWith(it) }) return false
        return true
    }

    /**
     * Returns packages that were temporarily unhidden to launch inside the vault and should
     * now be re-hidden via Shizuku.
     */
    fun packagesToRehide(
        temporarilyUnhidden: Map<String, Long>,
        foregroundPackage: String?,
        ownPackageName: String,
        autoRehideEnabled: Boolean,
        nowMillis: Long,
        launchGraceMillis: Long = DEFAULT_LAUNCH_GRACE_MILLIS,
        forceRehideAll: Boolean = false
    ): List<String> {
        if (temporarilyUnhidden.isEmpty()) return emptyList()
        if (forceRehideAll) {
            return temporarilyUnhidden.keys.filter { isValidPackageName(it) }.sorted()
        }
        if (!autoRehideEnabled) return emptyList()
        return temporarilyUnhidden.entries
            .filter { (pkg, openedAt) ->
                if (!isValidPackageName(pkg)) return@filter false
                // Give Android time to finish launching the chosen app before re-hiding.
                val graceElapsed = (nowMillis - openedAt) >= launchGraceMillis
                if (!graceElapsed) return@filter false
                // Re-hide as soon as the user returns to VaultShield or switches to another app.
                foregroundPackage == null || foregroundPackage == ownPackageName || foregroundPackage != pkg
            }
            .map { it.key }
            .sorted()
    }

    /** Manual recovery command in case Shizuku is stopped or uninstalled. */
    fun emergencyUnhideCommand(packageName: String): String {
        val safe = if (isValidPackageName(packageName)) packageName else "<package.name>"
        return "adb shell pm enable --user 0 $safe"
    }
}
