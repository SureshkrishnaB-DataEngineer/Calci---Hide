package io.github.sureshkrishnab.vaultshield.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CameraFront
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.sureshkrishnab.vaultshield.data.local.DisguiseAlias
import io.github.sureshkrishnab.vaultshield.data.local.IntruderLogEntity
import io.github.sureshkrishnab.vaultshield.data.local.ThemeMode
import io.github.sureshkrishnab.vaultshield.data.local.VaultPrefsData
import io.github.sureshkrishnab.vaultshield.permissions.VaultPermissionChecker
import io.github.sureshkrishnab.vaultshield.permissions.VaultPermissionsState
import io.github.sureshkrishnab.vaultshield.security.PinHasher
import io.github.sureshkrishnab.vaultshield.security.VaultMode
import io.github.sureshkrishnab.vaultshield.ui.lock.PatternLockGrid
import io.github.sureshkrishnab.vaultshield.vault.EncryptedBlobRef
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(
    prefs: VaultPrefsData,
    permissionsState: VaultPermissionsState,
    intruderLogs: List<IntruderLogEntity>,
    backupStatusMessage: String?,
    vaultMode: VaultMode = VaultMode.REAL,
    imageLoader: ImageLoader? = null,
    onSelectDisguiseAlias: (DisguiseAlias) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleIntruderSelfie: (Boolean) -> Unit,
    onSetDecoyPin: (String) -> Unit,
    onChangeMasterPin: (currentPin: String, newPin: String) -> Unit = { _, _ -> },
    onSetPattern: (String) -> Unit,
    onClearIntruderLogs: () -> Unit,
    onExportBackup: (uri: Uri, passphrase: String) -> Unit,
    onImportBackup: (uri: Uri, passphrase: String) -> Unit,
    onVerifyBackup: (uri: Uri, passphrase: String) -> Unit = { _, _ -> },
    onRequestPermissionsAction: (PermissionAction) -> Unit,
    onLockVaultNow: () -> Unit,
    onBeforeExternalLaunch: () -> Unit = {}
) {
    var showDecoyDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showPatternDialog by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showBiometricWarning by remember { mutableStateOf(false) }
    var viewingSelfieBlob by remember { mutableStateOf<String?>(null) }
    var pendingBackupUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingVerifyUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreConfirm by remember { mutableStateOf<Pair<Uri, String>?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> pendingBackupUri = uri }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> pendingRestoreUri = uri }

    val verifyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> pendingVerifyUri = uri }

    val oemHint = remember { VaultPermissionChecker.oemBatteryHint() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            if (vaultMode == VaultMode.DECOY) "Settings" else "Settings & Security",
            style = MaterialTheme.typography.headlineMedium
        )

        if (!backupStatusMessage.isNullOrBlank()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(backupStatusMessage, modifier = Modifier.padding(14.dp))
            }
        }

        // S3: Decoy-safe mode — expose ONLY harmless appearance + Lock controls.
        if (vaultMode == VaultMode.REAL) {
            // F1: Prominent offline data-loss warning
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        "VaultShield is 100% offline. Uninstalling the app, clearing app data, or losing both your PIN and Recovery Key permanently erases access unless you keep an exported .pvault backup.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // Disguise Launcher Icon Switcher + U5 Disguise Limits note
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text("Launcher Icon Disguise", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Only one activity-alias is active at a time. Launcher may take a few seconds to refresh.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DisguiseAlias.entries) { alias ->
                            FilterChip(
                                selected = prefs.activeDisguiseAlias == alias,
                                onClick = { onSelectDisguiseAlias(alias) },
                                label = { Text(alias.displayName) }
                            )
                        }
                    }
                    Text(
                        "Disguise limit: This only changes the home-screen icon and shortcut label. Android Settings → Apps, package name, storage stats, and permission prompts can still reveal the app's identity.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Security Controls (S7/F2/U6)
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text("Vault Access & Privacy", style = MaterialTheme.typography.titleMedium)
                    }
                    if (prefs.biometricInvalidatedNotice) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Biometric unlock was automatically disabled because a new fingerprint or face was added on this device. Re-enable below after verifying your device biometrics.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Unlock (Class 3)")
                            Text(
                                "Bound to Keystore key invalidated on new enrollment",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.biometricEnabled,
                            onCheckedChange = { enable ->
                                if (enable) showBiometricWarning = true
                                else onToggleBiometric(false)
                            }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.CameraFront, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Intruder Selfie (3 failed attempts)")
                            Text(
                                "Front-camera snapshot sealed via hybrid public key",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = prefs.intruderSelfieEnabled, onCheckedChange = onToggleIntruderSelfie)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { showChangePinDialog = true }, modifier = Modifier.weight(1f)) {
                            Text("Change PIN")
                        }
                        OutlinedButton(onClick = { showDecoyDialog = true }, modifier = Modifier.weight(1f)) {
                            Text(if (prefs.decoyVaultEnvelopeBase64.isBlank()) "Set Decoy PIN" else "Change Decoy")
                        }
                    }
                    OutlinedButton(onClick = { showPatternDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (prefs.patternHash.isBlank()) "Set Draw Pattern (App Lock)" else "Change Draw Pattern")
                    }
                    OutlinedButton(onClick = { showLogsDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("View Intruder Logs (${intruderLogs.size})")
                    }
                }
            }

            // Encrypted Offline Backup (.pvault v2 streaming — S2/S8/F1)
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Encrypted Offline Backup (.pvault v2)", style = MaterialTheme.typography.titleMedium)
                    val lastBackupText = if (prefs.lastBackupAtMillis > 0L) {
                        "Last backup: ${DateFormat.getDateTimeInstance().format(Date(prefs.lastBackupAtMillis))}"
                    } else {
                        "Last backup: Never backed up"
                    }
                    Text(
                        lastBackupText,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (prefs.lastBackupAtMillis > 0L) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.error
                    )
                    Text(
                        "Streaming Tink AES-256-GCM-HKDF archive (600k PBKDF2, 12+ char passphrase, constant 4 KB memory) with atomic restore and duplicate skipping.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                onBeforeExternalLaunch()
                                exportLauncher.launch("vaultshield-backup.pvault")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Export")
                        }
                        OutlinedButton(
                            onClick = {
                                onBeforeExternalLaunch()
                                restoreLauncher.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Restore")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onBeforeExternalLaunch()
                            verifyLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Verify Backup File")
                    }
                }
            }

            // Permissions & OEM Hints
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Permissions & Battery", style = MaterialTheme.typography.titleMedium)
                    SettingsPermItem("Usage Access", permissionsState.hasUsageAccess) {
                        onRequestPermissionsAction(PermissionAction.USAGE_ACCESS)
                    }
                    SettingsPermItem("Display Over Other Apps", permissionsState.hasOverlayPermission) {
                        onRequestPermissionsAction(PermissionAction.OVERLAY)
                    }
                    SettingsPermItem("Phone State (Call Lock)", permissionsState.hasPhoneStatePermission) {
                        onRequestPermissionsAction(PermissionAction.PHONE_STATE)
                    }
                    SettingsPermItem("Notifications", permissionsState.hasNotificationPermission) {
                        onRequestPermissionsAction(PermissionAction.NOTIFICATIONS)
                    }
                    SettingsPermItem("Unrestricted Battery", permissionsState.isBatteryUnrestricted) {
                        onRequestPermissionsAction(PermissionAction.BATTERY)
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("${oemHint.manufacturer}: ${oemHint.title}", fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(oemHint.instructions, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        // Theme selector (shown in both Real and Decoy vaults)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ThemeMode.entries) { mode ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { onSelectThemeMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }
        }

        Button(
            onClick = onLockVaultNow,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Default.Lock, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (vaultMode == VaultMode.DECOY) "Lock Vault" else "Lock Vault & Wipe Keys from RAM")
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showBiometricWarning) {
        AlertDialog(
            onDismissRequest = { showBiometricWarning = false },
            title = { Text("Enable Biometric Unlock?") },
            text = {
                Text(
                    "Anyone whose fingerprint or face is enrolled in this phone's Settings can unlock App Lock and Call Lock. VaultShield binds biometrics to a Keystore key that automatically disables itself if a new biometric is enrolled, requiring your PIN to re-enable.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    showBiometricWarning = false
                    onToggleBiometric(true)
                }) { Text("Enable") }
            },
            dismissButton = {
                TextButton(onClick = { showBiometricWarning = false }) { Text("Cancel") }
            }
        )
    }

    if (showChangePinDialog) {
        ChangeMasterPinDialog(
            onDismiss = { showChangePinDialog = false },
            onSave = { currentPin, newPin ->
                showChangePinDialog = false
                onChangeMasterPin(currentPin, newPin)
            }
        )
    }

    if (showDecoyDialog) {
        SetPinDialog(
            title = "Set Decoy Vault PIN",
            description = "Entering this ${PinHasher.MIN_PIN_LENGTH}–${PinHasher.MAX_PIN_LENGTH} digit PIN + '=' in the calculator opens an isolated decoy vault with separate encryption keys.",
            onDismiss = { showDecoyDialog = false },
            onSave = { pin ->
                showDecoyDialog = false
                onSetDecoyPin(pin)
            }
        )
    }

    if (showPatternDialog) {
        DrawPatternSetupDialog(
            onDismiss = { showPatternDialog = false },
            onSave = { pattern ->
                showPatternDialog = false
                onSetPattern(pattern)
            }
        )
    }

    if (showLogsDialog) {
        AlertDialog(
            onDismissRequest = { showLogsDialog = false },
            title = { Text("Intruder Logs (${intruderLogs.size})") },
            text = {
                if (intruderLogs.isEmpty()) {
                    Text("No failed-attempt alerts recorded.")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(intruderLogs, key = { it.id }) { log ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (log.photoBlobName != null && imageLoader != null) {
                                    AsyncImage(
                                        model = EncryptedBlobRef(log.photoBlobName, "image/jpeg"),
                                        imageLoader = imageLoader,
                                        contentDescription = "Intruder selfie snapshot",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .clickable { viewingSelfieBlob = log.photoBlobName }
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(log.targetSurface, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${log.failedAttempts} failed attempts • ${DateFormat.getDateTimeInstance().format(Date(log.timestampMillis))}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (log.photoBlobName != null) {
                                        Text(
                                            if (imageLoader != null) "Tap thumbnail to inspect" else "Encrypted snapshot saved",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogsDialog = false }) { Text("Close") }
            },
            dismissButton = {
                if (intruderLogs.isNotEmpty()) {
                    TextButton(onClick = onClearIntruderLogs) { Text("Clear All") }
                }
            }
        )
    }

    viewingSelfieBlob?.let { blobName ->
        if (imageLoader != null) {
            Dialog(
                onDismissRequest = { viewingSelfieBlob = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = EncryptedBlobRef(blobName, "image/jpeg"),
                            imageLoader = imageLoader,
                            contentDescription = "Encrypted intruder snapshot",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                        IconButton(
                            onClick = { viewingSelfieBlob = null },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(16.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close snapshot", tint = Color.White)
                        }
                    }
                }
            }
        }
    }

    pendingBackupUri?.let { uri ->
        BackupPassphraseDialog(
            title = "Export Encrypted .pvault v2 Backup",
            confirmLabel = "Export",
            onDismiss = { pendingBackupUri = null },
            onConfirm = { pass ->
                pendingBackupUri = null
                onExportBackup(uri, pass)
            }
        )
    }

    pendingRestoreUri?.let { uri ->
        BackupPassphraseDialog(
            title = "Restore .pvault v2 Backup",
            confirmLabel = "Continue",
            onDismiss = { pendingRestoreUri = null },
            onConfirm = { pass ->
                pendingRestoreUri = null
                pendingRestoreConfirm = uri to pass
            }
        )
    }

    pendingVerifyUri?.let { uri ->
        BackupPassphraseDialog(
            title = "Verify .pvault Backup",
            confirmLabel = "Verify",
            onDismiss = { pendingVerifyUri = null },
            onConfirm = { pass ->
                pendingVerifyUri = null
                onVerifyBackup(uri, pass)
            }
        )
    }

    pendingRestoreConfirm?.let { (uri, pass) ->
        AlertDialog(
            onDismissRequest = { pendingRestoreConfirm = null },
            title = { Text("Confirm Encrypted Restore") },
            text = {
                Text(
                    "VaultShield will verify the .pvault v2 streaming archive, enforce the 5 MB manifest cap, skip duplicate items, and commit folders, items, and notes atomically with rollback on error.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingRestoreConfirm = null
                    onImportBackup(uri, pass)
                }) { Text("Restore Now") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreConfirm = null }) { Text("Cancel") }
            }
        )
    }
}

enum class PermissionAction {
    USAGE_ACCESS,
    OVERLAY,
    PHONE_STATE,
    NOTIFICATIONS,
    BATTERY
}

@Composable
private fun SettingsPermItem(label: String, granted: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !granted, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = if (granted) "Granted" else "Tap to grant",
            tint = if (granted) Color(0xFF16A34A) else Color(0xFFD97706),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(label, modifier = Modifier.weight(1f))
        Text(
            if (granted) "Granted" else "Grant",
            color = if (granted) Color(0xFF16A34A) else MaterialTheme.colorScheme.secondary,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
private fun SetPinDialog(
    title: String,
    description: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(description, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = value,
                    onValueChange = { if (it.length <= PinHasher.MAX_PIN_LENGTH && it.all(Char::isDigit)) value = it },
                    label = { Text("${PinHasher.MIN_PIN_LENGTH}–${PinHasher.MAX_PIN_LENGTH} digits") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(value) },
                enabled = PinHasher.isValidPin(value)
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ChangeMasterPinDialog(
    onDismiss: () -> Unit,
    onSave: (currentPin: String, newPin: String) -> Unit
) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change Master PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Your vault keys will be re-wrapped under your new PIN without re-encrypting your files.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = currentPin,
                    onValueChange = { if (it.length <= PinHasher.MAX_PIN_LENGTH && it.all(Char::isDigit)) currentPin = it },
                    label = { Text("Current Master PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= PinHasher.MAX_PIN_LENGTH && it.all(Char::isDigit)) newPin = it },
                    label = { Text("New PIN (${PinHasher.MIN_PIN_LENGTH}–${PinHasher.MAX_PIN_LENGTH} digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= PinHasher.MAX_PIN_LENGTH && it.all(Char::isDigit)) confirmPin = it },
                    label = { Text("Confirm New PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )
                if (errorText != null) {
                    Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        !PinHasher.isValidPin(currentPin) -> errorText = "Enter your current PIN."
                        !PinHasher.isValidPin(newPin) -> errorText = "New PIN must be ${PinHasher.MIN_PIN_LENGTH}–${PinHasher.MAX_PIN_LENGTH} digits."
                        newPin != confirmPin -> errorText = "New PINs do not match."
                        else -> onSave(currentPin, newPin)
                    }
                }
            ) { Text("Update") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun DrawPatternSetupDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var firstPattern by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("Draw a pattern connecting at least 4 dots.") }
    var isError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (firstPattern == null) "Draw App Lock Pattern" else "Confirm Pattern") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                PatternLockGrid(
                    modifier = Modifier.size(240.dp),
                    enabled = true,
                    onPatternComplete = { pattern ->
                        if (firstPattern == null) {
                            if (pattern.length < 4) {
                                status = "Connect at least 4 dots."
                                isError = true
                            } else {
                                firstPattern = pattern
                                status = "Draw the same pattern again to confirm."
                                isError = false
                            }
                        } else {
                            if (pattern == firstPattern) {
                                onSave(pattern)
                            } else {
                                firstPattern = null
                                status = "Patterns did not match. Draw a new pattern."
                                isError = true
                            }
                        }
                    }
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun BackupPassphraseDialog(
    title: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Use a strong passphrase (minimum ${PinHasher.MIN_BACKUP_PASSPHRASE_LENGTH} characters). It is never stored on disk.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Backup passphrase (${PinHasher.MIN_BACKUP_PASSPHRASE_LENGTH}+ chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(passphrase) },
                enabled = PinHasher.isValidBackupPassphrase(passphrase)
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
