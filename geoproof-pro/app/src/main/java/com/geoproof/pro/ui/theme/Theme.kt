package com.geoproof.pro.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.geoproof.pro.data.settings.ThemeMode

object GpColors {
    val Navy = Color(0xFF0B2545)
    val NavyLight = Color(0xFF13315C)
    val Teal = Color(0xFF2EC4B6)
    val TealDeep = Color(0xFF1B998B)
    val Charcoal = Color(0xFF1F2933)
    val Warning = Color(0xFFE8A317)
    val Success = Color(0xFF2E9E6A)
}

private val Light = lightColorScheme(
    primary = GpColors.Navy, onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E3F5), onPrimaryContainer = GpColors.Navy,
    secondary = GpColors.TealDeep, onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDEFEB), onSecondaryContainer = Color(0xFF07332E),
    tertiary = GpColors.Teal, onTertiary = Color(0xFF00201D),
    background = Color(0xFFF6F8FB), onBackground = GpColors.Charcoal,
    surface = Color(0xFFFFFFFF), onSurface = GpColors.Charcoal,
    surfaceVariant = Color(0xFFE7ECF2), onSurfaceVariant = Color(0xFF52606D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF9FAFC),
    surfaceContainer = Color(0xFFF1F4F8), surfaceContainerHigh = Color(0xFFEAEFF4), surfaceContainerHighest = Color(0xFFE3E9EF),
    outline = Color(0xFF9AA5B1), outlineVariant = Color(0xFFD5DCE4),
    error = Color(0xFFB3261E), onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9CC3F5), onPrimary = Color(0xFF06203F),
    primaryContainer = GpColors.NavyLight, onPrimaryContainer = Color(0xFFD6E3F5),
    secondary = Color(0xFF4FD1C5), onSecondary = Color(0xFF003732),
    secondaryContainer = Color(0xFF0E4F49), onSecondaryContainer = Color(0xFFC6F3EE),
    tertiary = GpColors.Teal, onTertiary = Color(0xFF00201D),
    background = Color(0xFF0E1116), onBackground = Color(0xFFE6EAF0),
    surface = Color(0xFF12161C), onSurface = Color(0xFFE6EAF0),
    surfaceVariant = Color(0xFF232A33), onSurfaceVariant = Color(0xFFA9B4C0),
    surfaceContainerLowest = Color(0xFF0B0E12), surfaceContainerLow = Color(0xFF151A21),
    surfaceContainer = Color(0xFF191F27), surfaceContainerHigh = Color(0xFF20272F), surfaceContainerHighest = Color(0xFF29313A),
    outline = Color(0xFF5F6B78), outlineVariant = Color(0xFF39424D),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410),
)

private val AppTypography = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

val MonoSmall = TextStyle(fontSize = 12.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)

@Composable
fun GeoProofTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppTypography, content = content)
}
