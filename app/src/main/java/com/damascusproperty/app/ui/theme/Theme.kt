package com.damascusproperty.app.ui.theme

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

val Navy = Color(0xFF13294B)
val NavyLight = Color(0xFFA8C0EA)
val Green = Color(0xFF0E5141)
val GreenLight = Color(0xFF7CCFB0)
val Gold = Color(0xFFB8913A)
val Sand = Color(0xFFF6F4EF)

val Good = Color(0xFF1E8E5A)
val Warn = Color(0xFFD9822B)
val Bad = Color(0xFFC0392B)
val Muted = Color(0xFF7A869A)

private val Light = lightColorScheme(
    primary = Navy, onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE5F6), onPrimaryContainer = Navy,
    secondary = Green, onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5EEE5), onSecondaryContainer = Color(0xFF00281E),
    tertiary = Gold, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF5EAD0), onTertiaryContainer = Color(0xFF3D2E00),
    background = Sand, onBackground = Color(0xFF1B1C1E),
    surface = Color.White, onSurface = Color(0xFF1B1C1E),
    surfaceVariant = Color(0xFFECEAE4), onSurfaceVariant = Color(0xFF55595F),
    surfaceContainer = Color.White, surfaceContainerLow = Color.White, surfaceContainerHigh = Color(0xFFF2F0EB),
    outline = Color(0xFFC9C6BE), outlineVariant = Color(0xFFE6E3DC),
)

private val Dark = darkColorScheme(
    primary = NavyLight, onPrimary = Color(0xFF0A1C38),
    primaryContainer = Color(0xFF233D66), onPrimaryContainer = Color(0xFFDCE5F6),
    secondary = GreenLight, onSecondary = Color(0xFF00382A),
    secondaryContainer = Color(0xFF115E4B), onSecondaryContainer = Color(0xFFD5EEE5),
    tertiary = Color(0xFFE0BE6A), onTertiary = Color(0xFF3D2E00),
    tertiaryContainer = Color(0xFF574400), onTertiaryContainer = Color(0xFFF5EAD0),
    background = Color(0xFF0F1216), onBackground = Color(0xFFE3E4E6),
    surface = Color(0xFF171B20), onSurface = Color(0xFFE3E4E6),
    surfaceVariant = Color(0xFF262B31), onSurfaceVariant = Color(0xFFBAC0C7),
    surfaceContainer = Color(0xFF171B20), surfaceContainerLow = Color(0xFF171B20), surfaceContainerHigh = Color(0xFF1F242A),
    outline = Color(0xFF59616A), outlineVariant = Color(0xFF2F353C),
)

private val Type = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
fun DpiTheme(theme: String, content: @Composable () -> Unit) {
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}
