package com.koy.videodownloader.ui.theme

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
import com.koy.videodownloader.domain.model.ThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = KoyPrimary,
    onPrimary = Color.White,
    primaryContainer = KoySecondary,
    onPrimaryContainer = Color(0xFFD8E9FF),
    secondary = KoySecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1E2B5C),
    onSecondaryContainer = Color(0xFFD8E2FF),
    background = KoyDarkBackground,
    onBackground = KoyDarkOnSurface,
    surface = KoyDarkSurface,
    onSurface = KoyDarkOnSurface,
    surfaceVariant = KoyDarkSurfaceVariant,
    onSurfaceVariant = KoyDarkOnSurfaceVariant,
    outline = KoyDarkOutline,
    error = StatusError,
    onError = Color.White,
)

private val LightColorScheme = lightColorScheme(
    primary = KoyPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9F0FC),
    onPrimaryContainer = Color(0xFF0A324D),
    secondary = KoySecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE2FA),
    onSecondaryContainer = Color(0xFF121F52),
    background = KoyLightBackground,
    onBackground = KoyLightOnSurface,
    surface = KoyLightSurface,
    onSurface = KoyLightOnSurface,
    surfaceVariant = KoyLightSurfaceVariant,
    onSurfaceVariant = KoyLightOnSurfaceVariant,
    outline = KoyLightOutline,
    error = StatusError,
    onError = Color.White,
)

@Composable
fun KoyVideoDownloaderTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = KoyTypography,
        content = content,
    )
}
