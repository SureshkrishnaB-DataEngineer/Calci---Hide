package io.github.sureshkrishnab.vaultshield.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * Monotonic, reboot-aware lockout timer combining `elapsedRealtime()` and `BOOT_COUNT`.
 * Prevents bypassing a lockout by changing the system wall-clock date or rebooting (S6).
 */
object LockoutClock {

    data class LockoutState(
        val lockoutRemainingDurationMs: Long,
        val lockoutStartedElapsedMs: Long,
        val lockoutBootCount: Int
    )

    fun currentBootCount(context: Context): Int {
        return runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)
    }

    fun currentElapsedMs(): Long = SystemClock.elapsedRealtime()

    fun remainingMillis(
        lockoutDurationMs: Long,
        lockoutStartedElapsedMs: Long,
        lockoutBootCount: Int,
        nowElapsedMs: Long,
        nowBootCount: Int
    ): Long {
        if (lockoutDurationMs <= 0L) return 0L
        // If device rebooted during an active lockout, enforce the full remaining penalty
        // rather than letting a reboot clear or shorten elapsedRealtime().
        if (nowBootCount != lockoutBootCount) {
            return (lockoutDurationMs - nowElapsedMs).coerceAtLeast(0L)
        }
        val elapsed = (nowElapsedMs - lockoutStartedElapsedMs).coerceAtLeast(0L)
        return (lockoutDurationMs - elapsed).coerceAtLeast(0L)
    }

    fun createLockout(
        durationMs: Long,
        nowElapsedMs: Long = currentElapsedMs(),
        bootCount: Int
    ): LockoutState {
        return LockoutState(
            lockoutRemainingDurationMs = durationMs,
            lockoutStartedElapsedMs = nowElapsedMs,
            lockoutBootCount = bootCount
        )
    }
}
