package io.github.sureshkrishnab.vaultshield.ui.apphide

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import io.github.sureshkrishnab.vaultshield.apphide.AppHideSetupAdvisor
import io.github.sureshkrishnab.vaultshield.apphide.HideSetupSnapshot
import io.github.sureshkrishnab.vaultshield.apphide.SetupStepState
import io.github.sureshkrishnab.vaultshield.apphide.ShizukuStatus
import io.github.sureshkrishnab.vaultshield.data.local.HiddenAppEntity
import io.github.sureshkrishnab.vaultshield.ui.applock.InstalledAppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val hideAppIconCache = LruCache<String, ImageBitmap>(120)

/**
 * Real-vault-only App Hider screen (v1.3.0):
 *  - Guided 1-tap 3-step setup wizard (Install → Start → Allow) with auto-checkmarks.
 *  - Compact post-reboot restart card when Shizuku was already configured earlier.
 *  - Built-in Android 15+ Private Space shortcut (zero extra app option).
 *  - 1-tap Unhide All safety dialog + emergency ADB command copy.
 * Never shown in Decoy mode.
 */
@Composable
fun HideAppsScreen(
    shizukuStatus: ShizukuStatus,
    hiddenApps: List<HiddenAppEntity>,
    autoRehideEnabled: Boolean,
    statusMessage: String?,
    wasPreviouslyReady: Boolean = false,
    androidSdkInt: Int = Build.VERSION.SDK_INT,
    defaultLauncherPackage: String? = null,
    onRefreshShizuku: () -> Unit,
    onInstallShizuku: () -> Unit = {},
    onOpenDeveloperOptions: () -> Unit = {},
    onOpenAboutPhone: () -> Unit = {},
    onOpenSecuritySettings: () -> Unit = {},
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onToggleAutoRehide: (Boolean) -> Unit,
    onHideApp: (packageName: String, displayLabel: String) -> Unit,
    onUnhideApp: (packageName: String) -> Unit,
    onOpenHiddenApp: (packageName: String) -> Unit,
    onRehideAllNow: () -> Unit,
    onUnhideAllNow: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }
    var showUnhideAllConfirm by remember { mutableStateOf(false) }

    val setupSnapshot = remember(shizukuStatus, wasPreviouslyReady, androidSdkInt) {
        AppHideSetupAdvisor.compute(
            status = shizukuStatus,
            wasPreviouslyReady = wasPreviouslyReady,
            androidSdkInt = androidSdkInt
        )
    }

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
                "${hiddenApps.size} hidden • Removes icons from home screen & drawer (100% offline)",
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

        if (setupSnapshot.isReady) {
            item {
                ReadyStatusBar(onRefresh = onRefreshShizuku)
            }
        } else {
            if (setupSnapshot.supportsNativePrivateSpace) {
                item {
                    NativePrivateSpaceCard(onOpenSecuritySettings = onOpenSecuritySettings)
                }
            }
            item {
                if (setupSnapshot.isPostRebootRestart) {
                    PostRebootRestartCard(
                        onRefresh = onRefreshShizuku,
                        onOpenDeveloperOptions = onOpenDeveloperOptions,
                        onOpenShizuku = onOpenShizuku
                    )
                } else {
                    GuidedSetupWizardCard(
                        snapshot = setupSnapshot,
                        onRefresh = onRefreshShizuku,
                        onInstallShizuku = onInstallShizuku,
                        onOpenDeveloperOptions = onOpenDeveloperOptions,
                        onOpenAboutPhone = onOpenAboutPhone,
                        onOpenShizuku = onOpenShizuku,
                        onRequestPermission = onRequestShizukuPermission
                    )
                }
            }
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
                                "Opened hidden apps hide again when you exit them or lock the screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = autoRehideEnabled, onCheckedChange = onToggleAutoRehide)
                    }
                    if (unhiddenTempCount > 0) {
                        Button(
                            onClick = onRehideAllNow,
                            enabled = setupSnapshot.isReady,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.VisibilityOff, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Re-hide $unhiddenTempCount Open App(s) Now")
                        }
                    }
                    if (hiddenApps.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { showUnhideAllConfirm = true },
                            enabled = setupSnapshot.isReady,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Unhide All (${hiddenApps.size}) Apps")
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
                        if (setupSnapshot.isReady) {
                            "No apps hidden yet. Tap Hide on any app below to remove its icon from your home screen."
                        } else {
                            "Finish the quick setup above, then tap Hide on any app below."
                        },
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
                    shizukuReady = setupSnapshot.isReady,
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
                enabled = setupSnapshot.isReady,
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
                    Text("Good to Know", fontWeight = FontWeight.SemiBold)
                    Text(
                        "• Data & logins stay safe — apps are disabled, never uninstalled.\n" +
                            "• After a phone restart (non-rooted), tap Start in Shizuku once to resume.\n" +
                            "• Android Settings → Apps may still list disabled apps.\n" +
                            "• Emergency unhide without Shizuku: adb shell pm enable --user 0 <package>",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showUnhideAllConfirm) {
        AlertDialog(
            onDismissRequest = { showUnhideAllConfirm = false },
            title = { Text("Unhide All Apps?") },
            text = {
                Text(
                    "All ${hiddenApps.size} hidden app(s) will reappear on your home screen and app drawer with all their data intact.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    showUnhideAllConfirm = false
                    onUnhideAllNow()
                }) { Text("Unhide All") }
            },
            dismissButton = {
                TextButton(onClick = { showUnhideAllConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ReadyStatusBar(onRefresh: () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.CheckCircle, contentDescription = "Ready", tint = Color(0xFF16A34A))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("App Hiding Ready", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Shizuku connected • No root • 100% offline",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh status")
            }
        }
    }
}

@Composable
private fun NativePrivateSpaceCard(onOpenSecuritySettings: () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text(
                    "No-App Option (Android 15+)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                "Your phone has built-in Private Space — hides real apps with zero extra downloads and survives restarts automatically.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = onOpenSecuritySettings, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open Security & Private Space")
            }
        }
    }
}

@Composable
private fun PostRebootRestartCard(
    onRefresh: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenShizuku: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Quick Restart (After Reboot)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Shizuku paused when your phone restarted. Turn on Wireless Debugging and tap Start in Shizuku (~10 sec).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Check Shizuku status")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onOpenDeveloperOptions, modifier = Modifier.weight(1f)) {
                    Text("Wireless Debug")
                }
                Button(onClick = onOpenShizuku, modifier = Modifier.weight(1f)) {
                    Text("Open Shizuku")
                }
            }
        }
    }
}

@Composable
private fun GuidedSetupWizardCard(
    snapshot: HideSetupSnapshot,
    onRefresh: () -> Unit,
    onInstallShizuku: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenAboutPhone: () -> Unit,
    onOpenShizuku: () -> Unit,
    onRequestPermission: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Easy 3-Step Setup (${snapshot.completedStepsCount}/3)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "One-time • ~1 minute • No root • Stays 100% offline",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh setup status")
                }
            }

            LinearProgressIndicator(
                progress = { snapshot.completedStepsCount / 3f },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
            )

            // Step 1: Install Shizuku
            SetupStepRow(
                number = 1,
                title = "Install Shizuku helper",
                subtitle = if (snapshot.installStep == SetupStepState.COMPLETE) {
                    "Installed on this phone"
                } else {
                    "Free open-source Android helper (no root needed)"
                },
                state = snapshot.installStep
            ) {
                if (snapshot.installStep == SetupStepState.CURRENT) {
                    Button(onClick = onInstallShizuku, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Install Shizuku")
                    }
                }
            }

            // Step 2: Start via Wireless Debugging
            SetupStepRow(
                number = 2,
                title = "Start Shizuku once",
                subtitle = if (snapshot.startStep == SetupStepState.COMPLETE) {
                    "Running and connected"
                } else {
                    "Turn on Wireless Debugging, then tap Start in Shizuku"
                },
                state = snapshot.startStep
            ) {
                if (snapshot.startStep == SetupStepState.CURRENT) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenDeveloperOptions, modifier = Modifier.weight(1f)) {
                                Text("Developer Opts")
                            }
                            Button(onClick = onOpenShizuku, modifier = Modifier.weight(1f)) {
                                Text("Open Shizuku")
                            }
                        }
                        TextButton(
                            onClick = onOpenAboutPhone,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text(
                                "No Developer Options? Open About Phone → tap Build Number 7×",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            // Step 3: Allow VaultShield
            SetupStepRow(
                number = 3,
                title = "Allow VaultShield",
                subtitle = if (snapshot.permissionStep == SetupStepState.COMPLETE) {
                    "Permission granted"
                } else {
                    "One tap to let the calculator hide & open apps"
                },
                state = snapshot.permissionStep
            ) {
                if (snapshot.permissionStep == SetupStepState.CURRENT) {
                    Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Allow Hide Apps")
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    number: Int,
    title: String,
    subtitle: String,
    state: SetupStepState,
    actionContent: @Composable () -> Unit
) {
    val badgeBg = when (state) {
        SetupStepState.COMPLETE -> Color(0xFF16A34A)
        SetupStepState.CURRENT -> MaterialTheme.colorScheme.secondary
        SetupStepState.PENDING -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeFg = when (state) {
        SetupStepState.COMPLETE, SetupStepState.CURRENT -> Color.White
        SetupStepState.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(badgeBg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (state == SetupStepState.COMPLETE) {
                Icon(Icons.Default.Check, contentDescription = "Step $number done", tint = badgeFg, modifier = Modifier.size(16.dp))
            } else {
                Text(number.toString(), color = badgeFg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state == SetupStepState.PENDING) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            actionContent()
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
