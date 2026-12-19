package com.fur.fursmb.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = TechBlueLight,
    onPrimary = Color.Black,
    primaryContainer = TechBluePrimary,
    onPrimaryContainer = TechBlueContainer,
    secondary = TechBlueSecondary,
    onSecondary = Color.White,
    background = DarkSurface,
    onBackground = Color(0xFFE2E2E6),
    surface = DarkSurfaceVariant,
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF293038),
    onSurfaceVariant = Color(0xFFC3C7CF),
    outline = Color(0xFF43474E)
)

private val LightColorScheme = lightColorScheme(
    primary = TechBluePrimary,
    onPrimary = Color.White,
    primaryContainer = TechBlueContainer,
    onPrimaryContainer = TechBlueOnContainer,
    secondary = TechBlueSecondary,
    onSecondary = Color.White,
    background = BackgroundLight,
    onBackground = TextDark,
    surface = SurfaceWhite,
    onSurface = TextDark,
    surfaceVariant = SurfaceSubtle,
    onSurfaceVariant = TextMuted,
    outline = OutlineLight
)

@Composable
fun FurSmbTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
