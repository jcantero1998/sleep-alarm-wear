package com.sleepalarm.wear.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

private val SleepAlarmColorScheme = ColorScheme(
    primary = Color(0xFFB8C8FF),
    onPrimary = Color(0xFF132357),
    primaryContainer = Color(0xFF233059),
    onPrimaryContainer = Color(0xFFDDE3FF),
    secondary = Color(0xFFFFD180),
    onSecondary = Color(0xFF3E2800),
    secondaryContainer = Color(0xFF3D2E14),
    onSecondaryContainer = Color(0xFFFFE5B8),
    tertiary = Color(0xFF7CE8C8),
    onTertiary = Color(0xFF00382B),
    tertiaryContainer = Color(0xFF123A30),
    onTertiaryContainer = Color(0xFFC2F7E7),
    background = Color(0xFF000000),
    onBackground = Color(0xFFECEEF6),
    surfaceContainerLow = Color(0xFF12151E),
    surfaceContainer = Color(0xFF181C28),
    surfaceContainerHigh = Color(0xFF222738),
    onSurface = Color(0xFFECEEF6),
    onSurfaceVariant = Color(0xFFA7AEC4),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF3B181C),
    onErrorContainer = Color(0xFFFFB4AB)
)

@Composable
fun SleepAlarmTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SleepAlarmColorScheme,
        content = content
    )
}

@Composable
fun AmbientGlowBackground(
    glowColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor, Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.14f),
                        radius = size.maxDimension * 0.72f
                    )
                )
            },
        content = content
    )
}
