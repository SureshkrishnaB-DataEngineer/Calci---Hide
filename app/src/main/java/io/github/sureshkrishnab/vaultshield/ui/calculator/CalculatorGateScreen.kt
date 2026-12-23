package io.github.sureshkrishnab.vaultshield.ui.calculator

import android.content.ClipData
import android.content.ClipDescription
import android.content.res.Configuration
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import kotlinx.coroutines.launch

/**
 * Clean, utilitarian working Calculator Gate on launch.
 * Entering `<MasterPIN>=` unlocks `vault_real.db`; entering `<DecoyPIN>=` unlocks `vault_decoy.db`.
 *
 * v1.1.0 updates:
 *  - U2: Quiet lockout — never renders a red countdown banner on the disguised calculator.
 *  - U3: Working RAD/DEG toggle; Recovery Key dialog opens on long-press of `=`.
 *  - U7: Responsive landscape layout with display on the left and keypad on the right.
 *  - S6: Enforces 6–12 digit PINs in setup and recovery dialogs.
 *  - S9: Marks copied Recovery Key with `EXTRA_IS_SENSITIVE` on API 33+.
 *  - F2: Supports showing a newly rotated Recovery Key after a reset.
 */
@Composable
fun CalculatorGateScreen(
    isSetupComplete: Boolean,
    lockoutRemainingSeconds: Long,
    statusHint: String?,
    rotatedRecoveryKey: String? = null,
    onDismissRotatedRecoveryKey: () -> Unit = {},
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
    var useRadians by remember { mutableStateOf(false) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var isDirectNumericEntry by remember { mutableStateOf(true) }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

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
        // Always calculate immediately (U1) and keep lockout visually quiet on the disguise (U2).
        when (val res = CalculatorEngine.evaluate(expression, useRadians = useRadians)) {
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
        if (candidatePin != null && lockoutRemainingSeconds <= 0L) {
            onEqualsCandidatePin(candidatePin)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF0E1117)
    ) {
        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Left pane: mode toggles + display
                Column(
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    TopModeRow(
                        scientificExpanded = scientificExpanded,
                        useRadians = useRadians,
                        onToggleSci = { scientificExpanded = !scientificExpanded },
                        onToggleAngleMode = { useRadians = !useRadians }
                    )
                    DisplayArea(
                        historyLine = historyLine,
                        displayText = if (expression.isEmpty()) displayResult else expression,
                        statusHint = statusHint,
                        fontSizeSp = 40,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
                // Right pane: keypad
                Column(
                    modifier = Modifier
                        .weight(1.2f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Bottom
                ) {
                    if (scientificExpanded) {
                        ScientificKeypad(buttonHeightDp = 34, onAppend = ::appendToken)
                        Spacer(Modifier.height(6.dp))
                    }
                    StandardKeypad(
                        buttonHeightDp = if (scientificExpanded) 42 else 54,
                        onClear = {
                            expression = ""
                            displayResult = "0"
                            historyLine = ""
                            isDirectNumericEntry = true
                        },
                        onBackspace = {
                            if (expression.isNotEmpty()) expression = expression.dropLast(1)
                        },
                        onAppend = ::appendToken,
                        onEquals = ::evaluateOrUnlock,
                        onEqualsLongPress = { showRecoveryDialog = true }
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                TopModeRow(
                    scientificExpanded = scientificExpanded,
                    useRadians = useRadians,
                    onToggleSci = { scientificExpanded = !scientificExpanded },
                    onToggleAngleMode = { useRadians = !useRadians }
                )
                DisplayArea(
                    historyLine = historyLine,
                    displayText = if (expression.isEmpty()) displayResult else expression,
                    statusHint = statusHint,
                    fontSizeSp = 52,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                HorizontalDivider(color = Color(0xFF1F2937))
                Spacer(Modifier.height(12.dp))
                if (scientificExpanded) {
                    ScientificKeypad(buttonHeightDp = 46, onAppend = ::appendToken)
                    Spacer(Modifier.height(8.dp))
                }
                StandardKeypad(
                    buttonHeightDp = 68,
                    onClear = {
                        expression = ""
                        displayResult = "0"
                        historyLine = ""
                        isDirectNumericEntry = true
                    },
                    onBackspace = {
                        if (expression.isNotEmpty()) expression = expression.dropLast(1)
                    },
                    onAppend = ::appendToken,
                    onEquals = ::evaluateOrUnlock,
                    onEqualsLongPress = { showRecoveryDialog = true }
                )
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

    if (!rotatedRecoveryKey.isNullOrBlank()) {
        RotatedRecoveryKeyDialog(
            recoveryKey = rotatedRecoveryKey,
            onDismiss = onDismissRotatedRecoveryKey
        )
    }
}

@Composable
private fun TopModeRow(
    scientificExpanded: Boolean,
    useRadians: Boolean,
    onToggleSci: () -> Unit,
    onToggleAngleMode: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterChip(
            selected = scientificExpanded,
            onClick = onToggleSci,
            label = { Text(if (scientificExpanded) "Basic" else "Sci") }
        )
        TextButton(
            onClick = onToggleAngleMode,
            modifier = Modifier.semantics {
                contentDescription = if (useRadians) "Angle mode: Radians. Tap for Degrees." else "Angle mode: Degrees. Tap for Radians."
            }
        ) {
            Text(
                text = if (useRadians) "RAD" else "DEG",
                color = if (useRadians) Color(0xFF4DB6AC) else Color(0xFF94A3B8),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun DisplayArea(
    historyLine: String,
    displayText: String,
    statusHint: String?,
    fontSizeSp: Int,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 12.dp),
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
            text = displayText,
            color = Color.White,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.Light,
            lineHeight = (fontSizeSp + 6).sp,
            maxLines = 2,
            textAlign = TextAlign.End,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics {
                contentDescription = "Calculator display: $displayText"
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
}

@Composable
private fun ScientificKeypad(
    buttonHeightDp: Int,
    onAppend: (String) -> Unit
) {
    val sciRows = listOf(
        listOf("sin(", "cos(", "tan(", "√("),
        listOf("ln(", "log(", "^", "!"),
        listOf("(", ")", "π", "e")
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in sciRows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (token in row) {
                    CalcButton(
                        label = token.removeSuffix("("),
                        description = "Insert ${token.removeSuffix("(")}",
                        bgColor = Color(0xFF161D29),
                        fgColor = Color(0xFF80CBC4),
                        modifier = Modifier
                            .weight(1f)
                            .height(buttonHeightDp.dp),
                        fontSize = 14,
                        onClick = { onAppend(token) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StandardKeypad(
    buttonHeightDp: Int,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
    onAppend: (String) -> Unit,
    onEquals: () -> Unit,
    onEqualsLongPress: () -> Unit
) {
    val spacing = if (buttonHeightDp < 50) 6.dp else 10.dp
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing)
        ) {
            CalcButton("C", "Clear calculator", Color(0xFF283042), Color(0xFFF87171), Modifier.weight(1f).height(buttonHeightDp.dp), onClick = onClear)
            CalcButton("⌫", "Backspace", Color(0xFF283042), Color.White, Modifier.weight(1f).height(buttonHeightDp.dp), isBackspace = true, onClick = onBackspace)
            CalcButton("%", "Percent", Color(0xFF283042), Color(0xFF4DB6AC), Modifier.weight(1f).height(buttonHeightDp.dp)) { onAppend("%") }
            CalcButton("÷", "Divide", Color(0xFF1E2B4D), Color(0xFF80CBC4), Modifier.weight(1f).height(buttonHeightDp.dp)) { onAppend("÷") }
        }

        val digitRows = listOf(
            Triple(listOf("7", "8", "9"), "×", "Multiply"),
            Triple(listOf("4", "5", "6"), "−", "Subtract"),
            Triple(listOf("1", "2", "3"), "+", "Add")
        )
        for ((digits, op, opDesc) in digitRows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing)
            ) {
                for (d in digits) {
                    CalcButton(d, "Digit $d", Color(0xFF181E2A), Color.White, Modifier.weight(1f).height(buttonHeightDp.dp)) {
                        onAppend(d)
                    }
                }
                CalcButton(op, opDesc, Color(0xFF1E2B4D), Color(0xFF80CBC4), Modifier.weight(1f).height(buttonHeightDp.dp)) {
                    onAppend(op)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing)
        ) {
            CalcButton("00", "Double zero", Color(0xFF181E2A), Color.White, Modifier.weight(1f).height(buttonHeightDp.dp)) { onAppend("00") }
            CalcButton("0", "Digit 0", Color(0xFF181E2A), Color.White, Modifier.weight(1f).height(buttonHeightDp.dp)) { onAppend("0") }
            CalcButton(".", "Decimal point", Color(0xFF181E2A), Color.White, Modifier.weight(1f).height(buttonHeightDp.dp)) { onAppend(".") }
            CalcButton(
                label = "=",
                description = "Equals. Long press for PIN recovery.",
                bgColor = Color(0xFF26A69A),
                fgColor = Color(0xFF062320),
                modifier = Modifier.weight(1f).height(buttonHeightDp.dp),
                onClick = onEquals,
                onLongClick = onEqualsLongPress
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalcButton(
    label: String,
    description: String,
    bgColor: Color,
    fgColor: Color,
    modifier: Modifier,
    fontSize: Int = 24,
    isBackspace: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .semantics { contentDescription = description }
    ) {
        if (isBackspace) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = null,
                tint = fgColor
            )
        } else {
            Text(
                text = label,
                color = fgColor,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private fun buildSensitiveClipData(label: String, secret: String): ClipData {
    return ClipData.newPlainText(label, secret).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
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
                text = "100% offline encrypted privacy vault. Type your PIN and press '=' inside the calculator to unlock. Long-press '=' if you ever need your Recovery Key.",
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
                            onValueChange = { if (it.length <= PinHasher.MAX_PIN_LENGTH && it.all(Char::isDigit)) masterPin = it },
                            label = { Text("Master PIN (${PinHasher.MIN_PIN_LENGTH}–${PinHasher.MAX_PIN_LENGTH} digits)") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = confirmPin,
                            onValueChange = { if (it.length <= PinHasher.MAX_PIN_LENGTH && it.all(Char::isDigit)) confirmPin = it },
                            label = { Text("Confirm Master PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = decoyPin,
                            onValueChange = { if (it.length <= PinHasher.MAX_PIN_LENGTH && it.all(Char::isDigit)) decoyPin = it },
                            label = { Text("Decoy Vault PIN (optional)") },
                            supportingText = { Text("Opens an isolated decoy vault with separate encryption keys.") },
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
                                        errorText = "Master PIN must be ${PinHasher.MIN_PIN_LENGTH} to ${PinHasher.MAX_PIN_LENGTH} digits."
                                    masterPin != confirmPin ->
                                        errorText = "PINs do not match."
                                    decoyPin.isNotEmpty() && !PinHasher.isValidPin(decoyPin) ->
                                        errorText = "Decoy PIN must be ${PinHasher.MIN_PIN_LENGTH} to ${PinHasher.MAX_PIN_LENGTH} digits."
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
                            text = "Shown once. There are no cloud servers to reset a forgotten PIN. Write this down safely — losing both your PIN and Recovery Key means permanent data loss.",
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
                                        ClipEntry(buildSensitiveClipData("VaultShield Recovery Key", recoveryKey))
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
                    "Enter your 16-character offline Recovery Key to unlock and re-wrap your vault under a new PIN. A fresh Recovery Key will be generated automatically.",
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
                    onValueChange = { if (it.length <= PinHasher.MAX_PIN_LENGTH && it.all(Char::isDigit)) newPin = it },
                    label = { Text("New Master PIN (${PinHasher.MIN_PIN_LENGTH}–${PinHasher.MAX_PIN_LENGTH} digits)") },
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

@Composable
private fun RotatedRecoveryKeyDialog(
    recoveryKey: String,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Save Your New Recovery Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Your old Recovery Key has been rotated and no longer works. Save this new key offline right now:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = recoveryKey,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        letterSpacing = 1.sp
                    )
                }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(
                                ClipEntry(buildSensitiveClipData("VaultShield Recovery Key", recoveryKey))
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Copy New Key")
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("I've Saved It") }
        }
    )
}
