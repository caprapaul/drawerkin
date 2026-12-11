package com.paul.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** The popup's card. */
internal const val FolderPopupTag = "folderPopup"

/** The scrim under the card, over the drawer; a tap on it closes the popup. */
internal const val FolderPopupScrimTag = "folderPopupScrim"

/** The card's scrolling item area. */
internal const val FolderPopupItemsTag = "folderPopupItems"

/** The columns of the card's items (`--size-popup-col`: the card's width less its padding, over four). */
private const val PopupColumns = 4

/** The card's padding and its title's start inset (`--space-3`), and the gap under its title (`--space-2`). */
private val PopupPadding = 12.dp
/** The card's top padding is 16 dp in the mockup (`.popup`), 4 dp more than the other sides. */
private val PopupTopExtra = 4.dp
private val PopupTitleGap = 8.dp

/** The title line (`--size-popup-title`: `titleMedium`'s line height) and the empty folder's line (`bodyMedium`'s). */
private val PopupTitleHeight = 24.dp
private val PopupEmptyHeight = 20.dp

/** How far the card sits from the folder's cell (`--size-popup-gap`). */
private val PopupGap = BOX_GAP_DP.dp

/** The card's elevation (`--elevation-level2`: M3 level 2). */
private val PopupElevation = 3.dp

/** The scrim's black on a light drawer, a dark one (`--scrim`; a wallpaper drawer's is the light one's). */
private const val ScrimAlpha = 0.32f
private const val ScrimAlphaDark = 0.5f

/** Rows of items the item area shows whole before it starts to scroll, and the half row cut by its edge past them. */
private const val WholeRows = 4
private const val CutRows = 4.5f

/**
 * The folder open on a drawer: [boxId], its cell's [cell] bounds in the drawer's grid area in px, and whether the drawer
 * was the shown one when it opened ([shown]: it had a [KeyboardRoom]; leaving it, the popup closes).
 */
internal data class OpenFolder(val boxId: String, val cell: Rect, val shown: Boolean)

/**
 * The slots of a card showing [items] while the member [dragged] (null: none) is dragged over slot [at] (null: none):
 * the items in order with the dragged one's slot empty (null), or, with [at], the others in order with the empty slot
 * at [at] (the last slot at most), where dropping it would put it.
 */
internal fun cardSlots(items: List<GroupItem>, dragged: String?, at: Int?): List<GroupItem?> {
    if (dragged == null || items.none { it.key == dragged }) return items
    if (at == null) return items.map { it.takeIf { item -> item.key != dragged } }
    val others: List<GroupItem?> = items.filter { it.key != dragged }
    val slot = at.coerceIn(0, others.size)
    return others.take(slot) + null + others.drop(slot)
}

/** The height in dp of the item area for [rows] rows of [rowDp]: whole up to four rows, else four and a half. */
internal fun popupItemsDp(rows: Int, rowDp: Int): Float = when {
    rows <= 0 -> 0f
    rows <= WholeRows -> (rows * rowDp).toFloat()
    else -> CutRows * rowDp
}

/**
 * The popup over a drawer's grid area ([BoxWithConstraints] of its own size): a scrim that calls [onClose] on a tap, the
 * folder's cell at [cell] (px in the area) kept lit by [litCell], and the card [BOX_GAP_DP] under it, or above it when it
 * doesn't fit below, as wide as the area less the grid's inset. The card shows [box]'s name over [items] in four columns,
 * each drawn by [item] in a row of [rowHeightDp] of the box's own look; up to four rows show whole, with more the
 * area is four and a half rows tall and scrolls, and never taller than the room there is (then it scrolls sooner). With
 * no items it says "Drag apps here to add them". (Back is the caller's.) On a wallpaper drawer ([onWallpaper]) the card
 * is opaque and dark with white ink. Inside an [AppDragHost] the card takes the drop of a drag whose icon's middle is
 * over it ([AppDrag.cardAt]); the dragged item, when it is one of [items], is left out. With [onMove] (a group that
 * stores its members), while the middle is over a slot the others shift to show where it would land ([cardSlots]),
 * that slot outlined, and releasing there calls [onMove] with its member key and the key it goes before (null: last);
 * without, nothing moves and a release changes nothing. Held at the item area's top or bottom edge, it scrolls a row
 * every [EdgePageHoldMillis]. Once the middle leaves the card, [onClose] is called and the drag goes on outside.
 */
@Composable
internal fun FolderPopup(
    box: AppBox,
    items: List<GroupItem>,
    cell: Rect,
    onWallpaper: Boolean,
    onClose: () -> Unit,
    litCell: @Composable () -> Unit,
    onMove: ((key: String, before: String?) -> Unit)? = null,
    item: @Composable (GroupItem) -> Unit,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val scrim = colors.scrim.copy(alpha = if (dark && !onWallpaper) ScrimAlphaDark else ScrimAlpha)
    val card = if (onWallpaper) darkColorScheme().surfaceContainerHigh else colors.surfaceContainerHigh
    val ink = if (onWallpaper) Color.White else colors.onSurface
    val rowDp = rowHeightDp(box.look.iconSize, box.look.showLabels)
    val rows = (items.size + PopupColumns - 1) / PopupColumns
    val appDrag = LocalAppDrag.current
    val target = remember { DropTarget() }
    DisposableEffect(appDrag, box.id) {
        appDrag?.boxTargets?.put(target, box.id)
        onDispose { appDrag?.boxTargets?.remove(target) }
    }
    val scroll = rememberScrollState()
    // The slot a drag of one of the items is over, where the group can be reordered.
    val over by remember(appDrag, onMove != null) {
        derivedStateOf {
            scroll.value // the card scrolling under a held icon moves its slot too
            appDrag?.takeIf { onMove != null && it.dragged != null }?.let { target.cellAt(it.center) }?.let { it.row * PopupColumns + it.column }
        }
    }
    // The drag left the card: it goes on over the drawer.
    val out by remember(appDrag) {
        derivedStateOf { appDrag?.dragged != null && target.bounds?.isAttached == true && !target.holds(appDrag.center) }
    }
    val currentOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(out) { if (out) currentOnClose() }
    val draggedKey = appDrag?.dragged?.section?.memberKey
    val at = over
    val slots = cardSlots(items, draggedKey, at)
    // The empty slot the dragged item would land in, outlined; none while it is over no slot.
    val landing = if (at == null) -1 else slots.indexOf(null)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val inset = GridInset
        val cardWidth = maxWidth - inset * 2
        val chrome = PopupPadding * 2 + PopupTopExtra + PopupTitleHeight + PopupTitleGap
        val wanted = if (items.isEmpty()) PopupEmptyHeight else popupItemsDp(rows, rowDp).dp
        val gap = with(density) { PopupGap.toPx() }
        val below = maxHeight - with(density) { cell.bottom.toDp() } - PopupGap
        val above = with(density) { cell.top.toDp() } - PopupGap
        // Below when the whole card fits there, else above when it fits, else where there is more room, scrolling sooner.
        val atBottom = wanted + chrome <= below || (wanted + chrome > above && below >= above)
        val room = if (atBottom) below else above
        val view = if (items.isEmpty()) wanted else minOf(wanted, maxOf(room - chrome, 0.dp))
        val height = chrome + view
        val top = if (atBottom) cell.bottom + gap else cell.top - gap - with(density) { height.toPx() }
        val rowPx = with(density) { rowDp.dp.roundToPx() }
        val xs = gridEdges(with(density) { (cardWidth - PopupPadding * 2).roundToPx() }, PopupColumns)
        val ys = IntArray(rows + 1) { it * rowPx }
        SideEffect {
            target.xs = xs
            target.ys = ys
            target.onDrop = { app, cell ->
                val key = app.section.memberKey
                val dropped = cardSlots(items, key, cell.row * PopupColumns + cell.column)
                val slot = dropped.indexOf(null)
                if (onMove != null && key != null && slot >= 0) onMove(key, dropped.getOrNull(slot + 1)?.key)
            }
        }
        // Toward the end (1) or the start (-1) while the icon is held in a band at that edge of the item area, half a row
        // deep and at most a quarter of it; 0 elsewhere or where it can't scroll that way.
        val toward by remember(appDrag, rowPx) {
            derivedStateOf {
                val drag = appDrag?.takeIf { it.dragged != null } ?: return@derivedStateOf 0
                val area = target.viewport?.takeIf { it.isAttached } ?: return@derivedStateOf 0
                val p = drag.center - area.positionInRoot()
                val length = area.size.height.toFloat()
                val band = minOf(rowPx / 2f, length / 4f)
                when {
                    p.x < 0f || p.x >= area.size.width -> 0
                    p.y in 0f..band && scroll.value > 0 -> -1
                    p.y in length - band..length && scroll.value < scroll.maxValue -> 1
                    else -> 0
                }
            }
        }
        LaunchedEffect(toward) {
            if (toward == 0) return@LaunchedEffect
            while (true) {
                delay(EdgePageHoldMillis)
                scroll.animateScrollBy(toward * rowPx.toFloat())
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(scrim)
                .clickable(interactionSource = null, indication = null, onClick = onClose)
                .testTag(FolderPopupScrimTag),
        )
        Box(Modifier.offset { IntOffset(cell.left.roundToInt(), cell.top.roundToInt()) }.width(with(density) { cell.width.toDp() })) { litCell() }
        Surface(
            modifier = Modifier
                .offset { IntOffset(with(density) { inset.roundToPx() }, top.roundToInt()) }
                .width(cardWidth)
                .height(height)
                .onPlaced { target.bounds = it }
                .testTag(FolderPopupTag),
            shape = MaterialTheme.shapes.extraLarge,
            color = card,
            contentColor = ink,
            shadowElevation = PopupElevation,
        ) {
            CompositionLocalProvider(LocalLabelShadow provides false) {
                Column(Modifier.padding(start = PopupPadding, top = PopupPadding + PopupTopExtra, end = PopupPadding, bottom = PopupPadding)) {
                    Box(Modifier.fillMaxWidth().height(PopupTitleHeight).padding(start = PopupPadding), contentAlignment = Alignment.CenterStart) {
                        Text(box.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    }
                    Box(Modifier.height(PopupTitleGap))
                    if (items.isEmpty()) {
                        Box(Modifier.fillMaxWidth().height(PopupEmptyHeight).padding(start = PopupPadding), contentAlignment = Alignment.CenterStart) {
                            Text(stringResource(R.string.folder_empty), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        }
                    } else {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .height(view)
                                .onPlaced { target.viewport = it }
                                .verticalScroll(scroll)
                                .onPlaced { target.coordinates = it }
                                .testTag(FolderPopupItemsTag),
                        ) {
                            val outline = LocalContentColor.current
                            for ((line, chunk) in slots.chunked(PopupColumns).withIndex()) {
                                Row(Modifier.fillMaxWidth().height(rowDp.dp)) {
                                    for (column in 0 until PopupColumns) {
                                        Box(Modifier.weight(1f)) {
                                            val shown = chunk.getOrNull(column)
                                            if (shown != null) {
                                                key(shown.key) { item(shown) }
                                            } else if (line * PopupColumns + column == landing) {
                                                Box(Modifier.fillMaxSize().border(2.dp, outline, MaterialTheme.shapes.medium).testTag(DropTargetTag))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Calls [onTap] once a finger that went down on this lifts again within the long press time without moving past touch
 * slop, whatever the children do with it (it only watches).
 */
internal fun Modifier.onTapped(onTap: () -> Unit): Modifier = pointerInput(onTap) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val tapped = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var result: Boolean? = null
            while (result == null) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                result = when {
                    change == null -> false
                    change.changedToUp() -> true
                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop -> false
                    else -> null
                }
            }
            result
        }
        if (tapped == true) onTap()
    }
}
