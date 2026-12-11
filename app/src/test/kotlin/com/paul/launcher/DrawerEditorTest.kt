package com.paul.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp")
class DrawerEditorTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(LauncherSettings())
    private var backs = 0
    private var changes = 0

    private val edits = mutableListOf<String>()
    private val opened = mutableListOf<String>()

    private fun show(
        settings: LauncherSettings = LauncherSettings(),
        id: String = "apps",
        adder: WidgetAdder? = null,
        onEditLayout: ((String) -> Unit)? = null,
        hasWorkProfile: Boolean = false,
        apps: List<AppEntry> = emptyList(),
        hasPrivateSpace: Boolean = false,
        installed: Set<String>? = null,
        fontScale: Float = 1f,
    ) {
        state = settings
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalWidgetAdder provides adder, LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    DrawerEditor(
                        state, id,
                        {
                            state = it
                            changes++
                        },
                        onBack = { backs++ }, onEditLayout = onEditLayout, hasWorkProfile = hasWorkProfile,
                        apps = apps, hasPrivateSpace = hasPrivateSpace, installed = installed, onOpenPage = { opened += it },
                    )
                }
            }
        }
    }

    @Test
    fun sectionTitlesStartOnTheContentEdge() {
        show()
        val left = { n: SemanticsNodeInteraction -> n.getBoundsInRoot().left.value }
        val caption = left(compose.onNodeWithText("Swipe on Apps to go to"))
        val name = left(compose.onNode(hasSetTextAction()))
        for (title in listOf("Gestures", "Background", "App grid")) {
            val x = left(compose.onNodeWithText(title))
            assertTrue("$title at $x, caption at $caption", abs(x - caption) <= 0.5f)
            assertTrue("$title at $x, name at $name", abs(x - name) <= 0.5f)
        }
    }

    /** Records the widgets the editor asks to add; [added] stands for the ones the flow finished. */
    private class FakeAdder : WidgetAdder {
        val started = mutableListOf<Pair<String, AppWidgetProviderInfo>>()
        val sizes = mutableListOf<Pair<Int, Int?>>()
        override val added = mutableStateListOf<AddedWidget>()

        override fun add(drawerId: String, provider: AppWidgetProviderInfo, rows: Int, cols: Int?) {
            started += drawerId to provider
            sizes += rows to cols
        }

        override fun placed(widget: AddedWidget) {
            added.remove(widget)
        }
    }

    private fun widgets() = shadowOf(AppWidgetManager.getInstance(compose.activity))

    private fun withWidgets(vararg ids: Int) =
        LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(items = stacked(DEFAULT_DRAWER.sectionOrder() + ids.map { widget(it, 2) }))))

    /** Widget [id] at the end of Apps. */
    private fun withWidget(id: Int, rows: Int, cols: Int? = null) = LauncherSettings(
        drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(items = stacked(DEFAULT_DRAWER.sectionOrder() + widget(id, rows, cols)))),
    )

    /** Binds [id] to a "Clock" whose height may go from [minResizeDp] to [maxResizeDp] (0: no maximum), if [vertical]. */
    private fun bindClock(id: Int, minResizeDp: Int = 80, maxResizeDp: Int = 0, vertical: Boolean = true, horizontal: Boolean = true) {
        val density = compose.activity.resources.displayMetrics.density
        val info = widgetInfo("com.example", "Clock").apply {
            minResizeHeight = (minResizeDp * density).toInt()
            maxResizeHeight = (maxResizeDp * density).toInt()
            resizeMode = (if (horizontal) AppWidgetProviderInfo.RESIZE_HORIZONTAL else 0) or
                (if (vertical) AppWidgetProviderInfo.RESIZE_VERTICAL else 0)
        }
        widgets().addBoundWidget(id, info)
    }

    private fun widgetItem(id: Int) = apps().items.first { it.section == Section.Widget(id) }

    /** Widget [id]'s columns in Apps, null for the full width: the grid's units across at this test's screen. */
    private fun widgetCols(id: Int) = widgetItem(id).width.takeIf { it < autoGridSize(400, 1600).first }

    private fun widgetRows(id: Int) = widgetItem(id).height

    /** An entry of the dropdown menu that is open; menus are popup windows of their own. */
    private fun menuItem(text: String) = compose.onNode(hasText(text) and hasAnyAncestor(isPopup()))

    private fun home() = state.drawers.first { it.id == HOME_ID }

    private fun withApps(vararg sections: Any) =
        LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(items = stacked(*sections))))

    private fun apps() = state.drawers.first { it.id == "apps" }

    /** Makes every app icon a plain circle of a colour of its own, and waits for the rows to show them. */
    private fun withFakeIcons(block: () -> Unit) {
        AppIconCache.clear()
        val colours = listOf(0xFF3949AB, 0xFFEF6C00, 0xFFE53935, 0xFF8E24AA, 0xFF2E7D32, 0xFF1565C0).map { it.toInt() }
        appIconLoader = { _, packageName, _, _, size, _, _, _, _ ->
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colours[abs(packageName.hashCode()) % colours.size] })
            }
        }
        try {
            block()
        } finally {
            appIconLoader = ::loadAppIcon
            AppIconCache.clear()
        }
    }

    /** Lets the icons loaded on IO come back through the main looper, which Robolectric only runs when idled. */
    private fun settleIcons() {
        repeat(10) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
        }
    }

    @Test
    fun renameUpdatesSettings() {
        show()
        compose.onNodeWithText("Name").performTextClearance()
        compose.onNodeWithText("Name").performTextInput("Stuff")

        assertEquals("Stuff", apps().name)
    }

    @Test
    fun blankNameKeepsOld() {
        show()
        compose.onNodeWithText("Name").performTextClearance()

        assertEquals("Apps", apps().name)
    }

    @Test
    fun pickingDownHomeOnAppsSetsTheGesture() {
        show(LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(gestures = emptyMap()))))
        picker("Swipe down").performClick()
        menuItem("Home").performClick()

        assertEquals(mapOf(Gesture.SwipeDown to HOME_ID), apps().gestures)
        picker("Swipe down").assertTextEquals("Down", "Home")
    }

    /** The picker called [name] in the accessibility tree: "[name], <value>, drop-down". */
    private fun picker(name: String): SemanticsNodeInteraction = compose.onNode(
        SemanticsMatcher("picker $name") { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.any { it.startsWith("$name, ") && it.endsWith(", drop-down") } == true
        },
    )

    @Test
    fun pickersDescribeThemselvesAsDirectionValueAndRole() {
        show()

        compose.onNodeWithContentDescription("Swipe down, Home, drop-down").assertExists()
        compose.onNodeWithContentDescription("Swipe up, Nothing, drop-down").assertExists()
        compose.onNodeWithContentDescription("Pinch in, Nothing, drop-down").assertExists()
        compose.onNodeWithContentDescription("Double-tap, Nothing, drop-down").assertExists()
    }

    @Test
    fun gesturePickerShowsTheCurrentTargetAndNothingForTheRest() {
        show()

        picker("Swipe down").assertTextEquals("Down", "Home")
        picker("Swipe up").assertTextEquals("Up", "Nothing")
        picker("Swipe left").assertTextEquals("Left", "Nothing")
    }

    @Test
    fun gesturePadHasTheCaptionBesideUpAndTheDrawerAsAFullTile() {
        show()
        val caption = compose.onNodeWithText("Swipe on Apps to go to").getBoundsInRoot()
        val up = picker("Swipe up").getBoundsInRoot()
        val left = picker("Swipe left").getBoundsInRoot()
        // The drawer's tile reads as one node; the page title and the name field also say "Apps".
        val tile = compose.onNode(hasText("Apps") and !hasSetTextAction() and SemanticsMatcher("merges") { it.config.isMergingSemanticsOfDescendants })
            .getBoundsInRoot()

        assertTrue(caption.right <= up.left && caption.top >= up.top && caption.bottom <= up.bottom)
        assertTrue(caption.left <= left.left + 1.dp)
        // A tile as big as the pickers beside it, not a small chip.
        assertEquals(left.height, tile.height)
        assertTrue(tile.width >= left.width)
    }

    @Test
    fun aTargetUsedElsewhereIsStillAllowed() {
        // Home's swipe up already opens Apps; Second may swipe up to Apps too.
        show(LauncherSettings().addDrawer("Second", 4, 8), id = "d1")
        picker("Swipe up").performClick()
        menuItem("Apps").performClick()

        assertEquals(mapOf(Gesture.SwipeUp to "apps"), state.drawers.first { it.id == "d1" }.gestures)
        assertEquals(mapOf(Gesture.SwipeUp to "apps"), home().gestures)
    }

    private val clock = AppEntry("Clock", "com.clock", ".Main")
    private val maps = AppEntry("Maps", "com.maps", ".Main")

    @Test
    fun swipePickerMenuListsTheActions() {
        show()
        picker("Swipe down").performClick()
        menuItem("Notifications").assertIsDisplayed()
        menuItem("Quick settings").assertIsDisplayed()
        menuItem("Open an app…").assertIsDisplayed()
    }

    @Test
    fun pickingNotificationsSavesTheActionAndClearsTheTarget() {
        show(LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(gestures = mapOf(Gesture.SwipeDown to HOME_ID)))))
        picker("Swipe down").performClick()
        menuItem("Notifications").performClick()

        assertEquals(mapOf(Gesture.SwipeDown to GestureAction.Notifications), apps().actions)
        assertEquals(emptyMap<Gesture, String>(), apps().gestures)
        picker("Swipe down").assertTextEquals("Down", "Notifications")
    }

    @Test
    fun openAnAppThenTappingAnAppSavesIt() = withFakeIcons {
        show(apps = listOf(clock, maps))
        picker("Swipe down").performClick()
        menuItem("Open an app…").performClick()
        settleIcons()
        compose.onNodeWithText("Open an app").assertIsDisplayed()
        compose.onNodeWithText("Clock").performClick()

        assertEquals(mapOf(Gesture.SwipeDown to GestureAction.OpenApp("com.clock/.Main")), apps().actions)
        picker("Swipe down").assertTextEquals("Down", "Clock")
    }

    @Test
    fun appChooserSearchFiltersTheRows() = withFakeIcons {
        show(apps = listOf(clock, maps))
        picker("Swipe down").performClick()
        menuItem("Open an app…").performClick()
        settleIcons()
        compose.onNodeWithText("Maps").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("clo")

        compose.onNodeWithText("Clock").assertIsDisplayed()
        compose.onAllNodesWithText("Maps").assertCountEquals(0)
    }

    @Test
    fun cancellingTheAppChooserChangesNothing() = withFakeIcons {
        show(apps = listOf(clock))
        picker("Swipe down").performClick()
        menuItem("Open an app…").performClick()
        settleIcons()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(0, changes)
        assertEquals(emptyMap<Gesture, GestureAction>(), apps().actions)
        compose.onAllNodesWithText("Open an app").assertCountEquals(0)
    }

    @Test
    fun anActionOnAnAppThatIsGoneShowsNotInstalled() {
        show(LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(gestures = emptyMap(), actions = mapOf(Gesture.SwipeDown to GestureAction.OpenApp("com.gone/.Main"))))))
        picker("Swipe down").assertTextEquals("Down", "App not installed")
    }

    @Test
    fun doubleTapPickerHasNoDrawersAndSavesAnAction() {
        show()
        picker("Double-tap").assertTextEquals("Double-tap", "Nothing")
        compose.onNodeWithText("Double-tap on an empty spot of Apps").assertExists()
        picker("Double-tap").performClick()
        compose.onAllNodes(hasText("Home") and hasAnyAncestor(isPopup())).assertCountEquals(0)
        menuItem("Notifications").assertIsDisplayed()
        menuItem("Open an app…").assertIsDisplayed()
        menuItem("Quick settings").performClick()

        assertEquals(GestureAction.QuickSettings, apps().doubleTap)
        picker("Double-tap").assertTextEquals("Double-tap", "Quick settings")
    }

    @Test
    fun doubleTapNothingClearsIt() {
        show(LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(doubleTap = GestureAction.QuickSettings))))
        picker("Double-tap").performClick()
        menuItem("Nothing").performClick()

        assertNull(apps().doubleTap)
    }

    @Test
    fun pickingNothingClearsTheGesture() {
        show()
        picker("Swipe down").performClick()
        menuItem("Nothing").performClick()

        assertEquals(emptyMap<Gesture, String>(), apps().gestures)
    }

    @Test
    fun pickingUnderTwoFingersSetsTheTwoFingerGestureAndLeavesTheSwipe() {
        show(LauncherSettings().addDrawer("Second", 4, 8))
        compose.onNodeWithText("Two fingers").performClick()
        compose.onNodeWithText("Swipe with two fingers on Apps to go to").assertIsDisplayed()
        picker("Swipe up with two fingers").performClick()
        menuItem("Second").performClick()

        assertEquals(mapOf(Gesture.SwipeDown to HOME_ID, Gesture.TwoFingerUp to "d1"), apps().gestures)
        picker("Swipe up with two fingers").assertTextEquals("Up", "Second")
    }

    @Test
    fun switchingSegmentsShowsEachSetsValues() {
        show(LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(gestures = mapOf(Gesture.SwipeDown to HOME_ID, Gesture.TwoFingerLeft to HOME_ID)))))
        picker("Swipe down").assertTextEquals("Down", "Home")
        compose.onNodeWithText("Two fingers").performClick()
        picker("Swipe left with two fingers").assertTextEquals("Left", "Home")
        picker("Swipe down with two fingers").assertTextEquals("Down", "Nothing")
        compose.onNodeWithText("One finger").performClick()
        picker("Swipe down").assertTextEquals("Down", "Home")
    }

    @Test
    fun swipeTwiceIsDisabledWhereTheSwipeLeadsSomewhere() {
        show()
        compose.onNodeWithText("Swipe twice").performClick()
        compose.onNodeWithText("Swipe twice on Apps to go to").assertIsDisplayed()

        picker("Swipe down twice").assertIsNotEnabled().assertTextEquals("Down", "Used by swipe down")
        picker("Swipe up twice").assertIsEnabled().assertTextEquals("Up", "Nothing")
    }

    @Test
    fun swipeTwiceBecomesEnabledOnceTheSwipeIsNothing() {
        show()
        compose.onNodeWithText("Swipe twice").performClick()
        picker("Swipe down twice").assertIsNotEnabled()
        compose.onNodeWithText("One finger").performClick()
        picker("Swipe down").performClick()
        menuItem("Nothing").performClick()
        compose.onNodeWithText("Swipe twice").performClick()

        picker("Swipe down twice").assertIsEnabled().assertTextEquals("Down", "Nothing")
    }

    @Test
    fun pinchPickersSetAndClearTheirGestures() {
        show()
        picker("Pinch in").performClick()
        menuItem("Notifications").performClick()
        assertEquals(mapOf(Gesture.PinchIn to GestureAction.Notifications), apps().actions)
        picker("Pinch in").assertTextEquals("Pinch in", "Notifications")

        picker("Pinch out").performClick()
        menuItem("Home").performClick()
        assertEquals(HOME_ID, apps().gestures[Gesture.PinchOut])

        picker("Pinch in").performClick()
        menuItem("Nothing").performClick()
        assertEquals(emptyMap<Gesture, GestureAction>(), apps().actions)
        compose.onNodeWithText("Two fingers together or apart on an empty spot of Apps").assertIsDisplayed()
    }

    @Test
    fun theSegmentShowsADotOnceItsGesturesAreSet() {
        show()
        compose.onAllNodesWithContentDescription("Has gestures set", useUnmergedTree = true).assertCountEquals(1) // One finger: SwipeDown
        compose.onNodeWithText("Two fingers").performClick()
        picker("Swipe up with two fingers").performClick()
        menuItem("Home").performClick()
        compose.onAllNodesWithContentDescription("Has gestures set", useUnmergedTree = true).assertCountEquals(2)
    }

    @Test
    fun theMenuOffersOtherDrawersOnly() {
        show(LauncherSettings().addDrawer("Second", 4, 8))
        picker("Swipe left").performClick()

        menuItem("Nothing").assertIsDisplayed()
        menuItem("Home").assertIsDisplayed()
        menuItem("Second").assertIsDisplayed()
        compose.onAllNodes(hasText("Apps") and hasAnyAncestor(isPopup())).assertCountEquals(0)
    }

    @Test
    fun homePageHasGesturesToo() {
        show(id = HOME_ID)
        picker("Swipe left").performClick()
        menuItem("Apps").performClick()

        assertEquals(mapOf(Gesture.SwipeUp to "apps", Gesture.SwipeLeft to "apps"), home().gestures)
    }

    /** The [label] button of the grid's segmented row tagged [tag]. */
    private fun gridChoice(tag: String, label: String) = compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)))

    @Test
    fun gridControlsChangeOnlyTheOpenDrawersGrid() {
        show()
        compose.onNodeWithText("Large").performClick()
        compose.onNodeWithText("Show labels").performClick()

        assertEquals(DrawerGrid(IconSize.Large, showLabels = false), apps().grid)
        assertEquals(DEFAULT_HOME.grid, home().grid)
    }

    @Test
    fun homePageGridControlsChangeHomesGrid() {
        show(id = HOME_ID)
        compose.onNodeWithText("Small").performClick()
        compose.onNodeWithText("Show labels").performClick()

        assertEquals(DrawerGrid(IconSize.Small, showLabels = !DEFAULT_HOME.grid.showLabels), home().grid)
        assertEquals(DEFAULT_DRAWER.grid, apps().grid)
    }

    @Test
    fun smallerIconsResizeTheDrawersApps() {
        show(withItems(GridItem(Section.Search, 0, 0, 24, 4), GridItem(Section.App("a/A"), 0, 4, 6, 6)))
        compose.onNodeWithText("Small").performClick()
        compose.onNodeWithText("Show labels").performClick()

        // Small apps without labels are 5 by 4 units.
        assertEquals(GridItem(Section.App("a/A"), 0, 4, 5, 4), apps().items[1])
    }

    @Test
    fun iconSizeSegmentsPreviewThemedIconsAtTheirSizes() {
        show()
        val icons = compose.onAllNodes(hasTestTag(ThemedIconTag), useUnmergedTree = true)
        // The selected segment is drawn last, so the nodes aren't in reading order: compare the sizes as a set.
        val widths = IconSize.entries.indices.map { icons[it].getBoundsInRoot().width }.sorted()
        assertEquals(listOf(20.dp, 24.dp, 28.dp), widths)
        assertEquals(widths, IconSize.entries.map { it.previewSize }.sorted())
    }

    @Test
    fun pinnedAppsRowShowsThemedPlaceholderWithoutAnIcon() {
        show(withApps(Section.App("a/A"), ALL_APPS_ITEM))
        compose.onNodeWithText("Pinned apps · 1").performScrollTo()
        compose.onAllNodes(hasTestTag(ThemedIconTag), useUnmergedTree = true).assertCountEquals(IconSize.entries.size + 1)
    }

    @Test
    fun theGridHasNoColumnsOrRowsChoice() {
        show()
        compose.onNodeWithText("App grid").performScrollTo()

        compose.onAllNodesWithText("Columns").assertCountEquals(0)
        compose.onAllNodesWithText("Rows").assertCountEquals(0)
        compose.onNodeWithText("Icon size").assertIsDisplayed()
    }

    @Test
    fun gridSectionSitsBetweenBackgroundAndItems() {
        show()

        val background = compose.onNodeWithText("Background").getBoundsInRoot()
        val grid = compose.onNodeWithText("App grid").getBoundsInRoot()
        val items = compose.onNodeWithText("Items").getBoundsInRoot()
        assertTrue(background.top < grid.top && grid.top < items.top)
    }

    @Test
    fun backgroundTilesPickTheBackground() {
        show()
        compose.onNodeWithText("Wallpaper").performClick()
        assertEquals(DrawerBackground.Wallpaper, apps().background)

        compose.onNodeWithText("Dimmed").performClick()
        assertEquals(DrawerBackground.DimmedWallpaper, apps().background)

        compose.onNodeWithText("Theme").performClick()
        assertEquals(DrawerBackground.Theme, apps().background)
    }

    @Test
    fun colourTileStartsAColourAndSwatchesPickIt() {
        show()
        compose.onNodeWithText("Colour").performClick()
        assertEquals(DrawerBackground.Solid(0xFF303030.toInt()), apps().background)

        compose.onNodeWithContentDescription("Colour #FFFFFF").performClick()
        assertEquals(DrawerBackground.Solid(0xFFFFFFFF.toInt()), apps().background)
        compose.onNodeWithContentDescription("Colour #FFFFFF").assertIsSelected()

        // Picking Colour again keeps the one picked.
        compose.onNodeWithText("Colour").performClick()
        assertEquals(DrawerBackground.Solid(0xFFFFFFFF.toInt()), apps().background)
    }

    @Test
    fun swatchesAreDisabledUnlessColour() {
        show()
        compose.onNodeWithContentDescription("Colour #FFFFFF").assertIsNotEnabled().performClick()
        assertEquals(DrawerBackground.Theme, apps().background)

        compose.onNodeWithText("Wallpaper").performClick()
        compose.onNodeWithContentDescription("Colour #FFFFFF").assertIsNotEnabled()

        compose.onNodeWithText("Colour").performClick()
        compose.onNodeWithContentDescription("Colour #FFFFFF").assertIsEnabled()
        compose.onNodeWithContentDescription("Colour #1E88E5").assertIsEnabled()
    }

    @Test
    fun swatchTargetsAre48dpAndAbutAtTheirOwnSize() {
        show()
        val hexes = listOf("000000", "FFFFFF", "303030", "1E88E5", "43A047", "E53935", "8E24AA", "FB8C00")
        // The layout's own size and position: the clipped bounds would cut the row's bleed past the page margins.
        val d = compose.density.density
        val boxes = hexes.map {
            val node = compose.onNodeWithContentDescription("Colour #$it").performScrollTo().fetchSemanticsNode()
            Triple(node.positionInRoot.x / d, node.size.width / d, node.size.height / d)
        }
        boxes.forEach { (_, w, h) -> assertTrue("$boxes", w >= 48f && h >= 48f) }
        boxes.zipWithNext().forEach { (a, b) -> assertTrue("$boxes", a.first + a.second <= b.first + 0.5f) }
    }

    @Test
    fun backgroundTilesGoTwoByTwoAtLargeFontScale() {
        show(fontScale = 2f)
        compose.onNodeWithText("Theme").performScrollTo()
        // Unclipped positions: the screen is shorter than the page.
        val top = { t: String -> compose.onNodeWithText(t).fetchSemanticsNode().positionInRoot.y }
        assertEquals(top("Theme"), top("Wallpaper"), 0.5f)
        assertEquals(top("Dimmed"), top("Colour"), 0.5f)
        assertTrue(top("Theme") < top("Dimmed"))
    }

    @Test
    fun pickColourSitsAboveTheSwatches() {
        show()
        val label = compose.onNodeWithText("Pick colour").performScrollTo().getBoundsInRoot()
        val swatch = compose.onNodeWithContentDescription("Colour #000000").getBoundsInRoot()
        assertTrue("${label.bottom} <= ${swatch.top}", label.bottom <= swatch.top)
    }

    @Test
    fun sectionTitlesAreHeadings() {
        show()
        listOf("Gestures", "Background", "App grid", "Items").forEach {
            compose.onNode(hasText(it) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
        }
    }

    @Test
    fun padKeepsItsCrossAtNormalFontScale() {
        show()
        val up = picker("Swipe up").getBoundsInRoot()
        val left = picker("Swipe left").getBoundsInRoot()
        val right = picker("Swipe right").getBoundsInRoot()
        assertTrue(left.right < right.left && left.top == right.top && up.width < 400.dp / 2)
    }

    @Test
    fun padStacksEveryPickerOnItsOwnRowAtLargeFontScale() {
        show(fontScale = 2f)
        val names = listOf("Swipe up", "Swipe left", "Swipe right", "Swipe down", "Pinch in", "Pinch out")
        val bounds = names.map { picker(it).performScrollTo().getBoundsInRoot() }
        bounds.forEach { assertEquals(bounds[0].width, it.width) }
        bounds.zipWithNext().forEach { (a, b) -> assertTrue("${a.bottom} <= ${b.top}", a.bottom <= b.top) }
    }

    /** The bounds of the list row holding this text (the first match, so Add item's chips come after it): the text's parent node. */
    private fun rowBounds(text: String, scroll: Boolean = true): DpRect {
        val match = compose.onAllNodesWithText(text, useUnmergedTree = true)[0]
        val b = (if (scroll) match.performScrollTo() else match).fetchSemanticsNode().parent!!.boundsInRoot
        val d = compose.density
        return DpRect((b.left / d.density).dp, (b.top / d.density).dp, (b.right / d.density).dp, (b.bottom / d.density).dp)
    }

    /** Apps with [items] as saved. */
    private fun withItems(vararg items: GridItem) = LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(items = items.toList())))

    @Test
    fun itemRowsHaveNoReorderHandlesNorMoveActions() {
        bindClock(7)
        show(withApps(Section.Search, Section.App("a/A"), widget(7, 2), ALL_APPS_ITEM))

        compose.onNodeWithText("Pinned apps · 1").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove Clock").performScrollTo().assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Reorder ", substring = true)).assertCountEquals(0)
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).assertCountEquals(0)
    }

    @Test
    fun rowsFollowTheCellsAndPinnedAppsAreOneRowWhereTheFirstSits() {
        // Saved out of order: Search on row 0, an app on row 1, All apps from row 2, another app below it.
        show(
            withItems(
                GridItem(ALL_APPS_ITEM, 0, 2, 4, 3), GridItem(Section.App("b/B"), 0, 5, 1, 1),
                GridItem(Section.Search, 0, 0, 4, 1), GridItem(Section.App("a/A"), 2, 1, 1, 1),
            ),
        )
        val search = compose.onNodeWithContentDescription("Remove Search").performScrollTo().getBoundsInRoot().top
        val pinned = compose.onNodeWithText("Pinned apps · 2").performScrollTo().getBoundsInRoot().top
        val allApps = compose.onNodeWithContentDescription("Remove All apps").performScrollTo().getBoundsInRoot().top
        assertTrue("$search < $pinned < $allApps", search < pinned && pinned < allApps)
    }

    /** The unit rows of Apps' grid at this test's screen, as the editor works them out. */
    private fun gridRows() = autoGridSize(400, 1600).second

    @Test
    fun aWidgetAtRowZeroIsListedBeforeSearchAtRowOne() {
        bindClock(7)
        show(withItems(GridItem(Section.Search, 0, 1, 4, 1), GridItem(Section.Widget(7), 0, 0, 4, 1)))

        val widget = compose.onNodeWithContentDescription("Remove Clock").getBoundsInRoot().top
        val search = compose.onNodeWithContentDescription("Remove Search").getBoundsInRoot().top
        assertTrue("$widget < $search", widget < search)
    }

    @Test
    fun anItemThatDoesNotFitIsListedLastWithDoesntFit() {
        val rows = gridRows()
        // All apps fills the grid, so Search, which comes after it, has no cell.
        show(withItems(GridItem(ALL_APPS_ITEM, 0, 0, 24, rows), GridItem(Section.Search, 0, 0, 24, 4)))

        compose.onNodeWithText("Doesn't fit").assertIsDisplayed()
        val allApps = compose.onNodeWithContentDescription("Remove All apps").getBoundsInRoot().top
        val search = compose.onNodeWithContentDescription("Remove Search").getBoundsInRoot().top
        val note = compose.onNodeWithText("Doesn't fit").getBoundsInRoot().top
        assertTrue("$allApps < $search", allApps < search)
        assertTrue("the note is in Search's row", note >= search - 40.dp)
    }

    @Test
    fun removeTakesOutTheItemOfItsRow() {
        show(withItems(GridItem(ALL_APPS_ITEM, 0, 1, 4, 7), GridItem(Section.Search, 0, 0, 4, 1)))
        compose.onNodeWithContentDescription("Remove Search").performClick()

        assertEquals(listOf(GridItem(ALL_APPS_ITEM, 0, 1, 4, 7)), apps().items)
    }

    @Test
    fun appBoxRowOpensItsBoxPageAndSearchRowItsBarsPageShowingTheEngine() {
        val s = LauncherSettings().addAppBox("Games", AppBoxKind.FreeGrid(null, emptyMap()))
        val id = s.appBoxes.last().id
        show(s.copy(drawers = s.drawers.map {
            if (it.id == "apps") it.copy(items = listOf(GridItem(Section.AppBox(id), 0, 1, 4, 2), GridItem(Section.Search, 0, 0, 4, 1))) else it
        }))

        compose.onNodeWithContentDescription("Open Games").performClick()
        assertEquals(listOf(boxPage(id)), opened)
        compose.onNodeWithContentDescription("Open Search").performClick()
        assertEquals(listOf(boxPage(id), searchPage("apps")), opened)
        compose.onNodeWithText("Google").assertIsDisplayed()
        assertEquals(0, changes)
    }

    @Test
    fun widgetRowHasNoClickAction() {
        bindClock(7)
        show(withItems(GridItem(Section.Widget(7), 0, 0, 4, 1)))

        compose.onNodeWithContentDescription("Remove Clock").assertIsDisplayed()
        compose.onNode(hasText("Clock").and(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))).assertDoesNotExist()
    }

    @Test
    fun removeSection() {
        show()
        compose.onNodeWithContentDescription("Remove Search").performClick()

        assertEquals(listOf(ALL_APPS_ITEM), apps().sectionOrder())
    }

    @Test
    fun allAppsChipWithNoFreeFullWidthRowShowsTheToast() {
        // An app every 6 units down the 99 rows, the last one past them: no 48 free rows for All apps' 9 rows of 84 dp.
        val rows = List(17) { GridItem(Section.App("app$it/App"), 0, it * 6, 6, 6) }
        val full = LauncherSettings().let { s ->
            s.copy(drawers = s.drawers.map { if (it.id == "apps") it.copy(items = rows) else it })
        }
        show(full)
        addBox("All apps")

        assertEquals("No room on Apps", ShadowToast.getTextOfLatestToast())
        assertEquals(0, changes)
        assertEquals(rows, apps().items)
    }

    @Test
    fun addItemChipsDisableWhatIsThere() {
        show()
        compose.onNodeWithContentDescription("Add Search").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Add All apps").assertDoesNotExist()
        compose.onNodeWithContentDescription("Add App box…").assertIsEnabled()
        compose.onNodeWithContentDescription("Add Widget…").assertIsEnabled()

        compose.onNodeWithContentDescription("Remove Search").performClick()
        compose.onNodeWithContentDescription("Add Search").assertIsEnabled().performClick()
        // Back in the first free cell: the top rows it left, the full width and 4 units tall.
        assertEquals(GridItem(Section.Search, 0, 0, 24, 4), apps().items.last())
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), apps().sectionOrder())
        compose.onNodeWithContentDescription("Add Search").assertIsNotEnabled()
    }

    @Test
    fun shortcutIsItsOwnRowWithItsRemoveButton() {
        val docs = Section.Shortcut("com.example.docs", "doc-1", "Docs")
        show(withApps(Section.Search, Section.App("a/A"), docs, Section.App("b/B")))

        compose.onNodeWithText("Docs").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Shortcut").assertIsDisplayed()
        // Not one of the pinned apps.
        compose.onNodeWithText("Pinned apps · 2").assertIsDisplayed()
        // The row merges its two texts into one node, so look at the texts themselves.
        val docsRow = compose.onNodeWithText("Docs", useUnmergedTree = true).getBoundsInRoot()
        val subtitle = compose.onNodeWithText("Shortcut", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("subtitle under the label", subtitle.top >= docsRow.bottom)
        compose.onNodeWithContentDescription("Remove Docs").performClick()

        assertEquals(listOf(Section.Search, Section.App("a/A"), Section.App("b/B")), apps().sectionOrder())
        compose.onNodeWithText("Docs").assertDoesNotExist()
    }

    @Test
    fun pinnedRowShowsCountIconsAndHintButNoNamesLine() {
        show(withApps(Section.Search, *(1..6).map { Section.App("p$it/A") }.toTypedArray()))

        compose.onNodeWithText("Pinned apps · 6").assertIsDisplayed()
        compose.onNodeWithText("+2").assertIsDisplayed()
        compose.onNodeWithText("Pin more with “Add to…” in an app’s menu").assertIsDisplayed()
        // Apps that aren't installed used to show their package in a line of names.
        compose.onNodeWithText("p1, p2", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Remove Pinned apps · 6").assertDoesNotExist()
    }

    @Test
    fun pinnedWorkAppAsksForItsOwnProfileAndClass() {
        val asked = java.util.Collections.synchronizedList(mutableListOf<Triple<String, String, Long?>>())
        AppIconCache.clear()
        appIconLoader = { _, packageName, className, profile, size, _, _, _, _ ->
            asked += Triple(packageName, className, profile)
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        }
        try {
            show(withApps(Section.Search, Section.App("slack/slack.Main@10"), Section.App("a/a.Main")))
            settleIcons()
        } finally {
            appIconLoader = ::loadAppIcon
            AppIconCache.clear()
        }
        assertTrue("$asked", Triple("slack", "slack.Main", 10L) in asked)
        assertTrue("$asked", Triple("a", "a.Main", null) in asked)
    }

    @Test
    fun addItemSitsOnTheLineOfItsChips() {
        show()
        val label = compose.onNodeWithText("Add item").getBoundsInRoot()
        val chip = compose.onNodeWithContentDescription("Add Search").getBoundsInRoot()

        assertTrue(label.right <= chip.left)
        assertTrue(label.top < chip.bottom && chip.top < label.bottom)
    }

    @Test
    fun addWidgetChipOpensThePickerAndBackReturns() {
        show()
        compose.onNodeWithContentDescription("Add Widget…").performScrollTo().assertIsEnabled().performClick()

        compose.onNodeWithText("Widgets").assertIsDisplayed()
        compose.onNodeWithText("No widgets available").assertIsDisplayed()
        compose.onNodeWithText("Add item").assertDoesNotExist()

        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Add item").performScrollTo().assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test
    fun widgetChipPickerPlacesABoxThroughOnSettingsChange() {
        val s = LauncherSettings().addAppBox("Games", AppBoxKind.FreeGrid(null, emptyMap()))
        show(s)
        compose.onNodeWithContentDescription("Add Widget…").performScrollTo().performClick()
        compose.onNodeWithText("Games").performClick()

        assertEquals(1, changes)
        assertTrue(apps().items.any { it.section == Section.AppBox(s.appBoxes.last().id) })
        compose.onNodeWithText("Add item").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun systemBackFromPickerReturnsToEditor() {
        show()
        compose.onNodeWithContentDescription("Add Widget…").performScrollTo().performClick()
        compose.onNodeWithText("No widgets available").assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithText("Add item").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun pickedWidgetGoesToTheFlowAndEditorReturns() {
        val clock = widgetInfo("com.example", "Clock")
        widgets().addInstalledProvidersForProfile(Process.myUserHandle(), clock)
        val adder = FakeAdder()
        show(adder = adder)
        compose.onNodeWithContentDescription("Add Widget…").performScrollTo().performClick()
        compose.onNodeWithText("Clock").performClick()

        assertEquals(listOf("apps" to clock), adder.started)
        // 110 dp tall takes 7 units of 16 dp; 250 dp wide, 16 of the 24.
        assertEquals(listOf(7 to 16), adder.sizes)
        compose.onNodeWithText("Add item").performScrollTo().assertIsDisplayed()
        assertEquals(DEFAULT_DRAWER.sectionOrder(), apps().sectionOrder())
    }

    @Test
    fun pickedWidgetIsSizedInUnitsWhateverTheDrawersIcons() {
        val clock = widgetInfo("com.example", "Clock", minWidth = 250, minHeight = 180)
        widgets().addInstalledProvidersForProfile(Process.myUserHandle(), clock)
        val adder = FakeAdder()
        val settings = LauncherSettings()
            .setGrid("apps", DrawerGrid(IconSize.Large))
            .setGrid(HOME_ID, DrawerGrid(IconSize.Small, showLabels = false))
        show(settings, adder = adder)
        compose.onNodeWithContentDescription("Add Widget…").performScrollTo().performClick()
        compose.onNodeWithText("Clock").performClick()

        // 180 dp over 16 dp units takes 12; 250 dp takes 16 of the 24 across.
        assertEquals(listOf(12 to 16), adder.sizes)
    }

    @Test
    fun widgetRowShowsProviderLabelOrUnavailable() {
        widgets().addBoundWidget(7, widgetInfo("com.example", "Clock"))
        show(withWidgets(7, 9))

        compose.onNodeWithText("Clock").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove Clock").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Widget (unavailable)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theGridIsResolvedInReadingOrderNotSavedOrder() {
        bindClock(7)
        val rows = gridRows()
        // The widget is saved first but sits on row 1, below All apps on row 0; the drawer draws All apps first and has no cell left for the widget.
        show(withItems(GridItem(Section.Widget(7), 0, 1, 24, 1), GridItem(ALL_APPS_ITEM, 0, 0, 24, rows)))

        compose.onNodeWithText("Doesn't fit").assertIsDisplayed()
        val allApps = compose.onNodeWithContentDescription("Remove All apps").getBoundsInRoot().top
        val widget = compose.onNodeWithContentDescription("Remove Clock").getBoundsInRoot().top
        assertTrue("$allApps < $widget", allApps < widget)
    }

    @Test
    fun itemRowsHaveNoSizeControls() {
        bindClock(7)
        show(
            withItems(
                GridItem(Section.Search, 0, 0, 4, 1), GridItem(Section.Widget(7), 0, 1, 4, 2),
                GridItem(ALL_APPS_ITEM, 0, 3, 4, 3), GridItem(Section.App("a/A"), 0, 6, 1, 1),
            ),
        )

        compose.onAllNodes(hasText("Full width", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText(" rows ·", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("Fixed size")).assertCountEquals(0)
        listOf("More rows", "Fewer rows", "More columns", "Fewer columns").forEach { prefix ->
            compose.onAllNodes(SemanticsMatcher("description starts with $prefix") {
                (if (SemanticsProperties.ContentDescription in it.config) it.config[SemanticsProperties.ContentDescription] else null)?.any { d -> d.startsWith(prefix) } == true
            }).assertCountEquals(0)
        }
        compose.onNodeWithText("Icon size").assertIsDisplayed()
    }

    @Test
    fun itemRowsAreOneGroupTwoDpApart() {
        bindClock(7)
        show(
            withItems(
                GridItem(Section.Search, 0, 0, 4, 1), GridItem(Section.Widget(7), 0, 1, 4, 1),
                GridItem(ALL_APPS_ITEM, 0, 2, 4, 3), GridItem(Section.App("a/A"), 0, 5, 1, 1),
            ),
            onEditLayout = {},
        )

        // One scroll position for all the rows.
        compose.onAllNodesWithText("Pinned apps · 1")[0].performScrollTo()
        val rows = listOf("Edit layout", "Search", "Clock", "All apps", "Pinned apps · 1").map { rowBounds(it, scroll = false) }
        rows.zipWithNext().forEach { (a, b) ->
            assertEquals("2 dp apart", 2f, (b.top - a.bottom).value, 0.5f)
            assertEquals(a.left.value, b.left.value, 0.5f)
            assertEquals(a.right.value, b.right.value, 0.5f)
        }
    }

    @Test
    fun plainItemRowsAre56dpTall() {
        bindClock(7)
        show(withItems(GridItem(Section.Search, 0, 0, 4, 1), GridItem(Section.Widget(7), 0, 1, 4, 1)))

        assertEquals("Clock row height", 56f, rowBounds("Clock").height.value, 1f)
        // The Search row names the engine under its label.
        assertEquals("Search row height", 72f, rowBounds("Search").height.value, 1f)
    }

    @Test
    fun editLayoutButtonIsHiddenWithoutACallback() {
        show()

        compose.onNodeWithText("Edit layout").assertDoesNotExist()
    }

    @Test
    fun editLayoutRowOpensEditMode() {
        show(onEditLayout = { edits += it })
        compose.onNodeWithText("Edit layout").performScrollTo().performClick()

        assertEquals(listOf("apps"), edits)
    }

    @Test
    fun homePageHasNoDeleteAndItsOwnEditButton() {
        show(id = HOME_ID, onEditLayout = { edits += it })

        compose.onNodeWithText("Delete drawer").assertDoesNotExist()
        compose.onNodeWithText("Home is always the home screen and can't be deleted.").assertIsDisplayed()
        compose.onNodeWithText("Edit layout").performScrollTo().performClick()
        assertEquals(listOf(HOME_ID), edits)
    }

    @Test
    fun deleteDrawerAfterConfirm() {
        show()
        compose.onNodeWithText("Delete drawer").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(2, state.drawers.size)

        compose.onNodeWithText("Delete drawer").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(listOf(HOME_ID), state.drawers.map { it.id })
        // Home's swipe to it went with it.
        assertEquals(emptyMap<Gesture, String>(), state.drawers.single().gestures)
    }

    @Test
    fun deletingFromTheSettingsReturnsToTheDrawersPage() {
        state = LauncherSettings()
        compose.setContent {
            LauncherTheme { SettingsScreen(state, { state = it }, onBack = { backs++ }) }
        }
        compose.onNodeWithText("Drawers").performClick()
        compose.onNodeWithContentDescription("Open Apps").performClick()
        compose.onNodeWithText("Delete drawer").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()

        assertEquals(listOf(HOME_ID), state.drawers.map { it.id })
        compose.onNodeWithContentDescription("Add drawer").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open Apps").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open Home").assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test
    fun editorClosesWhenDrawerGone() {
        show()
        compose.runOnUiThread { state = state.removeDrawer("apps") }
        compose.waitForIdle()

        assertEquals(1, backs)
    }

    /** Search one row and All apps five rows, each the full width, as a drawer has them. */
    private fun GridItem.realisticSize() = when (section) {
        Section.Search -> copy(width = FULL, height = 1)
        ALL_APPS_ITEM -> copy(width = FULL, height = 5)
        else -> this
    }

    @Test
    fun editorScreenshot() = withFakeIcons {
        bindClock(7)
        val pinned = listOf("com.calendar/A", "com.mail/A", "com.maps/A", "com.notes/A").map { Section.App(it) }
        show(
            withWidgets(7, 9).addGroup("Games").setBoxGroups(ALL_APPS_BOX_ID, listOf("personal", "g1")).setBoxTabs(ALL_APPS_BOX_ID, true).addDrawer("Second", 4, 8).setBackground("apps", DrawerBackground.Solid(0xFF1E88E5.toInt()))
                .let { it.copy(drawers = it.drawers.map { d -> if (d.id == "apps") d.copy(items = stacked(d.items.inReadingOrder().map { it.realisticSize() }, pinned)) else d }) },
            onEditLayout = {},
            hasWorkProfile = true,
        )
        settleIcons()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditor.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w400dp-h1600dp-night")
    fun editorDarkScreenshot() {
        show(LauncherSettings().setBackground("apps", DrawerBackground.Solid(0xFF1E88E5.toInt())))

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditor_dark.png")
    }

    @Test
    fun editorFontScale200Screenshot() {
        show(fontScale = 2f)

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditor_fontscale200.png")
    }

    @Test
    fun homeEditorScreenshot() = withFakeIcons {
        bindClock(7, maxResizeDp = 0)
        val pinned = listOf("com.phone", "com.messages", "com.camera", "com.mail", "com.maps", "com.notes").map { Section.App("$it/A") }
        val settings = LauncherSettings()
            .setBackground(HOME_ID, DrawerBackground.Wallpaper)
            .let { it.copy(drawers = it.drawers.map { d -> if (d.id == HOME_ID) d.copy(items = stacked(listOf(widget(7, 2, 4)) + pinned)) else d }) }
        show(settings, id = HOME_ID, onEditLayout = {})
        settleIcons()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditor_home.png")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun gestureMenuScreenshot() {
        show(LauncherSettings().addDrawer("Second", 4, 8))
        picker("Swipe up").performClick()
        menuItem("Second").assertIsDisplayed()

        // The menu is a popup window of its own, so capture the whole screen.
        captureScreenRoboImage("build/outputs/roborazzi/DrawerEditor_gestureMenu.png")
    }

    @Test
    fun shortcutRowScreenshot() = withFakeIcons {
        show(withApps(Section.Search, Section.App("com.maps/A"), Section.Shortcut("com.example.docs", "doc-1", "Docs"), ALL_APPS_ITEM))
        settleIcons()
        compose.onNodeWithText("Shortcut").performScrollTo()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerEditor_shortcut.png")
    }

    @Test
    fun theDrawerPageHasNoShowsChipsNorTabsSwitch() {
        show(LauncherSettings().addGroup("Games").setBoxTabs(ALL_APPS_BOX_ID, true), hasWorkProfile = true, hasPrivateSpace = true)
        compose.onNodeWithContentDescription("Remove All apps").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Shows").assertDoesNotExist()
        compose.onNodeWithText("Tabs").assertDoesNotExist()
        listOf("Personal", "Work", "Private space", "Games").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun theBoxRowShowsTheBoxName() {
        show(LauncherSettings().renameAppBox(ALL_APPS_BOX_ID, "Everything"))
        compose.onNodeWithContentDescription("Remove Everything").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Add Everything").assertDoesNotExist()
        compose.onNodeWithContentDescription("Remove All apps").assertDoesNotExist()
    }

    @Test
    fun allAppsChipPlacesTheBuiltInBoxOverTheFreeRows() {
        show(withItems(GridItem(Section.Search, 0, 0, 24, 4)))
        compose.onNodeWithContentDescription("Remove All apps").assertDoesNotExist()
        addBox("All apps")

        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 4), GridItem(ALL_APPS_ITEM, 0, 4, 24, gridRows() - 4)), apps().items)
        compose.onNodeWithContentDescription("Remove All apps").assertIsDisplayed()
    }

    /** Opens the App box… dialog and picks the box called [name]. */
    private fun addBox(name: String) {
        compose.onNodeWithContentDescription("Add App box…").performScrollTo().performClick()
        compose.onNode(hasText(name) and hasAnyAncestor(isDialog())).performClick()
    }

    @Test
    fun appBoxChipListsOnlyUndockedBoxesNotOnThisDrawer() {
        val s = LauncherSettings()
            .addAppBox("Games", AppBoxKind.FreeGrid(null, emptyMap()))
            .addAppBox("Bar", AppBoxKind.List(listOf(PERSONAL_ID), false))
            .let { it.setDock(it.appBoxes.last().id, DockEdge.Bottom) }
            .addAppBox("Work grid", AppBoxKind.FreeGrid(null, emptyMap()))
        // All apps is on the drawer, Bar is docked: Games and Work grid are left.
        show(s)
        compose.onNodeWithContentDescription("Add App box…").performScrollTo().performClick()

        compose.onNode(hasText("Games") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNode(hasText("Work grid") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onAllNodes(hasText("Free grid") and hasAnyAncestor(isDialog())).assertCountEquals(2)
        compose.onNode(hasText("All apps") and hasAnyAncestor(isDialog())).assertDoesNotExist()
        compose.onNode(hasText("Bar") and hasAnyAncestor(isDialog())).assertDoesNotExist()
    }

    @Test
    fun pickingABoxPlacesItOnTheDrawer() {
        val s = LauncherSettings().addAppBox("Games", AppBoxKind.FreeGrid(null, emptyMap()))
        val id = s.appBoxes.last().id
        show(s)
        addBox("Games")

        assertTrue(apps().items.any { it.section == Section.AppBox(id) })
        assertEquals(1, changes)
        compose.onNodeWithContentDescription("Remove Games").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun pickerSettingsButtonOpensTheBoxPageWithoutPlacingIt() {
        val s = LauncherSettings().addAppBox("Games", AppBoxKind.FreeGrid(null, emptyMap()))
        val id = s.appBoxes.last().id
        show(s)
        val items = apps().items
        compose.onNodeWithContentDescription("Add App box…").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Settings of Games").performClick()

        assertEquals(listOf(boxPage(id)), opened)
        assertEquals(items, apps().items)
        assertEquals(0, changes)
        compose.onNodeWithText("Add an app box").assertDoesNotExist()
    }

    @Test
    fun pickerNewAppBoxCreatesPlacesAndOpensIt() {
        show()
        compose.onNodeWithContentDescription("Add App box…").performScrollTo().performClick()
        compose.onNode(hasText("New app box") and hasAnyAncestor(isDialog())).performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Fresh")
        compose.onNodeWithText("Create").performClick()
        compose.waitForIdle()

        val box = state.appBoxes.single { it.name == "Fresh" }
        assertTrue(box.kind is AppBoxKind.List)
        assertTrue(apps().items.any { it.section == Section.AppBox(box.id) })
        assertEquals(listOf(boxPage(box.id)), opened)
        compose.onNodeWithText("Add an app box").assertDoesNotExist()
    }

    @Test
    fun pickerNewAppBoxFolderPlacesItWithItsOwnGroup() {
        show()
        compose.onNodeWithContentDescription("Add App box…").performScrollTo().performClick()
        compose.onNode(hasText("New app box") and hasAnyAncestor(isDialog())).performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Music")
        compose.onNode(hasText("Folder") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("Create").performClick()
        compose.waitForIdle()

        val box = state.appBoxes.single { it.name == "Music" }
        val group = state.groups.single { it.name == "Music" }
        assertEquals(AppBoxKind.Folder(group.id, FolderIcon.Grid, ownsGroup = true), box.kind)
        val placed = apps().items.single { it.section == Section.AppBox(box.id) }
        assertEquals(appUnits(apps().grid), placed.width to placed.height)
        assertEquals(listOf(boxPage(box.id)), opened)
    }

    @Test
    fun pickerLabelsAFolderFolder() {
        show(LauncherSettings().addFolder("Music", null))
        compose.onNodeWithContentDescription("Add App box…").performScrollTo().performClick()
        compose.onNode(hasText("Folder") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNodeWithText("Free grid").assertDoesNotExist()
    }

    @Test
    fun pickerWithNoBoxLeftShowsTheShortLineAndNewAppBox() {
        show()
        compose.onNodeWithContentDescription("Add App box…").performScrollTo().performClick()

        compose.onNodeWithText("Every app box is on this drawer or docked.").assertIsDisplayed()
        compose.onNode(hasText("New app box") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNodeWithText("Settings > App boxes", substring = true).assertDoesNotExist()
    }

    @Test
    fun homeIsAlwaysReachable() {
        assertTrue(isReachable(LauncherSettings().setGesture(HOME_ID, Gesture.SwipeUp, null).setGesture("apps", Gesture.SwipeDown, null), HOME_ID))
    }

    @Test
    fun drawerTargetedByAnotherDrawersGestureIsReachable() {
        val settings = LauncherSettings().addDrawer("Notes", 4, 8).setGesture("apps", Gesture.SwipeLeft, "d1")

        assertTrue(isReachable(settings, "d1"))
    }

    @Test
    fun drawerTargetedOnlyByItselfByAnActionOrByNothingIsNotReachable() {
        val settings = LauncherSettings().addDrawer("Notes", 4, 8).addDrawer("Todo", 4, 8)
            .setGesture("d1", Gesture.SwipeLeft, "d1")
            .setGestureAction("apps", Gesture.SwipeRight, GestureAction.Notifications)
            .setDoubleTap(HOME_ID, GestureAction.Notifications)

        assertTrue(!isReachable(settings, "d1"))
        assertTrue(!isReachable(settings, "d2"))
    }

    private fun searchTapSettings() = LauncherSettings(
        drawers = listOf(
            DEFAULT_HOME,
            DEFAULT_DRAWER,
            DrawerConfig("d2", "Plain", emptyMap(), DrawerBackground.Theme, emptyList()),
            DrawerConfig("d3", "Other", emptyMap(), DrawerBackground.Theme, listOf(GridItem(Section.Search, 0, 0, 4, 1))),
        ),
    )

    @Test
    fun searchTapRowShowsOnlyOnADrawerWithSearch() {
        show(searchTapSettings(), id = "d2")
        compose.onAllNodes(SemanticsMatcher("search tap") { it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d.startsWith("Search tap, ") } == true }).assertCountEquals(0)
    }

    @Test
    fun searchTapListsStayHereAndOtherDrawersWithSearch() {
        show(searchTapSettings())
        picker("Search tap").assertTextEquals("Search tap", "Stay here")
        picker("Search tap").performClick()
        menuItem("Stay here").assertIsDisplayed()
        menuItem("Open Other").assertIsDisplayed()
        compose.onAllNodes(hasText("Open Plain") and hasAnyAncestor(isPopup())).assertCountEquals(0)
        compose.onAllNodes(hasText("Open Apps") and hasAnyAncestor(isPopup())).assertCountEquals(0)
    }

    @Test
    fun pickingASearchTapSavesIt() {
        show(searchTapSettings())
        picker("Search tap").performClick()
        menuItem("Open Other").performClick()
        assertEquals("d3", apps().searchTap)
        picker("Search tap").assertTextEquals("Search tap", "Open Other")
        picker("Search tap").performClick()
        menuItem("Stay here").performClick()
        assertNull(apps().searchTap)
    }
}
