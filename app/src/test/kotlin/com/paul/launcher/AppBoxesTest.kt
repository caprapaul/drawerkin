package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppBoxesTest {
    @Test
    fun scrollHorizontalIsFixedOrAutoByShape() {
        assertEquals(false, BoxScroll.Vertical.horizontal(10, 1))
        assertEquals(true, BoxScroll.Horizontal.horizontal(1, 10))
        assertEquals(true, BoxScroll.Auto.horizontal(5, 4))
        assertEquals(false, BoxScroll.Auto.horizontal(4, 4))
        assertEquals(false, BoxScroll.Auto.horizontal(3, 4))
        assertEquals(BoxScroll.Auto, AppBoxLook().scroll)
    }

    @Test
    fun shownTitleIsTheNameUnlessATitleIsSet() {
        val box = AppBox("b", "Work stuff", AppBoxKind.List(listOf(PERSONAL_ID), false))
        assertEquals("Work stuff", box.shownTitle)
        assertEquals("Work stuff", box.copy(title = "  ").shownTitle)
        assertEquals("Tools", box.copy(title = "Tools").shownTitle)
    }

    @Test
    fun setBoxTitleSetsThatBoxOnlyABlankClearsItAndAnUnknownIdChangesNothing() {
        val s = base.addAppBox("Second", AppBoxKind.List(listOf(WORK_ID), false))
        val titled = s.setBoxTitle("b1", "Tools")
        assertEquals("Tools", titled.appBox("b1")!!.title)
        assertEquals("Second", titled.appBox("b1")!!.name)
        assertEquals("", titled.appBox(ALL_APPS_BOX_ID)!!.title)
        assertEquals("", titled.setBoxTitle("b1", "   ").appBox("b1")!!.title)
        assertEquals(titled, titled.setBoxTitle("nope", "X"))
    }

    /** The defaults: Home empty and Apps with Search and the built-in box, both 24 by 52 units on the default screen. */
    private val base = LauncherSettings()

    private val games = listOf("Atlas", "Bingo", "Chess", "Darts", "Echo", "Fives").map { AppEntry(it, it.lowercase(), "Main") }
    private val keys = games.map { it.key }

    /** [base] with Games (g1) holding [games] and a free grid "b1" on it with [cells]. */
    private fun withGrid(cells: Map<String, Cell> = emptyMap()) = keys.fold(base.addGroup("Games")) { s, k -> s.setInGroup("g1", k, true) }
        .addAppBox("Grid", AppBoxKind.FreeGrid("g1", cells))

    private fun LauncherSettings.drawer(id: String) = drawers.first { it.id == id }

    private fun LauncherSettings.box(id: String) = appBoxes.first { it.id == id }

    private fun LauncherSettings.cells(id: String) = (box(id).kind as AppBoxKind.FreeGrid).cells

    private fun LauncherSettings.withHomeItems(vararg items: GridItem) =
        copy(drawers = drawers.map { if (it.id == HOME_ID) it.copy(items = items.toList()) else it })

    private fun holding(s: LauncherSettings, boxId: String) = s.drawers.filter { d -> d.items.any { it.section == Section.AppBox(boxId) } }.map { it.id }

    private val entry = GridItem(Section.AppBox("b1"), 2, 5, 8, 4)

    /** [base] with box b1 and Apps' search screen holding it (and Search) but no item holding it. */
    private fun searchOnlyBox(): LauncherSettings {
        val s = base.addAppBox("Box", AppBoxKind.List(listOf(PERSONAL_ID), false))
        val search = base.drawer("apps").items.first { it.section == Section.Search }
        return s.copy(drawers = s.drawers.map { if (it.id == "apps") it.copy(keyboard = listOf(search, entry)) else it })
    }

    @Test
    fun removeAppBoxDropsItsSearchOnlyEntry() {
        val s = searchOnlyBox()
        assertEquals(2, s.drawer("apps").keyboard!!.size)
        assertEquals(1, s.removeAppBox("b1").drawer("apps").keyboard!!.size)
        assertEquals(null, s.removeAppBox("b1").appBox("b1"))
    }

    @Test
    fun setDockDropsTheSearchOnlyEntryAndDoesNotDockThereOrInItemsHolders() {
        val s = searchOnlyBox()
        val docked = s.setDock("b1", DockEdge.Top)
        assertEquals(1, docked.drawer("apps").keyboard!!.size)
        assertEquals(emptyList<String>(), docked.box("b1").dockOn)
        val withHome = s.placeAppBox(HOME_ID, "b1")!!.setDock("b1", DockEdge.Top)
        assertEquals(listOf(HOME_ID), withHome.box("b1").dockOn)
    }

    @Test
    fun withoutBoxRemovesItemAndEntry() {
        val s = searchOnlyBox().placeAppBox(HOME_ID, "b1")!!.let { h ->
            h.copy(drawers = h.drawers.map { if (it.id == HOME_ID) it.copy(keyboard = it.items.filter { i -> i.section == Section.Search } + entry) else it })
        }
        assertEquals(true, s.drawer(HOME_ID).items.any { it.section == Section.AppBox("b1") })
        val d = s.drawer(HOME_ID).withoutBox("b1")
        assertEquals(false, d.items.any { it.section == Section.AppBox("b1") })
        assertEquals(false, d.keyboard.orEmpty().any { it.section == Section.AppBox("b1") })
    }

    @Test
    fun placeableBoxesForSearchingLeavesOutDockedHeldAndSearchScreenBoxes() {
        val s = searchOnlyBox().addAppBox("Two", AppBoxKind.List(listOf(WORK_ID), false)).addAppBox("Three", AppBoxKind.List(listOf(WORK_ID), false))
        assertEquals(listOf(ALL_APPS_BOX_ID, "b1", "b2", "b3"), s.placeableBoxes(HOME_ID).map { it.id })
        assertEquals(listOf("b2", "b3"), s.placeableBoxes("apps").map { it.id })
        val docked = s.setDock("b3", DockEdge.Bottom)
        assertEquals(false, docked.placeableBoxes(HOME_ID).any { it.id == "b3" })
        val held = s.placeAppBox(HOME_ID, "b2")!!
        assertEquals(false, held.placeableBoxes(HOME_ID).any { it.id == "b2" })
        assertEquals(true, held.placeableBoxes(HOME_ID).any { it.id == "b1" })
        assertEquals(emptyList<AppBox>(), s.placeableBoxes("nope"))
    }

    @Test
    fun theBuiltInBoxIsFirstAndCanBeRenamedAndRegroupedButNeverRemoved() {
        // As many rows as its place on the default screen holds.
        assertEquals(listOf(ALL_APPS_BOX.copy(rows = 9)), base.appBoxes)
        assertEquals("All apps", base.appBoxes[0].name)
        assertEquals(AppBoxKind.List(listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID), false), base.appBoxes[0].kind)
        assertEquals(ALL_APPS_ITEM, base.drawer("apps").items[1].section)

        val more = base.addAppBox("Second", AppBoxKind.List(listOf(WORK_ID), false))
        assertEquals(listOf(ALL_APPS_BOX_ID, "b1"), more.appBoxes.map { it.id })
        assertEquals(more, more.removeAppBox(ALL_APPS_BOX_ID))

        val renamed = base.renameAppBox(ALL_APPS_BOX_ID, "Everything")
        assertEquals("Everything", renamed.appBoxes[0].name)
        assertEquals(renamed, renamed.renameAppBox(ALL_APPS_BOX_ID, "  "))
        val regrouped = base.addGroup("Games").setBoxGroups(ALL_APPS_BOX_ID, listOf("g1", "nope", PERSONAL_ID, "g1"))
        assertEquals(AppBoxKind.List(listOf("g1", PERSONAL_ID), false), regrouped.appBoxes[0].kind)
        assertEquals(regrouped, regrouped.setBoxGroups(ALL_APPS_BOX_ID, emptyList()))
        assertEquals(regrouped, regrouped.setBoxGroups(ALL_APPS_BOX_ID, listOf("nope")))
        assertEquals(true, (base.setBoxTabs(ALL_APPS_BOX_ID, true).appBoxes[0].kind as AppBoxKind.List).showAsTabs)
    }

    @Test
    fun addAppBoxTakesTheNextIdAndChecksItsGroups() {
        val s = base.addGroup("Games")
            .addAppBox("A", AppBoxKind.List(listOf("nope"), true))
            .addAppBox("B", AppBoxKind.FreeGrid(HIDDEN_ID, emptyMap()))
            .addAppBox("C", AppBoxKind.FreeGrid("g1", emptyMap()))
        assertEquals(listOf(ALL_APPS_BOX_ID, "b1", "b2", "b3"), s.appBoxes.map { it.id })
        assertEquals(AppBoxKind.List(DEFAULT_LIST_GROUPS, true), s.box("b1").kind)
        assertEquals(AppBoxKind.FreeGrid(null, emptyMap()), s.box("b2").kind)
        assertEquals(AppBoxKind.FreeGrid("g1", emptyMap()), s.box("b3").kind)
        assertEquals(AppBoxLook(AppBoxStyle.Bare, IconSize.Medium, true), s.box("b3").look)
        assertEquals(emptyList<String>(), holding(s, "b1"))
        assertEquals(s, s.addAppBox(" ", AppBoxKind.List(DEFAULT_LIST_GROUPS, false)))
        assertEquals("b4", s.removeAppBox("b1").addAppBox("D", AppBoxKind.List(DEFAULT_LIST_GROUPS, false)).appBoxes.last().id)
    }

    @Test
    fun addAppBoxStartsAListInTheOldShownOrderButSetBoxGroupsKeepsTheOrderGiven() {
        val s = base.addAppBox("A", AppBoxKind.List(listOf(HIDDEN_ID, PERSONAL_ID, RECENT_ID), true, listOf(HIDDEN_ID, PERSONAL_ID, RECENT_ID)))
        assertEquals(AppBoxKind.List(listOf(RECENT_ID, PERSONAL_ID, HIDDEN_ID), true, listOf(RECENT_ID, PERSONAL_ID, HIDDEN_ID)), s.box("b1").kind)
        val set = s.setBoxGroups("b1", listOf(PERSONAL_ID, HIDDEN_ID, WORK_ID)).setBoxIdleGroups("b1", listOf(HIDDEN_ID, RECENT_ID))
        assertEquals(AppBoxKind.List(listOf(PERSONAL_ID, HIDDEN_ID, WORK_ID), true, listOf(HIDDEN_ID, RECENT_ID)), set.box("b1").kind)
    }

    private fun ordered() = base.addAppBox("A", AppBoxKind.List(listOf(PERSONAL_ID), true))
        .setBoxGroups("b1", listOf(PERSONAL_ID, WORK_ID, RECENT_ID, HIDDEN_ID))
        .setBoxIdleGroups("b1", listOf(RECENT_ID, PERSONAL_ID))
        .addAppBox("Grid", AppBoxKind.FreeGrid(null, emptyMap()))

    private fun LauncherSettings.list(id: String) = box(id).kind as AppBoxKind.List

    @Test
    fun moveBoxGroupPutsAGroupBeforeAnotherOrLast() {
        val s = ordered()
        val first = s.moveBoxGroup("b1", HIDDEN_ID, PERSONAL_ID)
        assertEquals(listOf(HIDDEN_ID, PERSONAL_ID, WORK_ID, RECENT_ID), first.list("b1").groups)
        assertEquals(listOf(RECENT_ID, PERSONAL_ID), first.list("b1").idleGroups)
        assertEquals(listOf(PERSONAL_ID, RECENT_ID, WORK_ID, HIDDEN_ID), s.moveBoxGroup("b1", RECENT_ID, WORK_ID).list("b1").groups)
        val last = s.moveBoxGroup("b1", PERSONAL_ID, null)
        assertEquals(listOf(WORK_ID, RECENT_ID, HIDDEN_ID, PERSONAL_ID), last.list("b1").groups)
        assertEquals(s.appBoxes.filter { it.id != "b1" }, last.appBoxes.filter { it.id != "b1" })
    }

    @Test
    fun moveBoxGroupKeepsAWorkGroupTheDrawerHidesInItsPlace() {
        // Without a work profile the page shows personal, recent, hidden: Work stays right after Personal.
        val s = ordered()
        assertEquals(listOf(RECENT_ID, PERSONAL_ID, WORK_ID, HIDDEN_ID), s.moveBoxGroup("b1", RECENT_ID, PERSONAL_ID).list("b1").groups)
        assertEquals(listOf(PERSONAL_ID, WORK_ID, HIDDEN_ID, RECENT_ID), s.moveBoxGroup("b1", HIDDEN_ID, RECENT_ID).list("b1").groups)
    }

    @Test
    fun moveBoxGroupWhenIdleMovesOnlyTheIdleGroups() {
        val s = ordered()
        val moved = s.moveBoxGroup("b1", PERSONAL_ID, RECENT_ID, idle = true)
        assertEquals(listOf(PERSONAL_ID, RECENT_ID), moved.list("b1").idleGroups)
        assertEquals(s.list("b1").groups, moved.list("b1").groups)
        assertEquals(listOf(PERSONAL_ID, RECENT_ID), s.moveBoxGroup("b1", RECENT_ID, null, idle = true).list("b1").idleGroups)
    }

    @Test
    fun moveBoxGroupChangesNothingWhenItCannotMove() {
        val s = ordered()
        assertEquals(s, s.moveBoxGroup("zzz", PERSONAL_ID, null))
        assertEquals(s, s.moveBoxGroup("b2", PERSONAL_ID, null))
        assertEquals(s, s.moveBoxGroup("b1", NEW_ID, PERSONAL_ID))
        assertEquals(s, s.moveBoxGroup("b1", PERSONAL_ID, NEW_ID))
        assertEquals(s, s.moveBoxGroup("b1", WORK_ID, WORK_ID))
        assertEquals(s, s.moveBoxGroup("b1", WORK_ID, null, idle = true))
        assertEquals(s, s.moveBoxGroup("b1", PERSONAL_ID, WORK_ID, idle = true))
    }

    @Test
    fun removeAppBoxRemovesItsPlacementsEverywhere() {
        val s = base.addDrawer("Two", 24, 52).addAppBox("Box", AppBoxKind.List(listOf(WORK_ID), false))
            .placeAppBox(HOME_ID, "b1")!!
            .let { it.copy(drawers = it.drawers.map { d -> if (d.id == "d1") d.copy(items = d.items + GridItem(Section.AppBox("b1"), 0, 9, 4, 1)) else d }) }
        assertEquals(listOf(HOME_ID, "d1"), holding(s, "b1"))
        val removed = s.removeAppBox("b1")
        assertEquals(listOf(ALL_APPS_BOX_ID), removed.appBoxes.map { it.id })
        assertEquals(emptyList<String>(), holding(removed, "b1"))
        // The other items stay.
        assertEquals(listOf(Section.Search, ALL_APPS_ITEM), removed.drawer("d1").items.map { it.section })
        assertEquals(removed, removed.removeAppBox("nope"))
    }

    @Test
    fun removingOrDockingABoxDropsItsKeyboardEntry() {
        val placed = base.addAppBox("Box", AppBoxKind.List(listOf(WORK_ID), false))
            .let { it.copy(drawers = it.drawers.map { d -> if (d.id == "apps") d.copy(items = d.items + GridItem(Section.AppBox("b1"), 0, 9, 4, 1)) else d }) }
        val s = placed.setKeyboardLayout("apps", placed.drawer("apps").items)
        fun LauncherSettings.keyboardHasBox() = drawer("apps").keyboard.orEmpty().any { it.section == Section.AppBox("b1") }
        assertEquals(true, s.keyboardHasBox())
        assertEquals(false, s.removeAppBox("b1").keyboardHasBox())
        assertEquals(false, s.setDock("b1", DockEdge.Top).keyboardHasBox())
    }

    @Test
    fun dockingTakesTheBoxOffItsDrawersAndDocksItOnThemAndUndockingLeavesItOnNone() {
        val s = base.placeAppBox(HOME_ID, ALL_APPS_BOX_ID)!!
        assertEquals(listOf(HOME_ID, "apps"), holding(s, ALL_APPS_BOX_ID))

        val docked = s.setDock(ALL_APPS_BOX_ID, DockEdge.Top)
        assertEquals(DockEdge.Top, docked.appBoxes[0].dock)
        assertEquals(listOf(HOME_ID, "apps"), docked.appBoxes[0].dockOn)
        assertEquals(emptyList<String>(), holding(docked, ALL_APPS_BOX_ID))
        assertEquals(listOf(Section.Search), docked.drawer("apps").items.map { it.section })
        // Already docked: only the edge changes.
        val bottom = docked.setDockOn(ALL_APPS_BOX_ID, HOME_ID, false).setDock(ALL_APPS_BOX_ID, DockEdge.Bottom)
        assertEquals(DockEdge.Bottom, bottom.appBoxes[0].dock)
        assertEquals(listOf("apps"), bottom.appBoxes[0].dockOn)
        // A docked box is never placed.
        assertEquals(docked, docked.placeAppBox("apps", ALL_APPS_BOX_ID))
        assertEquals(docked, docked.addSection("apps", ALL_APPS_ITEM, 4, 2))

        val undocked = bottom.setDock(ALL_APPS_BOX_ID, null)
        assertNull(undocked.appBoxes[0].dock)
        assertEquals(emptyList<String>(), undocked.appBoxes[0].dockOn)
        assertEquals(emptyList<String>(), holding(undocked, ALL_APPS_BOX_ID))
    }

    @Test
    fun setDockOnAddsAndRemovesDrawersInDrawerOrderForADockedBoxOnly() {
        val s = base.addDrawer("Two", 24, 52).addAppBox("Box", AppBoxKind.List(listOf(WORK_ID), false)).setDock("b1", DockEdge.Bottom)
        assertEquals(emptyList<String>(), s.box("b1").dockOn)
        val on = s.setDockOn("b1", "d1", true).setDockOn("b1", HOME_ID, true).setDockOn("b1", HOME_ID, true)
        assertEquals(listOf(HOME_ID, "d1"), on.box("b1").dockOn)
        assertEquals(listOf("d1"), on.setDockOn("b1", HOME_ID, false).box("b1").dockOn)
        assertEquals(on, on.setDockOn("b1", "nowhere", true))
        // Undocked boxes have no dock drawers.
        assertEquals(base, base.setDockOn(ALL_APPS_BOX_ID, HOME_ID, true))
    }

    @Test
    fun setBoxRowsIsClampedToOneToTwelveAndDockedToHalfTheDrawersHeight() {
        val s = base.addAppBox("Box", AppBoxKind.List(listOf(WORK_ID), false))
        assertEquals(DEFAULT_BOX_ROWS, s.box("b1").rows)
        assertEquals(5, s.setBoxRows("b1", 5).box("b1").rows)
        assertEquals(MAX_BOX_ROWS, s.setBoxRows("b1", 40).box("b1").rows)
        assertEquals(1, s.setBoxRows("b1", 0).box("b1").rows)
        // Docked on the default screen's 52 unit rows, its height stays within 26: 4 rows of 84 dp are 21 units, 5 are 27.
        val docked = s.setDock("b1", DockEdge.Bottom).setDockOn("b1", "apps", true)
        assertEquals(4, docked.setBoxRows("b1", 40).box("b1").rows)
        assertEquals(1, docked.setBoxRows("b1", -3).box("b1").rows)
        assertEquals(24 to 31, docked.setBoxRows("b1", 40).gridSizeOf("apps"))
        // Its title and a Card's gap count: 4 rows and 36 dp are 24 units, still within 26; 5 rows and 36 dp are 29.
        val titled = docked.setBoxLook("b1", AppBoxLook(AppBoxStyle.Card, showTitle = true))
        assertEquals(4, titled.setBoxRows("b1", 40).box("b1").rows)
        // Large rows with labels, 92 dp: 4 of them and the title and gap are 26 units, 5 are 31.
        assertEquals(4, titled.setBoxLook("b1", AppBoxLook(AppBoxStyle.Card, IconSize.Large, showTitle = true)).setBoxRows("b1", 40).box("b1").rows)
        // On a 300 dp screen, (300 − 16) / 16 = 17 unit rows: docked, 8 units, one row (6 units) and no more; undocked, still 12.
        val short = ScreenDp(411, 300)
        assertEquals(1, docked.setBoxRows("b1", 40, short).box("b1").rows)
        assertEquals(MAX_BOX_ROWS, s.setBoxRows("b1", 40, short).box("b1").rows)
        // Even a row too tall for half the drawer stays: a box shows at least one.
        assertEquals(1, titled.setBoxRows("b1", 40, ScreenDp(411, 200)).box("b1").rows)
        assertEquals(s, s.setBoxRows("nope", 4))
    }

    @Test
    fun minUnitsAddTheTitleGapAndTabsStripToTheRows() {
        // Docked, bare, untitled, 3 rows of 84 dp: 252 dp, 16 units; Auto columns count as one app, 6 units.
        val bare = AppBox("b1", "Box", AppBoxKind.List(listOf(PERSONAL_ID), false), dock = DockEdge.Bottom)
        assertEquals(6 to 16, bare.minUnits())
        // A titled Card: 28 dp title, 8 dp gap and 2 rows of 76 dp (Small): 188 dp, 12 units; 5 columns of 5 units.
        val card = bare.copy(look = AppBoxLook(AppBoxStyle.Card, IconSize.Small, columns = BoxColumns.Five, showTitle = true), rows = 2)
        assertEquals(25 to 12, card.minUnits())
        // A tabbed list: the 48 dp strip over 4 rows of 64 dp (Medium, no labels): 304 dp, 19 units.
        val tabbed = AppBox("b2", "Tabs", AppBoxKind.List(listOf(PERSONAL_ID, WORK_ID), true), AppBoxLook(showLabels = false), DockEdge.Top, rows = 4)
        assertEquals(6 to 19, tabbed.minUnits())
        // A free grid has no tabs strip.
        assertEquals(6 to 16, AppBox("b3", "Grid", AppBoxKind.FreeGrid(null, emptyMap()), dock = DockEdge.Top).minUnits())
        assertEquals(48, TABS_STRIP_DP)
    }

    @Test
    fun undockedMinUnitsAreOneRowWhateverItsRows() {
        val bare = AppBox("b1", "Box", AppBoxKind.List(listOf(PERSONAL_ID), false))
        val card = bare.copy(look = AppBoxLook(AppBoxStyle.Card, IconSize.Small, columns = BoxColumns.Five, showTitle = true))
        val tabbed = AppBox("b2", "Tabs", AppBoxKind.List(listOf(PERSONAL_ID, WORK_ID), true), AppBoxLook(showLabels = false))
        val grid = AppBox("b3", "Grid", AppBoxKind.FreeGrid(null, emptyMap()))
        for (rows in 1..MAX_BOX_ROWS) {
            // One row of 84 dp: 6 units.
            assertEquals(6 to 6, bare.copy(rows = rows).minUnits())
            // 28 dp title, 8 dp gap and a row of 76 dp: 112 dp, 7 units.
            assertEquals(25 to 7, card.copy(rows = rows).minUnits())
            // The 48 dp strip and a row of 64 dp: 112 dp, 7 units.
            assertEquals(6 to 7, tabbed.copy(rows = rows).minUnits())
            assertEquals(6 to 6, grid.copy(rows = rows).minUnits())
        }
    }

    @Test
    fun dockedMinUnitsAndDockHeightCountItsRows() {
        val bare = AppBox("b1", "Box", AppBoxKind.List(listOf(PERSONAL_ID), false), dock = DockEdge.Bottom)
        val card = bare.copy(look = AppBoxLook(AppBoxStyle.Card, IconSize.Small, showTitle = true))
        val tabbed = AppBox("b2", "Tabs", AppBoxKind.List(listOf(PERSONAL_ID, WORK_ID), true), AppBoxLook(showLabels = false), DockEdge.Top)
        // Rows of 84 dp; 36 dp of title and gap over rows of 76 dp; the 48 dp strip over rows of 64 dp; in whole units.
        val expected = mapOf(bare to listOf(6, 11, 16, 21), card to listOf(7, 12, 17, 22), tabbed to listOf(7, 11, 15, 19))
        for ((box, units) in expected) {
            for (rows in 1..4) {
                assertEquals(units[rows - 1], box.copy(rows = rows).minUnits().second)
                assertEquals(units[rows - 1] * GRID_UNIT_DP, box.copy(rows = rows).dockHeightDp)
            }
        }
    }

    @Test
    fun rowsInCountsTheWholeRowsOfItsLookAPlacementsUnitsFit() {
        // Bare, untitled, rows of 84 dp: 96 dp fit 1, 176 dp 2, 256 dp 3; no cap at MAX_BOX_ROWS, 1600 dp fit 19.
        val plain = AppBox("b1", "Box", AppBoxKind.List(listOf(PERSONAL_ID), false), rows = 5)
        assertEquals(listOf(1, 2, 3, 19), listOf(6, 11, 16, 100).map { plain.rowsIn(it) })
        // Never below 1: 5 units are 80 dp, not a whole row.
        assertEquals(1, plain.rowsIn(5))
        assertEquals(1, plain.rowsIn(0))
        // A titled Card takes 36 dp off: 10 units, 160 dp, fit 1 row; 13 units 2; 30 units 5.
        val card = plain.copy(look = AppBoxLook(AppBoxStyle.Card, showTitle = true))
        assertEquals(listOf(1, 2, 5), listOf(10, 13, 30).map { card.rowsIn(it) })
        assertEquals(1, card.rowsIn(2))
        // A tabbed list takes its 48 dp strip off, rows of 64 dp without labels: 7 units 1, 11 units 2, 20 units 4.
        val tabbed = AppBox("b2", "Tabs", AppBoxKind.List(listOf(PERSONAL_ID, WORK_ID), true), AppBoxLook(showLabels = false), rows = 1)
        assertEquals(listOf(1, 2, 4), listOf(7, 11, 20).map { tabbed.rowsIn(it) })
        assertEquals(1, tabbed.rowsIn(3))
        // Its saved rows don't count.
        assertEquals(plain.rowsIn(16), plain.copy(rows = 1).rowsIn(16))
    }

    @Test
    fun growBoxOnATallerLookGrowsThePlacementAtItsTopLeftAndMovesANeighbourBelowIt() {
        // Bare, one row of 84 dp: 6 units, an app right under it.
        val app = GridItem(Section.App("a/a"), 0, 6, 6, 6)
        val s = withGrid().withHomeItems(GridItem(Section.AppBox("b1"), 0, 0, 24, 6), app)
        // A titled Card of Large icons: 36 dp over a 92 dp row, 8 units; the app goes to the nearest free cell, below the box.
        val grown = s.setBoxLook("b1", AppBoxLook(AppBoxStyle.Card, IconSize.Large, showTitle = true)).growBox("b1")!!
        assertEquals(listOf(GridItem(Section.AppBox("b1"), 0, 0, 24, 8), app.copy(row = 8)), grown.drawer(HOME_ID).items)
        // Undocked, more rows don't grow it: it shows as many as its placement fits.
        assertEquals(s.setBoxRows("b1", 5), s.setBoxRows("b1", 5).growBox("b1"))
        // Narrower than 4 fixed columns of 6 units, it grows across too.
        val narrow = withGrid().withHomeItems(GridItem(Section.AppBox("b1"), 0, 0, 12, 16)).fixed(BoxColumns.Four).growBox("b1")!!
        assertEquals(GridItem(Section.AppBox("b1"), 0, 0, 24, 16), narrow.drawer(HOME_ID).items.single())
        // Already as big, or on no drawer: unchanged.
        val big = withGrid().withHomeItems(GridItem(Section.AppBox("b1"), 0, 0, 24, 30)).setBoxRows("b1", 5)
        assertEquals(big, big.growBox("b1"))
        assertEquals(withGrid().setBoxRows("b1", 5), withGrid().setBoxRows("b1", 5).growBox("b1"))
    }

    @Test
    fun growBoxRefusesWithNullAndTheDrawerWhereItHasNoRoom() {
        // A titled Card of Large icons is 8 units, the box's placements 6.
        val taller = AppBoxLook(AppBoxStyle.Card, IconSize.Large, showTitle = true)
        // Home full: the box over its top 6 units, 28 apps in the 42 below, 4 rows left at the bottom.
        val apps = (0 until 28).map { GridItem(Section.App("a/$it"), it % 4 * 6, 6 + it / 4 * 6, 6, 6) }
        val full = withGrid().withHomeItems(GridItem(Section.AppBox("b1"), 0, 0, 24, 6), *apps.toTypedArray()).setBoxLook("b1", taller)
        val refused = mutableListOf<String>()
        assertNull(full.growBox("b1") { refused += it.name })
        assertEquals(listOf("Home"), refused)
        // At the grid's bottom it would cross the edge at its top-left, though there is room above.
        val low = withGrid().withHomeItems(GridItem(Section.AppBox("b1"), 0, 46, 24, 6)).setBoxLook("b1", taller)
        assertNull(low.growBox("b1"))
        // On a screen whose grid is 24 units tall, rows 18 to 26 don't fit.
        val top = withGrid().withHomeItems(GridItem(Section.AppBox("b1"), 0, 18, 24, 6)).setBoxLook("b1", taller)
        assertEquals(24, top.gridSizeOf(HOME_ID, ScreenDp(411, 400)).second)
        assertNull(top.growBox("b1", ScreenDp(411, 400)))
        assertEquals(8, top.growBox("b1")!!.drawer(HOME_ID).items.single().height)
    }

    @Test
    fun gridSizeOfSubtractsADockedBoxOnlyOnTheDrawersItDocksOn() {
        assertEquals(24 to 52, base.gridSizeOf(HOME_ID))
        val s = base.addAppBox("Box", AppBoxKind.List(listOf(WORK_ID), false)).setDock("b1", DockEdge.Bottom)
            .setDockOn("b1", "apps", true).setBoxRows("b1", 2)
        // Two rows of 84 dp, in whole units: 11, (860 - 176 - 16) / 16.
        assertEquals(24 to 41, s.gridSizeOf("apps"))
        assertEquals(24 to 52, s.gridSizeOf(HOME_ID))
        // A shown title line and a Card's gap too: 204 dp, 13 units, (860 - 208 - 16) / 16.
        val titled = s.setBoxLook("b1", AppBoxLook(AppBoxStyle.Card, showTitle = true))
        assertEquals(24 to 39, titled.gridSizeOf("apps"))
        // Bare boxes too: 196 dp, 13 units.
        assertEquals(24 to 39, s.setBoxLook("b1", AppBoxLook(AppBoxStyle.Bare, showTitle = true)).gridSizeOf("apps"))
        // Its own look's rows: Small icons without labels are 56 dp, 112 dp, 7 units: (860 - 112 - 16) / 16.
        assertEquals(24 to 45, s.setBoxLook("b1", AppBoxLook(iconSize = IconSize.Small, showLabels = false)).gridSizeOf("apps"))
        // Adding counts the rows left: 4 under a 35-unit widget with the titled box, 6 (an app's) without.
        val full = titled.copy(drawers = titled.drawers.map { if (it.id == "apps") it.copy(items = listOf(GridItem(Section.Widget(1), 0, 0, 24, 35))) else it })
        assertNull(full.pinApp("apps", "a/A"))
        assertEquals(GridItem(Section.App("a/A"), 0, 35, 6, 6), full.setBoxLook("b1", AppBoxLook()).pinApp("apps", "a/A")!!.drawer("apps").items.last())
    }

    @Test
    fun gridSizeOfSubtractsExactlyTheDockedBoxesDockHeights() {
        val looks = listOf(
            AppBoxLook(AppBoxStyle.Card, showTitle = true),
            AppBoxLook(AppBoxStyle.Card),
            AppBoxLook(AppBoxStyle.Bare, showTitle = true),
            AppBoxLook(AppBoxStyle.Bare),
        )
        val s = looks.foldIndexed(base) { i, acc, look ->
            val id = "b${i + 1}"
            acc.addAppBox("Box", AppBoxKind.List(listOf(WORK_ID), false)).setBoxLook(id, look).setDock(id, DockEdge.Bottom).setDockOn(id, "apps", true)
        }
        val row = rowHeightDp(IconSize.Medium, true)
        // A docked box is the whole units of its rows, 3 by default, its title line when shown, and a Card's gap.
        assertEquals(
            listOf(3 * row + BOX_TITLE_DP + BOX_GAP_DP, 3 * row + BOX_GAP_DP, 3 * row + BOX_TITLE_DP, 3 * row).map { unitsFor(it) * GRID_UNIT_DP },
            s.appBoxes.drop(1).map { it.dockHeightDp },
        )
        assertEquals(listOf(288, 272, 288, 256), s.appBoxes.drop(1).map { it.dockHeightDp })
        val docked = s.dockHeightDp("apps", DockEdge.Bottom)
        assertEquals(s.appBoxes.drop(1).sumOf { it.dockHeightDp }, docked)
        // Exactly 5 units over the docks and the 16 dp inset fit; 1 dp less fits 4.
        val exact = ScreenDp(DEFAULT_SCREEN.width, 16 + docked + 5 * GRID_UNIT_DP)
        assertEquals(5, s.gridSizeOf("apps", exact).second)
        assertEquals(4, s.gridSizeOf("apps", exact.copy(height = exact.height - 1)).second)
        assertEquals(autoGridSize(DEFAULT_SCREEN.width, DEFAULT_SCREEN.height - docked), s.gridSizeOf("apps"))
    }

    @Test
    fun placeAppBoxShrinksAFreeGridToTheFreeRowsButNotUnderItsLeastHeight() {
        // Two titled app rows want 13 units, one row (its least) 8; the grid is 52 rows tall.
        val twoRows = withGrid().setBoxRows("b1", 2).setBoxLook("b1", AppBoxLook(AppBoxStyle.Card, showTitle = true))
        assertEquals(8, twoRows.box("b1").minUnits().second)
        fun placed(taken: Int) = twoRows.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, taken)).placeAppBox(HOME_ID, "b1", apps = games)
            ?.drawer(HOME_ID)?.items?.last()
        // 10 rows free: it goes in 10 tall, below the widget.
        assertEquals(GridItem(Section.AppBox("b1"), 0, 42, 24, 10), placed(42))
        // 7 rows free, under its least height: no room.
        assertNull(placed(45))
    }

    @Test
    fun placeAppBoxGivesATitledFreeGridUnitsForItsStrip() {
        val four = games.take(4)
        fun placed(look: AppBoxLook) = withGrid().setBoxRows("b1", 1).setBoxLook("b1", look).placeAppBox(HOME_ID, "b1", apps = four)!!.drawer(HOME_ID).items.last().height
        // One app row and the title and gap: 84 + 28 + 8 dp, 8 units; without the Card's gap 7.
        assertEquals(8, placed(AppBoxLook(AppBoxStyle.Card, showTitle = true)))
        assertEquals(7, placed(AppBoxLook(AppBoxStyle.Bare, showTitle = true)))
        // Untitled, its app rows and a Card's gap: 92 and 84 dp, both 6 units.
        assertEquals(6, placed(AppBoxLook(AppBoxStyle.Card)))
        assertEquals(6, placed(AppBoxLook(AppBoxStyle.Bare)))
        // Two app rows titled: 2 * 84 + 36 dp, 13 units.
        val titledTwo = withGrid().setBoxRows("b1", 2).setBoxLook("b1", AppBoxLook(AppBoxStyle.Card, showTitle = true)).placeAppBox(HOME_ID, "b1", apps = games)!!
        assertEquals(13, titledTwo.drawer(HOME_ID).items.last().height)
        // Small icons without labels are 56 dp rows: 56 + 28 + 8 dp, 6 units.
        assertEquals(6, placed(AppBoxLook(AppBoxStyle.Card, IconSize.Small, showLabels = false, showTitle = true)))
        // Its saved rows don't count: with 3, one row of apps still needs 6 units.
        assertEquals(6, withGrid().placeAppBox(HOME_ID, "b1", apps = four)!!.drawer(HOME_ID).items.last().height)
        // Still at most the grid's rows.
        val tall = withGrid((0 until 6).associate { keys[it] to Cell(0, it * 2) }).setBoxLook("b1", AppBoxLook(AppBoxStyle.Card, showTitle = true))
        assertEquals(52, tall.placeAppBox(HOME_ID, "b1", apps = games)!!.drawer(HOME_ID).items.last().height)
    }

    @Test
    fun placeAppBoxPutsAListAcrossTheFreeRowsBelowTheFirstFreeOne() {
        val one = base.setBoxRows(ALL_APPS_BOX_ID, 1)
        val s = one.withHomeItems(GridItem(Section.Search, 0, 0, 24, 4), GridItem(Section.Widget(1), 0, 18, 24, 12))
        assertEquals(GridItem(ALL_APPS_ITEM, 0, 4, 24, 14), s.placeAppBox(HOME_ID, ALL_APPS_BOX_ID)!!.drawer(HOME_ID).items.last())
        val open = one.withHomeItems(GridItem(Section.Search, 0, 0, 24, 4))
        assertEquals(GridItem(ALL_APPS_ITEM, 0, 4, 24, 48), open.placeAppBox(HOME_ID, ALL_APPS_BOX_ID)!!.drawer(HOME_ID).items.last())
        // Its saved rows don't count: with 9 it still takes the 14 free above the widget.
        assertEquals(GridItem(ALL_APPS_ITEM, 0, 4, 24, 14), s.setBoxRows(ALL_APPS_BOX_ID, 9).placeAppBox(HOME_ID, ALL_APPS_BOX_ID)!!.drawer(HOME_ID).items.last())
        // Once per drawer.
        val placed = open.placeAppBox(HOME_ID, ALL_APPS_BOX_ID)!!
        assertEquals(placed, placed.placeAppBox(HOME_ID, ALL_APPS_BOX_ID))
        assertEquals(base, base.placeAppBox("apps", ALL_APPS_BOX_ID))
        // No full-width row free.
        val full = one.withHomeItems(
            *(0 until 8).map { GridItem(Section.App("a/$it"), it % 4 * 6, it * 6, 6, 6) }.toTypedArray(), GridItem(Section.Widget(1), 0, 48, 24, 4),
        )
        assertNull(full.placeAppBox(HOME_ID, ALL_APPS_BOX_ID))
        assertEquals(base, base.placeAppBox(HOME_ID, "nope"))
        assertEquals(base, base.placeAppBox("nowhere", ALL_APPS_BOX_ID))
    }

    @Test
    fun placeAppBoxGivesAFreeGridTheUnitsItsAppsNeed() {
        val s = withGrid().setBoxRows("b1", 1)
        // Six apps in four columns (24 units of 6-unit apps): two rows, 168 dp, 11 units.
        assertEquals(GridItem(Section.AppBox("b1"), 0, 0, 24, 11), s.placeAppBox(HOME_ID, "b1", apps = games)!!.drawer(HOME_ID).items.last())
        // A saved cell on row 4 makes five rows, 420 dp.
        val low = withGrid(mapOf(keys[0] to Cell(1, 4))).setBoxRows("b1", 1)
        assertEquals(GridItem(Section.AppBox("b1"), 0, 0, 24, 27), low.placeAppBox(HOME_ID, "b1", apps = games)!!.drawer(HOME_ID).items.last())
        // At least one row, in the first free area.
        val below = s.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, 18))
        assertEquals(GridItem(Section.AppBox("b1"), 0, 18, 24, 6), below.placeAppBox(HOME_ID, "b1")!!.drawer(HOME_ID).items.last())
        assertNull(s.withHomeItems(GridItem(Section.Widget(1), 0, 0, 24, 48)).placeAppBox(HOME_ID, "b1", apps = games))
    }

    private fun LauncherSettings.fixed(count: BoxColumns) = setBoxLook("b1", box("b1").look.copy(columns = count))

    @Test
    fun columnsForIsTheFixedCountElseTheAppWidthsThatFit() {
        val box = AppBox("b1", "Grid", AppBoxKind.FreeGrid(null, emptyMap()))
        // Auto: Medium apps with labels are 6 units wide.
        assertEquals(4, box.columnsFor(24))
        assertEquals(4, box.columnsFor(29))
        assertEquals(5, box.columnsFor(30))
        assertEquals(1, box.columnsFor(3))
        // Small ones 5.
        assertEquals(5, box.copy(look = AppBoxLook(iconSize = IconSize.Small)).columnsFor(25))
        // Fixed: the count, whatever the width.
        assertEquals(6, box.copy(look = AppBoxLook(columns = BoxColumns.Six)).columnsFor(4))
        assertEquals(3, box.copy(look = AppBoxLook(columns = BoxColumns.Three)).columnsFor(90))
    }

    @Test
    fun aFixedColumnsBoxLaysOutAndPlacesByItsOwnCount() {
        // Six apps: two rows in four columns, one in seven, three in two-wide...
        val seven = withGrid().setBoxRows("b1", 1).fixed(BoxColumns.Seven)
        assertEquals(GridItem(Section.AppBox("b1"), 0, 0, 24, 6), seven.placeAppBox(HOME_ID, "b1", apps = games)!!.drawer(HOME_ID).items.last())
        val three = withGrid().setBoxRows("b1", 1).fixed(BoxColumns.Three)
        assertEquals(GridItem(Section.AppBox("b1"), 0, 0, 24, 11), three.placeAppBox(HOME_ID, "b1", apps = games)!!.drawer(HOME_ID).items.last())
        val box = seven.box("b1")
        assertEquals(Cell(5, 0), freeGridLayout(box, games, box.columnsFor(4))[5].second)
    }

    @Test
    fun aFixedColumnsBoxMovesAndTakesNewAppsInsideItsOwnCount() {
        val wide = withGrid(mapOf(keys[0] to Cell(0, 0))).fixed(BoxColumns.Six)
        // Column 5 is inside six although the drawer has four; column 6 is not.
        assertEquals(Cell(5, 1), wide.moveBoxApp("b1", keys[0], Cell(5, 1)).cells("b1")[keys[0]])
        assertEquals(wide, wide.moveBoxApp("b1", keys[0], Cell(6, 0)))
        val narrow = withGrid(mapOf(keys[0] to Cell(0, 0))).fixed(BoxColumns.Three)
        assertEquals(narrow, narrow.moveBoxApp("b1", keys[0], Cell(3, 0)))
        // A joining app takes the first free cell within three columns.
        val full = withGrid(mapOf("x/X" to Cell(0, 0), "y/Y" to Cell(1, 0), "w/W" to Cell(2, 0))).fixed(BoxColumns.Three)
        assertEquals(Cell(0, 1), full.setInGroup("g1", "z/Z", true).cells("b1")["z/Z"])
        val gap = withGrid(mapOf("x/X" to Cell(0, 0), "y/Y" to Cell(1, 0), "w/W" to Cell(2, 0), "v/V" to Cell(3, 0))).fixed(BoxColumns.Seven)
        assertEquals(Cell(4, 0), gap.setInGroup("g1", "z/Z", true).cells("b1")["z/Z"])
    }

    @Test
    fun freeGridLayoutKeepsSavedCellsAndPutsTheRestInTheFirstFreeCells() {
        val box = AppBox("b1", "Grid", AppBoxKind.FreeGrid("g1", mapOf(keys[0] to Cell(1, 0), keys[1] to Cell(5, 0), keys[2] to Cell(1, 0), keys[4] to Cell(0, 2))))
        assertEquals(
            listOf(
                games[0] to Cell(1, 0),
                // Saved past the four columns.
                games[1] to Cell(0, 0),
                // Its saved cell taken already.
                games[2] to Cell(2, 0),
                games[3] to Cell(3, 0),
                games[4] to Cell(0, 2),
                games[5] to Cell(0, 1),
            ),
            freeGridLayout(box, games, 4),
        )
        // Wide enough, the one past four keeps its cell.
        assertEquals(Cell(5, 0), freeGridLayout(box, games, 6)[1].second)
        assertEquals(emptyList<Pair<AppEntry, Cell>>(), freeGridLayout(ALL_APPS_BOX, games, 4))
    }

    @Test
    fun sidewaysFreeGridLayoutFillsDownTheRowsColumnByColumnAndKeepsSavedCellsInsideTheRows() {
        val empty = AppBox("b1", "Grid", AppBoxKind.FreeGrid("g1", emptyMap()))
        assertEquals(
            listOf(Cell(0, 0), Cell(0, 1), Cell(1, 0), Cell(1, 1), Cell(2, 0)),
            freeGridLayout(empty, games.take(5), 4, rows = 2).map { it.second },
        )
        // Row 3 is outside the two rows: relocated to the first free cell; column 9, row 1 is kept, past the four columns.
        val saved = AppBox("b1", "Grid", AppBoxKind.FreeGrid("g1", mapOf(keys[0] to Cell(0, 3), keys[1] to Cell(9, 1))))
        assertEquals(
            listOf(games[0] to Cell(0, 0), games[1] to Cell(9, 1), games[2] to Cell(0, 1), games[3] to Cell(1, 0)),
            freeGridLayout(saved, games.take(4), 4, rows = 2),
        )
        // Scrolling down, the same saved cells: column 9 is outside the four columns, row 3 is kept.
        assertEquals(listOf(Cell(0, 3), Cell(0, 0), Cell(1, 0), Cell(2, 0)), freeGridLayout(saved, games.take(4), 4).map { it.second })
    }

    @Test
    fun sidewaysMoveBoxAppGoesPastTheColumnsButNotOutsideTheRows() {
        val s = withGrid(mapOf(keys[0] to Cell(0, 0)))
        assertEquals(Cell(9, 1), s.moveBoxApp("b1", keys[0], Cell(9, 1), rows = 2).cells("b1")[keys[0]])
        assertEquals(s, s.moveBoxApp("b1", keys[0], Cell(1, 2), rows = 2))
        assertEquals(s, s.moveBoxApp("b1", keys[0], Cell(-1, 0), rows = 2))
        // Scrolling down, column 9 is outside the box's four columns.
        assertEquals(s, s.moveBoxApp("b1", keys[0], Cell(9, 1)))
    }

    private val dailyNews = Section.Shortcut("atlas", "daily", "Daily news")
    private val newsKey = shortcutMemberKey(dailyNews.key)

    @Test
    fun freeGridLayoutPlacesAShortcutMemberAtItsSavedCell() {
        val box = AppBox("b1", "Grid", AppBoxKind.FreeGrid("g1", mapOf(newsKey to Cell(3, 1))))
        val layout = freeGridLayout(box, listOf(GroupItem.App(games[0]), GroupItem.Shortcut(dailyNews)), 4)

        assertEquals(listOf(GroupItem.App(games[0]) to Cell(0, 0), GroupItem.Shortcut(dailyNews) to Cell(3, 1)), layout)
    }

    @Test
    fun aShortcutMemberIsDroppedOnAnotherCellLikeAnApp() {
        val s = base.addGroup("Games").addAppBox("Grid", AppBoxKind.FreeGrid("g1", mapOf(newsKey to Cell(0, 0))))
        val items = listOf(GroupItem.Shortcut(dailyNews))
        val dropped = s.dropBoxApp("b1", newsKey, Cell(2, 1), items, 4)!!

        assertEquals(Cell(2, 1), dropped.cells("b1")[newsKey])
        assertEquals(listOf(GroupItem.Shortcut(dailyNews) to Cell(2, 1)), freeGridLayout(dropped.box("b1"), items, 4))
    }

    @Test
    fun freeGridAppsListsTheGroupsShortcutsAmongItsAppsInGroupOrderAndHidesAnUninstalledAppsShortcut() {
        val s = withGrid().setShortcutInGroup("g1", dailyNews, true)
            .setShortcutInGroup("g1", Section.Shortcut("gone", "x", "Gone"), true)
        val shown = s.freeGridApps(s.box("b1"), games.take(2))

        // Atlas's shortcut stays; the group's other apps aren't installed here, and Gone's app isn't.
        assertEquals(listOf(GroupItem.App(games[0]), GroupItem.App(games[1]), GroupItem.Shortcut(dailyNews)), shown)
    }

    @Test
    fun aShortcutJoiningAGroupGetsTheFirstFreeCellInEachFreeGridOnItAndOneLeavingLeavesAGap() {
        val s = base.addGroup("Games")
            .addAppBox("Grid", AppBoxKind.FreeGrid("g1", mapOf("x/X" to Cell(0, 0), "y/Y" to Cell(2, 0))))
            .addAppBox("Other", AppBoxKind.FreeGrid("g2", emptyMap()))
        val joined = s.setShortcutInGroup("g1", dailyNews, true)

        assertEquals(Cell(1, 0), joined.cells("b1")[newsKey])
        assertEquals(s.box("b2"), joined.box("b2"))
        assertEquals(Cell(1, 0), s.boxCellsAfterGroupChange("g1", newsKey, true).first { it.id == "b1" }.let { (it.kind as AppBoxKind.FreeGrid).cells[newsKey] })
        assertEquals(joined.cells("b1"), joined.setShortcutInGroup("g1", dailyNews, true).cells("b1"))
        assertEquals(mapOf("x/X" to Cell(0, 0), "y/Y" to Cell(2, 0)), joined.setShortcutInGroup("g1", dailyNews, false).cells("b1"))
    }

    @Test
    fun anAppJoiningAGroupGetsTheFirstFreeCellInEachFreeGridOnItAndOneLeavingLeavesAGap() {
        val s = base.addGroup("Games").addGroup("Chat")
            .addAppBox("Grid", AppBoxKind.FreeGrid("g1", mapOf("x/X" to Cell(0, 0), "y/Y" to Cell(2, 0))))
            .addAppBox("Narrow", AppBoxKind.FreeGrid("g1", mapOf("x/X" to Cell(0, 0), "y/Y" to Cell(1, 0))))
            .addAppBox("Chat", AppBoxKind.FreeGrid("g2", emptyMap()))
            .addAppBox("List", AppBoxKind.List(listOf("g1"), false))
            .withHomeItems(GridItem(Section.AppBox("b2"), 0, 0, 12, 18))
        val joined = s.setInGroup("g1", "z/Z", true)
        assertEquals(listOf("z/Z"), joined.groups.first { it.id == "g1" }.apps)
        assertEquals(Cell(1, 0), joined.cells("b1")["z/Z"])
        // Placed 12 units, two apps, wide: the first free of two columns.
        assertEquals(Cell(0, 1), joined.cells("b2")["z/Z"])
        assertEquals(emptyMap<String, Cell>(), joined.cells("b3"))
        assertEquals(s.box("b4"), joined.box("b4"))
        // Joining again keeps its cell.
        assertEquals(joined.cells("b1"), joined.setInGroup("g1", "z/Z", true).cells("b1"))

        val left = joined.setInGroup("g1", "x/X", false)
        assertEquals(mapOf("y/Y" to Cell(2, 0), "z/Z" to Cell(1, 0)), left.cells("b1"))
        // The gap stays: the next app takes it.
        assertEquals(Cell(0, 0), left.setInGroup("g1", "w/W", true).cells("b1")["w/W"])
    }

    @Test
    fun moveBoxAppGoesToAnEmptyCellOrSwapsWithTheAppThere() {
        val s = withGrid(mapOf(keys[0] to Cell(0, 0), keys[1] to Cell(1, 0)))
        assertEquals(mapOf(keys[0] to Cell(3, 2), keys[1] to Cell(1, 0)), s.moveBoxApp("b1", keys[0], Cell(3, 2)).cells("b1"))
        assertEquals(mapOf(keys[0] to Cell(1, 0), keys[1] to Cell(0, 0)), s.moveBoxApp("b1", keys[0], Cell(1, 0)).cells("b1"))
        // An app without a saved cell takes the cell; the one there goes back to the first free one.
        assertEquals(mapOf(keys[0] to Cell(0, 0), keys[2] to Cell(1, 0)), s.moveBoxApp("b1", keys[2], Cell(1, 0)).cells("b1"))
        // Outside the box's four columns, above it, or a list box: refused.
        assertEquals(s, s.moveBoxApp("b1", keys[0], Cell(4, 0)))
        assertEquals(s, s.moveBoxApp("b1", keys[0], Cell(0, -1)))
        assertEquals(s, s.moveBoxApp(ALL_APPS_BOX_ID, keys[0], Cell(1, 1)))
    }

    @Test
    fun setBoxGroupRefusesHiddenAndPrivateSpaceAndClearsCellsOnAChange() {
        val s = withGrid(mapOf(keys[0] to Cell(1, 1)))
        assertEquals(s, s.setBoxGroup("b1", HIDDEN_ID))
        assertEquals(s, s.setBoxGroup("b1", PRIVATE_ID))
        assertEquals(s, s.setBoxGroup("b1", "nope"))
        assertEquals(s, s.setBoxGroup("b1", "g1"))
        assertEquals(AppBoxKind.FreeGrid(PERSONAL_ID, emptyMap()), s.setBoxGroup("b1", PERSONAL_ID).box("b1").kind)
        assertEquals(AppBoxKind.FreeGrid(WORK_ID, emptyMap()), s.setBoxGroup("b1", WORK_ID).box("b1").kind)
        assertEquals(AppBoxKind.FreeGrid(null, emptyMap()), s.setBoxGroup("b1", null).box("b1").kind)
        // Not on a list box.
        assertEquals(s, s.setBoxGroup(ALL_APPS_BOX_ID, PERSONAL_ID))
    }

    @Test
    fun removeGroupDropsItFromListBoxesWhichFallBackToPersonalAndClearsFreeGrids() {
        val s = withGrid(mapOf(keys[0] to Cell(1, 0))).addGroup("Chat")
            .setBoxGroups(ALL_APPS_BOX_ID, listOf(PERSONAL_ID, "g1"))
            .addAppBox("Only games", AppBoxKind.List(listOf("g1"), true))
            .addAppBox("Chat grid", AppBoxKind.FreeGrid("g2", emptyMap()))
        val removed = s.removeGroup("g1")
        assertEquals(AppBoxKind.List(listOf(PERSONAL_ID), false), removed.box(ALL_APPS_BOX_ID).kind)
        assertEquals(AppBoxKind.FreeGrid(null, emptyMap()), removed.box("b1").kind)
        assertEquals(AppBoxKind.List(listOf(PERSONAL_ID), true), removed.box("b2").kind)
        assertEquals(s.box("b3"), removed.box("b3"))
    }

    @Test
    fun setBoxLookChangesTheLook() {
        val look = AppBoxLook(AppBoxStyle.Card, IconSize.Large, showLabels = false)
        assertEquals(look, base.setBoxLook(ALL_APPS_BOX_ID, look).appBoxes[0].look)
    }

    @Test
    fun aFreeGridRefusesDynamicGroupsButAListAcceptsThem() {
        val s = withGrid().addDynamicGroup("Often").addAppBox("List", AppBoxKind.List(listOf(PERSONAL_ID), false))
        assertEquals(s, s.setBoxGroup("b1", RECENT_ID))
        assertEquals(s, s.setBoxGroup("b1", "g2"))
        assertEquals(AppBoxKind.FreeGrid("g1", emptyMap()), s.box("b1").kind)
        assertEquals(AppBoxKind.FreeGrid(null, emptyMap()), s.addAppBox("New", AppBoxKind.FreeGrid(NEW_ID, emptyMap())).box("b3").kind)

        val listed = s.setBoxGroups("b2", listOf(RECENT_ID, "g2", PERSONAL_ID))
        assertEquals(AppBoxKind.List(listOf(RECENT_ID, "g2", PERSONAL_ID), false), listed.box("b2").kind)
    }

    @Test
    fun setBoxIdleGroupsKeepsKnownGroupsInOrderAndEmptyTurnsItOff() {
        val s = base.addGroup("Mine").addDynamicGroup("Frequent")
        val idle = { x: LauncherSettings -> (x.box(ALL_APPS_BOX_ID).kind as AppBoxKind.List).idleGroups }
        assertEquals(emptyList<String>(), idle(s))
        val dynamicId = s.groups.first { it.name == "Frequent" }.id
        val on = s.setBoxIdleGroups(ALL_APPS_BOX_ID, listOf(HIDDEN_ID, RECENT_ID, "nope", NEW_ID, dynamicId, PRIVATE_ID, RECENT_ID))
        assertEquals(listOf(HIDDEN_ID, RECENT_ID, NEW_ID, dynamicId, PRIVATE_ID), idle(on))
        assertEquals(emptyList<String>(), idle(on.setBoxIdleGroups(ALL_APPS_BOX_ID, emptyList())))
        assertEquals(emptyList<String>(), idle(on.setBoxIdleGroups(ALL_APPS_BOX_ID, listOf("nope"))))
        assertEquals(s, s.setBoxIdleGroups("zzz", listOf(RECENT_ID)))
        val grid = s.addAppBox("Grid", AppBoxKind.FreeGrid(null, emptyMap()))
        assertEquals(grid, grid.setBoxIdleGroups("b1", listOf(RECENT_ID)))
    }

    @Test
    fun removeGroupDropsItFromIdleGroupsToo() {
        val s = base.addGroup("Games").addGroup("Chat")
            .setBoxIdleGroups(ALL_APPS_BOX_ID, listOf("g1", RECENT_ID, "g2"))
            .addAppBox("Only", AppBoxKind.List(listOf(PERSONAL_ID), false, listOf("g1")))
        val removed = s.removeGroup("g1")
        assertEquals(listOf(RECENT_ID, "g2"), (removed.box(ALL_APPS_BOX_ID).kind as AppBoxKind.List).idleGroups)
        assertEquals(AppBoxKind.List(listOf(PERSONAL_ID), false), removed.box("b1").kind)
    }

    @Test
    fun placeableBoxesListsUndockedBoxesAndLeavesOutTakenOnes() {
        val s = searchOnlyBox().addAppBox("Two", AppBoxKind.List(listOf(WORK_ID), false)).addAppBox("Three", AppBoxKind.List(listOf(WORK_ID), false))
            .addAppBox("Four", AppBoxKind.List(listOf(WORK_ID), false))
        // b1 is an own box of Searching: taken.
        assertEquals(listOf("b2", "b3", "b4"), s.placeableBoxes("apps").map { it.id })
        assertEquals(false, s.placeAppBox(HOME_ID, "b3")!!.placeableBoxes(HOME_ID).any { it.id == "b3" })
        assertEquals(false, s.setDock("b4", DockEdge.Bottom).placeableBoxes("apps").any { it.id == "b4" })
        assertEquals(emptyList<AppBox>(), s.placeableBoxes("nope"))
    }

    @Test
    fun placeAppBoxGivesAFolderExactlyTheDrawersAppUnitsInTheFirstFreeCell() {
        val small = DrawerGrid(IconSize.Small, showLabels = false)
        val s = base.setGrid(HOME_ID, small).withHomeItems(GridItem(Section.App("a"), 0, 0, 4, 4)).addFolder("Games", null)
        val placed = s.placeAppBox(HOME_ID, "b1")!!.drawer(HOME_ID).items.first { it.section == Section.AppBox("b1") }
        val (w, h) = appUnits(small)
        assertEquals(GridItem(Section.AppBox("b1"), 4, 0, w, h), placed)
    }

    @Test
    fun aFolderNeverDocksNorGrowsNorChangesRows() {
        val s = base.addFolder("Games", null).placeAppBox(HOME_ID, "b1")!!
        assertEquals(s, s.setDock("b1", DockEdge.Top))
        val big = s.setBoxLook("b1", AppBoxLook(iconSize = IconSize.Large, showTitle = true, style = AppBoxStyle.Card))
        assertEquals(big, big.growBox("b1"))
        assertEquals(s, s.setBoxRows("b1", 7))
    }
}
