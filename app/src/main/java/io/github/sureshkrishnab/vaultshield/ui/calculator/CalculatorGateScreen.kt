package io.github.sureshkrishnab.vaultshield.ui.calculator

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sureshkrishnab.vaultshield.disguise.CalculatorEngine
import io.github.sureshkrishnab.vaultshield.security.PinHasher

/**
 * Clean, utilitarian working Calculator Gate on launch.
 * Entering `<MasterPIN>=` unlocks `vault_real.db`; entering `<DecoyPIN>=` unlocks `vault_decoy.db`.
 */
@Composable
fun CalculatorGateScreen(
    isSetupComplete: Boolean,
    lockoutRemainingSeconds: Long,
    statusHint: String?,
    onEqualsCandidatePin: (String) -> Unit,
    onRecoverWithKey: (recoveryKey: String, newPin: String) -> Unit,
    onCompleteInitialSetup: (masterPin: String, decoyPin: String?, recoveryKey: String) -> Unit
) {
    if (!isSetupComplete) {
        InitialSetupScreen(onCompleteInitialSetup = onCompleteInitialSetup)
        return
    }

    var expression by remember { mutableStateOf("") }
    var displayResult by remember { mutableStateOf("0") }
    var historyLine by remember { mutableStateOf("") }
    var scientificExpanded by remember { mutableStateOf(false) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var isDirectNumericEntry by remember { mutableStateOf(true) }

    fun appendToken(token: String) {
        if (expression == "Error") expression = ""
        if (token.any { !it.isDigit() }) {
            isDirectNumericEntry = false
        }
        expression += token
    }

    fun evaluateOrUnlock() {
        if (expression.isBlank()) return
        val candidatePin = if (isDirectNumericEntry) {
            CalculatorEngine.extractCandidatePin(expression)
        } else {
            null
        }
        if (candidatePin != null) {
            onEqualsCandidatePin(candidatePin)
        }
        when (val res = CalculatorEngine.evaluate(expression)) {
            is CalculatorEngine.EvalResult.Value -> {
                historyLine = "$expression ="
                displayResult = res.formatted
                expression = res.formatted
                isDirectNumericEntry = false
            }
            is CalculatorEngine.EvalResult.Error -> {
                historyLine = expression
                displayResult = res.message
                expression = ""
                isDirectNumericEntry = true
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF0E1117)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top controls (utilitarian scientific toggle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = scientificExpanded,
                    onClick = { scientificExpanded = !scientificExpanded },
                    label = { Text(if (scientificExpanded) "Basic" else "Sci") }
                )
                if (lockoutRemainingSeconds > 0L) {
                    Text(
                        text = "Try again in ${lockoutRemainingSeconds}s",
                        color = Color(0xFFF87171),
                        style = MaterialTheme.typography.labelMedium
                    )
                } else {
                    TextButton(onClick = { showRecoveryDialog = true }) {
                        Text(
                            text = "RAD",
                            color = Color(0xFF64748B),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            // Display area
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.End
            ) {
                if (historyLine.isNotEmpty()) {
                    Text(
                        text = historyLine,
                        color = Color(0xFF64748B),
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    text = if (expression.isEmpty()) displayResult else expression,
                    color = Color.White,
                    fontSize = 52.sp,
                    fontWeight = FontWeight.Light,
                    lineHeight = 58.sp,
                    maxLines = 2,
                    textAlign = TextAlign.End,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics {
                        contentDescription = "Calculator display: ${if (expression.isEmpty()) displayResult else expression}"
                    }
                )
                if (!statusHint.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = statusHint,
                        color = Color(0xFF94A3B8),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            HorizontalDivider(color = Color(0xFF1F2937))
            Spacer(Modifier.height(12.dp))

            if (scientificExpanded) {
                val sciRows = listOf(
                    listOf("sin(", "cos(", "tan(", "√("),
                    listOf("ln(", "log(", "^", "!"),
                    listOf("(", ")", "π", "e")
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in sciRows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (token in row) {
                                CalcButton(
                                    label = token.removeSuffix("("),
                                    description = "Insert ${token.removeSuffix("(")}",
                                    bgColor = Color(0xFF161D29),
                                    fgColor = Color(0xFF80CBC4),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp),
                                    fontSize = 15,
                                    onClick = { appendToken(token) }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // Standard keypad
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CalcButton("C", "Clear calculator", Color(0xFF283042), Color(0xFFF87171), Modifier.weight(1f).height(68.dp)) {
                        expression = ""
                        displayResult = "0"
                        historyLine = ""
                        isDirectNumericEntry = true
                    }
                    CalcButton("⌫", "Backspace", Color(0xFF283042), Color.White, Modifier.weight(1f).height(68.dp), isBackspace = true) {
                        if (expression.isNotEmpty()) expression = expression.dropLast(1)
                    }
                    CalcButton("%", "Percent", Color(0xFF283042), Color(0xFF4DB6AC), Modifier.weight(1f).height(68.dp)) {
                        appendToken("%")
                    }
                    CalcButton("÷", "Divide", Color(0xFF1E2B4D), Color(0xFF80CBC4), Modifier.weight(1f).height(68.dp)) {
                        appendToken("÷")
                    }
                }

                val digitRows = listOf(
                    Triple(listOf("7", "8", "9"), "×", "Multiply"),
                    Triple(listOf("4", "5", "6"), "−", "Subtract"),
                    Triple(listOf("1", "2", "3"), "+", "Add")
                )
                for ((digits, op, opDesc) in digitRows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (d in digits) {
                            CalcButton(d, "Digit $d", Color(0xFF181E2A), Color.White, Modifier.weight(1f).height(68.dp)) {
                                appendToken(d)
                            }
                        }
                        CalcButton(op, opDesc, Color(0xFF1E2B4D), Color(0xFF80CBC4), Modifier.weight(1f).height(68.dp)) {
                            appendToken(op)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CalcButton("00", "Double zero", Color(0xFF181E2A), Color.White, Modifier.weight(1f).height(68.dp)) {
                        appendToken("00")
                    }
                    CalcButton("0", "Digit 0", Color(0xFF181E2A), Color.White, Modifier.weight(1f).height(68.dp)) {
                        appendToken("0")
                    }
                    CalcButton(".", "Decimal point", Color(0xFF181E2A), Color.White, Modifier.weight(1f).height(68.dp)) {
                        appendToken(".")
                    }
                    CalcButton("=", "Equals", Color(0xFF26A69A), Color(0xFF062320), Modifier.weight(1f).height(68.dp)) {
                        evaluateOrUnlock()
                    }
                }
            }
        }
    }

    if (showRecoveryDialog) {
        RecoveryDialog(
            onDismiss = { showRecoveryDialog = false },
            onSubmit = { key, newPin ->
                showRecoveryDialog = false
                onRecoverWithKey(key, newPin)
            }
        )
    }
}

@Composable
private fun CalcButton(
    label: String,
    description: String,
    bgColor: Color,
    fgColor: Color,
    modifier: Modifier,
    fontSize: Int = 24,
    isBackspace: Boolean = false,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = bgColor,
            contentColor = fgColor
        ),
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.semantics { contentDescription = description }
    ) {
        if (isBackspace) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = null
            )
        } else {
            Text(
                text = label,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun InitialSetupScreen(
    onCompleteInitialSetup: (masterPin: String, decoyPin: String?, recoveryKey: String) -> Unit
) {
    var masterPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var decoyPin by remember { mutableStateOf("") }
    var step by remember { mutableStateOf(0) } // 0 = PINs, 1 = Recovery Key backup
    var errorText by remember { mutableStateOf<String?>(null) }
    val recoveryKey = remember { PinHasher.generateRecoveryKey() }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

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
                imageVector = Icons.Default.Shield,
                contentDescription = "VaultShield setup",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(bottom = 12.dp).height(52.dp)
            )
            Text(
                text = "Welcome to VaultShield",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "100% offline encrypted privacy vault. Type your PIN and press '=' inside the calculator to unlock.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))

            if (step == 0) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = masterPin,
                            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) masterPin = it },
                            label = { Text("Master PIN (4–12 digits)") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = confirmPin,
                            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) confirmPin = it },
                            label = { Text("Confirm Master PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = decoyPin,
                            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) decoyPin = it },
                            label = { Text("Decoy Vault PIN (optional)") },
                            supportingText = { Text("Opens a separate empty/harmless vault.") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (errorText != null) {
                            Text(
                                text = errorText!!,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Button(
                            onClick = {
                                when {
                                    !PinHasher.isValidPin(masterPin) ->
                                        errorText = "Master PIN must be 4 to 12 digits."
                                    masterPin != confirmPin ->
                                        errorText = "PINs do not match."
                                    decoyPin.isNotEmpty() && !PinHasher.isValidPin(decoyPin) ->
                                        errorText = "Decoy PIN must be 4 to 12 digits."
                                    decoyPin.isNotEmpty() && decoyPin == masterPin ->
                                        errorText = "Decoy PIN must differ from Master PIN."
                                    else -> {
                                        errorText = null
                                        step = 1
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text("Continue")
                        }
                    }
                }
            } else {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = "Offline recovery key",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = "Save Your Offline Recovery Key",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Shown once. There are no cloud servers to reset a forgotten PIN. Write this down safely.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = recoveryKey,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                letterSpacing = 1.sp
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    clipboard.setClipEntry(
                                        ClipEntry(ClipData.newPlainText("VaultShield Recovery Key", recoveryKey))
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Copy Recovery Key")
                        }
                        Button(
                            onClick = {
                                onCompleteInitialSetup(
                                    masterPin,
                                    decoyPin.takeIf { it.isNotEmpty() },
                                    recoveryKey
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text("I've Saved It — Open Calculator")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecoveryDialog(
    onDismiss: () -> Unit,
    onSubmit: (recoveryKey: String, newPin: String) -> Unit
) {
    var key by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset Master PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Enter your 16-character offline Recovery Key to reset your PIN.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("XXXX-XXXX-XXXX-XXXX") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) newPin = it },
                    label = { Text("New Master PIN (4–12 digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(key, newPin) },
                enabled = key.isNotBlank() && PinHasher.isValidPin(newPin)
            ) { Text("Reset") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
