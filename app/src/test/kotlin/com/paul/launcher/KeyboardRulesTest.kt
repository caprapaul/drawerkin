package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardRulesTest {
    /** The edges of a grid of 10 rows 10 px tall: 0, 10, … 100. */
    private val ys = IntArray(11) { it * 10 }

    private val moveUp = KeyboardRule.MoveUp
    private val shrink = KeyboardRule.Shrink
    private val hide = KeyboardRule.Hide
    private val stay = KeyboardRule.Stay

    /** A widget [id] in column [column] (0 or 1, [width] wide) from row [row], [height] rows tall. */
    private fun entry(id: Int, row: Int, height: Int, column: Int = 0, width: Int = 1) = GridItem(Section.Widget(id), column, row, width, height)

    /** [solveKeyboard] of [entries] with [rules] and each Shrink entry keeping [min] units, at [keyboardTop] px up by [progress]. */
    private fun solve(entries: List<GridItem>, rules: List<KeyboardRule>, keyboardTop: Float, progress: Float = 1f, min: Int = 1) =
        solveKeyboard(entries, rules, entries.map { min }, ys, keyboardTop, progress)

    /** Each place's top and bottom. */
    private fun List<KeyboardPlace>.rects() = map { it.top to it.bottom }

    private fun place(top: Int, bottom: Int, alpha: Float = 1f) = KeyboardPlace(top.toFloat(), bottom.toFloat(), alpha)

    /** A list rows 0-5 above a pill rows 6-7, in one column. */
    private val listAndPill = listOf(entry(1, 0, 6), entry(2, 6, 2))

    @Test
    fun keyboardDownPlacesEveryEntryAsDrawn() {
        val entries = listOf(entry(1, 0, 3), entry(2, 3, 1), entry(3, 4, 2), entry(4, 6, 2), entry(5, 8, 2))
        val rules = listOf(shrink, hide, stay, moveUp, stay)
        val drawn = listOf(place(0, 30), place(30, 40), place(40, 60), place(60, 80), place(80, 100))
        assertEquals(drawn, solve(entries, rules, 100f, progress = 0f, min = 2))
        assertEquals(drawn, solve(entries, rules, Float.POSITIVE_INFINITY, progress = 0f, min = 2))
    }

    @Test
    fun theKeyboardTakesEmptySpaceFirst() {
        val pill = listOf(entry(2, 6, 2))
        // Up to the pill's bottom edge it moves nothing; one row further up it pushes the pill up a row.
        assertEquals(listOf(place(60, 80)), solve(pill, listOf(moveUp), 80f))
        assertEquals(listOf(place(55, 75)), solve(pill, listOf(moveUp), 75f))
        assertEquals(listOf(place(50, 70)), solve(pill, listOf(moveUp), 70f))
    }

    @Test
    fun aPushedEntryPushesTheOneAboveItOnceTheGapIsGone() {
        // No gap: the list rises with the pill.
        assertEquals(listOf(-10f to 50f, 50f to 70f), solve(listAndPill, listOf(moveUp, moveUp), 70f).rects())
        // A row's gap: the pill rises into it first, then the list moves with it.
        val gap = listOf(entry(1, 0, 5), entry(2, 6, 2))
        assertEquals(listOf(0f to 50f, 50f to 70f), solve(gap, listOf(moveUp, moveUp), 70f).rects())
        assertEquals(listOf(-10f to 40f, 40f to 60f), solve(gap, listOf(moveUp, moveUp), 60f).rects())
    }

    @Test
    fun aShrinkEntryGivesUpItsHeightDownToItsLeastThenIsPushed() {
        val rules = listOf(shrink, moveUp)
        // The pill rises 30 px: the list keeps its top and its bottom rises 30.
        assertEquals(listOf(0f to 30f, 30f to 50f), solve(listAndPill, rules, 50f, min = 2).rects())
        // At its least, 2 rows, it still keeps its top.
        assertEquals(listOf(0f to 20f, 20f to 40f), solve(listAndPill, rules, 40f, min = 2).rects())
        // Past that it moves up 2 rows tall.
        assertEquals(listOf(-10f to 10f, 10f to 30f), solve(listAndPill, rules, 30f, min = 2).rects())
        // A least of 4 rows: it stops shrinking at 40 px.
        assertEquals(listOf(-10f to 30f, 30f to 50f), solve(listAndPill, rules, 50f, min = 4).rects())
    }

    @Test
    fun pushesPassThroughAStayEntryWhichFadesByItsOverlap() {
        // An entry rows 0-1, a Stay entry rows 2-5 and the pill rows 6-7.
        val entries = listOf(entry(1, 0, 2), entry(2, 2, 4), entry(3, 6, 2))
        val rules = listOf(moveUp, stay, moveUp)
        // The pill halfway over the Stay entry: that keeps its rect at half alpha, and the entry above stays put.
        assertEquals(listOf(place(0, 20), place(20, 60, 0.5f), place(40, 60)), solve(entries, rules, 60f))
        // Once the pill reaches the entry above, it pushes it.
        assertEquals(listOf(place(0, 20), place(20, 60, 0.5f), place(20, 40)), solve(entries, rules, 40f))
        assertEquals(listOf(place(-10, 10), place(20, 60, 0.75f), place(10, 30)), solve(entries, rules, 30f))
    }

    @Test
    fun theKeyboardCoveringAStayEntryDoesNotFadeIt() {
        // A Stay entry rows 8-9 under the pill: the keyboard rises over it while the pill moves up.
        val entries = listOf(entry(2, 6, 2), entry(3, 8, 2))
        assertEquals(listOf(place(30, 50), place(80, 100)), solve(entries, listOf(moveUp, stay), 50f))
    }

    @Test
    fun aHideEntryFadesWithTheKeyboardAndNeverBlocks() {
        val entries = listOf(entry(1, 0, 2), entry(2, 2, 4), entry(3, 6, 2))
        val rules = listOf(moveUp, hide, moveUp)
        assertEquals(listOf(place(0, 20), place(20, 60, 0.75f), place(40, 60)), solve(entries, rules, 60f, progress = 0.25f))
        assertEquals(listOf(place(-10, 10), place(20, 60, 0f), place(10, 30)), solve(entries, rules, 30f, progress = 1f))
        assertEquals(1f, solve(entries, rules, 30f, progress = 0f)[1].alpha)
    }

    /**
     * Two columns: a 2-wide entry rows 0-1 over both; in column 0 an entry rows 2-5 above the pill rows 6-7, in column 1
     * an entry rows 2-6.
     */
    private val twoColumns = listOf(entry(1, 0, 2, 0, 2), entry(2, 2, 4, 0), entry(3, 6, 2, 0), entry(4, 2, 5, 1))
    private val allMoveUp = listOf(moveUp, moveUp, moveUp, moveUp)

    /** [entries] mirrored across a grid 2 columns wide. */
    private fun mirrored(entries: List<GridItem>) = entries.map { it.copy(column = 2 - it.column - it.width) }

    @Test
    fun aPushRisesOnlyThroughItsOwnColumnsAndAWideEntryTakesTheLargerPush() {
        // At 70 the pill rises 10 and pushes column 0 only; column 1's entry, ending at 70, stays.
        val at70 = listOf(-10f to 10f, 10f to 50f, 50f to 70f, 20f to 70f)
        assertEquals(at70, solve(twoColumns, allMoveUp, 70f).rects())
        // At 60 column 0 rises 20 and column 1 10: the wide entry rises 20.
        val at60 = listOf(-20f to 0f, 0f to 40f, 40f to 60f, 10f to 60f)
        assertEquals(at60, solve(twoColumns, allMoveUp, 60f).rects())
        // Mirrored, the larger push comes from column 1.
        assertEquals(at70, solve(mirrored(twoColumns), allMoveUp, 70f).rects())
        assertEquals(at60, solve(mirrored(twoColumns), allMoveUp, 60f).rects())
    }

    @Test
    fun aStayEntryFadesOnlyForSolidEntriesInItsColumns() {
        // A Stay entry in column 1 rows 2-6 beside the pill rising over column 0's rows: it doesn't fade.
        val rules = listOf(stay, moveUp, moveUp, stay)
        assertEquals(1f, solve(twoColumns, rules, 40f)[3].alpha)
        // The 2-wide Stay entry over both columns is wholly overlapped by column 0's entry pushed into it.
        assertEquals(0f, solve(twoColumns, rules, 40f)[0].alpha)
    }

    @Test
    fun entriesPushedPastTheTopGoNegative() {
        assertEquals(listOf(-30f to 30f, 30f to 50f), solve(listAndPill, listOf(moveUp, moveUp), 50f).rects())
        assertEquals(listOf(-80f to -20f, -20f to 0f), solve(listAndPill, listOf(moveUp, moveUp), 0f).rects())
    }

    @Test
    fun searchAndWhatIsAboveItInItsColumnsMoveUpByDefaultTheRestStay() {
        val search = GridItem(Section.Search, 0, 6, 2, 2)
        val layout = listOf(
            GridItem(Section.App("a/A"), 0, 0, 1, 3), // above, column 0
            GridItem(Section.App("b/B"), 2, 0, 2, 3), // above, but columns 2-3 only
            GridItem(Section.Widget(1), 1, 3, 2, 3), // ends on Search's top row edge, shares column 1
            search,
            GridItem(Section.Widget(2), 0, 8, 2, 2), // below
            GridItem(Section.Widget(3), 1, 0, 1, 3, keyboardRule = hide), // above, its own rule
            GridItem(ALL_APPS_ITEM, 3, 3, 1, 7, keyboardRule = shrink), // beside, its own rule
        )
        assertEquals(listOf(moveUp, stay, moveUp, moveUp, stay, hide, shrink), effectiveRules(layout))
        // Search's own rule changes only its own.
        assertEquals(listOf(moveUp, stay, moveUp, stay, stay, hide, shrink), effectiveRules(layout.map { if (it == search) it.copy(keyboardRule = stay) else it }))
        // Without Search everything without an own rule stays.
        assertEquals(listOf(stay, stay, stay, stay, hide, shrink), effectiveRules(layout - search))
    }

    @Test
    fun eachSectionIsOfferedItsRules() {
        assertEquals(listOf(moveUp, stay), offeredRules(Section.Search))
        listOf(ALL_APPS_ITEM, Section.SearchWith, Section.QuickResults).forEach {
            assertEquals(listOf(moveUp, shrink, hide, stay), offeredRules(it))
        }
        listOf(Section.App("a/A"), Section.Shortcut("p", "id", "Label"), Section.Widget(1)).forEach {
            assertEquals(listOf(moveUp, hide, stay), offeredRules(it))
        }
    }

    @Test
    fun aListBoxShrinksToOneRowOrItsMinRows() {
        // A titled, tabbed Card list of 84 dp rows: 28 dp title, 8 dp gap and 48 dp tabs above its rows.
        val look = AppBoxLook(AppBoxStyle.Card, IconSize.Medium, showLabels = true, showTitle = true)
        val box = AppBox("b1", "List", AppBoxKind.List(listOf(PERSONAL_ID), showAsTabs = true), look)
        val settings = LauncherSettings(appBoxes = listOf(ALL_APPS_BOX, box))
        val entry = GridItem(Section.AppBox("b1"), 0, 0, 24, 30)
        val search = SearchConfig()
        // One row: 168 dp, 11 units.
        assertEquals(11, settings.shrinkMinUnits(entry, search))
        // At least 3 rows: 336 dp, 21 units, but never more than the entry is tall.
        assertEquals(21, settings.shrinkMinUnits(entry.copy(minRows = 3), search))
        assertEquals(15, settings.shrinkMinUnits(entry.copy(height = 15, minRows = 3), search))
        // Other sections shrink to their least resize height, of the search's looks.
        val titled = SearchConfig(quickLook = ItemLook(showTitle = true))
        assertEquals(3 + unitsFor(BOX_TITLE_DP), settings.shrinkMinUnits(GridItem(Section.QuickResults, 0, 0, 24, 9), titled))
        assertEquals(1, settings.shrinkMinUnits(GridItem(Section.Widget(1), 0, 0, 4, 4), search))
    }

    @Test
    fun everyRebuildOfAnEntryKeepsItsRule() {
        val ruled = GridItem(ALL_APPS_ITEM, 0, 0, 4, 1, keyboardRule = shrink, minRows = 2)
        val app = GridItem(Section.App("a/A"), 0, 0, 1, 1, keyboardRule = hide)
        // packToCells grows All apps and moves what is below it.
        val packed = packToCells(listOf(ruled, app), 4, 6)
        assertEquals(listOf(shrink to 2, hide to null), packed.map { it.keyboardRule to it.minRows })
        val resolved = resolveGrid(listOf(ruled.copy(row = 9), app), 4, 6).placed
        assertEquals(listOf(shrink to 2, hide to null), resolved.map { it!!.keyboardRule to it.minRows })
        val moved = placeAt(listOf(ruled, app), 1, Cell(0, 0), 1, 1, 4, 6)!!
        assertEquals(listOf(shrink to 2, hide to null), moved.map { it.keyboardRule to it.minRows })
    }
}
