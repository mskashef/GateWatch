package com.mskashef.gatewatch.ui.theme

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
import com.mskashef.gatewatch.data.ThemeMode

private val LightColors = lightColorScheme(
    primary = Color(0xFF00798C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBDEAF3),
    onPrimaryContainer = Color(0xFF002026),
    secondary = Color(0xFF3F6170),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD2E5EE),
    onSecondaryContainer = Color(0xFF0A1F28),
    tertiary = Color(0xFF00897B),
    onTertiary = Color.White,
    background = Color(0xFFF6F8FA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFECEFF3),
    onSurfaceVariant = Color(0xFF444C54)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4DD0E1),
    onPrimary = Color(0xFF00363E),
    primaryContainer = Color(0xFF004F5C),
    onPrimaryContainer = Color(0xFFBDEAF3),
    secondary = Color(0xFFB0C9D4),
    onSecondary = Color(0xFF1A333E),
    secondaryContainer = Color(0xFF2D4A57),
    onSecondaryContainer = Color(0xFFD2E5EE),
    tertiary = Color(0xFF4DB6AC),
    onTertiary = Color(0xFF003731),
    background = Color(0xFF0F1317),
    surface = Color(0xFF171C22),
    surfaceVariant = Color(0xFF232A33),
    onSurfaceVariant = Color(0xFFBFC8D0)
)

@Composable
fun GateWatchTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }

    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> DarkColors
        else -> LightColors
    }

    val colorScheme = if (themeMode == ThemeMode.AMOLED) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainer = Color(0xFF0A0D10),
            surfaceContainerLow = Color.Black,
            surfaceContainerHigh = Color(0xFF12161B)
        )
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = GateWatchTypography,
        content = content
    )
}
