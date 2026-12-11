package com.paul.launcher.ui.theme

import androidx.activity.ComponentActivity
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.paul.launcher.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThemeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** The four corner radii of [shape] in dp (at 1 px per dp): top start, top end, bottom end, bottom start. */
    private fun corners(shape: CornerBasedShape): List<Float> {
        val size = Size(200f, 200f)
        val density = Density(1f)
        return listOf(shape.topStart, shape.topEnd, shape.bottomEnd, shape.bottomStart).map { it.toPx(size, density) }
    }

    @Test
    fun launcherThemeUsesTheMaterialCornerScale() {
        var shapes: androidx.compose.material3.Shapes? = null
        compose.setContent { LauncherTheme { shapes = MaterialTheme.shapes } }
        compose.waitForIdle()

        // The Material 3 defaults are the same scale, so only identity shows the theme passes its own.
        assertSame(LauncherShapes, shapes)
        assertEquals(RoundedCornerShape(28.dp), shapes?.extraLarge)
        assertEquals(RoundedCornerShape(12.dp), shapes?.medium)
    }

    @Test
    fun aGroupRowRoundsOnlyItsOuterCornersBy28dp() {
        assertEquals(listOf(28f, 28f, 4f, 4f), corners(groupShape(0, 3)))
        assertEquals(listOf(4f, 4f, 4f, 4f), corners(groupShape(1, 3)))
        assertEquals(listOf(4f, 4f, 28f, 28f), corners(groupShape(2, 3)))
        assertEquals(listOf(28f, 28f, 28f, 28f), corners(groupShape(0, 1)))
    }

    @Test
    fun staticSchemesBelowAndroid12() {
        for (wallpaperColors in listOf(true, false)) {
            assertEquals(SchemeKind.Light, chooseSchemeKind(dark = false, wallpaperColors = wallpaperColors, sdkInt = 30))
            assertEquals(SchemeKind.Dark, chooseSchemeKind(dark = true, wallpaperColors = wallpaperColors, sdkInt = 30))
        }
        assertEquals(SchemeKind.Light, chooseSchemeKind(dark = false, wallpaperColors = true, sdkInt = 26))
    }

    @Test
    fun dynamicSchemesFromAndroid12WhenWallpaperColoursAreOn() {
        assertEquals(SchemeKind.DynamicLight, chooseSchemeKind(dark = false, wallpaperColors = true, sdkInt = 31))
        assertEquals(SchemeKind.DynamicDark, chooseSchemeKind(dark = true, wallpaperColors = true, sdkInt = 31))
        assertEquals(SchemeKind.DynamicDark, chooseSchemeKind(dark = true, wallpaperColors = true, sdkInt = 35))
    }

    @Test
    fun staticSchemesWhenWallpaperColoursAreOff() {
        assertEquals(SchemeKind.Light, chooseSchemeKind(dark = false, wallpaperColors = false, sdkInt = 31))
        assertEquals(SchemeKind.Dark, chooseSchemeKind(dark = true, wallpaperColors = false, sdkInt = 35))
    }

    @Test
    fun darkFollowsTheSystemOnlyInSystemMode() {
        for (systemDark in listOf(true, false)) {
            assertEquals(systemDark, isDark(ThemeMode.System, systemDark))
            assertEquals(false, isDark(ThemeMode.Light, systemDark))
            assertEquals(true, isDark(ThemeMode.Dark, systemDark))
        }
    }

    @Test
    fun systemBarsFollowTheChosenModeNotTheSystem() {
        for (systemDark in listOf(true, false)) {
            assertEquals(systemDark, systemBarsDark(ThemeMode.System, systemDark))
            assertEquals(false, systemBarsDark(ThemeMode.Light, systemDark))
            assertEquals(true, systemBarsDark(ThemeMode.Dark, systemDark))
        }
    }
}
