package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class NetPulseTelemetryColors(
    val cyan: Color = CyberCyan,
    val emerald: Color = CyberEmerald,
    val amber: Color = CyberAmber,
    val red: Color = CyberRed,
    val violet: Color = CyberViolet,
    val gridLine: Color = CyberGridLine,
    val cardBorder: Color = CyberBorder,
    val textMuted: Color = CyberTextMuted,
)

val LocalTelemetryColors = staticCompositionLocalOf { NetPulseTelemetryColors() }

private val NetPulseDarkColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = Color(0xFF00242B),
    primaryContainer = CyberCyanContainer,
    onPrimaryContainer = CyberCyan,
    secondary = CyberEmerald,
    onSecondary = Color(0xFF002412),
    secondaryContainer = CyberEmeraldContainer,
    onSecondaryContainer = CyberEmerald,
    tertiary = CyberViolet,
    onTertiary = Color.White,
    background = CyberObsidian,
    onBackground = CyberTextPrimary,
    surface = CyberSurface,
    onSurface = CyberTextPrimary,
    surfaceVariant = CyberSurfaceElevated,
    onSurfaceVariant = CyberTextSecondary,
    surfaceContainerLowest = CyberObsidian,
    surfaceContainerLow = CyberSurface,
    surfaceContainer = CyberSurfaceElevated,
    surfaceContainerHigh = CyberSurfaceHighest,
    outline = CyberBorder,
    outlineVariant = CyberGridLine,
    error = CyberRed,
    onError = Color(0xFF33000B),
    errorContainer = CyberRedContainer,
    onErrorContainer = Color(0xFFFFB3C1),
)

private val NetPulseShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun NetPulseTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalTelemetryColors provides NetPulseTelemetryColors()) {
        MaterialTheme(
            colorScheme = NetPulseDarkColorScheme,
            typography = NetPulseTypography,
            shapes = NetPulseShapes,
            content = content,
        )
    }
}
