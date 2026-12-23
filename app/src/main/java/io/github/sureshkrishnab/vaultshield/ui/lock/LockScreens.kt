package io.github.sureshkrishnab.vaultshield.ui.lock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.hypot

@Composable
fun AppLockOverlayScreen(
    appName: String,
    packageName: String,
    errorMessage: String?,
    showPatternOption: Boolean,
    usePinMode: Boolean,
    canUseBiometric: Boolean,
    lockoutUntilMillis: Long,
    onToggleMode: () -> Unit,
    onBiometricClick: () -> Unit,
    onCancelToHome: () -> Unit,
    onSubmitSecret: (secret: String, isPattern: Boolean) -> Unit
) {
    var enteredPin by remember { mutableStateOf("") }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(lockoutUntilMillis) {
        while (lockoutUntilMillis > System.currentTimeMillis()) {
            nowMillis = System.currentTimeMillis()
            delay(500L)
        }
        nowMillis = System.currentTimeMillis()
    }

    val remainingLockoutSec = ((lockoutUntilMillis - nowMillis) / 1000L).coerceAtLeast(0L)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF0B1220)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(Color(0xFF1E2B4D), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked app shield",
                        tint = Color(0xFF4DB6AC),
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = appName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                if (packageName.isNotBlank()) {
                    Text(
                        text = "Protected by VaultShield",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF94A3B8)
                    )
                }
                Spacer(Modifier.height(20.dp))
                if (remainingLockoutSec > 0L) {
                    Text(
                        text = "Locked out for ${remainingLockoutSec}s",
                        color = Color(0xFFF87171),
                        style = MaterialTheme.typography.titleMedium
                    )
                } else if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFF87171),
                        style = MaterialTheme.typography.bodyLarge
                    )
                } else {
                    Text(
                        text = if (usePinMode) {
                            if (enteredPin.isEmpty()) "Enter PIN" else "●".repeat(enteredPin.length)
                        } else {
                            "Draw your unlock pattern"
                        },
                        color = Color.White,
                        fontSize = 22.sp,
                        letterSpacing = 4.sp
                    )
                }
            }

            if (usePinMode) {
                PinPad(
                    enabled = remainingLockoutSec == 0L,
                    onDigit = { digit ->
                        if (enteredPin.length < 12) enteredPin += digit
                    },
                    onBackspace = {
                        if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1)
                    },
                    onSubmit = {
                        if (enteredPin.length >= io.github.sureshkrishnab.vaultshield.security.PinHasher.MIN_PIN_LENGTH) {
                            onSubmitSecret(enteredPin, false)
                            enteredPin = ""
                        }
                    }
                )
            } else {
                PatternLockGrid(
                    modifier = Modifier.size(280.dp),
                    enabled = remainingLockoutSec == 0L,
                    onPatternComplete = { pattern ->
                        if (pattern.length >= 4) {
                            onSubmitSecret(pattern, true)
                        }
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onCancelToHome) {
                    Text("Home", color = Color(0xFF94A3B8))
                }
                if (canUseBiometric) {
                    FilledTonalButton(onClick = onBiometricClick) {
                        Icon(Icons.Default.Fingerprint, contentDescription = "Use biometric")
                        Spacer(Modifier.width(6.dp))
                        Text("Biometric")
                    }
                }
                if (showPatternOption) {
                    TextButton(onClick = {
                        enteredPin = ""
                        onToggleMode()
                    }) {
                        Text(
                            if (usePinMode) "Pattern" else "Use PIN",
                            color = Color(0xFF4DB6AC)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PinPad(
    enabled: Boolean = true,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (digit in row) {
                    Button(
                        onClick = { onDigit(digit) },
                        enabled = enabled,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF151E32),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(width = 84.dp, height = 64.dp)
                            .semantics { contentDescription = "Digit $digit" }
                    ) {
                        Text(digit, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(
                onClick = onBackspace,
                enabled = enabled,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF1F2A44),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .size(width = 84.dp, height = 64.dp)
                    .semantics { contentDescription = "Delete last digit" }
            ) {
                Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = null)
            }
            Button(
                onClick = { onDigit("0") },
                enabled = enabled,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF151E32),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .size(width = 84.dp, height = 64.dp)
                    .semantics { contentDescription = "Digit 0" }
            ) {
                Text("0", fontSize = 24.sp, fontWeight = FontWeight.Medium)
            }
            Button(
                onClick = onSubmit,
                enabled = enabled,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF4DB6AC),
                    contentColor = Color(0xFF062320)
                ),
                modifier = Modifier
                    .size(width = 84.dp, height = 64.dp)
                    .semantics { contentDescription = "Confirm PIN" }
            ) {
                Text("OK", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun PatternLockGrid(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onPatternComplete: (String) -> Unit
) {
    val selectedNodes = remember { mutableStateListOf<Int>() }
    var dragPos by remember { mutableStateOf<Offset?>(null) }
    var gridSize by remember { mutableStateOf(IntSize.Zero) }

    fun nodeCenters(size: IntSize): List<Offset> {
        if (size.width == 0 || size.height == 0) return emptyList()
        val cellW = size.width / 3f
        val cellH = size.height / 3f
        return List(9) { index ->
            val row = index / 3
            val col = index % 3
            Offset(col * cellW + cellW / 2f, row * cellH + cellH / 2f)
        }
    }

    fun hitTest(point: Offset, centers: List<Offset>): Int? {
        val radius = (minOf(gridSize.width, gridSize.height) / 6f) * 0.8f
        return centers.indexOfFirst { hypot(point.x - it.x, point.y - it.y) <= radius }
            .takeIf { it >= 0 }
    }

    Box(
        modifier = modifier
            .onSizeChanged { gridSize = it }
            .semantics { contentDescription = "3 by 3 pattern lock grid. PIN alternative is available below." }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { start ->
                        selectedNodes.clear()
                        dragPos = start
                        hitTest(start, nodeCenters(gridSize))?.let { selectedNodes.add(it) }
                    },
                    onDrag = { change, _ ->
                        val pos = change.position
                        dragPos = pos
                        val hit = hitTest(pos, nodeCenters(gridSize))
                        if (hit != null && hit !in selectedNodes) {
                            selectedNodes.add(hit)
                        }
                    },
                    onDragEnd = {
                        val pattern = selectedNodes.joinToString("")
                        selectedNodes.clear()
                        dragPos = null
                        if (pattern.isNotEmpty()) onPatternComplete(pattern)
                    },
                    onDragCancel = {
                        selectedNodes.clear()
                        dragPos = null
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centers = nodeCenters(IntSize(size.width.toInt(), size.height.toInt()))
            val lineColor = Color(0xFF4DB6AC)
            for (i in 0 until selectedNodes.size - 1) {
                drawLine(
                    color = lineColor,
                    start = centers[selectedNodes[i]],
                    end = centers[selectedNodes[i + 1]],
                    strokeWidth = 10f,
                    cap = StrokeCap.Round
                )
            }
            val currentDrag = dragPos
            if (selectedNodes.isNotEmpty() && currentDrag != null) {
                drawLine(
                    color = lineColor.copy(alpha = 0.6f),
                    start = centers[selectedNodes.last()],
                    end = currentDrag,
                    strokeWidth = 8f,
                    cap = StrokeCap.Round
                )
            }
            centers.forEachIndexed { idx, center ->
                val active = idx in selectedNodes
                drawCircle(
                    color = if (active) Color(0xFF4DB6AC).copy(alpha = 0.25f) else Color(0xFF1E293B),
                    radius = if (active) 36f else 28f,
                    center = center
                )
                drawCircle(
                    color = if (active) Color(0xFF4DB6AC) else Color(0xFF94A3B8),
                    radius = 12f,
                    center = center
                )
            }
        }
    }
}
