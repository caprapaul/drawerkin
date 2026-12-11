package com.paul.launcher.ui.theme

import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.paul.launcher.ThemeMode

enum class SchemeKind { Light, Dark, DynamicLight, DynamicDark }

private const val DYNAMIC_COLOR_MIN_SDK = Build.VERSION_CODES.S

/** The scheme for [dark]: wallpaper-derived (dynamic) only when [wallpaperColors] is on and the SDK has them. */
fun chooseSchemeKind(dark: Boolean, wallpaperColors: Boolean, sdkInt: Int): SchemeKind = when {
    wallpaperColors && sdkInt >= DYNAMIC_COLOR_MIN_SDK -> if (dark) SchemeKind.DynamicDark else SchemeKind.DynamicLight
    else -> if (dark) SchemeKind.Dark else SchemeKind.Light
}

/** Dark when [themeMode] says so, or follows the system's setting for [ThemeMode.System]. */
internal fun isDark(themeMode: ThemeMode, systemDark: Boolean): Boolean = when (themeMode) {
    ThemeMode.System -> systemDark
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

/** Whether the status and navigation bars use their dark style (light icons): the app's own dark, not the system's. */
internal fun systemBarsDark(themeMode: ThemeMode, systemDark: Boolean): Boolean = isDark(themeMode, systemDark)

// chooseSchemeKind only returns Dynamic* when SDK_INT >= 31, which lint cannot see.
@SuppressLint("NewApi")
@Composable
fun LauncherTheme(
    themeMode: ThemeMode = ThemeMode.System,
    wallpaperColors: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme = when (chooseSchemeKind(isDark(themeMode, isSystemInDarkTheme()), wallpaperColors, Build.VERSION.SDK_INT)) {
        SchemeKind.DynamicDark -> dynamicDarkColorScheme(context)
        SchemeKind.DynamicLight -> dynamicLightColorScheme(context)
        SchemeKind.Dark -> darkColorScheme()
        SchemeKind.Light -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, shapes = LauncherShapes, content = content)
}
