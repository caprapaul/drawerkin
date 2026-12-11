package com.paul.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDragTest {
    private fun app(key: String) = Section.App(key)

    /** App [key] pinned at cell ([column], [row]) of a grid of default apps, 6 by 6 units each. */
    private fun pinned(key: String, column: Int, row: Int) = GridItem(app(key), column * 6, row * 6, 6, 6)

    /** The top-left unit of cell ([column], [row]) of a grid of default apps. */
    private fun at(column: Int, row: Int) = Cell(column * 6, row * 6)

    /** Home holding [home] and drawer "b" holding [b]. */
    private fun settings(home: List<GridItem>, b: List<GridItem> = emptyList()) = LauncherSettings(
        drawers = listOf(
            DEFAULT_HOME.copy(items = home),
            DrawerConfig("b", "B", emptyMap(), DrawerBackground.Theme, b),
        ),
    )

    private fun LauncherSettings.itemsOf(id: String) = drawers.first { it.id == id }.items

    @Test
    fun movesAPinnedAppToAnEmptyCellOfItsDrawer() {
        val s = settings(listOf(pinned("a", 0, 0), pinned("b", 1, 0)))

        val dropped = s.dropItem(HOME_ID, app("a"), HOME_ID, at(2, 3), 24, 30, null)!!

        assertEquals(listOf(pinned("a", 2, 3), pinned("b", 1, 0)), dropped.itemsOf(HOME_ID))
        assertEquals(s.itemsOf("b"), dropped.itemsOf("b"))
    }

    @Test
    fun movingOntoAnotherAppPushesItAside() {
        val s = settings(listOf(pinned("a", 0, 0), pinned("b", 2, 2)))

        val dropped = s.dropItem(HOME_ID, app("a"), HOME_ID, at(2, 2), 24, 30, null)!!

        val items = dropped.itemsOf(HOME_ID)
        assertEquals(pinned("a", 2, 2), items[0])
        // b goes to the free cell nearest its own: one of the four an app's width or height beside it.
        val b = items[1]
        assertEquals(6, Math.abs(b.column - 12) + Math.abs(b.row - 12))
    }

    @Test
    fun aDropFromAllAppsAddsAnItemTheTargetsAppSizeAtTheCell() {
        val s = settings(listOf(pinned("a", 0, 0)))

        val dropped = s.dropItem(null, app("c"), HOME_ID, at(1, 2), 24, 30, null)!!

        assertEquals(listOf(pinned("a", 0, 0), pinned("c", 1, 2)), dropped.itemsOf(HOME_ID))
        // On a drawer of Small apps without labels, 5 by 4 units, at the unit dropped on.
        val small = s.setGrid("b", DrawerGrid(IconSize.Small, showLabels = false)).dropItem(null, app("c"), "b", Cell(7, 3), 24, 30, null)!!
        assertEquals(listOf(GridItem(app("c"), 7, 3, 5, 4)), small.itemsOf("b"))
    }

    @Test
    fun droppingAnAppTheTargetPinsMovesThatItemWithoutADuplicate() {
        val s = settings(listOf(pinned("a", 0, 0), pinned("c", 3, 0)))

        val dropped = s.dropItem(null, app("c"), HOME_ID, at(1, 4), 24, 30, null)!!

        assertEquals(listOf(pinned("a", 0, 0), pinned("c", 1, 4)), dropped.itemsOf(HOME_ID))
    }

    @Test
    fun fromDrawerAToDrawerBMovesIt() {
        val s = settings(listOf(pinned("a", 0, 0), pinned("c", 1, 0)), b = listOf(pinned("d", 0, 0)))

        val dropped = s.dropItem(HOME_ID, app("a"), "b", at(2, 1), 24, 30, null)!!

        assertEquals(listOf(pinned("d", 0, 0), pinned("a", 2, 1)), dropped.itemsOf("b"))
        assertEquals(listOf(pinned("c", 1, 0)), dropped.itemsOf(HOME_ID))
    }

    @Test
    fun aDropOnAFullWidthAllAppsThatCannotMoveIsRefused() {
        // All apps fills every row below the app: covered, it fits nowhere else.
        val s = settings(listOf(pinned("a", 0, 0), GridItem(ALL_APPS_ITEM, 0, 6, 24, 24)))

        assertNull(s.dropItem(HOME_ID, app("a"), HOME_ID, at(1, 2), 24, 30, null))
        assertNull(s.dropItem(null, app("c"), HOME_ID, at(0, 4), 24, 30, null))
    }

    @Test
    fun anUnknownDrawerIsRefused() {
        val s = settings(listOf(pinned("a", 0, 0)))

        assertNull(s.dropItem(HOME_ID, app("a"), "gone", at(1, 1), 24, 30, null))
        assertNull(s.dropItem("gone", app("a"), HOME_ID, at(1, 1), 24, 30, null))
    }

    @Test
    fun aHiddenItemKeepsItsSavedCellAndAnUninstalledAppTakesNoCell() {
        // A 2×2 grid: a and b fill the top row; the 2×2 widget fits nowhere and is hidden; "gone" isn't installed.
        val widget = GridItem(Section.Widget(7), 0, 6, 12, 12)
        val s = settings(listOf(pinned("a", 0, 0), pinned("b", 1, 0), widget, pinned("gone", 0, 1)))

        val dropped = s.dropItem(null, app("c"), HOME_ID, at(0, 1), 12, 12, setOf("a", "b", "c"))!!

        // c takes the cell "gone" was saved at without pushing it, and the widget stays where it was saved.
        assertEquals(listOf(pinned("a", 0, 0), pinned("b", 1, 0), widget, pinned("gone", 0, 1), pinned("c", 0, 1)), dropped.itemsOf(HOME_ID))
    }

    @Test
    fun withoutInstalledTheUninstalledAppIsPushedAside() {
        // The same drop, every app counted: "gone" takes its cell and c pushes it to the only free one.
        val s = settings(listOf(pinned("a", 0, 0), pinned("b", 1, 0), pinned("gone", 0, 1)))

        val dropped = s.dropItem(null, app("c"), HOME_ID, at(0, 1), 12, 12, null)!!

        assertEquals(listOf(pinned("a", 0, 0), pinned("b", 1, 0), pinned("gone", 1, 1), pinned("c", 0, 1)), dropped.itemsOf(HOME_ID))
    }

    @Test
    fun dragEdgeAtFindsEachEdgeAndNothingInTheMiddle() {
        // A 400 × 800 area with 32 px strips.
        fun at(x: Float, y: Float) = dragEdgeAt(x, y, 400f, 800f, 32f)

        assertEquals(DragEdge.Top, at(200f, 10f))
        assertEquals(DragEdge.Bottom, at(200f, 790f))
        assertEquals(DragEdge.Left, at(5f, 400f))
        assertEquals(DragEdge.Right, at(380f, 400f))
        assertNull(at(200f, 400f))
        assertNull(at(200f, 32f))
        // Beyond the edge, as over a system bar, still counts.
        assertEquals(DragEdge.Top, at(200f, -5f))
    }

    @Test
    fun inACornerTheNearerEdgeWins() {
        assertEquals(DragEdge.Top, dragEdgeAt(20f, 5f, 400f, 800f, 32f))
        assertEquals(DragEdge.Left, dragEdgeAt(5f, 20f, 400f, 800f, 32f))
        assertEquals(DragEdge.Right, dragEdgeAt(395f, 780f, 400f, 800f, 32f))
        assertEquals(DragEdge.Bottom, dragEdgeAt(380f, 795f, 400f, 800f, 32f))
        // Only edges offered count: without a top strip the corner is the left one's.
        assertEquals(DragEdge.Left, dragEdgeAt(20f, 5f, 400f, 800f, 32f, listOf(DragEdge.Left)))
        assertNull(dragEdgeAt(200f, 5f, 400f, 800f, 32f, listOf(DragEdge.Left)))
    }

    @Test
    fun eachEdgeLeadsWhereTheSwipeFromItsSideDoes() {
        val s = LauncherSettings(
            drawers = listOf(
                DEFAULT_HOME.copy(gestures = mapOf(Gesture.SwipeDown to "d", Gesture.SwipeUp to "u", Gesture.SwipeRight to "r", Gesture.SwipeLeft to "l")),
            ) + listOf("d", "u", "r", "l").map { DrawerConfig(it, it, emptyMap(), DrawerBackground.Theme, emptyList()) },
        )

        assertEquals("d", s.edgeTarget(HOME_ID, DragEdge.Top))
        assertEquals("u", s.edgeTarget(HOME_ID, DragEdge.Bottom))
        assertEquals("r", s.edgeTarget(HOME_ID, DragEdge.Left))
        assertEquals("l", s.edgeTarget(HOME_ID, DragEdge.Right))
    }

    @Test
    fun aSwipeWithoutATargetGivesNoEdge() {
        // The defaults: Home's swipe up leads to Apps, Apps' swipe down to Home, and nothing else.
        val s = LauncherSettings()

        assertEquals("apps", s.edgeTarget(HOME_ID, DragEdge.Bottom))
        assertEquals(HOME_ID, s.edgeTarget("apps", DragEdge.Top))
        assertNull(s.edgeTarget(HOME_ID, DragEdge.Top))
        assertNull(s.edgeTarget(HOME_ID, DragEdge.Left))
        assertNull(s.edgeTarget("apps", DragEdge.Bottom))
        assertNull(s.edgeTarget("gone", DragEdge.Top))
    }

    @Test
    fun aSwipeWithAnActionOrToAMissingDrawerGivesNoEdge() {
        val s = LauncherSettings()
            .setGestureAction(HOME_ID, Gesture.SwipeUp, GestureAction.Notifications)
            .let { it.copy(drawers = it.drawers.map { d -> if (d.id == "apps") d.copy(gestures = mapOf(Gesture.SwipeDown to "gone", Gesture.SwipeLeft to "apps")) else d }) }

        assertNull(s.edgeTarget(HOME_ID, DragEdge.Bottom))
        assertNull(s.edgeTarget("apps", DragEdge.Top))
        assertNull(s.edgeTarget("apps", DragEdge.Right))
    }

    // ---- Free-grid boxes ----

    private val boxApps = listOf("a", "b", "c", "d", "e").map { AppEntry(it, it, "$it.Main") }

    /** Free-grid box "fg" on a group of [boxApps] with [cells] saved, placed 3 apps (18 units) wide on Home. */
    private fun boxSettings(cells: Map<String, Cell> = emptyMap()) = LauncherSettings(
        drawers = listOf(DEFAULT_HOME.copy(items = listOf(GridItem(Section.AppBox("fg"), 0, 0, 18, 18)))),
        groups = listOf(AppGroup("g", "G", boxApps.map { it.key })),
        appBoxes = listOf(ALL_APPS_BOX, AppBox("fg", "Grid", AppBoxKind.FreeGrid("g", cells.mapKeys { (label, _) -> boxApps.firstOrNull { it.label == label }?.key ?: label }))),
    )

    /** Box app [label]'s key. */
    private fun k(label: String) = boxApps.first { it.label == label }.key

    /** Box "fg"'s saved cells, by app label for its apps. */
    private fun LauncherSettings.cells() = (appBox("fg")!!.kind as AppBoxKind.FreeGrid).cells.mapKeys { (key, _) -> boxApps.firstOrNull { it.key == key }?.label ?: key }

    /** Where box "fg" shows its apps in 3 columns: each app's key by its cell. */
    private fun LauncherSettings.shown() = freeGridLayout(appBox("fg")!!, boxApps, 3).associate { it.second to it.first.label }

    @Test
    fun aBoxAppDroppedOnAnEmptyCellTakesItAndLeavesItsOldCellEmpty() {
        // Nothing saved: a b c on row 0, d e on row 1.
        val dropped = boxSettings().dropBoxApp("fg", k("c"), Cell(2, 2), boxApps, 3)!!

        assertEquals(Cell(2, 2), dropped.cells()["c"])
        assertEquals(mapOf(Cell(0, 0) to "a", Cell(1, 0) to "b", Cell(0, 1) to "d", Cell(1, 1) to "e", Cell(2, 2) to "c"), dropped.shown())
    }

    @Test
    fun aBoxAppDroppedOnAnotherSwapsTheTwoAndNoOtherMoves() {
        // e, on row 1, onto b: a plain move of e would push b and c along instead.
        val dropped = boxSettings().dropBoxApp("fg", k("e"), Cell(1, 0), boxApps, 3)!!

        assertEquals(mapOf(Cell(0, 0) to "a", Cell(1, 0) to "e", Cell(2, 0) to "c", Cell(0, 1) to "d", Cell(1, 1) to "b"), dropped.shown())
    }

    @Test
    fun aBoxAppOnItsOwnCellChangesNothingAndOutsideTheColumnsIsRefused() {
        val s = boxSettings()

        assertEquals(s, s.dropBoxApp("fg", k("b"), Cell(1, 0), boxApps, 3))
        assertNull(s.dropBoxApp("fg", k("b"), Cell(3, 0), boxApps, 3))
        assertNull(s.dropBoxApp("fg", k("b"), Cell(0, -1), boxApps, 3))
        // Not shown there, or a list box.
        assertNull(s.dropBoxApp("fg", "gone", Cell(2, 2), boxApps, 3))
        assertNull(s.dropBoxApp(ALL_APPS_BOX_ID, k("b"), Cell(2, 2), boxApps, 3))
    }

    @Test
    fun sidewaysABoxAppDropsPastTheColumnsButNotOutsideTheRows() {
        val s = boxSettings()
        // One row: a b c d e along it; c onto column 6, past the 3 columns.
        val dropped = s.dropBoxApp("fg", k("c"), Cell(6, 0), boxApps, 3, rows = 1)!!

        assertEquals(Cell(6, 0), dropped.cells()["c"])
        assertEquals(
            mapOf(Cell(0, 0) to "a", Cell(1, 0) to "b", Cell(3, 0) to "d", Cell(4, 0) to "e", Cell(6, 0) to "c"),
            freeGridLayout(dropped.appBox("fg")!!, boxApps, 3, rows = 1).associate { it.second to it.first.label },
        )
        // Row 1 of a one-row box, or left of it: refused.
        assertNull(s.dropBoxApp("fg", k("c"), Cell(0, 1), boxApps, 3, rows = 1))
        assertNull(s.dropBoxApp("fg", k("c"), Cell(-1, 0), boxApps, 3, rows = 1))
    }

    @Test
    fun aCellOutsideTheBoxsNarrowestPlacementIsRefused() {
        // Also placed 2 apps (12 units) wide on drawer "b": column 2 isn't the box's.
        val s = boxSettings().let { it.copy(drawers = it.drawers + DrawerConfig("b", "B", emptyMap(), DrawerBackground.Theme, listOf(GridItem(Section.AppBox("fg"), 0, 0, 12, 12)))) }

        assertNull(s.dropBoxApp("fg", k("a"), Cell(2, 2), boxApps, 3))
    }

    @Test
    fun aHiddenAppLosesASavedCellAShownAppIsAtButKeepsAFreeOne() {
        // "x" isn't installed: saved at (1, 0), where b shows, and "y" at (2, 2), which is free.
        val s = boxSettings(mapOf("x" to Cell(1, 0), "y" to Cell(2, 2)))

        val dropped = s.dropBoxApp("fg", k("e"), Cell(1, 0), boxApps, 3)!!

        assertEquals(null, dropped.cells()["x"])
        assertEquals(Cell(2, 2), dropped.cells()["y"])
        assertEquals(Cell(1, 0), dropped.cells()["e"])
        assertEquals(Cell(1, 1), dropped.cells()["b"])
    }

    private val docs = Section.Shortcut("com.example.browser", "site-docs", "Docs")

    private fun shortcutAt(column: Int, row: Int, shortcut: Section.Shortcut = docs) = GridItem(shortcut, column * 6, row * 6, 6, 6)

    @Test
    fun movesAPinnedShortcutToAnEmptyCellOfItsDrawer() {
        val s = settings(listOf(shortcutAt(0, 0), pinned("b", 1, 0)))

        val dropped = s.dropItem(HOME_ID, docs, HOME_ID, at(2, 3), 24, 30, null)!!

        assertEquals(listOf(shortcutAt(2, 3), pinned("b", 1, 0)), dropped.itemsOf(HOME_ID))
    }

    @Test
    fun aShortcutDroppedOnAnAppPushesItAside() {
        val s = settings(listOf(shortcutAt(0, 0), pinned("b", 2, 2)))

        val items = s.dropItem(HOME_ID, docs, HOME_ID, at(2, 2), 24, 30, null)!!.itemsOf(HOME_ID)

        assertEquals(shortcutAt(2, 2), items[0])
        val b = items[1]
        assertEquals(6, Math.abs(b.column - 12) + Math.abs(b.row - 12))
    }

    @Test
    fun aShortcutDroppedOnAnotherDrawerLeavesTheOneItCameFromAndIsAddedOnce() {
        // Same shortcut with another saved label: the key tells them apart, not the label.
        val s = settings(listOf(shortcutAt(0, 0), pinned("a", 1, 0)), listOf(shortcutAt(3, 3, docs.copy(label = "Old"))))

        val dropped = s.dropItem(HOME_ID, docs, "b", at(2, 1), 24, 30, null)!!

        assertEquals(listOf(pinned("a", 1, 0)), dropped.itemsOf(HOME_ID))
        assertEquals(listOf(shortcutAt(2, 1, docs.copy(label = "Old"))), dropped.itemsOf("b"))
        val fresh = settings(listOf(shortcutAt(0, 0)))
        assertEquals(listOf(shortcutAt(2, 1)), fresh.dropItem(HOME_ID, docs, "b", at(2, 1), 24, 30, null)!!.itemsOf("b"))
    }

    @Test
    fun aShortcutWithoutADrawerItCameFromIsRefused() {
        assertNull(settings(listOf(shortcutAt(0, 0))).dropItem(null, docs, HOME_ID, at(1, 1), 24, 30, null))
    }

    private val calendar = AppEntry("Calendar", "calendar", "calendar.Main")

    @Test
    fun aFolderItemComesFromItsFolderAndNoDrawer() {
        val app = DraggedItem.folderItem(GroupItem.App(calendar), "b3", 48, themed = true)
        assertEquals(DraggedItem(Section.App(calendar.key), calendar, null, 48, true, fromFolderId = "b3"), app)

        val shortcut = DraggedItem.folderItem(GroupItem.Shortcut(docs), "b3", 40, themed = false)
        assertEquals(DraggedItem(docs, null, null, 40, false, fromFolderId = "b3"), shortcut)
    }

    /** Coordinates at the root's top-left, [width] by [height] px. */
    private class At(width: Int, height: Int) : LayoutCoordinates {
        override val size = IntSize(width, height)
        override val providedAlignmentLines = emptySet<AlignmentLine>()
        override val parentLayoutCoordinates: LayoutCoordinates? = null
        override val parentCoordinates: LayoutCoordinates? = null
        override val isAttached = true
        override fun windowToLocal(relativeToWindow: Offset) = relativeToWindow
        override fun localToWindow(relativeToLocal: Offset) = relativeToLocal
        override fun localToRoot(relativeToLocal: Offset) = relativeToLocal
        override fun localPositionOf(sourceCoordinates: LayoutCoordinates, relativeToSource: Offset) = relativeToSource
        override fun localBoundingBoxOf(sourceCoordinates: LayoutCoordinates, clipBounds: Boolean) = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
        override fun get(alignmentLine: AlignmentLine) = AlignmentLine.Unspecified
    }

    /** A 2 by 2 grid of 100 px cells at the root's top-left, recording what is dropped on it in [drops]. */
    private fun grid(drops: MutableList<Pair<DraggedItem, Cell>>) = DropTarget().apply {
        coordinates = At(200, 200)
        xs = intArrayOf(0, 100, 200)
        ys = intArrayOf(0, 100, 200)
        onDrop = { item, cell -> drops += item to cell }
    }

    @Test
    fun aFolderItemDropsOnTheTargetDrawersCellUnderIt() {
        val drops = mutableListOf<Pair<DraggedItem, Cell>>()
        val drag = AppDrag().apply {
            targets[HOME_ID] = grid(drops)
            targetId = HOME_ID
        }
        val item = DraggedItem.folderItem(GroupItem.App(calendar), "b3", 48, themed = false)
        drag.start(item, PointerId(1), Offset(150f, 50f))
        drag.drop()

        assertEquals(listOf(item to Cell(1, 0)), drops)
        assertNull(drag.dragged)
    }

    @Test
    fun overAFoldersCardTheCardTakesTheDropAndNotTheDrawer() {
        val drawerDrops = mutableListOf<Pair<DraggedItem, Cell>>()
        val cardDrops = mutableListOf<Pair<DraggedItem, Cell>>()
        val card = grid(cardDrops).apply { bounds = At(200, 120) }
        val drag = AppDrag().apply {
            targets[HOME_ID] = grid(drawerDrops)
            targetId = HOME_ID
            boxTargets[card] = "b3"
        }
        val item = DraggedItem.folderItem(GroupItem.App(calendar), "b3", 48, themed = false)
        assertEquals(card, drag.cardAt(Offset(50f, 110f)))
        drag.start(item, PointerId(1), Offset(50f, 110f))
        drag.drop()
        // Below the card, the drawer's.
        drag.start(item, PointerId(1), Offset(50f, 150f))
        drag.drop()

        assertEquals(listOf(item to Cell(0, 1)), cardDrops)
        assertEquals(listOf(item to Cell(0, 1)), drawerDrops)
    }

    /** 2 px a dp, so 1 sp of a label line is 2 px too. */
    private val density = Density(2f)

    /** A 100 by 100 dp item at the root's top-left. */
    private val item = Rect(0f, 0f, 200f, 200f)

    /**
     * The middle (px) of an [iconDp] icon in [item] with a label: its cell (8, icon, 4, a 16 sp line, 8 dp) is centred,
     * the icon 8 dp down it, so its middle is 10 dp above the item's whatever the icon's size.
     */
    @Suppress("UNUSED_PARAMETER")
    private fun iconMiddle(iconDp: Int) = Offset(100f, 100f - 20f)

    @Test
    fun theDropTileIsTheIconAndFourDpRoundIt() {
        val middle = iconMiddle(48)
        val edge = 48f // half the icon, px
        assertTrue(dropZoneAt(middle, item, 48, true, density))
        // 3 dp outside each edge is in, 6 dp is out.
        for (direction in listOf(Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, 1f), Offset(0f, -1f))) {
            assertTrue(dropZoneAt(middle + direction * (edge + 6f), item, 48, true, density))
            assertFalse(dropZoneAt(middle + direction * (edge + 12f), item, 48, true, density))
        }
        // Over the label: below the icon, its gap and halfway down the 16 sp line.
        assertFalse(dropZoneAt(middle + Offset(0f, edge + 8f + 16f), item, 48, true, density))
    }

    @Test
    fun theDropTileScalesWithTheIconSize() {
        for (size in listOf(IconSize.Small, IconSize.Large)) {
            val middle = iconMiddle(size.dp)
            val edge = size.dp.toFloat()
            assertTrue(size.name, dropZoneAt(middle + Offset(edge + 6f, 0f), item, size.dp, true, density))
            assertFalse(size.name, dropZoneAt(middle + Offset(edge + 12f, 0f), item, size.dp, true, density))
            assertTrue(size.name, dropZoneAt(middle + Offset(0f, -(edge + 6f)), item, size.dp, true, density))
            assertFalse(size.name, dropZoneAt(middle + Offset(0f, -(edge + 12f)), item, size.dp, true, density))
        }
        // Small's tile ends where Large's still holds.
        assertFalse(dropZoneAt(iconMiddle(40) + Offset(56f, 0f), item, 40, true, density))
        assertTrue(dropZoneAt(iconMiddle(56) + Offset(56f, 0f), item, 56, true, density))
    }

    @Test
    fun withoutLabelsTheIconIsInTheItemsMiddle() {
        val edge = 48f
        assertTrue(dropZoneAt(Offset(100f, 100f + edge + 6f), item, 48, false, density))
        assertFalse(dropZoneAt(Offset(100f, 100f + edge + 12f), item, 48, false, density))
        // With labels the tile ends 10 dp higher.
        assertFalse(dropZoneAt(Offset(100f, 100f + edge + 6f), item, 48, true, density))
    }

    @Test
    fun aDrawersDropSaysWhichItemsTileHoldsTheIconsMiddle() {
        val spots = mutableListOf<DropSpot>()
        // One app filling the 2 by 2 unit grid, 100 by 100 dp.
        val drawer = grid(mutableListOf()).apply {
            items = listOf(GridItem(app("a"), 0, 0, 2, 2))
            iconDp = 48
            showLabels = true
            density = this@AppDragTest.density
            onDropAt = { _, spot -> spots += spot }
        }
        val drag = AppDrag().apply {
            targets[HOME_ID] = drawer
            targetId = HOME_ID
        }
        val item = DraggedItem.app(calendar, HOME_ID, 48, themed = false)
        assertEquals(DropSpot(Cell(1, 0), 0), drawer.spotAt(iconMiddle(48) + Offset(1f, 0f)))
        drag.start(item, PointerId(1), iconMiddle(48))
        drag.drop()
        // Near the item's corner: its cell only.
        drag.start(item, PointerId(1), Offset(190f, 190f))
        drag.drop()

        assertEquals(listOf(DropSpot(Cell(1, 0), 0), DropSpot(Cell(1, 1), null)), spots)
    }
}
