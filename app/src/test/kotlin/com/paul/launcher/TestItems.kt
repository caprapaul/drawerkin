package com.paul.launcher

/** Wider than any grid: a widget this wide takes the full width, as one without cols did before version 4. */
internal const val FULL = 99

/** [this] as a grid item [width] by [height]; [stacked] gives it its cell. */
internal fun Section.sized(width: Int = 1, height: Int = 1) = GridItem(this, 0, 0, width, height)

/** Widget [id] as an item [rows] tall and [cols] wide, the full width when null, as its section was before version 4. */
internal fun widget(id: Int, rows: Int, cols: Int? = null) = Section.Widget(id).sized(cols ?: FULL, rows)

/**
 * [parts] one below the other in column 0, so a drawer packs them in this order, as it did a list of sections: each
 * a [Section] (1×1), a [GridItem] (its size) or a list of those.
 */
internal fun stacked(vararg parts: Any): List<GridItem> {
    fun flatten(part: Any?): List<GridItem> = when (part) {
        is GridItem -> listOf(part)
        is Section -> listOf(part.sized())
        is Iterable<*> -> part.flatMap(::flatten)
        is Array<*> -> part.flatMap(::flatten)
        else -> error("not an item: $part")
    }
    var row = 0
    return parts.flatMap(::flatten).map { item -> item.copy(column = 0, row = row).also { row += it.height } }
}

/** The drawer's sections in reading order of their cells: the order it packs them in. */
internal fun DrawerConfig.sectionOrder(): List<Section> = items.inReadingOrder().map { it.section }
