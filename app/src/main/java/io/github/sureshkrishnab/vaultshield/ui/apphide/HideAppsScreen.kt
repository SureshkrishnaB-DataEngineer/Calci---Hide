package io.github.sureshkrishnab.vaultshield.ui.apphide

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.sureshkrishnab.vaultshield.apphide.AppHideDecisionEngine
import io.github.sureshkrishnab.vaultshield.apphide.ShizukuStatus
import io.github.sureshkrishnab.vaultshield.data.local.HiddenAppEntity
import io.github.sureshkrishnab.vaultshield.ui.applock.InstalledAppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val hideAppIconCache = LruCache<String, ImageBitmap>(120)

/**
 * Real-vault-only Shizuku App Hider screen (v1.2.0).
 * Genuinely disables/hides selected apps from the Android home screen & app drawer
 * via Shizuku (`pm disable-user --user 0`), preserving 100% of app data and logins.
 * Never shown in Decoy mode.
 */
@Composable
fun HideAppsScreen(
    shizukuStatus: ShizukuStatus,
    hiddenApps: List<HiddenAppEntity>,
    autoRehideEnabled: Boolean,
    statusMessage: String?,
    defaultLauncherPackage: String? = null,
    onRefreshShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onToggleAutoRehide: (Boolean) -> Unit,
    onHideApp: (packageName: String, displayLabel: String) -> Unit,
    onUnhideApp: (packageName: String) -> Unit,
    onOpenHiddenApp: (packageName: String) -> Unit,
    onRehideAllNow: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }

    val hiddenPackageSet = remember(hiddenApps) { hiddenApps.map { it.packageName }.toSet() }
    val unhiddenTempCount = remember(hiddenApps) { hiddenApps.count { !it.isHidden } }

    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (!AppHideDecisionEngine.canHidePackage(pkg, context.packageName, defaultLauncherPackage)) {
                        return@mapNotNull null
                    }
                    val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                    InstalledAppEntry(pkg, label)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }
    }

    val availableToHide = remember(installedApps, hiddenPackageSet, searchQuery) {
        installedApps.filter { entry ->
            entry.packageName !in hiddenPackageSet && (
                searchQuery.isBlank() ||
                    entry.label.contains(searchQuery, ignoreCase = true) ||
                    entry.packageName.contains(searchQuery, ignoreCase = true)
                )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Hide Apps in Vault", style = MaterialTheme.typography.headlineMedium)
            Text(
                "${hiddenApps.size} hidden • Removes app icons from home screen & drawer via Shizuku (no root, 100% offline)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!statusMessage.isNullOrBlank()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(statusMessage, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        item {
            ShizukuStatusCard(
                status = shizukuStatus,
                onRefresh = onRefreshShizuku,
                onRequestPermission = onRequestShizukuPermission,
                onOpenShizuku = onOpenShizuku
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto re-hide on leave / screen off", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "When you open a hidden app from here, it hides again after you exit it or lock the screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = autoRehideEnabled, onCheckedChange = onToggleAutoRehide)
                    }
                    if (unhiddenTempCount > 0) {
                        Button(
                            onClick = onRehideAllNow,
                            enabled = shizukuStatus == ShizukuStatus.READY,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.VisibilityOff, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Re-hide $unhiddenTempCount Open App(s) Now")
                        }
                    }
                }
            }
        }

        // Hidden apps currently managed by the vault
        item {
            Text(
                text = "Hidden Inside Calculator (${hiddenApps.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (hiddenApps.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "No apps hidden yet. Choose an app below to remove its icon from your home screen and open it only from inside this Calculator Vault.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(hiddenApps, key = { "hidden_${it.packageName}" }) { app ->
                HiddenAppCard(
                    app = app,
                    shizukuReady = shizukuStatus == ShizukuStatus.READY,
                    onOpen = { onOpenHiddenApp(app.packageName) },
                    onUnhide = { onUnhideApp(app.packageName) },
                    onCopyRecovery = {
                        val cmd = AppHideDecisionEngine.emergencyUnhideCommand(app.packageName)
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Unhide command", cmd)))
                        }
                    }
                )
            }
        }

        item {
            Spacer(Modifier.height(6.dp))
            Text("Hide Another App", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search installed apps") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        items(availableToHide, key = { "avail_${it.packageName}" }) { entry ->
            HideCandidateRow(
                entry = entry,
                enabled = shizukuStatus == ShizukuStatus.READY,
                onHide = { onHideApp(entry.packageName, entry.label) }
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Important Notes & Limits", fontWeight = FontWeight.SemiBold)
                    Text(
                        "• Data & logins are preserved — apps are disabled for your user profile, never uninstalled.\n" +
                            "• On non-rooted phones, Android stops Shizuku after a reboot; restart Shizuku via Wireless Debugging to hide/open apps again.\n" +
                            "• Android Settings → Apps may still list disabled apps.\n" +
                            "• Recovery without Shizuku: run adb shell pm enable --user 0 <package>",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ShizukuStatusCard(
    status: ShizukuStatus,
    onRefresh: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit
) {
    val isReady = status == ShizukuStatus.READY
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isReady) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isReady) Icons.Default.CheckCircle else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (isReady) Color(0xFF16A34A) else MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (status) {
                            ShizukuStatus.READY -> "Shizuku Connected"
                            ShizukuStatus.NOT_INSTALLED -> "Shizuku Required"
                            ShizukuStatus.NOT_RUNNING -> "Shizuku Is Stopped"
                            ShizukuStatus.PERMISSION_REQUIRED -> "Shizuku Permission Needed"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = when (status) {
                            ShizukuStatus.READY -> "Ready to hide & open real apps offline with no root."
                            ShizukuStatus.NOT_INSTALLED -> "Install Shizuku (shizuku.rikka.app), enable Wireless Debugging, and start it once."
                            ShizukuStatus.NOT_RUNNING -> "Open Shizuku → Start via Wireless Debugging, then tap Refresh."
                            ShizukuStatus.PERMISSION_REQUIRED -> "Tap Grant to allow VaultShield to hide & restore selected apps."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Shizuku status")
                }
            }
            when (status) {
                ShizukuStatus.NOT_RUNNING -> {
                    OutlinedButton(onClick = onOpenShizuku, modifier = Modifier.fillMaxWidth()) {
                        Text("Open Shizuku")
                    }
                }
                ShizukuStatus.PERMISSION_REQUIRED -> {
                    Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) {
                        Text("Grant Shizuku Permission")
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun HiddenAppCard(
    app: HiddenAppEntity,
    shizukuReady: Boolean,
    onOpen: () -> Unit,
    onUnhide: () -> Unit,
    onCopyRecovery: () -> Unit
) {
    val context = LocalContext.current
    val iconBitmap by produceState<ImageBitmap?>(initialValue = hideAppIconCache.get(app.packageName), app.packageName) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val drawable = context.packageManager.getApplicationIcon(app.packageName)
                    drawable.toBitmap(96, 96).asImageBitmap().also {
                        hideAppIconCache.put(app.packageName, it)
                    }
                }.getOrNull()
            }
        }
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconBox(iconBitmap, app.displayLabel)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(app.displayLabel, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (app.isHidden) "Hidden from launcher" else "Temporarily open",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (app.isHidden) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                    )
                }
                IconButton(onClick = onCopyRecovery) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy emergency ADB unhide command")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOpen,
                    enabled = shizukuReady,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Open")
                }
                OutlinedButton(
                    onClick = onUnhide,
                    enabled = shizukuReady,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Unhide")
                }
            }
            Text(
                text = AppHideDecisionEngine.emergencyUnhideCommand(app.packageName),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HideCandidateRow(
    entry: InstalledAppEntry,
    enabled: Boolean,
    onHide: () -> Unit
) {
    val context = LocalContext.current
    val iconBitmap by produceState<ImageBitmap?>(initialValue = hideAppIconCache.get(entry.packageName), entry.packageName) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val drawable = context.packageManager.getApplicationIcon(entry.packageName)
                    drawable.toBitmap(96, 96).asImageBitmap().also {
                        hideAppIconCache.put(entry.packageName, it)
                    }
                }.getOrNull()
            }
        }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIconBox(iconBitmap, entry.label)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    entry.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onHide, enabled = enabled) {
                Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Hide")
            }
        }
    }
}

@Composable
private fun AppIconBox(iconBitmap: ImageBitmap?, label: String) {
    if (iconBitmap != null) {
        Image(
            bitmap = iconBitmap,
            contentDescription = label,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(label.take(1).uppercase(), fontWeight = FontWeight.Bold)
        }
    }
}
