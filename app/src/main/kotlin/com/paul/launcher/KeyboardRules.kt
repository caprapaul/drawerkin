package com.paul.launcher

/**
 * What the keyboard does to an entry of a drawer's Normal or Searching layout as it comes up ([solveKeyboard]).
 * [MoveUp] keeps its size and is pushed up; [Shrink] gives up its height down to its least ([shrinkMinUnits]), then is
 * pushed up; both are solid and push the entries above them in their columns. [Hide] fades out as the keyboard rises.
 * [Stay] stays where it is drawn, covered by the keyboard, and fades as a pushed entry overlaps it. Pushes pass through
 * Hide and Stay entries.
 */
enum class KeyboardRule { MoveUp, Shrink, Hide, Stay }

/**
 * The rules an entry of [section] may have: Search only [KeyboardRule.MoveUp] and [KeyboardRule.Stay], as hiding or
 * squeezing it would take the field being typed in; app boxes, Search with and Quick results all four; apps,
 * shortcuts and widgets all but [KeyboardRule.Shrink].
 */
fun offeredRules(section: Section): List<KeyboardRule> = when (section) {
    Section.Search -> listOf(KeyboardRule.MoveUp, KeyboardRule.Stay)
    is Section.AppBox, Section.SearchWith, Section.QuickResults -> KeyboardRule.entries
    is Section.App, is Section.Shortcut, is Section.Widget -> listOf(KeyboardRule.MoveUp, KeyboardRule.Hide, KeyboardRule.Stay)
}

/**
 * The rule of each entry of [layout]: its own, else the default, which keeps a drawer close to sliding its whole grid
 * up: Search and every entry above it sharing a column with it (its bottom at or above Search's top) move up, the
 * rest stay. Without Search every entry stays.
 */
fun effectiveRules(layout: List<GridItem>): List<KeyboardRule> {
    val search = layout.firstOrNull { it.section == Section.Search }
    return layout.map { e ->
        val above = search != null && e.row + e.height <= search.row &&
            e.column < search.column + search.width && search.column < e.column + e.width
        e.keyboardRule ?: if (e.section == Section.Search || above) KeyboardRule.MoveUp else KeyboardRule.Stay
    }
}

/**
 * The least units tall [entry] shrinks to: an app box with [GridItem.minRows] its title line, Card gap, tabs strip and
 * that many rows of its look, as [AppBox.minUnits] counts one row; else [minResizeUnits]'s height (of [search]'s
 * looks). Never more than [entry]'s height.
 */
fun LauncherSettings.shrinkMinUnits(entry: GridItem, search: SearchConfig): Int {
    val box = (entry.section as? Section.AppBox)?.let { appBox(it.boxId) }
    val rows = entry.minRows
    // A docked box's minUnits counts its rows instead of one, so the box docked with [rows] counts those rows.
    val least = if (box != null && rows != null) box.copy(dock = DockEdge.Bottom, rows = rows).minUnits().second else minResizeUnits(entry.section, search).second
    return least.coerceAtMost(entry.height)
}

/** Where an entry shows for a keyboard: from [top] to [bottom] px in the grid (its columns don't change), at [alpha]. */
data class KeyboardPlace(val top: Float, val bottom: Float, val alpha: Float)

/**
 * Where each of [entries] shows, by [rules] (one each), with the keyboard's top at [keyboardTop] px in the grid (at or
 * below the grid's bottom, or infinite, while it is down) and [progress] (0 to 1) how far it is up. [ys] are the
 * grid's row edges in px and [minUnits] (one each) the least units a [KeyboardRule.Shrink] entry keeps.
 *
 * Each column has a floor, at first [keyboardTop]. The solid entries ([KeyboardRule.MoveUp], [KeyboardRule.Shrink]),
 * lowest drawn bottom first, end at the lowest floor of their columns when that is above their drawn bottom, so the
 * keyboard takes empty space first. A MoveUp entry keeps its height; a Shrink entry keeps its top until it would be
 * less than its [minUnits] of rows tall, then keeps that height. Each then lifts its columns' floors to its top, so
 * it pushes what is above it there, and a wide entry is pushed by the furthest-pushed entry under it. Nothing stops an
 * entry at the grid's top: pushed past it, its top goes negative. Hide and Stay entries keep their drawn rect and
 * neither push nor block. Solid entries show at alpha 1, a Hide entry at 1 - [progress], and a Stay entry less by the
 * largest share of its height a solid entry sharing a column with it overlaps, the keyboard covering it not counting.
 */
fun solveKeyboard(entries: List<GridItem>, rules: List<KeyboardRule>, minUnits: List<Int>, ys: IntArray, keyboardTop: Float, progress: Float): List<KeyboardPlace> {
    val tops = entries.map { ys[it.row].toFloat() }
    val bottoms = entries.map { ys[it.row + it.height].toFloat() }
    val floors = FloatArray(entries.maxOfOrNull { it.column + it.width } ?: 0) { keyboardTop }
    val columns = entries.map { maxOf(0, it.column) until it.column + it.width }
    val solid = entries.indices.filter { rules[it] == KeyboardRule.MoveUp || rules[it] == KeyboardRule.Shrink }
    val places = arrayOfNulls<KeyboardPlace>(entries.size)
    for (i in solid.sortedByDescending { bottoms[it] }) {
        val e = entries[i]
        val bottom = minOf(bottoms[i], columns[i].minOfOrNull { floors[it] } ?: keyboardTop)
        val top = if (rules[i] == KeyboardRule.Shrink) {
            minOf(tops[i], bottom - (ys[e.row + minUnits[i].coerceIn(1, e.height)] - ys[e.row]))
        } else {
            bottom - (bottoms[i] - tops[i])
        }
        for (c in columns[i]) floors[c] = minOf(floors[c], top)
        places[i] = KeyboardPlace(top, bottom, 1f)
    }
    val sharesColumn = { a: GridItem, b: GridItem -> a.column < b.column + b.width && b.column < a.column + a.width }
    return entries.indices.map { i ->
        places[i] ?: when (rules[i]) {
            KeyboardRule.Hide -> KeyboardPlace(tops[i], bottoms[i], 1f - progress.coerceIn(0f, 1f))
            else -> {
                val overlap = solid.filter { sharesColumn(entries[it], entries[i]) }.maxOfOrNull { j ->
                    (minOf(bottoms[i], places[j]!!.bottom) - maxOf(tops[i], places[j]!!.top)).coerceAtLeast(0f)
                } ?: 0f
                val height = bottoms[i] - tops[i]
                KeyboardPlace(tops[i], bottoms[i], if (height > 0f) (1f - overlap / height).coerceIn(0f, 1f) else 1f)
            }
        }
    }
}
