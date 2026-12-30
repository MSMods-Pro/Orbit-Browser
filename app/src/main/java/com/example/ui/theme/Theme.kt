package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.data.model.ThemeMode

private val LightColorScheme = lightColorScheme(
    primary = OrbitLightPrimary,
    onPrimary = Color.White,
    primaryContainer = OrbitLightPrimaryContainer,
    onPrimaryContainer = OrbitLightOnPrimaryContainer,
    secondary = OrbitLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = OrbitLightSecondaryContainer,
    onSecondaryContainer = OrbitLightOnSecondaryContainer,
    tertiary = OrbitLightSecondary,
    onTertiary = Color.White,
    background = OrbitLightBackground,
    onBackground = OrbitLightText,
    surface = OrbitLightSurface,
    onSurface = OrbitLightText,
    surfaceVariant = OrbitLightSurfaceVariant,
    onSurfaceVariant = OrbitLightTextSecondary,
    outline = OrbitLightOutline,
    outlineVariant = OrbitLightOutlineVariant,
    error = OrbitErrorLight,
    onError = Color.White,
    errorContainer = OrbitErrorContainerLight,
    onErrorContainer = OrbitErrorLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = OrbitLightBackground,
    surfaceContainer = OrbitLightSurface,
    surfaceContainerHigh = OrbitLightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFE2E6F0),
)

private val DarkColorScheme = darkColorScheme(
    primary = OrbitDarkPrimary,
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = OrbitDarkPrimaryContainer,
    onPrimaryContainer = OrbitDarkOnPrimaryContainer,
    secondary = OrbitDarkSecondary,
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = OrbitDarkSecondaryContainer,
    onSecondaryContainer = OrbitDarkOnSecondaryContainer,
    tertiary = OrbitDarkSecondary,
    onTertiary = Color(0xFF042F2E),
    background = OrbitDarkBackground,
    onBackground = OrbitDarkText,
    surface = OrbitDarkSurface,
    onSurface = OrbitDarkText,
    surfaceVariant = OrbitDarkSurfaceVariant,
    onSurfaceVariant = OrbitDarkTextSecondary,
    outline = OrbitDarkOutline,
    outlineVariant = OrbitDarkOutlineVariant,
    error = OrbitErrorDark,
    onError = Color(0xFF450A0A),
    errorContainer = OrbitErrorContainerDark,
    onErrorContainer = OrbitErrorDark,
    surfaceContainerLowest = Color(0xFF0A0D18),
    surfaceContainerLow = OrbitDarkBackground,
    surfaceContainer = OrbitDarkSurface,
    surfaceContainerHigh = OrbitDarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF2D3554),
)

@Composable
fun OrbitBrowserTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = OrbitTypography,
        shapes = OrbitShapes,
        content = content,
    )
}
