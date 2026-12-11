package com.paul.launcher

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.github.takahirom.roborazzi.captureRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class ThemeSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(LauncherSettings(themedIcons = true))

    private fun show() {
        compose.setContent { LauncherTheme { ThemePage(state, { state = it }, onBack = {}) } }
    }

    @Test
    fun switchesStillToggleTheirSettings() {
        show()
        compose.onNodeWithText("System colours (Material You)").performClick()
        assertEquals(false, state.wallpaperColors)
        compose.onNodeWithText("Themed icons").performClick()
        assertEquals(false, state.themedIcons)
    }

    @Test
    fun theTwoSwitchesAreOneGroupTwoDpApart() {
        show()
        val wallpaper = compose.onNodeWithText("System colours (Material You)").getBoundsInRoot()
        val icons = compose.onNodeWithText("Themed icons").getBoundsInRoot()

        assertEquals(2.dp.value, (icons.top - wallpaper.bottom).value, 0.1f)
        assertEquals(wallpaper.left, icons.left)
        assertEquals(wallpaper.right, icons.right)
    }

    @Test
    fun themeTilesAre8dpApart() {
        show()
        val tiles = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).fetchSemanticsNodes()
            .map { it.boundsInRoot }
        assertEquals(3, tiles.size)
        val density = compose.density.density
        tiles.zipWithNext { a, b -> assertEquals(8f, (b.left - a.right) / density, 1f) }
    }

    @Test
    fun theIconsSampleKeepsItsFullWidthBelowTheSwitch() {
        show()
        val row = compose.onNodeWithText("Themed icons").getBoundsInRoot()
        val sample = compose.onNodeWithTag(IconsSampleTag, useUnmergedTree = true).getBoundsInRoot()

        // Two groups of three 36 dp icons 8 dp apart, 24 dp between the groups.
        assertEquals((2 * (3 * 36 + 2 * 8) + 24).toFloat(), sample.width.value, 0.1f)
        assertEquals(row.left.value + 56f, sample.left.value, 0.1f)
        assertTrue(sample.right <= row.right - 16.dp)
    }

    @Test
    fun themePageScreenshot() {
        show()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/ThemeSettings.png")
    }
}
