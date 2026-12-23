package io.github.sureshkrishnab.vaultshield

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sureshkrishnab.vaultshield.applock.AppLockMonitorService
import io.github.sureshkrishnab.vaultshield.data.backup.EncryptedBackupManager
import io.github.sureshkrishnab.vaultshield.data.local.IntruderLogEntity
import io.github.sureshkrishnab.vaultshield.data.local.LockType
import io.github.sureshkrishnab.vaultshield.data.local.LockedAppEntity
import io.github.sureshkrishnab.vaultshield.data.local.PendingIntruderLog
import io.github.sureshkrishnab.vaultshield.data.local.SecretNoteEntity
import io.github.sureshkrishnab.vaultshield.data.local.ThemeMode
import io.github.sureshkrishnab.vaultshield.data.local.VaultDatabase
import io.github.sureshkrishnab.vaultshield.data.local.VaultFolderEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultItemEntity
import io.github.sureshkrishnab.vaultshield.data.local.VaultPrefsData
import io.github.sureshkrishnab.vaultshield.disguise.AppIconSwitcher
import io.github.sureshkrishnab.vaultshield.permissions.VaultPermissionChecker
import io.github.sureshkrishnab.vaultshield.security.PinHasher
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import io.github.sureshkrishnab.vaultshield.ui.applock.AppLockScreen
import io.github.sureshkrishnab.vaultshield.ui.calculator.CalculatorGateScreen
import io.github.sureshkrishnab.vaultshield.ui.calllock.CallLockScreen
import io.github.sureshkrishnab.vaultshield.ui.settings.PermissionAction
import io.github.sureshkrishnab.vaultshield.ui.settings.SettingsScreen
import io.github.sureshkrishnab.vaultshield.ui.theme.VaultShieldTheme
import io.github.sureshkrishnab.vaultshield.ui.vault.VaultScreen
import io.github.sureshkrishnab.vaultshield.vault.MediaImportWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64

class MainActivity : AppCompatActivity() {

    private var permissionRefreshTick by mutableIntStateOf(0)
    private var suppressNextAutoLock: Boolean = false
    private val importScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val phoneStateLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionRefreshTick++ }

    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionRefreshTick++ }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionRefreshTick++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Strict screenshot and Recents thumbnail blocking on calculator & vault screens
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        val app = application as VaultShieldApplication

        setContent {
            val prefs by app.prefsStore.prefsFlow.collectAsState(initial = VaultPrefsData())
            val vaultMode by app.sessionLockManager.vaultMode.collectAsState()
            val scope = rememberCoroutineScope()

            var activeDb by remember { mutableStateOf<VaultDatabase?>(null) }
            var selectedTab by remember { mutableIntStateOf(0) }
            var statusHint by remember { mutableStateOf<String?>(null) }
            var backupStatusMessage by remember { mutableStateOf<String?>(null) }
            var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

            val permissionsState = remember(permissionRefreshTick) {
                VaultPermissionChecker.check(this@MainActivity)
            }

            LaunchedEffect(prefs.lockoutUntilMillis) {
                while (prefs.lockoutUntilMillis > System.currentTimeMillis()) {
                    nowMillis = System.currentTimeMillis()
                    delay(500L)
                }
                nowMillis = System.currentTimeMillis()
            }

            VaultShieldTheme(themeMode = prefs.themeMode) {
                if (vaultMode == VaultMode.LOCKED || activeDb == null) {
                    val lockoutSec = ((prefs.lockoutUntilMillis - nowMillis) / 1000L).coerceAtLeast(0L)
                    CalculatorGateScreen(
                        isSetupComplete = prefs.isSetupComplete,
                        lockoutRemainingSeconds = lockoutSec,
                        statusHint = statusHint,
                        onCompleteInitialSetup = { masterPin, decoyPin, recoveryKey ->
                            scope.launch(Dispatchers.IO) {
                                val masterHash = PinHasher.hashSecret(masterPin)
                                val decoyHash = decoyPin?.let { PinHasher.hashSecret(it) }
                                val recoveryHash = PinHasher.hashSecret(PinHasher.normalizeRecoveryKey(recoveryKey))
                                val realRaw = app.keyHierarchyManager.generateDatabasePassphrase()
                                val decoyRaw = app.keyHierarchyManager.generateDatabasePassphrase()
                                val wrappedReal = Base64.getEncoder().encodeToString(
                                    app.keyHierarchyManager.wrapPassphrase(realRaw, REAL_KEY_AAD)
                                )
                                val wrappedDecoy = Base64.getEncoder().encodeToString(
                                    app.keyHierarchyManager.wrapPassphrase(decoyRaw, DECOY_KEY_AAD)
                                )
                                realRaw.fill(0)
                                decoyRaw.fill(0)

                                app.prefsStore.update {
                                    it.copy(
                                        isSetupComplete = true,
                                        primaryPinHash = masterHash.hashBase64,
                                        primaryPinSalt = masterHash.saltBase64,
                                        primaryPinIterations = masterHash.iterations,
                                        decoyPinHash = decoyHash?.hashBase64.orEmpty(),
                                        decoyPinSalt = decoyHash?.saltBase64.orEmpty(),
                                        decoyPinIterations = decoyHash?.iterations ?: PinHasher.ITERATIONS,
                                        recoveryKeyHash = recoveryHash.hashBase64,
                                        recoveryKeySalt = recoveryHash.saltBase64,
                                        recoveryKeyIterations = recoveryHash.iterations,
                                        wrappedRealDbKeyBase64 = wrappedReal,
                                        wrappedDecoyDbKeyBase64 = wrappedDecoy,
                                        failedAttempts = 0,
                                        lockoutUntilMillis = 0L
                                    )
                                }
                            }
                        },
                        onRecoverWithKey = { rawKey, newPin ->
                            scope.launch(Dispatchers.IO) {
                                val normalized = PinHasher.normalizeRecoveryKey(rawKey)
                                val ok = PinHasher.verifySecret(
                                    normalized,
                                    PinHasher.PinHashRecord(
                                        prefs.recoveryKeyHash,
                                        prefs.recoveryKeySalt,
                                        prefs.recoveryKeyIterations
                                    )
                                )
                                if (ok) {
                                    val newHash = PinHasher.hashSecret(newPin)
                                    app.prefsStore.update {
                                        it.copy(
                                            primaryPinHash = newHash.hashBase64,
                                            primaryPinSalt = newHash.saltBase64,
                                            primaryPinIterations = newHash.iterations,
                                            failedAttempts = 0,
                                            lockoutUntilMillis = 0L
                                        )
                                    }
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(this@MainActivity, "Master PIN reset", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(this@MainActivity, "Invalid recovery key", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        onEqualsCandidatePin = { candidate ->
                            if (prefs.lockoutUntilMillis > System.currentTimeMillis()) return@CalculatorGateScreen
                            scope.launch(Dispatchers.IO) {
                                val isReal = PinHasher.verifySecret(
                                    candidate,
                                    PinHasher.PinHashRecord(
                                        prefs.primaryPinHash,
                                        prefs.primaryPinSalt,
                                        prefs.primaryPinIterations
                                    )
                                )
                                val isDecoy = !isReal && prefs.decoyPinHash.isNotBlank() &&
                                    PinHasher.verifySecret(
                                        candidate,
                                        PinHasher.PinHashRecord(
                                            prefs.decoyPinHash,
                                            prefs.decoyPinSalt,
                                            prefs.decoyPinIterations
                                        )
                                    )

                                when {
                                    isReal || isDecoy -> {
                                        val mode = if (isReal) VaultMode.REAL else VaultMode.DECOY
                                        val wrapped = if (isReal) prefs.wrappedRealDbKeyBase64 else prefs.wrappedDecoyDbKeyBase64
                                        val aad = if (isReal) REAL_KEY_AAD else DECOY_KEY_AAD
                                        val rawPassphrase = app.keyHierarchyManager.unwrapPassphrase(
                                            Base64.getDecoder().decode(wrapped),
                                            aad
                                        )
                                        val openedDb = try {
                                            app.openVault(mode, rawPassphrase)
                                        } finally {
                                            rawPassphrase.fill(0)
                                        }
                                        // Only flush encrypted queues into the REAL vault (plausible deniability for Decoy)
                                        if (mode == VaultMode.REAL &&
                                            (prefs.pendingIntruderLogs.isNotEmpty() || prefs.pendingImports.isNotEmpty())
                                        ) {
                                            val latest = app.prefsStore.prefsFlow.first()
                                            for (log in latest.pendingIntruderLogs) {
                                                openedDb.intruderLogDao().insert(
                                                    IntruderLogEntity(
                                                        timestampMillis = log.timestampMillis,
                                                        targetSurface = log.targetSurface,
                                                        failedAttempts = log.failedAttempts,
                                                        photoBlobName = log.photoBlobName
                                                    )
                                                )
                                            }
                                            for (imp in latest.pendingImports) {
                                                openedDb.vaultItemDao().insert(
                                                    VaultItemEntity(
                                                        folderId = imp.folderId,
                                                        mediaType = imp.mediaType,
                                                        originalName = imp.originalName,
                                                        mimeType = imp.mimeType,
                                                        blobFileName = imp.blobFileName,
                                                        thumbFileName = imp.thumbFileName,
                                                        sizeBytes = imp.sizeBytes,
                                                        durationMillis = imp.durationMillis,
                                                        addedAtMillis = imp.addedAtMillis
                                                    )
                                                )
                                            }
                                        }
                                        app.prefsStore.update {
                                            it.copy(
                                                failedAttempts = 0,
                                                lockoutUntilMillis = 0L,
                                                pendingIntruderLogs = if (mode == VaultMode.REAL) emptyList() else it.pendingIntruderLogs,
                                                pendingImports = if (mode == VaultMode.REAL) emptyList() else it.pendingImports
                                            )
                                        }
                                        withContext(Dispatchers.Main) {
                                            activeDb = openedDb
                                            selectedTab = 0
                                            statusHint = null
                                        }
                                    }
                                    else -> {
                                        val nextFails = prefs.failedAttempts + 1
                                        val lockoutMs = PinHasher.calculateLockoutDurationMillis(nextFails)
                                        val lockoutUntil = if (lockoutMs > 0L) System.currentTimeMillis() + lockoutMs else 0L
                                        app.prefsStore.update {
                                            it.copy(failedAttempts = nextFails, lockoutUntilMillis = lockoutUntil)
                                        }
                                        if (prefs.intruderSelfieEnabled && PinHasher.shouldCaptureIntruderSelfie(nextFails)) {
                                            withContext(Dispatchers.Main) {
                                                app.intruderCameraCapture.captureEncryptedSelfie(this@MainActivity) { blob ->
                                                    val nowTs = System.currentTimeMillis()
                                                    importScope.launch {
                                                        app.prefsStore.update { curr ->
                                                            curr.copy(
                                                                pendingIntruderLogs = curr.pendingIntruderLogs +
                                                                    PendingIntruderLog(
                                                                        timestampMillis = nowTs,
                                                                        targetSurface = "CalculatorGate",
                                                                        failedAttempts = nextFails,
                                                                        photoBlobName = blob
                                                                    )
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    )
                } else {
                    val db = activeDb!!
                    val activeItems by remember(db) { db.vaultItemDao().observeActiveItems() }
                        .collectAsState(initial = emptyList())
                    val trashedItems by remember(db) { db.vaultItemDao().observeTrashedItems() }
                        .collectAsState(initial = emptyList())
                    val notes by remember(db) { db.secretNoteDao().observeAll() }
                        .collectAsState(initial = emptyList())
                    val folders by remember(db) { db.vaultFolderDao().observeAll() }
                        .collectAsState(initial = emptyList())
                    val lockedPkgList by remember(db) { db.lockedAppDao().observeLockedPackageNames() }
                        .collectAsState(initial = emptyList())
                    val intruderLogs by remember(db) { db.intruderLogDao().observeAll() }
                        .collectAsState(initial = emptyList())

                    Scaffold(
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                                    label = { Text("Vault") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    icon = { Icon(Icons.Default.Lock, contentDescription = null) },
                                    label = { Text("App Lock") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    icon = { Icon(Icons.Default.Call, contentDescription = null) },
                                    label = { Text("Call Lock") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 3,
                                    onClick = { selectedTab = 3 },
                                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                    label = { Text("Settings") }
                                )
                            }
                        }
                    ) { padding ->
                        Box(modifier = Modifier.padding(padding)) {
                            when (selectedTab) {
                                0 -> VaultScreen(
                                    vaultMode = vaultMode,
                                    activeItems = activeItems,
                                    trashedItems = trashedItems,
                                    notes = notes,
                                    folders = folders,
                                    imageLoader = app.zeroLeakImageLoader,
                                    blobsDir = app.blobsDir,
                                    streamCipher = app.streamCipher,
                                    onImportUris = { uris, folderId, onDeleteIntent ->
                                        if (onDeleteIntent == null) {
                                            MediaImportWorker.enqueue(this@MainActivity, uris, folderId)
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Encrypting ${uris.size} file(s) in background…",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            importScope.launch {
                                                val importedUris = mutableListOf<android.net.Uri>()
                                                for (uri in uris) {
                                                    runCatching {
                                                        val out = app.mediaImportManager.importUri(uri, db.vaultItemDao(), folderId)
                                                        if (out.canRequestDelete) importedUris += out.sourceUri
                                                    }
                                                }
                                                withContext(Dispatchers.Main) {
                                                    if (importedUris.isNotEmpty()) {
                                                        app.mediaImportManager.createDeleteRequestIntent(importedUris)?.let(onDeleteIntent)
                                                    }
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        "Encrypted ${uris.size} item(s)",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        }
                                    },
                                    onBeforeExternalLaunch = { suppressNextAutoLock = true },
                                    onMoveToTrash = { item ->
                                        scope.launch(Dispatchers.IO) {
                                            db.vaultItemDao().setTrashedAt(item.id, System.currentTimeMillis())
                                        }
                                    },
                                    onRestoreFromTrash = { item ->
                                        scope.launch(Dispatchers.IO) {
                                            db.vaultItemDao().setTrashedAt(item.id, null)
                                        }
                                    },
                                    onDeletePermanently = { item ->
                                        scope.launch(Dispatchers.IO) {
                                            File(app.blobsDir, item.blobFileName).delete()
                                            item.thumbFileName?.let { File(app.blobsDir, it).delete() }
                                            db.vaultItemDao().deleteById(item.id)
                                        }
                                    },
                                    onUnhideItem = { item ->
                                        scope.launch {
                                            val res = runCatching {
                                                app.mediaExportManager.unhideToMediaStore(item, db.vaultItemDao())
                                            }.getOrNull()
                                            Toast.makeText(
                                                this@MainActivity,
                                                if (res != null) "Unhidden to device storage" else "Failed to unhide",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    onSaveNote = { id, title, body ->
                                        scope.launch(Dispatchers.IO) {
                                            db.secretNoteDao().upsert(
                                                SecretNoteEntity(
                                                    id = id,
                                                    title = title,
                                                    body = body,
                                                    updatedAtMillis = System.currentTimeMillis()
                                                )
                                            )
                                        }
                                    },
                                    onDeleteNote = { note ->
                                        scope.launch(Dispatchers.IO) { db.secretNoteDao().delete(note) }
                                    },
                                    onCreateFolder = { name ->
                                        scope.launch(Dispatchers.IO) {
                                            db.vaultFolderDao().insert(VaultFolderEntity(name = name))
                                        }
                                    },
                                    onDeleteFolder = { folder ->
                                        scope.launch(Dispatchers.IO) { db.vaultFolderDao().delete(folder) }
                                    }
                                )

                                1 -> AppLockScreen(
                                    appLockEnabled = prefs.appLockEnabled,
                                    relockPolicy = prefs.relockPolicy,
                                    lockedPackages = lockedPkgList.toSet(),
                                    permissionsState = permissionsState,
                                    onToggleAppLockEnabled = { enabled ->
                                        scope.launch {
                                            app.prefsStore.update {
                                                it.copy(
                                                    appLockEnabled = enabled,
                                                    lockedPackagesSnapshot = lockedPkgList.toSet()
                                                )
                                            }
                                            if (enabled && lockedPkgList.isNotEmpty() && VaultPermissionChecker.check(this@MainActivity).isAppLockReady) {
                                                AppLockMonitorService.start(this@MainActivity)
                                            } else {
                                                AppLockMonitorService.stop(this@MainActivity)
                                            }
                                        }
                                    },
                                    onSelectRelockPolicy = { policy ->
                                        scope.launch { app.prefsStore.update { it.copy(relockPolicy = policy) } }
                                    },
                                    onTogglePackageLocked = { pkg, locked ->
                                        scope.launch(Dispatchers.IO) {
                                            if (locked) {
                                                db.lockedAppDao().upsert(LockedAppEntity(pkg, isLocked = true))
                                            } else {
                                                db.lockedAppDao().deleteByPackage(pkg)
                                            }
                                            val updated = db.lockedAppDao().getLockedPackageNames().toSet()
                                            app.prefsStore.update { it.copy(lockedPackagesSnapshot = updated) }
                                            if (prefs.appLockEnabled && updated.isNotEmpty() && VaultPermissionChecker.check(this@MainActivity).isAppLockReady) {
                                                withContext(Dispatchers.Main) { AppLockMonitorService.start(this@MainActivity) }
                                            } else if (updated.isEmpty()) {
                                                withContext(Dispatchers.Main) { AppLockMonitorService.stop(this@MainActivity) }
                                            }
                                        }
                                    },
                                    onOpenPermissions = { selectedTab = 3 }
                                )

                                2 -> CallLockScreen(
                                    callLockEnabled = prefs.callLockEnabled,
                                    permissionsState = permissionsState,
                                    onToggleCallLock = { enabled ->
                                        scope.launch { app.prefsStore.update { it.copy(callLockEnabled = enabled) } }
                                    },
                                    onRequestPhoneStatePermission = {
                                        suppressNextAutoLock = true
                                        phoneStateLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                                    },
                                    onOpenOverlaySettings = {
                                        suppressNextAutoLock = true
                                        runCatching { startActivity(VaultPermissionChecker.overlaySettingsIntent(this@MainActivity)) }
                                    }
                                )

                                3 -> SettingsScreen(
                                    prefs = prefs,
                                    permissionsState = permissionsState,
                                    intruderLogs = intruderLogs,
                                    backupStatusMessage = backupStatusMessage,
                                    imageLoader = app.zeroLeakImageLoader,
                                    onBeforeExternalLaunch = { suppressNextAutoLock = true },
                                    onSelectDisguiseAlias = { alias ->
                                        scope.launch {
                                            app.prefsStore.update { it.copy(activeDisguiseAlias = alias) }
                                            AppIconSwitcher.applyAlias(this@MainActivity, alias)
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Icon switched to ${alias.displayName}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    onSelectThemeMode = { mode ->
                                        scope.launch { app.prefsStore.update { it.copy(themeMode = mode) } }
                                    },
                                    onToggleBiometric = { enabled ->
                                        scope.launch { app.prefsStore.update { it.copy(biometricEnabled = enabled) } }
                                    },
                                    onToggleIntruderSelfie = { enabled ->
                                        scope.launch {
                                            if (enabled && !permissionsState.hasCameraPermission) {
                                                suppressNextAutoLock = true
                                                cameraLauncher.launch(Manifest.permission.CAMERA)
                                            }
                                            app.prefsStore.update { it.copy(intruderSelfieEnabled = enabled) }
                                        }
                                    },
                                    onSetDecoyPin = { decoyPin ->
                                        scope.launch(Dispatchers.IO) {
                                            val hash = PinHasher.hashSecret(decoyPin)
                                            app.prefsStore.update {
                                                it.copy(
                                                    decoyPinHash = hash.hashBase64,
                                                    decoyPinSalt = hash.saltBase64,
                                                    decoyPinIterations = hash.iterations
                                                )
                                            }
                                            withContext(Dispatchers.Main) {
                                                Toast.makeText(this@MainActivity, "Decoy PIN saved", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onSetPattern = { seq ->
                                        scope.launch(Dispatchers.IO) {
                                            val hash = PinHasher.hashSecret(seq)
                                            app.prefsStore.update {
                                                it.copy(
                                                    patternHash = hash.hashBase64,
                                                    patternSalt = hash.saltBase64,
                                                    patternIterations = hash.iterations,
                                                    lockType = LockType.PATTERN
                                                )
                                            }
                                            withContext(Dispatchers.Main) {
                                                Toast.makeText(this@MainActivity, "Pattern sequence updated", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onClearIntruderLogs = {
                                        scope.launch(Dispatchers.IO) { db.intruderLogDao().clearAll() }
                                    },
                                    onExportBackup = { uri, passphrase ->
                                        scope.launch(Dispatchers.IO) {
                                            val result = runCatching {
                                                val allFolders = db.vaultFolderDao().getAll()
                                                val allItems = db.vaultItemDao().getAll()
                                                val allNotes = db.secretNoteDao().getAll()
                                                contentResolver.openOutputStream(uri)?.use { out ->
                                                    EncryptedBackupManager.exportBackup(
                                                        passphrase = passphrase,
                                                        outputStream = out,
                                                        folders = allFolders,
                                                        items = allItems,
                                                        notes = allNotes,
                                                        blobsDir = app.blobsDir,
                                                        streamCipher = app.streamCipher
                                                    )
                                                } ?: error("Cannot open backup destination.")
                                            }
                                            withContext(Dispatchers.Main) {
                                                backupStatusMessage = if (result.isSuccess) {
                                                    "Encrypted .pvault backup exported successfully."
                                                } else {
                                                    "Backup failed: ${result.exceptionOrNull()?.message}"
                                                }
                                            }
                                        }
                                    },
                                    onImportBackup = { uri, passphrase ->
                                        scope.launch(Dispatchers.IO) {
                                            val result = runCatching {
                                                val parsed = contentResolver.openInputStream(uri)?.use { input ->
                                                    EncryptedBackupManager.importToStaging(
                                                        passphrase = passphrase,
                                                        inputStream = input,
                                                        cacheParentDir = cacheDir
                                                    ) { blobName, stream, dest ->
                                                        app.streamCipher.encryptStream(stream, dest, blobName)
                                                    }
                                                } ?: error("Cannot read backup file.")

                                                EncryptedBackupManager.commitStagedBlobs(parsed, app.blobsDir)
                                                val folderMap = mutableMapOf<Long, Long>()
                                                for (f in parsed.manifest.folders) {
                                                    val newId = db.vaultFolderDao().insert(
                                                        VaultFolderEntity(name = f.name, createdAtMillis = f.createdAtMillis)
                                                    )
                                                    folderMap[f.id] = newId
                                                }
                                                for (i in parsed.manifest.items) {
                                                    db.vaultItemDao().insert(
                                                        VaultItemEntity(
                                                            folderId = i.folderId?.let { folderMap[it] },
                                                            mediaType = i.mediaType,
                                                            originalName = i.originalName,
                                                            mimeType = i.mimeType,
                                                            blobFileName = i.blobFileName,
                                                            sizeBytes = i.sizeBytes,
                                                            durationMillis = i.durationMillis,
                                                            addedAtMillis = i.addedAtMillis,
                                                            trashedAtMillis = i.trashedAtMillis
                                                        )
                                                    )
                                                }
                                                for (n in parsed.manifest.notes) {
                                                    db.secretNoteDao().upsert(
                                                        SecretNoteEntity(title = n.title, body = n.body, updatedAtMillis = n.updatedAtMillis)
                                                    )
                                                }
                                                parsed.manifest.items.size
                                            }
                                            withContext(Dispatchers.Main) {
                                                backupStatusMessage = if (result.isSuccess) {
                                                    "Restored ${result.getOrDefault(0)} item(s) safely."
                                                } else {
                                                    "Restore failed: ${result.exceptionOrNull()?.message}"
                                                }
                                            }
                                        }
                                    },
                                    onRequestPermissionsAction = { action ->
                                        suppressNextAutoLock = true
                                        when (action) {
                                            PermissionAction.USAGE_ACCESS -> runCatching {
                                                startActivity(VaultPermissionChecker.usageAccessIntent())
                                            }
                                            PermissionAction.OVERLAY -> runCatching {
                                                startActivity(VaultPermissionChecker.overlaySettingsIntent(this@MainActivity))
                                            }
                                            PermissionAction.PHONE_STATE -> phoneStateLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                                            PermissionAction.NOTIFICATIONS -> {
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                } else {
                                                    runCatching {
                                                        startActivity(VaultPermissionChecker.notificationSettingsIntent(this@MainActivity))
                                                    }
                                                }
                                            }
                                            PermissionAction.BATTERY -> runCatching {
                                                startActivity(VaultPermissionChecker.ignoreBatteryOptimizationIntent(this@MainActivity))
                                            }
                                        }
                                    },
                                    onLockVaultNow = {
                                        app.lockVault()
                                        activeDb = null
                                        backupStatusMessage = null
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        suppressNextAutoLock = false
        permissionRefreshTick++
    }

    override fun onStop() {
        super.onStop()
        if (suppressNextAutoLock) {
            return
        }
        // Auto-lock and zeroize DB passphrases from RAM when leaving the app (skipping config changes)
        if (!isChangingConfigurations) {
            (application as VaultShieldApplication).lockVault()
        }
    }

    companion object {
        private val REAL_KEY_AAD = "vault_real_db_key".toByteArray(StandardCharsets.UTF_8)
        private val DECOY_KEY_AAD = "vault_decoy_db_key".toByteArray(StandardCharsets.UTF_8)
    }
}
