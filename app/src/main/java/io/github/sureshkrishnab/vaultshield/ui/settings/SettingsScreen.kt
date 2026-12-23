package io.github.sureshkrishnab.vaultshield.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.ui.platform.LocalContext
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
import io.github.sureshkrishnab.vaultshield.vault.EncryptedBlobRef
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(
    prefs: VaultPrefsData,
    permissionsState: VaultPermissionsState,
    intruderLogs: List<IntruderLogEntity>,
    backupStatusMessage: String?,
    imageLoader: ImageLoader? = null,
    onSelectDisguiseAlias: (DisguiseAlias) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleIntruderSelfie: (Boolean) -> Unit,
    onSetDecoyPin: (String) -> Unit,
    onSetPattern: (String) -> Unit,
    onClearIntruderLogs: () -> Unit,
    onExportBackup: (uri: Uri, passphrase: String) -> Unit,
    onImportBackup: (uri: Uri, passphrase: String) -> Unit,
    onRequestPermissionsAction: (PermissionAction) -> Unit,
    onLockVaultNow: () -> Unit,
    onBeforeExternalLaunch: () -> Unit = {}
) {
    val context = LocalContext.current
    var showDecoyDialog by remember { mutableStateOf(false) }
    var showPatternDialog by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var viewingSelfieBlob by remember { mutableStateOf<String?>(null) }
    var pendingBackupUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreConfirm by remember { mutableStateOf<Pair<Uri, String>?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> pendingBackupUri = uri }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> pendingRestoreUri = uri }

    val oemHint = remember { VaultPermissionChecker.oemBatteryHint() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Settings & Security", style = MaterialTheme.typography.headlineMedium)

        if (!backupStatusMessage.isNullOrBlank()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(backupStatusMessage, modifier = Modifier.padding(14.dp))
            }
        }

        // Disguise Launcher Icon Switcher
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
            }
        }

        // Security Controls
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
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Biometric Unlock (Class 3)")
                        Text(
                            "For App Lock and quick re-entry",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = prefs.biometricEnabled, onCheckedChange = onToggleBiometric)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.CameraFront, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Intruder Selfie (3 failed attempts)")
                        Text(
                            "Optional front-camera snapshot stored encrypted",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = prefs.intruderSelfieEnabled, onCheckedChange = onToggleIntruderSelfie)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { showDecoyDialog = true }, modifier = Modifier.weight(1f)) {
                        Text(if (prefs.decoyPinHash.isBlank()) "Set Decoy PIN" else "Change Decoy")
                    }
                    OutlinedButton(onClick = { showPatternDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("Set Pattern")
                    }
                }
                OutlinedButton(onClick = { showLogsDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("View Intruder Logs (${intruderLogs.size})")
                }
            }
        }

        // Encrypted Offline Backup (.pvault)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Encrypted Offline Backup (.pvault)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Streaming passphrase-encrypted SAF archive with 5 MB manifest cap and atomic restore swap.",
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

        // Theme selector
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
            Text("Lock Vault & Wipe Keys from RAM")
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showDecoyDialog) {
        SetPinDialog(
            title = "Set Decoy Vault PIN",
            description = "Entering this PIN + '=' in the calculator opens an isolated empty/harmless vault.",
            onDismiss = { showDecoyDialog = false },
            onSave = { pin ->
                showDecoyDialog = false
                onSetDecoyPin(pin)
            }
        )
    }

    if (showPatternDialog) {
        SetPinDialog(
            title = "Set App Lock Pattern Sequence",
            description = "Enter 4–9 node digits (0–8) representing your backup pattern sequence.",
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
            title = "Export Encrypted .pvault Backup",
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
            title = "Restore .pvault Backup",
            confirmLabel = "Continue",
            onDismiss = { pendingRestoreUri = null },
            onConfirm = { pass ->
                pendingRestoreUri = null
                pendingRestoreConfirm = uri to pass
            }
        )
    }

    pendingRestoreConfirm?.let { (uri, pass) ->
        AlertDialog(
            onDismissRequest = { pendingRestoreConfirm = null },
            title = { Text("Confirm Encrypted Restore") },
            text = {
                Text(
                    "VaultShield will verify the .pvault header, enforce the 5 MB manifest cap, decrypt into a temporary staging directory, re-encrypt blobs into your vault, and merge folders, items, and notes.",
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
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) value = it },
                    label = { Text("4–12 digits") },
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
                    "Use a strong passphrase (minimum 8 characters). It is never stored on disk.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Backup passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(passphrase) },
                enabled = passphrase.length >= 8
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
