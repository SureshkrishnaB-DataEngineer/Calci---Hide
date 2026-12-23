package io.github.sureshkrishnab.vaultshield.apphide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppHideDecisionEngineTest {

    private val ownPkg = "io.github.sureshkrishnab.vaultshield"

    @Test
    fun isValidPackageName_rejectsShellInjectionAndMalformedInputs() {
        assertTrue(AppHideDecisionEngine.isValidPackageName("com.whatsapp"))
        assertTrue(AppHideDecisionEngine.isValidPackageName("org.telegram.messenger"))
        assertFalse(AppHideDecisionEngine.isValidPackageName(""))
        assertFalse(AppHideDecisionEngine.isValidPackageName("whatsapp"))
        assertFalse(AppHideDecisionEngine.isValidPackageName("com.foo; rm -rf /"))
        assertFalse(AppHideDecisionEngine.isValidPackageName("com.foo && id"))
        assertFalse(AppHideDecisionEngine.isValidPackageName("com.foo\nbar"))
    }

    @Test
    fun canHidePackage_protectsSelfShizukuLauncherAndCriticalSystemApps() {
        assertTrue(AppHideDecisionEngine.canHidePackage("com.whatsapp", ownPkg, "com.google.android.apps.nexuslauncher"))
        assertFalse(AppHideDecisionEngine.canHidePackage(ownPkg, ownPkg))
        assertFalse(AppHideDecisionEngine.canHidePackage(AppHideDecisionEngine.SHIZUKU_PACKAGE, ownPkg))
        assertFalse(AppHideDecisionEngine.canHidePackage("com.android.settings", ownPkg))
        assertFalse(AppHideDecisionEngine.canHidePackage("com.android.systemui", ownPkg))
        assertFalse(AppHideDecisionEngine.canHidePackage("com.android.providers.settings", ownPkg))
        assertFalse(AppHideDecisionEngine.canHidePackage("com.google.android.apps.nexuslauncher", ownPkg, "com.google.android.apps.nexuslauncher"))
    }

    @Test
    fun packagesToRehide_respectsLaunchGraceAndAutoRehideFlag() {
        val temp = mapOf("com.whatsapp" to 10_000L)

        // Within 5s launch grace: do NOT re-hide yet
        assertTrue(
            AppHideDecisionEngine.packagesToRehide(
                temporarilyUnhidden = temp,
                foregroundPackage = "com.android.launcher3",
                ownPackageName = ownPkg,
                autoRehideEnabled = true,
                nowMillis = 12_000L
            ).isEmpty()
        )

        // Past grace, still inside hidden app: keep open
        assertTrue(
            AppHideDecisionEngine.packagesToRehide(
                temporarilyUnhidden = temp,
                foregroundPackage = "com.whatsapp",
                ownPackageName = ownPkg,
                autoRehideEnabled = true,
                nowMillis = 20_000L
            ).isEmpty()
        )

        // Past grace, user switched back to launcher or VaultShield: re-hide!
        assertEquals(
            listOf("com.whatsapp"),
            AppHideDecisionEngine.packagesToRehide(
                temporarilyUnhidden = temp,
                foregroundPackage = "com.android.launcher3",
                ownPackageName = ownPkg,
                autoRehideEnabled = true,
                nowMillis = 20_000L
            )
        )

        // Disabled auto-rehide: wait for explicit action
        assertTrue(
            AppHideDecisionEngine.packagesToRehide(
                temporarilyUnhidden = temp,
                foregroundPackage = ownPkg,
                ownPackageName = ownPkg,
                autoRehideEnabled = false,
                nowMillis = 20_000L
            ).isEmpty()
        )

        // Force re-hide (screen off / Lock Vault): re-hide immediately regardless of grace
        assertEquals(
            listOf("com.whatsapp"),
            AppHideDecisionEngine.packagesToRehide(
                temporarilyUnhidden = temp,
                foregroundPackage = "com.whatsapp",
                ownPackageName = ownPkg,
                autoRehideEnabled = true,
                nowMillis = 10_500L,
                forceRehideAll = true
            )
        )
    }

    @Test
    fun emergencyUnhideCommand_sanitizesInvalidNames() {
        assertEquals(
            "adb shell pm enable --user 0 com.whatsapp",
            AppHideDecisionEngine.emergencyUnhideCommand("com.whatsapp")
        )
        assertEquals(
            "adb shell pm enable --user 0 <package.name>",
            AppHideDecisionEngine.emergencyUnhideCommand("bad;cmd")
        )
    }
}
