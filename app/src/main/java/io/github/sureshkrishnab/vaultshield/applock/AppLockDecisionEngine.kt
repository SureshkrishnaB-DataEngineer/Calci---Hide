package io.github.sureshkrishnab.vaultshield.applock

import io.github.sureshkrishnab.vaultshield.data.local.RelockPolicy

/**
 * Pure Kotlin decision engine for the real-time App Locker.
 * Zero Android UI imports so every policy and edge case is unit-testable.
 */
object AppLockDecisionEngine {

    fun shouldLockPackage(
        foregroundPackage: String?,
        ownPackageName: String,
        appLockEnabled: Boolean,
        lockedPackages: Set<String>,
        relockPolicy: RelockPolicy,
        lastUnlockedAtMillis: Long?,
        lastScreenOffMillis: Long,
        nowMillis: Long,
        exemptPackages: Set<String> = emptySet()
    ): Boolean {
        if (!appLockEnabled) return false
        if (foregroundPackage.isNullOrBlank()) return false
        if (foregroundPackage == ownPackageName) return false
        if (foregroundPackage in exemptPackages) return false
        if (foregroundPackage !in lockedPackages) return false

        val unlockedAt = lastUnlockedAtMillis ?: return true
        if (unlockedAt <= 0L) return true

        return when (relockPolicy) {
            RelockPolicy.IMMEDIATE -> false // Relocked explicitly as soon as user leaves the app
            RelockPolicy.SCREEN_OFF -> unlockedAt < lastScreenOffMillis
            RelockPolicy.ONE_MINUTE,
            RelockPolicy.FIVE_MINUTES -> (nowMillis - unlockedAt) >= relockPolicy.graceMillis
        }
    }

    /**
     * When the foreground app switches away from a previously unlocked app under IMMEDIATE policy,
     * returns the package whose unlock grace token should be cleared.
     */
    fun packageToRelockOnSwitch(
        previousPackage: String?,
        newPackage: String?,
        ownPackageName: String,
        relockPolicy: RelockPolicy
    ): String? {
        if (relockPolicy != RelockPolicy.IMMEDIATE) return null
        if (previousPackage.isNullOrBlank()) return null
        if (newPackage == ownPackageName) return null // overlay itself is launching
        if (previousPackage == newPackage) return null
        return previousPackage
    }
}
