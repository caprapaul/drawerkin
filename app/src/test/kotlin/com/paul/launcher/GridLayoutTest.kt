package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GridLayoutTest {
    private fun app(n: Int) = Section.App("app$n")

    /** [app] [n] as an item to pack: only its size counts. */
    private fun a(n: Int) = GridItem(app(n), 0, 0, 1, 1)

    private fun apps(count: Int) = (0 until count).map(::a)

    private val search = GridItem(Section.Search, 0, 0, 1, 1)
    private val allApps = GridItem(ALL_APPS_ITEM, 0, 0, 1, 1)

    /** Widget [id] as an item to pack, [rows] tall and [cols] wide (by default wider than any grid: the full width). */
    private fun sizedWidget(id: Int, rows: Int, cols: Int = 99) = GridItem(Section.Widget(id), 0, 0, cols, rows)

    /** The placements as (column, row, width, height), in item order. */
    private fun pack(items: List<GridItem>, columns: Int) = packGrid(items, columns).map {
        listOf(it.column, it.row, it.width, it.height)
    }

    @Test
    fun appsFillRowsInOrder() {
        assertEquals(
            listOf(listOf(0, 0, 1, 1), listOf(1, 0, 1, 1), listOf(2, 0, 1, 1), listOf(0, 1, 1, 1), listOf(1, 1, 1, 1)),
            pack(apps(5), 3),
        )
        assertEquals(listOf(0, 1, 2, 3, 4), packGrid(apps(5), 3).map { it.index })
    }

    @Test
    fun widgetBesideApps() {
        // home-edit.png: a 4×2 clock with Phone and Messages beside it, then a 2×2 weather with apps beside and below.
        val items = listOf(sizedWidget(1, 2, 4), a(0), a(1), sizedWidget(2, 2, 2)) + apps(9)
        assertEquals(
            listOf(
                listOf(0, 0, 4, 2), listOf(4, 0, 1, 1), listOf(4, 1, 1, 1),
                listOf(0, 2, 2, 2), listOf(2, 2, 1, 1), listOf(3, 2, 1, 1), listOf(4, 2, 1, 1),
                listOf(2, 3, 1, 1), listOf(3, 3, 1, 1), listOf(4, 3, 1, 1),
                listOf(0, 4, 1, 1), listOf(1, 4, 1, 1), listOf(2, 4, 1, 1),
            ),
            pack(items, 5),
        )
    }

    @Test
    fun twoHalfWidgetsSideBySide() {
        val items = listOf(sizedWidget(1, 2, 2), sizedWidget(2, 3, 2), a(0))
        assertEquals(listOf(listOf(0, 0, 2, 2), listOf(2, 0, 2, 3), listOf(0, 2, 1, 1)), pack(items, 4))
    }

    // Unclamped, no place would ever fit: the timeout turns that hang into a failure.
    @Test(timeout = 5_000)
    fun widgetWiderThanGridIsClamped() {
        assertEquals(listOf(listOf(0, 0, 4, 1), listOf(0, 1, 1, 1)), pack(listOf(sizedWidget(1, 1, 6), a(0)), 4))
    }

    @Test
    fun fullWidthWidgetStartsNewRow() {
        val items = listOf(a(0), a(1), sizedWidget(1, 2), sizedWidget(2, 1, 4))
        assertEquals(listOf(listOf(0, 0, 1, 1), listOf(1, 0, 1, 1), listOf(0, 1, 4, 2), listOf(0, 3, 4, 1)), pack(items, 4))
    }

    @Test
    fun searchAndAllAppsTakeRowsOfTheirOwn() {
        val items = listOf(a(0), search, a(1), allApps, a(2))
        assertEquals(
            listOf(listOf(0, 0, 1, 1), listOf(0, 1, 4, 1), listOf(0, 2, 1, 1), listOf(0, 3, 4, 1), listOf(0, 4, 1, 1)),
            pack(items, 4),
        )
    }

    @Test
    fun searchStartsBelowTheTallestItemAbove() {
        val items = listOf(a(0), sizedWidget(1, 3, 2), search)
        assertEquals(listOf(listOf(0, 0, 1, 1), listOf(1, 0, 2, 3), listOf(0, 3, 4, 1)), pack(items, 4))
    }

    @Test
    fun laterAppBackFillsGapBesideWidget() {
        // The 2×2 doesn't fit in the one column left on row 0, so it goes below; the next app fills that column.
        val items = apps(3) + sizedWidget(1, 2, 2) + apps(4)
        assertEquals(
            listOf(
                listOf(0, 0, 1, 1), listOf(1, 0, 1, 1), listOf(2, 0, 1, 1),
                listOf(0, 1, 2, 2), listOf(3, 0, 1, 1), listOf(2, 1, 1, 1), listOf(3, 1, 1, 1), listOf(2, 2, 1, 1),
            ),
            pack(items, 4),
        )
    }

    @Test
    fun laterItemsNeverGoAboveSearchOrAllApps() {
        // Row 0 has three free cells, but the apps after Search stay below it.
        val items = listOf(a(0), search, a(1), a(2))
        assertEquals(listOf(listOf(0, 0, 1, 1), listOf(0, 1, 4, 1), listOf(0, 2, 1, 1), listOf(1, 2, 1, 1)), pack(items, 4))
    }

    @Test(timeout = 5_000)
    fun emptyAndOneColumn() {
        assertEquals(emptyList<Placement>(), packGrid(emptyList(), 4))
        assertEquals(listOf(listOf(0, 0, 1, 2), listOf(0, 2, 1, 1)), pack(listOf(sizedWidget(1, 2, 3), a(0)), 1))
    }

    @Test
    fun hitCellFindsColumnAndRow() {
        // 4 columns of 100 px; rows 80, 240 (an All apps block) and then 80 px each.
        val rows = listOf(80, 240)
        assertEquals(Cell(0, 0), hitCell(0f, 0f, 400, 4, rows, 80))
        assertEquals(Cell(3, 0), hitCell(399f, 79f, 400, 4, rows, 80))
        assertEquals(Cell(1, 1), hitCell(100f, 80f, 400, 4, rows, 80))
        assertEquals(Cell(2, 1), hitCell(250f, 319f, 400, 4, rows, 80))
        assertEquals(Cell(2, 2), hitCell(250f, 320f, 400, 4, rows, 80))
        assertEquals(Cell(0, 4), hitCell(10f, 320f + 2 * 80f, 400, 4, rows, 80))
        // Outside the grid: the nearest cell.
        assertEquals(Cell(0, 0), hitCell(-50f, -50f, 400, 4, rows, 80))
        assertEquals(Cell(3, 1), hitCell(900f, 100f, 400, 4, rows, 80))
    }

    @Test
    fun hitCellSplitsColumnsLikeTheDrawer() {
        // 402 px in 4 columns: 101, 101, 100, 100.
        assertEquals(Cell(0, 0), hitCell(100.5f, 0f, 402, 4, emptyList(), 80))
        assertEquals(Cell(1, 0), hitCell(101f, 0f, 402, 4, emptyList(), 80))
        assertEquals(Cell(2, 0), hitCell(202f, 0f, 402, 4, emptyList(), 80))
        assertEquals(Cell(3, 0), hitCell(302f, 0f, 402, 4, emptyList(), 80))
    }

    /** [app] [n] at ([column], [row]), 1×1. */
    private fun at(n: Int, column: Int, row: Int) = GridItem(app(n), column, row, 1, 1)

    private fun widget(id: Int, column: Int, row: Int, width: Int, height: Int) = GridItem(Section.Widget(id), column, row, width, height)

    @Test
    fun resolveKeepsItemsInTheGridAndTheirGaps() {
        val items = listOf(at(0, 0, 0), widget(1, 1, 1, 2, 2), at(1, 3, 3))
        assertEquals(ResolvedGrid(items, 0), resolveGrid(items, 4, 4))
    }

    @Test
    fun resolveMovesAnAppCutOffByFewerRowsToTheFirstFreeCell() {
        val items = listOf(at(0, 0, 0), at(1, 1, 0), at(2, 3, 6))
        assertEquals(ResolvedGrid(listOf(at(0, 0, 0), at(1, 1, 0), at(2, 2, 0)), 0), resolveGrid(items, 4, 4))
    }

    @Test
    fun resolveClipsAWidgetWiderThanTheGrid() {
        assertEquals(ResolvedGrid(listOf(widget(1, 0, 0, 4, 1)), 0), resolveGrid(listOf(widget(1, 0, 0, 6, 1)), 4, 4))
    }

    @Test
    fun resolveKeepsTheEarlierOfTwoItemsOnOneCell() {
        val items = listOf(at(0, 1, 1), at(1, 1, 1))
        assertEquals(ResolvedGrid(listOf(at(0, 1, 1), at(1, 0, 0)), 0), resolveGrid(items, 3, 3))
    }

    @Test
    fun resolveHidesWhatDoesNotFit() {
        // One cell left for two cut-off apps: the one saved higher up gets it, though it comes later.
        val items = listOf(at(0, 0, 0), at(1, 1, 0), at(2, 0, 1), at(3, 0, 5), at(4, 1, 3))
        assertEquals(ResolvedGrid(listOf(at(0, 0, 0), at(1, 1, 0), at(2, 0, 1), null, at(4, 1, 1)), 1), resolveGrid(items, 2, 2))
    }

    private val searchRow = GridItem(Section.Search, 0, 0, 4, 1)
    private val tallAllApps = GridItem(ALL_APPS_ITEM, 0, 1, 4, 9)

    @Test
    fun resolveCutsAllAppsToTheRowsLeftAndLeavesItsSavedSize() {
        val items = listOf(searchRow, tallAllApps)
        assertEquals(ResolvedGrid(listOf(searchRow, tallAllApps.copy(height = 5)), 0), resolveGrid(items, 4, 6))
    }

    @Test
    fun resolveGivesAllAppsItsFullHeightBackWithMoreRows() {
        assertEquals(ResolvedGrid(listOf(searchRow, tallAllApps), 0), resolveGrid(listOf(searchRow, tallAllApps), 4, 10))
    }

    @Test
    fun resolveHidesAllAppsBelowTheLastRowAndAWidgetThatDoesNotFit() {
        val belowGrid = GridItem(ALL_APPS_ITEM, 0, 5, 2, 3)
        assertEquals(ResolvedGrid(listOf(GridItem(Section.Search, 0, 0, 2, 1), null), 1), resolveGrid(listOf(GridItem(Section.Search, 0, 0, 2, 1), belowGrid), 2, 1))
        val items = listOf(GridItem(Section.Search, 0, 0, 2, 1), widget(1, 0, 1, 2, 1))
        assertEquals(ResolvedGrid(listOf(items[0], null), 1), resolveGrid(items, 2, 1))
        // With a free spot, All apps below the last row is not cut to its saved row but moved there as it is.
        val moved = listOf(GridItem(Section.Search, 0, 0, 2, 1), GridItem(ALL_APPS_ITEM, 0, 5, 2, 1))
        assertEquals(ResolvedGrid(listOf(moved[0], moved[1].copy(row = 1)), 0), resolveGrid(moved, 2, 2))
    }

    @Test
    fun firstFreeFindsAGapBetweenItems() {
        assertEquals(Cell(2, 0), firstFree(listOf(at(0, 0, 0), at(1, 1, 0), at(2, 3, 0)), 4, 2, 1, 1))
    }

    @Test
    fun firstFreeSkipsAGapTooShort() {
        // Row 0 has two free cells, row 1 is full: a 2×2 goes on row 2.
        val items = listOf(at(0, 0, 0), at(1, 1, 0), widget(1, 0, 1, 4, 1))
        assertEquals(Cell(2, 0), firstFree(items, 4, 4, 1, 1))
        assertEquals(Cell(0, 2), firstFree(items, 4, 4, 2, 2))
    }

    @Test
    fun firstFreeFitGivesFirstFreesCellAndTheFullSizeWhenItFits() {
        // Row 0 has two free cells, row 1 is full: the 2×2 fits on row 2, and the least size 1×1 doesn't shrink it.
        val items = listOf(at(0, 0, 0), at(1, 1, 0), widget(1, 0, 1, 4, 1))
        assertEquals(FreeFit(Cell(0, 2), 2, 2), firstFreeFit(items, 4, 4, 2, 2, 1, 1))
        assertEquals(FreeFit(Cell(2, 0), 1, 1), firstFreeFit(items, 4, 4, 1, 1))
    }

    @Test
    fun firstFreeFitShrinksToTheLargestSizeThatFits() {
        // The top two rows are taken: a 4×4 item with least size 2×2 goes in as 4×2 at (0, 2).
        val items = listOf(widget(1, 0, 0, 4, 2))
        assertEquals(FreeFit(Cell(0, 2), 4, 2), firstFreeFit(items, 4, 4, 4, 4, 2, 2))
    }

    @Test
    fun firstFreeFitTakesTheWiderOnAnAreaTie() {
        // Free: 2×3 at the top left and 3×2 at the bottom right of a 5×5 grid, both area 6.
        val items = listOf(widget(1, 2, 0, 3, 3), widget(2, 0, 3, 2, 2))
        assertNull(firstFree(items, 5, 5, 3, 3))
        assertEquals(FreeFit(Cell(2, 3), 3, 2), firstFreeFit(items, 5, 5, 3, 3, 1, 1))
    }

    @Test
    fun firstFreeFitIsNullWhenTheLeastSizeFitsNowhere() {
        val items = listOf(widget(1, 0, 0, 4, 2))
        assertNull(firstFreeFit(items, 4, 4, 4, 4, 2, 3))
        assertNull(firstFreeFit(items, 4, 4, 4, 4))
    }

    @Test
    fun firstFreeIsNullOnAFullGrid() {
        assertNull(firstFree(listOf(at(0, 0, 0), at(1, 1, 0), widget(1, 0, 1, 2, 1)), 2, 2, 1, 1))
    }

    @Test
    fun placeAtOnAnEmptyCellLeavesTheOthersAlone() {
        val items = listOf(at(0, 0, 0), at(1, 1, 0), at(2, 2, 0))
        assertEquals(listOf(at(0, 3, 3), at(1, 1, 0), at(2, 2, 0)), placeAt(items, 0, Cell(3, 3), 1, 1, 4, 4))
    }

    @Test
    fun placeAtMovesCoveredAppsToTheirNearestFreeCells() {
        // The 2×2 dropped on (0,0) covers app 0 and app 1: (0,2) is app 0's nearest free cell, (2,1) app 1's.
        val items = listOf(at(0, 0, 0), at(1, 1, 0), at(2, 2, 0), widget(1, 0, 2, 2, 2))
        assertEquals(
            listOf(at(0, 0, 2), at(1, 2, 1), at(2, 2, 0), widget(1, 0, 0, 2, 2)),
            placeAt(items, 3, Cell(0, 0), 2, 2, 4, 4),
        )
    }

    @Test
    fun placeAtReusesTheMovedItemsOldCells() {
        // A full 4×3 grid: the 2×2 at (2,1) dropped on (0,0); the four apps it covers take its old cells, nearest
        // first, a tie in reading order (app 1 is as near (2,2) as (3,1)).
        val apps = listOf(at(0, 0, 0), at(1, 1, 0), at(2, 2, 0), at(3, 3, 0), at(4, 0, 1), at(5, 1, 1), at(6, 0, 2), at(7, 1, 2))
        val items = apps + widget(1, 2, 1, 2, 2)
        assertEquals(
            listOf(at(0, 2, 1), at(1, 3, 1), at(2, 2, 0), at(3, 3, 0), at(4, 2, 2), at(5, 3, 2), at(6, 0, 2), at(7, 1, 2), widget(1, 0, 0, 2, 2)),
            placeAt(items, 8, Cell(0, 0), 2, 2, 4, 3),
        )
    }

    @Test
    fun placeAtClampsACellPastTheEdge() {
        val items = listOf(at(0, 0, 0), widget(1, 1, 0, 2, 2))
        assertEquals(listOf(at(0, 0, 0), widget(1, 2, 2, 2, 2)), placeAt(items, 1, Cell(3, 3), 2, 2, 4, 4))
        assertEquals(listOf(at(0, 3, 0), widget(1, 1, 0, 2, 2)), placeAt(items, 0, Cell(9, -1), 1, 1, 4, 4))
    }

    @Test
    fun placeAtRefusesWhenACoveredItemFitsNowhere() {
        val items = listOf(at(0, 0, 0), at(1, 1, 0), at(2, 0, 1), at(3, 1, 1))
        assertNull(placeAt(items, 0, Cell(0, 0), 2, 2, 2, 2))
    }

    @Test
    fun resizingAWidgetWiderPushesTheAppBesideIt() {
        val items = listOf(widget(1, 0, 0, 2, 1), at(0, 2, 0), at(1, 3, 0))
        assertEquals(listOf(widget(1, 0, 0, 3, 1), at(0, 2, 1), at(1, 3, 0)), placeAt(items, 0, Cell(0, 0), 3, 1, 4, 2))
    }

    @Test
    fun placeAtTiesGoInReadingOrder() {
        // App 0's old cell (1,1) is taken; (1,0), (0,1), (2,1) and (1,2) are all one cell away.
        val items = listOf(at(0, 0, 0), at(1, 1, 1))
        assertEquals(listOf(at(0, 1, 1), at(1, 1, 0)), placeAt(items, 0, Cell(1, 1), 1, 1, 3, 3))
    }

    @Test
    fun placeAtPlacesTheLargerCoveredItemFirst() {
        // The app 2 resized across row 0 covers app 0 at (1,0) and the 2×1 at (2,0). Only (1,1) takes the 2×1 near
        // its cell, so it goes there before app 0 can, and app 0 goes below.
        val items = listOf(at(0, 1, 0), widget(1, 2, 0, 2, 1), at(1, 0, 1), at(2, 0, 0), at(3, 3, 1))
        assertEquals(
            listOf(at(0, 1, 2), widget(1, 1, 1, 2, 1), at(1, 0, 1), GridItem(app(2), 0, 0, 4, 1), at(3, 3, 1)),
            placeAt(items, 3, Cell(0, 0), 4, 1, 4, 3),
        )
    }

    @Test
    fun packToCellsGrowsAllAppsToTheBottom() {
        assertEquals(
            listOf(GridItem(Section.Search, 0, 0, 4, 1), GridItem(ALL_APPS_ITEM, 0, 1, 4, 7)),
            packToCells(listOf(search, allApps), 4, 8),
        )
    }

    @Test
    fun packToCellsKeepsEveryPackedCell() {
        val w = Section.Widget(1)
        assertEquals(
            listOf(
                GridItem(w, 0, 0, 2, 2), GridItem(app(0), 2, 0, 1, 1), GridItem(Section.Search, 0, 2, 4, 1),
                GridItem(app(1), 0, 3, 1, 1), GridItem(ALL_APPS_ITEM, 0, 4, 4, 3), GridItem(app(2), 0, 7, 1, 1),
            ),
            packToCells(listOf(sizedWidget(1, 2, 2), a(0), search, a(1), allApps, a(2)), 4, 8),
        )
    }

    @Test
    fun packToCellsLeavesAllAppsOneRowWhenTheLayoutIsTaller() {
        assertEquals(
            listOf(
                GridItem(ALL_APPS_ITEM, 0, 0, 2, 1), GridItem(app(0), 0, 1, 1, 1), GridItem(app(1), 1, 1, 1, 1),
                GridItem(app(2), 0, 2, 1, 1),
            ),
            packToCells(listOf(allApps, a(0), a(1), a(2)), 2, 2),
        )
    }

    @Test
    fun packingSavedCellsInReadingOrderDrawsTheSameLayout() {
        // What the drawer draws from migrated cells: the cells packToCells saved, packed again in reading order.
        val random = java.util.Random(56)
        repeat(500) {
            val columns = 1 + random.nextInt(6)
            val items = (0 until random.nextInt(12)).map { i ->
                when (random.nextInt(8)) {
                    0 -> search
                    1 -> allApps
                    2, 3 -> sizedWidget(i, 1 + random.nextInt(3), 1 + random.nextInt(columns + 1))
                    else -> a(i)
                }
            }.distinct()
            val saved = packToCells(items, columns, 10)
            val order = saved.indices.sortedWith(compareBy({ saved[it].row }, { saved[it].column }))
            val before = packGrid(items, columns).map { listOf(it.column, it.row, it.width, it.height) }
            val again = packGrid(order.map { saved[it] }, columns)
            assertEquals("$items in $columns", before, order.indices.map { k -> again.first { it.index == order.indexOf(k) } }.map { listOf(it.column, it.row, it.width, it.height) })
        }
    }
}
