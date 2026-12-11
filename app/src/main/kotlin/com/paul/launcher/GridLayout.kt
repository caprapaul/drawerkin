package com.paul.launcher

/** Where item [index] of a packed list sits: from cell ([column], [row]), [width] columns by [height] rows. */
data class Placement(val index: Int, val column: Int, val row: Int, val width: Int, val height: Int)

/**
 * Packs [items] into a grid [columns] wide, one placement per item in item order.
 *
 * Apps and widgets keep their [GridItem] size (at most [columns] wide) but not their cells. Each goes in the first
 * free place where it fits, scanning cells left to right, then top to bottom; so a later item fills a gap an
 * earlier, larger one left (a 1×1 lands in the column beside a 2×2 that had to move down a row), and no gap stays
 * before an item that would fit in it.
 *
 * Search and app boxes take a full-width row of their own below everything placed before them, and nothing after
 * them goes above them. Their height is a nominal one row: the renderer draws them at their own height.
 */
fun packGrid(items: List<GridItem>, columns: Int): List<Placement> {
    val cols = columns.coerceAtLeast(1)
    val taken = mutableListOf<BooleanArray>()
    fun free(row: Int, col: Int) = row >= taken.size || !taken[row][col]
    fun take(p: Placement) {
        while (taken.size < p.row + p.height) taken += BooleanArray(cols)
        for (r in p.row until p.row + p.height) for (c in p.column until p.column + p.width) taken[r][c] = true
    }
    // The first row later items may use: just below the last Search or app box.
    var floor = 0
    return items.mapIndexed { index, item ->
        val placement = when (item.section) {
            Section.Search, is Section.AppBox -> Placement(index, 0, maxOf(floor, taken.size), cols, 1).also { floor = it.row + 1 }
            is Section.App, is Section.Shortcut, is Section.Widget, Section.SearchWith, Section.QuickResults -> {
                val width = item.width.coerceIn(1, cols)
                val height = item.height.coerceAtLeast(1)
                generateSequence(floor) { it + 1 }.firstNotNullOf { row ->
                    (0..cols - width).firstOrNull { col ->
                        (row until row + height).all { r -> (col until col + width).all { c -> free(r, c) } }
                    }?.let { Placement(index, it, row, width, height) }
                }
            }
        }
        take(placement)
        placement
    }
}

/** A cell of a packed grid: [column] from the left, [row] from the top, both from 0. */
data class Cell(val column: Int, val row: Int)

/**
 * The cell at ([x], [y]) px in a grid [width] px wide of [columns] columns split as the drawer splits them, whose
 * rows are [rowHeights] px tall from the top and [rowHeight] px each below those. Points left of, right of or above
 * the grid give its nearest cell.
 */
fun hitCell(x: Float, y: Float, width: Int, columns: Int, rowHeights: List<Int>, rowHeight: Int): Cell {
    val cols = columns.coerceAtLeast(1)
    // The edges PackedCells draws columns at: the pixels left over go one each to the first columns.
    val column = (0 until cols).lastOrNull { c -> c * (width / cols) + minOf(c, width % cols) <= x } ?: 0
    var top = 0f
    for ((row, height) in rowHeights.withIndex()) {
        if (y < top + height) return Cell(column, row)
        top += height
    }
    val below = if (y < top) 0 else ((y - top) / rowHeight.coerceAtLeast(1)).toInt()
    return Cell(column, rowHeights.size + below)
}

/**
 * An item of a drawer's grid: [section] from its top-left cell ([column], [row]), [width] columns by [height] rows.
 * [keyboardRule] is what the keyboard does to it on its layout, null for the default ([effectiveRules]); [minRows] is
 * the rows of apps an app box keeps when it shrinks ([shrinkMinUnits]), null for one.
 */
data class GridItem(
    val section: Section,
    val column: Int,
    val row: Int,
    val width: Int,
    val height: Int,
    val keyboardRule: KeyboardRule? = null,
    val minRows: Int? = null,
)

/** Where each item of a grid shows, in item order, null for an item that fits nowhere; [hidden] counts those. */
data class ResolvedGrid(val placed: List<GridItem?>, val hidden: Int)

/**
 * Where [items] show in a grid [columns] by [rows]. Each is first clipped to the grid; an app box, when its top row is
 * inside the grid, is cut to the rows from there to the last, so it stays visible. In item order, an item stays
 * on its saved cell when it lies wholly inside the grid and overlaps no item kept before it; the rest, in reading
 * order of their saved cells, go to the [firstFree] place where they fit, or are hidden when none is left.
 */
fun resolveGrid(items: List<GridItem>, columns: Int, rows: Int): ResolvedGrid {
    val grid = Occupancy(columns, rows)
    val clipped = items.map {
        val height = if (it.section is Section.AppBox && it.row in 0 until grid.rows) minOf(it.height, grid.rows - it.row) else it.height
        it.copy(width = it.width.coerceIn(1, grid.columns), height = height.coerceIn(1, grid.rows))
    }
    val placed = MutableList<GridItem?>(items.size) { null }
    clipped.forEachIndexed { i, item -> if (grid.fits(item)) placed[i] = item.also(grid::take) }
    clipped.indices.filter { placed[it] == null }.sortedWith(compareBy({ clipped[it].row }, { clipped[it].column })).forEach { i ->
        val item = clipped[i]
        placed[i] = grid.freeCells(item.width, item.height).firstOrNull()?.let { item.copy(column = it.column, row = it.row) }?.also(grid::take)
    }
    return ResolvedGrid(placed, placed.count { it == null })
}

/** The first top-left cell, in reading order, where a [width]×[height] item fits in a grid [columns] by [rows] beside [items]; null if none. */
fun firstFree(items: List<GridItem>, columns: Int, rows: Int, width: Int, height: Int): Cell? =
    Occupancy(columns, rows).apply { items.forEach(::take) }.freeCells(width, height).firstOrNull()

/** Where [firstFreeFit] puts an item: its top-left [cell] and the [width]×[height] it fits at. */
data class FreeFit(val cell: Cell, val width: Int, val height: Int)

/**
 * Where a [width]×[height] item goes in a grid [columns] by [rows] beside [items]: [firstFree]'s cell at that size
 * when it fits. Otherwise the largest size by area (the wider on a tie) from [minWidth]×[minHeight] (each clamped to 1
 * up to the size) up to the size that fits somewhere, at the first such cell in reading order; null when none does.
 */
fun firstFreeFit(items: List<GridItem>, columns: Int, rows: Int, width: Int, height: Int, minWidth: Int = width, minHeight: Int = height): FreeFit? {
    firstFree(items, columns, rows, width, height)?.let { return FreeFit(it, width, height) }
    val grid = Occupancy(columns, rows).apply { items.forEach(::take) }
    val minW = minWidth.coerceIn(1, width)
    val minH = minHeight.coerceIn(1, height)
    val down = grid.freeDown()
    var best: FreeFit? = null
    for (r in 0 until grid.rows) {
        for (c in 0 until grid.columns) {
            var room = Int.MAX_VALUE
            for (w in 1..minOf(width, grid.columns - c)) {
                room = minOf(room, down[r * grid.columns + c + w - 1])
                if (room == 0) break
                val h = minOf(room, height)
                if (w < minW || h < minH) continue
                val b = best
                if (b == null || w * h > b.width * b.height || (w * h == b.width * b.height && w > b.width)) best = FreeFit(Cell(c, r), w, h)
            }
        }
    }
    return best
}

/**
 * [items] with item [index] moved to [cell] and sized [width]×[height], in a grid [columns] by [rows]: a drop keeps
 * the size, a resize the cell. Its size is clipped to the grid and its cell clamped so it stays inside. Its old
 * cells become free. Each item it now covers, largest first, then in reading order, goes to the free top-left cell
 * nearest its own (straight-line distance, then reading order); free means covered by none of the moved item, the
 * items it doesn't cover, and the covered items already placed. Null, refusing the move, when one fits nowhere.
 */
fun placeAt(items: List<GridItem>, index: Int, cell: Cell, width: Int, height: Int, columns: Int, rows: Int): List<GridItem>? {
    val grid = Occupancy(columns, rows)
    val w = width.coerceIn(1, grid.columns)
    val h = height.coerceIn(1, grid.rows)
    val moved = items[index].copy(column = cell.column.coerceIn(0, grid.columns - w), row = cell.row.coerceIn(0, grid.rows - h), width = w, height = h)
    val result = items.toMutableList().also { it[index] = moved }
    val covered = items.indices.filter { it != index && items[it].overlaps(moved) }
    result.filterIndexed { i, _ -> i !in covered }.forEach(grid::take)
    covered.sortedWith(compareBy({ -items[it].width * items[it].height }, { items[it].row }, { items[it].column })).forEach { i ->
        val item = items[i]
        val nearest = grid.freeCells(item.width, item.height).minByOrNull { c ->
            (c.column - item.column) * (c.column - item.column) + (c.row - item.row) * (c.row - item.row)
        } ?: return null
        result[i] = item.copy(column = nearest.column, row = nearest.row).also(grid::take)
    }
    return result
}

/**
 * The layout [packGrid] gives [items] in [columns], saved cell by cell for a grid [rows] tall. The built-in All apps
 * box grows from its one row down to the grid's bottom, the items below it moving down with it; a layout already
 * [rows] tall or taller leaves it one row.
 */
fun packToCells(items: List<GridItem>, columns: Int, rows: Int): List<GridItem> {
    val placements = packGrid(items, columns)
    val extra = maxOf(0, rows - (placements.maxOfOrNull { it.row + it.height } ?: 0))
    val allApps = placements.firstOrNull { items[it.index].section == ALL_APPS_ITEM }
    return placements.map { p ->
        val grown = allApps != null && p == allApps
        val below = allApps != null && p.row > allApps.row
        items[p.index].copy(column = p.column, row = if (below) p.row + extra else p.row, width = p.width, height = if (grown) p.height + extra else p.height)
    }
}

private fun GridItem.overlaps(other: GridItem) =
    column < other.column + other.width && other.column < column + width && row < other.row + other.height && other.row < row + height

/** Which cells of a grid [columns] by [rows] (each at least 1) items cover. */
private class Occupancy(columns: Int, rows: Int) {
    val columns = columns.coerceAtLeast(1)
    val rows = rows.coerceAtLeast(1)
    private val taken = BooleanArray(this.columns * this.rows)

    fun fits(item: GridItem) = fits(item.column, item.row, item.width, item.height)

    fun fits(column: Int, row: Int, width: Int, height: Int) =
        column >= 0 && row >= 0 && column + width <= columns && row + height <= rows &&
            (row until row + height).all { r -> (column until column + width).none { c -> taken[r * columns + c] } }

    /** Marks [item]'s cells taken, those inside the grid. */
    fun take(item: GridItem) {
        for (r in maxOf(0, item.row) until minOf(rows, item.row + item.height)) {
            for (c in maxOf(0, item.column) until minOf(columns, item.column + item.width)) taken[r * columns + c] = true
        }
    }

    /** For each cell, how many free cells run down from it (0 for a taken one), row-major. */
    fun freeDown(): IntArray {
        val down = IntArray(columns * rows)
        for (r in rows - 1 downTo 0) {
            for (c in 0 until columns) {
                val i = r * columns + c
                down[i] = if (taken[i]) 0 else 1 + (if (r + 1 < rows) down[i + columns] else 0)
            }
        }
        return down
    }

    /** The top-left cells where a [width]×[height] item fits, in reading order. */
    fun freeCells(width: Int, height: Int): Sequence<Cell> =
        (0..rows - height).asSequence().flatMap { r -> (0..columns - width).asSequence().map { c -> Cell(c, r) } }
            .filter { fits(it.column, it.row, width, height) }
}
