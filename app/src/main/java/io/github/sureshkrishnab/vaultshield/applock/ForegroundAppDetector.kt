package io.github.sureshkrishnab.vaultshield.applock

import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager

interface ForegroundAppDetector {
    fun getForegroundPackageName(nowMillis: Long = System.currentTimeMillis()): String?
}

/**
 * Directly reuses FocusShield's proven UsageEvents + PowerManager + KeyguardManager detector.
 */
class UsageStatsForegroundAppDetector(
    context: Context
) : ForegroundAppDetector {

    private val appContext = context.applicationContext
    private val usageStatsManager =
        appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
    private val powerManager =
        appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val keyguardManager =
        appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

    @Volatile
    private var lastKnownForegroundPackage: String? = null

    override fun getForegroundPackageName(nowMillis: Long): String? {
        if (!isScreenUnlockedAndInteractive()) {
            return null
        }

        val manager = usageStatsManager ?: return lastKnownForegroundPackage

        return when (val eventResult = queryLatestUsageEvent(manager, nowMillis)) {
            is EventQueryResult.Found -> {
                lastKnownForegroundPackage = eventResult.packageName
                eventResult.packageName
            }
            EventQueryResult.ScreenInactive -> null
            EventQueryResult.NotFound -> {
                val statsPackage = queryRecentUsageStats(manager, nowMillis)
                if (!statsPackage.isNullOrBlank()) {
                    lastKnownForegroundPackage = statsPackage
                    statsPackage
                } else {
                    lastKnownForegroundPackage
                }
            }
        }
    }

    private fun isScreenUnlockedAndInteractive(): Boolean {
        val interactive = runCatching { powerManager?.isInteractive ?: true }.getOrDefault(true)
        if (!interactive) return false
        val locked = runCatching { keyguardManager?.isKeyguardLocked ?: false }.getOrDefault(false)
        return !locked
    }

    private fun queryLatestUsageEvent(
        manager: UsageStatsManager,
        nowMillis: Long
    ): EventQueryResult {
        return runCatching {
            val beginTime = (nowMillis - EVENT_LOOKBACK_MILLIS).coerceAtLeast(0L)
            val usageEvents = manager.queryEvents(beginTime, nowMillis)
                ?: return@runCatching EventQueryResult.NotFound

            val event = UsageEvents.Event()
            var latestTimestamp = Long.MIN_VALUE
            var latestPackage: String? = null
            var screenInactive = false

            while (usageEvents.hasNextEvent()) {
                usageEvents.getNextEvent(event)
                val eventType = event.eventType
                val timestamp = event.timeStamp
                if (timestamp < latestTimestamp) continue

                when (eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        val pkg = event.packageName
                        if (!pkg.isNullOrBlank()) {
                            latestTimestamp = timestamp
                            latestPackage = pkg
                            screenInactive = false
                        }
                    }
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                    UsageEvents.Event.KEYGUARD_SHOWN -> {
                        latestTimestamp = timestamp
                        latestPackage = null
                        screenInactive = true
                    }
                    UsageEvents.Event.SCREEN_INTERACTIVE,
                    UsageEvents.Event.KEYGUARD_HIDDEN -> {
                        latestTimestamp = timestamp
                        screenInactive = false
                    }
                }
            }

            when {
                screenInactive -> EventQueryResult.ScreenInactive
                !latestPackage.isNullOrBlank() -> EventQueryResult.Found(latestPackage)
                else -> EventQueryResult.NotFound
            }
        }.getOrDefault(EventQueryResult.NotFound)
    }

    private fun queryRecentUsageStats(
        manager: UsageStatsManager,
        nowMillis: Long
    ): String? {
        return runCatching {
            val beginTime = (nowMillis - STATS_LOOKBACK_MILLIS).coerceAtLeast(0L)
            val stats = manager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                beginTime,
                nowMillis
            ) ?: return@runCatching null

            stats
                .asSequence()
                .filter { !it.packageName.isNullOrBlank() && it.lastTimeUsed > 0L }
                .maxByOrNull { it.lastTimeUsed }
                ?.packageName
        }.getOrNull()
    }

    private sealed interface EventQueryResult {
        data class Found(val packageName: String) : EventQueryResult
        data object ScreenInactive : EventQueryResult
        data object NotFound : EventQueryResult
    }

    companion object {
        private const val EVENT_LOOKBACK_MILLIS = 60_000L
        private const val STATS_LOOKBACK_MILLIS = 10 * 60_000L
    }
}
