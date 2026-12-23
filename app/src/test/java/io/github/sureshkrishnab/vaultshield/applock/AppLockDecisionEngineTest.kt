package io.github.sureshkrishnab.vaultshield.applock

import io.github.sureshkrishnab.vaultshield.data.local.RelockPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockDecisionEngineTest {

    private val ownPkg = "io.github.sureshkrishnab.vaultshield"
    private val locked = setOf("com.whatsapp", "com.android.settings")

    @Test
    fun neverLocksOwnPackageOrWhenDisabled() {
        assertFalse(
            AppLockDecisionEngine.shouldLockPackage(
                foregroundPackage = ownPkg,
                ownPackageName = ownPkg,
                appLockEnabled = true,
                lockedPackages = locked,
                relockPolicy = RelockPolicy.IMMEDIATE,
                lastUnlockedAtMillis = null,
                lastScreenOffMillis = 0L,
                nowMillis = 10_000L
            )
        )
        assertFalse(
            AppLockDecisionEngine.shouldLockPackage(
                foregroundPackage = "com.whatsapp",
                ownPackageName = ownPkg,
                appLockEnabled = false,
                lockedPackages = locked,
                relockPolicy = RelockPolicy.IMMEDIATE,
                lastUnlockedAtMillis = null,
                lastScreenOffMillis = 0L,
                nowMillis = 10_000L
            )
        )
    }

    @Test
    fun locksUnauthenticatedPackage() {
        assertTrue(
            AppLockDecisionEngine.shouldLockPackage(
                foregroundPackage = "com.whatsapp",
                ownPackageName = ownPkg,
                appLockEnabled = true,
                lockedPackages = locked,
                relockPolicy = RelockPolicy.ONE_MINUTE,
                lastUnlockedAtMillis = null,
                lastScreenOffMillis = 0L,
                nowMillis = 10_000L
            )
        )
    }

    @Test
    fun oneMinuteGraceWindow_unlocksThenRelocks() {
        assertFalse(
            AppLockDecisionEngine.shouldLockPackage(
                foregroundPackage = "com.whatsapp",
                ownPackageName = ownPkg,
                appLockEnabled = true,
                lockedPackages = locked,
                relockPolicy = RelockPolicy.ONE_MINUTE,
                lastUnlockedAtMillis = 10_000L,
                lastScreenOffMillis = 0L,
                nowMillis = 50_000L
            )
        )
        assertTrue(
            AppLockDecisionEngine.shouldLockPackage(
                foregroundPackage = "com.whatsapp",
                ownPackageName = ownPkg,
                appLockEnabled = true,
                lockedPackages = locked,
                relockPolicy = RelockPolicy.ONE_MINUTE,
                lastUnlockedAtMillis = 10_000L,
                lastScreenOffMillis = 0L,
                nowMillis = 70_000L
            )
        )
    }

    @Test
    fun screenOffPolicy_relocksAfterScreenTurnedOff() {
        assertFalse(
            AppLockDecisionEngine.shouldLockPackage(
                foregroundPackage = "com.whatsapp",
                ownPackageName = ownPkg,
                appLockEnabled = true,
                lockedPackages = locked,
                relockPolicy = RelockPolicy.SCREEN_OFF,
                lastUnlockedAtMillis = 20_000L,
                lastScreenOffMillis = 10_000L,
                nowMillis = 900_000L
            )
        )
        assertTrue(
            AppLockDecisionEngine.shouldLockPackage(
                foregroundPackage = "com.whatsapp",
                ownPackageName = ownPkg,
                appLockEnabled = true,
                lockedPackages = locked,
                relockPolicy = RelockPolicy.SCREEN_OFF,
                lastUnlockedAtMillis = 20_000L,
                lastScreenOffMillis = 25_000L,
                nowMillis = 30_000L
            )
        )
    }

    @Test
    fun immediatePolicy_relocksPreviousAppOnSwitch() {
        assertEquals(
            "com.whatsapp",
            AppLockDecisionEngine.packageToRelockOnSwitch(
                previousPackage = "com.whatsapp",
                newPackage = "com.android.launcher",
                ownPackageName = ownPkg,
                relockPolicy = RelockPolicy.IMMEDIATE
            )
        )
        assertNull(
            AppLockDecisionEngine.packageToRelockOnSwitch(
                previousPackage = "com.whatsapp",
                newPackage = ownPkg,
                ownPackageName = ownPkg,
                relockPolicy = RelockPolicy.IMMEDIATE
            )
        )
    }
}
