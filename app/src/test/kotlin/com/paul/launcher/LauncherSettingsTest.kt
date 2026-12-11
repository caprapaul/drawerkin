package com.paul.launcher

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** These settings with [grid] on every drawer, as one global grid used to be. */
internal fun LauncherSettings.withGrid(grid: DrawerGrid): LauncherSettings = copy(drawers = drawers.map { it.copy(grid = grid) })

/** A search target as settings save it. */
internal fun SearchTarget.json(): JSONObject =
    JSONObject().put("id", id).put("name", name).put("url", url).put("keyword", keyword).put("enabled", enabled)

/** [settings] saved as version 5 did: no search on the drawers, and whatever [top] puts at the top (the search keys). */
internal fun v5SettingsJson(settings: LauncherSettings, top: JSONObject.() -> Unit = {}): String {
    val root = JSONObject(settings.toJson()).put("v", 5)
    val drawers = root.getJSONArray("drawers")
    for (i in 0 until drawers.length()) drawers.getJSONObject(i).remove("search")
    return root.apply(top).toString()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LauncherSettingsTest {
    private val base = LauncherSettings()

    /** [base] with All apps off the Apps drawer, so there is room on it. */
    private val roomy = base.removeSection("apps", 1)

    private fun two() = base.addDrawer("Two", 24, 52).removeSection("d1", 1)

    private fun LauncherSettings.drawer(id: String) = drawers.first { it.id == id }

    /** Drawer [id]'s sections in reading order of their cells. */
    private fun LauncherSettings.sections(id: String) = drawer(id).items.inReadingOrder().map { it.section }

    /** Widget [appWidgetId]'s size in drawer [drawerId], as (width, height). */
    private fun LauncherSettings.widgetSize(drawerId: String, appWidgetId: Int) =
        drawer(drawerId).items.first { it.section == Section.Widget(appWidgetId) }.let { it.width to it.height }

    /** App [key] at ([column], [row]), as big as an app of the default grid: 6 by 6 units. */
    private fun app(key: String, column: Int, row: Int) = GridItem(Section.App(key), column, row, 6, 6)

    /** A 400 × 400 dp screen: 24 by 24 units inside the inset, four default apps each way. */
    private val square = ScreenDp(400, 400)

    /** [base] with the built-in box one row of apps (6 units) tall, so it fits where a row of apps does. */
    private val four = base.setBoxRows(ALL_APPS_BOX_ID, 1)

    @Test
    fun defaultsHaveHomeFirstThenApps() {
        assertEquals(listOf(HOME_ID, "apps"), base.drawers.map { it.id })
        val home = base.drawers[0]
        assertEquals("Home", home.name)
        assertEquals(mapOf(Gesture.SwipeUp to "apps"), home.gestures)
        assertEquals(DrawerBackground.Theme, home.background)
        assertEquals(emptyList<GridItem>(), home.items)
        val apps = base.drawers[1]
        assertEquals(mapOf(Gesture.SwipeDown to HOME_ID), apps.gestures)
        assertEquals(DrawerBackground.Theme, apps.background)
        // Search 4 units tall across the 24 × 52 unit grid, All apps from below it to the bottom.
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 4), GridItem(ALL_APPS_ITEM, 0, 4, 24, 48)), apps.items)
        assertEquals("apps", base.targetOf(HOME_ID, Gesture.SwipeUp))
        assertEquals(HOME_ID, base.targetOf("apps", Gesture.SwipeDown))
        assertNull(base.targetOf(HOME_ID, Gesture.SwipeDown))
        assertEquals(ThemeMode.System, base.themeMode)
        assertEquals(true, base.wallpaperColors)
        assertEquals(false, base.themedIcons)
        assertEquals(listOf(DrawerGrid(IconSize.Medium, true), DrawerGrid()), base.drawers.map { it.grid })
        // The built-in box shows the whole rows of 84 dp its 48 units (768 dp) hold.
        assertEquals(listOf(ALL_APPS_BOX.copy(rows = 9)), base.appBoxes)
        assertEquals(defaultSettings(DEFAULT_SCREEN), base)
    }

    @Test
    fun rowHeightFollowsIconSizeAndLabels() {
        assertEquals(84, rowHeightDp(IconSize.Medium, showLabels = true))
        assertEquals(64, rowHeightDp(IconSize.Medium, showLabels = false))
        assertEquals(76, rowHeightDp(IconSize.Small, showLabels = true))
        assertEquals(92, rowHeightDp(IconSize.Large, showLabels = true))
        assertEquals(72, rowHeightDp(DrawerGrid(iconSize = IconSize.Large, showLabels = false)))
    }

    @Test
    fun autoGridSizeCountsWholeUnitsInsideTheInset() {
        // (411 − 16) / 16 = 24.7 columns and (860 − 16) / 16 = 52.75 rows: whole units only.
        assertEquals(24 to 52, autoGridSize(411, 860))
        assertEquals(24 to 52, autoGridSize(DEFAULT_SCREEN))
        assertEquals(24 to 52, base.gridSizeOf(HOME_ID))
        assertEquals(36 to 52, autoGridSize(600, 860))
        assertEquals(2 to 2, autoGridSize(50, 50))
        assertEquals(1 to 1, autoGridSize(20, 10))
        // A box docked on Home, one row of 84 dp in whole units (96 dp), takes its height off Home's area only:
        // (860 − 96 − 16) / 16 = 46.75.
        val docked = base.addAppBox("Dock", AppBoxKind.List(listOf(PERSONAL_ID), false)).setDock("b1", DockEdge.Top)
            .setDockOn("b1", HOME_ID, true).setBoxRows("b1", 1)
        assertEquals(24 to 46, docked.gridSizeOf(HOME_ID))
        assertEquals(24 to 52, docked.gridSizeOf("apps"))
    }

    @Test
    fun appUnitsCoverTheIconWith40DpBesideItAndTheRowHeight() {
        // Across: (icon + 40) / 16, rounded up; down: rowHeightDp / 16, rounded up.
        assertEquals(5 to 5, appUnits(IconSize.Small, showLabels = true))
        assertEquals(6 to 6, appUnits(IconSize.Medium, showLabels = true))
        assertEquals(6 to 6, appUnits(IconSize.Large, showLabels = true))
        assertEquals(5 to 4, appUnits(IconSize.Small, showLabels = false))
        assertEquals(6 to 4, appUnits(IconSize.Medium, showLabels = false))
        assertEquals(6 to 5, appUnits(IconSize.Large, showLabels = false))
        assertEquals(6 to 5, appUnits(DrawerGrid(IconSize.Large, showLabels = false)))
    }

    @Test
    fun rowHeightIsPerDrawer() {
        val s = base.setGrid(HOME_ID, DrawerGrid(iconSize = IconSize.Small)).setGrid("apps", DrawerGrid(iconSize = IconSize.Large, showLabels = false))
        assertEquals(76, s.rowHeightDp(HOME_ID))
        assertEquals(72, s.rowHeightDp("apps"))
        assertEquals(84, base.rowHeightDp(HOME_ID))
    }

    @Test
    fun setGridChangesOnlyThatDrawer() {
        val grid = DrawerGrid(IconSize.Small, showLabels = false)
        val s = base.setGrid("apps", grid)
        assertEquals(grid, s.drawer("apps").grid)
        assertEquals(DrawerGrid(), s.drawer(HOME_ID).grid)
        assertEquals(base, base.setGrid("nowhere", grid))
    }

    @Test
    fun setGridToLargerAppsMovesAnOverlappedNeighbour() {
        // Small apps with labels are 5 × 5 units: a/A at 0, b/B right beside it at 5, c/C below a/A at 5.
        val small = DrawerGrid(IconSize.Small)
        val items = listOf(
            GridItem(Section.App("a/A"), 0, 0, 5, 5), GridItem(Section.App("b/B"), 5, 0, 5, 5), GridItem(Section.App("c/C"), 0, 5, 5, 5),
        )
        val s = base.setGrid(HOME_ID, small).withHomeItems(*items.toTypedArray())
        val large = s.setGrid(HOME_ID, DrawerGrid(IconSize.Large), square)
        // Large apps are 6 × 6: a/A grows over b/B's first column and c/C's first row, so each moves to the free place
        // nearest its own; then b/B and c/C grow where they now are.
        assertEquals(
            listOf(app("a/A", 0, 0), app("b/B", 6, 0), app("c/C", 0, 6)),
            large.drawer(HOME_ID).items,
        )
        assertEquals(DrawerGrid(IconSize.Large), large.drawer(HOME_ID).grid)
        // Without labels Large apps are 6 × 5: sizes follow the new grid, and nothing that still fits moves.
        assertEquals(
            listOf(GridItem(Section.App("a/A"), 0, 0, 6, 5), GridItem(Section.App("b/B"), 6, 0, 6, 5), GridItem(Section.App("c/C"), 0, 6, 6, 5)),
            large.setGrid(HOME_ID, DrawerGrid(IconSize.Large, showLabels = false), square).drawer(HOME_ID).items,
        )
        // A grid whose apps keep their size changes nothing else, and an unknown drawer is a no-op.
        assertEquals(large.drawer(HOME_ID).items, large.setGrid(HOME_ID, DrawerGrid(IconSize.Medium), square).drawer(HOME_ID).items)
        assertEquals(base, base.setGrid("nowhere", DrawerGrid(IconSize.Large)))
    }

    @Test
    fun setGridResizesTheKeyboardLayoutsAppsToo() {
        val s = base.setGrid(HOME_ID, DrawerGrid(IconSize.Small))
            .withHomeItems(GridItem(Section.Search, 0, 0, 24, 4), GridItem(Section.App("a/A"), 0, 4, 5, 5))
            .setKeyboardLayout(HOME_ID, listOf(GridItem(Section.Search, 0, 10, 24, 4), GridItem(Section.App("a/A"), 0, 5, 5, 5)))
        val large = s.setGrid(HOME_ID, DrawerGrid(IconSize.Large), square).drawer(HOME_ID)
        assertEquals(app("a/A", 0, 4), large.items[1])
        // In the keyboard layout a/A grows down over Search, which moves below it.
        assertEquals(listOf(GridItem(Section.Search, 0, 11, 24, 4), app("a/A", 0, 5)), large.keyboard)
    }

    @Test
    fun oppositeGestures() {
        assertEquals(Gesture.SwipeDown, Gesture.SwipeUp.opposite)
        assertEquals(Gesture.SwipeUp, Gesture.SwipeDown.opposite)
        assertEquals(Gesture.SwipeRight, Gesture.SwipeLeft.opposite)
        assertEquals(Gesture.SwipeLeft, Gesture.SwipeRight.opposite)
    }

    @Test
    fun slideAndOppositeOfNewGestures() {
        val slides = mapOf(
            Gesture.TwoFingerUp to Gesture.SwipeUp, Gesture.TwoFingerDown to Gesture.SwipeDown,
            Gesture.TwoFingerLeft to Gesture.SwipeLeft, Gesture.TwoFingerRight to Gesture.SwipeRight,
            Gesture.SwipeTwiceUp to Gesture.SwipeUp, Gesture.SwipeTwiceDown to Gesture.SwipeDown,
            Gesture.SwipeTwiceLeft to Gesture.SwipeLeft, Gesture.SwipeTwiceRight to Gesture.SwipeRight,
            Gesture.PinchIn to Gesture.SwipeUp, Gesture.PinchOut to Gesture.SwipeUp,
            Gesture.SwipeUp to Gesture.SwipeUp, Gesture.SwipeLeft to Gesture.SwipeLeft,
        )
        slides.forEach { (g, slide) -> assertEquals(g.name, slide, g.slide) }
        val opposites = mapOf(
            Gesture.TwoFingerUp to Gesture.TwoFingerDown, Gesture.TwoFingerLeft to Gesture.TwoFingerRight,
            Gesture.SwipeTwiceUp to Gesture.SwipeTwiceDown, Gesture.SwipeTwiceLeft to Gesture.SwipeTwiceRight,
            Gesture.PinchIn to Gesture.PinchOut,
        )
        opposites.forEach { (a, b) ->
            assertEquals(b, a.opposite)
            assertEquals(a, b.opposite)
        }
        assertEquals(
            listOf(
                Gesture.SwipeUp, Gesture.SwipeDown, Gesture.SwipeLeft, Gesture.SwipeRight,
                Gesture.TwoFingerUp, Gesture.TwoFingerDown, Gesture.TwoFingerLeft, Gesture.TwoFingerRight,
                Gesture.SwipeTwiceUp, Gesture.SwipeTwiceDown, Gesture.SwipeTwiceLeft, Gesture.SwipeTwiceRight,
                Gesture.PinchIn, Gesture.PinchOut,
            ),
            Gesture.entries,
        )
        assertEquals(4, Gesture.entries.count { it.isSwipeTwice })
    }

    @Test
    fun canUseSwipeTwiceOnlyWhereTheSingleSwipeDoesNothing() {
        val s = two()
        // Home has SwipeUp -> apps.
        assertEquals(false, s.drawer(HOME_ID).canUse(Gesture.SwipeTwiceUp))
        assertEquals(true, s.drawer(HOME_ID).canUse(Gesture.SwipeTwiceLeft))
        assertEquals(true, s.drawer(HOME_ID).canUse(Gesture.TwoFingerUp))
        assertEquals(true, s.drawer(HOME_ID).canUse(Gesture.PinchIn))
        assertEquals(true, s.drawer(HOME_ID).canUse(Gesture.SwipeUp))
        val withAction = s.setGestureAction(HOME_ID, Gesture.SwipeLeft, GestureAction.Notifications)
        assertEquals(false, withAction.drawer(HOME_ID).canUse(Gesture.SwipeTwiceLeft))
    }

    @Test
    fun settingASwipeClearsSwipeTwiceOfItsDirection() {
        val s = two()
            .setGesture("d1", Gesture.SwipeTwiceUp, "apps")
            .setGestureAction("d1", Gesture.SwipeTwiceLeft, GestureAction.Notifications)
        assertEquals("apps", s.targetOf("d1", Gesture.SwipeTwiceUp))
        val a = s.setGesture("d1", Gesture.SwipeUp, HOME_ID)
        assertEquals(HOME_ID, a.targetOf("d1", Gesture.SwipeUp))
        assertNull(a.targetOf("d1", Gesture.SwipeTwiceUp))
        assertEquals(GestureAction.Notifications, a.actionOf("d1", Gesture.SwipeTwiceLeft))
        val b = s.setGestureAction("d1", Gesture.SwipeLeft, GestureAction.QuickSettings)
        assertNull(b.actionOf("d1", Gesture.SwipeTwiceLeft))
        assertEquals(GestureAction.QuickSettings, b.actionOf("d1", Gesture.SwipeLeft))
        val c = s.setGestureAction("d1", Gesture.SwipeUp, GestureAction.Notifications)
        assertNull(c.targetOf("d1", Gesture.SwipeTwiceUp))
    }

    @Test
    fun swipeTwiceIsIgnoredWhileTheSingleSwipeDoesSomething() {
        val s = two()
        // Home: SwipeUp -> apps.
        assertEquals(s, s.setGesture(HOME_ID, Gesture.SwipeTwiceUp, "d1"))
        assertEquals(s, s.setGestureAction(HOME_ID, Gesture.SwipeTwiceUp, GestureAction.Notifications))
        val free = s.setGesture(HOME_ID, Gesture.SwipeUp, null)
        assertEquals("d1", free.setGesture(HOME_ID, Gesture.SwipeTwiceUp, "d1").targetOf(HOME_ID, Gesture.SwipeTwiceUp))
        assertEquals(
            GestureAction.OpenApp("a/A"),
            free.setGestureAction(HOME_ID, Gesture.SwipeTwiceUp, GestureAction.OpenApp("a/A")).actionOf(HOME_ID, Gesture.SwipeTwiceUp),
        )
        val actioned = free.setGestureAction(HOME_ID, Gesture.SwipeUp, GestureAction.Notifications)
        assertEquals(actioned, actioned.setGesture(HOME_ID, Gesture.SwipeTwiceUp, "d1"))
    }

    @Test
    fun removeDrawerDropsNewGesturesPointingAtIt() {
        val s = two()
            .setGesture(HOME_ID, Gesture.TwoFingerUp, "d1")
            .setGesture(HOME_ID, Gesture.PinchIn, "d1")
            .setGesture(HOME_ID, Gesture.PinchOut, "apps")
            .removeDrawer("d1")
        assertEquals(mapOf(Gesture.SwipeUp to "apps", Gesture.PinchOut to "apps"), s.drawer(HOME_ID).gestures)
    }

    @Test
    fun gestureToPrefersOneFingerSwipes() {
        val s = two().setGesture(HOME_ID, Gesture.PinchIn, "d1").setGesture(HOME_ID, Gesture.TwoFingerLeft, "d1")
        assertEquals(Gesture.TwoFingerLeft, s.gestureTo(HOME_ID, "d1"))
        assertEquals(Gesture.SwipeRight, s.setGesture(HOME_ID, Gesture.SwipeRight, "d1").gestureTo(HOME_ID, "d1"))
    }

    @Test
    fun newGesturesSurviveSaveAndLoad() {
        val s = two()
            .setGesture(HOME_ID, Gesture.TwoFingerLeft, "d1")
            .setGestureAction(HOME_ID, Gesture.PinchOut, GestureAction.Notifications)
            .setGestureAction(HOME_ID, Gesture.SwipeTwiceDown, GestureAction.OpenApp("a/A"))
        val loaded = parseSettings(s.toJson())
        assertEquals(s, loaded)
        assertEquals("d1", loaded.targetOf(HOME_ID, Gesture.TwoFingerLeft))
        assertEquals(GestureAction.Notifications, loaded.actionOf(HOME_ID, Gesture.PinchOut))
        assertEquals(GestureAction.OpenApp("a/A"), loaded.actionOf(HOME_ID, Gesture.SwipeTwiceDown))
    }

    @Test
    fun parsingDropsSwipeTwiceBesideItsSwipeAndBadTwoFingerTargets() {
        val json = JSONObject(two().toJson())
        val home = json.getJSONArray("drawers").getJSONObject(0)
        home.getJSONObject("gestures")
            .put("SwipeUp", "apps").put("SwipeTwiceUp", "d1")
            .put("TwoFingerDown", HOME_ID).put("TwoFingerLeft", "missing").put("PinchIn", "d1")
        home.optJSONObject("actions") ?: home.put("actions", JSONObject())
        home.getJSONObject("actions")
            .put("SwipeLeft", JSONObject().put("type", "notifications"))
            .put("SwipeTwiceLeft", JSONObject().put("type", "quickSettings"))
            .put("SwipeTwiceRight", JSONObject().put("type", "quickSettings"))
        val d = parseSettings(json.toString()).drawer(HOME_ID)
        assertNull(d.gestures[Gesture.SwipeTwiceUp])
        assertEquals("apps", d.gestures[Gesture.SwipeUp])
        assertNull(d.actions[Gesture.SwipeTwiceLeft])
        assertEquals(GestureAction.QuickSettings, d.actions[Gesture.SwipeTwiceRight])
        assertNull(d.gestures[Gesture.TwoFingerDown])
        assertNull(d.gestures[Gesture.TwoFingerLeft])
        assertEquals("d1", d.gestures[Gesture.PinchIn])
    }

    @Test
    fun setGestureSetsReplacesAndClears() {
        val s = two().setGesture(HOME_ID, Gesture.SwipeUp, "d1").setGesture("d1", Gesture.SwipeLeft, "apps")
        assertEquals("d1", s.targetOf(HOME_ID, Gesture.SwipeUp))
        assertEquals("apps", s.targetOf("d1", Gesture.SwipeLeft))
        assertEquals(Gesture.SwipeUp, s.gestureTo(HOME_ID, "d1"))
        assertNull(s.gestureTo(HOME_ID, "apps"))
        val cleared = s.setGesture(HOME_ID, Gesture.SwipeUp, null)
        assertNull(cleared.targetOf(HOME_ID, Gesture.SwipeUp))
        assertEquals(emptyMap<Gesture, String>(), cleared.drawer(HOME_ID).gestures)
    }

    @Test
    fun setGestureRejectsSelfAndUnknownTargets() {
        assertEquals(base, base.setGesture("apps", Gesture.SwipeUp, "apps"))
        assertEquals(base, base.setGesture(HOME_ID, Gesture.SwipeUp, HOME_ID))
        assertEquals(base, base.setGesture(HOME_ID, Gesture.SwipeLeft, "nowhere"))
        assertEquals(base, base.setGesture("nowhere", Gesture.SwipeLeft, "apps"))
    }

    @Test
    fun addDrawerGetsUniqueIdAndNoGestures() {
        val s = base.addDrawer("A", 4, 8).addDrawer("B", 4, 8)
        assertEquals(listOf(HOME_ID, "apps", "d1", "d2"), s.drawers.map { it.id })
        assertEquals(emptyMap<Gesture, String>(), s.drawer("d1").gestures)
        assertEquals(DrawerBackground.Theme, s.drawer("d1").background)
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), s.sections("d1"))
        val after = s.removeDrawer("d1").addDrawer("C", 4, 8)
        assertEquals(listOf(HOME_ID, "apps", "d2", "d3"), after.drawers.map { it.id })
        assertEquals("C", after.drawers.last().name)
    }

    @Test
    fun addDrawerPutsSearchOnTopAndAllAppsBelowIt() {
        assertEquals(
            listOf(GridItem(Section.Search, 0, 0, 30, 4), GridItem(ALL_APPS_ITEM, 0, 4, 30, 50)),
            base.addDrawer("A", 30, 54).drawer("d1").items,
        )
    }

    @Test
    fun addDrawerCopiesHomesGrid() {
        val home = DrawerGrid(IconSize.Large, showLabels = false)
        val s = base.setGrid(HOME_ID, home).setGrid("apps", DrawerGrid(IconSize.Small)).addDrawer("A", 24, 52)
        assertEquals(home, s.drawer("d1").grid)
    }

    @Test
    fun removeHomeIsNoop() {
        assertEquals(base, base.removeDrawer(HOME_ID))
    }

    @Test
    fun removeDrawerDropsGesturesPointingAtIt() {
        val s = two()
            .setGesture(HOME_ID, Gesture.SwipeLeft, "d1")
            .setGesture("apps", Gesture.SwipeRight, "d1")
            .setGesture("d1", Gesture.SwipeDown, HOME_ID)
            .removeDrawer("d1")
        assertEquals(listOf(HOME_ID, "apps"), s.drawers.map { it.id })
        assertEquals(mapOf(Gesture.SwipeUp to "apps"), s.drawer(HOME_ID).gestures)
        assertEquals(mapOf(Gesture.SwipeDown to HOME_ID), s.drawer("apps").gestures)
        // Removing Apps leaves Home with no way anywhere.
        assertEquals(emptyMap<Gesture, String>(), s.removeDrawer("apps").drawer(HOME_ID).gestures)
    }

    @Test
    fun pinAppAppendsWithoutDuplicates() {
        val s = base.pinApp(HOME_ID, "b/B")!!.pinApp(HOME_ID, "a/A")!!.pinApp(HOME_ID, "b/B")!!
        assertEquals(listOf(app("b/B", 0, 0), app("a/A", 6, 0)), s.drawer(HOME_ID).items)
        assertEquals(listOf("b/B", "a/A"), s.pinnedKeys(HOME_ID))
        // Each drawer's apps are its own grid's size: Small without labels, 5 × 4 units.
        val small = base.setGrid(HOME_ID, DrawerGrid(IconSize.Small, showLabels = false)).pinApp(HOME_ID, "a/A")!!.pinApp(HOME_ID, "b/B")!!
        assertEquals(
            listOf(GridItem(Section.App("a/A"), 0, 0, 5, 4), GridItem(Section.App("b/B"), 5, 0, 5, 4)),
            small.drawer(HOME_ID).items,
        )
        assertEquals(base, base.pinApp("nowhere", "a/A")!!)
    }

    @Test
    fun pinAppTakesTheFirstFreeCellBesideAWidget() {
        // A 12 × 12 widget top left on 24 columns: apps go beside it, then fill the gap a removed one left.
        val s = base.addSection(HOME_ID, Section.Widget(1), 12, 12)!!
            .pinApp(HOME_ID, "a/A")!!.pinApp(HOME_ID, "b/B")!!.pinApp(HOME_ID, "c/C")!!
        assertEquals(
            listOf(GridItem(Section.Widget(1), 0, 0, 12, 12), app("a/A", 12, 0), app("b/B", 18, 0), app("c/C", 12, 6)),
            s.drawer(HOME_ID).items,
        )
        assertEquals(app("d/D", 18, 6), s.pinApp(HOME_ID, "d/D")!!.drawer(HOME_ID).items.last())
        assertEquals(app("d/D", 12, 0), s.unpinApp(HOME_ID, "a/A").pinApp(HOME_ID, "d/D")!!.drawer(HOME_ID).items.last())
        assertEquals(listOf("a/A", "b/B", "c/C"), s.pinnedKeys(HOME_ID))
        // Below Apps' Search, 4 units tall.
        assertEquals(app("a/A", 0, 4), roomy.pinApp("apps", "a/A")!!.drawer("apps").items.last())
    }

    private fun LauncherSettings.withHomeItems(vararg items: GridItem) =
        copy(drawers = drawers.map { if (it.id == HOME_ID) it.copy(items = items.toList()) else it })

    @Test
    fun pinAppWorksOutTheGridInReadingOrderAsTheDrawerDraws() {
        // B, saved first, overlaps A below it: the drawer shows A and hides B, so the app goes under A and A stays shown.
        val a = GridItem(Section.Widget(1), 0, 0, 24, 18)
        val b = GridItem(Section.Widget(2), 0, 12, 24, 12)
        val s = four.withHomeItems(b, a).pinApp(HOME_ID, "a/A", square)!!
        assertEquals(listOf(b, a, app("a/A", 0, 18)), s.drawer(HOME_ID).items)
    }

    @Test
    fun pinAppFillsAGapLeftOfAWidget() {
        val s = four.withHomeItems(app("a/A", 0, 0), GridItem(Section.Widget(1), 12, 0, 12, 24))
        assertEquals(app("b/B", 6, 0), s.pinApp(HOME_ID, "b/B", square)!!.drawer(HOME_ID).items.last())
    }

    @Test
    fun pinAppTakesTheCellOfAnUninstalledApp() {
        // Widget over three rows, the last row all uninstalled apps: those cells look empty, so the app lands in the first.
        val gone = (0..3).map { app("gone/$it", it * 6, 18) }
        val s = four.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, 18), *gone.toTypedArray())
        val installed = setOf("a/A")
        assertEquals(null, s.pinApp(HOME_ID, "a/A", square))
        assertEquals(app("a/A", 0, 18), s.pinApp(HOME_ID, "a/A", square, installed = installed)!!.drawer(HOME_ID).items.last())
        assertEquals(null, s.placeAppBox(HOME_ID, ALL_APPS_BOX_ID, square))
        assertEquals(
            GridItem(ALL_APPS_ITEM, 0, 18, 24, 6),
            s.placeAppBox(HOME_ID, ALL_APPS_BOX_ID, square, installed = installed)!!.drawer(HOME_ID).items.last(),
        )
        assertEquals(null, s.addSection(HOME_ID, Section.Search, 24, 4, square))
        assertEquals(
            GridItem(Section.Search, 0, 18, 24, 4),
            s.addSection(HOME_ID, Section.Search, 24, 4, square, installed = installed)!!.drawer(HOME_ID).items.last(),
        )
    }

    @Test
    fun pinAppIsNullOnAFullGridAndAddSectionToo() {
        val full = four.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, 24))
        assertNull(full.pinApp(HOME_ID, "a/A", square))
        assertNull(full.addSection(HOME_ID, Section.Widget(2), 1, 1, square))
        // A section that is there already stays a no-op, not "no room".
        assertEquals(base, base.addSection("apps", Section.Search, 24, 4))
    }

    @Test
    fun addSectionShrinksToItsLeastSizeWhenItDoesNotFitAtFullSize() {
        // The top 20 rows are taken: a 12 × 12 widget has 4 free rows at its full size, none at its least 6 × 6.
        val s = four.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, 20))
        assertNull(s.addSection(HOME_ID, Section.Widget(2), 12, 12, square))
        assertNull(s.addSection(HOME_ID, Section.Widget(2), 12, 12, square, minWidth = 6, minHeight = 6))
        val shrunk = four.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, 15)).addSection(HOME_ID, Section.Widget(2), 12, 12, square, minWidth = 6, minHeight = 6)!!
        assertEquals(GridItem(Section.Widget(2), 0, 15, 12, 9), shrunk.drawer(HOME_ID).items.last())
    }

    @Test
    fun aHiddenItemsSavedCellDoesNotBlock() {
        // Widget 2 overlaps widget 1 and fits nowhere else, so it is hidden; the row 3 it was saved on is free.
        val s = four.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, 18), GridItem(Section.Widget(2), 0, 12, 24, 12))
        assertEquals(app("a/A", 0, 18), s.pinApp(HOME_ID, "a/A", square)!!.drawer(HOME_ID).items.last())
    }

    @Test
    fun addSectionOfA12x12SkipsSixUnitGaps() {
        val s = four.withHomeItems(
            GridItem(Section.Widget(1), 0, 0, 24, 6), GridItem(Section.Widget(2), 0, 12, 24, 6),
        )
        // Rows 6 to 11 are a gap six units tall: a 12 × 12 goes below it, and only 6 rows are left below on 24, so no room.
        assertNull(s.addSection(HOME_ID, Section.Widget(3), 12, 12, square))
        assertEquals(app("a/A", 0, 6), s.pinApp(HOME_ID, "a/A", square)!!.drawer(HOME_ID).items.last())
        // Six more units of screen are six more rows.
        assertEquals(GridItem(Section.Widget(3), 0, 18, 12, 12), s.addSection(HOME_ID, Section.Widget(3), 12, 12, ScreenDp(400, 496))!!.drawer(HOME_ID).items.last())
    }

    @Test
    fun searchChipGoesInTheFirstFreeFullWidthRow() {
        val s = four.withHomeItems(app("a/A", 0, 0), GridItem(Section.Widget(1), 0, 6, 24, 6))
        assertEquals(GridItem(Section.Search, 0, 12, 24, 4), s.addSection(HOME_ID, Section.Search, 24, 4, square)!!.drawer(HOME_ID).items.last())
        val none = four.withHomeItems(app("a/A", 0, 0), app("b/B", 0, 6), app("c/C", 6, 12), app("d/D", 0, 18))
        assertNull(none.addSection(HOME_ID, Section.Search, 24, 4, square))
    }

    @Test
    fun allAppsChipTakesTheFirstFreeRowAndTheFreeRowsRightBelowIt() {
        val s = four.withHomeItems(app("a/A", 0, 0), GridItem(Section.Widget(1), 0, 12, 24, 6))
        // Rows 0 to 5 are taken, 6 to 11 free, 12 on taken: those six only.
        assertEquals(GridItem(ALL_APPS_ITEM, 0, 6, 24, 6), s.placeAppBox(HOME_ID, ALL_APPS_BOX_ID, square)!!.drawer(HOME_ID).items.last())
        val t = four.withHomeItems(GridItem(Section.Search, 0, 0, 24, 4))
        assertEquals(GridItem(ALL_APPS_ITEM, 0, 4, 24, 20), t.placeAppBox(HOME_ID, ALL_APPS_BOX_ID, square)!!.drawer(HOME_ID).items.last())
        val u = four.withHomeItems(app("a/A", 6, 0), app("b/B", 0, 6), app("c/C", 18, 12), app("d/D", 12, 18))
        assertNull(u.placeAppBox(HOME_ID, ALL_APPS_BOX_ID, square))
        // Its saved rows don't count: with 3 (16 units) it still takes the six free rows, one row of apps.
        val tall = four.setBoxRows(ALL_APPS_BOX_ID, 3)
        assertEquals(GridItem(ALL_APPS_ITEM, 0, 4, 24, 20), tall.withHomeItems(GridItem(Section.Search, 0, 0, 24, 4)).placeAppBox(HOME_ID, ALL_APPS_BOX_ID, square)!!.drawer(HOME_ID).items.last())
        assertEquals(GridItem(ALL_APPS_ITEM, 0, 6, 24, 6), tall.withHomeItems(app("a/A", 0, 0), GridItem(Section.Widget(1), 0, 12, 24, 6)).placeAppBox(HOME_ID, ALL_APPS_BOX_ID, square)!!.drawer(HOME_ID).items.last())
    }

    @Test
    fun addDrawerOnASmallGridKeepsAllAppsBelowSearch() {
        assertEquals(
            listOf(GridItem(Section.Search, 0, 0, 3, 4), GridItem(ALL_APPS_ITEM, 0, 4, 3, 1)),
            base.addDrawer("A", 3, 2).drawer("d1").items,
        )
    }

    @Test
    fun defaultsForAScreenReachItsLastRow() {
        val (columns, rows) = autoGridSize(ScreenDp(411, 860))
        assertEquals(listOf(GridItem(Section.Search, 0, 0, columns, 4), GridItem(ALL_APPS_ITEM, 0, 4, columns, rows - 4)), defaultApps(ScreenDp(411, 860)).items)
        val tall = defaultSettings(ScreenDp(411, 1200))
        assertEquals(autoGridSize(ScreenDp(411, 1200)).second - 4, tall.drawer("apps").items[1].height)
        // (1200 − 16) / 16 = 74 rows, 70 of them for All apps: 1120 dp hold 13 rows of 84 dp, the most a box shows.
        assertEquals(MAX_BOX_ROWS, tall.appBoxes.single().rows)
        // 300 dp: 17 units, 13 for All apps, 208 dp hold 2 rows.
        assertEquals(2, defaultSettings(ScreenDp(411, 300)).appBoxes.single().rows)
    }

    @Test
    fun addSectionKeepsAWidgetWithinTheColumns() {
        val s = base.pinApp(HOME_ID, "a/A")!!
            .addSection(HOME_ID, Section.Widget(1), 99, 0)!!.addSection(HOME_ID, Section.Widget(2), 18, 12)!!
        assertEquals(
            listOf(app("a/A", 0, 0), GridItem(Section.Widget(1), 0, 6, 24, 1), GridItem(Section.Widget(2), 0, 7, 18, 12)),
            s.drawer(HOME_ID).items,
        )
    }

    @Test
    fun unpinAppRemovesOnlyFromThatDrawer() {
        val s = roomy.pinApp(HOME_ID, "a/A")!!.pinApp(HOME_ID, "b/B")!!.pinApp("apps", "a/A")!!
        val after = s.unpinApp(HOME_ID, "a/A")
        assertEquals(listOf("b/B"), after.pinnedKeys(HOME_ID))
        assertEquals(listOf("a/A"), after.pinnedKeys("apps"))
        assertEquals(s, s.unpinApp(HOME_ID, "x/X"))
    }

    @Test
    fun drawersHoldingAndRemoveEverywhere() {
        val s = two().pinApp(HOME_ID, "a/A")!!.pinApp("d1", "a/A")!!.pinApp("d1", "b/B")!!
        assertEquals(listOf(HOME_ID, "d1"), s.drawersHolding("a/A"))
        assertEquals(listOf("d1"), s.drawersHolding("b/B"))
        assertEquals(emptyList<String>(), s.drawersHolding("x/X"))
        val gone = s.removeAppEverywhere("a/A")
        assertEquals(emptyList<String>(), gone.drawersHolding("a/A"))
        assertEquals(listOf("b/B"), gone.pinnedKeys("d1"))
        assertEquals(s, s.removeAppEverywhere("x/X"))
    }

    @Test
    fun addSecondSearchIsNoop() {
        assertEquals(base, base.addSection("apps", Section.Search, 24, 4)!!)
    }

    @Test
    fun addSecondAllAppsIsNoop() {
        assertEquals(base, base.addSection("apps", ALL_APPS_ITEM, 24, 4)!!)
    }

    @Test
    fun widgetsCanRepeat() {
        val s = roomy.addSection("apps", Section.Widget(1), 2, 2)!!.addSection("apps", Section.Widget(2), 2, 2)!!
            .addSection("apps", Section.Widget(2), 2, 2)!!
        assertEquals(4, s.drawer("apps").items.size)
    }

    @Test
    fun removeSectionOutOfRangeIsNoop() {
        assertEquals(base, base.removeSection("apps", 2))
        assertEquals(base, base.removeSection("apps", -1))
        assertEquals(listOf(GridItem(ALL_APPS_ITEM, 0, 4, 24, 48)), base.removeSection("apps", 0).drawer("apps").items)
    }

    @Test
    fun unknownDrawerIdIsNoop() {
        assertEquals(base, base.setGesture("x", Gesture.SwipeDown, HOME_ID))
        assertEquals(base, base.removeDrawer("x"))
        assertEquals(base, base.renameDrawer("x", "N"))
        assertEquals(base, base.setBackground("x", DrawerBackground.Wallpaper))
        assertEquals(base, base.addSection("x", Section.Widget(1), 1, 1)!!)
        assertEquals(base, base.removeSection("x", 0))
        assertEquals(base, base.setWidgetSize("x", 1, 5, 1))
        assertEquals(base, base.unpinApp("x", "a/A"))
        assertEquals(base, base.setGrid("x", DrawerGrid(IconSize.Small)))
    }

    @Test
    fun renameBlankIsIgnoredAndNameChanges() {
        assertEquals(base, base.renameDrawer("apps", "  "))
        assertEquals("N", base.renameDrawer("apps", "N").drawer("apps").name)
    }

    @Test
    fun setWidgetSizeKeepsAtLeastOneUnitEachWay() {
        val s = roomy.addSection("apps", Section.Widget(7), 24, 12)!!
        assertEquals(GridItem(Section.Widget(7), 0, 4, 2, 3), s.setWidgetSize("apps", 7, 3, 2).drawer("apps").items.last())
        assertEquals(4 to 1, s.setWidgetSize("apps", 7, 0, 4).widgetSize("apps", 7))
        assertEquals(1 to 1, s.setWidgetSize("apps", 7, -4, 0).widgetSize("apps", 7))
        // No cap: the grid clips a widget wider than it when it draws it.
        assertEquals(99 to 2, s.setWidgetSize("apps", 7, 2, 99).widgetSize("apps", 7))
    }

    @Test
    fun widgetIdsCollectsAllDrawers() {
        val s = two().removeSection("apps", 1).addSection("apps", Section.Widget(3), 4, 1)!!.addSection("d1", Section.Widget(4), 4, 1)!!
            .addSection(HOME_ID, Section.Widget(5), 2, 2)!!
        assertEquals(setOf(3, 4, 5), s.widgetIds())
    }

    private fun rich() = LauncherSettings(
        themeMode = ThemeMode.Dark,
        wallpaperColors = false,
        themedIcons = true,
        drawers = listOf(
            DrawerConfig(
                HOME_ID, "Start", mapOf(Gesture.SwipeUp to "apps", Gesture.SwipeLeft to "d2"), DrawerBackground.Wallpaper,
                // Large apps without labels are 6 × 5 units.
                listOf(GridItem(Section.App("a/A"), 0, 0, 6, 5), GridItem(Section.Widget(9), 6, 0, 18, 10), GridItem(Section.App("b/B"), 0, 5, 6, 5)),
                DrawerGrid(IconSize.Large, showLabels = false),
            ),
            DrawerConfig(
                "apps", "Apps", mapOf(Gesture.SwipeDown to HOME_ID), DrawerBackground.Solid(-0xff0100),
                listOf(GridItem(Section.Widget(5), 0, 0, 24, 5), GridItem(Section.Search, 0, 5, 24, 4), GridItem(ALL_APPS_ITEM, 0, 9, 24, 40)),
                DrawerGrid(IconSize.Medium, showLabels = true),
            ),
            DrawerConfig(
                // Gaps, a Search narrower than the grid and an item past its rows all stay as saved; Small apps are 5 × 5.
                "d1", "Dim", emptyMap(), DrawerBackground.DimmedWallpaper,
                listOf(
                    GridItem(ALL_APPS_ITEM, 6, 0, 18, 18), GridItem(Section.App("a/A"), 10, 60, 5, 5), GridItem(Section.Search, 0, 24, 12, 4),
                    GridItem(Section.Widget(9), 18, 30, 12, 6),
                ),
                DrawerGrid(IconSize.Small, showLabels = true),
            ),
            DrawerConfig("d2", "Wall", mapOf(Gesture.SwipeRight to HOME_ID, Gesture.SwipeUp to "d1"), DrawerBackground.Theme, emptyList()),
        ),
    )

    @Test
    fun aFolderOfEachIconRoundTripsWithItsOwnedGroup() {
        val icons = listOf(FolderIcon.Grid, FolderIcon.Stacked, FolderIcon.Item("com.example/Main"))
        val s = icons.fold(base) { acc, _ -> acc.addFolder("Games", null) }.let { made ->
            icons.withIndex().fold(made) { acc, (i, icon) -> acc.setFolderIcon("b${i + 1}", icon) }
        }
        assertEquals(icons.withIndex().map { (i, icon) -> AppBoxKind.Folder("g${i + 1}", icon, ownsGroup = true) }, s.appBoxes.drop(1).map { it.kind })
        assertEquals(s, parseSettings(s.toJson()))
    }

    @Test
    fun anUnreadableFolderIconIsGridAndAnUnknownGroupIsNoneOwned() {
        val json = JSONObject(base.addFolder("Games", null).setFolderIcon("b1", FolderIcon.Stacked).toJson())
        val kind = json.getJSONArray("appBoxes").getJSONObject(1).getJSONObject("kind")
        assertEquals("folder", kind.getString("type"))
        kind.put("icon", "bogus")
        assertEquals(AppBoxKind.Folder("g1", FolderIcon.Grid, ownsGroup = true), parseSettings(json.toString()).appBoxes[1].kind)
        kind.put("group", "nope")
        json.getJSONArray("appBoxes").getJSONObject(1).put("dock", "Top")
        val parsed = parseSettings(json.toString()).appBoxes[1]
        assertEquals(AppBoxKind.Folder(null, FolderIcon.Grid, ownsGroup = false), parsed.kind)
        assertNull(parsed.dock)
    }

    @Test
    fun jsonRoundTrip() {
        val s = rich()
        assertEquals(s, parseSettings(s.toJson()))
        assertEquals(base, parseSettings(base.toJson()))
    }

    @Test
    fun v7KeepsEachDrawersGridAndEachItemsUnits() {
        val json = JSONObject(rich().toJson())
        assertEquals(7, json.getInt("v"))
        // The grid lives on the drawers only, and has no columns or rows any more.
        assertEquals(false, json.has("columns"))
        assertEquals(false, json.has("iconSize"))
        assertEquals(false, json.has("showLabels"))
        val apps = json.getJSONArray("drawers").getJSONObject(1).getJSONObject("grid")
        assertEquals(setOf("iconSize", "showLabels"), apps.keys().asSequence().toSet())
        assertEquals("Medium", apps.getString("iconSize"))
        assertEquals(true, apps.getBoolean("showLabels"))
        val home = json.getJSONArray("drawers").getJSONObject(0)
        assertEquals(false, home.has("sections"))
        val widget = home.getJSONArray("items").getJSONObject(1)
        assertEquals(
            mapOf("type" to "widget", "appWidgetId" to 9, "col" to 6, "row" to 0, "w" to 18, "h" to 10),
            widget.keys().asSequence().associateWith { widget.get(it) },
        )
        val s = parseSettings(json.toString())
        assertEquals(DrawerGrid(IconSize.Large, showLabels = false), s.drawer(HOME_ID).grid)
        assertEquals(DrawerGrid(IconSize.Medium, showLabels = true), s.drawer("apps").grid)
        assertEquals(rich(), s)
    }

    @Test
    fun v7AppsAndShortcutsReadAsTheirDrawersAppUnits() {
        val root = JSONObject(rich().toJson())
        val items = root.getJSONArray("drawers").getJSONObject(0).getJSONArray("items")
        items.getJSONObject(0).put("w", 1).put("h", 9)
        items.put(JSONObject().put("type", "shortcut").put("package", "p").put("id", "i").put("label", "L").put("col", 12).put("row", 12).put("w", 2))
        val home = parseSettings(root.toString()).drawer(HOME_ID).items
        assertEquals(GridItem(Section.App("a/A"), 0, 0, 6, 5), home[0])
        assertEquals(GridItem(Section.Shortcut("p", "i", "L"), 12, 12, 6, 5), home.last())
    }

    @Test
    fun v7IgnoresTheScreen() {
        assertEquals(rich(), parseSettings(rich().toJson(), screen = ScreenDp(1000, 300)))
    }

    @Test
    fun v7IgnoresPins() {
        assertEquals(base, parseSettings(base.toJson(), pins = listOf("a/A")))
    }

    @Test
    fun parseNullOrGarbageGivesDefaults() {
        assertEquals(base, parseSettings(null))
        assertEquals(base, parseSettings(""))
        assertEquals(base, parseSettings("   "))
        assertEquals(base, parseSettings("{not json"))
        assertEquals(base, parseSettings("[1,2]"))
    }

    @Test
    fun noSettingsPutsPinsOnHome() {
        val s = parseSettings(null, pins = listOf("b/B", "a/A", "b/B"))
        assertEquals(base.pinApp(HOME_ID, "b/B")!!.pinApp(HOME_ID, "a/A")!!, s)
    }

    @Test
    fun parseWrongVersionGivesDefaults() {
        val json = JSONObject(rich().toJson()).put("v", SETTINGS_VERSION + 1).toString()
        assertEquals(base, parseSettings(json))
        val missing = JSONObject(rich().toJson()).also { it.remove("v") }.toString()
        assertEquals(base, parseSettings(missing))
    }

    @Test
    fun parseUnknownEnumsFallBack() {
        val root = JSONObject(rich().toJson()).put("themeMode", "Sepia")
        root.getJSONArray("drawers").getJSONObject(0).getJSONObject("grid").put("columns", "Seven").put("iconSize", "Huge").put("rows", "Nine")
        val s = parseSettings(root.toString())
        assertEquals(ThemeMode.System, s.themeMode)
        // Each unreadable field falls back on its own; the rest of the grid stays, and old columns and rows mean nothing.
        assertEquals(DrawerGrid(IconSize.Medium, showLabels = false), s.drawer(HOME_ID).grid)
        assertEquals(rich().drawer("apps").grid, s.drawer("apps").grid)
    }

    @Test
    fun parseUnreadableGridFieldsFallBackOneByOne() {
        val root = JSONObject(rich().toJson())
        val drawers = root.getJSONArray("drawers")
        drawers.getJSONObject(0).getJSONObject("grid").put("showLabels", "maybe")
        drawers.getJSONObject(1).getJSONObject("grid").remove("iconSize")
        drawers.getJSONObject(2).put("grid", "Six")
        drawers.getJSONObject(3).remove("grid")
        val s = parseSettings(root.toString())
        assertEquals(DrawerGrid(IconSize.Large, showLabels = true), s.drawer(HOME_ID).grid)
        assertEquals(DrawerGrid(IconSize.Medium, showLabels = true), s.drawer("apps").grid)
        assertEquals(DrawerGrid(), s.drawer("d1").grid)
        assertEquals(DrawerGrid(), s.drawer("d2").grid)
    }

    @Test
    fun parseDropsUnknownGestureAndBadTargets() {
        val root = JSONObject(two().setGesture("d1", Gesture.SwipeUp, "apps").toJson())
        val d1 = root.getJSONArray("drawers").getJSONObject(2)
        d1.getJSONObject("gestures").put("Shake", "apps").put("SwipeLeft", "d1").put("SwipeRight", "gone")
        assertEquals(mapOf(Gesture.SwipeUp to "apps"), parseSettings(root.toString()).drawer("d1").gestures)
    }

    @Test
    fun parseUnknownSectionAndBackgroundAreSkippedOrDefaulted() {
        val root = JSONObject(base.toJson())
        val d = root.getJSONArray("drawers").getJSONObject(1)
        d.put("background", JSONObject().put("type", "plaid"))
        d.getJSONArray("items").put(item("clock", 0, 9)).put(item("app", 1, 9))
        val parsed = parseSettings(root.toString()).drawer("apps")
        assertEquals(DrawerBackground.Theme, parsed.background)
        assertEquals(DEFAULT_DRAWER.items, parsed.items)
    }

    /** A version 4 item of [type] at ([col], [row]), without its size. */
    private fun item(type: String, col: Any?, row: Any?) =
        JSONObject().put("type", type).also { o -> col?.let { o.put("col", it) }; row?.let { o.put("row", it) } }

    @Test
    fun parseRepeatedAppKeepsFirstAndClampsSizes() {
        val root = JSONObject(base.toJson())
        root.getJSONArray("drawers").getJSONObject(0).put(
            "items",
            JSONArray()
                .put(item("app", 0, 0).put("key", "a/A"))
                .put(item("widget", 1, 0).put("appWidgetId", 4).put("w", 0).put("h", -2))
                .put(item("widget", 2, 0).put("appWidgetId", 4))
                .put(item("app", 3, 0).put("key", "a/A"))
                .put(item("search", 0, 1).put("w", 4))
                .put(item("search", 0, 2).put("w", 4)),
        )
        assertEquals(
            listOf(
                // An app is its drawer's app size whatever it was saved with.
                app("a/A", 0, 0), GridItem(Section.Widget(4), 1, 0, 1, 1), GridItem(Section.Widget(4), 2, 0, 1, 1),
                GridItem(Section.Search, 0, 1, 4, 1),
            ),
            parseSettings(root.toString()).drawer(HOME_ID).items,
        )
    }

    @Test
    fun parseSkipsItemsWithoutAReadableCell() {
        val root = JSONObject(base.toJson())
        root.getJSONArray("drawers").getJSONObject(0).put(
            "items",
            JSONArray()
                .put(item("app", null, 0).put("key", "a/A"))
                .put(item("app", 0, null).put("key", "b/B"))
                .put(item("app", -1, 0).put("key", "c/C"))
                .put(item("app", 0, -3).put("key", "d/D"))
                .put(item("app", "left", 0).put("key", "e/E"))
                .put(item("widget", 2, 1))
                .put(item("app", 1, 2).put("key", "f/F")),
        )
        assertEquals(listOf(app("f/F", 1, 2)), parseSettings(root.toString()).drawer(HOME_ID).items)
    }

    @Test
    fun parseDuplicateDrawerIdKeepsFirst() {
        val s = base.copy(drawers = base.drawers + DEFAULT_DRAWER.copy(name = "Other"))
        assertEquals(base, parseSettings(s.toJson()))
    }

    @Test
    fun parsePutsHomeFirstOrAddsIt() {
        val moved = base.copy(drawers = base.drawers.reversed())
        assertEquals(base, parseSettings(moved.toJson()))
        val noHome = base.copy(drawers = listOf(DEFAULT_DRAWER))
        assertEquals(base, parseSettings(noHome.toJson()))
        val empty = base.copy(drawers = emptyList())
        assertEquals(listOf(DEFAULT_HOME.copy(gestures = emptyMap())), parseSettings(empty.toJson()).drawers)
    }

    /** [rich] with all three actions on Home's free swipes and d2's, and double-taps on Home and Apps. */
    private fun withActions() = rich()
        .setGestureAction(HOME_ID, Gesture.SwipeDown, GestureAction.Notifications)
        .setGestureAction(HOME_ID, Gesture.SwipeRight, GestureAction.OpenApp("pkg/cls"))
        .setGestureAction("d2", Gesture.SwipeDown, GestureAction.QuickSettings)
        .setDoubleTap(HOME_ID, GestureAction.QuickSettings)
        .setDoubleTap("apps", GestureAction.OpenApp("a/A"))

    @Test
    fun actionsRoundTripInV4() {
        val s = withActions()
        assertEquals(
            mapOf(Gesture.SwipeDown to GestureAction.Notifications, Gesture.SwipeRight to GestureAction.OpenApp("pkg/cls")),
            s.drawer(HOME_ID).actions,
        )
        val json = JSONObject(s.toJson())
        assertEquals(SETTINGS_VERSION, json.getInt("v"))
        val home = json.getJSONArray("drawers").getJSONObject(0)
        assertEquals("notifications", home.getJSONObject("actions").getJSONObject("SwipeDown").getString("type"))
        val open = home.getJSONObject("actions").getJSONObject("SwipeRight")
        assertEquals("openApp", open.getString("type"))
        assertEquals("pkg/cls", open.getString("key"))
        assertEquals("quickSettings", home.getJSONObject("doubleTap").getString("type"))
        // Written only when there are some.
        val d1 = json.getJSONArray("drawers").getJSONObject(2)
        assertEquals(false, d1.has("actions"))
        assertEquals(false, d1.has("doubleTap"))
        val parsed = parseSettings(s.toJson())
        assertEquals(s, parsed)
        assertEquals(GestureAction.QuickSettings, parsed.actionOf("d2", Gesture.SwipeDown))
        assertEquals(GestureAction.QuickSettings, parsed.drawer(HOME_ID).doubleTap)
        assertEquals(GestureAction.OpenApp("a/A"), parsed.drawer("apps").doubleTap)
        assertNull(parsed.actionOf(HOME_ID, Gesture.SwipeUp))
        assertNull(parsed.actionOf("nowhere", Gesture.SwipeDown))
    }

    @Test
    fun v4WithoutActionFieldsHasNone() {
        val json = JSONObject(rich().toJson())
        val drawers = json.getJSONArray("drawers")
        for (i in 0 until drawers.length()) assertEquals(false, drawers.getJSONObject(i).has("actions"))
        val s = parseSettings(json.toString())
        assertEquals(listOf(emptyMap<Gesture, GestureAction>()), s.drawers.map { it.actions }.distinct())
        assertEquals(listOf(null), s.drawers.map { it.doubleTap }.distinct())
    }

    @Test
    fun parseDropsUnknownAndBadActions() {
        val root = JSONObject(withActions().toJson())
        val home = root.getJSONArray("drawers").getJSONObject(0)
        home.getJSONObject("actions")
            .put("SwipeDown", JSONObject().put("type", "lockScreen"))
            .put("SwipeRight", JSONObject().put("type", "openApp").put("key", " "))
            .put("Shake", JSONObject().put("type", "notifications"))
        home.put("doubleTap", JSONObject().put("type", "openApp"))
        val parsed = parseSettings(root.toString())
        assertEquals(emptyMap<Gesture, GestureAction>(), parsed.drawer(HOME_ID).actions)
        assertNull(parsed.drawer(HOME_ID).doubleTap)
        // The other drawers' actions stay.
        assertEquals(GestureAction.QuickSettings, parsed.actionOf("d2", Gesture.SwipeDown))
    }

    @Test
    fun parseKeepsTheDrawerOfASwipeWithBothDrawerAndAction() {
        val root = JSONObject(withActions().toJson())
        val home = root.getJSONArray("drawers").getJSONObject(0)
        home.getJSONObject("actions").put("SwipeUp", JSONObject().put("type", "notifications"))
        val parsed = parseSettings(root.toString())
        assertEquals("apps", parsed.targetOf(HOME_ID, Gesture.SwipeUp))
        assertNull(parsed.actionOf(HOME_ID, Gesture.SwipeUp))
        assertEquals(GestureAction.Notifications, parsed.actionOf(HOME_ID, Gesture.SwipeDown))
    }

    @Test
    fun aSwipeLeadsToADrawerOrRunsAnActionNeverBoth() {
        val s = two().setGestureAction(HOME_ID, Gesture.SwipeUp, GestureAction.Notifications)
        assertEquals(GestureAction.Notifications, s.actionOf(HOME_ID, Gesture.SwipeUp))
        assertNull(s.targetOf(HOME_ID, Gesture.SwipeUp))
        val back = s.setGesture(HOME_ID, Gesture.SwipeUp, "d1")
        assertEquals("d1", back.targetOf(HOME_ID, Gesture.SwipeUp))
        assertNull(back.actionOf(HOME_ID, Gesture.SwipeUp))
        // Clearing a target or an action leaves the other kind alone.
        assertEquals(s, s.setGesture(HOME_ID, Gesture.SwipeUp, null))
        val other = s.setGestureAction(HOME_ID, Gesture.SwipeLeft, null)
        assertEquals(s, other)
        assertEquals(emptyMap<Gesture, GestureAction>(), s.setGestureAction(HOME_ID, Gesture.SwipeUp, null).drawer(HOME_ID).actions)
        // A bad target leaves the action; an unknown drawer leaves everything.
        assertEquals(s, s.setGesture(HOME_ID, Gesture.SwipeUp, "nowhere"))
        assertEquals(s, s.setGestureAction("nowhere", Gesture.SwipeUp, GestureAction.QuickSettings))
        assertEquals(s, s.setDoubleTap("nowhere", GestureAction.QuickSettings))
    }

    @Test
    fun setDoubleTapSetsAndClears() {
        val s = base.setDoubleTap("apps", GestureAction.OpenApp("a/A"))
        assertEquals(GestureAction.OpenApp("a/A"), s.drawer("apps").doubleTap)
        assertNull(s.drawer(HOME_ID).doubleTap)
        assertNull(s.setDoubleTap("apps", null).drawer("apps").doubleTap)
    }

    @Test
    fun removeDrawerKeepsActions() {
        val s = two().setGesture(HOME_ID, Gesture.SwipeLeft, "d1").setGestureAction(HOME_ID, Gesture.SwipeDown, GestureAction.Notifications)
            .setDoubleTap(HOME_ID, GestureAction.QuickSettings).removeDrawer("d1")
        assertEquals(mapOf(Gesture.SwipeDown to GestureAction.Notifications), s.drawer(HOME_ID).actions)
        assertEquals(GestureAction.QuickSettings, s.drawer(HOME_ID).doubleTap)
    }

    /** A v3 file: each drawer with its own grid and its sections in order. */
    private fun v3(vararg drawers: JSONObject) = JSONObject()
        .put("v", 3)
        .put("themeMode", "Dark")
        .put("drawers", JSONArray(drawers.toList()))
        .toString()

    private fun v3Drawer(id: String, vararg sections: JSONObject, columns: String = "Auto", iconSize: String = "Medium") =
        v2Drawer(id, *sections).put("grid", JSONObject().put("columns", columns).put("iconSize", iconSize).put("showLabels", true))

    private fun v3Widget(id: Int, rows: Int, cols: Int? = null) =
        JSONObject().put("type", "widget").put("appWidgetId", id).put("rows", rows).also { o -> cols?.let { o.put("cols", it) } }

    private fun v3App(key: String) = JSONObject().put("type", "app").put("key", key)

    @Test
    fun v3SearchAndAllAppsFillTheScreensUnitGrid() {
        // 411 × 860 dp: 4 columns of 98.75 dp and 10 rows of 84.4 dp, 6.17 and 5.275 units each, on 24 × 52 units.
        // Search's end at column 4 is unit 25, clipped to the grid; its row ends at unit 5. All apps runs from there to
        // unit 53: its 759.6 dp hold 9 rows of 84 dp, 48 units, cut to the 47 left.
        val s = parseSettings(v3(v3Drawer(HOME_ID), v3Drawer("apps", search, allApps)), screen = ScreenDp(411, 860))
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 5), GridItem(ALL_APPS_ITEM, 0, 5, 24, 47)), s.drawer("apps").items)
        assertEquals(9, s.appBox(ALL_APPS_BOX_ID)!!.rows)
        assertEquals(ThemeMode.Dark, s.themeMode)
        // Another screen, another grid: 6 columns of 97.3 dp and 5 rows of 96.8 dp on 36 × 30 units.
        val wide = parseSettings(v3(v3Drawer(HOME_ID), v3Drawer("apps", search, allApps)), screen = ScreenDp(600, 500))
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 36, 6), GridItem(ALL_APPS_ITEM, 0, 6, 36, 24)), wide.drawer("apps").items)
        assertEquals(4, wide.appBox(ALL_APPS_BOX_ID)!!.rows)
    }

    @Test
    fun v3HomeMovesItsPackedCellsOntoUnits() {
        // Packed on 4 × 10: the 2×2 widget, a/A and b/B beside it, the full-width widget below, c/C in the gap beside the 2×2.
        val s = parseSettings(v3(v3Drawer(HOME_ID, v3Widget(1, 2, 2), v3App("a/A"), v3App("b/B"), v3Widget(2, 1), v3App("c/C"))))
        assertEquals(
            listOf(
                // Column lines 0, 1, 2, 3, 4 fall on units 0, 6, 12, 19, 25 and row lines 0, 1, 2, 3 on 0, 5, 11, 16.
                GridItem(Section.Widget(1), 0, 0, 12, 11), app("a/A", 12, 0),
                // b/B at unit 19 would end past the 24 columns, so it takes the first free place: right beside a/A.
                app("b/B", 18, 0),
                GridItem(Section.Widget(2), 0, 11, 24, 5),
                // c/C at (12, 5) overlaps a/A, and the first place it fits is below the full-width widget.
                app("c/C", 0, 16),
            ),
            s.drawer(HOME_ID).items,
        )
    }

    @Test
    fun v3KeepsEachDrawersIconSizeAndLabels() {
        val s = parseSettings(v3(v3Drawer(HOME_ID, columns = "Four", iconSize = "Large"), v3Drawer("apps", columns = "Six")))
        assertEquals(DrawerGrid(IconSize.Large, showLabels = true), s.drawer(HOME_ID).grid)
        assertEquals(DrawerGrid(), s.drawer("apps").grid)
    }

    @Test
    fun v3MigratesWithNoActions() {
        // Even fields a v3 file never had are not read.
        val home = v3Drawer(HOME_ID).put("actions", JSONObject().put("SwipeDown", JSONObject().put("type", "notifications")))
            .put("doubleTap", JSONObject().put("type", "quickSettings"))
        val s = parseSettings(v3(home, v3Drawer("apps", allApps)))
        assertEquals(listOf(emptyMap<Gesture, GestureAction>()), s.drawers.map { it.actions }.distinct())
        assertEquals(listOf(null), s.drawers.map { it.doubleTap }.distinct())
    }

    @Test
    fun v3MigratedSavesAsTheCurrentVersion() {
        val s = parseSettings(v3(v3Drawer(HOME_ID, v3App("a/A")), v3Drawer("apps", allApps, v3App("b/B"))))
        assertEquals(SETTINGS_VERSION, settingsVersion(s.toJson()))
        assertEquals(s, parseSettings(s.toJson()))
        // All apps grew to the bottom and the app below it moved down with it, to old row 9: unit 47. All apps keeps the
        // 47 units above it, and no 6 rows are left below: b/B stays hidden at its unit cell.
        assertEquals(listOf(GridItem(ALL_APPS_ITEM, 0, 0, 24, 47), app("b/B", 0, 47)), s.drawer("apps").items)
    }

    /** A v2 file: one grid at the top for every drawer, [drawers] as given. */
    private fun v2(vararg drawers: JSONObject, columns: Any = "Six", iconSize: Any = "Small", showLabels: Any = false) = JSONObject()
        .put("v", 2)
        .put("columns", columns)
        .put("iconSize", iconSize)
        .put("showLabels", showLabels)
        .put("themedIcons", true)
        .put("drawers", JSONArray(drawers.toList()))
        .toString()

    private fun v2Drawer(id: String, vararg sections: JSONObject) = JSONObject()
        .put("id", id)
        .put("name", id.uppercase())
        .put("gestures", JSONObject())
        .put("sections", JSONArray(sections.toList()))

    private val v2Grid = DrawerGrid(IconSize.Small, showLabels = false)

    @Test
    fun v2GridGoesOnEveryDrawer() {
        val widget = JSONObject().put("type", "widget").put("appWidgetId", 7).put("rows", 2).put("cols", 3)
        val s = parseSettings(v2(v2Drawer(HOME_ID), v2Drawer("apps", widget), v2Drawer("d1", allApps)))
        assertEquals(listOf(v2Grid, v2Grid, v2Grid), s.drawers.map { it.grid })
        // Widgets keep the place they had: 3 of 6 columns of 65.8 dp and 2 of 15 rows of 56.3 dp, 12 by 7 units.
        assertEquals(listOf(GridItem(Section.Widget(7), 0, 0, 12, 7)), s.drawer("apps").items)
        assertEquals(true, s.themedIcons)
    }

    @Test
    fun v2WithoutHomeGetsHomeOnItsGrid() {
        val s = parseSettings(v2(v2Drawer("apps", search)))
        assertEquals(listOf(HOME_ID, "apps"), s.drawers.map { it.id })
        assertEquals(listOf(v2Grid, v2Grid), s.drawers.map { it.grid })
        // Without drawers at all, the default ones get it.
        val none = parseSettings(JSONObject(v2()).also { it.remove("drawers") }.toString())
        assertEquals(listOf(v2Grid, v2Grid), none.drawers.map { it.grid })
        assertEquals(true, none.themedIcons)
        // Six columns, and 15 rows of 56 dp: the defaults placed for the screen, then in units. All apps' 14 rows
        // become the most a box shows, 12.
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 4), GridItem(ALL_APPS_ITEM, 0, 4, 24, 48)), none.drawer("apps").items)
        assertEquals(MAX_BOX_ROWS, none.appBox(ALL_APPS_BOX_ID)!!.rows)
    }

    @Test
    fun v2UnreadableGridGivesDefaults() {
        val s = parseSettings(v2(v2Drawer(HOME_ID), columns = "Seven", iconSize = 3, showLabels = "maybe"))
        assertEquals(DrawerGrid(), s.drawer(HOME_ID).grid)
        val partly = parseSettings(v2(v2Drawer(HOME_ID), iconSize = "Huge"))
        assertEquals(DrawerGrid(IconSize.Medium, showLabels = false), partly.drawer(HOME_ID).grid)
    }

    /** A v1 file: each drawer has the one swipe on home that opens it; widget heights are in dp. */
    private fun v1(vararg drawers: JSONObject, iconSize: String = "Medium", showLabels: Boolean = true) = JSONObject()
        .put("v", 1)
        .put("columns", "Five")
        .put("iconSize", iconSize)
        .put("showLabels", showLabels)
        .put("drawers", JSONArray(drawers.toList()))
        .toString()

    private fun v1Drawer(id: String, gesture: Gesture?, vararg sections: JSONObject) = JSONObject()
        .put("id", id)
        .put("name", id.uppercase())
        .put("gesture", gesture?.name ?: JSONObject.NULL)
        .put("background", JSONObject().put("type", "dimmedWallpaper"))
        .put("sections", JSONArray(sections.toList()))

    private fun v1Widget(id: Int, heightDp: Int) = JSONObject().put("type", "widget").put("appWidgetId", id).put("heightDp", heightDp)

    private val search = JSONObject().put("type", "search")
    private val allApps = JSONObject().put("type", "allApps")

    @Test
    fun v1GesturesBecomeHomeGesturesAndReturnSwipes() {
        val s = parseSettings(
            v1(
                v1Drawer("apps", Gesture.SwipeUp, search, allApps),
                v1Drawer("d1", Gesture.SwipeLeft, allApps),
                v1Drawer("d2", null, search),
                // A second drawer on SwipeUp lost it in v1 too.
                v1Drawer("d3", Gesture.SwipeUp),
            ),
        )
        assertEquals(listOf(HOME_ID, "apps", "d1", "d2", "d3"), s.drawers.map { it.id })
        assertEquals(mapOf(Gesture.SwipeUp to "apps", Gesture.SwipeLeft to "d1"), s.drawer(HOME_ID).gestures)
        assertEquals(mapOf(Gesture.SwipeDown to HOME_ID), s.drawer("apps").gestures)
        assertEquals(mapOf(Gesture.SwipeRight to HOME_ID), s.drawer("d1").gestures)
        assertEquals(emptyMap<Gesture, String>(), s.drawer("d2").gestures)
        assertEquals(emptyMap<Gesture, String>(), s.drawer("d3").gestures)
        assertEquals("D1", s.drawer("d1").name)
        assertEquals(DrawerBackground.DimmedWallpaper, s.drawer("d1").background)
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), s.sections("apps"))
        val grid = DrawerGrid(IconSize.Medium, showLabels = true)
        assertEquals(List(5) { grid }, s.drawers.map { it.grid })
        assertEquals(DEFAULT_HOME.copy(gestures = s.drawer(HOME_ID).gestures, grid = grid), s.drawers[0])
    }

    @Test
    fun v1HeightsBecomeRowsThenUnits() {
        val s = parseSettings(v1(v1Drawer("apps", Gesture.SwipeUp, v1Widget(1, 160), v1Widget(2, 40), v1Widget(3, 300))))
        // Full width, the file's five columns: 2, 1 and 4 rows of 84.4 dp, row lines 0, 2, 3, 7 on units 0, 11, 16, 37.
        assertEquals(
            listOf(GridItem(Section.Widget(1), 0, 0, 24, 11), GridItem(Section.Widget(2), 0, 11, 24, 5), GridItem(Section.Widget(3), 0, 16, 24, 21)),
            s.drawer("apps").items,
        )
        // Rows follow the icon size and labels the file had: 160 dp is 3 rows of 64 dp without labels, 13 rows of 64.9 dp
        // on this screen, so 12 units.
        val small = parseSettings(v1(v1Drawer("apps", Gesture.SwipeUp, v1Widget(1, 160)), showLabels = false))
        assertEquals(12, small.widgetSize("apps", 1).second)
        assertEquals(DrawerGrid(IconSize.Medium, showLabels = false), small.drawer("apps").grid)
        assertEquals(DrawerGrid(IconSize.Medium, showLabels = false), small.drawer(HOME_ID).grid)
        // Large icons without labels: 200 dp is 3 rows of 72 dp, 11 rows of 76.7 dp here, so 14 units.
        val large = parseSettings(v1(v1Drawer("apps", Gesture.SwipeUp, v1Widget(1, 200)), iconSize = "Large", showLabels = false))
        assertEquals(14, large.widgetSize("apps", 1).second)
        assertEquals(DrawerGrid(IconSize.Large, showLabels = false), large.drawer("apps").grid)
    }

    @Test
    fun v1PinsBecomeHomeApps() {
        // Packed in the file's five columns, then a/A, at unit 5, overlaps b/B and moves just beside it.
        val s = parseSettings(v1(v1Drawer("apps", Gesture.SwipeUp, search, allApps)), pins = listOf("b/B", "a/A"))
        assertEquals(listOf(app("b/B", 0, 0), app("a/A", 6, 0)), s.drawer(HOME_ID).items)
    }

    @Test
    fun v1WithoutDrawersGetsDefaults() {
        val json = JSONObject().put("v", 1).put("iconSize", "Large").toString()
        val s = parseSettings(json, listOf("a/A"))
        val grid = DrawerGrid(iconSize = IconSize.Large)
        assertEquals(listOf(DEFAULT_HOME.copy(grid = grid, items = listOf(app("a/A", 0, 0))), DEFAULT_DRAWER.copy(grid = grid, items = s.drawer("apps").items)), s.drawers)
        // Nine rows of 93.8 dp (5.86 units): Search ends at unit 6, and All apps' 8 rows (750 dp) hold 8 rows of 92 dp,
        // 46 units, its place from unit 6 to the bottom.
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 6), GridItem(ALL_APPS_ITEM, 0, 6, 24, 46)), s.drawer("apps").items)
        assertEquals(8, s.appBox(ALL_APPS_BOX_ID)!!.rows)
    }

    @Test
    fun v1DefaultsMigrateToUnits() {
        val apps = v1Drawer("apps", Gesture.SwipeUp, search, allApps)
            .put("name", "Apps")
            .put("background", JSONObject().put("type", "theme"))
        // Search one old row (5.275 units) tall, All apps the 9 rows below, cut to the 47 units left.
        val units = listOf(GridItem(Section.Search, 0, 0, 24, 5), GridItem(ALL_APPS_ITEM, 0, 5, 24, 47))
        assertEquals(base.copy(drawers = listOf(base.drawers[0], base.drawers[1].copy(items = units))), parseSettings(v1(apps)))
    }

    // Pinned shortcuts.

    private val docs = Section.Shortcut("com.example.docs", "doc-1", "Docs")
    private val workDocs = Section.Shortcut("com.example.docs", "doc-1", "Docs", profile = 11L)

    /** Shortcut [s] at ([column], [row]), [width] by [height] units: a default grid's app size unless given. */
    private fun shortcut(s: Section.Shortcut, column: Int, row: Int, width: Int = 6, height: Int = 6) = GridItem(s, column, row, width, height)

    @Test
    fun v4RoundTripsShortcutsWithAndWithoutProfileBesideEveryOtherKind() {
        val s = rich().let { r ->
            r.copy(drawers = r.drawers.map { d ->
                if (d.id == HOME_ID) d.copy(items = d.items + shortcut(docs, 12, 10, 6, 5) + shortcut(workDocs, 18, 10, 6, 5)) else d
            })
        }
        val json = s.toJson()
        assertEquals(s, parseSettings(json))
        val items = JSONObject(json).getJSONArray("drawers").getJSONObject(0).getJSONArray("items")
        val personal = items.getJSONObject(3)
        assertEquals("shortcut", personal.getString("type"))
        assertEquals("com.example.docs", personal.getString("package"))
        assertEquals("doc-1", personal.getString("id"))
        assertEquals("Docs", personal.getString("label"))
        assertEquals(false, personal.has("profile"))
        assertEquals(11L, items.getJSONObject(4).getLong("profile"))
        assertEquals(SETTINGS_VERSION, JSONObject(json).getInt("v"))
    }

    @Test
    fun parseSkipsAShortcutMissingItsPackageIdOrLabel() {
        val root = JSONObject(base.toJson())
        fun shortcutJson(col: Int) = item("shortcut", col, 0).put("package", "p").put("id", "i").put("label", "L")
        root.getJSONArray("drawers").getJSONObject(0).put(
            "items",
            JSONArray()
                .put(shortcutJson(0).apply { remove("id") })
                .put(shortcutJson(1).apply { remove("package") })
                .put(shortcutJson(2).apply { remove("label") })
                .put(shortcutJson(3).put("w", 3).put("h", 2))
                // The same shortcut under another label is a repeat.
                .put(shortcutJson(0).put("row", 1).put("label", "Other")),
        )
        assertEquals(listOf(shortcut(Section.Shortcut("p", "i", "L"), 3, 0)), parseSettings(root.toString()).drawer(HOME_ID).items)
    }

    @Test
    fun addShortcutTakesTheFirstFreeCellBesideAWidget() {
        val s = base.addSection(HOME_ID, Section.Widget(1), 12, 12)!!
            .pinApp(HOME_ID, "a/A")!!.addShortcut(HOME_ID, docs)!!
        assertEquals(
            listOf(GridItem(Section.Widget(1), 0, 0, 12, 12), app("a/A", 12, 0), shortcut(docs, 18, 0)),
            s.drawer(HOME_ID).items,
        )
    }

    @Test
    fun addShortcutTakesTheCellOfAShortcutOfAnUninstalledApp() {
        // Widget over three rows, the last row shortcuts of apps that aren't installed: those cells look empty.
        val gone = (0..3).map { shortcut(Section.Shortcut("gone", "s$it", "S$it"), it * 6, 18) }
        val s = four.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, 18), *gone.toTypedArray())
        assertEquals(null, s.addShortcut(HOME_ID, docs, square))
        assertEquals(null, s.addShortcut(HOME_ID, docs, square, installed = setOf("gone/A")))
        // Only the work profile has the app: a personal shortcut of it isn't shown.
        assertEquals(shortcut(docs, 0, 18), s.addShortcut(HOME_ID, docs, square, installed = setOf("gone/A@11"))!!.drawer(HOME_ID).items.last())
    }

    @Test
    fun addShortcutIsNullOnAFullHome() {
        assertNull(four.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, 24)).addShortcut(HOME_ID, docs, square))
    }

    @Test
    fun addShortcutTwiceToOneDrawerIsUnchangedAndASecondDrawerGetsItToo() {
        val once = base.addShortcut(HOME_ID, docs)!!
        assertEquals(once, once.addShortcut(HOME_ID, docs))
        assertEquals(once, once.addShortcut(HOME_ID, docs.copy(label = "Renamed")))
        // Another profile's copy is another shortcut.
        assertEquals(listOf(docs, workDocs), once.addShortcut(HOME_ID, workDocs)!!.sections(HOME_ID))
        val both = roomy.addShortcut(HOME_ID, docs)!!.addShortcut("apps", docs)!!
        assertEquals(listOf(docs), both.sections(HOME_ID))
        assertEquals(docs, both.drawer("apps").items.last().section)
    }

    @Test
    fun heldShortcutsSpanDrawersAndDropARemovedOne() {
        val s = two().addShortcut(HOME_ID, docs)!!.addShortcut("d1", docs)!!.addShortcut("d1", workDocs)!!
        assertEquals(setOf(docs.key, workDocs.key), s.heldShortcuts())
        // Still held while another drawer has it.
        assertEquals(setOf(docs.key, workDocs.key), s.removeShortcut(HOME_ID, docs.key).heldShortcuts())
        val homeIndex = s.drawer(HOME_ID).items.indexOfFirst { it.section == docs }
        val gone = s.removeSection(HOME_ID, homeIndex).removeShortcut("d1", docs.key)
        assertEquals(setOf(workDocs.key), gone.heldShortcuts())
        assertEquals(emptySet<ShortcutKey>(), base.heldShortcuts())
    }

    private val groupSettings = LauncherSettings().addGroup("Games").setInGroup("g1", "a/b", true).setInGroup("g1", "c/d@10", true).renameGroup(WORK_ID, "Office")

    @Test
    fun v4RoundTripsGroups() {
        val renamed = groupSettings.renameGroup(PRIVATE_ID, "Secret")
        assertEquals(renamed, parseSettings(renamed.toJson()))
        assertEquals(listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID, RECENT_ID, NEW_ID, "g1", HIDDEN_ID), parseSettings(renamed.toJson()).groups.map { it.id })
        val saved = JSONObject(renamed.toJson()).getJSONArray("groups")
        assertEquals(7, saved.length())
        assertEquals(false, saved.getJSONObject(0).has("apps"))
        assertEquals(false, saved.getJSONObject(1).has("apps"))
        assertEquals(PRIVATE_ID, saved.getJSONObject(2).getString("id"))
        assertEquals("Secret", saved.getJSONObject(2).getString("name"))
        assertEquals(false, saved.getJSONObject(2).has("apps"))
        assertEquals(2, saved.getJSONObject(5).getJSONArray("apps").length())
    }

    @Test
    fun askBiometricsForWorkRoundTripsAndIsOffWhenAbsent() {
        val on = LauncherSettings().setAskBiometricsForWork(true)
        assertEquals(true, on.askBiometricsForWork)
        assertEquals(true, JSONObject(on.toJson()).getBoolean("askBiometricsForWork"))
        assertEquals(true, parseSettings(on.toJson()).askBiometricsForWork)
        assertEquals(false, parseSettings(on.setAskBiometricsForWork(false).toJson()).askBiometricsForWork)
        val absent = JSONObject(on.toJson()).apply { remove("askBiometricsForWork") }.toString()
        assertEquals(false, parseSettings(absent).askBiometricsForWork)
        assertEquals(false, LauncherSettings().askBiometricsForWork)
    }

    @Test
    fun pauseWorkOnLockRoundTripsAndIsOffWhenAbsent() {
        val on = base.setPauseWorkOnLock(true)
        assertEquals(true, on.pauseWorkOnLock)
        assertEquals(true, JSONObject(on.toJson()).getBoolean("pauseWorkOnLock"))
        assertEquals(true, parseSettings(on.toJson()).pauseWorkOnLock)
        assertEquals(false, parseSettings(on.setPauseWorkOnLock(false).toJson()).pauseWorkOnLock)
        val absent = JSONObject(on.toJson()).apply { remove("pauseWorkOnLock") }.toString()
        assertEquals(false, parseSettings(absent).pauseWorkOnLock)
    }

    @Test
    fun hidePrivateSpaceWhenLockedRoundTripsAndIsOffWhenAbsent() {
        val hidden = base.setHidePrivateSpaceWhenLocked(true)
        assertEquals(true, hidden.hidePrivateSpaceWhenLocked)
        assertEquals(true, JSONObject(hidden.toJson()).getBoolean("hidePrivateSpaceWhenLocked"))
        assertEquals(hidden, parseSettings(hidden.toJson()))
        assertEquals(false, parseSettings(hidden.setHidePrivateSpaceWhenLocked(false).toJson()).hidePrivateSpaceWhenLocked)
        val absent = JSONObject(hidden.toJson()).apply { remove("hidePrivateSpaceWhenLocked") }.toString()
        assertEquals(false, parseSettings(absent).hidePrivateSpaceWhenLocked)
    }

    @Test
    fun pinAppIgnoresAPrivateApp() {
        assertEquals(base, base.pinApp(HOME_ID, "bank/bank.Main@12", privateApp = true))
        assertEquals(base, base.pinApp("apps", "bank/bank.Main@12", privateApp = true))
    }

    @Test
    fun v4WithoutGroupsGivesTheDefaults() {
        val json = JSONObject(base.toJson()).apply { remove("groups") }.toString()
        assertEquals(DEFAULT_GROUPS, parseSettings(json).groups)
    }

    @Test
    fun groupsWithOnlyAnOwnGroupGetTheBuiltInsFirst() {
        val json = JSONObject(base.toJson()).put("groups", JSONArray().put(JSONObject().put("id", "g1").put("name", "Games").put("apps", JSONArray().put("a/b")))).toString()
        assertEquals(listOf(DEFAULT_GROUPS[0], DEFAULT_GROUPS[1], DEFAULT_GROUPS[2], DEFAULT_GROUPS[3], DEFAULT_GROUPS[4], AppGroup("g1", "Games", listOf("a/b")), DEFAULT_GROUPS[5]), parseSettings(json).groups)
    }

    @Test
    fun settingsSavedWithoutHiddenLoadWithAnEmptyHiddenLastAndBoxesUnchanged() {
        val groups = JSONArray().apply { DEFAULT_GROUPS.take(3).forEach { put(JSONObject().put("id", it.id).put("name", it.name)) } }
        val s = parseSettings(JSONObject(base.toJson()).put("groups", groups).toString())
        assertEquals(AppGroup(HIDDEN_ID, "Hidden"), s.groups.last())
        assertEquals(base.appBoxes, s.appBoxes)
    }

    @Test
    fun hiddenNameAndAppsRoundTrip() {
        val s = base.addGroup("Games").renameGroup(HIDDEN_ID, "Secret").setInGroup(HIDDEN_ID, "a/b", true).setInGroup(HIDDEN_ID, "c/d@10", true)
        val loaded = parseSettings(s.toJson())
        assertEquals(AppGroup(HIDDEN_ID, "Secret", listOf("a/b", "c/d@10")), loaded.groups.last())
        assertEquals(s, loaded)
    }

    @Test
    fun savedHiddenBeforeOwnGroupsLoadsLast() {
        val groups = JSONArray()
            .put(JSONObject().put("id", HIDDEN_ID).put("name", "Secret").put("apps", JSONArray().put("a/b")))
            .put(JSONObject().put("id", "g1").put("name", "Games"))
        val parsed = parseSettings(JSONObject(base.toJson()).put("groups", groups).toString()).groups
        assertEquals(listOf("personal", "work", "private", "recent", "new", "g1", HIDDEN_ID), parsed.map { it.id })
        assertEquals(AppGroup(HIDDEN_ID, "Secret", listOf("a/b")), parsed.last())
    }

    @Test
    fun selfFillingGroupsSaveNoApps() {
        val groups = JSONObject(base.toJson()).getJSONArray("groups")
        for (i in 0 until groups.length()) {
            val o = groups.getJSONObject(i)
            assertEquals(o.getString("id"), o.getString("id") != "hidden" && o.getString("id") != "g1", !o.has("apps"))
        }
    }

    @Test
    fun groupsDropDuplicateIdsBlankNamesAndRepeatedKeys() {
        val groups = JSONArray()
            .put(JSONObject().put("id", "g1").put("name", "Games").put("apps", JSONArray().put("a/b").put("a/b").put("c/d")))
            .put(JSONObject().put("id", "g1").put("name", "Again"))
            .put(JSONObject().put("id", "g2").put("name", "  "))
            .put(JSONObject().put("id", "work").put("name", "Office").put("apps", JSONArray().put("x/y")))
            .put(JSONObject().put("id", "private").put("name", "Vault").put("apps", JSONArray().put("x/y")))
        val parsed = parseSettings(JSONObject(base.toJson()).put("groups", groups).toString()).groups
        assertEquals(
            listOf(
                DEFAULT_GROUPS[0], AppGroup("work", "Office"), AppGroup("private", "Vault"), DEFAULT_GROUPS[3], DEFAULT_GROUPS[4],
                AppGroup("g1", "Games", listOf("a/b", "c/d")), DEFAULT_GROUPS[5],
            ),
            parsed,
        )
    }

    /**
     * A version 4 file: Home (Four columns, Large icons, no labels) with an app, All apps on Games and Tabs; Apps (Five
     * columns, Small icons) with Search, Tabs and All apps on Personal and Games.
     */
    private val v4 = """
        {"v": 4, "themeMode": "Dark",
         "groups": [{"id": "personal", "name": "Personal"}, {"id": "work", "name": "Work"}, {"id": "private", "name": "Private space"},
                    {"id": "g1", "name": "Games", "apps": ["a/A"]}, {"id": "hidden", "name": "Hidden", "apps": []}],
         "drawers": [
          {"id": "home", "name": "Home", "gestures": {"SwipeUp": "apps"}, "background": {"type": "theme"},
           "grid": {"columns": "Four", "rows": "Six", "iconSize": "Large", "showLabels": false}, "listGroups": ["g1"],
           "items": [{"type": "app", "key": "a/A", "col": 0, "row": 0, "w": 1, "h": 1}, {"type": "allApps", "col": 0, "row": 1, "w": 4, "h": 4},
                     {"type": "tabs", "col": 0, "row": 5, "w": 4, "h": 1}]},
          {"id": "apps", "name": "Apps", "gestures": {"SwipeDown": "home"}, "background": {"type": "theme"},
           "grid": {"columns": "Five", "rows": "Auto", "iconSize": "Small", "showLabels": true}, "listGroups": ["personal", "g1"],
           "items": [{"type": "search", "col": 0, "row": 0, "w": 5, "h": 1}, {"type": "tabs", "col": 1, "row": 1, "w": 2, "h": 2},
                     {"type": "allApps", "col": 0, "row": 3, "w": 5, "h": 5}]}]}
    """

    @Test
    fun v4AllAppsBecomesTheBuiltInBoxAtTheSameCellsWithoutTabsAndWithTheDefaultGroups() {
        val s = parseSettings(v4)
        // Home: 4 columns and 6 rows of 140.7 dp (8.8 units); a/A is a Large app without labels, 6 × 5 units.
        assertEquals(listOf(GridItem(Section.App("a/A"), 0, 0, 6, 5), GridItem(ALL_APPS_ITEM, 0, 9, 24, 35)), s.drawer(HOME_ID).items)
        // Apps: 5 columns and 11 rows of 76.7 dp (4.8 units). All apps' 5 rows (14 to 38) keep their 24 units: undocked,
        // it shows the rows they fit.
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 5), GridItem(ALL_APPS_ITEM, 0, 14, 24, 24)), s.drawer("apps").items)
        // One box, the built-in one: default groups, no tabs, the look of Home's grid (the first drawer holding All apps),
        // and the rows of 72 dp its tallest place, 4 rows of 140.7 dp on Home, holds.
        assertEquals(listOf(ALL_APPS_BOX.copy(look = AppBoxLook(AppBoxStyle.Bare, IconSize.Large, showLabels = false), rows = 7)), s.appBoxes)
        assertEquals(AppBoxKind.List(listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID), false), s.appBoxes[0].kind)
        assertEquals(ThemeMode.Dark, s.themeMode)
        assertEquals("Games", s.groups[5].name)
        // Saved again it is the current version and reads back the same.
        assertEquals(SETTINGS_VERSION, JSONObject(s.toJson()).getInt("v"))
        assertEquals(s, parseSettings(s.toJson()))
    }

    @Test
    fun v4BoxLookComesFromTheFirstDrawerHoldingAllApps() {
        val root = JSONObject(v4)
        root.getJSONArray("drawers").getJSONObject(0).getJSONArray("items").remove(1)
        assertEquals(AppBoxLook(AppBoxStyle.Bare, IconSize.Small, showLabels = true), parseSettings(root.toString()).appBoxes.single().look)
        root.getJSONArray("drawers").getJSONObject(1).getJSONArray("items").remove(2)
        assertEquals(AppBoxLook(), parseSettings(root.toString()).appBoxes.single().look)
    }

    @Test
    fun v3AllAppsBecomesTheBuiltInBox() {
        val drawer = JSONObject().put("id", "apps").put("name", "Apps")
            .put("grid", JSONObject().put("columns", "Four").put("iconSize", "Small").put("showLabels", false))
            .put("listGroups", JSONArray().put("work"))
            .put("sections", JSONArray().put(JSONObject().put("type", "search")).put(JSONObject().put("type", "allApps")))
        val s = parseSettings(JSONObject().put("v", 3).put("drawers", JSONArray().put(drawer)).toString())
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), s.sections("apps"))
        // 14 rows of 56 dp below Search: more than a box shows.
        assertEquals(listOf(ALL_APPS_BOX.copy(look = AppBoxLook(AppBoxStyle.Bare, IconSize.Small, showLabels = false), rows = MAX_BOX_ROWS)), s.appBoxes)
    }

    /** [base] with Games holding a/A, a list box on Home, a free grid on Games below Apps' grid, and a box docked on Apps. */
    private fun boxes(): LauncherSettings = base.addGroup("Games").setInGroup("g1", "a/A", true)
        .addAppBox("Work list", AppBoxKind.List(listOf(WORK_ID, "g1"), showAsTabs = true))
        .addAppBox("Games", AppBoxKind.FreeGrid("g1", mapOf("a/A" to Cell(2, 1), "b/B" to Cell(0, 3))))
        .addAppBox("Dock", AppBoxKind.List(listOf(PERSONAL_ID), false))
        .setBoxLook("b2", AppBoxLook(AppBoxStyle.Card, IconSize.Small, showLabels = false, showTitle = true))
        .renameAppBox(ALL_APPS_BOX_ID, "Everything")
        .placeAppBox(HOME_ID, "b1")!!
        .let { it.copy(drawers = it.drawers.map { d -> if (d.id == "apps") d.copy(items = d.items + GridItem(Section.AppBox("b2"), 0, 60, 24, 12)) else d }) }
        .setDock("b3", DockEdge.Bottom).setDockOn("b3", "apps", true).setBoxRows("b3", 2)

    @Test
    fun aSavedTitledCardStyleReadsAsACardWithATitle() {
        val root = JSONObject(boxes().toJson())
        val looks = root.getJSONArray("appBoxes").let { a -> (0 until a.length()).map { a.getJSONObject(it).getJSONObject("look") } }
        looks.forEach { it.put("style", "TitledCard").remove("showTitle") }
        val look = parseSettings(root.toString()).appBox("b2")!!.look
        assertEquals(AppBoxStyle.Card, look.style)
        assertEquals(true, look.showTitle)
    }

    @Test
    fun aBareBoxWithATitleRoundTripsAndAMissingShowTitleReadsFalse() {
        val s = boxes().setBoxLook("b2", AppBoxLook(AppBoxStyle.Bare, showTitle = true))
        assertEquals(s, parseSettings(s.toJson()))
        assertEquals(true, parseSettings(s.toJson()).appBox("b2")!!.look.showTitle)
        val root = JSONObject(s.toJson())
        val looks = root.getJSONArray("appBoxes").let { a -> (0 until a.length()).map { a.getJSONObject(it).getJSONObject("look") } }
        looks.forEach { it.remove("showTitle") }
        assertEquals(false, parseSettings(root.toString()).appBox("b2")!!.look.showTitle)
    }

    @Test
    fun aBoxTitleRoundTripsAMissingOneReadsBlankAndABlankOneIsNotWritten() {
        val s = boxes().setBoxTitle("b2", "Tools")
        assertEquals(s, parseSettings(s.toJson()))
        assertEquals("Tools", parseSettings(s.toJson()).appBox("b2")!!.title)
        val blank = boxes().setBoxTitle("b2", "")
        val boxesJson = JSONObject(blank.toJson()).getJSONArray("appBoxes")
        (0 until boxesJson.length()).forEach { assertEquals(false, boxesJson.getJSONObject(it).has("title")) }
        assertEquals("", parseSettings(blank.toJson()).appBox("b2")!!.title)
        val root = JSONObject(s.toJson())
        val arr = root.getJSONArray("appBoxes")
        (0 until arr.length()).forEach { arr.getJSONObject(it).remove("title") }
        assertEquals("", parseSettings(root.toString()).appBox("b2")!!.title)
    }

    @Test
    fun anOpaqueCardRoundTripsAndAMissingOpaqueReadsFalse() {
        val s = boxes().setBoxLook("b2", AppBoxLook(AppBoxStyle.Card, opaque = true))
        assertEquals(s, parseSettings(s.toJson()))
        assertEquals(true, parseSettings(s.toJson()).appBox("b2")!!.look.opaque)
        val root = JSONObject(s.toJson())
        val looks = root.getJSONArray("appBoxes").let { a -> (0 until a.length()).map { a.getJSONObject(it).getJSONObject("look") } }
        looks.forEach { it.remove("opaque") }
        assertEquals(false, parseSettings(root.toString()).appBox("b2")!!.look.opaque)
    }

    @Test
    fun aBoxsColumnsRoundTripAndMissingOrUnknownReadAsAuto() {
        val s = boxes().setBoxLook("b2", AppBoxLook(columns = BoxColumns.Five))
        assertEquals(BoxColumns.Five, parseSettings(s.toJson()).appBox("b2")!!.look.columns)
        assertEquals(s, parseSettings(s.toJson()))
        val root = JSONObject(s.toJson())
        val looks = root.getJSONArray("appBoxes").let { a -> (0 until a.length()).map { a.getJSONObject(it).getJSONObject("look") } }
        looks.forEach { it.remove("columns") }
        assertEquals(BoxColumns.Auto, parseSettings(root.toString()).appBox("b2")!!.look.columns)
        looks.forEach { it.put("columns", "Nine") }
        assertEquals(BoxColumns.Auto, parseSettings(root.toString()).appBox("b2")!!.look.columns)
    }

    @Test
    fun aBoxsScrollRoundTripsAndMissingReadsAsAuto() {
        BoxScroll.entries.forEach { sc ->
            val s = boxes().setBoxLook("b2", AppBoxLook(scroll = sc))
            assertEquals(sc, parseSettings(s.toJson()).appBox("b2")!!.look.scroll)
            assertEquals(s, parseSettings(s.toJson()))
        }
        val root = JSONObject(boxes().setBoxLook("b2", AppBoxLook(scroll = BoxScroll.Horizontal)).toJson())
        val looks = root.getJSONArray("appBoxes").let { a -> (0 until a.length()).map { a.getJSONObject(it).getJSONObject("look") } }
        looks.forEach { it.remove("scroll") }
        assertEquals(BoxScroll.Auto, parseSettings(root.toString()).appBox("b2")!!.look.scroll)
    }

    @Test
    fun v5RoundTripsBoxes() {
        val s = boxes()
        assertEquals(listOf(ALL_APPS_BOX_ID, "b1", "b2", "b3"), s.appBoxes.map { it.id })
        assertEquals(DockEdge.Bottom, s.appBoxes[3].dock)
        assertEquals(listOf("apps"), s.appBoxes[3].dockOn)
        assertEquals(2, s.appBoxes[3].rows)
        assertEquals(2, JSONObject(s.toJson()).getJSONArray("appBoxes").getJSONObject(3).getInt("rows"))
        assertEquals(true, s.drawer(HOME_ID).items.any { it.section == Section.AppBox("b1") })
        val json = JSONObject(s.toJson())
        assertEquals(SETTINGS_VERSION, json.getInt("v"))
        assertEquals(4, json.getJSONArray("appBoxes").length())
        assertEquals(s, parseSettings(s.toJson()))
    }

    @Test
    fun v5DropsItemsOfUnknownAndDockedBoxesAndRepeats() {
        val root = JSONObject(boxes().toJson())
        val items = root.getJSONArray("drawers").getJSONObject(0).getJSONArray("items")
        items.put(JSONObject().put("type", "appBox").put("box", "nope").put("col", 0).put("row", 5).put("w", 1).put("h", 1))
        items.put(JSONObject().put("type", "appBox").put("box", "b3").put("col", 0).put("row", 6).put("w", 1).put("h", 1))
        items.put(JSONObject().put("type", "appBox").put("box", "b1").put("col", 0).put("row", 7).put("w", 1).put("h", 1))
        assertEquals(boxes(), parseSettings(root.toString()))
    }

    @Test
    fun v5RecreatesAMissingBuiltInBoxFirstAndKeepsItAList() {
        val root = JSONObject(boxes().toJson())
        val saved = root.getJSONArray("appBoxes")
        root.put("appBoxes", JSONArray((1 until saved.length()).map { saved.getJSONObject(it) }))
        val s = parseSettings(root.toString())
        assertEquals(listOf(ALL_APPS_BOX_ID, "b1", "b2", "b3"), s.appBoxes.map { it.id })
        assertEquals(ALL_APPS_BOX, s.appBoxes[0])
        root.remove("appBoxes")
        assertEquals(listOf(ALL_APPS_BOX), parseSettings(root.toString()).appBoxes)
        // A built-in box saved as a free grid comes back as the default list.
        val grid = JSONObject(boxes().toJson())
        grid.getJSONArray("appBoxes").getJSONObject(0).put("kind", JSONObject().put("type", "freeGrid"))
        assertEquals(ALL_APPS_BOX.kind, parseSettings(grid.toString()).appBoxes[0].kind)
    }

    @Test
    fun v5BoxFieldsAreChecked() {
        val root = JSONObject(boxes().toJson())
        val saved = root.getJSONArray("appBoxes")
        saved.getJSONObject(1).getJSONObject("kind").put("groups", JSONArray(listOf("nope")))
        saved.getJSONObject(2).getJSONObject("kind").put("group", HIDDEN_ID)
        saved.getJSONObject(3).put("dockOn", JSONArray(listOf("apps", "nowhere", "apps"))).put("rows", 0)
        saved.getJSONObject(2).put("rows", 13)
        saved.getJSONObject(3).getJSONObject("look").put("style", "Glass")
        saved.put(JSONObject().put("id", "b1").put("name", "Again").put("kind", JSONObject().put("type", "list")))
        saved.put(JSONObject().put("id", "b9").put("name", " ").put("kind", JSONObject().put("type", "list")))
        saved.put(JSONObject().put("id", "b8").put("name", "Odd").put("kind", JSONObject().put("type", "pile")))
        val s = parseSettings(root.toString())
        assertEquals(listOf(ALL_APPS_BOX_ID, "b1", "b2", "b3"), s.appBoxes.map { it.id })
        assertEquals(AppBoxKind.List(DEFAULT_LIST_GROUPS, true), s.appBoxes[1].kind)
        assertEquals(null, (s.appBoxes[2].kind as AppBoxKind.FreeGrid).groupId)
        assertEquals(listOf("apps"), s.appBoxes[3].dockOn)
        assertEquals(1, s.appBoxes[3].rows)
        assertEquals(MAX_BOX_ROWS, s.appBoxes[2].rows)
        assertEquals(AppBoxStyle.Bare, s.appBoxes[3].look.style)
    }

    private fun withGroups(groups: JSONArray) = parseSettings(JSONObject(base.toJson()).put("groups", groups).toString())

    @Test
    fun dynamicGroupsRoundTripWithRenamedBuiltInsAndChangedRules() {
        val s = base.addGroup("Games").addDynamicGroup("Often").renameGroup(RECENT_ID, "Lately").renameGroup(NEW_ID, "Fresh")
            .setDynamicRule(RECENT_ID, DynamicRule(AppOrder.MostUsed, AppOrder.NameZA, 12, listOf(PERSONAL_ID, "g1")))
            .setDynamicRule(NEW_ID, DynamicRule(AppOrder.OldestInstalled, AppOrder.LeastUsed, 30, listOf(WORK_ID)))
            .setDynamicRule("g2", DynamicRule(AppOrder.LeastRecentlyUsed, AppOrder.NewestInstalled, 1, listOf("g1")))
        assertEquals(s, parseSettings(s.toJson()))
        val saved = JSONObject(s.toJson()).getJSONArray("groups")
        val often = (0 until saved.length()).map { saved.getJSONObject(it) }.first { it.getString("id") == "g2" }
        assertEquals(false, often.has("apps"))
        assertEquals("LeastRecentlyUsed", often.getJSONObject("dynamic").getString("pick"))
        assertEquals("NewestInstalled", often.getJSONObject("dynamic").getString("show"))
        assertEquals(1, often.getJSONObject("dynamic").getInt("max"))
        assertEquals(listOf("g1"), (0 until 1).flatMap { i -> often.getJSONObject("dynamic").getJSONArray("sources").let { a -> (0 until a.length()).map { a.getString(it) } } })
        assertEquals(SETTINGS_VERSION, JSONObject(s.toJson()).getInt("v"))
    }

    @Test
    fun settingsWithoutRecentAndNewGetBothBackAfterPrivateSpace() {
        val groups = JSONArray()
            .put(JSONObject().put("id", "g1").put("name", "Games").put("apps", JSONArray().put("a/b")))
            .put(JSONObject().put("id", HIDDEN_ID).put("name", "Hidden"))
        assertEquals(
            listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID, RECENT_ID, NEW_ID, "g1", HIDDEN_ID),
            withGroups(groups).groups.map { it.id },
        )
        assertEquals(DEFAULT_GROUPS.subList(3, 5), withGroups(groups).groups.subList(3, 5))
    }

    @Test
    fun aSavedBuiltInWithoutARuleGetsItsDefaultRuleBack() {
        val groups = JSONArray().put(JSONObject().put("id", NEW_ID).put("name", "Fresh").put("apps", JSONArray().put("a/b")))
        val loaded = withGroups(groups).groups.first { it.id == NEW_ID }
        assertEquals(AppGroup(NEW_ID, "Fresh", dynamic = DEFAULT_GROUPS[4].dynamic), loaded)
    }

    @Test
    fun badOrderNamesOutOfRangeMaxAndUnknownSourcesAreCleaned() {
        fun dynamic(pick: String, show: String, max: Int, vararg sources: String) = JSONObject().put("pick", pick).put("show", show).put("max", max)
            .put("sources", JSONArray(sources.toList()))
        val groups = JSONArray()
            .put(JSONObject().put("id", RECENT_ID).put("name", "Recent").put("dynamic", dynamic("Bogus", "NameZA", 0, "work", "nope", "g1")))
            .put(JSONObject().put("id", "g1").put("name", "Games").put("apps", JSONArray().put("a/b")))
            .put(JSONObject().put("id", "g2").put("name", "Often").put("apps", JSONArray().put("a/b")).put("dynamic", dynamic("x", "MostUsed", 99, "g1", NEW_ID, "g2")))
            .put(JSONObject().put("id", "g3").put("name", "Empty").put("dynamic", dynamic("NameAZ", "NameAZ", 5, "nope")))
            .put(JSONObject().put("id", NEW_ID).put("name", "New").put("dynamic", dynamic("", "Zzz", -3)))
        val loaded = withGroups(groups).groups.associateBy { it.id }
        // An unknown order falls back to the built-in's own or RecentlyUsed; the rest is cleaned; no apps are kept.
        assertEquals(DynamicRule(AppOrder.RecentlyUsed, AppOrder.NameZA, 1, listOf(WORK_ID, "g1")), loaded.getValue(RECENT_ID).dynamic)
        assertEquals(DynamicRule(AppOrder.RecentlyUsed, AppOrder.MostUsed, 30, listOf("g1")), loaded.getValue("g2").dynamic)
        assertEquals(emptyList<String>(), loaded.getValue("g2").apps)
        assertEquals(DEFAULT_DYNAMIC_SOURCES, loaded.getValue("g3").dynamic!!.sources)
        assertEquals(DynamicRule(AppOrder.NewestInstalled, AppOrder.NewestInstalled, 1, DEFAULT_DYNAMIC_SOURCES), loaded.getValue(NEW_ID).dynamic)
        assertEquals(listOf("a/b"), loaded.getValue("g1").apps)
    }

    @Test
    fun aFreeGridBoxOnADynamicGroupLoadsWithNone() {
        val s = base.addDynamicGroup("Often").addAppBox("Grid", AppBoxKind.List(listOf(PERSONAL_ID), false))
        val json = JSONObject(s.toJson())
        json.getJSONArray("appBoxes").getJSONObject(1).put("kind", JSONObject().put("type", "freeGrid").put("group", "g1"))
        assertEquals(AppBoxKind.FreeGrid(null, emptyMap()), parseSettings(json.toString()).appBoxes[1].kind)
    }

    @Test
    fun setSearchTapSetsClearsAndIgnoresBadTargets() {
        val s = base.setSearchTap(HOME_ID, "apps")
        assertEquals("apps", s.drawer(HOME_ID).searchTap)
        assertNull(s.setSearchTap(HOME_ID, null).drawer(HOME_ID).searchTap)
        assertEquals(s, s.setSearchTap(HOME_ID, HOME_ID))
        assertEquals(s, s.setSearchTap(HOME_ID, "nowhere"))
        assertNull(base.setSearchTap(HOME_ID, "nowhere").drawer(HOME_ID).searchTap)
    }

    @Test
    fun removeDrawerClearsSearchTapsPointingAtIt() {
        val s = two().setSearchTap(HOME_ID, "d1").setSearchTap("apps", HOME_ID)
        val after = s.removeDrawer("d1")
        assertNull(after.drawer(HOME_ID).searchTap)
        assertEquals(HOME_ID, after.drawer("apps").searchTap)
    }

    @Test
    fun searchTapRoundTripsAndIsOnlyWrittenWhenSet() {
        val s = base.setSearchTap(HOME_ID, "apps")
        val json = JSONObject(s.toJson()).getJSONArray("drawers")
        assertEquals("apps", json.getJSONObject(0).getString("searchTap"))
        assertEquals(false, json.getJSONObject(1).has("searchTap"))
        val parsed = parseSettings(s.toJson())
        assertEquals(s, parsed)
        assertNull(parsed.drawer("apps").searchTap)
    }

    @Test
    fun parseDropsSelfAndUnknownSearchTaps() {
        val root = JSONObject(base.toJson())
        val drawers = root.getJSONArray("drawers")
        drawers.getJSONObject(0).put("searchTap", HOME_ID)
        drawers.getJSONObject(1).put("searchTap", "nowhere")
        val parsed = parseSettings(root.toString())
        assertNull(parsed.drawer(HOME_ID).searchTap)
        assertNull(parsed.drawer("apps").searchTap)
    }

    private val kagi = SearchConfig(SearchEngine.Custom, "https://kagi.com/search?q=%s")

    private val ddgImages = "https://duckduckgo.com/?q=%s&ia=images"

    @Test
    fun searchOfGivesTheDrawersConfigOrTheDefaults() {
        val s = base.updateSearch(HOME_ID) { kagi }
        assertEquals(kagi, s.searchOf(HOME_ID))
        assertEquals(SearchConfig(), s.searchOf("apps"))
        assertEquals(SearchConfig(), s.searchOf("nowhere"))
    }

    @Test
    fun updateSearchEditsOnlyThatDrawerAndIgnoresAnUnknownOne() {
        val s = base.updateSearch("apps") { it.copy(engine = SearchEngine.Bing) }
        assertEquals(SearchConfig(engine = SearchEngine.Bing), s.searchOf("apps"))
        assertEquals(SearchConfig(), s.searchOf(HOME_ID))
        assertEquals(base, base.updateSearch("nowhere") { kagi })
    }

    @Test
    fun copySearchCopiesEngineUrlAndTargetsAndIgnoresSameOrUnknownIds() {
        val source = kagi.addSearchTarget("DDG", ddgImages, "img").setSearchTargetEnabled("maps", false)
        val s = base.updateSearch(HOME_ID) { source }
        val copied = s.copySearch(HOME_ID, "apps")
        assertEquals(source, copied.searchOf("apps"))
        assertEquals(source, copied.searchOf(HOME_ID))
        assertEquals(s, s.copySearch(HOME_ID, HOME_ID))
        assertEquals(s, s.copySearch("nowhere", "apps"))
        assertEquals(s, s.copySearch(HOME_ID, "nowhere"))
    }

    @Test
    fun aSearchLookRoundTripsAndCopies() {
        val look = SearchLook(SearchFill.Opaque, showIcon = false, showHint = false)
        val s = base.updateSearch("apps") { it.copy(look = look) }
        assertEquals(look, parseSettings(s.toJson()).searchOf("apps").look)
        assertEquals(look, s.copySearch("apps", HOME_ID).searchOf(HOME_ID).look)
    }

    @Test
    fun aMissingLookOrUnknownFillParsesToDefaults() {
        val json = JSONObject(base.toJson())
        val drawers = json.getJSONArray("drawers")
        for (i in 0 until drawers.length()) drawers.getJSONObject(i).getJSONObject("search").remove("look")
        assertEquals(SearchLook(), parseSettings(json.toString()).searchOf("apps").look)
        for (i in 0 until drawers.length()) drawers.getJSONObject(i).getJSONObject("search").put("look", JSONObject().put("fill", "Glass").put("showIcon", false))
        assertEquals(SearchLook(null, showIcon = false, showHint = true), parseSettings(json.toString()).searchOf("apps").look)
    }

    @Test
    fun opaqueOnFollowsTheBackgroundUnlessFillIsSet() {
        assertTrue(SearchLook().opaqueOn(DrawerBackground.Theme))
        assertFalse(SearchLook().opaqueOn(DrawerBackground.Wallpaper))
        assertFalse(SearchLook(SearchFill.Translucent).opaqueOn(DrawerBackground.Theme))
        assertTrue(SearchLook(SearchFill.Opaque).opaqueOn(DrawerBackground.Wallpaper))
    }

    @Test
    fun searchBarsListsOnlyDrawersHoldingSearchInOrder() {
        assertEquals(listOf("apps"), base.searchBars().map { it.id })
        val s = base.addDrawer("Two", 4, 8).addDrawer("Three", 4, 8).removeSection("d1", 0)
        assertEquals(listOf("apps", "d2"), s.searchBars().map { it.id })
        val withHome = s.addSection(HOME_ID, Section.Search, 4, 1)!!
        assertEquals(listOf(HOME_ID, "apps", "d2"), withHome.searchBars().map { it.id })
    }

    @Test
    fun addDrawerAndAddingSearchKeepTheDefaultsEvenWhenHomeHasACustomEngine() {
        val s = base.updateSearch(HOME_ID) { kagi }.addDrawer("Two", 4, 8)
        assertEquals(SearchConfig(), s.searchOf("d1"))
        assertEquals(kagi, s.addSection(HOME_ID, Section.Search, 4, 1)!!.searchOf(HOME_ID))
    }

    @Test
    fun toJsonWritesTheSearchOnEachDrawerOnly() {
        val root = JSONObject(base.updateSearch("apps") { kagi }.toJson())
        assertEquals(7, root.getInt("v"))
        listOf("searchEngine", "customSearchUrl", "searchTargets").forEach { assertFalse(it, root.has(it)) }
        val search = root.getJSONArray("drawers").getJSONObject(1).getJSONObject("search")
        assertEquals("Custom", search.getString("engine"))
        assertEquals(kagi.customUrl, search.getString("customUrl"))
        assertEquals(listOf("youtube", "maps", "play", "wikipedia"), search.getJSONArray("targets").let { t -> (0 until t.length()).map { t.getJSONObject(it).getString("id") } })
        assertEquals("Google", root.getJSONArray("drawers").getJSONObject(0).getJSONObject("search").getString("engine"))
    }

    @Test
    fun v6RoundTripKeepsDifferentSearchPerDrawer() {
        val s = base
            .updateSearch(HOME_ID) { kagi.addSearchTarget("DDG", ddgImages, "img").setSearchTargetEnabled("maps", false).moveSearchTarget("play", -2) }
            .updateSearch("apps") { SearchConfig(SearchEngine.DuckDuckGo).setSearchTargetEnabled("youtube", false) }
        val parsed = parseSettings(s.toJson())
        assertEquals(s.searchOf(HOME_ID), parsed.searchOf(HOME_ID))
        assertEquals(s.searchOf("apps"), parsed.searchOf("apps"))
        assertEquals(s, parsed)
    }

    @Test
    fun v6SearchFallsBackFieldByField() {
        val root = JSONObject(base.updateSearch(HOME_ID) { kagi }.updateSearch("apps") { kagi }.toJson())
        val drawers = root.getJSONArray("drawers")
        drawers.getJSONObject(0).getJSONObject("search").put("engine", "Ecosia").remove("targets")
        drawers.getJSONObject(1).remove("search")
        val parsed = parseSettings(root.toString())
        assertEquals(SearchConfig(customUrl = kagi.customUrl), parsed.searchOf(HOME_ID))
        assertEquals(SearchConfig(), parsed.searchOf("apps"))
    }

    @Test
    fun v5TopLevelSearchGoesOntoEveryDrawer() {
        val custom = SearchTarget("custom-1", "DDG", ddgImages, "img")
        val json = v5SettingsJson(two()) {
            put("searchEngine", "DuckDuckGo")
            put("customSearchUrl", "https://kagi.com/search?q=%s")
            put("searchTargets", JSONArray((defaultSearchTargets() + custom).map { it.json() }))
        }
        val expected = SearchConfig(SearchEngine.DuckDuckGo, "https://kagi.com/search?q=%s", defaultSearchTargets() + custom)
        val parsed = parseSettings(json)
        assertEquals(listOf(expected, expected, expected), parsed.drawers.map { it.search })
        assertEquals(7, JSONObject(parsed.toJson()).getInt("v"))
        assertEquals(parsed, parseSettings(parsed.toJson()))
    }

    @Test
    fun v5WithoutSearchKeysGivesTheDefaultsOnEveryDrawer() {
        val parsed = parseSettings(v5SettingsJson(two()))
        assertEquals(listOf(SearchConfig(), SearchConfig(), SearchConfig()), parsed.drawers.map { it.search })
        val unknown = parseSettings(v5SettingsJson(two()) { put("searchEngine", "Ecosia") })
        assertEquals(List(3) { SearchConfig() }, unknown.drawers.map { it.search })
    }

    @Test
    fun isValidSearchUrlNeedsSchemeHostAndPlaceholder() {
        assertEquals(true, isValidSearchUrl("https://example.com/search?q=%s"))
        assertEquals(true, isValidSearchUrl(" HTTP://example.com/?q=%s "))
        assertEquals(false, isValidSearchUrl("https://example.com"))
        assertEquals(false, isValidSearchUrl("ftp://example.com/?q=%s"))
        assertEquals(false, isValidSearchUrl("https:///?q=%s"))
        assertEquals(false, isValidSearchUrl(""))
    }

    @Test
    fun parsingCleansSearchTargets() {
        fun t(id: String, name: String, url: String, kw: String) = JSONObject().put("id", id).put("name", name).put("url", url).put("keyword", kw).put("enabled", true)
        val array = JSONArray()
            .put(t("a", "A", ddgImages, "x"))
            .put(t("", "B", ddgImages, "b"))
            .put(t("c", " ", ddgImages, "c"))
            .put(t("d", "D", "https://nohost", "d"))
            .put(t("a", "Dup", ddgImages, "z"))
            .put(t("e", "E", ddgImages, "X"))
            .put(t("f", "F", ddgImages, "no good"))
        val root = JSONObject(LauncherSettings().toJson())
        root.getJSONArray("drawers").getJSONObject(1).getJSONObject("search").put("targets", array)
        val parsed = parseSettings(root.toString()).searchOf("apps").targets
        assertEquals(listOf("a", "e", "f"), parsed.map { it.id })
        assertEquals(listOf("x", "", ""), parsed.map { it.keyword })
        val v5 = parseSettings(v5SettingsJson(LauncherSettings()) { put("searchTargets", array) }).searchOf(HOME_ID).targets
        assertEquals(parsed, v5)
    }

    @Test
    fun idleGroupsSurviveSaveAndLoadAndAreWrittenOnlyWhenSet() {
        val plain = LauncherSettings()
        val box = { json: String -> JSONObject(json).getJSONArray("appBoxes").getJSONObject(0).getJSONObject("kind") }
        assertFalse(box(plain.toJson()).has("idle"))
        val s = plain.setBoxIdleGroups(ALL_APPS_BOX_ID, listOf(NEW_ID, RECENT_ID))
        assertEquals(listOf(NEW_ID, RECENT_ID), (parseSettings(s.toJson()).appBoxes[0].kind as AppBoxKind.List).idleGroups)
        assertEquals(s, parseSettings(s.toJson()))
        assertEquals(JSONArray(listOf(NEW_ID, RECENT_ID)).toString(), box(s.toJson()).getJSONArray("idle").toString())
        val json = JSONObject(s.toJson())
        json.getJSONArray("appBoxes").getJSONObject(0).getJSONObject("kind").put("idle", JSONArray(listOf(RECENT_ID, "nope", RECENT_ID, HIDDEN_ID)))
        assertEquals(listOf(RECENT_ID, HIDDEN_ID), (parseSettings(json.toString()).appBoxes[0].kind as AppBoxKind.List).idleGroups)
        json.getJSONArray("appBoxes").getJSONObject(0).getJSONObject("kind").remove("idle")
        assertEquals(emptyList<String>(), (parseSettings(json.toString()).appBoxes[0].kind as AppBoxKind.List).idleGroups)
    }

    @Test
    fun aListBoxSavedBeforeBoxesHadTheirOwnOrderLoadsInTheOrderItShowedThen() {
        val json = JSONObject(LauncherSettings().toJson())
        assertEquals(7, json.getInt("v"))
        val kind = json.getJSONArray("appBoxes").getJSONObject(0).getJSONObject("kind")
        kind.put("groups", JSONArray(listOf(HIDDEN_ID, PERSONAL_ID, RECENT_ID))).put("idle", JSONArray(listOf(HIDDEN_ID, PERSONAL_ID, RECENT_ID)))
        kind.remove("ordered")
        val old = parseSettings(json.toString()).appBoxes[0].kind as AppBoxKind.List
        assertEquals(listOf(RECENT_ID, PERSONAL_ID, HIDDEN_ID), old.groups)
        assertEquals(listOf(RECENT_ID, PERSONAL_ID, HIDDEN_ID), old.idleGroups)
        kind.put("ordered", true)
        val saved = parseSettings(json.toString()).appBoxes[0].kind as AppBoxKind.List
        assertEquals(listOf(HIDDEN_ID, PERSONAL_ID, RECENT_ID), saved.groups)
        assertEquals(listOf(HIDDEN_ID, PERSONAL_ID, RECENT_ID), saved.idleGroups)
    }

    @Test
    fun aListBoxKeepsItsOwnOrderThroughSaveAndLoad() {
        val s = LauncherSettings().setBoxGroups(ALL_APPS_BOX_ID, listOf(WORK_ID, PERSONAL_ID)).setBoxIdleGroups(ALL_APPS_BOX_ID, listOf(HIDDEN_ID, RECENT_ID))
        val loaded = parseSettings(s.toJson())
        assertEquals(listOf(WORK_ID, PERSONAL_ID), (loaded.appBoxes[0].kind as AppBoxKind.List).groups)
        assertEquals(listOf(HIDDEN_ID, RECENT_ID), (loaded.appBoxes[0].kind as AppBoxKind.List).idleGroups)
        assertEquals(s, loaded)
    }

    /**
     * A v6 file: Home on 5 columns and 7 rows with apps, a 2×2 widget, a titled list box 3 rows tall, Search and a
     * keyboard layout; Apps with Search and All apps, and a box docked at its bottom 2 rows tall; a box on no drawer.
     */
    private val v6 = """
        {"v": 6,
         "drawers": [
          {"id": "home", "name": "Home", "gestures": {"SwipeUp": "apps"}, "background": {"type": "theme"},
           "grid": {"columns": "Five", "rows": "Seven", "iconSize": "Medium", "showLabels": true},
           "items": [{"type": "app", "key": "a/A", "col": 0, "row": 0, "w": 1, "h": 1},
                     {"type": "widget", "appWidgetId": 3, "col": 2, "row": 0, "w": 2, "h": 2},
                     {"type": "app", "key": "b/B", "col": 1, "row": 0, "w": 1, "h": 1},
                     {"type": "app", "key": "c/C", "col": 4, "row": 0, "w": 1, "h": 1},
                     {"type": "app", "key": "d/D", "col": 0, "row": 1, "w": 1, "h": 1},
                     {"type": "appBox", "box": "b1", "col": 0, "row": 2, "w": 5, "h": 3},
                     {"type": "search", "col": 0, "row": 5, "w": 5, "h": 1}],
           "keyboard": [{"type": "search", "col": 0, "row": 0, "w": 5, "h": 1}, {"type": "app", "key": "a/A", "col": 0, "row": 1, "w": 1, "h": 1}]},
          {"id": "apps", "name": "Apps", "gestures": {"SwipeDown": "home"}, "background": {"type": "theme"},
           "grid": {"columns": "Auto", "rows": "Auto", "iconSize": "Medium", "showLabels": true},
           "items": [{"type": "search", "col": 0, "row": 0, "w": 4, "h": 1}, {"type": "appBox", "box": "allApps", "col": 0, "row": 1, "w": 4, "h": 7}]}],
         "appBoxes": [
          {"id": "allApps", "name": "All apps", "kind": {"type": "list", "groups": ["personal", "work", "private"], "tabs": false},
           "look": {"style": "Bare", "showTitle": false, "iconSize": "Medium", "showLabels": true}, "dockRows": 1, "dockOn": []},
          {"id": "b1", "name": "Titled", "kind": {"type": "list", "groups": ["personal"], "tabs": false},
           "look": {"style": "Bare", "showTitle": true, "iconSize": "Medium", "showLabels": true}, "dockRows": 1, "dockOn": []},
          {"id": "b2", "name": "Dock", "kind": {"type": "list", "groups": ["personal"], "tabs": false},
           "look": {"style": "Bare", "iconSize": "Medium", "showLabels": true}, "dock": "Bottom", "dockRows": 2, "dockOn": ["apps"]},
          {"id": "b3", "name": "Spare", "kind": {"type": "freeGrid"}, "dockRows": 5, "dockOn": []}]}
    """

    /** Whether no two of [items] share a unit. */
    private fun noOverlaps(items: List<GridItem>): Boolean = items.indices.all { i ->
        (0 until i).none { j ->
            val a = items[i]
            val b = items[j]
            a.column < b.column + b.width && b.column < a.column + a.width && a.row < b.row + b.height && b.row < a.row + a.height
        }
    }

    @Test
    fun v6LoadsAsV7WithItsCellsInUnits() {
        val s = parseSettings(v6)
        // Home's 5 columns of 79 dp and 7 rows of 120.6 dp: column lines 0 to 5 fall on units 0, 5, 10, 15, 20, 25 and
        // row lines 0 to 6 on 0, 8, 15, 23, 30, 38, 45.
        assertEquals(
            listOf(
                app("a/A", 0, 0),
                GridItem(Section.Widget(3), 10, 0, 10, 15),
                // b/B at unit 5 overlaps a/A and c/C at 20 ends past the 24 columns: both take the first free places,
                // below Search.
                app("b/B", 0, 45),
                app("c/C", 6, 45),
                app("d/D", 0, 8),
                // Full width, 3 old rows (unit 15 to 38), already taller than the box's 18-unit minimum.
                GridItem(Section.AppBox("b1"), 0, 15, 24, 23),
                GridItem(Section.Search, 0, 38, 24, 7),
            ),
            s.drawer(HOME_ID).items,
        )
        assertTrue(noOverlaps(s.drawer(HOME_ID).items))
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 8), app("a/A", 0, 8)), s.drawer(HOME_ID).keyboard)
        // The titled box's 361.7 dp less its 28 dp title hold 3 rows of 84 dp.
        assertEquals(3, s.appBox("b1")!!.rows)
        // A box on no drawer gets 3 rows, whatever its docked rows were.
        assertEquals(3, s.appBox("b3")!!.rows)
        // Saved again it is the current version and reads back the same.
        assertEquals(SETTINGS_VERSION, settingsVersion(s.toJson()))
        assertEquals(s, parseSettings(s.toJson()))
    }

    @Test
    fun v6SearchIsAtLeastFourUnitsTall() {
        // Eight rows on a 400 dp tall screen are 48 dp, 3 units each: Search, one of them, grows to its least height.
        val root = JSONObject(v6)
        root.getJSONArray("drawers").getJSONObject(0).getJSONObject("grid").put("rows", "Eight")
        val s = parseSettings(root.toString(), screen = ScreenDp(411, 400))
        assertEquals(GridItem(Section.Search, 0, 15, 24, SEARCH_MIN_UNITS), s.drawer(HOME_ID).items.first { it.section == Section.Search })
        assertEquals(GridItem(Section.Search, 0, 0, 24, SEARCH_MIN_UNITS), s.drawer(HOME_ID).keyboard!!.first())
    }

    @Test
    fun v6DockedBoxsRowsAreItsDockedRowsAndTheDrawerAreaLeavesTheDock() {
        val s = parseSettings(v6)
        val dock = s.appBox("b2")!!
        assertEquals(DockEdge.Bottom, dock.dock)
        assertEquals(2, dock.rows)
        // Apps' old area less the dock's 168 dp then: 8 old rows of 84.5 dp. Docked now in whole units, 176 dp, it
        // leaves (860 − 176 − 16) / 16 = 41 unit rows. All apps' 7 rows (591.5 dp) hold 7 rows of 84 dp, 37 units from
        // unit 5, cut to the 36 down to the dock.
        assertEquals(24 to 41, s.gridSizeOf("apps"))
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 5), GridItem(ALL_APPS_ITEM, 0, 5, 24, 36)), s.drawer("apps").items)
        assertEquals(7, s.appBox(ALL_APPS_BOX_ID)!!.rows)
    }

    @Test
    fun v6TabbedListLosesTheRowItsTabsTookAndACardItsGap() {
        val root = JSONObject(v6)
        val b1 = root.getJSONArray("appBoxes").getJSONObject(1)
        b1.getJSONObject("kind").put("tabs", true)
        // 361.7 dp less the title and an 84 dp row for the tabs hold 2 rows.
        assertEquals(2, parseSettings(root.toString()).appBox("b1")!!.rows)
        b1.getJSONObject("look").put("style", "Card")
        // Less the Card's 8 dp gap too: 241.7 dp, still 2 rows.
        assertEquals(2, parseSettings(root.toString()).appBox("b1")!!.rows)
        // Without the title and tabs, 3 old rows hold 4 rows of 84 dp, less the gap.
        b1.getJSONObject("kind").put("tabs", false)
        b1.getJSONObject("look").put("showTitle", false)
        assertEquals(4, parseSettings(root.toString()).appBox("b1")!!.rows)
        // One old row (unit 15 to 23) of a titled tabbed list keeps 1 row, and the box grows to its minimum: the title,
        // the 48 dp strip and a row of 84 dp, 10 units.
        b1.getJSONObject("kind").put("tabs", true)
        b1.getJSONObject("look").put("style", "Bare").put("showTitle", true)
        root.getJSONArray("drawers").getJSONObject(0).getJSONArray("items").getJSONObject(5).put("h", 1)
        val small = parseSettings(root.toString())
        assertEquals(1, small.appBox("b1")!!.rows)
        assertEquals(GridItem(Section.AppBox("b1"), 0, 15, 24, 10), small.drawer(HOME_ID).items[5])
    }

    private fun cell(section: Section, col: Int, row: Int, w: Int = 1, h: Int = 1) = GridItem(section, col, row, w, h)

    private val kbItems = listOf(
        cell(Section.Search, 0, 0, 4),
        cell(Section.App("a/A"), 0, 1, 6, 6),
        cell(Section.Widget(7), 0, 2, 2, 2),
        cell(Section.Widget(7), 2, 2, 2, 2),
        cell(Section.Widget(8), 0, 4, 4, 1),
    )
    private val kbEntries = listOf(
        cell(Section.Search, 0, 3, 4),
        cell(Section.Widget(7), 0, 0, 2, 2),
        cell(Section.Widget(7), 2, 0, 2, 2),
        cell(Section.App("a/A"), 3, 3, 6, 6),
    )

    private fun kbSettings(keyboard: List<GridItem>? = kbEntries, items: List<GridItem> = kbItems) =
        base.copy(drawers = base.drawers + DrawerConfig("kb", "Kb", emptyMap(), DrawerBackground.Theme, items, keyboard = keyboard))

    @Test
    fun keyboardLayoutSurvivesTheJsonRoundTripAndIsOptional() {
        val with = kbSettings()
        assertEquals(kbEntries, parseSettings(with.toJson()).drawer("kb").keyboard)
        assertEquals(with, parseSettings(with.toJson()))
        val without = kbSettings(null)
        assertFalse(without.toJson().contains("\"keyboard\""))
        val old = JSONObject(with.toJson())
        old.getJSONArray("drawers").getJSONObject(2).remove("keyboard")
        assertNull(parseSettings(old.toString()).drawer("kb").keyboard)
        assertEquals(SETTINGS_VERSION, 7)
    }

    @Test
    fun keyboardPairsMatchRepeatedWidgetsByOccurrenceAndIgnoreStaleEntries() {
        val stale = kbEntries + cell(Section.App("gone/G"), 0, 0) + cell(Section.Widget(7), 0, 9, 1, 1)
        val pairs = kbSettings(stale).drawer("kb").keyboardPairs()
        assertEquals(kbItems, pairs.map { it.first })
        assertEquals(
            listOf(kbEntries[0], kbEntries[3], kbEntries[1], kbEntries[2], null),
            pairs.map { it.second },
        )
        assertEquals(kbItems.map { null }, kbSettings(null).drawer("kb").keyboardPairs().map { it.second })
    }

    @Test
    fun setKeyboardLayoutSavesNullWithoutSearchAndDropsUnmatchedEntries() {
        val s = kbSettings(null)
        val stale = kbEntries + cell(Section.App("gone/G"), 0, 0)
        assertEquals(kbEntries, s.setKeyboardLayout("kb", stale).drawer("kb").keyboard)
        assertNull(s.setKeyboardLayout("kb", kbEntries.drop(1)).drawer("kb").keyboard)
        assertNull(kbSettings().setKeyboardLayout("kb", null).drawer("kb").keyboard)
        val noSearch = kbSettings(null, kbItems.drop(1))
        assertNull(noSearch.setKeyboardLayout("kb", kbEntries).drawer("kb").keyboard)
        assertEquals(s, s.setKeyboardLayout("x", kbEntries))
    }

    @Test
    fun removingAnItemDropsItsKeyboardEntry() {
        val s = kbSettings()
        assertEquals(kbEntries - kbEntries[3], s.unpinApp("kb", "a/A").drawer("kb").keyboard)
        assertEquals(kbEntries - kbEntries[3], s.removeAppEverywhere("a/A").drawer("kb").keyboard)
        assertEquals(kbEntries - kbEntries[1], s.removeSection("kb", 2).drawer("kb").keyboard)
        assertNull(s.removeSection("kb", 0).drawer("kb").keyboard)
        val sc = Section.Shortcut("p", "id", "Label", null)
        val withShortcut = kbSettings(kbEntries + cell(sc, 1, 3), kbItems + cell(sc, 1, 5))
        assertEquals(kbEntries, withShortcut.removeShortcut("kb", sc.key).drawer("kb").keyboard)
        assertEquals(kbItems, withShortcut.removeShortcut("kb", sc.key).drawer("kb").items)
    }

    @Test
    fun setWidgetSizeResizesTheKeyboardEntryToo() {
        val s = kbSettings().setWidgetSize("kb", 7, 3, 2)
        val kb = s.drawer("kb").keyboard!!
        assertEquals(listOf(2 to 3, 2 to 3), kb.filter { it.section == Section.Widget(7) }.map { it.width to it.height })
        assertEquals(cell(Section.Widget(7), 0, 0, 2, 3), kb[1])
        assertEquals(kbEntries[0], kb[0])
    }

    private val sw = cell(Section.SearchWith, 0, 1, 4, 2)
    private val qr = cell(Section.QuickResults, 0, 5, 4, 1)
    private val searchScreen = listOf(kbEntries[0], kbEntries[3], sw, qr)

    @Test
    fun searchOnlyItemsRoundTripKeepCellsAndSizes() {
        val s = kbSettings(searchScreen)
        val parsed = parseSettings(s.toJson())
        assertEquals(searchScreen, parsed.drawer("kb").keyboard)
        assertEquals(s, parsed)
        assertEquals(kbItems, parsed.drawer("kb").items)
    }

    @Test
    fun setKeyboardLayoutKeepsTheFirstEntryOfEachSearchOnlySection() {
        val s = kbSettings(null)
        val second = cell(Section.SearchWith, 1, 9, 2, 2)
        assertEquals(listOf(kbEntries[0], sw), s.setKeyboardLayout("kb", listOf(kbEntries[0], sw, second)).drawer("kb").keyboard)
        assertEquals(searchScreen, s.setKeyboardLayout("kb", searchScreen).drawer("kb").keyboard)
        assertEquals(listOf(kbEntries[0], qr), s.setKeyboardLayout("kb", listOf(kbEntries[0], qr, cell(Section.QuickResults, 2, 2))).drawer("kb").keyboard)
    }

    @Test
    fun searchOnlyItemsSurviveKeepingItemsAndLeaveWithTheLayout() {
        val s = kbSettings(searchScreen)
        assertEquals(listOf(sw, qr), s.unpinApp("kb", "a/A").drawer("kb").searchOnlyItems())
        assertEquals(listOf(kbEntries[0], sw, qr), s.unpinApp("kb", "a/A").drawer("kb").keyboard)
        assertEquals(emptyList<GridItem>(), s.setKeyboardLayout("kb", null).drawer("kb").searchOnlyItems())
    }

    @Test
    fun searchOnlyItemsListsBothInLayoutOrder() {
        assertEquals(listOf(sw, qr), kbSettings(searchScreen).drawer("kb").searchOnlyItems())
        assertEquals(listOf(qr, sw), kbSettings(listOf(kbEntries[0], qr, sw)).drawer("kb").searchOnlyItems())
        assertEquals(emptyList<GridItem>(), kbSettings(null).drawer("kb").searchOnlyItems())
        assertEquals(emptyList<GridItem>(), kbSettings().drawer("kb").searchOnlyItems())
    }

    @Test
    fun addSectionIgnoresSearchOnlySections() {
        val s = kbSettings(searchScreen)
        assertEquals(s, s.addSection("kb", Section.SearchWith, 4, 2))
        assertEquals(s, s.addSection("kb", Section.QuickResults, 4, 1))
    }

    private val boxEntry = cell(Section.AppBox("b1"), 1, 6, 8, 4)

    /** The kb drawer with a box "b1" (undocked, in no item) and [keyboard]. */
    private fun boxKbSettings(keyboard: List<GridItem>?) =
        kbSettings(keyboard).let { s -> s.addAppBox("Box", AppBoxKind.List(listOf(PERSONAL_ID), false)).let { it.copy(drawers = s.drawers) } }

    @Test
    fun searchOnlyBoxEntryIsKeptOncePerBoxAndListedInLayoutOrder() {
        val dup = cell(Section.AppBox("b1"), 0, 0, 2, 2)
        val s = boxKbSettings(null)
        val layout = listOf(kbEntries[0], sw, boxEntry)
        assertEquals(layout, s.setKeyboardLayout("kb", layout).drawer("kb").keyboard)
        assertEquals(listOf(sw, boxEntry), s.setKeyboardLayout("kb", layout).drawer("kb").searchOnlyItems())
        assertEquals(listOf(kbEntries[0], boxEntry), s.setKeyboardLayout("kb", listOf(kbEntries[0], boxEntry, dup)).drawer("kb").keyboard)
        val stale = cell(Section.App("gone/G"), 0, 0)
        assertEquals(listOf(kbEntries[0], boxEntry), s.setKeyboardLayout("kb", listOf(kbEntries[0], stale, boxEntry)).drawer("kb").keyboard)
    }

    @Test
    fun searchOnlyBoxRoundTripsAndUnknownOrDockedBoxesAreDroppedOnParse() {
        val layout = listOf(kbEntries[0], boxEntry)
        val s = boxKbSettings(layout)
        val parsed = parseSettings(s.toJson())
        assertEquals(layout, parsed.drawer("kb").keyboard)
        assertEquals(s, parsed)
        val noBox = kbSettings(layout)
        assertEquals(listOf(kbEntries[0]), parseSettings(noBox.toJson()).drawer("kb").keyboard)
        val docked = s.copy(appBoxes = s.appBoxes.map { if (it.id == "b1") it.copy(dock = DockEdge.Top) else it })
        assertEquals(listOf(kbEntries[0]), parseSettings(docked.toJson()).drawer("kb").keyboard)
    }

    @Test
    fun removingABoxItemTakesItsMatchedEntryAndKeepingItemsKeepsSearchOnlyBoxes() {
        val item = cell(Section.AppBox("b1"), 0, 6, 8, 4)
        val both = boxKbSettings(listOf(kbEntries[0], boxEntry)).let { s ->
            s.copy(drawers = s.drawers.map { if (it.id == "kb") it.copy(items = kbItems + item) else it })
        }
        assertEquals(listOf(kbEntries[0], boxEntry), both.drawer("kb").keyboard)
        assertEquals(emptyList<GridItem>(), both.drawer("kb").searchOnlyItems())
        assertEquals(listOf(kbEntries[0]), both.removeSection("kb", kbItems.size).drawer("kb").keyboard)
        val only = boxKbSettings(listOf(kbEntries[0], kbEntries[3], boxEntry))
        assertEquals(listOf(kbEntries[0], boxEntry), only.unpinApp("kb", "a/A").drawer("kb").keyboard)
    }

    @Test
    fun addingASearchOnlyBoxToTheItemsMakesItOneItemOnBothLayouts() {
        val s = boxKbSettings(listOf(kbEntries[0], boxEntry))
        assertEquals(listOf(boxEntry), s.drawer("kb").searchOnlyItems())
        val added = s.addSection("kb", Section.AppBox("b1"), 8, 4)!!
        assertEquals(true, added.drawer("kb").items.any { it.section == Section.AppBox("b1") })
        assertEquals(emptyList<GridItem>(), added.drawer("kb").searchOnlyItems())
        assertEquals(listOf(kbEntries[0], boxEntry), added.drawer("kb").keyboard)
    }

    @Test
    fun withStyleRoundTripsDefaultsToIconsAndIsCopied() {
        val list = SearchConfig(withStyle = SearchWithStyle.List)
        val s = base.updateSearch(HOME_ID) { list }
        assertEquals(list, parseSettings(s.toJson()).searchOf(HOME_ID))
        assertEquals(list, s.copySearch(HOME_ID, "apps").searchOf("apps"))
        val root = JSONObject(s.toJson())
        val search = root.getJSONArray("drawers").getJSONObject(0).getJSONObject("search")
        search.remove("withStyle")
        assertEquals(SearchWithStyle.Icons, parseSettings(root.toString()).searchOf(HOME_ID).withStyle)
        search.put("withStyle", "Grid")
        assertEquals(SearchWithStyle.Icons, parseSettings(root.toString()).searchOf(HOME_ID).withStyle)
    }

    private fun quickRoundTrips(quick: QuickResultsConfig) {
        val s = base.updateSearch(HOME_ID) { it.copy(quick = quick) }
        assertEquals(quick, parseSettings(s.toJson()).searchOf(HOME_ID).quick)
        assertEquals(quick, s.copySearch(HOME_ID, "apps").searchOf("apps").quick)
    }

    @Test
    fun quickCalculatorOffRoundTrips() = quickRoundTrips(QuickResultsConfig(calculator = false))

    @Test
    fun quickShortcutsOffRoundTrips() = quickRoundTrips(QuickResultsConfig(shortcuts = false))

    @Test
    fun quickSettingsOffRoundTrips() = quickRoundTrips(QuickResultsConfig(settings = false))

    @Test
    fun quickShortcutsOffAppsRoundTripAndCopy() = quickRoundTrips(QuickResultsConfig(shortcutsOff = setOf("a/b", "c/d@10")))

    @Test
    fun aQuickObjectWithoutShortcutsOffParsesToNone() {
        val root = JSONObject(base.updateSearch(HOME_ID) { it.copy(quick = QuickResultsConfig(shortcutsOff = setOf("a/b"))) }.toJson())
        val quick = root.getJSONArray("drawers").getJSONObject(0).getJSONObject("search").getJSONObject("quick")
        quick.remove("shortcutsOff")
        assertEquals(emptySet<String>(), parseSettings(root.toString()).searchOf(HOME_ID).quick.shortcutsOff)
        quick.put("shortcutsOff", org.json.JSONArray().put("a/b").put(5).put(JSONObject()))
        assertEquals(setOf("a/b"), parseSettings(root.toString()).searchOf(HOME_ID).quick.shortcutsOff)
    }

    @Test
    fun copySearchCopiesShortcutsOff() {
        val s = base.updateSearch(HOME_ID) { it.copy(quick = QuickResultsConfig(shortcutsOff = setOf("a/b"))) }
        assertEquals(setOf("a/b"), s.copySearch(HOME_ID, "apps").searchOf("apps").quick.shortcutsOff)
    }

    @Test
    fun aSearchWithoutTheQuickKeyParsesAllOn() {
        val root = JSONObject(base.updateSearch(HOME_ID) { it.copy(quick = QuickResultsConfig(false, false, false)) }.toJson())
        root.getJSONArray("drawers").getJSONObject(0).getJSONObject("search").remove("quick")
        assertEquals(QuickResultsConfig(), parseSettings(root.toString()).searchOf(HOME_ID).quick)
    }

    private val fullLook = ItemLook(showTitle = true, style = AppBoxStyle.Card, opaque = true, scroll = BoxScroll.Horizontal, snap = ScrollSnap.Item)

    private fun barLookRoundTrip(look: ItemLook) =
        parseSettings(base.updateSearch(HOME_ID) { it.copy(barLook = look) }.toJson()).searchOf(HOME_ID).barLook

    @Test
    fun aBoxSnapRoundTrips() {
        for (snap in listOf(ScrollSnap.Item, ScrollSnap.Free)) {
            val box = ALL_APPS_BOX.copy(look = AppBoxLook(snap = snap))
            assertEquals(snap, parseSettings(base.copy(appBoxes = listOf(box)).toJson()).appBoxes.single().look.snap)
        }
    }

    @Test
    fun anItemLookShowTitleRoundTrips() = assertEquals(ItemLook(showTitle = true), barLookRoundTrip(ItemLook(showTitle = true)))

    @Test
    fun anItemLookStyleRoundTrips() = assertEquals(ItemLook(style = AppBoxStyle.Card), barLookRoundTrip(ItemLook(style = AppBoxStyle.Card)))

    @Test
    fun anItemLookOpaqueRoundTrips() = assertEquals(ItemLook(opaque = true), barLookRoundTrip(ItemLook(opaque = true)))

    @Test
    fun anItemLookScrollRoundTrips() = assertEquals(ItemLook(scroll = BoxScroll.Horizontal), barLookRoundTrip(ItemLook(scroll = BoxScroll.Horizontal)))

    @Test
    fun anItemLookSnapRoundTrips() = assertEquals(ItemLook(snap = ScrollSnap.Item), barLookRoundTrip(ItemLook(snap = ScrollSnap.Item)))

    @Test
    fun theWithLookRoundTripsWithoutTouchingTheOthers() {
        val back = parseSettings(base.updateSearch(HOME_ID) { it.copy(withLook = fullLook) }.toJson()).searchOf(HOME_ID)
        assertEquals(fullLook, back.withLook)
        assertEquals(ItemLook(), back.barLook)
        assertEquals(ItemLook(), back.quickLook)
    }

    @Test
    fun theQuickLookRoundTripsWithoutTouchingTheOthers() {
        val back = parseSettings(base.updateSearch(HOME_ID) { it.copy(quickLook = fullLook) }.toJson()).searchOf(HOME_ID)
        assertEquals(fullLook, back.quickLook)
        assertEquals(ItemLook(), back.barLook)
        assertEquals(ItemLook(), back.withLook)
    }

    @Test
    fun aWidgetLookRoundTrips() {
        val s = base.addSection(HOME_ID, Section.Widget(1), 12, 12)!!.setWidgetLook(1, fullLook)
        val back = parseSettings(s.toJson())
        assertEquals(fullLook, back.widgetLook(1))
        assertEquals(mapOf(1 to fullLook), back.widgetLooks)
        assertEquals(ItemLook(), back.widgetLook(2))
    }

    @Test
    fun settingsWithoutTheLookKeysGetTheirDefaults() {
        val s = base.copy(appBoxes = listOf(ALL_APPS_BOX.copy(look = AppBoxLook(snap = ScrollSnap.Free))))
            .updateSearch(HOME_ID) { it.copy(barLook = fullLook, withLook = fullLook, quickLook = fullLook) }
            .addSection(HOME_ID, Section.Widget(1), 12, 12)!!.setWidgetLook(1, fullLook)
        val root = JSONObject(s.toJson())
        root.remove("widgetLooks")
        root.getJSONArray("appBoxes").getJSONObject(0).getJSONObject("look").remove("snap")
        val search = root.getJSONArray("drawers").getJSONObject(0).getJSONObject("search")
        listOf("barLook", "withLook", "quickLook").forEach { search.remove(it) }
        val back = parseSettings(root.toString())
        assertEquals(ScrollSnap.Page, back.appBoxes.single().look.snap)
        assertEquals(ItemLook(), back.searchOf(HOME_ID).barLook)
        assertEquals(ItemLook(), back.searchOf(HOME_ID).withLook)
        assertEquals(ItemLook(), back.searchOf(HOME_ID).quickLook)
        assertEquals(emptyMap<Int, ItemLook>(), back.widgetLooks)
    }

    @Test
    fun aLookForAnUnplacedWidgetIsNotSaved() {
        val s = base.addSection(HOME_ID, Section.Widget(1), 12, 12)!!.setWidgetLook(1, fullLook).setWidgetLook(99, fullLook)
        assertEquals(mapOf(1 to fullLook), parseSettings(s.toJson()).widgetLooks)
    }

    @Test
    fun copySearchCopiesTheQuickLook() {
        val s = base.updateSearch(HOME_ID) { it.copy(quickLook = fullLook) }.copySearch(HOME_ID, "apps")
        assertEquals(fullLook, s.searchOf("apps").quickLook)
    }

    /** [kbSettings] plus box b1 as JSON whose drawer kb also has a "tapped" array: its keyboard entries and [extra], as an old Tapped layout was saved. */
    private fun jsonWithTapped(vararg extra: JSONObject): JSONObject {
        val root = JSONObject(kbSettings().addAppBox("Box", AppBoxKind.List(listOf(PERSONAL_ID), false)).toJson())
        val kb = kbOf(root)
        val tapped = JSONArray(kb.getJSONArray("keyboard").toString())
        extra.forEach { tapped.put(it) }
        kb.put("tapped", tapped)
        return root
    }

    private fun kbOf(root: JSONObject) = root.getJSONArray("drawers").let { ds -> (0 until ds.length()).map { ds.getJSONObject(it) } }.first { it.getString("id") == "kb" }

    private fun boxEntryJson(id: String) = JSONObject().put("type", "appBox").put("box", id).put("col", 0).put("row", 8).put("w", 8).put("h", 4)

    @Test
    fun settingsSavedWithATappedLayoutLoadAndSaveWithoutIt() {
        val withTapped = jsonWithTapped(boxEntryJson("b1"))
        val without = JSONObject(withTapped.toString()).also { kbOf(it).remove("tapped") }
        val loaded = parseSettings(withTapped.toString())
        val expected = parseSettings(without.toString()).drawer("kb")
        assertFalse(kbOf(JSONObject(loaded.toJson())).has("tapped"))
        assertEquals(expected.items, loaded.drawer("kb").items)
        assertEquals(expected.keyboard, loaded.drawer("kb").keyboard)
        assertEquals(kbEntries, loaded.drawer("kb").keyboard)
    }

    @Test
    fun aBoxOnlyAnOldTappedLayoutHeldIsHeldByNoDrawer() {
        val root = jsonWithTapped(boxEntryJson("b1"))
        val s = parseSettings(root.toString())
        assertTrue(s.appBoxes.any { it.id == "b1" })
        assertFalse(s.drawer("kb").holdsBox("b1"))
        assertFalse(s.drawers.any { it.holdsBox("b1") })
    }

    /** The Searching layout [ruled] gives Apps: All apps above Quick results above Search. */
    private val ruledKeyboard = listOf(
        GridItem(Section.Search, 0, 44, 24, 4), GridItem(ALL_APPS_ITEM, 0, 0, 24, 40), GridItem(Section.QuickResults, 0, 40, 24, 4),
    )

    /** [base] with [ruledKeyboard] on Apps, and keyboard rules on both its layouts. */
    private fun ruled() = base.setKeyboardLayout("apps", ruledKeyboard)
        .setKeyboardRule("apps", false, 0, KeyboardRule.Stay, null)
        .setKeyboardRule("apps", false, 1, KeyboardRule.Shrink, 2)
        .setKeyboardRule("apps", true, 1, KeyboardRule.Hide, 3)
        .setKeyboardRule("apps", true, 2, KeyboardRule.Shrink, null)

    @Test
    fun keyboardRulesSurviveTheJsonRoundTripAndAreOptional() {
        val s = ruled()
        val apps = s.drawer("apps")
        assertEquals(listOf(KeyboardRule.Stay to null, KeyboardRule.Shrink to 2), apps.items.map { it.keyboardRule to it.minRows })
        assertEquals(listOf(null to null, KeyboardRule.Hide to 3, KeyboardRule.Shrink to null), apps.keyboard!!.map { it.keyboardRule to it.minRows })
        val parsed = parseSettings(s.toJson())
        assertEquals(apps, parsed.drawer("apps"))
        assertEquals(s, parsed)
        // Without a rule or minRows neither is saved.
        assertFalse(base.setKeyboardLayout("apps", ruledKeyboard).toJson().contains("\"kb\""))
        assertFalse(base.setKeyboardLayout("apps", ruledKeyboard).toJson().contains("\"minRows\""))
    }

    @Test
    fun anUnknownOrUnofferedRuleAndMinRowsBelowOneOrOffABoxLoadAsNull() {
        val root = JSONObject(ruled().toJson())
        val apps = root.getJSONArray("drawers").getJSONObject(1)
        apps.getJSONArray("items").getJSONObject(0).put("kb", "Hide").put("minRows", 2)
        apps.getJSONArray("items").getJSONObject(1).put("kb", "Sideways").put("minRows", 0)
        apps.getJSONArray("keyboard").getJSONObject(0).put("kb", "Shrink")
        apps.getJSONArray("keyboard").getJSONObject(1).put("minRows", -1)
        val home = root.getJSONArray("drawers").getJSONObject(0)
        home.put("items", JSONArray().put(JSONObject().put("type", "widget").put("appWidgetId", 1).put("col", 0).put("row", 0).put("w", 4).put("h", 4).put("kb", "Shrink")))
        val s = parseSettings(root.toString())
        // Search is offered no Hide or Shrink and has no minRows; All apps knows no Sideways and keeps no 0 or -1 rows.
        assertEquals(listOf(null to null, null to null), s.drawer("apps").items.map { it.keyboardRule to it.minRows })
        assertEquals(listOf(null to null, KeyboardRule.Hide to null, KeyboardRule.Shrink to null), s.drawer("apps").keyboard!!.map { it.keyboardRule to it.minRows })
        // A widget is offered no Shrink.
        assertEquals(GridItem(Section.Widget(1), 0, 0, 4, 4), s.drawer(HOME_ID).items.single())
    }

    @Test
    fun setKeyboardRuleSetsExactlyThatEntryOfNormalOrSearching() {
        val s = base.setKeyboardLayout("apps", ruledKeyboard)
        val apps = s.drawer("apps")
        val normal = s.setKeyboardRule("apps", false, 1, KeyboardRule.Shrink, 2).drawer("apps")
        assertEquals(listOf(apps.items[0], apps.items[1].copy(keyboardRule = KeyboardRule.Shrink, minRows = 2)), normal.items)
        assertEquals(apps.keyboard, normal.keyboard)
        val searching = s.setKeyboardRule("apps", true, 2, KeyboardRule.Hide, null).drawer("apps")
        assertEquals(apps.items, searching.items)
        assertEquals(listOf(ruledKeyboard[0], ruledKeyboard[1], ruledKeyboard[2].copy(keyboardRule = KeyboardRule.Hide)), searching.keyboard)
        // Null goes back to the default.
        assertEquals(s, s.setKeyboardRule("apps", false, 1, KeyboardRule.Shrink, 2).setKeyboardRule("apps", false, 1, null, null))
        // minRows only on an app box, from 1.
        assertNull(s.setKeyboardRule("apps", false, 0, KeyboardRule.Stay, 2).drawer("apps").items[0].minRows)
        assertNull(s.setKeyboardRule("apps", false, 1, KeyboardRule.Shrink, 0).drawer("apps").items[1].minRows)
        // A rule not offered, an entry that isn't there and an unknown drawer change nothing.
        assertEquals(s, s.setKeyboardRule("apps", false, 0, KeyboardRule.Shrink, null))
        assertEquals(s, s.setKeyboardRule("apps", false, 2, KeyboardRule.Stay, null))
        assertEquals(s, s.setKeyboardRule("nowhere", false, 0, KeyboardRule.Stay, null))
        assertEquals(base, base.setKeyboardRule("apps", true, 0, KeyboardRule.Stay, null))
    }

    @Test
    fun keyboardRulesSurviveSetGrid() {
        // Small apps are 5 × 5 units, large ones 6 × 6.
        val box = GridItem(ALL_APPS_ITEM, 5, 4, 19, 10, KeyboardRule.Shrink, 2)
        val s = base.setGrid(HOME_ID, DrawerGrid(IconSize.Small))
            .withHomeItems(GridItem(Section.Search, 0, 0, 24, 4, KeyboardRule.Stay), GridItem(Section.App("a/A"), 0, 4, 5, 5, KeyboardRule.Hide), box)
            .setKeyboardLayout(
                HOME_ID,
                listOf(GridItem(Section.App("a/A"), 0, 0, 5, 5, KeyboardRule.MoveUp), box.copy(row = 0, keyboardRule = KeyboardRule.Hide, minRows = 3), GridItem(Section.Search, 0, 20, 24, 4)),
            )
        val large = s.setGrid(HOME_ID, DrawerGrid(IconSize.Large), square).drawer(HOME_ID)
        // a/A grows over the box's first column, which moves to the nearest place below it.
        assertEquals(
            listOf(GridItem(Section.Search, 0, 0, 24, 4, KeyboardRule.Stay), app("a/A", 0, 4).copy(keyboardRule = KeyboardRule.Hide), box.copy(row = 10)),
            large.items,
        )
        assertEquals(
            listOf(app("a/A", 0, 0).copy(keyboardRule = KeyboardRule.MoveUp), box.copy(row = 6, keyboardRule = KeyboardRule.Hide, minRows = 3), GridItem(Section.Search, 0, 20, 24, 4)),
            large.keyboard,
        )
    }

    @Test
    fun v6KeyboardRulesSurviveTheMoveOntoUnits() {
        val root = JSONObject(v6)
        val home = root.getJSONArray("drawers").getJSONObject(0)
        home.getJSONArray("items").getJSONObject(2).put("kb", "Hide")
        home.getJSONArray("items").getJSONObject(5).put("kb", "Shrink").put("minRows", 2)
        home.getJSONArray("keyboard").getJSONObject(1).put("kb", "Stay")
        val s = parseSettings(root.toString()).drawer(HOME_ID)
        // b/B, which moves below Search, and the box keep theirs, as does a/A on the keyboard layout.
        assertEquals(app("b/B", 0, 45).copy(keyboardRule = KeyboardRule.Hide), s.items[2])
        assertEquals(GridItem(Section.AppBox("b1"), 0, 15, 24, 23, KeyboardRule.Shrink, 2), s.items[5])
        assertEquals(app("a/A", 0, 8).copy(keyboardRule = KeyboardRule.Stay), s.keyboard!![1])
    }

    @Test
    fun heldShortcutsIncludesOnesOnlyAGroupHolds() {
        val site = Section.Shortcut("web", "site", "Site", profile = 10L)
        assertEquals(setOf(site.key), LauncherSettings().addGroup("Games").setShortcutInGroup("g1", site, true).heldShortcuts())
    }

    @Test
    fun groupsHoldingAppsAndShortcutsSurviveSavingInOrder() {
        val site = Section.Shortcut("web", "site/1@a:b", "Site", profile = 10L)
        val s = LauncherSettings().addGroup("Games").setInGroup("g1", "a/A", true).setShortcutInGroup("g1", site, true).setInGroup("g1", "b/B", true)
        val g = parseSettings(s.toJson()).groups.first { it.id == "g1" }
        assertEquals(listOf("a/A", shortcutMemberKey(site.key), "b/B"), g.apps)
        assertEquals(listOf(site), g.shortcuts)
    }

    @Test
    fun aGroupShortcutKeyWithoutAnEntryParsesWithoutIt() {
        val site = Section.Shortcut("web", "site", "Site")
        val s = LauncherSettings().addGroup("Games").setInGroup("g1", "a/A", true).setShortcutInGroup("g1", site, true)
        val root = JSONObject(s.toJson())
        root.getJSONArray("groups").getJSONObject(5).remove("shortcuts")
        val g = parseSettings(root.toString()).groups.first { it.id == "g1" }
        assertEquals(listOf("a/A"), g.apps)
        assertEquals(emptyList<Section.Shortcut>(), g.shortcuts)
    }
}
