package io.github.mgs1994.nodevigil.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF1B6EF3),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E2FF),
    onPrimaryContainer = Color(0xFF001A41),
    secondary = Color(0xFF565E71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDAE2F9),
    onSecondaryContainer = Color(0xFF131C2B),
    tertiary = Color(0xFF146C2E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC4EED0),
    onTertiaryContainer = Color(0xFF072711),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surface = Color(0xFFF9F9FF),
    surfaceVariant = Color(0xFFE1E2EC)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF002438),
    primaryContainer = Color(0xFF0C354E),
    onPrimaryContainer = Color(0xFFCFEFFF),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF1E293B),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFE2E8F0),
    tertiary = Color(0xFF22C55E),
    onTertiary = Color(0xFF003915),
    tertiaryContainer = Color(0xFF0D3822),
    onTertiaryContainer = Color(0xFFBBF7D0),
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF5C1518),
    onErrorContainer = Color(0xFFFEE2E2),
    background = Color(0xFF07090F),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF07090F),
    onSurface = Color(0xFFF8FAFC),
    surfaceContainerLow = Color(0xFF0F131E),
    surfaceContainer = Color(0xFF121726),
    surfaceContainerHigh = Color(0xFF181F31),
    surfaceVariant = Color(0xFF1A2236),
    onSurfaceVariant = Color(0xFF94A3B8),
    outlineVariant = Color(0xFF232C40)
)

object StatusColors {
    val running = Color(0xFF22C55E)
    val paused = Color(0xFFF59E0B)
    val stopped = Color(0xFFEF4444)
    val updating = Color(0xFF38BDF8)
    val memoryPurple = Color(0xFF818CF8)

    val frostedBorder: Color
        @Composable get() = if (isSystemInDarkTheme()) {
            Color.White.copy(alpha = 0.08f)
        } else {
            Color(0xFF0F172A).copy(alpha = 0.09f)
        }

    val frostedCardBg: Color
        @Composable get() = if (isSystemInDarkTheme()) {
            Color(0xFF121726).copy(alpha = 0.88f)
        } else {
            Color.White.copy(alpha = 0.94f)
        }
}

@Composable
fun ServerMonitorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
