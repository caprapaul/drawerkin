package com.paul.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal const val DraggedAppTag = "draggedApp"
internal const val DropTargetTag = "dropTarget"
internal const val DragEdgeTag = "dragEdge"

/** A side of the screen a dragged app can be held at to move to another drawer, and the swipe that brings it in from there. */
enum class DragEdge(val gesture: Gesture) {
    Top(Gesture.SwipeDown),
    Bottom(Gesture.SwipeUp),
    Left(Gesture.SwipeRight),
    Right(Gesture.SwipeLeft),
}

/**
 * The one of [edges] whose strip [depth] deep along an area [width] by [height] holds ([x], [y]), beyond the edge
 * counting as in it, or null away from them all; in a corner the nearer edge wins, the first of [edges] on a tie.
 */
fun dragEdgeAt(x: Float, y: Float, width: Float, height: Float, depth: Float, edges: Collection<DragEdge> = DragEdge.entries): DragEdge? =
    edges.map {
        it to when (it) {
            DragEdge.Top -> y
            DragEdge.Bottom -> height - y
            DragEdge.Left -> x
            DragEdge.Right -> width - x
        }
    }.filter { it.second < depth }.minByOrNull { it.second }?.first

/** The drawer [edge] leads to from drawer [drawerId]: where its swipe ([DragEdge.gesture]) leads, unless that is the drawer itself or none. */
fun LauncherSettings.edgeTarget(drawerId: String, edge: DragEdge): String? =
    targetOf(drawerId, edge.gesture)?.takeIf { t -> t != drawerId && (t == HOME_ID || drawers.any { it.id == t }) }

/**
 * [this] with [section] (a [Section.App] or a [Section.Shortcut]) dropped on [cell] of drawer [toDrawerId], whose grid
 * shows [columns] by [rows] with the apps of [installed] (null for all), from drawer [fromDrawerId] where it was pinned,
 * or, for an app, from an All apps list when null, and for either, out of a folder when [fromFolder]. Works on the cells the drawer shows, as edit mode does, hidden items
 * keeping their saved cells: the target's own item for it, if it has one, moves to [cell], else a new one the target's
 * [appUnits] goes there, the items it covers moving aside ([placeAt]); one dragged from another drawer is removed
 * there. Null where [placeAt] refuses, a drawer is unknown, [section] is neither, or a shortcut has no drawer it came from
 * and isn't [fromFolder] ([dropOutOfFolder]).
 */
fun LauncherSettings.dropItem(
    fromDrawerId: String?,
    section: Section,
    toDrawerId: String,
    cell: Cell,
    columns: Int,
    rows: Int,
    installed: Set<String>?,
    fromFolder: Boolean = false,
): LauncherSettings? {
    if (section !is Section.App && section !is Section.Shortcut) return null
    if (section is Section.Shortcut && fromDrawerId == null && !fromFolder) return null
    val target = drawers.firstOrNull { it.id == toDrawerId } ?: return null
    if (fromDrawerId != null && drawers.none { it.id == fromDrawerId }) return null
    val resolved = resolvedInReadingOrder(target.items, columns, rows, installed)
    val own = target.items.indexOfFirst { it.section.sameAs(section) }
    // What placeAt moves: the shown items at their shown cells, and the item's own even where it is hidden.
    val moving = target.items.indices.filter { resolved[it] != null || it == own }
    val (width, height) = appUnits(target.grid)
    val cells = moving.map { resolved[it] ?: target.items[it] } + listOfNotNull(GridItem(section, cell.column, cell.row, width, height).takeIf { own < 0 })
    val index = if (own < 0) cells.lastIndex else moving.indexOf(own)
    val placed = placeAt(cells, index, cell, cells[index].width, cells[index].height, columns, rows) ?: return null
    val items = target.items.toMutableList()
    moving.forEachIndexed { k, i -> items[i] = placed[k] }
    if (own < 0) items += placed.last()
    val dropped = copy(drawers = drawers.map { if (it.id == toDrawerId) it.copy(items = items) else it })
    if (fromDrawerId == null || fromDrawerId == toDrawerId) return dropped
    return if (section is Section.Shortcut) dropped.removeShortcut(fromDrawerId, section.key) else dropped.unpinApp(fromDrawerId, (section as Section.App).key)
}

/**
 * [this] with member [key] (an app's key or a shortcut's member key) of free-grid box [boxId] dropped on [cell] of a
 * placement that shows [apps] ([AppEntry]s or [GroupItem]s: the box's shown ones) in [columns] columns, or, scrolling
 * sideways, in [rows] rows when set: the box first saves the cells [freeGridLayout] shows them at, a hidden app losing a saved cell a shown one is at, so [moveBoxApp] moves what the
 * placement shows: into an empty cell, or swapping with the app there. Unchanged on the app's own cell; null where the
 * app isn't shown there or the move is refused (a cell outside [columns] or the box's columns; sideways, outside [rows]).
 */
fun LauncherSettings.dropBoxApp(boxId: String, key: String, cell: Cell, apps: List<Any>, columns: Int, rows: Int? = null): LauncherSettings? {
    val box = appBox(boxId) ?: return null
    val kind = box.kind as? AppBoxKind.FreeGrid ?: return null
    if (cell.column < 0 || cell.row < 0) return null
    if (if (rows == null) cell.column >= columns else cell.row >= rows) return null
    val shown = freeGridLayout(box, apps, columns, rows).associate { freeGridKey(it.first) to it.second }
    val from = shown[key] ?: return null
    if (cell == from) return this
    val taken = shown.values.toSet()
    val cells = kind.cells.filter { (k, c) -> k in shown || c !in taken } + shown
    val synced = copy(appBoxes = appBoxes.map { if (it.id == boxId) it.copy(kind = kind.copy(cells = cells)) else it })
    return synced.moveBoxApp(boxId, key, cell, rows).takeIf { it != synced }
}

/**
 * An item being dragged: [section], a [Section.App] ([app] is its entry) or a [Section.Shortcut], pinned in drawer
 * [fromDrawerId] (a shortcut always is) or an app from an All apps list when null, or one of free-grid box [fromBoxId]'s,
 * or one of folder [fromFolderId]'s (from its popup), its icon as its cell draws it.
 */
internal data class DraggedItem(
    val section: Section,
    val app: AppEntry?,
    val fromDrawerId: String?,
    val iconDp: Int,
    val themed: Boolean,
    val fromBoxId: String? = null,
    val fromFolderId: String? = null,
) {
    companion object {
        fun app(app: AppEntry, fromDrawerId: String?, iconDp: Int, themed: Boolean, fromBoxId: String? = null) =
            DraggedItem(Section.App(app.key), app, fromDrawerId, iconDp, themed, fromBoxId)

        fun shortcut(shortcut: Section.Shortcut, fromDrawerId: String, iconDp: Int, themed: Boolean) =
            DraggedItem(shortcut, null, fromDrawerId, iconDp, themed)

        /** [item] of folder [boxId], dragged from its popup. */
        fun folderItem(item: GroupItem, boxId: String, iconDp: Int, themed: Boolean) = when (item) {
            is GroupItem.App -> DraggedItem(Section.App(item.entry.key), item.entry, null, iconDp, themed, fromFolderId = boxId)
            is GroupItem.Shortcut -> DraggedItem(item.shortcut, null, null, iconDp, themed, fromFolderId = boxId)
        }
    }
}

/** The key [this] has in a group's [AppGroup.apps]: an app's key or a shortcut's [shortcutMemberKey], null for neither. */
internal val Section.memberKey: String?
    get() = when (this) {
        is Section.App -> key
        is Section.Shortcut -> shortcutMemberKey(key)
        else -> null
    }

/** How far a drop tile reaches past each side of the icon it is round (`--size-drop-tile`: 56 dp at a 48 dp icon). */
internal val DropTileOutside = 4.dp

/**
 * Whether [center] is inside the drop tile of an item drawn in [itemRect] (both in the same px): its [iconDp] icon
 * where its cell draws it, as [AppCell] lays itself out centred in its item (8 dp above the icon, and below it, with
 * [showLabels], a 4 dp gap and a `labelMedium` line, then 8 dp), and [DropTileOutside] round it.
 */
fun dropZoneAt(center: Offset, itemRect: Rect, iconDp: Int, showLabels: Boolean, density: Density): Boolean = with(density) {
    val icon = iconDp.dp.toPx()
    val cell = 8.dp.toPx() + icon + (if (showLabels) 4.dp.toPx() + 16.sp.toPx() else 0f) + 8.dp.toPx()
    val middle = Offset(itemRect.center.x, itemRect.center.y - cell / 2f + 8.dp.toPx() + icon / 2f)
    val reach = icon / 2f + DropTileOutside.toPx()
    abs(center.x - middle.x) <= reach && abs(center.y - middle.y) <= reach
}

/** Where a drop on a drawer's grid lands: on [cell], or onto its item [onto] (an index of the drawer's items) whose drop tile ([dropZoneAt]) holds the icon's middle. */
internal data class DropSpot(val cell: Cell, val onto: Int? = null)

/**
 * A drawer's grid, a free-grid box's or an open folder's card's, as drops see it: where it was last placed
 * ([coordinates], the grid's top-left inside its inset), its column edges [xs] and row edges [ys] (each with the far
 * edge last), the part of it in view where it scrolls ([viewport]), what a drop of an app on one of its cells does, and,
 * for a card, the card ([bounds]) that takes every drop over it, on a cell or not.
 */
internal class DropTarget {
    var coordinates: LayoutCoordinates? = null
    var viewport: LayoutCoordinates? = null
    var bounds: LayoutCoordinates? = null
    var xs = IntArray(0)
    var ys = IntArray(0)
    var onDrop: (DraggedItem, Cell) -> Unit = { _, _ -> }

    /** A drawer's items at the cells its grid shows them at, by index, null for one it doesn't show; none for a box or a card. */
    var items: List<GridItem?> = emptyList()

    /** The size of the drawer's icons, whether they have labels, and the density they are drawn at, for [spotAt]. */
    var iconDp = 0
    var showLabels = false
    var density = Density(1f)

    /** What a drop on a drawer does at its [DropSpot]: by default [onDrop] on its cell. */
    var onDropAt: (DraggedItem, DropSpot) -> Unit = { item, spot -> onDrop(item, spot.cell) }

    /** The cell under [center] (root px), or null when it is outside the grid or out of view. */
    fun cellAt(center: Offset): Cell? {
        val at = coordinates?.takeIf { it.isAttached } ?: return null
        if (xs.size < 2 || ys.size < 2) return null
        viewport?.let { view ->
            if (!view.isAttached) return null
            val v = center - view.positionInRoot()
            if (v.x < 0f || v.y < 0f || v.x >= view.size.width || v.y >= view.size.height) return null
        }
        val p = center - at.positionInRoot()
        if (p.x < 0f || p.y < 0f || p.x >= xs.last() || p.y >= ys.last()) return null
        // The column and row whose edges hold the point: the last ones starting at or before it.
        return Cell((xs.size - 2 downTo 0).firstOrNull { xs[it] <= p.x } ?: 0, (ys.size - 2 downTo 0).firstOrNull { ys[it] <= p.y } ?: 0)
    }

    /**
     * The cell under [center] (root px), as [cellAt], with the item of [items] covering it when its drop tile
     * ([dropZoneAt]) holds [center]; null where [cellAt] is.
     */
    fun spotAt(center: Offset): DropSpot? {
        val cell = cellAt(center) ?: return null
        val at = coordinates ?: return null
        val onto = items.indexOfFirst { it != null && cell.column in it.column until it.column + it.width && cell.row in it.row until it.row + it.height }
        val item = items.getOrNull(onto) ?: return DropSpot(cell)
        val edge = { edges: IntArray, i: Int -> edges[i.coerceIn(0, edges.lastIndex)].toFloat() }
        val rect = Rect(edge(xs, item.column), edge(ys, item.row), edge(xs, item.column + item.width), edge(ys, item.row + item.height))
        return DropSpot(cell, onto.takeIf { dropZoneAt(center - at.positionInRoot(), rect, iconDp, showLabels, density) })
    }

    /** Whether [bounds] are placed and hold [center] (root px). */
    fun holds(center: Offset): Boolean {
        val card = bounds?.takeIf { it.isAttached } ?: return false
        val p = center - card.positionInRoot()
        return p.x >= 0f && p.y >= 0f && p.x < card.size.width && p.y < card.size.height
    }
}

/**
 * The app being dragged, if one is ([dragged]), and where the middle of its icon is ([center], root px). A drop lands
 * on the drawer [targetId] names, through the [DropTarget] it put in [targets], unless [edgeAt] puts it in an edge's
 * strip (see [DragEdgeStrips]). A free-grid box's app drops only on a cell of a placement of that box ([boxTargets]),
 * edges or not, and anywhere else goes back unchanged. Any other drop over an open folder's card ([cardAt]) is the
 * card's, on its cell under the icon or nowhere.
 */
@Stable
internal class AppDrag {
    var dragged by mutableStateOf<DraggedItem?>(null)
        private set
    var center by mutableStateOf(Offset.Zero)
        private set
    var targetId by mutableStateOf<String?>(null)

    /** The edge whose strip holds a point (root px), if one does. */
    var edgeAt by mutableStateOf<(Offset) -> DragEdge?>({ null })

    /** The pointer dragging, while one is. */
    var pointer: PointerId? = null
        private set
    val targets = HashMap<String, DropTarget>()

    /** The placements of free-grid boxes and the cards of open folders, each with its box's id. */
    val boxTargets = HashMap<DropTarget, String>()

    /** The placement of box [boxId] with a cell in view under [center] (root px), and that cell, if there is one. */
    fun boxCellAt(boxId: String, center: Offset): Pair<DropTarget, Cell>? =
        boxTargets.entries.firstNotNullOfOrNull { (target, id) -> if (id == boxId) target.cellAt(center)?.let { target to it } else null }

    /** The open folder's card holding [center] (root px), if one does. */
    fun cardAt(center: Offset): DropTarget? = boxTargets.keys.firstOrNull { it.holds(center) }

    /** Starts dragging [app] with [pointer], its icon's middle at [center]. */
    fun start(app: DraggedItem, pointer: PointerId, center: Offset) {
        this.pointer = pointer
        this.center = center
        dragged = app
    }

    fun moveBy(delta: Offset) {
        center += delta
    }

    /** Ends the drag without dropping: the system took the gesture away. */
    fun cancel() {
        dragged = null
        pointer = null
    }

    /**
     * Ends the drag, dropping the app on the target's grid where its icon is ([DropTarget.spotAt]), if that is
     * outside the strips; a box's app on the cell of its box's placement under its icon, if there is one; any other over a folder's
     * card on the card's cell under it, if there is one.
     */
    fun drop() {
        val app = dragged ?: return
        dragged = null
        pointer = null
        if (app.fromBoxId != null) {
            boxCellAt(app.fromBoxId, center)?.let { (target, cell) -> target.onDrop(app, cell) }
            return
        }
        cardAt(center)?.let { card ->
            card.cellAt(center)?.let { card.onDrop(app, it) }
            return
        }
        if (edgeAt(center) != null) return
        val target = targets[targetId] ?: return
        target.spotAt(center)?.let { target.onDropAt(app, it) }
    }
}

/** The [AppDrag] of the [AppDragHost] around, null outside one. */
internal val LocalAppDrag = staticCompositionLocalOf<AppDrag?> { null }

/** How much bigger a dragged icon is drawn than in its cell. */
private const val DraggedScale = 1.2f

/**
 * [content] where an app cell can be dragged by [drag], dropping on drawer [targetId] (nowhere while null). While a drag is on, the dragged
 * icon, alone and a little bigger, follows the finger over everything; releasing drops it. It goes on after the cell it
 * began on is gone. The cell's long press took the press, so nothing inside scrolls or swipes with it.
 */
@Composable
internal fun AppDragHost(drag: AppDrag, targetId: String?, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    SideEffect { drag.targetId = targetId }
    val host = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        modifier
            .onPlaced { host[0] = it }
            .pointerInput(drag) {
                // Sees the dragging pointer before the content does, which also keeps it after its cell is gone; moves the
                // drag with it, drops on release and drops nothing when the touch is cancelled.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pointer = drag.pointer ?: continue
                        val change = event.changes.firstOrNull { it.id == pointer } ?: continue
                        if (change.pressed) drag.moveBy(change.position - change.previousPosition)
                        // A cancelled touch comes as a lift that is already consumed; a release is not.
                        else if (change.isConsumed) drag.cancel()
                        else drag.drop()
                    }
                }
            },
    ) {
        CompositionLocalProvider(LocalAppDrag provides drag) { content() }
        drag.dragged?.let { app ->
            // Loaded at the cell's size, so the cached icon shows at once, and drawn bigger.
            val iconPx = with(LocalDensity.current) { app.iconDp.dp.roundToPx() }
            val entry = app.app
            val shortcut = app.section as? Section.Shortcut
            val system = LocalShortcutSystem.current
            // A shortcut's icon the way ShortcutCell loads it.
            val shortcutIcon by produceState<ImageBitmap?>(null, system, shortcut?.key, iconPx, app.themed) {
                value = shortcut?.let { s -> system?.let { withContext(Dispatchers.IO) { it.load(s, iconPx, app.themed) }.icon } }
            }
            val appIcon = entry?.let { rememberAppIcon(it.packageName, it.className, iconPx, app.themed, it.profile) }?.asImageBitmap()
            val icon = if (shortcut != null) shortcutIcon else appIcon
            val size = (app.iconDp * DraggedScale).dp
            Box(
                Modifier
                    .offset {
                        val at = drag.center - (host[0]?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero)
                        val half = size.toPx() / 2f
                        IntOffset((at.x - half).roundToInt(), (at.y - half).roundToInt())
                    }
                    .size(size)
                    .testTag(DraggedAppTag),
            ) {
                icon?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
            }
        }
    }
}

/** How deep an edge's strip is. */
private val EdgeDepth = 32.dp

/** How long the dragged icon stays in an edge's strip before that edge's drawer is shown. */
internal const val EdgeHoldMillis = 400L

/**
 * While [drag] is on, but for a box's app, a strip [EdgeDepth] deep inside the system bars along each edge of [names],
 * which says what each leads to, translucent in [color] with an arrow to the edge and that name; the one under the dragged icon's middle is
 * stronger. Once the icon has stayed in one for [EdgeHoldMillis], [onHeld] is called with its edge, and not again
 * before the icon has left every strip; none is held while a folder's card holds the icon ([AppDrag.cardAt]). Sets
 * [AppDrag.edgeAt] to these strips.
 */
@Composable
internal fun DragEdgeStrips(drag: AppDrag, names: Map<DragEdge, String>, color: Color, onHeld: (DragEdge) -> Unit) {
    val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val depth = with(LocalDensity.current) { EdgeDepth.toPx() }
    val edges = names.keys
    val edgeAt = remember(edges, depth) {
        { center: Offset ->
            area[0]?.takeIf { it.isAttached }?.let { at ->
                val p = center - at.positionInRoot()
                dragEdgeAt(p.x, p.y, at.size.width.toFloat(), at.size.height.toFloat(), depth, edges)
            }
        }
    }
    SideEffect { drag.edgeAt = edgeAt }
    // A box's app stays on its drawer: no strips, nothing held. Over a folder's card, the card has the drop: nothing held.
    val strips = drag.dragged?.fromBoxId == null && drag.dragged != null
    val held by remember(drag) {
        derivedStateOf { drag.dragged?.takeIf { it.fromBoxId == null && drag.cardAt(drag.center) == null }?.let { drag.edgeAt(drag.center) } }
    }
    val currentOnHeld by rememberUpdatedState(onHeld)
    // Set once a switch is made, until the icon has left every strip: a corner can read as another edge on the drawer
    // switched to, which would otherwise start the wait again.
    var spent by remember(drag) { mutableStateOf(false) }
    // Restarts when the icon goes into another strip or out of them, but not after a switch until it has left them all.
    LaunchedEffect(held, spent) {
        val edge = held
        if (edge == null) {
            spent = false
            return@LaunchedEffect
        }
        if (spent) return@LaunchedEffect
        delay(EdgeHoldMillis)
        // Not if the drag ended or left the strip since, before this recomposed.
        if (drag.dragged != null && drag.edgeAt(drag.center) == edge) {
            spent = true
            currentOnHeld(edge)
        }
    }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).onPlaced { area[0] = it }) {
        if (strips) {
            for ((edge, name) in names) EdgeStrip(edge, name, edge == held, color, DragEdge.Top in edges, DragEdge.Bottom in edges)
        }
    }
}

/**
 * [edge]'s strip: an arrow to the edge and [name] in [color] over a tint of it, stronger while [held]. A side strip
 * stops short of the top and bottom ones, where [top] and [bottom] say there are.
 */
@Composable
private fun BoxScope.EdgeStrip(edge: DragEdge, name: String, held: Boolean, color: Color, top: Boolean, bottom: Boolean) {
    val between = Modifier.padding(top = if (top) EdgeDepth else 0.dp, bottom = if (bottom) EdgeDepth else 0.dp)
    val placed = when (edge) {
        DragEdge.Top -> Modifier.align(Alignment.TopCenter).fillMaxWidth().height(EdgeDepth)
        DragEdge.Bottom -> Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(EdgeDepth)
        DragEdge.Left -> Modifier.align(AbsoluteAlignment.CenterLeft).then(between).fillMaxHeight().width(EdgeDepth)
        DragEdge.Right -> Modifier.align(AbsoluteAlignment.CenterRight).then(between).fillMaxHeight().width(EdgeDepth)
    }
    Box(
        placed
            .background(color.copy(alpha = if (held) 0.4f else 0.16f))
            .semantics(mergeDescendants = true) { selected = held }
            .testTag(DragEdgeTag),
        contentAlignment = Alignment.Center,
    ) {
        // Drawn as for the top or bottom edge, and turned a quarter for the sides so the arrow points at the edge.
        Row(
            Modifier.then(
                when (edge) {
                    DragEdge.Left -> Modifier.quarterTurn(-90f)
                    DragEdge.Right -> Modifier.quarterTurn(90f)
                    else -> Modifier
                },
            ).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (edge == DragEdge.Bottom) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp, null, Modifier.size(18.dp), tint = color)
            Text(name, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Measures with width and height swapped and draws turned by [degrees] (±90) about its middle, so it lies along a side. */
private fun Modifier.quarterTurn(degrees: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints(constraints.minHeight, constraints.maxHeight, constraints.minWidth, constraints.maxWidth))
    layout(placeable.height, placeable.width) {
        placeable.placeWithLayer((placeable.height - placeable.width) / 2, (placeable.width - placeable.height) / 2) { rotationZ = degrees }
    }
}
