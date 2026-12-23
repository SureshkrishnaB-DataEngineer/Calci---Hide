package io.github.sureshkrishnab.vaultshield.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sureshkrishnab.vaultshield.data.local.DatabaseDiagnostics

/**
 * Non-destructive recovery screen displayed when SQLCipher fails to open `vault_real.db`
 * or `vault_decoy.db` (e.g., `SQLiteNotADatabaseException` code 26).
 * Guarantees the original database file is never deleted or overwritten without an explicit
 * verified backup and typed confirmation.
 */
@Composable
fun DatabaseErrorRecoveryScreen(
    vaultLabel: String,
    diagnostics: DatabaseDiagnostics,
    statusMessage: String? = null,
    hasRecoverableLegacyBackup: Boolean = false,
    onRetry: () -> Unit,
    onCreateSafetyBackup: () -> Unit,
    onAttemptLegacyKeyRecovery: () -> Unit,
    onBackToCalculator: () -> Unit,
    onConfirmBackupAndReset: () -> Unit
) {
    var confirmText by remember { mutableStateOf("") }
    var showResetBox by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Storage,
                contentDescription = "Database open error",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "$vaultLabel Database Protected",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${diagnostics.failureReason.displayTitle}. Your existing database file has NOT been deleted or modified.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(diagnostics.failureReason.userSummary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("Safe Diagnostics (No Keys Shown)", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = buildString {
                            append("File: ${diagnostics.dbName}\n")
                            append("Exists: ${diagnostics.fileExists} (${diagnostics.sizeBytes} bytes)\n")
                            append("Header: ${diagnostics.headerFormat}\n")
                            append("Sidecars: WAL=${diagnostics.hasWalFile}, SHM=${diagnostics.hasShmFile}, Journal=${diagnostics.hasJournalFile}\n")
                            append("Error: ${diagnostics.errorClass}")
                            if (diagnostics.legacyPrefsBackupCount > 0) {
                                append("\nSaved prefs backups found: ${diagnostics.legacyPrefsBackupCount}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!statusMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (hasRecoverableLegacyBackup) {
                Button(
                    onClick = onAttemptLegacyKeyRecovery,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text("Recover Legacy v1.0 Key & Open")
                }
                Spacer(Modifier.height(10.dp))
            }

            Button(
                onClick = onCreateSafetyBackup,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Create Safety Backup Copy")
            }
            Spacer(Modifier.height(10.dp))

            OutlinedButton(
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Retry Opening Database")
            }
            Spacer(Modifier.height(8.dp))

            OutlinedButton(
                onClick = onBackToCalculator,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Back to Calculator")
            }
            Spacer(Modifier.height(16.dp))

            if (!showResetBox) {
                OutlinedButton(
                    onClick = { showResetBox = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Archive Old DB & Start Fresh")
                }
            } else {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "VaultShield will FIRST save a verified copy of ${diagnostics.dbName} and its sidecar files inside recovery_backups/, and only then move the old file aside so a fresh database can be created. Existing encrypted blobs will NOT be deleted.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        OutlinedTextField(
                            value = confirmText,
                            onValueChange = { confirmText = it },
                            label = { Text("Type RESET to confirm") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = onConfirmBackupAndReset,
                            enabled = confirmText.trim() == "RESET",
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Text("Backup Copy & Start Fresh DB")
                        }
                    }
                }
            }
        }
    }
}
