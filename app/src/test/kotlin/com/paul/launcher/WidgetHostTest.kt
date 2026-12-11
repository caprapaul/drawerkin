package com.paul.launcher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.height
import androidx.test.espresso.Espresso
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowAppWidgetHost
import org.robolectric.shadows.ShadowAppWidgetHostView
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetHostTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun orphanIdsAreThoseNotKept() {
        assertEquals(listOf(3, 9), orphanWidgetIds(intArrayOf(3, 7, 9), setOf(7, 12)))
    }

    @Test
    fun orphanIdsEmptyWhenAllKept() {
        assertEquals(emptyList<Int>(), orphanWidgetIds(intArrayOf(3, 7), setOf(3, 7)))
    }

    @Test
    fun orphanIdsEmptyAllocated() {
        assertEquals(emptyList<Int>(), orphanWidgetIds(intArrayOf(), setOf(3)))
    }

    @Test
    fun leastSizeOfAResizableProviderIsItsMinimumResizeSize() {
        // 40 dp over 16 dp units rounds up to 3; 40 dp tall is under the 48 dp floor: 3 units.
        assertEquals(3 to 3, leastWidgetSize(40, 250, true, widgetHeightRange(40, 110, 0, true, 35), 16, 8))
    }

    @Test
    fun leastSizeFallsBackToMinWidthWithoutMinResizeWidth() {
        // 250 dp over 16 dp units rounds up to 16; 110 dp tall is 7 units.
        assertEquals(16 to 7, leastWidgetSize(0, 250, true, widgetHeightRange(0, 110, 0, true, 35), 20, 8))
    }

    @Test
    fun leastSizeKeepsTheDefaultWidthWithoutHorizontalResize() {
        assertEquals(12 to 3, leastWidgetSize(40, 250, false, widgetHeightRange(40, 110, 0, true, 35), 12, 8))
    }

    @Test
    fun leastSizeFollowsTheRowRangeAndIsClampedToTheDefault() {
        // 100 dp tall is 7 units; no width given is 1 unit.
        assertEquals(1 to 7, leastWidgetSize(0, 0, true, 100..640, 8, 9))
        // Larger than the default in both directions: the default.
        assertEquals(8 to 4, leastWidgetSize(250, 250, true, widgetHeightRange(0, 110, 0, true, 35), 8, 4))
    }

    @Test
    fun rowRangeFitsHeightRange() {
        // From the rows as tall as the lowest height to the most rows no taller than the highest.
        assertEquals(1..7, widgetRowRange(48..640, rowDp = 84))
        assertEquals(2..3, widgetRowRange(100..300, rowDp = 84))
        assertEquals(1..3, widgetRowRange(84..300, rowDp = 84))
        // Nothing fits above the lowest: just the lowest.
        assertEquals(2..2, widgetRowRange(100..120, rowDp = 84))
        assertEquals(2..2, widgetRowRange(100..100, rowDp = 84))
    }

    @Test
    fun heightRangeUsesMinResize() {
        assertEquals(100..640, widgetHeightRange(minResizeDp = 100, minDp = 200, maxResizeDp = 0, resizeVertical = true, sdkInt = 35))
    }

    @Test
    fun heightRangeFallsBackToMinHeight() {
        assertEquals(120..640, widgetHeightRange(minResizeDp = 0, minDp = 120, maxResizeDp = 0, resizeVertical = true, sdkInt = 35))
    }

    @Test
    fun heightRangeFloorIs48() {
        assertEquals(48..640, widgetHeightRange(minResizeDp = 20, minDp = 200, maxResizeDp = 0, resizeVertical = true, sdkInt = 35))
        assertEquals(48..640, widgetHeightRange(minResizeDp = 0, minDp = 0, maxResizeDp = 0, resizeVertical = true, sdkInt = 35))
    }

    @Test
    fun heightRangeCapsAtMaxResizeOn31() {
        assertEquals(100..300, widgetHeightRange(minResizeDp = 100, minDp = 0, maxResizeDp = 300, resizeVertical = true, sdkInt = 31))
        assertEquals(100..640, widgetHeightRange(minResizeDp = 100, minDp = 0, maxResizeDp = 900, resizeVertical = true, sdkInt = 35))
        assertEquals(100..100, widgetHeightRange(minResizeDp = 100, minDp = 0, maxResizeDp = 60, resizeVertical = true, sdkInt = 35))
    }

    @Test
    fun heightRangeIgnoresMaxResizeBelow31() {
        assertEquals(100..640, widgetHeightRange(minResizeDp = 100, minDp = 0, maxResizeDp = 300, resizeVertical = true, sdkInt = 30))
    }

    @Test
    fun notVerticallyResizableIsSinglePoint() {
        assertEquals(100..100, widgetHeightRange(minResizeDp = 100, minDp = 200, maxResizeDp = 300, resizeVertical = false, sdkInt = 35))
    }

    @Test
    fun widgetSectionWithoutHostIsEmptyBoxOfHeight() {
        compose.setContent { WidgetSection(appWidgetId = 7, heightDp = 120) }

        compose.onNodeWithTag("widget:7").assertHeightIsEqualTo(120.dp)
        assertEquals(emptyList<AppWidgetHostView>(), hostViews())
    }

    private fun widgetMenuClosesWhereItOpened(close: () -> Unit) {
        val actions = WidgetActions({}, {}, {})
        compose.setContent {
            CompositionLocalProvider(LocalWidgetActions provides actions) { Box(Modifier.height(600.dp)) { WidgetSection(appWidgetId = 7, heightDp = 600) } }
        }
        compose.onNodeWithTag("widget:7").performTouchInput { longClick(Offset(width / 2f, height * 0.8f)) }
        compose.onNodeWithTag(WidgetMenuTag).assertIsDisplayed()
        val density = compose.density.density
        val before = compose.onNodeWithTag(WidgetMenuTag).fetchSemanticsNode().positionOnScreen.y

        compose.mainClock.autoAdvance = false
        close()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()

        val top = compose.onNodeWithTag(WidgetMenuTag).fetchSemanticsNode().positionOnScreen.y
        assertTrue("menu top $top jumped from $before", top > 100 * density && kotlin.math.abs(top - before) < 24 * density)
    }

    @Test
    fun reconfigurableNeedsAndroid12AConfigureComponentAndTheFlag() {
        val configure = ComponentName("com.example", "com.example.Configure")
        val flag = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        assertTrue(isReconfigurable(configure, flag, 31))
        assertFalse(isReconfigurable(configure, flag, 30))
        assertFalse(isReconfigurable(null, flag, 31))
        assertFalse(isReconfigurable(configure, AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL, 31))
    }

    private class FakeConfigurer(val reconfigurable: Set<Int>) : WidgetConfigurer {
        val started = mutableListOf<Int>()

        override fun canReconfigure(appWidgetId: Int) = appWidgetId in reconfigurable

        override fun reconfigure(appWidgetId: Int) {
            started += appWidgetId
        }
    }

    private fun longPressWidget7With(configurer: WidgetConfigurer?) {
        compose.setContent {
            CompositionLocalProvider(LocalWidgetActions provides WidgetActions({}, {}, {}), LocalWidgetConfigurer provides configurer) {
                Box(Modifier.height(600.dp)) { WidgetSection(appWidgetId = 7, heightDp = 600) }
            }
        }
        compose.onNodeWithTag("widget:7").performTouchInput { longClick(Offset(width / 2f, height * 0.8f)) }
        compose.onNodeWithTag(WidgetMenuTag).assertIsDisplayed()
    }

    @Test
    fun widgetMenuOffersSettingsForAReconfigurableWidgetAndCallsTheConfigurer() {
        val configurer = FakeConfigurer(setOf(7))
        longPressWidget7With(configurer)
        compose.onNodeWithText("Remove").assertExists()
        compose.onNodeWithText("Widget settings").performClick()

        assertEquals(listOf(7), configurer.started)
        compose.onNodeWithTag(WidgetMenuTag).assertDoesNotExist()
    }

    @Test
    fun widgetMenuHasNoSettingsForOneThatCantBeReconfiguredOrWithoutAConfigurer() {
        longPressWidget7With(FakeConfigurer(setOf(9)))
        compose.onNodeWithText("Remove").assertExists()
        compose.onNodeWithText("Widget settings").assertDoesNotExist()
    }

    @Test
    fun widgetMenuHasNoSettingsWithoutAConfigurer() {
        longPressWidget7With(null)
        compose.onNodeWithText("Widget settings").assertDoesNotExist()
    }

    @Test
    fun widgetLongPressWithOneFingerOpensMenu() {
        compose.setContent {
            CompositionLocalProvider(LocalWidgetActions provides WidgetActions({}, {}, {})) { Box(Modifier.height(600.dp)) { WidgetSection(appWidgetId = 7, heightDp = 600) } }
        }
        compose.onNodeWithTag("widget:7").performTouchInput { longClick(Offset(width / 2f, height * 0.8f)) }
        compose.onNodeWithTag(WidgetMenuTag).assertIsDisplayed()
    }

    @Test
    fun widgetLongPressGivesUpWhenSecondFingerGoesDown() {
        compose.setContent {
            CompositionLocalProvider(LocalWidgetActions provides WidgetActions({}, {}, {})) { Box(Modifier.height(600.dp)) { WidgetSection(appWidgetId = 7, heightDp = 600) } }
        }
        compose.onNodeWithTag("widget:7").performTouchInput {
            down(0, Offset(width / 3f, height * 0.8f))
            advanceEventTime(100)
            down(1, Offset(width * 2 / 3f, height * 0.8f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            move()
            up(0)
            up(1)
        }
        compose.onNodeWithTag(WidgetMenuTag).assertDoesNotExist()
    }

    @Test
    fun widgetMenuDismissedFadesOutWhereItOpened() = widgetMenuClosesWhereItOpened { Espresso.pressBack() }

    @Test
    fun widgetMenuItemPickedFadesOutWhereItOpened() = widgetMenuClosesWhereItOpened { compose.onNodeWithText("Remove").performClick() }

    @Test
    fun widgetSectionWithUnknownIdIsEmptyBox() {
        val host = LauncherWidgetHost(compose.activity)
        compose.setContent {
            CompositionLocalProvider(LocalWidgetHost provides host) { WidgetSection(appWidgetId = 7, heightDp = 120) }
        }

        compose.onNodeWithTag("widget:7").assertHeightIsEqualTo(120.dp)
        assertEquals(emptyList<AppWidgetHostView>(), hostViews())
    }

    @Test
    fun widgetSectionWithBoundIdHostsItsView() {
        val info = AppWidgetProviderInfo().apply { provider = ComponentName("com.example", "com.example.Clock") }
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addBoundWidget(7, info)
        val host = LauncherWidgetHost(compose.activity)
        compose.setContent {
            CompositionLocalProvider(LocalWidgetHost provides host) { WidgetSection(appWidgetId = 7, heightDp = 120) }
        }

        compose.onNodeWithTag("widget:7").assertHeightIsEqualTo(120.dp)
        assertEquals(listOf(7), hostViews().map { it.appWidgetId })
    }

    @Test
    @Config(shadows = [WidgetIdHostView::class])
    fun widgetSectionReportsItsSize() {
        val host = bindClock()
        var height by mutableIntStateOf(120)
        compose.setContent {
            CompositionLocalProvider(LocalWidgetHost provides host) { WidgetSection(appWidgetId = 7, heightDp = height) }
        }
        compose.waitForIdle()
        val width = widthDp()
        assertSize(width, 120)

        height = 160
        compose.waitForIdle()
        assertSize(width, 160)
    }

    @Test
    @Config(shadows = [WidgetIdHostView::class])
    fun widgetSectionReportsItsPackedWidth() {
        val host = bindClock()
        compose.setContent {
            CompositionLocalProvider(LocalWidgetHost provides host) {
                Box(Modifier.width(150.dp)) { WidgetSection(appWidgetId = 7, heightDp = 120) }
            }
        }
        compose.waitForIdle()

        assertEquals(150f, widthDp())
        assertSize(150f, 120)
    }

    @Test
    @Config(shadows = [WidgetIdHostView::class])
    fun widgetSectionDoesNotReportUnchangedSize() {
        val host = bindClock()
        var alpha by mutableFloatStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalWidgetHost provides host) {
                WidgetSection(appWidgetId = 7, heightDp = 120, modifier = Modifier.alpha(alpha))
            }
        }
        compose.waitForIdle()
        assertSize(widthDp(), 120)

        // The manager merges options, so clear the reported size by writing empty values over it; the host view
        // skips a report whose sizes match the stored ones, hence the sizes too.
        val cleared = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf<SizeF>())
        }
        widgetManager().updateAppWidgetOptions(7, cleared)
        alpha = 0.5f
        compose.waitForIdle()
        val options = widgetManager().getAppWidgetOptions(7)
        assertEquals(0, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
        @Suppress("DEPRECATION")
        assertEquals(emptyList<SizeF>(), options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES))
    }

    @Test
    @Config(shadows = [WidgetIdHostView::class])
    fun legacySizeReportSetsMinAndMax() {
        val view = bindClock().createView(compose.activity, 7, widgetManager().getAppWidgetInfo(7))
        compose.runOnUiThread { view.reportSizeBelow31(300.4f, 120f) }

        val density = compose.activity.resources.displayMetrics.density
        val pad = AppWidgetHostView.getDefaultPaddingForWidget(compose.activity, widgetManager().getAppWidgetInfo(7).provider, null)
        val w = 300 - ((pad.left + pad.right) / density).toInt()
        val h = 120 - ((pad.top + pad.bottom) / density).toInt()
        val options = widgetManager().getAppWidgetOptions(7)
        assertEquals(w, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH))
        assertEquals(w, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH))
        assertEquals(h, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
        assertEquals(h, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
    }

    private fun widgetManager() = AppWidgetManager.getInstance(compose.activity)

    /** Binds a widget to id 7 and returns a host for it. */
    private fun bindClock(): LauncherWidgetHost {
        val info = AppWidgetProviderInfo().apply { provider = ComponentName("com.example", "com.example.Clock") }
        shadowOf(widgetManager()).addBoundWidget(7, info)
        return LauncherWidgetHost(compose.activity)
    }

    private fun widthDp(): Float =
        compose.onNodeWithTag("widget:7").fetchSemanticsNode().size.width / compose.activity.resources.displayMetrics.density

    /** Widget 7's options say it is exactly [widthDp] × [heightDp], less the padding the host view puts around it. */
    private fun assertSize(widthDp: Float, heightDp: Int) {
        val density = compose.activity.resources.displayMetrics.density
        val pad = AppWidgetHostView.getDefaultPaddingForWidget(compose.activity, widgetManager().getAppWidgetInfo(7).provider, null)
        val w = widthDp - (pad.left + pad.right) / density
        val h = heightDp - (pad.top + pad.bottom) / density
        val options = widgetManager().getAppWidgetOptions(7)
        assertEquals(w.toInt(), options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH))
        assertEquals(w.toInt(), options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH))
        assertEquals(h.toInt(), options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
        assertEquals(h.toInt(), options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
        @Suppress("DEPRECATION")
        val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        assertEquals(listOf(SizeF(w, h)), sizes)
    }

    private fun hostViews(): List<AppWidgetHostView> {
        compose.waitForIdle()
        return hostViews(compose.activity)
    }
}

/** The widget views in [activity]'s window. */
private fun hostViews(activity: Activity): List<AppWidgetHostView> {
    fun walk(v: View): List<AppWidgetHostView> = when (v) {
        is AppWidgetHostView -> listOf(v)
        is ViewGroup -> (0 until v.childCount).flatMap { walk(v.getChildAt(it)) }
        else -> emptyList()
    }
    return walk(activity.window.decorView)
}

/** Robolectric's widget view shadow, but the view also keeps its id, so the sizes it reports reach its widget. */
@Implements(AppWidgetHostView::class)
class WidgetIdHostView : ShadowAppWidgetHostView() {
    @RealObject
    private lateinit var view: AppWidgetHostView

    @Implementation
    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        super.setAppWidget(appWidgetId, info)
        ReflectionHelpers.setField(view, "mAppWidgetId", appWidgetId)
    }
}

/** Robolectric's host shadow plus the allocated ids, deletions and listening state the real service would keep. */
@Implements(AppWidgetHost::class)
class FakeWidgetService : ShadowAppWidgetHost() {
    @Implementation
    fun getAppWidgetIds(): IntArray = allocated

    @Implementation
    fun deleteAppWidgetId(appWidgetId: Int) {
        deleted += appWidgetId
    }

    @Implementation
    override fun startListening() {
        super.startListening()
        listening = true
    }

    @Implementation
    override fun stopListening() {
        super.stopListening()
        listening = false
    }

    companion object {
        var allocated = intArrayOf()
        val deleted = mutableListOf<Int>()
        var listening = false
    }
}

/** The real activity's widget host: orphan cleanup, listening, and widgets from settings in the drawer. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], shadows = [FakeWidgetService::class])
class MainActivityWidgetTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun reset() {
        FakeWidgetService.allocated = intArrayOf()
        FakeWidgetService.deleted.clear()
        FakeWidgetService.listening = false
        val drawer = DEFAULT_DRAWER.copy(items = listOf(GridItem(Section.Search, 0, 0, 4, 1), GridItem(Section.Widget(appWidgetId = 7), 0, 1, 4, 2)))
        SettingsStore.from(ApplicationProvider.getApplicationContext()).save(LauncherSettings(drawers = listOf(DEFAULT_HOME, drawer)))
    }

    @Test
    fun freshStartDeletesOrphanWidgets() {
        FakeWidgetService.allocated = intArrayOf(3, 7, 9)

        ActivityScenario.launch(MainActivity::class.java).use {
            assertEquals(listOf(3, 9), FakeWidgetService.deleted)
        }
    }

    @Test
    fun recreateKeepsWidgetIds() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            FakeWidgetService.allocated = intArrayOf(3)
            scenario.recreate()

            assertEquals(emptyList<Int>(), FakeWidgetService.deleted)
        }
    }

    @Test
    fun listensWhileStarted() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertTrue(FakeWidgetService.listening)
            scenario.moveToState(Lifecycle.State.CREATED)
            assertFalse(FakeWidgetService.listening)
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertTrue(FakeWidgetService.listening)
        }
    }

    @Test
    fun drawerHostsWidgetFromSettings() {
        val info = AppWidgetProviderInfo().apply { provider = ComponentName("com.example", "com.example.Clock") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { shadowOf(AppWidgetManager.getInstance(it)).addBoundWidget(7, info) }
            compose.onRoot().performTouchInput { swipeUp() }
            compose.onNodeWithTag("widget:7").assertIsDisplayed()

            scenario.onActivity { assertEquals(listOf(7), hostViews(it).map { v -> v.appWidgetId }) }
        }
    }
}
