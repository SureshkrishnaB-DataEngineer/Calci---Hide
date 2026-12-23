package io.github.sureshkrishnab.vaultshield.security

import org.junit.Assert.assertEquals
import org.junit.Test

class LockoutClockTest {

    @Test
    fun remainingMillis_countsDownMonotonically() {
        val state = LockoutClock.createLockout(durationMs = 30_000L, nowElapsedMs = 10_000L, bootCount = 5)
        assertEquals(30_000L, LockoutClock.remainingMillis(state.lockoutRemainingDurationMs, state.lockoutStartedElapsedMs, state.lockoutBootCount, 10_000L, 5))
        assertEquals(20_000L, LockoutClock.remainingMillis(state.lockoutRemainingDurationMs, state.lockoutStartedElapsedMs, state.lockoutBootCount, 20_000L, 5))
        assertEquals(0L, LockoutClock.remainingMillis(state.lockoutRemainingDurationMs, state.lockoutStartedElapsedMs, state.lockoutBootCount, 45_000L, 5))
    }

    @Test
    fun remainingMillis_acrossReboot_enforcesFullPenaltyAfterBoot() {
        val state = LockoutClock.createLockout(durationMs = 60_000L, nowElapsedMs = 500_000L, bootCount = 7)
        // After reboot, bootCount incremented and elapsedRealtime reset to 5s
        assertEquals(55_000L, LockoutClock.remainingMillis(state.lockoutRemainingDurationMs, state.lockoutStartedElapsedMs, state.lockoutBootCount, 5_000L, 8))
        assertEquals(0L, LockoutClock.remainingMillis(state.lockoutRemainingDurationMs, state.lockoutStartedElapsedMs, state.lockoutBootCount, 65_000L, 8))
    }

    @Test
    fun remainingMillis_zeroDuration_returnsZero() {
        assertEquals(0L, LockoutClock.remainingMillis(0L, 1000L, 1, 1500L, 1))
    }
}
