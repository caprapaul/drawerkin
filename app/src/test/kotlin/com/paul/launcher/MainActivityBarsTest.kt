package com.paul.launcher

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Color
import android.os.Handler
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWallpaperManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityBarsTest {
    @Test
    @Suppress("DEPRECATION")
    fun navigationBarIsTransparentWithoutContrastScrim() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val window = activity.window
                assertEquals(Color.TRANSPARENT, window.navigationBarColor)
                assertEquals(Color.TRANSPARENT, window.statusBarColor)
                assertFalse(window.isNavigationBarContrastEnforced)
                assertFalse(window.isStatusBarContrastEnforced)
            }
        }
    }

    private fun newIntent(activity: MainActivity, intent: Intent) =
        InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, intent)

    @Test
    fun editLayoutIntentIsNotAHomePress() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                newIntent(activity, Intent(ACTION_EDIT_LAYOUT).putExtra(EXTRA_DRAWER_ID, "apps"))
                assertEquals(0, activity.homePresses.intValue)
                assertEquals(EditRequest(1, "apps"), activity.editRequest.value)

                newIntent(activity, Intent(ACTION_EDIT_LAYOUT).putExtra(EXTRA_DRAWER_ID, "apps"))
                assertEquals(0, activity.homePresses.intValue)
                assertEquals(EditRequest(2, "apps"), activity.editRequest.value)

                newIntent(activity, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
                assertEquals(1, activity.homePresses.intValue)
                assertEquals(EditRequest(2, "apps"), activity.editRequest.value)
            }
        }
    }

    @Test
    fun editLayoutIntentThatStartsTheActivityIsARequest() {
        val intent = Intent(ApplicationProvider.getApplicationContext<android.content.Context>(), MainActivity::class.java)
            .setAction(ACTION_EDIT_LAYOUT).putExtra(EXTRA_DRAWER_ID, "apps")
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(EditRequest(1, "apps"), activity.editRequest.value)
                assertEquals(0, activity.homePresses.intValue)
            }
        }
    }

    @Test
    fun backOutOfAnEditLayoutRequestReturnsToSettings() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                newIntent(activity, Intent(ACTION_EDIT_LAYOUT).putExtra(EXTRA_DRAWER_ID, "apps"))
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            val started = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).nextStartedActivity
            assertEquals(SettingsActivity::class.java.name, started.component?.className)
            assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            assertFalse(started.hasExtra(EXTRA_SETTINGS_PAGE))
        }
    }

    @Test
    fun contentHasAWidgetConfigurer() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { assertNotNull(it.configurerInContent) }
        }
    }

    @Test
    fun reconfigureResultLeavesAPendingAddWidgetFlowUntouched() {
        assertTrue(REQUEST_RECONFIGURE_WIDGET != 1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.addWidgetFlow.restoreState(
                    mapOf("drawer" to "apps", "id" to "7", "rows" to "2", "step" to AddWidgetFlow.Step.Configure.name),
                )
                val pending = activity.addWidgetFlow.pending
                assertNotNull(pending)
                val onResult = MainActivity::class.java.getDeclaredMethod(
                    "onActivityResult", Int::class.java, Int::class.java, Intent::class.java,
                )
                onResult.invoke(activity, REQUEST_RECONFIGURE_WIDGET, android.app.Activity.RESULT_CANCELED, null)
                assertEquals(pending, activity.addWidgetFlow.pending)
            }
        }
    }

    @Test
    fun barIconsFollowTheThemeMode() {
        assertEquals(false, lightNavIcons(ThemeMode.Dark))
        assertEquals(true, lightNavIcons(ThemeMode.Light))
    }

    @Test
    fun wallpaperBackgroundOverADarkWallpaperGetsLightIcons() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = SettingsStore.from(context)
        val settings = store.load(ScreenDp(360, 800))
        store.save(
            settings.copy(
                themeMode = ThemeMode.Light,
                drawers = settings.drawers.map { if (it.id == HOME_ID) it.copy(background = DrawerBackground.Wallpaper) else it },
            ),
        )
        // Robolectric's wallpaper has no colours, so it counts as dark.
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                assertFalse(controller.isAppearanceLightStatusBars)
                assertFalse(controller.isAppearanceLightNavigationBars)
            }
        }
    }

    @Test
    @Config(shadows = [ColoursWallpaperManager::class])
    fun wallpaperBackgroundFollowsTheWallpapersBrightness() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = SettingsStore.from(context)
        val settings = store.load(ScreenDp(360, 800))
        store.save(settings.copy(drawers = settings.drawers.map { if (it.id == HOME_ID) it.copy(background = DrawerBackground.Wallpaper) else it }))
        val light = WallpaperColors(android.graphics.Color.valueOf(Color.WHITE), null, null, WallpaperColors.HINT_SUPPORTS_DARK_TEXT)
        val dark = WallpaperColors(android.graphics.Color.valueOf(Color.BLACK), null, null, 0)
        ColoursWallpaperManager.colors = light
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertFalse(lightStatusIcons(scenario))

            // Changed in another app while the launcher was away: read again when it comes back.
            scenario.moveToState(Lifecycle.State.CREATED)
            ColoursWallpaperManager.colors = dark
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertTrue(lightStatusIcons(scenario))

            // A live wallpaper's colours change while the launcher is shown.
            ColoursWallpaperManager.colors = light
            ColoursWallpaperManager.listeners.toList().forEach { it.onColorsChanged(light, WallpaperManager.FLAG_SYSTEM) }
            assertFalse(lightStatusIcons(scenario))
        }
        assertTrue(ColoursWallpaperManager.listeners.isEmpty())
    }

    /** Whether the status bar's icons are light (its appearance dark). */
    private fun lightStatusIcons(scenario: ActivityScenario<MainActivity>): Boolean {
        var lightIcons = false
        scenario.onActivity { activity ->
            lightIcons = !WindowCompat.getInsetsController(activity.window, activity.window.decorView).isAppearanceLightStatusBars
        }
        return lightIcons
    }

    @After
    fun resetWallpaper() {
        ColoursWallpaperManager.colors = null
        ColoursWallpaperManager.listeners.clear()
    }

    @Test
    fun wallpaperIsLightByItsHintsOrItsPrimaryColour() {
        assertTrue(wallpaperLightFrom(WallpaperColors.HINT_SUPPORTS_DARK_TEXT, 0.1f, 31))
        assertFalse(wallpaperLightFrom(0, 0.9f, 31))
        assertTrue(wallpaperLightFrom(null, 0.9f, 27))
        assertFalse(wallpaperLightFrom(null, 0.1f, 27))
        assertFalse(wallpaperLightFrom(null, 0.9f, 26))
        assertFalse(wallpaperLightFrom(null, null, 31))
        assertFalse(wallpaperLightFrom(null, null, 27))
    }

    private fun lightNavIcons(mode: ThemeMode): Boolean {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = SettingsStore.from(context)
        store.save(store.load(ScreenDp(360, 800)).copy(themeMode = mode))
        var light = false
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val view = activity.window.decorView
                light = WindowCompat.getInsetsController(activity.window, view).isAppearanceLightNavigationBars
            }
        }
        return light
    }
}

/** A wallpaper manager whose wallpaper has [colors], keeping the colour listeners added to it in [listeners]. */
@Implements(WallpaperManager::class)
class ColoursWallpaperManager : ShadowWallpaperManager() {
    @Implementation
    protected fun getWallpaperColors(@Suppress("UNUSED_PARAMETER") which: Int): WallpaperColors? = colors

    @Implementation
    protected fun addOnColorsChangedListener(listener: WallpaperManager.OnColorsChangedListener, @Suppress("UNUSED_PARAMETER") handler: Handler) {
        listeners += listener
    }

    @Implementation
    protected fun removeOnColorsChangedListener(listener: WallpaperManager.OnColorsChangedListener) {
        listeners -= listener
    }

    companion object {
        var colors: WallpaperColors? = null
        val listeners = mutableListOf<WallpaperManager.OnColorsChangedListener>()
    }
}
