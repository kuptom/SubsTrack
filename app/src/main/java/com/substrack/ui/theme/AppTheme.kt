package com.substrack.ui.theme

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.substrack.LocalStatusPalette
import com.substrack.SubsTrackTheme
import com.substrack.data.PredefinedService
import com.substrack.data.ThemePreference
import com.substrack.data.ThemeSetting

@Composable
fun SubsTrackTheme(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val themeSetting by ThemePreference.getThemeSettingFlow(context).collectAsState(
        initial = ThemeSetting.SYSTEM
    )

    val isDark = when (themeSetting) {
        ThemeSetting.DARK -> true
        ThemeSetting.LIGHT -> false
        ThemeSetting.SYSTEM -> isSystemInDarkTheme()
    }

    // Keep the status bar icon appearance in sync with the app's theme setting
    // (enableEdgeToEdge() follows the system dark mode, not our own preference).
    val view = LocalView.current
    DisposableEffect(isDark) {
        val window = (view.context as? ComponentActivity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDark
        }
        onDispose { }
    }

    CompositionLocalProvider(
        LocalStatusPalette provides if (isDark) SubsTrackTheme.DarkStatusPalette else SubsTrackTheme.LightStatusPalette
    ) {
        MaterialTheme(
            colorScheme = if (isDark) SubsTrackTheme.DarkColorScheme else SubsTrackTheme.LightColorScheme,
            content = content
        )
    }
}

/**
 * Get the current color scheme based on theme setting.
 */
@Composable
fun getCurrentColorScheme(themeSetting: ThemeSetting): androidx.compose.material3.ColorScheme {
    val isDark = when (themeSetting) {
        ThemeSetting.DARK -> true
        ThemeSetting.LIGHT -> false
        ThemeSetting.SYSTEM -> isSystemInDarkTheme()
    }
    return if (isDark) SubsTrackTheme.DarkColorScheme else SubsTrackTheme.LightColorScheme
}

/**
 * Resolves an icon string to a drawable resource ID, or returns 0 if not a predefined service.
 */
fun Context.resolveIconResId(icon: String): Int {
    if (!PredefinedService.isPredefinedIcon(icon)) return 0
    try {
        val resId = resources.getIdentifier(
            icon,
            "drawable",
            packageName
        )
        return if (resId > 0) resId else 0
    } catch (e: Exception) {
        return 0
    }
}