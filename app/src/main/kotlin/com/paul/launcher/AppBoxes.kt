package com.paul.launcher

import kotlin.math.floor

/** How an app box is framed: a card behind its apps, or bare apps on the drawer. */
enum class AppBoxStyle { Card, Bare }

/** The edge of the drawers a docked box sits at. */
enum class DockEdge { Top, Bottom }

/** How an app box draws its apps: its [style], whether its name shows above them ([showTitle]), icon size, whether apps show their labels and how a scrolling box [snap]s. */
data class AppBoxLook(
    val style: AppBoxStyle = AppBoxStyle.Bare,
    val iconSize: IconSize = IconSize.Medium,
    val showLabels: Boolean = true,
    val columns: BoxColumns = BoxColumns.Auto,
    val scroll: BoxScroll = BoxScroll.Auto,
    val showTitle: Boolean = false,
    val opaque: Boolean = false,
    val snap: ScrollSnap = ScrollSnap.Page,
)

/** How many equal columns a box splits its width into: Auto (null [count]) is as many app widths ([appUnits]) as fit, else [count]. */
enum class BoxColumns(val count: Int?) { Auto(null), Three(3), Four(4), Five(5), Six(6), Seven(7) }

/** Which way a box scrolls: Auto picks by its shape, else Vertical or Horizontal always. */
enum class BoxScroll { Auto, Vertical, Horizontal }

/** Whether a box [width] by [height] scrolls sideways: Auto does when it is wider than tall (any one unit). */
fun BoxScroll.horizontal(width: Int, height: Int): Boolean = when (this) {
    BoxScroll.Vertical -> false
    BoxScroll.Horizontal -> true
    BoxScroll.Auto -> width > height
}

/** The columns this box shows with: its fixed count, else as many of its look's app widths ([appUnits]) as fit [widthUnits], at least 1. */
fun AppBox.columnsFor(widthUnits: Int): Int = look.columns.count ?: maxOf(1, widthUnits / appUnits(look.iconSize, look.showLabels).first)

/**
 * The least this box spans, width by height in units: its columns (Auto counting as 1) of its look's app width
 * ([appUnits]) across, and down its title line when shown, a Card's [BOX_GAP_DP], a tabbed list's [TABS_STRIP_DP] and
 * rows of its look's [rowHeightDp], rounded up: one row undocked (it shows as many as its placement fits, [rowsIn]),
 * its [AppBox.rows] docked.
 */
fun AppBox.minUnits(): Pair<Int, Int> =
    (look.columns.count ?: 1) * appUnits(look.iconSize, look.showLabels).first to
        unitsFor(chromeDp + tabsStripDp + (if (dock == null) 1 else rows) * rowHeightDp(look.iconSize, look.showLabels))

/**
 * The rows of apps this box shows undocked in a placement [heightUnits] units tall ([GridItem.height]): as many whole
 * rows of its look as fit that many [GRID_UNIT_DP] units less its title line, Card gap and tabs strip, at least 1.
 * Counted from units, not the placement's px, so the drawer and edit mode agree.
 */
internal fun AppBox.rowsIn(heightUnits: Int): Int = rowsFitting(heightUnits * GRID_UNIT_DP.toDouble(), tabsStripDp)

/** Whether this box is a list showing its groups as tabs. */
internal val AppBox.tabbed: Boolean get() = (kind as? AppBoxKind.List)?.showAsTabs == true

/** The height in dp of this box's tabs strip: [TABS_STRIP_DP] for a tabbed list, else 0. */
internal val AppBox.tabsStripDp: Int get() = if (tabbed) TABS_STRIP_DP else 0

/** The height in dp above and around this box's apps but its tabs: its title line when shown and a Card's [BOX_GAP_DP]. */
private val AppBox.chromeDp: Int
    get() = (if (look.showTitle) BOX_TITLE_DP else 0) + (if (look.style == AppBoxStyle.Card) BOX_GAP_DP else 0)

/** How many whole rows of this box's look fit [heightDp] less its title line, Card gap and [tabsDp], at least 1. */
internal fun AppBox.rowsFitting(heightDp: Double, tabsDp: Int): Int =
    floor((heightDp - chromeDp - tabsDp) / rowHeightDp(look.iconSize, look.showLabels) + 1e-9).toInt().coerceAtLeast(1)

/** What an app box shows. */
sealed interface AppBoxKind {
    /**
     * The apps of [groups] (group ids) A to Z, as All apps lists them; with [showAsTabs], one tab per group instead.
     * [idleGroups] are the group ids it shows instead of [groups] while the drawer's search is empty (empty: off).
     */
    data class List(
        val groups: kotlin.collections.List<String>,
        val showAsTabs: Boolean,
        val idleGroups: kotlin.collections.List<String> = emptyList(),
    ) : AppBoxKind

    /**
     * The apps of group [groupId] (none while null) arranged freely: [cells] maps an app key to its cell inside the
     * box, gaps allowed.
     */
    data class FreeGrid(val groupId: String?, val cells: Map<String, Cell>) : AppBoxKind

    /**
     * The items of group [groupId] (none while null) behind one app cell, drawn as [icon]; [ownsGroup] marks a group
     * made for this folder, which goes with it ([removeAppBox]) and shares its name ([renameAppBox], [renameGroup]).
     * Never docked or resized: on a drawer it is always that drawer's [appUnits].
     */
    data class Folder(val groupId: String?, val icon: FolderIcon = FolderIcon.Grid, val ownsGroup: Boolean = false) : AppBoxKind
}

/**
 * A box of apps. Undocked, a drawer holds it like a widget, at most once, each placement its own cell and size, showing
 * as many rows of apps as the placement's height fits ([rowsIn]). Docked at [dock], it is never a drawer item: it shows
 * [rows] rows of apps (1 to [MAX_BOX_ROWS]) at that edge of the drawers in [dockOn]; [rows] matters only docked.
 */
data class AppBox(
    val id: String,
    val name: String,
    val kind: AppBoxKind,
    val look: AppBoxLook = AppBoxLook(),
    val dock: DockEdge? = null,
    val rows: Int = DEFAULT_BOX_ROWS,
    val dockOn: List<String> = emptyList(),
    val title: String = "",
)

/** The text of [AppBox]'s title line: its [AppBox.title], or its name while that is blank. */
val AppBox.shownTitle: String get() = title.ifBlank { name }

/** The rows of apps a docked box shows unless set. */
const val DEFAULT_BOX_ROWS = 3

/** The most rows of apps a docked box shows. */
const val MAX_BOX_ROWS = 12

/** The built-in box's id: it is always first in [LauncherSettings.appBoxes] and can never be removed. */
const val ALL_APPS_BOX_ID = "allApps"

/** The group ids the built-in All apps box shows by default: Personal, Work and Private space, which together cover every app. */
val DEFAULT_LIST_GROUPS = listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID)

/** The built-in "All apps" box: Personal, Work and Private space as one list, no tabs. */
val ALL_APPS_BOX = AppBox(ALL_APPS_BOX_ID, "All apps", AppBoxKind.List(DEFAULT_LIST_GROUPS, false))

/** The drawer item of the built-in box, where All apps used to be. */
val ALL_APPS_ITEM = Section.AppBox(ALL_APPS_BOX_ID)

/** The height in dp of a titled box's title line, above its apps: a Card's header strip. */
const val BOX_TITLE_DP = 28

/** The gap in dp between stacked boxes: a Card's card sits half of it in from the top and bottom of its place. */
const val BOX_GAP_DP = 8

/** The height in dp of a tabbed list's tabs strip, above its rows. */
const val TABS_STRIP_DP = 48

/**
 * How tall this box is docked, in dp: the whole units of its [AppBox.minUnits] height (its title line, Card gap, tabs
 * strip and [AppBox.rows] rows), so the drawer grids, which leave the docks this ([gridSizeOf]), keep whole unit rows.
 */
internal val AppBox.dockHeightDp: Int get() = minUnits().second * GRID_UNIT_DP

/** Box [boxId], or null. */
fun LauncherSettings.appBox(boxId: String): AppBox? = appBoxes.firstOrNull { it.id == boxId }

/** Whether a free-grid box can show group [id]: any known manual group but Hidden and Private space (dynamic groups are for lists). */
private fun LauncherSettings.freeGridGroupAllowed(id: String): Boolean =
    id != HIDDEN_ID && id != PRIVATE_ID && groups.any { it.id == id && !it.isDynamic }

/**
 * Those of [ids] that are groups here, once each, in the order lists showed them before each box had its own: dynamic
 * groups first, then the others, each in this list's order, Hidden last. A new list box starts so, and so does a saved one
 * from before ([parseBoxKind]).
 */
internal fun List<AppGroup>.inOldShownOrder(ids: List<String>): List<String> =
    filter { it.id in ids }.sortedBy { if (it.isDynamic) 0 else if (it.id == HIDDEN_ID) 2 else 1 }.map { it.id }

/** [ids] that are known groups, once each, in the order given. */
private fun LauncherSettings.knownGroups(ids: List<String>): List<String> = ids.filter { id -> groups.any { it.id == id } }.distinct()

/**
 * Adds a box called [name] showing [kind] with the next free `b<n>` id, last, on no drawer; a blank name is ignored. A
 * list's unknown groups are dropped (none left gives [DEFAULT_LIST_GROUPS]) and its groups and idle groups start in
 * [inOldShownOrder]; a free grid's group must be one it can show ([setBoxGroup]), else it has none; a folder's must be
 * known, else it has none and owns none.
 */
fun LauncherSettings.addAppBox(name: String, kind: AppBoxKind): LauncherSettings {
    if (name.isBlank()) return this
    val next = (appBoxes.mapNotNull { Regex("b(\\d+)").matchEntire(it.id)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0) + 1
    val checked = when (kind) {
        is AppBoxKind.List -> kind.copy(groups = groups.inOldShownOrder(kind.groups).ifEmpty { DEFAULT_LIST_GROUPS }, idleGroups = groups.inOldShownOrder(kind.idleGroups))
        is AppBoxKind.FreeGrid -> kind.copy(groupId = kind.groupId?.takeIf { freeGridGroupAllowed(it) })
        is AppBoxKind.Folder -> kind.groupId?.takeIf { id -> groups.any { it.id == id } }?.let { kind.copy(groupId = it) } ?: AppBoxKind.Folder(null, kind.icon)
    }
    return copy(appBoxes = appBoxes + AppBox("b$next", name, checked))
}

/** Sets box [boxId]'s title line text; a blank title is saved as "" and means "use the name". */
fun LauncherSettings.setBoxTitle(boxId: String, title: String): LauncherSettings =
    updateBox(boxId) { it.copy(title = title.ifBlank { "" }) }

/** Renames box [boxId], the built-in one too, and the group of a folder that owns it ([AppBoxKind.Folder.ownsGroup]); a blank name is ignored. */
fun LauncherSettings.renameAppBox(boxId: String, name: String): LauncherSettings {
    if (name.isBlank()) return this
    val renamed = updateBox(boxId) { it.copy(name = name) }
    val owned = ownedGroup(boxId) ?: return renamed
    return renamed.copy(groups = groups.map { if (it.id == owned) it.copy(name = name) else it })
}

/**
 * Removes box [boxId] and its placements on every drawer; the built-in box stays. A folder's owned group goes with it
 * ([removeGroup]) unless another box shows that group.
 */
fun LauncherSettings.removeAppBox(boxId: String): LauncherSettings {
    if (boxId == ALL_APPS_BOX_ID || appBox(boxId) == null) return this
    val owned = ownedGroup(boxId)
    val removed = copy(
        appBoxes = appBoxes.filter { it.id != boxId },
        drawers = drawers.map { d -> if (d.holdsBox(boxId)) d.withoutBox(boxId) else d },
    )
    return if (owned == null || removed.appBoxes.any { it.shows(owned) }) removed else removed.removeGroup(owned)
}

/** Whether this box shows group [groupId]: among a list's groups or idle groups, or as a free grid's or folder's group. */
internal fun AppBox.shows(groupId: String): Boolean = when (val k = kind) {
    is AppBoxKind.List -> groupId in k.groups || groupId in k.idleGroups
    is AppBoxKind.FreeGrid -> k.groupId == groupId
    is AppBoxKind.Folder -> k.groupId == groupId
}

/**
 * The undocked boxes, in [LauncherSettings.appBoxes] order, that are not one of drawer [drawerId]'s items and not already
 * in its Searching layout; empty for an unknown drawer.
 */
fun LauncherSettings.placeableBoxes(drawerId: String): List<AppBox> {
    val drawer = drawers.firstOrNull { it.id == drawerId } ?: return emptyList()
    val taken = drawer.items.map { it.section } + drawer.keyboard.orEmpty().map { it.section }
    return appBoxes.filter { it.dock == null && Section.AppBox(it.id) !in taken }
}

/** Shows only [ids] (known groups, dynamic ones too, in the order given) in list box [boxId]; an empty or all-unknown list is ignored. */
fun LauncherSettings.setBoxGroups(boxId: String, ids: List<String>): LauncherSettings {
    val known = knownGroups(ids)
    if (known.isEmpty()) return this
    return updateList(boxId) { it.copy(groups = known) }
}

/** Makes list box [boxId] show [ids] (known groups, dynamic ones too, in the order given) while the search is empty; an empty or all-unknown list turns it off. */
fun LauncherSettings.setBoxIdleGroups(boxId: String, ids: List<String>): LauncherSettings {
    val known = knownGroups(ids)
    return updateList(boxId) { it.copy(idleGroups = known) }
}

/**
 * Moves group [groupId] of list box [boxId]'s groups, or of its idle groups when [idle], to right before [before], or
 * last when that is null; every other id keeps its place, those the drawer doesn't show too. Unchanged when it is no list
 * box, or [groupId] or [before] isn't in that list, or [before] is [groupId].
 */
fun LauncherSettings.moveBoxGroup(boxId: String, groupId: String, before: String?, idle: Boolean = false): LauncherSettings =
    updateList(boxId) { kind ->
        val ids = if (idle) kind.idleGroups else kind.groups
        if (groupId !in ids || before == groupId || (before != null && before !in ids)) return@updateList kind
        val rest = ids - groupId
        val at = if (before == null) rest.size else rest.indexOf(before)
        val moved = rest.subList(0, at) + groupId + rest.subList(at, rest.size)
        if (idle) kind.copy(idleGroups = moved) else kind.copy(groups = moved)
    }

/** Turns list box [boxId]'s Show as tabs on or off. */
fun LauncherSettings.setBoxTabs(boxId: String, on: Boolean): LauncherSettings = updateList(boxId) { it.copy(showAsTabs = on) }

/**
 * Makes free-grid box [boxId] show group [groupId], or none when null, its saved cells cleared on a change; Hidden,
 * Private space, dynamic groups and unknown groups are refused.
 */
fun LauncherSettings.setBoxGroup(boxId: String, groupId: String?): LauncherSettings {
    if (groupId != null && !freeGridGroupAllowed(groupId)) return this
    return updateBox(boxId) { box ->
        val kind = box.kind as? AppBoxKind.FreeGrid ?: return@updateBox box
        if (kind.groupId == groupId) box else box.copy(kind = AppBoxKind.FreeGrid(groupId, emptyMap()))
    }
}

fun LauncherSettings.setBoxLook(boxId: String, look: AppBoxLook): LauncherSettings = updateBox(boxId) { it.copy(look = look) }

/**
 * Docks box [boxId] at [edge], or undocks it when null. Docking a box that wasn't docked takes it off every drawer and
 * docks it on the drawers that held it; one already docked only changes edge. Undocking leaves it on no drawer. A
 * folder never docks.
 */
fun LauncherSettings.setDock(boxId: String, edge: DockEdge?): LauncherSettings {
    val box = appBox(boxId) ?: return this
    if (box.kind is AppBoxKind.Folder) return this
    if (edge == null) return updateBox(boxId) { it.copy(dock = null, dockOn = emptyList()) }
    if (box.dock != null) return updateBox(boxId) { it.copy(dock = edge) }
    val section = Section.AppBox(boxId)
    val holding = drawers.filter { d -> d.items.any { it.section == section } }.map { it.id }
    return copy(
        appBoxes = appBoxes.map { if (it.id == boxId) it.copy(dock = edge, dockOn = holding) else it },
        drawers = drawers.map { d -> if (d.holdsBox(boxId)) d.withoutBox(boxId) else d },
    )
}

/** Shows docked box [boxId] on drawer [drawerId] or not; ignored for an undocked box or an unknown drawer. */
fun LauncherSettings.setDockOn(boxId: String, drawerId: String, on: Boolean): LauncherSettings {
    if (drawers.none { it.id == drawerId }) return this
    return updateBox(boxId) { box ->
        when {
            box.dock == null -> box
            on -> box.copy(dockOn = drawers.map { it.id }.filter { it in box.dockOn || it == drawerId })
            else -> box.copy(dockOn = box.dockOn - drawerId)
        }
    }
}

/**
 * Makes box [boxId] show [rows] rows of apps: 1 to [MAX_BOX_ROWS], and while docked no more than keep its height
 * ([AppBox.dockHeightDp], title, gap and tabs too) within half the unit rows of a drawer on [screen] before any dock (the
 * drawers' grids differ only by their docks), but at least 1. A folder is left as it is.
 */
fun LauncherSettings.setBoxRows(boxId: String, rows: Int, screen: ScreenDp = DEFAULT_SCREEN): LauncherSettings = updateBox(boxId) { box ->
    if (box.kind is AppBoxKind.Folder) return@updateBox box
    val half = autoGridSize(screen).second / 2
    val most = if (box.dock == null) MAX_BOX_ROWS else (1..MAX_BOX_ROWS).lastOrNull { box.copy(rows = it).minUnits().second <= half } ?: 1
    box.copy(rows = rows.coerceIn(1, most))
}

/**
 * These settings, just changed in box [boxId]'s rows, look or tabs, with each of the box's drawer placements grown to
 * its [AppBox.minUnits] where that is wider or taller than the placement: at its own top-left, moving what it covers as
 * [placeAt] does in the drawer's grid for [screen] ([gridSizeOf]). A placement already outside that grid takes the new
 * size where it is. Null, after calling [noRoom] with the drawer, when a grown placement would cross the grid's edge or
 * what it covers fits nowhere there. A folder's placements, always an app's size, are left as they are.
 */
fun LauncherSettings.growBox(boxId: String, screen: ScreenDp = DEFAULT_SCREEN, noRoom: (DrawerConfig) -> Unit = {}): LauncherSettings? {
    val box = appBox(boxId) ?: return this
    if (box.kind is AppBoxKind.Folder) return this
    val (minWidth, minHeight) = box.minUnits()
    val section = Section.AppBox(boxId)
    val grown = drawers.map { d ->
        val i = d.items.indexOfFirst { it.section == section }
        val item = d.items.getOrNull(i) ?: return@map d
        val width = maxOf(item.width, minWidth)
        val height = maxOf(item.height, minHeight)
        if (width == item.width && height == item.height) return@map d
        val (columns, rows) = gridSizeOf(d.id, screen)
        val inside = item.column >= 0 && item.row >= 0 && item.column + item.width <= columns && item.row + item.height <= rows
        val items = when {
            !inside -> d.items.toMutableList().also { it[i] = item.copy(width = width, height = height) }
            item.column + width > columns || item.row + height > rows -> null
            else -> placeAt(d.items, i, Cell(item.column, item.row), width, height, columns, rows)
        }
        if (items == null) {
            noRoom(d)
            return null
        }
        d.copy(items = items)
    }
    return copy(drawers = grown)
}

/**
 * The unit columns and rows drawer [drawerId] has on [screen]: [autoGridSize] for the screen's height less the docked
 * boxes shown on it, each its [AppBox.dockHeightDp].
 */
fun LauncherSettings.gridSizeOf(drawerId: String, screen: ScreenDp = DEFAULT_SCREEN): Pair<Int, Int> {
    val docked = appBoxes.filter { it.dock != null && drawerId in it.dockOn }.sumOf { it.dockHeightDp }
    return autoGridSize(screen.width, screen.height - docked)
}

/**
 * Places box [boxId] on drawer [drawerId], in its grid for [screen] ([gridSizeOf], [resolveGrid]: hidden items and apps
 * missing from [installed], null for no filtering, take no cell), full width: a list over the first free full-width
 * unit row and every free one right below it; a free grid over the units the app rows [freeGridLayout] of its group's
 * [apps] needs (of its own look's [rowHeightDp]) take, plus its title line and Card gap (at most the grid's), in the
 * first free area. Either is at least its [AppBox.minUnits] tall. A folder takes the drawer's [appUnits] in the first
 * free cell, as [pinApp] does. Null when there is no room; unchanged when the drawer or box is unknown, the box is
 * docked or the drawer holds it already.
 */
fun LauncherSettings.placeAppBox(
    drawerId: String,
    boxId: String,
    screen: ScreenDp = DEFAULT_SCREEN,
    installed: Set<String>? = null,
    apps: List<AppEntry> = emptyList(),
): LauncherSettings? {
    val d = drawers.firstOrNull { it.id == drawerId } ?: return this
    val box = appBox(boxId) ?: return this
    val section = Section.AppBox(boxId)
    if (box.dock != null || d.items.any { it.section == section }) return this
    val (columns, rows) = gridSizeOf(drawerId, screen)
    val height = when (box.kind) {
        is AppBoxKind.List -> {
            val shown = resolvedInReadingOrder(d.items, columns, rows, installed).filterNotNull()
            val free = (0 until rows).filter { r -> shown.none { r >= it.row && r < it.row + it.height } }
            val first = free.firstOrNull() ?: return null
            var height = 1
            while (first + height in free) height++
            height
        }
        is AppBoxKind.FreeGrid -> {
            val layout = freeGridLayout(box, freeGridApps(box, apps), box.columnsFor(columns))
            val appRows = layout.maxOfOrNull { it.second.row + 1 } ?: 1
            unitsFor(box.chromeDp + appRows * rowHeightDp(box.look.iconSize, box.look.showLabels)).coerceIn(1, rows)
        }
        is AppBoxKind.Folder -> return appUnits(d.grid).let { (w, h) -> addSection(drawerId, section, w, h, screen, installed) }
    }
    return addSection(drawerId, section, columns, maxOf(height, box.minUnits().second), screen, installed, minHeight = box.minUnits().second)
}

/**
 * What free-grid [box] shows of [entries]: its group's items ([itemsOf]: apps, and for your own groups pinned shortcuts
 * whose app is installed), in the group's order (Personal's and Work's apps in [entries] order).
 */
fun LauncherSettings.freeGridApps(box: AppBox, entries: List<AppEntry>): List<GroupItem> {
    val groupId = (box.kind as? AppBoxKind.FreeGrid)?.groupId ?: return emptyList()
    return groups.itemsOf(groupId, entries).installedIn(entries)
}

/** The key [item] has in a free grid's cells: an [AppEntry]'s key or a [GroupItem]'s ([key]). */
internal fun freeGridKey(item: Any): String = when (item) {
    is AppEntry -> item.key
    is GroupItem -> item.key
    else -> throw IllegalArgumentException("Not a free-grid member: $item")
}

/**
 * Where free-grid [box] shows [apps] ([AppEntry]s or [GroupItem]s, its group's, in group order) in [columns] columns, or, scrolling sideways, in
 * [rows] rows when set. Down: an app keeps its saved cell while that cell's column is inside [columns] and no app before
 * it took the cell; every other app takes the first free cell in reading order, in [apps] order; rows are unbounded.
 * Sideways, the mirror: a saved cell is kept while its row is inside [rows], every other app takes the first free cell
 * down the rows of column 0, then column 1, ...; columns are unbounded. In [apps] order; none for a list box.
 */
fun <T : Any> freeGridLayout(box: AppBox, apps: List<T>, columns: Int, rows: Int? = null): List<Pair<T, Cell>> {
    val kind = box.kind as? AppBoxKind.FreeGrid ?: return emptyList()
    val cols = columns.coerceAtLeast(1)
    val across = rows?.coerceAtLeast(1)
    val inside = { c: Cell -> c.column >= 0 && c.row >= 0 && if (across == null) c.column < cols else c.row < across }
    val cellOf = { i: Int -> if (across == null) Cell(i % cols, i / cols) else Cell(i / across, i % across) }
    val indexOf = { c: Cell -> if (across == null) c.row * cols + c.column else c.column * across + c.row }
    val taken = mutableSetOf<Cell>()
    val kept = apps.map { app -> kind.cells[freeGridKey(app)]?.takeIf { inside(it) && taken.add(it) } }
    var next = 0
    return apps.mapIndexed { i, app ->
        val cell = kept[i] ?: generateSequence(next) { it + 1 }.map(cellOf).first { it !in taken }.also {
            taken += it
            next = indexOf(it) + 1
        }
        app to cell
    }
}

/**
 * The columns free-grid [box] shows with ([AppBox.columnsFor]): its fixed count, else those of the narrowest of its
 * placements and its dock drawers' widths, else Home's, in units for [screen].
 */
private fun LauncherSettings.boxColumns(box: AppBox, screen: ScreenDp = DEFAULT_SCREEN): Int {
    box.look.columns.count?.let { return it }
    val section = Section.AppBox(box.id)
    val widths = drawers.flatMap { d -> d.items.filter { it.section == section }.map { it.width } } +
        drawers.filter { it.id in box.dockOn }.map { gridSizeOf(it.id, screen).first }
    return box.columnsFor(widths.minOrNull() ?: gridSizeOf(HOME_ID, screen).first)
}

/**
 * Free-grid boxes on group [groupId] after member [key] (an app's key or a [shortcutMemberKey]) joined it ([inGroup]) or left it: one that joined gets, in each
 * that has no cell for it, the first free cell in reading order among the saved ones; one that left loses its cell,
 * leaving a gap.
 */
internal fun LauncherSettings.boxCellsAfterGroupChange(groupId: String, key: String, inGroup: Boolean): List<AppBox> = appBoxes.map { box ->
    val kind = box.kind as? AppBoxKind.FreeGrid
    when {
        kind == null || kind.groupId != groupId -> box
        !inGroup -> if (key in kind.cells) box.copy(kind = kind.copy(cells = kind.cells - key)) else box
        key in kind.cells -> box
        else -> {
            val cols = boxColumns(box)
            val taken = kind.cells.values.toSet()
            val cell = generateSequence(0) { it + 1 }.map { Cell(it % cols, it / cols) }.first { it !in taken }
            box.copy(kind = kind.copy(cells = kind.cells + (key to cell)))
        }
    }
}

/**
 * Moves app [key] of free-grid box [boxId] to [cell]: onto an empty cell, or swapping with the app saved there. A cell
 * left of or above the box is refused, and so is one outside the box's columns, or, in a box scrolling sideways in
 * [rows] rows (when set), outside those rows.
 */
fun LauncherSettings.moveBoxApp(boxId: String, key: String, cell: Cell, rows: Int? = null): LauncherSettings {
    if (cell.column < 0 || cell.row < 0) return this
    if (rows != null && cell.row >= rows) return this
    return updateBox(boxId) { box ->
        val kind = box.kind as? AppBoxKind.FreeGrid ?: return@updateBox box
        if (rows == null && cell.column >= boxColumns(box)) return@updateBox box
        val from = kind.cells[key]
        val other = kind.cells.entries.firstOrNull { it.value == cell && it.key != key }?.key
        var cells = kind.cells + (key to cell)
        if (other != null) cells = if (from != null) cells + (other to from) else cells - other
        box.copy(kind = kind.copy(cells = cells))
    }
}

/**
 * The boxes after group [id] is removed: free grids and folders on it show no group (a folder owning none), and lists
 * drop it (one left without groups shows Personal).
 */
internal fun List<AppBox>.withoutGroup(id: String): List<AppBox> = map { box ->
    when (val kind = box.kind) {
        is AppBoxKind.FreeGrid -> if (kind.groupId == id) box.copy(kind = AppBoxKind.FreeGrid(null, emptyMap())) else box
        is AppBoxKind.Folder -> if (kind.groupId == id) box.copy(kind = kind.copy(groupId = null, ownsGroup = false)) else box
        is AppBoxKind.List ->
            if (id in kind.groups || id in kind.idleGroups) {
                box.copy(kind = kind.copy(groups = (kind.groups - id).ifEmpty { listOf(PERSONAL_ID) }, idleGroups = kind.idleGroups - id))
            } else {
                box
            }
    }
}

internal inline fun LauncherSettings.updateBox(boxId: String, change: (AppBox) -> AppBox): LauncherSettings {
    if (appBox(boxId) == null) return this
    return copy(appBoxes = appBoxes.map { if (it.id == boxId) change(it) else it })
}

private inline fun LauncherSettings.updateList(boxId: String, crossinline change: (AppBoxKind.List) -> AppBoxKind.List): LauncherSettings =
    updateBox(boxId) { box -> (box.kind as? AppBoxKind.List)?.let { box.copy(kind = change(it)) } ?: box }
