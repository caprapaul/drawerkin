package com.paul.launcher

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.paul.launcher.ui.theme.SchemeKind
import com.paul.launcher.ui.theme.chooseSchemeKind
import com.paul.launcher.ui.theme.groupShape

private const val WALLPAPER_COLOURS_MIN_SDK = Build.VERSION_CODES.S
private const val THEMED_ICONS_MIN_SDK = Build.VERSION_CODES.TIRAMISU
internal const val IconsSampleTag = "themeIconsSample"

/** The Theme page: light / dark / follow system as picture tiles, then the wallpaper colours and themed icons switches. */
@Composable
internal fun ThemePage(
    settings: LauncherSettings,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsPage(stringResource(R.string.category_theme), onBack, modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeTile(ThemeMode.Light, R.string.theme_light, R.drawable.ic_light_mode, settings.themeMode, onSettingsChange, settings, Modifier.weight(1f))
            ThemeTile(ThemeMode.Dark, R.string.theme_dark, R.drawable.ic_dark_mode, settings.themeMode, onSettingsChange, settings, Modifier.weight(1f))
            ThemeTile(ThemeMode.System, R.string.theme_follow_system, R.drawable.ic_contrast, settings.themeMode, onSettingsChange, settings, Modifier.weight(1f))
        }

        SettingsGroup {
            SettingsSwitchRow(
                headline = stringResource(R.string.theme_wallpaper_colours),
                checked = settings.wallpaperColors,
                onCheckedChange = { onSettingsChange(settings.copy(wallpaperColors = it)) },
                supporting = stringResource(R.string.theme_wallpaper_hint),
                leading = { Icon(painterResource(R.drawable.ic_wallpaper), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                enabled = Build.VERSION.SDK_INT >= WALLPAPER_COLOURS_MIN_SDK,
                shape = groupShape(0, 2),
            ) { WallpaperSample() }
            SettingsSwitchRow(
                headline = stringResource(R.string.theme_themed_icons),
                checked = settings.themedIcons,
                onCheckedChange = { onSettingsChange(settings.copy(themedIcons = it)) },
                supporting = stringResource(R.string.theme_themed_icons_hint),
                leading = { Icon(painterResource(R.drawable.ic_grid), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                enabled = Build.VERSION.SDK_INT >= THEMED_ICONS_MIN_SDK,
                shape = groupShape(1, 2),
            ) { IconsSample() }
        }
    }
}

/** The colour scheme the app uses in the light or dark palette, wallpaper-derived when that is on. */
@SuppressLint("NewApi") // chooseSchemeKind only returns Dynamic* when SDK_INT >= 31, which lint cannot see.
@Composable
private fun previewScheme(dark: Boolean, wallpaperColors: Boolean): ColorScheme {
    val context = LocalContext.current
    return when (chooseSchemeKind(dark, wallpaperColors, Build.VERSION.SDK_INT)) {
        SchemeKind.DynamicDark -> dynamicDarkColorScheme(context)
        SchemeKind.DynamicLight -> dynamicLightColorScheme(context)
        SchemeKind.Dark -> darkColorScheme()
        SchemeKind.Light -> lightColorScheme()
    }
}

@Composable
private fun ThemeTile(
    mode: ThemeMode,
    label: Int,
    icon: Int,
    selectedMode: ThemeMode,
    onSettingsChange: (LauncherSettings) -> Unit,
    settings: LauncherSettings,
    modifier: Modifier,
) {
    val selected = mode == selectedMode
    val accent = MaterialTheme.colorScheme.primary
    val text = stringResource(label)
    Column(
        modifier.selectable(selected, role = Role.RadioButton) { onSettingsChange(settings.copy(themeMode = mode)) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val shape = MaterialTheme.shapes.large
        val light = previewScheme(dark = false, wallpaperColors = settings.wallpaperColors)
        val dark = previewScheme(dark = true, wallpaperColors = settings.wallpaperColors)
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.6f).clip(shape)
                .border(if (selected) BorderStroke(3.dp, accent) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape),
        ) {
            when (mode) {
                ThemeMode.Light -> ThemePicture(light)
                ThemeMode.Dark -> ThemePicture(dark)
                ThemeMode.System -> {
                    ThemePicture(light)
                    Box(Modifier.fillMaxSize().clip(LowerRightHalf)) { ThemePicture(dark) }
                }
            }
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).background(accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val tint = if (selected) accent else MaterialTheme.colorScheme.onSurface
            Icon(painterResource(icon), null, Modifier.size(18.dp), tint = tint)
            Text(text, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
        }
    }
}

/** The half of its box below the diagonal from the top right to the bottom left. */
private val LowerRightHalf = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Generic(
        Path().apply {
            moveTo(size.width, 0f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        },
    )
}

/** A miniature settings list in the light or dark palette. */
@Composable
private fun ThemePicture(scheme: ColorScheme) {
    val bar = scheme.onSurfaceVariant
    val row = scheme.surfaceContainerHigh
    val dot = scheme.primaryContainer
    val pill = scheme.primary
    Column(
        Modifier.fillMaxSize().background(scheme.surface).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.padding(top = 6.dp, bottom = 4.dp).width(36.dp).height(6.dp).background(bar, CircleShape))
        repeat(5) { i ->
            Row(
                Modifier.fillMaxWidth().height(20.dp).background(row, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(10.dp).background(dot, CircleShape))
                Box(Modifier.weight(1f).height(3.dp).background(bar.copy(alpha = 0.5f), CircleShape))
                if (i % 2 == 1) Box(Modifier.width(10.dp).height(6.dp).background(pill, CircleShape))
            }
        }
    }
}

/** The real wallpaper's primary, secondary and tertiary colours; null below API 27 or when it has none. */
private fun wallpaperStops(context: Context): List<Color>? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
    val wallpaper = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) ?: return null
    return listOfNotNull(wallpaper.primaryColor, wallpaper.secondaryColor, wallpaper.tertiaryColor)
        .map { Color(it.toArgb()) }
        .takeIf { it.size >= 2 }
}

/** The wallpaper, an arrow, and the four colours of the current scheme it is turned into. */
@Composable
private fun WallpaperSample() {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val wallpaper = remember(context) { wallpaperStops(context) }
        ?: listOf(colors.tertiaryContainer, colors.primary, colors.secondary)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(40.dp).background(Brush.verticalGradient(wallpaper), CircleShape))
        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = colors.onSurfaceVariant)
        listOf(colors.primary, colors.primaryContainer, colors.secondaryContainer, colors.tertiaryContainer).forEach {
            Box(Modifier.size(28.dp).background(it, CircleShape).border(1.dp, colors.outlineVariant, CircleShape))
        }
    }
}

/** Three icons tinted with the theme beside the same three in their own colours. */
@Composable
private fun IconsSample() {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.testTag(IconsSampleTag), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        SampleGroup(stringResource(R.string.theme_icons_themed)) {
            SampleIcon(Icons.Filled.Call, null, colors.primaryContainer, colors.onPrimaryContainer)
            SampleIcon(null, R.drawable.ic_message, colors.primaryContainer, colors.onPrimaryContainer)
            SampleIcon(null, R.drawable.ic_camera, colors.primaryContainer, colors.onPrimaryContainer)
        }
        SampleGroup(stringResource(R.string.theme_icons_original)) {
            SampleIcon(Icons.Filled.Call, null, Color(0xFF2E7D32), Color.White)
            SampleIcon(null, R.drawable.ic_message, Color(0xFF1565C0), Color.White)
            SampleIcon(null, R.drawable.ic_camera, Color(0xFF455A64), Color.White)
        }
    }
}

@Composable
private fun SampleGroup(label: String, icons: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { icons() }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SampleIcon(vector: ImageVector?, drawable: Int?, container: Color, content: Color) {
    Box(Modifier.size(36.dp).background(container, CircleShape), contentAlignment = Alignment.Center) {
        val modifier = Modifier.size(20.dp)
        if (vector != null) Icon(vector, null, modifier, tint = content) else Icon(painterResource(drawable!!), null, modifier, tint = content)
    }
}
