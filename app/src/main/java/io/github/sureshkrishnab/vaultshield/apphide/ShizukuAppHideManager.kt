package io.github.sureshkrishnab.vaultshield.apphide

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    READY
}

/**
 * Lifecycle-safe manager for Shizuku binder state, permissions, and the
 * [ShizukuAppHideUserService] IPC bridge. Safe on devices without Shizuku and in tests.
 */
class ShizukuAppHideManager(context: Context) {

    private val appContext = context.applicationContext
    private val _status = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val serviceMutex = Mutex()
    @Volatile
    private var service: IAppHideService? = null
    @Volatile
    private var pendingService: CompletableDeferred<IAppHideService?>? = null
    private var listenersRegistered = false

    private val serviceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, ShizukuAppHideUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("apphide")
            .debuggable(false)
            .version(1)
            .tag(USER_SERVICE_TAG)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val stub = if (binder != null && binder.pingBinder()) {
                IAppHideService.Stub.asInterface(binder)
            } else null
            service = stub
            pendingService?.complete(stub)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            pendingService?.complete(null)
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        refreshStatus()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                refreshStatus()
            }
        }

    fun registerListeners() {
        if (listenersRegistered) return
        listenersRegistered = true
        runCatching { Shizuku.addBinderReceivedListenerSticky(binderReceivedListener) }
        runCatching { Shizuku.addBinderDeadListener(binderDeadListener) }
        runCatching { Shizuku.addRequestPermissionResultListener(permissionResultListener) }
        refreshStatus()
    }

    fun unregisterListeners() {
        if (!listenersRegistered) return
        listenersRegistered = false
        runCatching { Shizuku.removeBinderReceivedListener(binderReceivedListener) }
        runCatching { Shizuku.removeBinderDeadListener(binderDeadListener) }
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionResultListener) }
    }

    fun isShizukuInstalled(): Boolean {
        return runCatching {
            appContext.packageManager.getPackageInfo(AppHideDecisionEngine.SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun refreshStatus(): ShizukuStatus {
        val next = when {
            !isShizukuInstalled() && !isBinderAlive() -> ShizukuStatus.NOT_INSTALLED
            !isBinderAlive() -> ShizukuStatus.NOT_RUNNING
            !hasShizukuPermission() -> ShizukuStatus.PERMISSION_REQUIRED
            else -> ShizukuStatus.READY
        }
        _status.value = next
        return next
    }

    private fun isBinderAlive(): Boolean {
        return runCatching { Shizuku.pingBinder() }.getOrDefault(false)
    }

    private fun hasShizukuPermission(): Boolean {
        return runCatching {
            if (Shizuku.isPreV11()) return false
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun requestPermission(): Boolean {
        if (refreshStatus() != ShizukuStatus.PERMISSION_REQUIRED) return false
        return runCatching {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            true
        }.getOrDefault(false)
    }

    fun openShizukuApp(): Boolean {
        val intent = appContext.packageManager
            .getLaunchIntentForPackage(AppHideDecisionEngine.SHIZUKU_PACKAGE)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /** Opens Play Store listing for Shizuku, falling back to the official download page (zero INTERNET permission needed). */
    fun openInstallShizuku(): Boolean {
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            android.net.Uri.parse("market://details?id=${AppHideDecisionEngine.SHIZUKU_PACKAGE}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { appContext.startActivity(marketIntent) }.isSuccess) return true

        val webIntent = Intent(
            Intent.ACTION_VIEW,
            android.net.Uri.parse("https://shizuku.rikka.app/download/")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            appContext.startActivity(webIntent)
            true
        }.getOrDefault(false)
    }

    fun openDeveloperOptions(): Boolean {
        val devIntent = Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            appContext.startActivity(devIntent)
            true
        }.getOrDefault(false)
    }

    fun openAboutPhone(): Boolean {
        val infoIntent = Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            appContext.startActivity(infoIntent)
            true
        }.getOrDefault(false)
    }

    fun openSecuritySettings(): Boolean {
        val secIntent = Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            appContext.startActivity(secIntent)
            true
        }.getOrDefault(false)
    }

    fun getDefaultLauncherPackage(): String? {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return runCatching {
            appContext.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        }.getOrNull()
    }

    suspend fun setAppHidden(packageName: String, hidden: Boolean): Result<Boolean> =
        withContext(Dispatchers.IO) {
            if (hidden && !AppHideDecisionEngine.canHidePackage(
                    packageName = packageName,
                    ownPackageName = appContext.packageName,
                    defaultLauncherPackage = getDefaultLauncherPackage()
                )
            ) {
                return@withContext Result.failure(
                    IllegalArgumentException("This system or essential app cannot be hidden.")
                )
            }
            if (!hidden && !AppHideDecisionEngine.isValidPackageName(packageName)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Invalid package name.")
                )
            }
            val current = refreshStatus()
            if (current != ShizukuStatus.READY) {
                return@withContext Result.failure(
                    IllegalStateException(
                        when (current) {
                            ShizukuStatus.NOT_INSTALLED -> "Shizuku is not installed."
                            ShizukuStatus.NOT_RUNNING -> "Shizuku is not running. Start it via Wireless Debugging."
                            ShizukuStatus.PERMISSION_REQUIRED -> "Grant Shizuku permission first."
                            ShizukuStatus.READY -> ""
                        }
                    )
                )
            }
            val svc = ensureServiceBound() ?: return@withContext Result.failure(
                IllegalStateException("Could not bind Shizuku app-hide service.")
            )
            runCatching { svc.setAppHidden(packageName, hidden) }
                .fold(
                    onSuccess = { ok ->
                        if (ok) Result.success(true)
                        else Result.failure(IllegalStateException("Android rejected hiding/unhiding $packageName."))
                    },
                    onFailure = { err ->
                        service = null
                        Result.failure(err)
                    }
                )
        }

    suspend fun launchApp(packageName: String): Boolean = withContext(Dispatchers.Main) {
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName)
            ?: return@withContext false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            appContext.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    private suspend fun ensureServiceBound(): IAppHideService? = serviceMutex.withLock {
        val existing = service
        if (existing != null && runCatching { existing.asBinder().pingBinder() }.getOrDefault(false)) {
            return existing
        }
        val deferred = CompletableDeferred<IAppHideService?>()
        pendingService = deferred
        val bound = runCatching {
            Shizuku.bindUserService(serviceArgs, connection)
            true
        }.getOrDefault(false)
        if (!bound) {
            pendingService = null
            return null
        }
        return withTimeoutOrNull(SERVICE_BIND_TIMEOUT_MS) {
            deferred.await()
        }.also {
            pendingService = null
        }
    }

    companion object {
        const val SHIZUKU_PERMISSION_REQUEST_CODE = 4207
        private const val USER_SERVICE_TAG = "vaultshield_app_hide_service"
        private const val SERVICE_BIND_TIMEOUT_MS = 6_000L
    }
}
