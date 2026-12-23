package io.github.sureshkrishnab.vaultshield.applock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.sureshkrishnab.vaultshield.MainActivity
import io.github.sureshkrishnab.vaultshield.R
import io.github.sureshkrishnab.vaultshield.VaultShieldApplication
import io.github.sureshkrishnab.vaultshield.data.local.RelockPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Battery-smart specialUse foreground service that polls UsageStatsManager every 500ms
 * while the screen is ON and immediately pauses polling on ACTION_SCREEN_OFF.
 */
class AppLockMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var detector: ForegroundAppDetector
    private var pollingJob: Job? = null
    private var screenReceiver: ScreenStateReceiver? = null

    @Volatile
    private var isScreenInteractive: Boolean = true

    @Volatile
    private var lastScreenOffMillis: Long = 0L

    @Volatile
    private var lastObservedPackage: String? = null

    @Volatile
    private var lastOverlayLaunchMillis: Long = 0L

    override fun onCreate() {
        super.onCreate()
        detector = UsageStatsForegroundAppDetector(this)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive = runCatching { pm?.isInteractive ?: true }.getOrDefault(true)
        registerScreenReceiver()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (isScreenInteractive) {
            startPolling()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopPolling()
        unregisterScreenReceiver()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = serviceScope.launch {
            val app = application as VaultShieldApplication
            while (isActive && isScreenInteractive) {
                val now = System.currentTimeMillis()
                val prefs = runCatching { app.prefsStore.prefsFlow.first() }.getOrNull()
                val needsAppLock = prefs != null && prefs.appLockEnabled && prefs.lockedPackagesSnapshot.isNotEmpty()
                val needsAutoRehide = prefs != null && prefs.autoRehideHiddenApps && prefs.temporarilyUnhiddenPackages.isNotEmpty()
                if (prefs != null && (needsAppLock || needsAutoRehide)) {
                    val fgPkg = detector.getForegroundPackageName(now)
                    if (needsAutoRehide) {
                        val toRehide = io.github.sureshkrishnab.vaultshield.apphide.AppHideDecisionEngine.packagesToRehide(
                            temporarilyUnhidden = prefs.temporarilyUnhiddenPackages,
                            foregroundPackage = fgPkg,
                            ownPackageName = packageName,
                            autoRehideEnabled = prefs.autoRehideHiddenApps,
                            nowMillis = now
                        )
                        if (toRehide.isNotEmpty()) {
                            app.rehidePackages(toRehide)
                        }
                    }
                    if (needsAppLock) {
                        val toRelock = AppLockDecisionEngine.packageToRelockOnSwitch(
                            previousPackage = lastObservedPackage,
                            newPackage = fgPkg,
                            ownPackageName = packageName,
                            relockPolicy = prefs.relockPolicy
                        )
                        if (toRelock != null) {
                            unlockedTimestamps.remove(toRelock)
                        }
                        if (!fgPkg.isNullOrBlank()) {
                            lastObservedPackage = fgPkg
                        }

                        val shouldLock = AppLockDecisionEngine.shouldLockPackage(
                            foregroundPackage = fgPkg,
                            ownPackageName = packageName,
                            appLockEnabled = prefs.appLockEnabled,
                            lockedPackages = prefs.lockedPackagesSnapshot,
                            relockPolicy = prefs.relockPolicy,
                            lastUnlockedAtMillis = fgPkg?.let { unlockedTimestamps[it] },
                            lastScreenOffMillis = maxOf(lastScreenOffMillis, prefs.lastScreenOffMillis),
                            nowMillis = now
                        )
                        if (shouldLock && fgPkg != null && (now - lastOverlayLaunchMillis) > OVERLAY_DEBOUNCE_MILLIS) {
                            lastOverlayLaunchMillis = now
                            launchLockOverlay(fgPkg)
                        }
                    }
                } else {
                    delay(IDLE_POLL_INTERVAL_MILLIS)
                    continue
                }
                delay(POLL_INTERVAL_MILLIS)
            }
        }
    }

    private fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    private fun launchLockOverlay(targetPackage: String) {
        val overlayIntent = Intent(this, AppLockOverlayActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            putExtra(AppLockOverlayActivity.EXTRA_TARGET_PACKAGE, targetPackage)
        }
        runCatching { startActivity(overlayIntent) }
    }

    private fun registerScreenReceiver() {
        val receiver = ScreenStateReceiver(
            onScreenOff = { timestamp ->
                isScreenInteractive = false
                lastScreenOffMillis = timestamp
                stopPolling()
                val app = application as VaultShieldApplication
                serviceScope.launch {
                    runCatching {
                        app.prefsStore.update { current ->
                            if (current.relockPolicy == RelockPolicy.SCREEN_OFF) {
                                unlockedTimestamps.clear()
                            }
                            current.copy(lastScreenOffMillis = timestamp)
                        }
                        val prefs = app.prefsStore.prefsFlow.first()
                        if (prefs.autoRehideHiddenApps && prefs.temporarilyUnhiddenPackages.isNotEmpty()) {
                            app.rehidePackages(prefs.temporarilyUnhiddenPackages.keys.toList())
                        }
                    }
                }
            },
            onScreenOn = {
                isScreenInteractive = true
                startPolling()
            }
        )
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, filter)
        }
        screenReceiver = receiver
    }

    private fun unregisterScreenReceiver() {
        screenReceiver?.let { runCatching { unregisterReceiver(it) } }
        screenReceiver = null
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_protection),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(getString(R.string.notification_protection_title))
            .setContentText(getString(R.string.notification_protection_text))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "vaultshield_app_lock"
        private const val NOTIFICATION_ID = 4101
        private const val POLL_INTERVAL_MILLIS = 500L
        private const val IDLE_POLL_INTERVAL_MILLIS = 1500L
        private const val OVERLAY_DEBOUNCE_MILLIS = 700L
        const val ACTION_START = "io.github.sureshkrishnab.vaultshield.action.START_APP_LOCK"
        const val ACTION_STOP = "io.github.sureshkrishnab.vaultshield.action.STOP_APP_LOCK"

        private val unlockedTimestamps = ConcurrentHashMap<String, Long>()

        fun markAppUnlocked(packageName: String, timestampMillis: Long = System.currentTimeMillis()) {
            unlockedTimestamps[packageName] = timestampMillis
        }

        fun clearAllUnlocks() {
            unlockedTimestamps.clear()
        }

        fun start(context: Context) {
            val intent = Intent(context, AppLockMonitorService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AppLockMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
