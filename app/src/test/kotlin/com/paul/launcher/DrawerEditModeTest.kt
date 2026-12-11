package com.paul.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.os.Process
import android.content.res.Configuration
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.espresso.Espresso
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import java.io.File
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** The units of a Medium app with labels each way: one cell of the 4 × 5 grid these tests count in. */
private const val APP = 6

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// 400 × 500 dp: 24 by 30 units, a Medium app (6 × 6 units) a cell of the 4 × 5 grid these tests count in.
@Config(sdk = [35], qualifiers = "w400dp-h500dp")
class DrawerEditModeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf("Calendar", "Camera", "Clock", "Maps", "Messages", "Settings")
        .map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }

    /** [this], written in cells of the 4 × 5 grid, in units: each cell a Medium app's 6 × 6. */
    private fun GridItem.units() = copy(column = column * APP, row = row * APP, width = width * APP, height = height * APP)

    /** The size caption of an item [width] by [height] cells: in units, each cell 6 by 6. */
    private fun size(width: Int, height: Int) = "${width * APP} × ${height * APP}"

    /** [this] back in cells when it lies on whole cells, else as it is, so an assertion shows the odd units. */
    private fun GridItem.cells() =
        if (listOf(column, row, width, height).all { it % APP == 0 }) copy(column = column / APP, row = row / APP, width = width / APP, height = height / APP) else this

    private val search = GridItem(Section.Search, 0, 0, 4, 1)
    private val widget = GridItem(Section.Widget(7), 0, 1, 2, 2)
    private val allApps = GridItem(ALL_APPS_ITEM, 0, 3, 4, 2)
    private fun app(label: String, column: Int, row: Int) = GridItem(Section.App(apps.first { it.label == label }.key), column, row, 1, 1)
    private fun widgetAt(id: Int, column: Int, row: Int, width: Int, height: Int) = GridItem(Section.Widget(id), column, row, width, height)

    private var homePresses by mutableIntStateOf(0)
    private var saves = 0
    private var settings by mutableStateOf(
        // Home's grid differs from Apps' throughout, so editing Apps shows it uses Apps' own. All apps shows one row of
        // apps, so it may shrink to one cell (6 units) tall.
        LauncherSettings().setGrid(HOME_ID, DrawerGrid(IconSize.Small, showLabels = false)).let { s ->
            s.copy(
                drawers = s.drawers.map { if (it.id == "apps") it.copy(items = listOf(search, widget, allApps).map { i -> i.units() }) else it },
                appBoxes = s.appBoxes.map { if (it.id == ALL_APPS_BOX_ID) it.copy(rows = 1) else it },
            )
        },
    )

    /** Gives Apps [items], in cells. */
    private fun appsHas(vararg items: GridItem) {
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == "apps") it.copy(items = items.map { i -> i.units() }) else it })
    }

    /** Apps' items in cells. */
    private val appsItems get() = settings.drawers.first { it.id == "apps" }.items.map { it.cells() }

    private val appsSections get() = settings.drawers.first { it.id == "apps" }.sectionOrder()

    /** Widget 7's size in Apps, in cells, as (width, height). */
    private val appsWidget get() = appsItems.first { it.section == Section.Widget(7) }.let { it.width to it.height }

    /** Stands for the add flow: [added] is what it finished. */
    private class FakeAdder : WidgetAdder {
        override val added = mutableStateListOf<AddedWidget>()

        override fun add(drawerId: String, provider: AppWidgetProviderInfo, rows: Int, cols: Int?) = Unit

        override fun placed(widget: AddedWidget) {
            added.remove(widget)
        }
    }

    private val adder = FakeAdder()

    /** Stands for the host's reconfigure screens: [reconfigurable] are the widgets whose provider allows it, [started] those reopened. */
    private class FakeConfigurer(val reconfigurable: Set<Int> = emptySet()) : WidgetConfigurer {
        val started = mutableListOf<Int>()

        override fun canReconfigure(appWidgetId: Int) = appWidgetId in reconfigurable

        override fun reconfigure(appWidgetId: Int) {
            started += appWidgetId
        }
    }

    private var configurer = FakeConfigurer()

    private var scheme: ColorScheme? = null

    /** The settings pages [setLauncher]'s launcher asked the Settings app for. */
    private val settingsPages = mutableListOf<String?>()

    private fun setLauncher(shortcuts: ShortcutSystem? = null, system: AppSystem? = null) {
        compose.setContent {
            LauncherTheme {
                scheme = MaterialTheme.colorScheme
                CompositionLocalProvider(LocalWidgetAdder provides adder, LocalWidgetConfigurer provides configurer, LocalShortcutSystem provides shortcuts, LocalAppSystem provides system) {
                    LauncherContent(
                        apps,
                        onLaunch = {},
                        homePresses = homePresses,
                        settings = settings,
                        onSettingsChange = {
                            saves++
                            settings = it
                        },
                        onOpenSettings = { settingsPages += it },
                    )
                }
            }
        }
    }

    /** Binds widget [id] to a provider that resizes both ways and can't be shorter than the 48 dp floor, so its least size is 3 rows. */
    private fun bindWidget(id: Int) {
        val info = widgetInfo("com.example", "Clock", minWidth = 64, minHeight = 40).apply {
            resizeMode = AppWidgetProviderInfo.RESIZE_HORIZONTAL or AppWidgetProviderInfo.RESIZE_VERTICAL
        }
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addBoundWidget(id, info)
    }

    /** Apps holds Search and a full-width widget [blockerHeight] units tall under it, so the rest of its 30 units are free. */
    private fun appsHasBlocker(blockerHeight: Int) {
        val blocker = GridItem(Section.Widget(7), 0, 6, 24, blockerHeight)
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == "apps") it.copy(items = listOf(search.units(), blocker)) else it })
    }

    private val appsUnits get() = settings.drawers.first { it.id == "apps" }.items

    @Test
    fun addedWidgetThatOnlyFitsSmallerIsPlacedAtItsLeastSizeAndSelected() {
        // 3 units are free (rows 27 to 29), a third of the default 8 and the widget's least height.
        appsHasBlocker(21)
        startEditing()
        bindWidget(9)
        compose.runOnUiThread { adder.added += AddedWidget("apps", Section.Widget(9), 8, 24) }
        compose.waitForIdle()

        assertNull(ShadowToast.getLatestToast())
        assertEquals(emptyList<AddedWidget>(), adder.added)
        compose.onNodeWithText("24 × 3").assertIsDisplayed()
        done()
        assertEquals(GridItem(Section.Widget(9), 0, 27, 24, 3), appsUnits.last())
    }

    @Test
    fun addedWidgetWithNoRoomEvenAtItsLeastSizeShowsTheToastAndLeavesTheDraftAlone() {
        // 2 units are free, fewer than the least 3.
        appsHasBlocker(22)
        val before = appsUnits
        startEditing()
        bindWidget(9)
        compose.runOnUiThread { adder.added += AddedWidget("apps", Section.Widget(9), 8, 24) }
        compose.waitForIdle()

        assertEquals("No room on Apps", ShadowToast.getTextOfLatestToast())
        assertEquals(emptyList<AddedWidget>(), adder.added)
        done()
        assertEquals(before, appsUnits)
    }

    @Test
    fun addedWidgetWithNoRoomShowsTheToastAndLeavesTheDraftAlone() {
        val full = widgetAt(7, 0, 1, 4, 4)
        appsHas(search, full)
        startEditing()
        compose.runOnUiThread { adder.added += AddedWidget("apps", Section.Widget(9), 1, 2) }
        compose.waitForIdle()

        assertEquals("No room on Apps", ShadowToast.getTextOfLatestToast())
        assertEquals(emptyList<AddedWidget>(), adder.added)
        done()
        assertEquals(listOf(search, full), appsItems)
    }

    private fun openDrawer() {
        compose.onRoot().performTouchInput { swipeUp() }
    }

    /** Opens edit mode from the long-press menu on the drawer's left margin, which no layout fills. */
    private fun editFromMenu() {
        compose.onRoot().performTouchInput { longClick(Offset(2f, height / 2f)) }
        compose.onNodeWithText("Edit layout").performClick()
    }

    private fun startEditing() {
        setLauncher()
        openDrawer()
        editFromMenu()
        compose.onNodeWithText("Editing layout").assertIsDisplayed()
    }

    private fun assertEditing(editing: Boolean) {
        if (editing) compose.onNodeWithTag(EditLayoutTag).assertIsDisplayed() else compose.onNodeWithTag(EditLayoutTag).assertDoesNotExist()
    }

    private fun done() = compose.onNodeWithText("Done").performClick()

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    /** Presses [node]'s centre, moves it by ([dx], [dy]) in ten steps and lets go. */
    private fun drag(node: SemanticsNodeInteraction, dx: Dp, dy: Dp) {
        press(node, dx, dy)
        node.performTouchInput { up() }
    }

    /**
     * Presses [node]'s centre and moves it by ([dx], [dy]) in ten steps, still holding it: past the touch slop, which a
     * drag doesn't count, so what it drags moves by ([dx], [dy]) and lands mid-unit rather than on a unit's edge.
     */
    private fun press(node: SemanticsNodeInteraction, dx: Dp, dy: Dp) = node.performTouchInput {
        down(center)
        val by = Offset(dx.toPx(), dy.toPx())
        val total = if (by == Offset.Zero) by else by + by / by.getDistance() * viewConfiguration.touchSlop
        val steps = steps(total)
        repeat(steps) { moveBy(total / steps.toFloat()) }
    }

    /** Moves the pointer pressed on [node] on by ([dx], [dy]) in steps, still holding it. */
    private fun moveOn(node: SemanticsNodeInteraction, dx: Dp, dy: Dp) = node.performTouchInput {
        val by = Offset(dx.toPx(), dy.toPx())
        val steps = steps(by)
        repeat(steps) { moveBy(by / steps.toFloat()) }
    }

    /** Steps of at most 4 px for a move of [by] (ten at least), so a drag passes every unit on its way. */
    private fun steps(by: Offset) = maxOf(10, kotlin.math.ceil(by.getDistance() / 4f).toInt())

    private fun selectWidget() = item("Widget (unavailable)").performClick()

    /** The edit bar's Add widget or Add item button, [label]: a labelled button on this 400 dp screen. */
    private fun addButton(label: String) = compose.onNode(hasContentDescription(label) or hasText(label))

    private fun widthHandle(label: String = "Widget (unavailable)") = compose.onNodeWithContentDescription("Width of $label")

    private fun heightHandle(label: String = "Widget (unavailable)") = compose.onNodeWithContentDescription("Height of $label")

    private fun handle(label: String) = compose.onNodeWithContentDescription("Move $label")

    /** Matches the item in edit mode whose drag handle is "Move [label]". */
    private fun isItem(label: String) =
        SemanticsMatcher("an edit item") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("editItem:") == true } and
            hasAnyDescendant(hasContentDescription("Move $label"))

    /** The item in edit mode whose drag handle is "Move [label]". */
    private fun item(label: String) = compose.onNode(isItem(label))

    /** Edit mode's grid, inside its inset. */
    private fun grid() = compose.onNodeWithTag(EditGridTag).getBoundsInRoot()

    /** One of Apps' four columns, and one of its five rows, as edit mode shows them. */
    private val column get() = grid().width / 4
    private val row get() = grid().height / 5

    /** One of the edit grid's 24 unit columns, and one of its 30 unit rows. */
    private val unitWidth get() = grid().width / 24
    private val unitHeight get() = grid().height / 30

    /** The cell item [label]'s top left shows at in a grid of four columns by [rows]. */
    private fun cellOf(label: String, rows: Int = 5): Cell {
        val grid = grid()
        val item = item(label).getBoundsInRoot()
        return Cell(((item.left - grid.left) / (grid.width / 4)).roundToInt(), ((item.top - grid.top) / (grid.height / rows)).roundToInt())
    }

    @Test
    fun menuListsEditLayoutDrawerSettingsAndLauncherSettingsInOrder() {
        var drawerSettings = 0
        compose.setContent { LauncherTheme { DrawerMenu("apps", enabled = true, onEditLayout = {}, onSettings = {}, onWidgetAppearance = {}, onDrawerSettings = { drawerSettings++ }) {} } }
        compose.onRoot().performTouchInput { longClick(Offset(width / 2f, height * 0.9f)) }

        val top = { text: String -> compose.onNodeWithText(text).getBoundsInRoot().top }
        assertTrue(top("Edit layout") < top("Drawer settings"))
        assertTrue(top("Drawer settings") < top("Launcher settings"))
        compose.onNodeWithText("Drawer settings").performClick()
        assertEquals(1, drawerSettings)
        compose.onNodeWithTag(DrawerMenuTag).assertDoesNotExist()
    }

    private fun menuClosesWhereItOpened(close: () -> Unit) {
        compose.setContent { LauncherTheme { DrawerMenu("apps", enabled = true, onEditLayout = {}, onSettings = {}, onWidgetAppearance = {}) {} } }
        val root = compose.onRoot().getBoundsInRoot().bottom
        compose.onRoot().performTouchInput { longClick(Offset(width / 2f, height * 0.9f)) }
        compose.onNodeWithTag(DrawerMenuTag).assertIsDisplayed()
        val density = compose.density.density
        val before = compose.onNodeWithTag(DrawerMenuTag).fetchSemanticsNode().positionOnScreen.y

        compose.mainClock.autoAdvance = false
        close()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()

        // Still fading out, and where it opened rather than at the drawer's top-left.
        val top = compose.onNodeWithTag(DrawerMenuTag).fetchSemanticsNode().positionOnScreen.y
        assertTrue("menu top $top jumped from $before (drawer $root)", top > 0.5f * root.value * density && kotlin.math.abs(top - before) < 24 * density)
    }

    private var doubleTaps = 0

    /** A [DrawerMenu] counting its double-taps, or without any when not [withDoubleTap], above a widget 200dp tall. */
    private fun setDoubleTapMenu(withDoubleTap: Boolean = true, enabled: Boolean = true) {
        compose.setContent {
            LauncherTheme {
                DrawerMenu(
                    "apps",
                    enabled = enabled,
                    onEditLayout = {},
                    onSettings = {},
                    onWidgetAppearance = {},
                    onDoubleTap = if (withDoubleTap) ({ doubleTaps++ }) else null,
                ) { WidgetSection(7, 200) }
            }
        }
    }

    private fun doubleTapEmptySpot() = compose.onRoot().performTouchInput { doubleClick(Offset(width / 2f, height * 0.9f)) }

    @Test
    fun doubleTapOnAnEmptySpotCallsOnDoubleTapOnce() {
        setDoubleTapMenu()
        doubleTapEmptySpot()

        assertEquals(1, doubleTaps)
        compose.onNodeWithTag(DrawerMenuTag).assertDoesNotExist()
    }

    @Test
    fun doubleTapOnAWidgetDoesntCount() {
        setDoubleTapMenu()
        compose.onNodeWithTag("widget:7").performTouchInput { doubleClick() }
        assertEquals(0, doubleTaps)
        // A first tap on the widget and a second beside it don't count either.
        compose.onRoot().performTouchInput {
            click(Offset(width / 2f, 100.dp.toPx()))
            advanceEventTime(viewConfiguration.doubleTapMinTimeMillis * 2)
            click(Offset(width / 2f, height * 0.9f))
        }
        assertEquals(0, doubleTaps)

        doubleTapEmptySpot()
        assertEquals(1, doubleTaps)
    }

    @Test
    fun doubleTapWithoutOnDoubleTapCallsNothingAndLongPressStillOpensTheMenu() {
        setDoubleTapMenu(withDoubleTap = false)
        doubleTapEmptySpot()

        compose.onNodeWithTag(DrawerMenuTag).assertDoesNotExist()
        compose.onRoot().performTouchInput { longClick(Offset(width / 2f, height * 0.9f)) }
        compose.onNodeWithTag(DrawerMenuTag).assertIsDisplayed()
        assertEquals(0, doubleTaps)
    }

    @Test
    fun noDoubleTapWhileNotEnabled() {
        setDoubleTapMenu(enabled = false)
        doubleTapEmptySpot()

        assertEquals(0, doubleTaps)
    }

    private val multiTouches = mutableListOf<Gesture>()

    /** A [DrawerMenu] taking [multiTouch], counting them in [multiTouches] unless not [withMultiTouch], above a widget 200dp tall. */
    private fun setMultiTouchMenu(
        multiTouch: Set<Gesture> = setOf(Gesture.TwoFingerUp, Gesture.PinchIn),
        enabled: Boolean = true,
        withMultiTouch: Boolean = true,
    ) {
        compose.setContent {
            LauncherTheme {
                DrawerMenu(
                    "apps",
                    enabled = enabled,
                    onEditLayout = {},
                    onSettings = {},
                    onWidgetAppearance = {},
                    multiTouch = multiTouch,
                    onMultiTouch = if (withMultiTouch) ({ multiTouches += it }) else null,
                ) { WidgetSection(7, 200) }
            }
        }
    }

    /** Where two fingers 120 px apart side by side go down below the widget, and [by] px from there. */
    private fun belowWidget(by: Offset = Offset.Zero) = compose.onRoot().fetchSemanticsNode().size.let {
        val middle = Offset(it.width / 2f, it.height * 0.7f) + by
        Pair(middle - Offset(60f, 0f), middle + Offset(60f, 0f))
    }

    /** Two fingers going down at [from] (px), then [third] if set, moving together in steps to [to] and lifting. */
    private fun twoFingers(from: Pair<Offset, Offset>, to: Pair<Offset, Offset>, third: Offset? = null) = compose.onRoot().performTouchInput {
        down(0, from.first)
        down(1, from.second)
        third?.let { down(2, it) }
        for (step in 1..10) {
            updatePointerTo(0, lerp(from.first, to.first, step / 10f))
            updatePointerTo(1, lerp(from.second, to.second, step / 10f))
            move()
        }
        up(0)
        up(1)
        if (third != null) up(2)
    }

    private val up = Offset(0f, -120f)

    @Test
    fun aTwoFingerSwipeOrPinchOnAnEmptySpotCallsOnMultiTouch() {
        setMultiTouchMenu()
        twoFingers(belowWidget(), belowWidget(up))
        assertEquals(listOf(Gesture.TwoFingerUp), multiTouches)

        // Fingers 120 px apart, then 40.
        twoFingers(belowWidget(), belowWidget().let { (a, b) -> Pair(a + Offset(40f, 0f), b - Offset(40f, 0f)) })
        assertEquals(listOf(Gesture.TwoFingerUp, Gesture.PinchIn), multiTouches)
        compose.onNodeWithTag(DrawerMenuTag).assertDoesNotExist()
    }

    @Test
    fun aTwoFingerGestureTheDrawerDoesntHaveCallsNothing() {
        setMultiTouchMenu()
        twoFingers(belowWidget(), belowWidget(Offset(0f, 100f)))
        // Fingers 120 px apart, then 200.
        twoFingers(belowWidget(), belowWidget().let { (a, b) -> Pair(a - Offset(40f, 0f), b + Offset(40f, 0f)) })

        assertEquals(emptyList<Gesture>(), multiTouches)
    }

    @Test
    fun aTwoFingerGestureWithAFingerOnAWidgetCallsNothing() {
        setMultiTouchMenu()
        val onWidget = compose.onNodeWithTag("widget:7").fetchSemanticsNode().boundsInRoot.bottomCenter - Offset(0f, 20f)
        val (_, empty) = belowWidget()
        // The first finger on the widget, then the second.
        twoFingers(Pair(onWidget, empty), Pair(onWidget + up, empty + up))
        twoFingers(Pair(empty, onWidget), Pair(empty + up, onWidget + up))
        // The first finger on the widget already moving when the second goes down.
        compose.onRoot().performTouchInput {
            down(0, onWidget)
            moveTo(0, onWidget + up / 2f)
            down(1, empty)
            updatePointerTo(0, onWidget + up)
            updatePointerTo(1, empty + up / 2f)
            move()
            up(0)
            up(1)
        }
        assertEquals(emptyList<Gesture>(), multiTouches)

        twoFingers(belowWidget(), belowWidget(up))
        assertEquals(listOf(Gesture.TwoFingerUp), multiTouches)
    }

    @Test
    fun aThirdFingerCancelsTheGesture() {
        setMultiTouchMenu()
        twoFingers(belowWidget(), belowWidget(up), third = belowWidget(Offset(0f, 100f)).first)

        assertEquals(emptyList<Gesture>(), multiTouches)
    }

    @Test
    fun aCancelledTwoFingerTouchCallsNothing() {
        setMultiTouchMenu()
        compose.onRoot().performTouchInput {
            val (a, b) = belowWidget()
            down(0, a)
            down(1, b)
            for (step in 1..10) {
                updatePointerTo(0, a + up * (step / 10f))
                updatePointerTo(1, b + up * (step / 10f))
                move()
            }
            cancel()
        }

        assertEquals(emptyList<Gesture>(), multiTouches)
    }

    @Test
    fun noTwoFingerGesturesWhileNotEnabledOrWithoutOnMultiTouch() {
        var enabled by mutableStateOf(false)
        var withMultiTouch by mutableStateOf(true)
        compose.setContent {
            LauncherTheme {
                DrawerMenu(
                    "apps",
                    enabled = enabled,
                    onEditLayout = {},
                    onSettings = {},
                    onWidgetAppearance = {},
                    multiTouch = setOf(Gesture.TwoFingerUp),
                    onMultiTouch = if (withMultiTouch) ({ multiTouches += it }) else null,
                ) {}
            }
        }
        twoFingers(belowWidget(), belowWidget(up))
        assertEquals(emptyList<Gesture>(), multiTouches)

        enabled = true
        withMultiTouch = false
        twoFingers(belowWidget(), belowWidget(up))
        assertEquals(emptyList<Gesture>(), multiTouches)
        // Two fingers held open the menu, as they always did.
        compose.onRoot().performTouchInput {
            down(0, belowWidget().first)
            down(1, belowWidget().second)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis * 2)
            up(0)
            up(1)
        }
        compose.onNodeWithTag(DrawerMenuTag).assertIsDisplayed()
        Espresso.pressBack()

        withMultiTouch = true
        twoFingers(belowWidget(), belowWidget(up))
        assertEquals(listOf(Gesture.TwoFingerUp), multiTouches)
    }

    @Test
    fun aSecondFingerKeepsTheMenuFromOpeningAndOneFingerStillOpensIt() {
        setMultiTouchMenu()
        val (a, b) = belowWidget()
        compose.onRoot().performTouchInput {
            down(0, a)
            down(1, b)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis * 2)
            up(0)
            up(1)
        }
        compose.onNodeWithTag(DrawerMenuTag).assertDoesNotExist()

        compose.onRoot().performTouchInput { longClick(a) }
        compose.onNodeWithTag(DrawerMenuTag).assertIsDisplayed()
        assertEquals(emptyList<Gesture>(), multiTouches)
    }

    @Test
    fun menuDismissedFadesOutWhereItOpened() = menuClosesWhereItOpened { Espresso.pressBack() }

    @Test
    fun menuItemPickedFadesOutWhereItOpened() = menuClosesWhereItOpened { compose.onNodeWithText("Launcher settings").performClick() }

    @Test
    fun menuEntersEditMode() {
        startEditing()

        compose.onNodeWithText("Apps").assertIsDisplayed()
        compose.onNodeWithContentDescription("Move Search").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove All apps").assertIsDisplayed()
        // The drawer itself is gone while editing: no search field to type in.
        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_drawer.png")
    }

    @Test
    fun editBarSitsOnItsOwnSurface() {
        startEditing()

        val bar = compose.onNode(hasTestTag(EditBarTag) and hasAnyDescendant(hasText("Editing layout")))
        bar.assertExists()
        compose.onNodeWithText("Editing layout").assert(hasAnyAncestor(hasTestTag(EditBarTag)))
        val bounds = bar.getBoundsInRoot()
        val root = compose.onRoot().getBoundsInRoot()
        assertTrue(bounds.left - root.left >= 8.dp)
        assertTrue(root.right - bounds.right >= 8.dp)
    }

    private fun assertCellFitsAndIconClearsHandle(appIndex: Int, label: String, handle: String) {
        val cell = compose.onNodeWithTag(editItemTag(appIndex)).getBoundsInRoot()
        // The label's 16 dp line must end inside its cell, or the cell cuts the label off.
        // (Robolectric's text is shorter than a real line, so go by where the label starts.)
        val text = compose.onAllNodesWithText(label, useUnmergedTree = true).onFirst().getBoundsInRoot()
        assertEquals("$label $text lost part of its line", 16f, text.height.value, 0.5f)
        assertTrue("$label $text overflows the cell ending at ${cell.top + row}", text.top + 16.dp <= cell.top + row + 0.5.dp)
        val icon = compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).onFirst().getBoundsInRoot()
        val grip = compose.onNodeWithContentDescription(handle).getBoundsInRoot()
        assertTrue("handle $grip covers the icon $icon", grip.right <= icon.left || grip.bottom <= icon.top)
    }

    /** Search opens another drawer, so edit mode's bar has no Normal / Searching toggle taking height from the grid. */
    private fun searchOpensHome() {
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == "apps") it.copy(searchTap = HOME_ID) else it })
    }

    @Test
    fun appCellKeepsItsFullLabelAndTheHandleLeavesTheIcon() {
        appsHas(search, app("Clock", 0, 1), allApps)
        searchOpensHome()
        startEditing()

        assertCellFitsAndIconClearsHandle(1, "Clock", "Move Clock")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_appCell.png")
    }

    @Test
    fun allAppsFirstCellKeepsItsLabelAndTheHandleLeavesTheIcon() {
        searchOpensHome()
        startEditing()

        assertCellFitsAndIconClearsHandle(2, "Calendar", "Move All apps")
    }

    @Test
    fun noDrawerHasAPencil() {
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == HOME_ID) it.copy(items = stacked(listOf(Section.Search))) else it })
        setLauncher()

        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit layout").assertDoesNotExist()
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit layout").assertDoesNotExist()
    }

    @Test
    fun editModeOpensFromTheMenuWithoutSearch() {
        appsHas(widget.copy(row = 0))
        setLauncher()
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithContentDescription("Edit layout").assertDoesNotExist()
        editFromMenu()

        assertEditing(true)
    }

    @Test
    fun gridDoesNotScrollAndSplitsItsRowsEqually() {
        startEditing()

        compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
        val bar = compose.onNodeWithTag(EditBarTag).getBoundsInRoot()
        val grid = grid()
        val root = compose.onRoot().getBoundsInRoot()
        // Right under the bar, down to the screen's bottom but for the 8 dp inset.
        assertTrue("grid at ${grid.top}, bar ends at ${bar.bottom}", grid.top >= bar.bottom && grid.top - bar.bottom < 24.dp)
        assertEquals(root.bottom.value - 8, grid.bottom.value, 1f)
        // Rows 5: Search one fifth of the grid, the widget and All apps two fifths each.
        val fifth = grid.height.value / 5
        assertEquals(fifth, item("Search").getBoundsInRoot().height.value, 1f)
        assertEquals(2 * fifth, item("Widget (unavailable)").getBoundsInRoot().height.value, 1f)
        assertEquals(2 * fifth, item("All apps").getBoundsInRoot().height.value, 1f)
        assertEquals(grid.top.value + 3 * fifth, item("All apps").getBoundsInRoot().top.value, 1f)
        // A swipe up on the grid moves nothing.
        compose.onNodeWithTag(EditGridTag).performTouchInput { swipeUp() }
        assertEquals(grid, grid())
        assertEquals(Cell(0, 3), cellOf("All apps"))
    }

    @Test
    fun draggingAShortcutToAnotherCellSavesItThere() {
        val docs = Section.Shortcut(apps.first { it.label == "Maps" }.packageName, "route-home", "Docs")
        appsHas(search, GridItem(docs, 0, 1, 1, 1), allApps)
        startEditing()
        // Drawn like an app, with its saved label.
        item("Docs").assertIsDisplayed()
        compose.onNodeWithText("Docs").assertIsDisplayed()
        drag(handle("Docs"), column * 2, row)

        assertEquals(Cell(2, 2), cellOf("Docs"))
        done()
        assertEquals(listOf(search, GridItem(docs, 2, 2, 1, 1), allApps.copy(row = 3)), appsItems)
    }

    @Test
    fun removingAShortcutInEditModeDropsItOnDone() {
        val docs = Section.Shortcut(apps.first { it.label == "Maps" }.packageName, "route-home", "Docs")
        appsHas(search, GridItem(docs, 0, 1, 1, 1), allApps)
        startEditing()
        compose.onNodeWithContentDescription("Remove Docs").performClick()
        done()
        assertEquals(listOf(search, allApps), appsItems)
    }

    @Test
    fun tappingAShortcutDoesntSelectItForResizing() {
        val docs = Section.Shortcut(apps.first { it.label == "Maps" }.packageName, "route-home", "Docs")
        appsHas(search, GridItem(docs, 0, 1, 1, 1), allApps)
        startEditing()
        item("Docs").performClick()

        // Always 1×1, like an app.
        widthHandle("Docs").assertDoesNotExist()
        heightHandle("Docs").assertDoesNotExist()
    }

    @Test
    fun unitLinesShowWhileEditingOnly() {
        setLauncher()
        openDrawer()
        compose.onNodeWithTag(EditUnitLinesTag).assertDoesNotExist()
        editFromMenu()
        compose.onNodeWithTag(EditUnitLinesTag).assertIsDisplayed()
        // Across the whole grid, under the items: Search's box hides them where it is drawn.
        assertEquals(boundsPx(EditGridTag), boundsPx(EditUnitLinesTag))

        // In the empty cells right of the widget (unit columns 12-23 of rows 6-11), a unit's edge is drawn over the
        // drawer and every 4th one is stronger.
        val grid = boundsPx(EditGridTag)
        val xs = gridEdges(grid.width.roundToInt(), 24)
        val ys = rowEdges(grid.height.roundToInt(), 30)
        val y = (grid.top + (ys[8] + ys[9]) / 2).roundToInt()
        val shot = File("build/outputs/roborazzi/DrawerEditMode_unitLinesPixels.png")
        compose.onRoot().captureRoboImage(shot.path)
        val pixels = BitmapFactory.decodeFile(shot.path)
        fun at(x: Int) = pixels.getPixel(grid.left.roundToInt() + x, y)
        fun distance(a: Int, b: Int) = listOf(16, 8, 0).sumOf { kotlin.math.abs((a shr it and 0xff) - (b shr it and 0xff)) }
        val empty = at((xs[13] + xs[14]) / 2)
        val faint = at(xs[13])
        val strong = at(xs[16])
        assertTrue("a faint line shows", distance(faint, empty) > 0)
        assertTrue("every 4th line is stronger", distance(strong, empty) > distance(faint, empty))
        // One pixel wide.
        assertEquals(empty, at(xs[13] + 1))
        assertEquals(empty, at(xs[13] - 1))

        done()
        compose.onNodeWithTag(EditUnitLinesTag).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-xhdpi")
    fun unitLinesRender() {
        appsHas(search, widget, app("Clock", 2, 1), app("Maps", 3, 1), allApps)
        startEditing()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_unitLines.png")
    }

    @Test
    fun draggingAnAppByThreeUnitsMovesItThreeUnitColumns() {
        appsHas(search, app("Clock", 0, 1), allApps)
        startEditing()
        // Long-pressed in its middle, three units in from its corner, and moved three units right: its corner, not the
        // finger, picks the unit.
        val by = with(compose.density) { (unitWidth * 3).toPx() }
        item("Clock").performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(12) { moveBy(Offset(by / 12, 0f)) }
            up()
        }
        done()

        assertEquals(listOf(search, app("Clock", 0, 1).units().copy(column = 3), allApps), appsItems)
    }

    @Test
    fun draggingAnAppToAnEmptyCellLeavesTheCellsBetweenEmpty() {
        appsHas(search, app("Clock", 0, 1), allApps)
        startEditing()
        drag(handle("Clock"), column * 3, 0.dp)

        assertEquals(Cell(3, 1), cellOf("Clock"))
        assertEquals(0, saves)
        done()
        assertEquals(listOf(search, app("Clock", 3, 1), allApps), appsItems)
    }

    @Test
    fun draggingOverAWidgetMovesItAsideOnlyWhileOverIt() {
        val bottom = allApps.copy(row = 4, height = 1)
        appsHas(search, widget, app("Clock", 3, 3), bottom)
        startEditing()
        val clock = handle("Clock")
        // Onto the widget's second column: it moves down a row, its nearest free place.
        press(clock, -(column * 2), -(row * 2))
        assertEquals(Cell(0, 2), cellOf("Widget (unavailable)"))
        compose.onNodeWithTag(DropRefusedTag).assertDoesNotExist()
        // On past it to an empty cell: it is back where it was.
        moveOn(clock, column * 2, 0.dp)
        assertEquals(Cell(0, 1), cellOf("Widget (unavailable)"))
        clock.performTouchInput { up() }

        assertEquals(Cell(3, 1), cellOf("Clock"))
        done()
        assertEquals(listOf(search, widget, app("Clock", 3, 1), bottom), appsItems)
    }

    @Test
    @Config(qualifiers = "w400dp-h400dp")
    fun droppingWhereNothingCanMovePutsTheItemBack() {
        val big = widgetAt(1, 0, 0, 3, 4)
        val full = listOf(big, app("Clock", 3, 0), app("Camera", 3, 1), app("Maps", 3, 2), app("Calendar", 3, 3))
        appsHas(*full.toTypedArray())
        startEditing()
        val clock = handle("Clock")
        // Onto the 3 × 4 widget, which has nowhere else to go: the cell under the drop is tinted.
        press(clock, -(column * 2), row * 5 / 4)
        val tint = compose.onNodeWithTag(DropRefusedTag).getBoundsInRoot()
        val grid = grid()
        val cell = grid.width / 4
        assertEquals((grid.left + cell).value, tint.left.value, 1f)
        assertEquals((grid.top + grid.height / 4).value, tint.top.value, 1f)
        assertEquals(cell.value, tint.width.value, 1f)
        assertEquals(Cell(0, 0), cellOf("Widget (unavailable)", rows = 4))
        clock.performTouchInput { up() }

        compose.onNodeWithTag(DropRefusedTag).assertDoesNotExist()
        assertEquals(Cell(3, 0), cellOf("Clock", rows = 4))
        done()
        assertEquals(full, appsItems)
    }

    @Test
    fun draggingAllAppsBottomHandleUpARowShrinksIt() {
        startEditing()
        item("All apps").performClick()
        compose.onNodeWithText(size(4, 2)).assertIsDisplayed()
        drag(heightHandle("All apps"), 0.dp, -row)

        compose.onNodeWithText(size(4, 1)).assertIsDisplayed()
        done()
        assertEquals(listOf(search, widget, allApps.copy(height = 1)), appsItems)
    }

    @Test
    fun draggingSearchRightHandleNarrowsIt() {
        startEditing()
        item("Search").performClick()
        compose.onNodeWithText(size(4, 1)).assertIsDisplayed()
        drag(widthHandle("Search"), -(column * 2), 0.dp)

        compose.onNodeWithText(size(2, 1)).assertIsDisplayed()
        done()
        assertEquals(listOf(search.copy(width = 2), widget, allApps), appsItems)
    }

    @Test
    fun wideningAWidgetOverAnAppMovesTheApp() {
        appsHas(search, widget, app("Clock", 2, 2), allApps)
        startEditing()
        selectWidget()
        drag(widthHandle(), column, 0.dp)

        compose.onNodeWithText(size(3, 2)).assertIsDisplayed()
        // Beside where it was, though the first free cell is above that.
        assertEquals(Cell(3, 2), cellOf("Clock"))
        done()
        assertEquals(listOf(search, widget.copy(width = 3), app("Clock", 3, 2), allApps), appsItems)
    }

    @Test
    fun aResizeThatWouldPushAnItemOffTheGridDoesntHappen() {
        startEditing()
        selectWidget()
        // A third row would cover All apps, which has nowhere else to go.
        drag(heightHandle(), 0.dp, row)

        compose.onNodeWithText(size(2, 2)).assertIsDisplayed()
        done()
        assertEquals(listOf(search, widget, allApps), appsItems)
    }

    @Test
    @Config(qualifiers = "w400dp-h400dp")
    fun anItemThatFitsNowhereIsCountedAndKeepsItsCell() {
        val clock = app("Clock", 0, 6)
        appsHas(widgetAt(1, 0, 0, 4, 4), clock)
        startEditing()

        compose.onNodeWithText("1 item doesn't fit").assertIsDisplayed()
        handle("Clock").assertDoesNotExist()
        done()
        assertEquals(listOf(widgetAt(1, 0, 0, 4, 4), clock), appsItems)
    }

    @Test
    @Config(qualifiers = "w400dp-h400dp")
    fun itemsThatFitNowhereAreCountedInThePlural() {
        appsHas(widgetAt(1, 0, 0, 4, 4), app("Clock", 0, 6), app("Maps", 1, 6))
        startEditing()

        compose.onNodeWithText("2 items don't fit").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w400dp-h400dp")
    fun anItemCutOffShowsInAFreeCellAndIsSavedThere() {
        appsHas(widgetAt(1, 0, 0, 4, 3), app("Clock", 0, 6))
        startEditing()

        assertEquals(Cell(0, 3), cellOf("Clock", rows = 4))
        compose.onNodeWithText("1 item doesn't fit").assertDoesNotExist()
        done()
        assertEquals(listOf(widgetAt(1, 0, 0, 4, 3), app("Clock", 0, 3)), appsItems)
    }

    private fun assertAppShown(label: String, shown: Boolean) =
        assertEquals(label, if (shown) 1 else 0, compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().size)

    @Test
    fun allAppsOneRowTallShowsOneRowOfApps() {
        appsHas(search, allApps.copy(row = 1, height = 1))
        startEditing()

        listOf("Calendar", "Camera", "Clock", "Maps").forEach { assertAppShown(it, true) }
        listOf("Messages", "Settings").forEach { assertAppShown(it, false) }
    }

    /** Apps holds a titled free-grid box "Games" of Calendar and Camera, over rows 1 and 2. */
    private fun gamesBox(style: AppBoxStyle = AppBoxStyle.Card): GridItem {
        var s = settings.addGroup("Games").setInGroup("g1", apps[0].key, true).setInGroup("g1", apps[1].key, true)
            .addAppBox("Games", AppBoxKind.FreeGrid("g1", emptyMap()))
        val id = s.appBoxes.last().id
        s = s.setBoxLook(id, AppBoxLook(style, showTitle = true))
        settings = s
        return GridItem(Section.AppBox(id), 0, 1, 4, 2)
    }

    /** The colour of the box tile's card near its bottom end, clear of its icons, on a Wallpaper drawer. */
    private fun cardPixel(opaque: Boolean): Int {
        val item = gamesBox()
        val id = (item.section as Section.AppBox).boxId
        settings = settings.setBoxLook(id, settings.appBox(id)!!.look.copy(opaque = opaque)).setBackground("apps", DrawerBackground.Wallpaper)
        appsHas(search, item)
        startEditing()
        val card = boundsPx(EditBoxCardTag)
        val shot = File("build/outputs/roborazzi/DrawerEditMode_boxCardPixel.png")
        compose.onRoot().captureRoboImage(shot.path)
        return BitmapFactory.decodeFile(shot.path).getPixel((card.right - 12).roundToInt(), (card.bottom - 6).roundToInt())
    }

    private fun channels(c: Int) = listOf(c shr 16 and 0xff, c shr 8 and 0xff, c and 0xff)

    @Test
    fun anOpaqueBoxTileIsDrawnInSurfaceContainerHighLikeTheDrawer() {
        val pixel = cardPixel(opaque = true)
        assertEquals(channels(scheme!!.surfaceContainerHigh.toArgb()), channels(pixel))
    }

    @Test
    fun aTranslucentBoxTileOnAWallpaperIsNotSurfaceContainerHigh() {
        val pixel = cardPixel(opaque = false)
        assertTrue(channels(scheme!!.surfaceContainerHigh.toArgb()) != channels(pixel))
    }

    @Test
    fun aFreeGridBoxPlacementShowsItsNameAndAppIcons() {
        appsHas(search, gamesBox())
        startEditing()

        compose.onNodeWithTag(EditBoxNameTag, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Games", useUnmergedTree = true).assertIsDisplayed()
        assertAppShown("Calendar", true)
        assertAppShown("Camera", true)
        assertAppShown("Clock", false)
    }

    @Test
    fun aTitledBoxsEditTileShowsItsTitleAndAnUntitledFreeGridTileItsName() {
        val item = gamesBox()
        val id = (item.section as Section.AppBox).boxId
        settings = settings.setBoxTitle(id, "Tools")
        appsHas(search, item)
        startEditing()
        compose.onNodeWithTag(EditBoxNameTag, useUnmergedTree = true).assertTextEquals("Tools")
        compose.onAllNodesWithText("Games", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun anUntitledFreeGridBoxTileShowsItsName() {
        val item = gamesBox()
        val id = (item.section as Section.AppBox).boxId
        settings = settings.setBoxLook(id, AppBoxLook(AppBoxStyle.Card, showTitle = false)).setBoxTitle(id, "Tools")
        appsHas(search, item)
        startEditing()
        compose.onNodeWithTag(EditBoxNameTag, useUnmergedTree = true).assertTextEquals("Games")
    }

    @Test
    fun aTitledCardBoxPreviewHasTheHeaderStripWithTheNameAtTheFirstIconsEdge() {
        appsHas(search, gamesBox())
        startEditing()

        val strip = compose.onNodeWithTag(AppBoxHeaderTag, useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        assertEquals(BOX_TITLE_DP.toFloat(), strip.height.value, 0.5f)
        val name = compose.onNodeWithTag(EditBoxNameTag, useUnmergedTree = true).getBoundsInRoot()
        assertTrue("name ${name.top}..${name.bottom} inside the strip", name.top >= strip.top && name.bottom <= strip.bottom)
        // The first icon's edge in four columns of Medium icons across the card, here 13.5 dp in, and clear of the drag handle.
        val edge = (strip.width.value / 4 - IconSize.Medium.dp) / 2
        assertEquals(strip.left.value + maxOf(edge, DragHandleSize.value), name.left.value, 1f)
    }

    @Test
    fun aTitledBareBoxPreviewHasNoStrip() {
        appsHas(search, gamesBox(AppBoxStyle.Bare))
        startEditing()

        compose.onNodeWithTag(EditBoxNameTag, useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithTag(AppBoxHeaderTag, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun theEditSearchPillFollowsTheDrawersLook() {
        appsHas(search, gamesBox(AppBoxStyle.Bare))
        compose.onAllNodesWithTag(SearchIconTag, useUnmergedTree = true).assertCountEquals(0)
        settings = settings.updateSearch("apps") { it.copy(look = SearchLook(showIcon = false, showHint = false)) }
        startEditing()

        compose.onNodeWithTag(EditSearchPillTag).assertExists()
        compose.onAllNodesWithTag(SearchIconTag, useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithTag(SearchHintTag, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun theEditSearchPillShowsIconAndHintByDefault() {
        appsHas(search, gamesBox(AppBoxStyle.Bare))
        startEditing()

        compose.onAllNodesWithTag(SearchIconTag, useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithTag(SearchHintTag, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun theSearchPillFillsItsCellAsAnAppBoxDoes() {
        appsHas(search, gamesBox(AppBoxStyle.Bare))
        startEditing()

        val pill = compose.onNodeWithTag(EditSearchPillTag).getBoundsInRoot()
        val box = item("Games").getBoundsInRoot()
        assertEquals("left", box.left.value, pill.left.value, 0.5f)
        assertEquals("right", box.right.value, pill.right.value, 0.5f)
    }

    @Test
    fun aFreeGridBoxPlacementCanBeSelectedAndResized() {
        val box = gamesBox()
        appsHas(search, box)
        startEditing()
        item("Games").performClick()
        compose.onNodeWithText(size(4, 2)).assertIsDisplayed()
        drag(heightHandle("Games"), 0.dp, row)

        compose.onNodeWithText(size(4, 3)).assertIsDisplayed()
        done()
        assertEquals(listOf(search, box.copy(height = 3)), appsItems)
    }

    @Test
    fun allAppsFourRowsTallShowsEveryApp() {
        appsHas(search, allApps.copy(row = 1, height = 4))
        startEditing()

        apps.forEach { assertAppShown(it.label, true) }
    }

    @Test
    fun editModeLaysItemsOutWhereTheirCellsAre() {
        // The same cells listed bottom to top.
        appsHas(allApps, widget, search)
        startEditing()

        assertEquals(Cell(0, 0), cellOf("Search"))
        assertEquals(Cell(0, 1), cellOf("Widget (unavailable)"))
        assertEquals(Cell(0, 3), cellOf("All apps"))
        selectWidget()
        compose.onNodeWithText(size(2, 2)).assertIsDisplayed()
        done()
        assertEquals(listOf(allApps, widget, search), appsItems)
    }

    @Test
    fun draggingTheRightHandleByOneColumnChangesCols() {
        startEditing()
        selectWidget()
        compose.onNodeWithTag(SizeCaptionTag).assertIsDisplayed()
        drag(widthHandle(), column, 0.dp)

        compose.onNodeWithText(size(3, 2)).assertIsDisplayed()
        done()
        assertEquals(3 to 2, appsWidget)
    }

    @Test
    fun aWidgetShrinksToOneByOneUnitButNoFurtherAndWidensToTheGridsWidth() {
        startEditing()
        selectWidget()
        // Up past its top and left past its start: without a known provider it stops at one unit each way.
        drag(heightHandle(), 0.dp, -(row * 5))
        compose.onNodeWithText("12 × 1").assertIsDisplayed()
        drag(widthHandle(), -(column * 6), 0.dp)
        compose.onNodeWithText("1 × 1").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_widgetOneByOne.png")
        // Its handles keep their size, standing out past it.
        heightHandle().assertHeightIsEqualTo(20.dp)
        widthHandle().assertHeightIsEqualTo(48.dp)
        // Its ✕ stands just above it, so a tap on its drag handle still reaches the widget.
        val widget = item("Widget (unavailable)").getBoundsInRoot()
        assertEquals(widget.top.value, compose.onNodeWithContentDescription("Remove Widget (unavailable)").getBoundsInRoot().bottom.value, 0.5f)
        done()
        assertEquals(1 to 1, appsWidget)

        // As wide as the grid is the full width.
        editFromMenu()
        handle("Widget (unavailable)").performClick()
        drag(widthHandle(), column * 6, 0.dp)
        compose.onNodeWithText("24 × 1").assertIsDisplayed()
        done()
        assertEquals(24 to 1, appsWidget)
    }

    @Test
    fun searchStopsAtFourUnitsTall() {
        startEditing()
        item("Search").performClick()
        drag(heightHandle("Search"), 0.dp, -(row * 2))

        compose.onNodeWithText("24 × $SEARCH_MIN_UNITS").assertIsDisplayed()
        done()
        assertEquals(listOf(search.units().copy(height = SEARCH_MIN_UNITS), widget.units(), allApps.units()), settings.drawers.first { it.id == "apps" }.items)
    }

    @Test
    fun aTitledBoxStopsAtItsMinimumHeightAndWidth() {
        val box = gamesBox()
        val id = (box.section as Section.AppBox).boxId
        // One row of apps under its title: 8 units tall, an app's 6 wide.
        settings = settings.copy(appBoxes = settings.appBoxes.map { if (it.id == id) it.copy(rows = 1) else it })
        val (minWidth, minHeight) = settings.appBox(id)!!.minUnits()
        assertEquals(6 to 8, minWidth to minHeight)
        appsHas(search, box)
        startEditing()
        item("Games").performClick()
        compose.onNodeWithText(size(4, 2)).assertIsDisplayed()
        // Up two cells, 12 units, past its 8: it stops there.
        drag(heightHandle("Games"), 0.dp, -(row * 2))
        compose.onNodeWithText("24 × $minHeight").assertIsDisplayed()
        // Left by the whole grid: it stops at an app's width.
        drag(widthHandle("Games"), -(column * 4), 0.dp)
        compose.onNodeWithText("$minWidth × $minHeight").assertIsDisplayed()
        done()

        val items = settings.drawers.first { it.id == "apps" }.items
        assertEquals(listOf(search.units(), box.units().copy(width = minWidth, height = minHeight)), items)
    }

    @Test
    fun anUndockedBoxResizesDownToOneRowWhateverItsSavedRows() {
        val box = gamesBox()
        val id = (box.section as Section.AppBox).boxId
        // Saved 5 rows, but undocked its least is one row of apps under its title: 8 units tall.
        settings = settings.copy(appBoxes = settings.appBoxes.map { if (it.id == id) it.copy(rows = 5) else it })
        assertEquals(6 to 8, settings.appBox(id)!!.minUnits())
        appsHas(search, box)
        startEditing()
        item("Games").performClick()
        // Up two cells, 12 units, past its 8: it stops there.
        drag(heightHandle("Games"), 0.dp, -(row * 2))
        compose.onNodeWithText("24 × 8").assertIsDisplayed()
        done()

        assertEquals(listOf(search.units(), box.units().copy(height = 8)), settings.drawers.first { it.id == "apps" }.items)
    }

    @Test
    fun aTabbedListPreviewShowsTheRowsItsUnitsFitBelowATabsStripAsTallAsTheDrawers() {
        appsHas(search, allApps.copy(row = 1, height = 4))
        settings = settings.addGroup("Games").setBoxGroups(ALL_APPS_BOX_ID, listOf("personal", "g1")).setBoxTabs(ALL_APPS_BOX_ID, true)
        // 24 units, 384 dp: the 48 dp strip and 4 rows of 84 dp, as the drawer shows it.
        assertEquals(4, settings.appBox(ALL_APPS_BOX_ID)!!.rowsIn(24))
        startEditing()

        val box = item("All apps").getBoundsInRoot()
        fun middle(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isItem("All apps"))).getBoundsInRoot().let { (it.top + it.bottom).value / 2 }
        val rowsHeight = box.height.value - TABS_STRIP_DP
        // Calendar in the middle of the first of 4 rows stretched below the strip, Messages of the second.
        assertEquals(box.top.value + TABS_STRIP_DP + rowsHeight / 8, middle("Calendar"), 1f)
        assertEquals(rowsHeight / 4, middle("Messages") - middle("Calendar"), 1f)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_tabbedPreviewRows.png")
    }

    @Test
    fun widgetRowsStopAtTheGridsBottom() {
        appsHas(search, widget)
        startEditing()
        selectWidget()
        // Without a known provider a widget may be up to 640 dp, far more than the grid's rows below Search.
        drag(heightHandle(), 0.dp, row * 10)

        compose.onNodeWithText(size(2, 4)).assertExists()
        done()
        assertEquals(listOf(search, widget.copy(height = 4)), appsItems)
    }

    @Test
    fun removeTakesAnItemOut() {
        startEditing()
        compose.onNodeWithContentDescription("Remove Widget (unavailable)").performClick()
        done()

        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), appsSections)
    }

    @Test
    fun doneSavesOnceAndLeaves() {
        startEditing()
        selectWidget()
        drag(widthHandle(), column, 0.dp)
        // Nothing is saved before Done.
        assertEquals(0, saves)
        assertEquals(2 to 2, appsWidget)

        done()
        assertEquals(1, saves)
        assertEquals(3 to 2, appsWidget)
        assertEditing(false)
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
    }

    @Test
    fun appsEditRenders() {
        startEditing()
        item("Search").performClick()
        widthHandle("Search").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_appsSearchSelected.png")
        item("All apps").performClick()
        heightHandle("All apps").assertIsDisplayed()
        widthHandle("Search").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_appsAllAppsSelected.png")
    }

    @Test
    fun homeEditRender() {
        settings = settings.copy(
            drawers = settings.drawers.map {
                // Home's Small apps without labels are 5 × 4 units.
                if (it.id == HOME_ID) it.copy(items = listOf(widgetAt(8, 0, 0, 3, 2).units(), GridItem(Section.App(apps[2].key), 18, 0, 5, 4), GridItem(Section.App(apps[3].key), 0, 18, 5, 4))) else it
            },
        )
        setLauncher()
        compose.onRoot().performTouchInput { longClick(Offset(width / 2f, height * 0.9f)) }
        compose.onNodeWithText("Edit layout").performClick()
        selectWidget()

        compose.onNodeWithText(size(3, 2)).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_home.png")
    }

    @Test
    fun backSavesAndLeaves() {
        startEditing()
        compose.onNodeWithContentDescription("Remove Widget (unavailable)").performClick()
        back()

        assertEditing(false)
        assertEquals(1, saves)
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), appsSections)
        // Still in the drawer; the next Back goes home.
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        back()
        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
    }

    @Test
    fun homePressSavesAndGoesHome() {
        startEditing()
        compose.onNodeWithContentDescription("Remove Widget (unavailable)").performClick()
        homePresses++
        compose.waitForIdle()

        assertEditing(false)
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), appsSections)
        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
    }

    @Test
    fun swipesDontNavigateWhileEditing() {
        startEditing()
        compose.onRoot().performTouchInput { swipeDown() }
        compose.onRoot().performTouchInput { swipeLeft() }

        assertEditing(true)
        done()
        // The Apps drawer goes home on a swipe down, but it is still shown.
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        compose.onRoot().performTouchInput { swipeDown() }
        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
    }

    @Test
    fun homeEditModeHasNoSwipesOrMenu() {
        settings = settings.setGesture(HOME_ID, Gesture.SwipeLeft, "apps")
        setLauncher()
        compose.onRoot().performTouchInput { longClick() }
        compose.onNodeWithText("Edit layout").performClick()

        assertEditing(true)
        compose.onNodeWithText("Home").assertIsDisplayed()
        // Sideways, and on the top bar, the edit grid's scrolling doesn't take the gesture.
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.onNodeWithText("Editing layout").performTouchInput { swipeUp(endY = centerY - 300f) }
        compose.onNodeWithText("Editing layout").performTouchInput { longClick() }
        assertEditing(true)
        compose.onNodeWithText("Launcher settings").assertDoesNotExist()
        done()
        // Home swipes up and left to Apps, but nothing moved while editing.
        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
    }

    @Test
    fun editSurvivesRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            LauncherTheme {
                LauncherContent(apps, onLaunch = {}, homePresses = 0, settings = settings, onSettingsChange = { settings = it })
            }
        }
        openDrawer()
        editFromMenu()
        compose.onNodeWithContentDescription("Remove Widget (unavailable)").performClick()
        restoration.emulateSavedInstanceStateRestore()

        assertEditing(true)
        compose.onNodeWithContentDescription("Remove Widget (unavailable)").assertDoesNotExist()
        done()
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), appsSections)
    }

    @Test
    fun longPressOnAWidgetDoesNothing() {
        setLauncher()
        openDrawer()
        compose.onNodeWithTag("widget:7").performTouchInput { longClick() }

        assertEditing(false)
        compose.onNodeWithText("Add to…").assertDoesNotExist()
        assertEquals(0, saves)
    }

    @Test
    fun shortcutCellKeepsItsLabelAndTheHandleLeavesTheIcon() {
        val docs = Section.Shortcut(apps.first { it.label == "Maps" }.packageName, "route-home", "Docs")
        val icon = android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF1565C0.toInt()) }
        val system = object : ShortcutSystem {
            override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) =
                ShortcutLook(android.graphics.Bitmap.createScaledBitmap(icon, iconPx, iconPx, false).asImageBitmap(), true, null)
            override fun start(shortcut: Section.Shortcut) = true
            override fun syncPins(held: Set<ShortcutKey>) {}
        }
        appsHas(search, GridItem(docs, 0, 1, 1, 1), allApps)
        searchOpensHome()
        setLauncher(system)
        openDrawer()
        editFromMenu()
        repeat(10) {
            Thread.sleep(20)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.waitForIdle()
        }

        assertCellFitsAndIconClearsHandle(1, "Docs", "Move Docs")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_shortcut.png")
    }

    /** Apps with Search and the built-in box two rows tall below it, its tabs on and Games beside Personal in its list. */
    private fun appsHasTabbedBox() {
        appsHas(search, allApps.copy(row = 1))
        settings = settings.addGroup("Games").setBoxGroups(ALL_APPS_BOX_ID, listOf("personal", "g1")).setBoxTabs(ALL_APPS_BOX_ID, true)
    }

    @Test
    fun aBoxWithTabsShowsThemAndItsBottomHandleResizesIt() {
        appsHasTabbedBox()
        startEditing()
        item("All apps").assert(hasAnyDescendant(hasText("Personal"))).assert(hasAnyDescendant(hasText("Games")))
        item("All apps").performClick()
        compose.onNodeWithText(size(4, 2)).assertIsDisplayed()
        drag(heightHandle("All apps"), 0.dp, row)

        compose.onNodeWithText(size(4, 3)).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_tabsSelected.png")
        done()
        assertEquals(listOf(search, allApps.copy(row = 1, height = 3)), appsItems)
    }

    @Test
    fun aBoxWithoutTabsShowsNone() {
        appsHas(search, allApps.copy(row = 1))
        settings = settings.addGroup("Games").setBoxGroups(ALL_APPS_BOX_ID, listOf("personal", "g1"))
        startEditing()
        item("All apps").assert(hasAnyDescendant(hasText("Calendar")))
        compose.onNode(hasText("Games")).assertDoesNotExist()
    }

    @Test
    fun settingsDefaultsKeepTheAllAppsBox() {
        assertEquals(listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID), DEFAULT_LIST_GROUPS)
        assertEquals(AppBoxKind.List(DEFAULT_LIST_GROUPS, false), ALL_APPS_BOX.kind)
        assertEquals(ALL_APPS_ITEM, DEFAULT_DRAWER.items.map { it.section }.single { it is Section.AppBox })
    }

    @Test
    fun editModesGridUsesTheAreaBetweenTheDocks() {
        val group = AppGroup("dockGroup", "Dock", listOf(apps[1].key))
        settings = settings.copy(
            groups = settings.groups + group,
            appBoxes = settings.appBoxes +
                AppBox("top", "Top", AppBoxKind.FreeGrid(group.id, emptyMap()), dock = DockEdge.Top, rows = 1, dockOn = listOf("apps")) +
                AppBox("bottom", "Bottom", AppBoxKind.FreeGrid(group.id, emptyMap()), AppBoxLook(AppBoxStyle.Card), DockEdge.Bottom, 2, listOf("apps")),
        )
        startEditing()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_docks.png")
        val grid = grid()
        val bar = compose.onNodeWithTag(EditBarTag).getBoundsInRoot()
        val top = compose.onNodeWithTag(dockedBoxTag("top")).getBoundsInRoot()
        val bottom = compose.onNodeWithTag(dockedBoxTag("bottom")).getBoundsInRoot()
        // The top dock shows below the bar, and the grid 8 dp inside the space between the docks.
        assertEquals(bar.bottom.value, top.top.value, 0.5f)
        assertEquals((top.bottom + 8.dp).value, grid.top.value, 0.5f)
        assertEquals((bottom.top - 8.dp).value, grid.bottom.value, 0.5f)
        assertEquals(compose.onRoot().getBoundsInRoot().bottom.value, bottom.bottom.value, 0.5f)
        // The docks are inert meanwhile.
        compose.onNode(hasText("Camera") and hasAnyAncestor(hasTestTag(dockedBoxTag("top")))).assertDoesNotExist()
        compose.onNodeWithTag(dockedBoxTag("bottom")).performTouchInput { longClick() }
        compose.onNodeWithTag(DrawerMenuTag).assertDoesNotExist()
    }

    /** A row of a box of the default look. */
    private val boxRow = rowHeightDp(IconSize.Medium, true).dp

    /** How tall a bare box of the default look docks with [rows] rows: whole units, 96 dp for one row of 84, 176 for two. */
    private fun docked(rows: Int) = (unitsFor(rows * rowHeightDp(IconSize.Medium, true)) * GRID_UNIT_DP).dp

    /** Docks a free-grid box named [name] at [edge] of drawers [on], one row tall. */
    private fun docks(name: String, edge: DockEdge, on: List<String> = listOf("apps")) {
        val group = AppGroup("dockGroup", "Dock", listOf(apps[1].key))
        settings = settings.copy(
            groups = settings.groups.filter { it.id != group.id } + group,
            appBoxes = settings.appBoxes + AppBox(name, name, AppBoxKind.FreeGrid(group.id, emptyMap()), dock = edge, rows = 1, dockOn = on),
        )
    }

    private fun dockBox(name: String) = compose.onNodeWithTag(dockedBoxTag(name))

    private fun dockRowsOf(name: String) = settings.appBox(name)!!.rows

    @Test
    fun aDockedBoxIsSelectedByATapAndHasOnlyItsHeightHandle() {
        docks("Bottom", DockEdge.Bottom)
        startEditing()
        heightHandle("Bottom").assertDoesNotExist()
        dockBox("Bottom").performClick()

        heightHandle("Bottom").assertIsDisplayed()
        handle("Bottom").assertDoesNotExist()
        compose.onNodeWithContentDescription("Remove Bottom").assertDoesNotExist()
        compose.onNodeWithContentDescription("Width of Bottom").assertDoesNotExist()
        // Selecting an item in the grid unselects it, and so does a second tap.
        item("All apps").performClick()
        heightHandle("Bottom").assertDoesNotExist()
        dockBox("Bottom").performClick()
        dockBox("Bottom").performClick()
        heightHandle("Bottom").assertDoesNotExist()
    }

    @Test
    fun aBottomDockedBoxsTopHandleDraggedUpARowMakesItTwoRowsTall() {
        docks("Bottom", DockEdge.Bottom)
        startEditing()
        dockBox("Bottom").performClick()
        // On its inner edge, the top one.
        assertEquals(dockBox("Bottom").getBoundsInRoot().top.value, heightHandle("Bottom").getBoundsInRoot().top.value, 0.5f)
        val gridBottom = grid().bottom
        drag(heightHandle("Bottom"), 0.dp, -boxRow)

        dockBox("Bottom").assertHeightIsEqualTo(docked(2))
        // The grid's last rows move up with it, by the whole units it grew, while still editing.
        assertEquals((gridBottom - (docked(2) - docked(1))).value, grid().bottom.value, 0.5f)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_dockHeight.png")
        assertEquals(1, dockRowsOf("Bottom"))
        done()
        assertEquals(2, dockRowsOf("Bottom"))
    }

    @Test
    fun aTopDockedBoxsHandleIsOnItsBottomEdgeAndDraggingItDownGrowsIt() {
        docks("Top", DockEdge.Top)
        startEditing()
        dockBox("Top").performClick()
        assertEquals(dockBox("Top").getBoundsInRoot().bottom.value, heightHandle("Top").getBoundsInRoot().bottom.value, 0.5f)
        val gridTop = grid().top
        drag(heightHandle("Top"), 0.dp, boxRow)

        dockBox("Top").assertHeightIsEqualTo(docked(2))
        assertEquals((gridTop + (docked(2) - docked(1))).value, grid().top.value, 0.5f)
        done()
        assertEquals(2, dockRowsOf("Top"))
    }

    @Test
    fun aDockedBoxsHeightStaysBetweenOneRowAndHalfTheDrawersHeight() {
        docks("Bottom", DockEdge.Bottom)
        startEditing()
        dockBox("Bottom").performClick()
        drag(heightHandle("Bottom"), 0.dp, boxRow)
        dockBox("Bottom").assertHeightIsEqualTo(docked(1))

        // Apps has 30 unit rows, so its dock up to 15: two rows of 84 dp are 11 units, three 16, so two at most.
        drag(heightHandle("Bottom"), 0.dp, -(boxRow * 4))
        dockBox("Bottom").assertHeightIsEqualTo(docked(2))
        done()
        assertEquals(2, dockRowsOf("Bottom"))
    }

    @Test
    fun aDockedBoxsNewHeightShowsOnEveryDrawerItDocksOn() {
        docks("Bottom", DockEdge.Bottom, on = listOf(HOME_ID, "apps"))
        startEditing()
        dockBox("Bottom").performClick()
        drag(heightHandle("Bottom"), 0.dp, -boxRow)
        done()
        assertEditing(false)
        back()

        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
        dockBox("Bottom").assertIsDisplayed().assertHeightIsEqualTo(docked(2))
    }

    /** A list box "Games" one row of apps tall, 6 units: it fits over the rows above the widget. */
    private fun withBox() {
        settings = settings.addAppBox("Games", AppBoxKind.List(listOf(PERSONAL_ID), false)).let { it.setBoxRows(it.appBoxes.last().id, 1) }
        appsHas(widget)
    }

    @Test
    fun addWidgetThenABoxFromTheLauncherSectionPlacesItSelectedAndDoneSavesIt() {
        withBox()
        val id = settings.appBoxes.last().id
        startEditing()
        addButton("Add widget").performClick()
        compose.onNodeWithText("Games").performClick()

        assertEquals(0, saves)
        compose.onNodeWithTag(EditLayoutTag).assertIsDisplayed()
        compose.onNodeWithContentDescription("Move Games").assertIsDisplayed()
        // Selected: it shows its resize handles.
        compose.onNodeWithContentDescription("Width of Games").assertIsDisplayed()
        done()
        assertTrue(appsItems.any { it.section == Section.AppBox(id) })
    }

    @Test
    fun addWidgetListsOnlyWhatTheDrawerLacks() {
        val kind = AppBoxKind.List(listOf(PERSONAL_ID), false)
        settings = settings.addAppBox("Held", kind).addAppBox("Free", kind)
        appsHas(search, GridItem(Section.AppBox(settings.appBoxes.first { it.name == "Held" }.id), 0, 1, 4, 1))
        docks("Docked", DockEdge.Bottom)
        startEditing()
        addButton("Add widget").performClick()

        // Picker rows read "<kind> · Full width"; the drawer and dock show boxes without that line.
        compose.onNodeWithText("Free").assertIsDisplayed()
        compose.onAllNodes(hasText("Held") and hasText("List · Full width")).assertCountEquals(0)
        compose.onAllNodesWithText("Free grid · Full width").assertCountEquals(0)
        compose.onNodeWithText("1 row · Full width").assertDoesNotExist()
    }

    @Test
    fun addWidgetThenSearchFromTheLauncherSectionPlacesIt() {
        appsHas(widget)
        startEditing()
        addButton("Add widget").performClick()
        compose.onNodeWithText("Search").performClick()

        compose.onNodeWithContentDescription("Move Search").assertIsDisplayed()
        done()
        // Full width and 4 units tall, its least height.
        assertTrue(appsItems.any { it.section == Section.Search && it.width == 24 && it.height == SEARCH_MIN_UNITS })
    }

    @Test
    fun aYOnADrawerRowEdgeLandsOnTheSameEditRowEdge() {
        // A 1000 px drawer grid from y 100 and an 800 px edit grid, five rows each: row 2 starts at 400 and 320.
        assertEquals(320f, drawerToEditY(500f, 100f, 1000, 800, 5), 0.001f)
        assertEquals(800f, drawerToEditY(1100f, 100f, 1000, 800, 5), 0.001f)
    }

    @Test
    fun aYHalfwayIntoARowLandsHalfwayIntoTheEditRow() {
        val from = rowEdges(1003, 7)
        val to = rowEdges(777, 7)
        val y = 40f + (from[3] + from[4]) / 2f
        assertEquals((to[3] + to[4]) / 2f, drawerToEditY(y, 40f, 1003, 777, 7), 0.001f)
        // A quarter into the last row.
        assertEquals(to[6] + (to[7] - to[6]) / 4f, drawerToEditY(40f + from[6] + (from[7] - from[6]) / 4f, 40f, 1003, 777, 7), 0.001f)
    }

    @Test
    fun aYOffTheDrawersGridClampsToTheEditGrid() {
        assertEquals(0f, drawerToEditY(10f, 100f, 1000, 800, 5), 0.001f)
        assertEquals(800f, drawerToEditY(5000f, 100f, 1000, 800, 5), 0.001f)
    }

    /** The keyboard's saved height in this test's window, [px] px tall. */
    private fun saveKeyboard(px: Int) = KeyboardHeight.from(compose.activity).save(Configuration.ORIENTATION_PORTRAIT, px)

    private fun windowPx() = compose.onRoot().fetchSemanticsNode().size.height

    private fun boundsPx(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /**
     * Where edit mode should show root y [y] px of Apps' drawer, whose grid runs inside the 8 dp inset and [dockTop] and
     * [dockBottom] dp of docked boxes (Robolectric's window has no bars): mapped row by row onto the edit grid.
     */
    private fun editYOf(y: Float, dockTop: Int = 0, dockBottom: Int = 0): Float {
        val window = windowPx()
        val (top, bottom) = with(compose.density) { (8 + dockTop).dp.roundToPx() to (8 + dockBottom).dp.roundToPx() }
        val grid = boundsPx(EditGridTag)
        return grid.top + drawerToEditY(y, top.toFloat(), window - top - bottom, grid.height.roundToInt(), 5)
    }

    @Test
    fun theKeyboardAreaIsOutlinedAtTheBottomOfTheGrid() {
        startEditing()
        previewOn()

        val area = boundsPx(EditKeyboardTag)
        val grid = boundsPx(EditGridTag)
        assertEquals("down to the grid's bottom", grid.bottom, area.bottom, 1f)
        assertEquals("across the grid", grid.width, area.width, 1f)
        // With no saved height the keyboard takes the bottom 40% of the window: its top is at 60%.
        assertEquals(editYOf(windowPx() * 0.6f), area.top, 1f)
        compose.onNode(hasText("Keyboard") and hasAnyAncestor(hasTestTag(EditKeyboardTag))).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_keyboard.png")
    }

    @Test
    fun aSavedHeightMovesTheOutline() {
        saveKeyboard(300)
        startEditing()
        previewOn()

        val window = windowPx()
        assertEquals(editYOf(window - 300f), boundsPx(EditKeyboardTag).top, 1f)
        assertEquals(boundsPx(EditGridTag).bottom, boundsPx(EditKeyboardTag).bottom, 1f)
    }

    @Test
    fun theDocksCountWhereTheOutlineIsMappedFrom() {
        docks("Top", DockEdge.Top)
        docks("Bottom", DockEdge.Bottom)
        val top = settings.dockHeightDp("apps", DockEdge.Top)
        val bottom = settings.dockHeightDp("apps", DockEdge.Bottom)
        assertTrue(top > 0 && bottom > 0)
        startEditing()
        previewOn()

        assertEquals(editYOf(windowPx() * 0.6f, top, bottom), boundsPx(EditKeyboardTag).top, 1f)
    }

    @Test
    fun aKeyboardAboveTheGridCoversAllOfIt() {
        saveKeyboard(100_000)
        startEditing()
        previewOn()

        assertEquals(boundsPx(EditGridTag), boundsPx(EditKeyboardTag))
    }

    @Test
    fun aKeyboardBelowTheGridDrawsNothing() {
        // 4 dp of keyboard sits under the drawer grid's 8 dp inset.
        saveKeyboard(with(compose.density) { 4.dp.roundToPx() })
        startEditing()
        previewOn()

        compose.onNodeWithTag(EditGridTag).assertIsDisplayed()
        compose.onNodeWithTag(EditKeyboardTag).assertDoesNotExist()
    }

    @Test
    fun theOutlineTakesNoTaps() {
        appsHas(search, widget, allApps.copy(height = 1), app("Clock", 3, 4))
        startEditing()
        previewOn()
        val area = boundsPx(EditKeyboardTag)
        val clock = compose.onNodeWithContentDescription("Move Clock").fetchSemanticsNode().boundsInRoot.center
        assertTrue("Clock is over the keyboard's area", area.contains(clock))

        // A tap on All apps, over the area, selects it.
        val box = item("All apps")
        assertTrue("All apps is over the keyboard's area", area.contains(box.fetchSemanticsNode().boundsInRoot.center))
        box.performClick()
        // The preview draws no handles or captions: the selection shows once it is off.
        previewOn()
        compose.onNodeWithText(size(4, 1)).assertIsDisplayed()
        previewOn()
        // A tap on an empty cell under the area reaches the grid, which clears the selection.
        val grid = boundsPx(EditGridTag)
        val empty = Offset(grid.left + grid.width / 8, grid.top + grid.height * 0.9f)
        assertTrue("the empty cell is in the keyboard's area", area.contains(empty))
        compose.onRoot().performTouchInput { click(empty) }
        previewOn()
        compose.onNodeWithText(size(4, 1)).assertDoesNotExist()
        done()
        assertEquals(listOf(search, widget, allApps.copy(height = 1), app("Clock", 3, 4)), appsItems)
    }

    @Test
    fun theOutlineDrawsBehindTheItems() {
        // A widget from row 2 down to the bottom, its opaque box half over the keyboard's area.
        appsHas(search, widgetAt(7, 0, 2, 2, 3))
        startEditing()
        previewOn()
        val area = boundsPx(EditKeyboardTag)
        val widget = item("Widget (unavailable)").fetchSemanticsNode().boundsInRoot
        val row = boundsPx(EditGridTag).height / 5
        val x = widget.left + widget.width * 0.6f
        val above = Offset(x, widget.top + row / 2)
        val over = Offset(x, widget.bottom - row / 2)
        assertTrue("one point above the area, one in it", above.y < area.top && area.contains(over))

        // The area doesn't tint the widget: both points show its box alone.
        val shot = File("build/outputs/roborazzi/DrawerEditMode_keyboardBehind.png")
        compose.onRoot().captureRoboImage(shot.path)
        val pixels = BitmapFactory.decodeFile(shot.path)
        assertEquals(pixels.getPixel(above.x.toInt(), above.y.toInt()), pixels.getPixel(over.x.toInt(), over.y.toInt()))
    }

    // Searching: the search screen. In this test window a 130 px keyboard puts the outline's top and the dashed line in
    // the fourth row, so rows 0-2 are above both; a 150 px one leaves only rows 0-1 above the line.

    private val appsDrawer get() = settings.drawers.first { it.id == "apps" }

    /** Apps' keyboard layout, in cells. */
    private val keyboardLayout get() = appsDrawer.keyboard?.map { it.cells() }

    private fun keyboardUp() = compose.onNodeWithText("Searching").performClick()

    /** Turns the edit bar's Keyboard preview on. */
    private fun previewOn() = compose.onNodeWithTag(EditKeyboardSwitchTag).performClick()

    /** Gives Apps [items], in units as they are. */
    private fun appsHasUnits(vararg items: GridItem) {
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == "apps") it.copy(items = items.toList()) else it })
    }

    /** Gives Apps [entries], in cells, as its keyboard layout. */
    private fun withKeyboardLayout(vararg entries: GridItem) {
        settings = settings.setKeyboardLayout("apps", entries.map { it.units() })
    }

    private val clock = app("Clock", 0, 1)
    private val maps = app("Maps", 3, 1)
    private val tall = widgetAt(7, 0, 2, 2, 2)
    private val strip = allApps.copy(row = 4, height = 1)

    @Test
    fun theToggleShowsOnlyWithASearchItemAndNoSearchTap() {
        startEditing()
        compose.onNodeWithTag(EditLayoutToggleTag).assertIsDisplayed()
        compose.onNodeWithText("Normal").assertIsDisplayed()
        compose.onNodeWithText("Searching").assertIsDisplayed()
        done()
    }

    @Test
    fun noToggleWithoutASearchItem() {
        appsHas(widget, allApps)
        startEditing()
        compose.onNodeWithTag(EditLayoutToggleTag).assertDoesNotExist()
    }

    @Test
    fun noToggleWhenSearchOpensAnotherDrawer() {
        searchOpensHome()
        startEditing()
        compose.onNodeWithTag(EditLayoutToggleTag).assertDoesNotExist()
    }

    @Test
    fun theToggleStartsOnNormalAndAddsNoKeyboardLayoutUntilPicked() {
        startEditing()
        addButton("Add widget").assertIsDisplayed()
        compose.onNodeWithText("Remove search screen").assertDoesNotExist()
        done()
        assertEquals(null, keyboardLayout)
    }

    @Test
    fun aWidgetInKeyboardUpHasNoResizeHandles() {
        saveKeyboard(130)
        val small = widgetAt(7, 0, 1, 2, 1)
        appsHas(search, small)
        startEditing()
        keyboardUp()
        item("Widget (unavailable)").performClick()

        compose.onNodeWithText(size(2, 1)).assertIsDisplayed()
        widthHandle().assertDoesNotExist()
        heightHandle().assertDoesNotExist()
    }

    @Test
    fun removeKeyboardLayoutSavesNullAndGoesBackToNormal() {
        saveKeyboard(130)
        appsHas(search, clock, maps, tall, strip)
        startEditing()
        keyboardUp()
        compose.onNodeWithText("Remove search screen").performClick()

        compose.onNodeWithText("Remove search screen").assertDoesNotExist()
        addButton("Add widget").assertIsDisplayed()
        done()
        assertEquals(null, keyboardLayout)
        assertEquals(listOf(search, clock, maps, tall, strip), appsItems)
    }

    @Test
    fun doneSavesNormalAndSearchingLayouts() {
        saveKeyboard(130)
        appsHas(search, clock, maps, tall, strip)
        startEditing()
        keyboardUp()
        compose.onNodeWithContentDescription("Remove Maps").performClick()
        compose.onNodeWithText("Normal").performClick()
        drag(handle("Clock"), column, 0.dp)
        done()

        assertEquals(listOf(search, clock.copy(column = 1), maps, tall, strip), appsItems)
        assertEquals(listOf(search, clock, tall, strip), keyboardLayout)
    }

    @Test
    fun normalEditsLeaveTheKeyboardCellsAsTheyWere() {
        saveKeyboard(130)
        appsHas(search, clock, maps, tall, strip)
        withKeyboardLayout(search, clock.copy(column = 2), maps)
        startEditing()
        drag(handle("Clock"), column, 0.dp)
        done()

        assertEquals(listOf(search, clock.copy(column = 1), maps, tall, strip), appsItems)
        assertEquals(listOf(search, clock.copy(column = 2), maps), keyboardLayout)
    }

    @Test
    fun removingAnItemInNormalRemovesItFromTheKeyboardLayoutToo() {
        saveKeyboard(130)
        appsHas(search, clock, maps, tall, strip)
        withKeyboardLayout(search, clock, maps)
        startEditing()
        compose.onNodeWithContentDescription("Remove Clock").performClick()
        done()

        assertEquals(listOf(search, maps), keyboardLayout)
    }

    // The search screen's own items: Search with and Quick results.

    private val box = allApps.copy(row = 1, height = 1)

    /** The unit rows Searching's items may reach down: all of the grid, which is drawn with the keyboard down. */
    private fun keyboardLimit() = 30

    /** Gives Apps Search and the list box, and a search screen of them (in cells) plus [extra] (in units). */
    private fun searchScreenWith(vararg extra: GridItem) {
        appsHas(search, box)
        settings = settings.setKeyboardLayout("apps", listOf(search, box).map { it.units() } + extra)
    }

    private fun searchWithStyle(style: SearchWithStyle) {
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == "apps") it.copy(search = it.search.copy(withStyle = style)) else it })
    }

    /** Opens Searching's Add item: the Widgets screen in place of the grid, with its search field. */
    private fun openAddItem() {
        addButton("Add item").assertIsEnabled().performClick()
        compose.onNodeWithText("Widgets").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
        compose.onNodeWithTag(EditGridTag).assertDoesNotExist()
    }

    /** Edit mode shows its grid with the toggle on Searching. */
    private fun assertInSearching() {
        compose.onNodeWithText("Widgets").assertDoesNotExist()
        compose.onNodeWithTag(EditGridTag).assertIsDisplayed()
        compose.onNode(hasText("Searching") and isSelected()).assertIsDisplayed()
    }

    private val searchWith = GridItem(Section.SearchWith, 0, 12, 24, 3)
    private val quickResults = GridItem(Section.QuickResults, 0, 12, 24, 9)

    @Test
    fun addItemInSearchingAddsSearchWithAndQuickResults() {
        saveKeyboard(50)
        appsHas(search, box)
        startEditing()
        keyboardUp()
        openAddItem()
        // A full screen, not a popup menu.
        compose.onAllNodes(hasAnyAncestor(isPopup())).assertCountEquals(0)
        compose.onNode(hasText("Search with") and hasText("1 row · Full width")).assertIsDisplayed()
        compose.onNode(hasText("Quick results") and hasText("3 rows · Full width")).assertIsDisplayed()
        assertTrue(compose.onNodeWithText("Search with").getBoundsInRoot().top < compose.onNodeWithText("Quick results").getBoundsInRoot().top)
        compose.onNodeWithText("Search with").performClick()

        // Back in Searching, added and selected: full width, one 48 dp line (3 units) tall.
        assertInSearching()
        compose.onNodeWithContentDescription("Move Search with").assertIsDisplayed()
        compose.onNodeWithText("24 × 3").assertIsDisplayed()
        openAddItem()
        compose.onNodeWithText("Search with").assertDoesNotExist()
        compose.onNodeWithText("Quick results").performClick()
        assertInSearching()
        compose.onNodeWithText("24 × 9").assertIsDisplayed()
        // Nothing left to add.
        addButton("Add item").assertIsNotEnabled()
        val limit = keyboardLimit()
        done()

        val layout = appsDrawer.keyboard!!
        assertEquals(listOf(search, box).map { it.units() }, layout.take(2))
        val with = layout.single { it.section == Section.SearchWith }
        val quick = layout.single { it.section == Section.QuickResults }
        assertEquals(24 to 3, with.width to with.height)
        assertEquals(24 to 9, quick.width to quick.height)
        listOf(with, quick).forEach { assertTrue("$it ends above unit row $limit", it.row + it.height <= limit) }
        assertEquals(listOf(search, box), appsItems)
    }

    @Test
    fun addItemInSearchingWithLittleRoomForQuickResultsAddsItAtTheFreeRows() {
        // Search and a box two rows tall take the units above the line but three or so: nine more don't fit, fewer do.
        appsHasUnits(search.units(), box.units().copy(height = 18))
        startEditing()
        keyboardUp()
        val limit = keyboardLimit()
        openAddItem()
        compose.onNodeWithText("Quick results").performClick()

        assertNull(ShadowToast.getTextOfLatestToast())
        assertInSearching()
        handle("Quick results").assertIsDisplayed()
        done()
        val quick = appsDrawer.keyboard!!.single { it.section == Section.QuickResults }
        assertEquals(listOf(24, 24, limit - 24), listOf(quick.row, quick.width, quick.height))
    }

    @Test
    fun addItemInSearchingWithNoRoomEvenForQuickResultsLeastHeightShowsTheToast() {
        // Two rows free above the line are fewer than Quick results' least height, 3 units.
        val tallBox = box.units().copy(height = 22)
        appsHasUnits(search.units(), tallBox)
        startEditing()
        keyboardUp()
        openAddItem()
        compose.onNodeWithText("Quick results").performClick()

        assertEquals("No room on Apps", ShadowToast.getTextOfLatestToast())
        handle("Quick results").assertDoesNotExist()
        done()
        assertEquals(listOf(search.units(), tallBox), appsDrawer.keyboard)
    }

    @Test
    fun theNormalLayoutsAddWidgetListsNeitherSearchOnlyItem() {
        appsHas(search, box)
        startEditing()
        addButton("Add widget").performClick()
        compose.onNodeWithText("Quick results").assertDoesNotExist()
    }

    @Test
    fun searchWithPreviewsAsIconsInTheBarsIconsStyle() {
        saveKeyboard(50)
        searchScreenWith(searchWith)
        startEditing()
        keyboardUp()

        compose.onNodeWithTag(SearchWithBarTag, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(SearchWithListTag, useUnmergedTree = true).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_searchWithIcons.png")
    }

    @Test
    fun searchWithPreviewsAsAListInTheBarsListStyle() {
        saveKeyboard(50)
        searchScreenWith(searchWith.copy(height = 6))
        searchWithStyle(SearchWithStyle.List)
        startEditing()
        keyboardUp()

        compose.onNodeWithTag(SearchWithListTag, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(SearchWithBarTag, useUnmergedTree = true).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_searchWithList.png")
    }

    @Test
    fun quickResultsPreviewsACalculatorLine() {
        saveKeyboard(50)
        searchScreenWith(quickResults)
        startEditing()
        keyboardUp()

        compose.onNodeWithTag(CalculatorLineTag, useUnmergedTree = true).assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_quickResults.png")
    }

    @Test
    fun theXOnSearchWithTakesItOutOfTheSearchScreenOnly() {
        saveKeyboard(50)
        searchScreenWith(searchWith)
        startEditing()
        keyboardUp()
        compose.onNodeWithContentDescription("Remove Search with").performClick()
        compose.onNodeWithContentDescription("Move Search with").assertDoesNotExist()
        done()

        assertEquals(listOf(search, box), keyboardLayout)
        assertEquals(listOf(search, box), appsItems)
    }

    @Test
    fun searchWithResizesBothWaysInSearchingWhileADrawerItemKeepsItsWidth() {
        saveKeyboard(50)
        searchScreenWith(searchWith)
        startEditing()
        keyboardUp()
        item("All apps").performClick()
        widthHandle("All apps").assertDoesNotExist()
        item("Search with").performClick()
        widthHandle("Search with").assertIsDisplayed()

        // Two columns narrower, then far down: its bottom stops at the keyboard rows.
        drag(widthHandle("Search with"), -column * 2, 0.dp)
        drag(heightHandle("Search with"), 0.dp, row * 4)
        val limit = keyboardLimit()
        done()

        val with = appsDrawer.keyboard!!.single { it.section == Section.SearchWith }
        assertEquals(12, with.width)
        assertTrue("$with ends above unit row $limit", with.row + with.height <= limit)
        assertTrue("$with grew", with.height > 3)
        assertEquals(listOf(search, box), appsItems)
    }

    @Test
    fun searchOnlyItemsResizeDownToOneLine() {
        assertEquals(1 to 3, settings.minResizeUnits(Section.SearchWith))
        assertEquals(1 to 3, settings.minResizeUnits(Section.QuickResults))
    }

    // Search-only boxes: an app box the search screen holds and the normal layout doesn't.

    /**
     * Adds the undocked list box "Everything", on no drawer, and a docked box "Docked" (on no drawer either), and
     * gives Apps Search and the list box: its id.
     */
    private fun withSearchBoxes(): String {
        docks("Docked", DockEdge.Top, on = emptyList())
        settings = settings.addAppBox("Everything", AppBoxKind.List(listOf(PERSONAL_ID), false))
        appsHas(search, box)
        return settings.appBoxes.last().id
    }

    @Test
    @OptIn(ExperimentalRoborazziApi::class)
    fun addItemInSearchingPlacesAnUndockedBoxOnTheSearchScreenOnly() {
        saveKeyboard(50)
        val id = withSearchBoxes()
        val everything = Section.AppBox(id)
        // The search screen leaves the list box out, so Add item lists it once, as a drawer item.
        settings = settings.setKeyboardLayout("apps", listOf(search.units()))
        startEditing()
        keyboardUp()
        openAddItem()
        compose.onAllNodesWithText("All apps").assertCountEquals(1)
        compose.onNode(hasText("All apps") and hasText("On the normal layout")).assertIsDisplayed()
        compose.onNode(hasText("Everything") and hasText("List · Full width")).assertIsDisplayed()
        compose.onNodeWithText("Docked").assertDoesNotExist()
        captureScreenRoboImage("build/outputs/roborazzi/DrawerEditMode_addItemBoxes.png")
        compose.onNodeWithText("Everything").performClick()
        assertInSearching()

        // Added and selected, full width and half the keyboard rows tall (at least its least height).
        val limit = keyboardLimit()
        val height = maxOf(settings.appBox(id)!!.minUnits().second, limit / 2).coerceAtMost(limit)
        compose.onNodeWithText("24 × $height").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditMode_searchOnlyBox.png")
        openAddItem()
        compose.onNodeWithText("Everything").assertDoesNotExist()
        Espresso.pressBack()

        // The normal layout doesn't show it.
        compose.onNodeWithText("Normal").performClick()
        handle("Everything").assertDoesNotExist()
        keyboardUp()
        handle("Everything").assertIsDisplayed()
        done()

        val entry = appsDrawer.keyboard!!.single { it.section == everything }
        assertEquals(24 to height, entry.width to entry.height)
        assertTrue("$entry ends above unit row $limit", entry.row + entry.height <= limit)
        assertEquals(listOf(entry), appsDrawer.searchOnlyItems())
        assertFalse(appsDrawer.items.any { it.section == everything })
        assertEquals(listOf(search, box), appsItems)
    }

    @Test
    fun addItemStaysEnabledWhileOnlyABoxIsLeftToAdd() {
        saveKeyboard(50)
        withSearchBoxes()
        searchScreenWith(searchWith, quickResults.copy(row = 15))
        startEditing()
        keyboardUp()

        openAddItem()
        compose.onNodeWithText("Everything").assertIsDisplayed()
        compose.onNodeWithText("Search with").assertDoesNotExist()
        compose.onNodeWithText("Quick results").assertDoesNotExist()
    }

    @Test
    fun aSearchBoxStartsHalfTheKeyboardRowsTallWithinItsLeastHeightAndTheRows() {
        val everything = LauncherSettings().addAppBox("Everything", AppBoxKind.List(listOf(PERSONAL_ID), false)).appBoxes.last()
        val least = everything.minUnits().second

        assertEquals(GridItem(Section.AppBox(everything.id), 0, 0, 24, 20), searchBoxItem(everything, 24, 40))
        assertEquals(least, searchBoxItem(everything, 24, least + 1).height)
        // Taller than all the rows: all of them.
        assertEquals(least - 1, searchBoxItem(everything, 24, least - 1).height)
    }

    @Test
    fun aSearchOnlyBoxResizesBothWaysWhileABoxOnBothLayoutsKeepsItsWidth() {
        saveKeyboard(50)
        val id = withSearchBoxes()
        searchScreenWith(GridItem(Section.AppBox(id), 0, 12, 24, 6))
        startEditing()
        keyboardUp()
        item("All apps").performClick()
        widthHandle("All apps").assertDoesNotExist()
        item("Everything").performClick()
        widthHandle("Everything").assertIsDisplayed()

        // Two columns narrower, then far down: its bottom stops at the keyboard rows.
        drag(widthHandle("Everything"), -column * 2, 0.dp)
        drag(heightHandle("Everything"), 0.dp, row * 4)
        val limit = keyboardLimit()
        done()

        val entry = appsDrawer.keyboard!!.single { it.section == Section.AppBox(id) }
        assertEquals(12, entry.width)
        assertTrue("$entry ends above unit row $limit", entry.row + entry.height <= limit)
        assertTrue("$entry grew", entry.height > 6)
        assertEquals(listOf(search, box), appsItems)
    }

    @Test
    fun theXOnASearchOnlyBoxTakesItOffTheSearchScreenAndKeepsTheBox() {
        saveKeyboard(50)
        val id = withSearchBoxes()
        searchScreenWith(GridItem(Section.AppBox(id), 0, 12, 24, 6))
        startEditing()
        keyboardUp()
        compose.onNodeWithContentDescription("Remove Everything").performClick()
        handle("Everything").assertDoesNotExist()
        done()

        assertEquals(listOf(search, box), keyboardLayout)
        assertEquals(listOf(search, box), appsItems)
        assertEquals("Everything", settings.appBox(id)?.name)
    }

    @Test
    fun addItemInSearchingWithLittleRoomForABoxAddsItAtTheFreeRows() {
        // Search and a box two rows tall leave fewer rows above the line than half of them: the box takes what is free.
        val id = withSearchBoxes()
        appsHasUnits(search.units(), box.units().copy(height = 18))
        startEditing()
        keyboardUp()
        val limit = keyboardLimit()
        openAddItem()
        compose.onNodeWithText("Everything").performClick()

        assertNull(ShadowToast.getTextOfLatestToast())
        handle("Everything").assertIsDisplayed()
        done()
        val added = appsDrawer.keyboard!!.single { it.section == Section.AppBox(id) }
        assertEquals(listOf(24, 24, limit - 24), listOf(added.row, added.width, added.height))
    }

    @Test
    fun addItemInSearchingWithNoRoomEvenForABoxsLeastHeightShowsTheToast() {
        val id = withSearchBoxes()
        val tallBox = box.units().copy(height = 22)
        appsHasUnits(search.units(), tallBox)
        startEditing()
        keyboardUp()
        openAddItem()
        compose.onNodeWithText("Everything").performClick()

        assertEquals("No room on Apps", ShadowToast.getTextOfLatestToast())
        handle("Everything").assertDoesNotExist()
        done()
        assertEquals(listOf(search.units(), tallBox), appsDrawer.keyboard)
        assertTrue(settings.placeableBoxes("apps").any { it.id == id })
    }

    @Test
    fun searchingsAddItemListsNoInstalledWidgetsWhileNormalsAddWidgetDoes() {
        installApp(compose.activity, "com.alpha", "Alpha")
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addInstalledProvidersForProfile(Process.myUserHandle(), widgetInfo("com.alpha", "Alpha clock"))
        saveKeyboard(50)
        appsHas(search, box)
        startEditing()
        addButton("Add widget").performClick()
        compose.onNodeWithText("Alpha clock").assertExists()
        back()

        keyboardUp()
        openAddItem()
        compose.onNodeWithText("Search with").assertIsDisplayed()
        compose.onNodeWithText("Alpha").assertDoesNotExist()
        compose.onNodeWithText("Alpha clock").assertDoesNotExist()
        compose.onNodeWithText("No widgets available").assertDoesNotExist()
    }

    @Test
    fun backFromAddItemReturnsToSearchingWithTheDraftUnchangedAndTheDocksBack() {
        saveKeyboard(50)
        docks("Docked", DockEdge.Bottom)
        appsHas(search, box)
        startEditing()
        keyboardUp()
        dockBox("Docked").assertIsDisplayed()

        // Docked boxes hide under the screen as under Normal's Add widget: the same picking state.
        openAddItem()
        dockBox("Docked").assertDoesNotExist()
        back()
        assertInSearching()
        dockBox("Docked").assertIsDisplayed()

        // The screen's back arrow likewise.
        openAddItem()
        dockBox("Docked").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        assertInSearching()
        dockBox("Docked").assertIsDisplayed()

        handle("Search with").assertDoesNotExist()
        handle("Quick results").assertDoesNotExist()
        assertEquals(0, saves)
        done()
        assertEquals(listOf(search, box), keyboardLayout)
        assertEquals(listOf(search, box), appsItems)
    }

    @Test
    fun addItemsFieldKeepsTheRowsThatMatch() {
        saveKeyboard(50)
        appsHas(search, box)
        startEditing()
        keyboardUp()
        openAddItem()
        typeInPicker("quick")

        compose.onNodeWithText("Quick results").assertIsDisplayed()
        compose.onNodeWithText("Search with").assertDoesNotExist()

        typeInPicker("zzz")
        compose.onNodeWithText("No widgets match “zzz”").assertIsDisplayed()
        compose.onNodeWithText("Quick results").assertDoesNotExist()
    }

    private fun typeInPicker(text: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction() and hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun theLayoutToggleOffersNormalThenSearching() {
        saveKeyboard(130)
        appsHas(search, clock, maps, tall, strip)
        startEditing()

        val segments = compose.onAllNodes(hasAnyAncestor(hasTestTag(EditLayoutToggleTag)) and hasText("", substring = true))
            .fetchSemanticsNodes().sortedBy { it.boundsInRoot.left }
            .map { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") }
        assertEquals(listOf("Normal", "Searching"), segments)
    }

    @Test
    fun pickingASegmentClearsTheSelection() {
        saveKeyboard(130)
        appsHas(search, clock, maps, tall, strip)
        startEditing()
        item("Search").performClick()
        heightHandle("Search").assertIsDisplayed()
        keyboardUp()
        heightHandle("Search").assertDoesNotExist()
        assertInSearching()
    }

    @Test
    fun theSearchingChoiceSurvivesRecreation() {
        saveKeyboard(130)
        appsHas(search, clock, maps, tall, strip)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            LauncherTheme {
                LauncherContent(apps, onLaunch = {}, homePresses = 0, settings = settings, onSettingsChange = { settings = it })
            }
        }
        openDrawer()
        editFromMenu()
        keyboardUp()
        compose.onNodeWithContentDescription("Remove Clock").performClick()
        restoration.emulateSavedInstanceStateRestore()

        compose.onNode(hasText("Searching") and isSelected()).assertIsDisplayed()
        compose.onNodeWithText("Remove search screen").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove Clock").assertDoesNotExist()
        compose.onNodeWithContentDescription("Move Maps").assertIsDisplayed()
        done()
        assertEquals(listOf(search, maps), keyboardLayout?.take(2))
        assertFalse(keyboardLayout.orEmpty().contains(clock))
    }

    @Test
    fun anEditSavedBeforeTappedRestoresItsLayout() {
        val restore = { shown: String -> DrawerEdit.Saver.restore(listOf("apps", settings.toJson(), shown, "false"))!!.searching }

        assertEquals(true, restore("true"))
        assertEquals(false, restore("false"))
        assertEquals(false, restore("Tapped"))
        assertEquals(true, restore("Searching"))
        assertEquals(false, restore("Normal"))
    }

    @Test
    fun anEditRestoredOnTappedShowsTheNormalGrid() {
        saveKeyboard(130)
        // A tapped layout with Search at another cell than the items'.
        appsHas(search, clock, maps, tall, strip)
        withKeyboardLayout(search, clock, maps)
        val root = JSONObject(settings.toJson())
        val appsJson = root.getJSONArray("drawers").let { ds -> (0 until ds.length()).map { ds.getJSONObject(it) } }.first { it.getString("id") == "apps" }
        appsJson.put("tapped", JSONArray().put(JSONObject().put("type", "search").put("col", 0).put("row", 2).put("w", 24).put("h", 4)))
        val edit = DrawerEdit.Saver.restore(listOf("apps", root.toString(), "Tapped", "false"))!!
        compose.setContent { LauncherTheme { DrawerEditMode(edit, apps, onDone = {}, onOpenSettings = {}) } }

        // Search sits at its Normal cell, and Normal is the selected segment.
        val at = item("Search").fetchSemanticsNode().boundsInRoot
        val grid = boundsPx(EditGridTag)
        assertEquals(0f, at.top - grid.top, 1f)
        compose.onNode(hasText("Normal") and isSelected()).assertIsDisplayed()
        compose.onNode(hasText("Searching") and isSelected()).assertDoesNotExist()
    }

    // The layout logic on its own: a grid four columns wide whose rows 0-2 are above the outline.

    private val limit = 3

    @Test
    fun startKeepsTheItemsWhollyAboveTheOutline() {
        val items = listOf(search, clock, tall, strip)

        assertEquals(listOf(search, clock), startKeyboardLayout(items, 4, limit))
        // The widget's bottom is at row 4; one ending at row 3 is wholly above.
        assertEquals(listOf(search, tall.copy(row = 1)), startKeyboardLayout(listOf(search, tall.copy(row = 1)), 4, limit))
    }

    @Test
    fun startMovesSearchToTheFirstFreeCellAboveTheOutline() {
        val low = search.copy(row = 3)
        val items = listOf(low, clock, maps)

        assertEquals(listOf(search.copy(row = 0), clock, maps), startKeyboardLayout(items, 4, limit))
        // Row 0 is taken: the first free cell above the outline is in row 1.
        val top = app("Calendar", 0, 0).copy(width = 4)
        assertEquals(listOf(search.copy(row = 1), top), startKeyboardLayout(listOf(low, top), 4, limit))
    }

    @Test
    fun startPutsSearchOnRowZeroAndPushesOutWhatItCoversWhenNothingIsFree() {
        val low = search.copy(row = 3)
        // Rows 0 to 2 (above the outline) are full: Search goes to row 0, over the first one.
        val full = listOf(app("Calendar", 0, 0).copy(width = 4, height = 3))
        val result = startKeyboardLayout(listOf(low) + full, 4, limit)

        assertEquals(listOf(search.copy(row = 0)), result)
    }

    @Test
    fun startKeepsSearchWhereItIsWhenItIsAboveTheOutline() {
        val between = search.copy(row = 2)

        assertEquals(listOf(between), startKeyboardLayout(listOf(between), 4, limit))
    }

    @Test
    fun startKeepsSearchAndTheAppsAtTheirOwnUnits() {
        // Four 6 × 6 apps across unit rows 0-5 and two more on 6-11; a 7-unit Search (as v6 files migrate) at the bottom.
        val apps = listOf(app("Calendar", 0, 0), app("Camera", 1, 0), app("Clock", 2, 0), app("Maps", 3, 0), app("Messages", 0, 1), app("Settings", 1, 1)).map { it.units() }
        val tallSearch = GridItem(Section.Search, 0, 24, 24, 7)

        // Room above the outline: Search goes to the first free unit row whose 7 rows end within it, at its size.
        assertEquals(apps + tallSearch.copy(row = 12), startKeyboardLayout(apps + tallSearch, 24, 20).sortedBy { it.row })
        // Less than its height above the outline: row 0 at its size, not cut to the line, the apps on the 7 rows it covers
        // left out, those on unit row 6 too.
        assertEquals(listOf(tallSearch.copy(row = 0)), startKeyboardLayout(apps + tallSearch, 24, 6))
    }

    @Test
    fun aPlacementPastTheLimitIsRefused() {
        val items = listOf(search, clock, maps)

        assertEquals(listOf(search, clock.copy(row = 2), maps), keyboardPlaceAt(items, 1, Cell(0, 2), 1, 1, 4, limit))
        assertEquals(null, keyboardPlaceAt(items, 1, Cell(0, 3), 1, 1, 4, limit))
        // Search may reach down to the outline's top, no further.
        assertEquals(search.copy(row = 2), keyboardPlaceAt(items, 0, Cell(0, 2), 4, 1, 4, limit)?.get(0))
        assertEquals(null, keyboardPlaceAt(items, 0, Cell(0, 3), 4, 1, 4, limit))
        assertEquals(null, keyboardPlaceAt(items, 0, Cell(0, 0), 4, 4, 4, limit))
    }

    @Test
    fun aPlacementThatPushesAnItemBelowItsLimitIsRefused() {
        val rows = listOf(search, app("Calendar", 0, 1).copy(width = 4), app("Camera", 0, 2).copy(width = 4))

        // Camera takes Search's row; the only free row left is row 2, whose bottom is below a limit of 2.
        assertEquals(null, keyboardPlaceAt(rows, 2, Cell(0, 0), 4, 1, 4, 2))
        assertEquals(rows.size, keyboardPlaceAt(rows, 2, Cell(0, 0), 4, 1, 4, limit)?.size)
    }

    @Test
    fun addingTakesTheFirstFreeCellWithinTheLimit() {
        val layout = listOf(search, clock)

        assertEquals(layout + maps.copy(column = 1, row = 1), addToKeyboardLayout(layout, maps, 4, limit))
        assertEquals(null, addToKeyboardLayout(layout, allApps.copy(height = 3), 4, limit))
        assertEquals(layout + tall.copy(column = 1, row = 1), addToKeyboardLayout(layout, tall, 4, limit))
        assertEquals(null, addToKeyboardLayout(layout, tall, 4, 2))
    }

    @Test
    fun addingShrinksToTheLeastSizeAndIsNullWhenEvenThatDoesNotFit() {
        val layout = listOf(search, clock)
        // Within 2 rows only row 1 beside Clock is free, 3 × 1: the 2 × 2 widget fits there only at its least size.
        assertEquals(null, addToKeyboardLayout(layout, tall, 4, 2))
        assertEquals(layout + tall.copy(column = 1, row = 1, width = 2, height = 1), addToKeyboardLayout(layout, tall, 4, 2, 1, 1))
        assertEquals(null, addToKeyboardLayout(layout, tall, 4, 2, 2, 2))
        assertEquals(null, addToKeyboardLayout(layout, tall, 4, 2, 1, 2))
    }

    private fun quickResultsPreview(quick: QuickResultsConfig) {
        saveKeyboard(50)
        searchScreenWith(quickResults)
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == "apps") it.copy(search = it.search.copy(quick = quick)) else it })
        startEditing()
        keyboardUp()
    }

    @Test
    fun quickResultsPreviewShowsTheCalculatorLineWhileItIsOn() {
        quickResultsPreview(QuickResultsConfig())
        compose.onAllNodesWithTag(CalculatorLineTag, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun quickResultsPreviewLeavesOutASwitchedOffCalculator() {
        quickResultsPreview(QuickResultsConfig(calculator = false))
        compose.onAllNodesWithTag(CalculatorLineTag, useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithText("Settings: Keyboard", useUnmergedTree = true).assertExists()
    }

    @Test
    fun quickResultsPreviewWithEverythingOffIsOneDimmedLine() {
        quickResultsPreview(QuickResultsConfig(calculator = false, shortcuts = false, settings = false))
        compose.onNodeWithText("Quick results (all off)", useUnmergedTree = true).assertExists()
    }

    @Test
    fun quickResultsPreviewWithOnlyShortcutsOnIsNotTheAllOffLine() {
        quickResultsPreview(QuickResultsConfig(calculator = false, shortcuts = true, settings = false))
        compose.onNodeWithText("Quick results (all off)", useUnmergedTree = true).assertDoesNotExist()
        compose.onAllNodesWithTag(ShortcutLineTag, useUnmergedTree = true).assertCountEquals(1)
    }

    private fun itemMenu() = compose.onNodeWithTag(EditItemMenuTag)

    /** Holds item [label] for its menu and picks [entry] in it. */
    private fun pickFromHold(label: String, entry: String) {
        item(label).performTouchInput { longClick() }
        itemMenu().assertIsDisplayed()
        compose.onNodeWithText(entry).performClick()
    }

    @Test
    fun holdingAnAppBoxOpensItsMenuWhoseAppBoxSettingsSavesAndOpensItsPage() {
        appsHas(search, widget, allApps)
        startEditing()
        compose.onNodeWithContentDescription("Remove Widget (unavailable)").performClick()
        pickFromHold("All apps", "App box settings")

        assertEquals(listOf<String?>(boxPage(ALL_APPS_BOX_ID)), settingsPages)
        // Saved as Done saves, and still editing.
        assertEquals(1, saves)
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), appsSections)
        assertEditing(true)
        itemMenu().assertDoesNotExist()
    }

    @Test
    fun holdingAReconfigurableWidgetOffersItsSettingsAndReopensThem() {
        configurer = FakeConfigurer(setOf(7))
        appsHas(search, widget)
        startEditing()
        pickFromHold("Widget (unavailable)", "Widget settings")

        assertEquals(listOf(7), configurer.started)
        // Edit mode stays open, and the widget stays.
        assertEditing(true)
        assertEquals(listOf(Section.Search, Section.Widget(7)), appsSections)
        itemMenu().assertDoesNotExist()
    }

    @Test
    fun holdingAWidgetThatCantBeReconfiguredHasNoSettingsEntry() {
        configurer = FakeConfigurer(setOf(9))
        appsHas(search, widget)
        startEditing()
        item("Widget (unavailable)").performTouchInput { longClick() }

        itemMenu().assertIsDisplayed()
        compose.onNodeWithText("Remove").assertExists()
        compose.onNodeWithText("Widget settings").assertDoesNotExist()
    }

    @Test
    fun holdingAWidgetOffersAppearanceBetweenWidgetSettingsAndRemoveAndOpensItsPage() {
        configurer = FakeConfigurer(setOf(7))
        appsHas(search, widget)
        startEditing()
        item("Widget (unavailable)").performTouchInput { longClick() }

        val top = { text: String -> compose.onNodeWithText(text).getBoundsInRoot().top }
        assertTrue(top("Widget settings") < top("Appearance"))
        assertTrue(top("Appearance") < top("Remove"))
        compose.onNodeWithText("Appearance").performClick()

        assertEquals(listOf<String?>(widgetPage(7)), settingsPages)
        assertEquals(1, saves)
        assertEditing(true)
    }

    @Test
    fun holdingAnAppBoxHasNoAppearanceEntry() {
        appsHas(search, allApps)
        startEditing()
        item("All apps").performTouchInput { longClick() }

        itemMenu().assertIsDisplayed()
        compose.onNodeWithText("App box settings").assertIsDisplayed()
        compose.onNodeWithText("Appearance").assertDoesNotExist()
    }

    @Test
    fun longPressingAWidgetInTheDrawerMenuOffersAppearanceBeforeRemoveAndCallsItWithTheId() {
        val appearance = mutableListOf<Int>()
        compose.setContent {
            LauncherTheme {
                DrawerMenu("apps", enabled = true, onEditLayout = {}, onSettings = {}, onWidgetAppearance = { appearance += it }) { WidgetSection(7, 200) }
            }
        }
        compose.onNodeWithTag("widget:7").performTouchInput { longClick() }

        compose.onNodeWithTag(WidgetMenuTag).assertIsDisplayed()
        val top = { text: String -> compose.onNodeWithText(text).getBoundsInRoot().top }
        assertTrue(top("Appearance") < top("Remove"))
        compose.onNodeWithText("Appearance").performClick()

        assertEquals(listOf(7), appearance)
        compose.onNodeWithTag(WidgetMenuTag).assertDoesNotExist()
    }

    @Test
    fun searchMenuOpensTheSearchBarPage() {
        appsHas(search, allApps)
        startEditing()
        pickFromHold("Search", "Search bar settings")

        assertEquals(listOf<String?>(searchPage("apps")), settingsPages)
        assertEditing(true)
    }

    @Test
    fun quickResultsMenuInSearchingOpensTheQuickResultsPage() {
        saveKeyboard(50)
        searchScreenWith(quickResults)
        startEditing()
        keyboardUp()
        pickFromHold("Quick results", "Quick results settings")

        assertEquals(listOf<String?>(quickResultsPage("apps")), settingsPages)
        assertInSearching()
    }

    @Test
    fun searchWithMenuInSearchingOpensTheSearchWithPage() {
        saveKeyboard(50)
        searchScreenWith(searchWith)
        startEditing()
        keyboardUp()
        pickFromHold("Search with", "Search with settings")

        assertEquals(listOf<String?>(searchWithPage("apps")), settingsPages)
        assertInSearching()
    }

    private class FakeAppSystem : AppSystem {
        val infos = java.util.concurrent.CopyOnWriteArrayList<AppEntry>()
        override fun menuExtras(app: AppEntry) = AppMenuExtras(emptyList(), false)
        override fun startShortcut(app: AppEntry, shortcut: AppShortcut) = Unit
        override fun openAppInfo(app: AppEntry) { infos += app }
        override fun uninstall(app: AppEntry) = Unit
    }

    @Test
    fun appMenuOpensAppInfo() {
        val system = FakeAppSystem()
        appsHas(search, app("Clock", 0, 1), allApps)
        setLauncher(system = system)
        openDrawer()
        editFromMenu()
        pickFromHold("Clock", "App info")

        compose.waitUntil(5_000) { system.infos.isNotEmpty() }
        assertEquals(listOf(apps.first { it.label == "Clock" }), system.infos.toList())
        assertEditing(true)
    }

    @Test
    fun appMenuHasNoAppInfoWithoutTheSystem() {
        appsHas(search, app("Clock", 0, 1), allApps)
        startEditing()
        item("Clock").performTouchInput { longClick() }

        itemMenu().assertIsDisplayed()
        compose.onNodeWithText("App info").assertDoesNotExist()
        compose.onNodeWithText("Remove").assertIsDisplayed()
    }

    @Test
    fun removeInTheMenuTakesTheItemOutAsItsCrossDoes() {
        startEditing()
        pickFromHold("Widget (unavailable)", "Remove")

        compose.onNodeWithContentDescription("Remove Widget (unavailable)").assertDoesNotExist()
        assertEquals(0, saves)
        done()
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), appsSections)
    }

    @Test
    fun movingOnAfterTheHoldClosesTheMenuAndDragsTheItem() {
        appsHas(search, app("Clock", 0, 1), allApps)
        startEditing()
        item("Clock").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(android.view.ViewConfiguration.getLongPressTimeout() + 100L)
        itemMenu().assertIsDisplayed()
        // Three units right from where the hold was: its corner lands three unit columns over, as a long-press drag does.
        val by = with(compose.density) { (unitWidth * 3).toPx() }
        item("Clock").performTouchInput {
            repeat(12) { moveBy(Offset(by / 12, 0f)) }
            up()
        }

        itemMenu().assertDoesNotExist()
        done()
        assertEquals(listOf(search, app("Clock", 0, 1).units().copy(column = 3), allApps), appsItems)
    }

    @Test
    @OptIn(ExperimentalRoborazziApi::class)
    fun liftingAfterTheHoldLeavesTheMenuOpenAndTheItemInPlace() {
        appsHas(search, app("Clock", 0, 1), allApps)
        startEditing()
        item("Clock").performTouchInput { longClick() }

        itemMenu().assertIsDisplayed()
        assertEquals(Cell(0, 1), cellOf("Clock"))
        captureScreenRoboImage("build/outputs/roborazzi/DrawerEditMode_itemMenu.png")
    }

    @Test
    fun holdingASelectedItemAndLiftingKeepsItSelected() {
        startEditing()
        item("All apps").performClick()
        compose.onNodeWithContentDescription("Height of All apps").assertIsDisplayed()
        item("All apps").performTouchInput { longClick() }

        itemMenu().assertIsDisplayed()
        compose.onNodeWithContentDescription("Height of All apps").assertIsDisplayed()
    }

    @Test
    fun holdingTheDragHandleOpensNoMenuAndDrags() {
        appsHas(search, app("Clock", 0, 1), allApps)
        startEditing()
        handle("Clock").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(android.view.ViewConfiguration.getLongPressTimeout() + 100L)
        itemMenu().assertDoesNotExist()
        moveOn(handle("Clock"), column * 3, 0.dp)
        handle("Clock").performTouchInput { up() }

        itemMenu().assertDoesNotExist()
        assertEquals(Cell(3, 1), cellOf("Clock"))
    }

    @Test
    fun anOutsideChangeRestartsTheEditKeepingTheSelection() {
        startEditing()
        item("All apps").performClick()
        // The Settings app takes the widget off Apps while edit mode is open.
        appsHas(search, allApps)
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Remove Widget (unavailable)").assertDoesNotExist()
        compose.onNodeWithContentDescription("Height of All apps").assertIsDisplayed()
        assertEditing(true)
        done()
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), appsSections)
    }

    @Test
    fun followOutsideKeepsSearchingAndASelectionTheDrawerStillHolds() {
        val edit = DrawerEdit("apps", settings)
        edit.searching = true
        edit.selected = ALL_APPS_ITEM
        val outside = settings.copy(drawers = settings.drawers.map { if (it.id == "apps") it.copy(items = listOf(search, allApps).map { i -> i.units() }) else it })
        edit.followOutside(outside)

        assertEquals(outside, edit.draft)
        assertTrue(edit.searching)
        assertEquals(ALL_APPS_ITEM, edit.selected)
        // A selection the drawer no longer holds is dropped.
        edit.selected = Section.Widget(9)
        edit.followOutside(settings)
        assertEquals(settings, edit.draft)
        assertEquals(null, edit.selected)
    }

    @Test
    fun anEditRestoredWithoutItsBaseKeepsTheDraftOnTheFirstFollowOutside() {
        val unsaved = settings.removeSection("apps", 1)
        // What an older version saved: the drawer, the draft, the layout shown and the picker, no base.
        val edit = DrawerEdit.Saver.restore(listOf("apps", unsaved.toJson(), "false", "false"))!!
        edit.followOutside(settings)
        assertEquals(unsaved, edit.draft)
        // The settings it took are the base now: a later change from outside restarts the draft.
        val outside = settings.removeSection("apps", 0)
        edit.followOutside(outside)
        assertEquals(outside, edit.draft)
    }

    @Test
    fun followOutsideLeavesTheDraftAfterTheEditsOwnSave() {
        val edit = DrawerEdit("apps", settings)
        edit.draft = edit.draft.removeSection("apps", 1)
        val saved = edit.save(settings)
        edit.draft = edit.draft.removeSection("apps", 0)
        val draft = edit.draft
        edit.followOutside(saved)

        assertEquals(draft, edit.draft)
    }

    // Titles and cards on the previews.

    private val titledCard = ItemLook(showTitle = true, style = AppBoxStyle.Card)

    private fun appsSearch(change: (SearchConfig) -> SearchConfig) {
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == "apps") it.copy(search = change(it.search)) else it })
    }

    /** Exactly one title, [title], and one card on screen, or neither tag at all when [title] is null. */
    private fun assertFramed(title: String?) {
        if (title == null) {
            compose.onAllNodesWithTag(ItemTitleTag).assertCountEquals(0)
            compose.onAllNodesWithTag(ItemCardTag).assertCountEquals(0)
        } else {
            compose.onAllNodesWithTag(ItemTitleTag).assertCountEquals(1)
            compose.onNodeWithTag(ItemTitleTag).assert(hasText(title))
            compose.onAllNodesWithTag(ItemCardTag).assertCountEquals(1)
        }
    }

    @Test
    fun theSearchPreviewShowsItsTitleAndCardFromItsBarLook() {
        appsSearch { it.copy(barLook = titledCard) }
        startEditing()
        assertFramed("Search")
    }

    @Test
    fun theWidgetPreviewShowsItsTitleAndCardFromItsLook() {
        settings = settings.setWidgetLook(7, titledCard)
        startEditing()
        assertFramed("Widget")
        compose.onNode(isItem("Widget (unavailable)")).assert(hasAnyDescendant(hasTestTag(ItemCardTag)))
    }

    @Test
    fun theSearchWithPreviewShowsItsTitleAndCardFromItsLook() {
        saveKeyboard(50)
        searchScreenWith(searchWith)
        appsSearch { it.copy(withLook = titledCard) }
        startEditing()
        keyboardUp()
        assertFramed("Search with")
    }

    @Test
    fun theQuickResultsPreviewShowsItsTitleAndCardFromItsLook() {
        saveKeyboard(50)
        searchScreenWith(searchWith, quickResults.copy(row = 15))
        appsSearch { it.copy(quickLook = titledCard) }
        startEditing()
        keyboardUp()
        assertFramed("Quick results")
    }

    @Test
    fun withTheDefaultLooksNoPreviewHasATitleOrCard() {
        saveKeyboard(50)
        searchScreenWith(searchWith, quickResults.copy(row = 15))
        startEditing()
        assertFramed(null)
        keyboardUp()
        assertFramed(null)
    }

    @Test
    fun searchWithATitleStopsAtItsLeastHeightPlusTheTitle() {
        appsSearch { it.copy(barLook = it.barLook.copy(showTitle = true)) }
        startEditing()
        item("Search").performClick()
        drag(heightHandle("Search"), 0.dp, -(row * 2))

        val least = SEARCH_MIN_UNITS + unitsFor(BOX_TITLE_DP)
        compose.onNodeWithText("24 × $least").assertIsDisplayed()
        done()
        assertEquals(least, appsDrawer.items.single { it.section == Section.Search }.height)
    }

    @Test
    fun theLeastHeightGrowsByEachLooksChrome() {
        val search = SearchConfig(
            barLook = ItemLook(showTitle = true),
            withLook = titledCard,
            quickLook = ItemLook(style = AppBoxStyle.Card),
        )
        assertEquals(1 to SEARCH_MIN_UNITS + unitsFor(BOX_TITLE_DP), settings.minResizeUnits(Section.Search, search))
        assertEquals(1 to 3 + unitsFor(BOX_TITLE_DP + BOX_GAP_DP), settings.minResizeUnits(Section.SearchWith, search))
        assertEquals(1 to 3 + unitsFor(BOX_GAP_DP), settings.minResizeUnits(Section.QuickResults, search))
    }

    // Keyboard rules and the keyboard preview.

    private val ruleEntry = "When the keyboard is up: "

    /** The rule dialog's radio buttons, by label, that are on screen. */
    private fun offeredRuleLabels() = listOf("Move up", "Shrink", "Hide", "Stay").filter {
        compose.onAllNodes(hasText(it) and hasAnyAncestor(hasTestTag(KeyboardRuleDialogTag))).fetchSemanticsNodes().isNotEmpty()
    }

    /** Holds [label], opens its keyboard-rule dialog, and picks Shrink with at least 2 rows. */
    private fun shrinkToTwoRows(label: String) {
        item(label).performTouchInput { longClick() }
        compose.onNode(hasText(ruleEntry, substring = true)).performClick()
        compose.onNode(hasText("Shrink") and hasAnyAncestor(hasTestTag(KeyboardRuleDialogTag))).performClick()
        compose.onNodeWithText("At least 1 row").assertIsDisplayed()
        compose.onNodeWithContentDescription("More rows").performClick()
        compose.onNodeWithText("At least 2 rows").assertIsDisplayed()
        compose.onNodeWithText("OK").performClick()
    }

    @Test
    fun aListBoxsKeyboardRuleOnNormalIsSavedWithItsMinRows() {
        appsHas(search, allApps)
        startEditing()
        shrinkToTwoRows("All apps")
        done()

        val saved = appsDrawer.items.single { it.section == ALL_APPS_ITEM }
        assertEquals(KeyboardRule.Shrink to 2, saved.keyboardRule to saved.minRows)
        assertNull(appsDrawer.items.single { it.section == Section.Search }.keyboardRule)
    }

    @Test
    fun aListBoxsKeyboardRuleOnSearchingIsSavedOnTheKeyboardEntryAndLeavesTheItemsAlone() {
        appsHas(search, allApps)
        val before = appsDrawer.items
        startEditing()
        keyboardUp()
        shrinkToTwoRows("All apps")
        done()

        val saved = appsDrawer.keyboard!!.single { it.section == ALL_APPS_ITEM }
        assertEquals(KeyboardRule.Shrink to 2, saved.keyboardRule to saved.minRows)
        assertEquals(before, appsDrawer.items)
    }

    @Test
    fun cancellingTheKeyboardRuleDialogChangesNothing() {
        appsHas(search, allApps)
        val before = appsDrawer.items
        startEditing()
        item("All apps").performTouchInput { longClick() }
        compose.onNode(hasText(ruleEntry + "Stay")).performClick()
        compose.onNode(hasText("Hide") and hasAnyAncestor(hasTestTag(KeyboardRuleDialogTag))).performClick()
        compose.onNodeWithText("Cancel").performClick()
        done()

        assertEquals(before, appsDrawer.items)
    }

    @Test
    fun theRuleDialogOffersWhatTheItemsSectionAllows() {
        appsHas(search, widget)
        startEditing()
        item("Widget (unavailable)").performTouchInput { longClick() }
        compose.onNode(hasText(ruleEntry + "Stay")).performClick()
        assertEquals(listOf("Move up", "Hide", "Stay"), offeredRuleLabels())
        // Stay, its default, is the one checked.
        compose.onNode(hasText("Stay") and hasAnyAncestor(hasTestTag(KeyboardRuleDialogTag))).assertIsSelected()
        compose.onNodeWithText("Cancel").performClick()

        item("Search").performTouchInput { longClick() }
        compose.onNode(hasText(ruleEntry + "Move up")).performClick()
        assertEquals(listOf("Move up", "Stay"), offeredRuleLabels())
    }

    @Test
    fun aNewSearchingLayoutStartsAsTheWholeNormalGrid() {
        saveKeyboard(130)
        appsHas(search, clock, maps, tall, strip)
        startEditing()
        keyboardUp()
        done()

        assertEquals(listOf(search, clock, maps, tall, strip), keyboardLayout)
    }

    @Test
    fun anItemDraggedIntoTheBottomRowsOfSearchingStaysThere() {
        saveKeyboard(130)
        appsHas(search, clock)
        startEditing()
        keyboardUp()
        // Down to the last row: far below where the keyboard outline's top is, and not refused.
        drag(handle("Clock"), 0.dp, row * 3)
        compose.onNodeWithTag(DropRefusedTag).assertDoesNotExist()
        done()

        assertEquals(listOf(search, clock.copy(row = 4)), keyboardLayout)
    }

    @Test
    fun theKeyboardSwitchIsOffAtFirstAndOnNormalAndSearching() {
        startEditing()
        compose.onNodeWithTag(EditKeyboardSwitchTag).assertIsOff()
        compose.onNodeWithTag(EditKeyboardTag).assertDoesNotExist()
        keyboardUp()
        compose.onNodeWithTag(EditKeyboardSwitchTag).assertIsDisplayed()
    }

    @Test
    fun theKeyboardPreviewMovesSearchAtTheBottomAboveTheOutlineAndBackWhenOff() {
        appsHas(search.copy(row = 4))
        startEditing()
        val drawn = compose.onNodeWithTag(EditSearchPillTag).fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag(EditKeyboardTag).assertDoesNotExist()
        previewOn()

        val top = boundsPx(EditKeyboardTag).top
        val moved = compose.onNodeWithTag(EditSearchPillTag).fetchSemanticsNode().boundsInRoot
        assertTrue("the pill at ${drawn.bottom} starts under the outline at $top", drawn.bottom > top)
        assertTrue("the pill at ${moved.bottom} is above the outline at $top", moved.bottom <= top + 0.5f)
        previewOn()
        assertEquals(drawn, compose.onNodeWithTag(EditSearchPillTag).fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag(EditKeyboardTag).assertDoesNotExist()
    }

    @Test
    fun aHideItemFadesOutInThePreview() {
        appsHas(search, clock)
        settings = settings.setKeyboardRule("apps", false, 1, KeyboardRule.Hide, null)
        startEditing()
        item("Clock").assert(SemanticsMatcher.expectValue(EditItemAlpha, 1f))
        previewOn()

        item("Clock").assert(SemanticsMatcher.expectValue(EditItemAlpha, 0f))
        item("Search").assert(SemanticsMatcher.expectValue(EditItemAlpha, 1f))
    }

    @Test
    fun aDragDoesNotMoveAnItemWhileThePreviewIsOn() {
        appsHas(search, clock)
        startEditing()
        previewOn()
        val before = item("Clock").fetchSemanticsNode().boundsInRoot
        drag(handle("Clock"), column, row)

        assertEquals(before, item("Clock").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("Remove Clock").assertDoesNotExist()
        done()
        assertEquals(listOf(search, clock), appsItems)
    }

    @Test
    fun holdingAnItemInThePreviewOpensItsMenuAndANewRuleShowsAtOnce() {
        // Clock at the bottom stays, covered by the keyboard; Move up lifts it above the outline.
        appsHas(search, app("Clock", 0, 4))
        startEditing()
        previewOn()
        val area = boundsPx(EditKeyboardTag)
        assertTrue(item("Clock").fetchSemanticsNode().boundsInRoot.bottom > area.top)
        item("Clock").performTouchInput { longClick() }
        compose.onNode(hasText(ruleEntry + "Stay")).performClick()
        compose.onNode(hasText("Move up") and hasAnyAncestor(hasTestTag(KeyboardRuleDialogTag))).performClick()
        compose.onNodeWithText("OK").performClick()

        assertTrue(item("Clock").fetchSemanticsNode().boundsInRoot.bottom <= area.top + 0.5f)
    }
}
