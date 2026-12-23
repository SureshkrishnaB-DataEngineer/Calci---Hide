package io.github.sureshkrishnab.vaultshield.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.sureshkrishnab.vaultshield.data.local.ThemeMode

// Material 3 "Calm Focus" palette: Deep Indigo primary + Soft Teal accent
val IndigoPrimary = Color(0xFF1E2B4D)
val IndigoLight = Color(0xFF3A4E7A)
val IndigoDark = Color(0xFF121B33)
val SoftTeal = Color(0xFF26A69A)
val SoftTealLight = Color(0xFF4DB6AC)
val SoftTealContainerDark = Color(0xFF163D3A)
val SoftTealContainerLight = Color(0xFFD5F2EE)

val SurfaceLight = Color(0xFFF6F8FC)
val CardLight = Color(0xFFFFFFFF)
val OnSurfaceLight = Color(0xFF141B2D)
val MutedLight = Color(0xFF5D6A82)

val SurfaceDark = Color(0xFF0B1220)
val CardDark = Color(0xFF151E32)
val OnSurfaceDark = Color(0xFFE9EEF8)
val MutedDark = Color(0xFF94A3B8)

val DangerColor = Color(0xFFDC2626)
val WarningColor = Color(0xFFD97706)
val SuccessColor = Color(0xFF16A34A)

private val LightColors = lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE3F5),
    onPrimaryContainer = IndigoDark,
    secondary = SoftTeal,
    onSecondary = Color.White,
    secondaryContainer = SoftTealContainerLight,
    onSecondaryContainer = Color(0xFF0B3D38),
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = CardLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = Color(0xFFECEFF6),
    onSurfaceVariant = MutedLight,
    error = DangerColor,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = SoftTealLight,
    onPrimary = Color(0xFF062320),
    primaryContainer = IndigoPrimary,
    onPrimaryContainer = OnSurfaceDark,
    secondary = SoftTealLight,
    onSecondary = Color(0xFF062320),
    secondaryContainer = SoftTealContainerDark,
    onSecondaryContainer = Color(0xFFB2DFDB),
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = CardDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = Color(0xFF1F2A44),
    onSurfaceVariant = MutedDark,
    error = Color(0xFFF87171),
    onError = Color(0xFF3B0A0A)
)

private val TabularTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 48.sp,
        lineHeight = 56.sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        fontFeatureSettings = "tnum"
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontFeatureSettings = "tnum"
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum"
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum"
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun VaultShieldTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = TabularTypography,
        content = content
    )
}
