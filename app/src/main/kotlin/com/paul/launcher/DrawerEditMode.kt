package com.paul.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal const val EditLayoutTag = "editLayout"

/** Test tag of the edit mode bar's surface. */
internal const val EditBarTag = "editBar"
internal const val EditGridTag = "editGrid"

/** Test tag of the faint unit lines edit mode draws across the grid, under its items. */
internal const val EditUnitLinesTag = "editUnitLines"
internal const val SizeCaptionTag = "sizeCaption"
internal const val DropRefusedTag = "dropRefused"
internal const val DrawerMenuTag = "drawerMenu"

/** Test tag of the menu holding an item in edit mode opens. */
internal const val EditItemMenuTag = "editItemMenu"

/** Test tag of the area edit mode outlines where the keyboard will cover the drawer's grid. */
internal const val EditKeyboardTag = "editKeyboard"

/** Test tag of the edit bar's switch that previews the keyboard up. */
internal const val EditKeyboardSwitchTag = "editKeyboardSwitch"

/** Test tag of the dialog that sets an item's keyboard rule. */
internal const val KeyboardRuleDialogTag = "keyboardRuleDialog"

/** The alpha edit mode draws an item at (below 1 while the keyboard preview fades it), on its [editItemTag] node. */
internal val EditItemAlpha = SemanticsPropertyKey<Float>("EditItemAlpha")
private var SemanticsPropertyReceiver.editItemAlpha by EditItemAlpha

/** Test tag of the Normal / Searching toggle under the edit bar's title row. */
internal const val EditLayoutToggleTag = "editLayoutToggle"

/** The tag of item [index] (in the drawer's shown items) in edit mode. */
internal fun editItemTag(index: Int) = "editItem:$index"

/**
 * An edit of drawer [drawerId]'s layout, started from [start]: [draft] collects the moves, resizes and removals, and
 * the heights of the boxes docked on it (and its search layout, [DrawerConfig.keyboard], the layout while searching),
 * until [appliedTo] saves them, and [selected] is the widget, Search or app box (placed or docked) whose resize handles
 * show. While [searching] is set the grid shows and edits the search layout instead of the normal one.
 * [base] is the settings the draft started from or the edit last saved (null for an edit restored from before it was
 * kept: the first [followOutside] takes the current settings as it); settings that differ from it changed outside the
 * edit, and [followOutside] restarts the draft from them.
 */
@Stable
internal class DrawerEdit(val drawerId: String, start: LauncherSettings) {
    var draft by mutableStateOf(start)
    var base: LauncherSettings? = start
    var selected by mutableStateOf<Section?>(null)

    /** Whether the search layout is shown and edited (Searching), else the normal one (Normal). */
    var searching by mutableStateOf(false)

    /** Whether the Widgets screen ([AddWidgetPicker], in Searching [AddSearchItemPicker]) shows in place of the grid; it covers the whole screen, docked boxes too. */
    var picking by mutableStateOf(false)

    /** Whether the keyboard preview is on: its outline shows and each item of Normal or Searching where the keyboard pushes it. Not saved. */
    var keyboardPreview by mutableStateOf(false)

    /** The id of the [selected] widget, if a widget is selected. */
    var selectedWidget: Int?
        get() = (selected as? Section.Widget)?.appWidgetId
        set(value) {
            selected = value?.let { Section.Widget(it) }
        }

    /** Where edit mode's grid area starts below its bar, in root px: the top docked boxes show from there. */
    var dockTop by mutableFloatStateOf(0f)

    /** The drawer's items with the shown ones at the cells edit mode shows them at; set while the grid is shown. */
    var shownCells: ((List<GridItem>) -> List<GridItem>)? = null

    /**
     * [settings] with the drawer's items as edited, each shown one at its shown cell, its search layout
     * likewise, and its boxes' docked heights as edited; the rest of [settings] stays as it is.
     */
    fun appliedTo(settings: LauncherSettings): LauncherSettings {
        val drawer = draft.drawers.firstOrNull { it.id == drawerId } ?: return settings
        val boxes = settings.appBoxes.map { box -> draft.appBox(box.id)?.let { box.copy(rows = it.rows) } ?: box }
        val keyboard = drawer.keyboard?.let { shownCells?.invoke(it) ?: it }
        return settings.withItems(drawerId, shownCells?.invoke(drawer.items) ?: drawer.items).setKeyboardLayout(drawerId, keyboard).copy(appBoxes = boxes)
    }

    /** [appliedTo] [settings], kept as the new [base]: what the edit saves without ending. */
    fun save(settings: LauncherSettings): LauncherSettings = appliedTo(settings).also { base = it }

    /**
     * Restarts the draft from [settings] when they changed outside the edit (they aren't its [base]), keeping
     * [searching] and the selection while the drawer still holds the selected item.
     */
    fun followOutside(settings: LauncherSettings) {
        val known = base
        base = settings
        if (known == null || settings == known || settings.toJson() == known.toJson()) return
        draft = settings
        val drawer = settings.drawers.firstOrNull { it.id == drawerId }
        val held = drawer?.items.orEmpty().map { it.section } + drawer?.keyboard.orEmpty().map { it.section }
        selected = selected?.takeIf { it in held || (it is Section.AppBox && settings.appBox(it.boxId) != null) }
    }

    companion object {
        /**
         * Keeps an edit across activity recreation: the drawer and the draft, as settings JSON, the layout shown (its
         * "Searching" or "Normal"; "true" is Searching, and "false", an older build's third layout and anything else
         * Normal), the picker and the base.
         */
        val Saver = Saver<DrawerEdit?, List<String>>(
            save = { edit -> edit?.let { listOf(it.drawerId, it.draft.toJson(), if (it.searching) "Searching" else "Normal", it.picking.toString()) + listOfNotNull(it.base?.toJson()) } },
            restore = {
                DrawerEdit(it[0], parseSettings(it[1])).also { edit ->
                    edit.searching = it.getOrNull(2).let { shown -> shown == "Searching" || shown == "true" }
                    edit.picking = it.getOrNull(3) == "true"
                    edit.base = it.getOrNull(4)?.let { base -> parseSettings(base) }
                }
            },
        )
    }
}

/** [this] with drawer [drawerId]'s items replaced by [items]. */
private fun LauncherSettings.withItems(drawerId: String, items: List<GridItem>): LauncherSettings =
    copy(drawers = drawers.map { if (it.id == drawerId) it.copy(items = items) else it })

private fun GridItem.overlaps(other: GridItem) =
    column < other.column + other.width && other.column < column + width && row < other.row + other.height && other.row < row + height

/**
 * The Searching layout a drawer starts with from its normal one, [items] as the normal grid shows them (one of them
 * Search), in a grid [columns] units wide: the items wholly above the keyboard outline (within [limit] rows), each at
 * its own cells and size. If Search isn't among them it goes, at its own size, to the first free unit with its bottom
 * within [limit] rows, or else to row 0 and the items it overlaps there are left out.
 */
internal fun startKeyboardLayout(items: List<GridItem>, columns: Int, limit: Int): List<GridItem> {
    val above = { item: GridItem -> item.row + item.height <= limit }
    val search = items.firstOrNull { it.section == Section.Search } ?: return items.filter(above)
    if (above(search)) return items.filter(above)
    val sized = search.copy(width = search.width.coerceIn(1, columns))
    val free = firstFree(items.filter { it.section != Section.Search && above(it) }, columns, limit, sized.width, sized.height)
    val placed = sized.copy(column = free?.column ?: sized.column.coerceIn(0, columns - sized.width), row = free?.row ?: 0)
    return items.mapNotNull { if (it === search) placed else it.takeIf { above(it) && !it.overlaps(placed) } }
}

/**
 * [placeAt] in the keyboard layout [items]: null, refusing, when the moved item's bottom would be below [limit] rows
 * or an item it pushes aside ends up below it.
 */
internal fun keyboardPlaceAt(items: List<GridItem>, index: Int, cell: Cell, width: Int, height: Int, columns: Int, limit: Int): List<GridItem>? {
    if (cell.row + height > limit) return null
    val placed = placeAt(items, index, cell, width, height, columns, limit) ?: return null
    return placed.takeIf { p -> p.indices.all { p[it] == items[it] || p[it].row + p[it].height <= limit } }
}

/**
 * Where a search-only [box] starts on a search screen [columns] wide whose items keep within [limit] rows: full width,
 * half those rows tall, at least its least height ([AppBox.minUnits]) and at most all of them.
 */
internal fun searchBoxItem(box: AppBox, columns: Int, limit: Int): GridItem =
    GridItem(Section.AppBox(box.id), 0, 0, columns, maxOf(box.minUnits().second, limit / 2).coerceAtMost(limit))

/**
 * [layout] with [item] put in the first free cell within [limit] rows, in a grid [columns] wide, smaller when it
 * doesn't fit, down to [minWidth] by [minHeight] ([firstFreeFit]); null when none.
 */
internal fun addToKeyboardLayout(
    layout: List<GridItem>,
    item: GridItem,
    columns: Int,
    limit: Int,
    minWidth: Int = item.width,
    minHeight: Int = item.height,
): List<GridItem>? {
    val width = item.width.coerceIn(1, columns)
    val fit = firstFreeFit(layout, columns, limit, width, item.height, minWidth, minHeight) ?: return null
    return layout + item.copy(column = fit.cell.column, row = fit.cell.row, width = fit.width, height = fit.height)
}

/**
 * A drag in progress of item [index] of [start] (the layout when it began), lifted from [origin] px in the grid and
 * moved [offset] since: over [target], dropping gives [preview], or null where [placeAt] refuses.
 */
private data class Drag(val index: Int, val start: EditLayout, val origin: IntOffset, val offset: Offset, val target: Cell, val preview: List<GridItem>?)

/** A resize in progress of item [index] of [start] (the layout when it began), its handle moved [moved] px since. */
private data class Resize(val index: Int, val start: EditLayout, val moved: Offset)

/**
 * [edit]'s drawer in edit mode: a top bar "<name> · Editing layout" with Add widget and Done, "N items don't fit" below
 * it while some do, and below that the drawer's grid: its columns by its rows (Auto as the drawer counts them) in equal
 * units filling the rest of the screen between the docked boxes shown on the drawer (the top ones show below the bar),
 * faint unit lines under the items, each item where the drawer shows it with a dashed
 * outline, a drag handle and a remove ✕. Dragging an item lands its top-left corner on the unit it is over, pushing
 * the items it covers aside; tapping a widget, Search or an app box selects it, and its right and bottom handles
 * resize it a unit at a time, no smaller than its least size, captioned "W × H". Holding an item opens its menu
 * ([EditItemMenuTag]), whose settings entry calls [onOpenSettings] with the item's settings page; moving the finger on
 * from there closes it and drags the item. Nothing in the items reacts to taps. A list box with Show as tabs shows the
 * labels of the groups it has tabs for (Work only with [hasWorkProfile]) across its top. Add widget opens the [AddWidgetPicker] for the drawer ([DrawerEdit.picking]);
 * [PlaceAddedWidgets] puts what it adds into the edit. In Searching, Add item opens the same Widgets screen
 * with no widgets ([AddSearchItemPicker]), listing what the search layout can still take. Done and Back call
 * [onDone], which saves.
 */
@Composable
internal fun DrawerEditMode(
    edit: DrawerEdit,
    entries: List<AppEntry>,
    onDone: () -> Unit,
    onOpenSettings: (page: String) -> Unit,
    modifier: Modifier = Modifier,
    hasWorkProfile: Boolean = false,
) {
    BackHandler { onDone() }
    val drawer = edit.draft.drawers.firstOrNull { it.id == edit.drawerId }
    if (drawer == null) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    val byKey = remember(entries) { entries.associateBy { it.key } }
    val screen = currentScreenDp()
    val context = LocalContext.current
    // The drawer's units, counted for the whole screen as the drawer does; they share what the bar leaves.
    val (columns, rows) = edit.draft.gridSizeOf(drawer.id, screen)
    val normal = EditLayout(drawer.items, byKey, columns, rows)
    // Only a drawer with a Search item that opens no other drawer ever shows the keyboard.
    val hasToggle = drawer.searchTap == null && drawer.items.any { it.section == Section.Search }
    // Whether the search layout is shown and edited: only with a toggle, and once the drawer has a layout for it.
    val searching = edit.searching && hasToggle && drawer.keyboard != null
    val keyboardLayout = drawer.keyboard?.takeIf { searching }?.let { EditLayout(it, byKey, columns, rows) }
    val inKeyboard = keyboardLayout != null
    // Searching's own items it doesn't hold yet: Search with one 48 dp line, Quick results three, full width.
    val searchOnly = if (inKeyboard) {
        val held = drawer.searchOnlyItems().map { it.section }
        listOf(GridItem(Section.SearchWith, 0, 0, columns, 3), GridItem(Section.QuickResults, 0, 0, columns, 9)).filter { it.section !in held }
    } else {
        emptyList()
    }
    // The drawer's items the search layout leaves out that the normal grid shows, at the cells it shows them.
    val leftOut = if (inKeyboard) {
        val cells = normal.withCells(normal.cells)
        drawer.keyboardPairs().withIndex().filter { (i, pair) -> pair.second == null && i in normal.inGrid }.map { cells[it.index] }
    } else {
        emptyList()
    }
    // The undocked app boxes the drawer holds neither as an item nor on the search layout: each goes on that
    // layout only.
    val searchBoxes = if (inKeyboard) edit.draft.placeableBoxes(drawer.id) else emptyList()
    if (edit.picking && inKeyboard) {
        AddSearchItemPicker(
            searchOnly + leftOut,
            searchBoxes,
            edit.draft,
            byKey,
            onDone = { edit.picking = false },
            modifier = modifier,
            onPick = { section ->
                // A box is sized when picked: the keyboard rows are known only once the grid has been laid out.
                val item = (searchOnly + leftOut).firstOrNull { it.section == section }
                    ?: searchBoxes.firstOrNull { Section.AppBox(it.id) == section }?.let { searchBoxItem(it, columns, rows) }
                    ?: return@AddSearchItemPicker
                val least = edit.draft.minResizeUnits(section, drawer.search)
                val (minWidth, minHeight) = when {
                    section == Section.SearchWith || section == Section.QuickResults || searchBoxes.any { Section.AppBox(it.id) == section } -> least
                    section is Section.AppBox -> item.width to least.second
                    else -> item.width to item.height
                }
                val next = addToKeyboardLayout(keyboardLayout.withCells(keyboardLayout.cells), item, columns, rows, minWidth, minHeight)
                if (next == null) {
                    showNoRoom(context, drawer.name)
                } else {
                    edit.draft = edit.draft.setKeyboardLayout(drawer.id, next)
                    edit.selected = item.section
                }
            },
        )
        return
    }
    if (edit.picking) {
        AddWidgetPicker(
            edit.drawerId,
            edit.draft,
            onDone = { edit.picking = false },
            modifier = modifier,
            onPickSection = { section ->
                val installed = entries.map { it.key }.toSet()
                val draft = edit.draft
                val next = when (section) {
                    Section.Search -> draft.addSection(edit.drawerId, section, draft.gridSizeOf(edit.drawerId, screen).first, SEARCH_MIN_UNITS, screen, installed)
                    is Section.AppBox -> draft.appBox(section.boxId)?.let { box ->
                        draft.placeAppBox(edit.drawerId, box.id, screen, installed, entries)
                    } ?: draft
                    else -> draft
                }
                if (next == null) {
                    showNoRoom(context, drawer.name)
                } else {
                    edit.draft = next
                    edit.selected = section
                }
            },
        )
        return
    }
    BoxWithConstraints(modifier.fillMaxSize().safeDrawingPadding().testTag(EditLayoutTag)) {
        val layout = if (inKeyboard) keyboardLayout else normal
        SideEffect {
            edit.shownCells = { items -> EditLayout(items, byKey, columns, rows).let { it.withCells(it.cells) } }
        }
        // Shows the search layout, starting it from the normal grid when the drawer has none yet.
        val showSearching = {
            if (drawer.keyboard == null) {
                val cells = normal.cells.let { cells -> if (cells.any { it.section == Section.Search }) cells else cells + drawer.items.first { it.section == Section.Search } }
                edit.draft = edit.draft.setKeyboardLayout(drawer.id, startKeyboardLayout(cells, columns, rows))
            }
            edit.selected = null
            edit.searching = true
        }
        // Below 400 dp Add widget is just its icon, so the name keeps some room.
        val wide = maxWidth >= 400.dp
        Column(Modifier.fillMaxSize()) {
            Surface(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp).testTag(EditBarTag),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                shadowElevation = 2.dp,
            ) {
                Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = if (hasToggle) 4.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(drawer.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            stringResource(R.string.editing_layout),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (layout.hidden > 0) {
                            Text(
                                pluralStringResource(R.plurals.edit_items_dont_fit, layout.hidden, layout.hidden),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    AddWidgetButton(
                        wide,
                        label = stringResource(if (inKeyboard) R.string.edit_add_item else R.string.edit_add_widget),
                        enabled = !inKeyboard || searchOnly.isNotEmpty() || leftOut.isNotEmpty() || searchBoxes.isNotEmpty(),
                        onClick = { edit.picking = true },
                    )
                    Button(onClick = onDone) {
                        Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.edit_done), Modifier.padding(start = 8.dp))
                    }
                }
                if (hasToggle) {
                    EditLayoutToggle(
                        searching = searching,
                        onSelect = { toSearching ->
                            if (toSearching) {
                                showSearching()
                            } else {
                                edit.selected = null
                                edit.searching = false
                            }
                        },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp),
                    )
                    // The keyboard preview's switch, and the button that drops the search layout, share a row.
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = if (!searching) 8.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.edit_keyboard_preview), style = MaterialTheme.typography.bodyLarge)
                        // Its 32 dp, not the 48 dp touch target, keeps the bar short.
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                            Switch(edit.keyboardPreview, { edit.keyboardPreview = it }, Modifier.padding(start = 12.dp).testTag(EditKeyboardSwitchTag))
                        }
                        Spacer(Modifier.weight(1f))
                        if (searching) {
                            TextButton(
                                onClick = {
                                    edit.selected = null
                                    edit.searching = false
                                    edit.draft = edit.draft.setKeyboardLayout(drawer.id, null)
                                },
                            ) {
                                Text(stringResource(R.string.edit_remove_keyboard_layout))
                            }
                        }
                    }
                }
                }
            }
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onPlaced { edit.dockTop = it.positionInRoot().y }
                    // Between the docked boxes shown on the drawer, as the drawer lays it out ([DockedBoxes]).
                    .padding(
                        top = edit.draft.dockHeightDp(drawer.id, DockEdge.Top).dp,
                        bottom = edit.draft.dockHeightDp(drawer.id, DockEdge.Bottom).dp,
                    ),
            ) {
                // The grid is inset 8 dp each side, like the drawer's.
                val inset = with(LocalDensity.current) { EditGridInset.roundToPx() }
                val size = IntSize((constraints.maxWidth - 2 * inset).coerceAtLeast(0), (constraints.maxHeight - 2 * inset).coerceAtLeast(0))
                EditGrid(edit, layout, byKey, entries, size, hasWorkProfile, searching, hasToggle, onOpenSettings)
            }
        }
    }
}

/** Edit mode's Add widget (Add item in Searching): a tonal button with its [label] when [wide], else just its icon. */
@Composable
private fun AddWidgetButton(wide: Boolean, label: String, enabled: Boolean, onClick: () -> Unit) {
    if (wide) {
        FilledTonalButton(onClick = onClick, enabled = enabled) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
            Text(label, Modifier.padding(start = 8.dp))
        }
    } else {
        FilledTonalIconButton(onClick = onClick, enabled = enabled) { Icon(Icons.Filled.Add, label) }
    }
}

/**
 * The two-option toggle between the normal layout (Normal) and the search layout (Searching), on [searching];
 * [onSelect] gets true for Searching picked, false for Normal.
 */
@Composable
private fun EditLayoutToggle(searching: Boolean, onSelect: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(R.string.edit_layout_normal to false, R.string.edit_layout_keyboard to true)
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth().testTag(EditLayoutToggleTag)) {
        options.forEachIndexed { i, (label, toSearching) ->
            SegmentedButton(
                selected = searching == toSearching,
                onClick = { onSelect(toSearching) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                // One line each: the labels share the width, and at large font sizes they would break mid-word.
                label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

/** What [section] is called in edit mode: an app by its label, else [sectionLabel]. */
@Composable
private fun editLabel(section: Section, settings: LauncherSettings, byKey: Map<String, AppEntry>): String =
    (section as? Section.App)?.let { byKey[it.key]?.label ?: it.key } ?: sectionLabel(section, settings)

/**
 * Searching's Add item: the [WidgetPicker] with no widgets, listing under the launcher's name [items]
 * (Searching's Search with and Quick results by their rows, the drawer's items as "On the normal layout"), then the
 * app [boxes], each named as [settings] and [byKey] name it. Picking one calls [onDone] and then [onPick] with its
 * section; Back calls [onDone].
 */
@Composable
private fun AddSearchItemPicker(
    items: List<GridItem>,
    boxes: List<AppBox>,
    settings: LauncherSettings,
    byKey: Map<String, AppEntry>,
    onDone: () -> Unit,
    onPick: (Section) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onDone() }
    val fullWidth = stringResource(R.string.widget_full_width)
    val rows = items.map { item ->
        val supporting = when (item.section) {
            Section.SearchWith -> stringResource(R.string.widget_size_summary, pluralStringResource(R.plurals.widget_rows, 1, 1), fullWidth)
            Section.QuickResults -> stringResource(R.string.widget_size_summary, pluralStringResource(R.plurals.widget_rows, 3, 3), fullWidth)
            else -> stringResource(R.string.widget_picker_on_normal_layout)
        }
        LauncherRowItem(item.section, editLabel(item.section, settings, byKey), supporting) {
            when (item.section) {
                Section.SearchWith -> Icon(Icons.Filled.Search, null)
                Section.QuickResults -> Icon(Icons.AutoMirrored.Filled.List, null)
                is Section.AppBox -> Icon(painterResource(R.drawable.ic_app_box), null)
                is Section.Widget -> Icon(painterResource(R.drawable.ic_widgets), null)
                else -> Icon(painterResource(R.drawable.ic_apps), null)
            }
        }
    }
    WidgetPicker(
        providers = emptyList(),
        sizeOf = { 1 to null },
        onPick = {},
        onBack = onDone,
        modifier = modifier,
        launcher = LauncherItems(search = false, boxes = boxes, rows = rows),
        onPickSection = {
            onDone()
            onPick(it)
        },
        widgets = false,
    )
}

/**
 * Puts each widget the add flow ([LocalWidgetAdder]) finishes into its drawer at its size (no width: the drawer's
 * columns), through [addSection]: into [edit] when that drawer is being edited, selected, else into the drawer in
 * [settings] through [onSettingsChange]. Placing it in the edit keeps it from being lost when Done saves the edit's
 * items over the drawer's.
 */
@Composable
internal fun PlaceAddedWidgets(edit: DrawerEdit?, settings: LauncherSettings, installed: Set<String>?, onSettingsChange: (LauncherSettings) -> Unit) {
    val adder = LocalWidgetAdder.current
    val added = adder?.added?.firstOrNull()
    val currentEdit by rememberUpdatedState(edit)
    val currentSettings by rememberUpdatedState(settings)
    val currentOnSettingsChange by rememberUpdatedState(onSettingsChange)
    val currentInstalled by rememberUpdatedState(installed)
    val currentScreen by rememberUpdatedState(currentScreenDp())
    val context = LocalContext.current
    val widgetHost = LocalWidgetHost.current
    val widgetManager = remember(context) { AppWidgetManager.getInstance(context) }
    val density = LocalDensity.current.density
    LaunchedEffect(added) {
        if (adder == null || added == null) return@LaunchedEffect
        adder.placed(added)
        val target = currentEdit?.takeIf { it.drawerId == added.drawerId }
        fun LauncherSettings.withAdded(): LauncherSettings? {
            val width = added.cols ?: gridSizeOf(added.drawerId, currentScreen).first
            val info = widgetManager?.getAppWidgetInfo(added.widget.appWidgetId)
            val (minWidth, minHeight) = info?.leastSize(density, width, added.rows) ?: (width to added.rows)
            return addSection(
                added.drawerId, added.widget, width, added.rows, currentScreen, currentInstalled,
                minWidth = minWidth, minHeight = minHeight,
            )
        }
        val base = target?.draft ?: currentSettings
        val next = base.withAdded()
        if (next == null) {
            // The widget isn't placed: free its id now (deleteOrphanWidgets would on the next start).
            widgetHost?.deleteAppWidgetId(added.widget.appWidgetId)
            showNoRoom(context, base.drawers.firstOrNull { it.id == added.drawerId }?.name.orEmpty())
        } else if (target != null) {
            target.draft = next
            target.selectedWidget = added.widget.appWidgetId
        } else {
            currentOnSettingsChange(next)
        }
    }
}

/**
 * Every drawer's menu for a long press on an empty spot of [content] (one nothing inside takes), opened where the
 * press was: "Edit layout" calls [onEditLayout], "Drawer settings"
 * [onDrawerSettings], "Launcher settings" calls [onSettings]. A long press on a widget in [content] opens the widget's own menu instead, whose Remove calls
 * [onRemoveWidget], Resize [onResizeWidget] and Appearance [onWidgetAppearance] with its id; one on an app box's empty space the box's menu, whose Edit
 * layout calls [onEditBox] and App box settings [onBoxSettings] with its id. A double-tap on an empty spot calls [onDoubleTap], not
 * when either tap began on a widget; without one, the empty spots don't wait for a second tap. With [onMultiTouch], a
 * touch is taken from [content] once a second finger goes down, and a two-finger swipe or pinch of [multiTouch] made
 * with it calls [onMultiTouch], not when either finger went down on a widget (see [detectMultiTouchGestures]); without
 * one, or with no [multiTouch], two fingers do what they always did. No menus, double-taps or two-finger gestures while
 * not [enabled].
 */
@Composable
internal fun DrawerMenu(
    drawerId: String,
    enabled: Boolean,
    onEditLayout: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onDrawerSettings: () -> Unit = {},
    onRemoveWidget: (appWidgetId: Int) -> Unit = {},
    onResizeWidget: (appWidgetId: Int) -> Unit = {},
    onWidgetAppearance: (appWidgetId: Int) -> Unit,
    onEditBox: (boxId: String) -> Unit = {},
    onBoxSettings: (boxId: String) -> Unit = {},
    onDoubleTap: (() -> Unit)? = null,
    multiTouch: Set<Gesture> = emptySet(),
    onMultiTouch: ((Gesture) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    var pressedAt by remember { mutableStateOf(Offset.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    val currentOnRemoveWidget by rememberUpdatedState(onRemoveWidget)
    val currentOnResizeWidget by rememberUpdatedState(onResizeWidget)
    val currentOnWidgetAppearance by rememberUpdatedState(onWidgetAppearance)
    val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)
    val widgetActions = remember { WidgetActions({ currentOnRemoveWidget(it) }, { currentOnResizeWidget(it) }, { currentOnWidgetAppearance(it) }) }
    val currentOnEditBox by rememberUpdatedState(onEditBox)
    val currentOnBoxSettings by rememberUpdatedState(onBoxSettings)
    val boxActions = remember { AppBoxActions({ currentOnEditBox(it) }, { currentOnBoxSettings(it) }) }
    val hasDoubleTap = onDoubleTap != null
    val currentMultiTouch by rememberUpdatedState(multiTouch)
    val currentOnMultiTouch by rememberUpdatedState(onMultiTouch)
    val hasMultiTouch = onMultiTouch != null && multiTouch.isNotEmpty()
    // Whether the press before the last one ([0]) and the last one ([1]) began on a widget.
    val pressOnWidget = remember { BooleanArray(2) }
    Box(
        modifier
            .fillMaxSize()
            .then(
                if (enabled) {
                    Modifier
                        .then(
                            if (hasMultiTouch) {
                                Modifier.pointerInput(Unit) {
                                    detectMultiTouchGestures({ widgetActions.pressing }) { if (it in currentMultiTouch) currentOnMultiTouch?.invoke(it) }
                                }
                            } else {
                                Modifier
                            },
                        )
                        .then(if (hasDoubleTap) Modifier.pointerInput(Unit) { trackWidgetPresses(widgetActions, pressOnWidget) } else Modifier)
                        .pointerInput(hasDoubleTap) {
                            detectTapGestures(
                                // Only with an action, so taps on empty spots don't wait for a second one.
                                onDoubleTap = if (hasDoubleTap) {
                                    { if (pressOnWidget.none { it }) currentOnDoubleTap?.invoke() }
                                } else {
                                    null
                                },
                                onLongPress = {
                                    if (!widgetActions.pressing && !boxActions.pressing) {
                                        pressedAt = it
                                        menuOpen = true
                                    }
                                },
                            )
                        }
                } else {
                    Modifier
                },
            ),
    ) {
        CompositionLocalProvider(
            LocalWidgetActions provides widgetActions.takeIf { enabled },
            LocalAppBoxActions provides boxActions.takeIf { enabled },
        ) {
            content()
        }
        // A point at the press for the menu to hang from; it stays there while the menu fades out.
        Box(Modifier.offset { IntOffset(pressedAt.x.roundToInt(), pressedAt.y.roundToInt()) }) {
            LauncherMenu(
                expanded = menuOpen && enabled,
                onDismissRequest = { menuOpen = false },
                modifier = Modifier.testTag(DrawerMenuTag),
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.edit_layout)) },
                    leadingIcon = { Icon(Icons.Filled.Edit, null) },
                    onClick = {
                        menuOpen = false
                        onEditLayout()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.drawer_settings)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_drawer), null) },
                    onClick = {
                        menuOpen = false
                        onDrawerSettings()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.launcher_settings)) },
                    leadingIcon = { Icon(Icons.Filled.Settings, null) },
                    onClick = {
                        menuOpen = false
                        onSettings()
                    },
                )
            }
        }
    }
}

/**
 * Keeps in [pressOnWidget] whether the press before the last one ([0]) and the last one ([1]) began on a widget. Looks
 * at each press after everything in the drawer has, when a widget under it has marked [actions]
 * [WidgetActions.pressing]; takes nothing.
 */
private suspend fun PointerInputScope.trackWidgetPresses(actions: WidgetActions, pressOnWidget: BooleanArray) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            if (event.changes.any { it.changedToDownIgnoreConsumed() }) {
                pressOnWidget[0] = pressOnWidget[1]
                pressOnWidget[1] = actions.pressing
            }
        }
    }
}

/** How far edit mode's grid is inset on each side, as far as the drawer's. */
private val EditGridInset = 8.dp

/**
 * Where root y [y] px on a drawer's grid, which runs [drawerHeight] px down from root y [drawerTop], shows in edit
 * mode's grid of the same [rows] rows, [editHeight] px tall: as far into the same row, by its share of the row, in px
 * from the edit grid's top. A y above or below the drawer's grid lands on the edit grid's top or bottom.
 */
internal fun drawerToEditY(y: Float, drawerTop: Float, drawerHeight: Int, editHeight: Int, rows: Int): Float {
    if (drawerHeight <= 0 || rows <= 0) return 0f
    val from = rowEdges(drawerHeight, rows)
    val to = rowEdges(editHeight, rows)
    val local = (y - drawerTop).coerceIn(0f, drawerHeight.toFloat())
    val row = (0 until rows).firstOrNull { local < from[it + 1] } ?: (rows - 1)
    val span = from[row + 1] - from[row]
    val share = if (span > 0) (local - from[row]) / span else 0f
    return to[row] + share * (to[row + 1] - to[row])
}

/** Whether edit mode lets the owner select and resize this item: a widget, Search, an app box or a search-only item. */
private val Section.resizable: Boolean get() = this !is Section.App && this !is Section.Shortcut

/** Whether this is one of the items only Searching holds, which have no width in the normal layout to keep. */
private val Section.searchOnly: Boolean get() = this == Section.SearchWith || this == Section.QuickResults

/**
 * Whether [section] is one of drawer [drawerId]'s own items on its search layout in [this]: Search with, Quick results
 * or an app box that isn't among the drawer's items. None of them has a width in the normal layout to keep.
 */
private fun LauncherSettings.searchOnlyOn(drawerId: String, section: Section): Boolean {
    val drawer = drawers.firstOrNull { it.id == drawerId } ?: return false
    return drawer.searchOnlyItems().any { it.section == section }
}

/**
 * The least edit mode resizes [section] to, width by height in units: an app box its [AppBox.minUnits], Search
 * [SEARCH_MIN_UNITS] tall, Search with and Quick results one 48 dp line (3 units) tall, each (of [search]'s looks) taller
 * by [unitsFor] its [chromeDp], anything else 1 × 1.
 */
internal fun LauncherSettings.minResizeUnits(section: Section, search: SearchConfig = SearchConfig()): Pair<Int, Int> = when (section) {
    is Section.AppBox -> appBox(section.boxId)?.minUnits() ?: (1 to 1)
    Section.Search -> 1 to SEARCH_MIN_UNITS + unitsFor(search.barLook.chromeDp)
    Section.SearchWith -> 1 to 3 + unitsFor(search.withLook.chromeDp)
    Section.QuickResults -> 1 to 3 + unitsFor(search.quickLook.chromeDp)
    else -> 1 to 1
}

/**
 * A drawer's [drawerItems] as edit mode shows them in a grid [columns] by [rows]: those shown (installed apps and their shortcuts only, in
 * reading order of their cells, as the drawer resolves them) at the [cells] [resolveGrid] gives them, which are
 * [drawerItems] [inGrid]; [hidden] counts those that fit nowhere.
 */
private class EditLayout(val drawerItems: List<GridItem>, installed: Map<String, AppEntry>, val columns: Int, val rows: Int) {
    private val shown = installed.packages().let { packages ->
        drawerItems.indices.sortedWith(compareBy({ drawerItems[it].row }, { drawerItems[it].column }))
            .filter { i -> drawerItems[i].section.isInstalled(installed, packages) }
    }
    private val resolved = resolveGrid(shown.map { drawerItems[it] }, columns, rows)
    val inGrid = shown.filterIndexed { k, _ -> resolved.placed[k] != null }
    val cells = resolved.placed.filterNotNull()
    val hidden = resolved.hidden

    /** [drawerItems] with those in the grid at [cells], one for each of [inGrid]; the hidden ones keep their saved cells. */
    fun withCells(cells: List<GridItem>): List<GridItem> = drawerItems.toMutableList().also { list -> inGrid.forEachIndexed { k, i -> list[i] = cells[k] } }
}

/**
 * [edit]'s grid as [layout] shows it, [size] px: equal cells, each item filling its own. [layout] is the drawer's layout
 * of the search layout while [searching]: it may reach all the grid (it is drawn with the keyboard down), the drawer's own keep their widths, and ✕ takes one out of that layout only (an app box only it holds stays in the launcher's boxes).
 * An item's menu leads to its settings page through [onOpenSettings], and with [keyboardRules] (Normal and Searching of a
 * drawer the keyboard shows on) to its keyboard rule. While [DrawerEdit.keyboardPreview] is on the keyboard outline shows and
 * each item is drawn where [solveKeyboard] puts it, at its alpha, with dragging, resizing and ✕ off.
 */
@Composable
private fun EditGrid(
    edit: DrawerEdit,
    layout: EditLayout,
    byKey: Map<String, AppEntry>,
    entries: List<AppEntry>,
    size: IntSize,
    hasWorkProfile: Boolean,
    searching: Boolean,
    keyboardRules: Boolean,
    onOpenSettings: (page: String) -> Unit,
) {
    val settings = edit.draft
    val keyboard = searching
    // Items' keyboard rules are set, and the keyboard previewed, on Normal and Searching of a drawer the keyboard shows on.
    val rulesShown = keyboardRules
    val preview = rulesShown && edit.keyboardPreview
    val searchConfig = edit.draft.drawers.firstOrNull { it.id == edit.drawerId }?.search ?: SearchConfig()
    // The tab labels of each list box with Show as tabs.
    val tabNames = { section: Section ->
        val box = (section as? Section.AppBox)?.let { settings.appBox(it.boxId) }
        if ((box?.kind as? AppBoxKind.List)?.showAsTabs == true) settings.shownGroups(box.id, hasWorkProfile).map { it.name } else emptyList()
    }
    val grid = settings.gridOf(edit.drawerId)
    val columns = layout.columns
    val rows = layout.rows
    val allApps = remember(entries) { filterApps(entries, "") }
    val density = LocalDensity.current
    val xs = gridEdges(size.width, columns)
    val ys = rowEdges(size.height, rows)
    val rowHeights = List(rows) { ys[it + 1] - ys[it] }
    // A widget's provider heights count in rows as tall as the grid's really are.
    val rowDp = with(density) { (size.height / rows).toDp().value.roundToInt() }.coerceAtLeast(1)
    var drag by remember { mutableStateOf<Drag?>(null) }
    var resize by remember { mutableStateOf<Resize?>(null) }
    // Where the keyboard covers the drawer, by its saved height, mapped row by row from the drawer's own grid, which
    // runs inside GridInsets and the docks rather than below the bar: its top. Null while the keyboard sits below the
    // grid.
    var windowHeight by remember { mutableIntStateOf(0) }
    val keyboardPx = keyboardHeightPx(windowHeight)
    val gridInsets = GridInsets
    val coverTop = with(density) {
        val inset = EditGridInset.roundToPx()
        val drawerTop = gridInsets.getTop(this) + settings.dockHeightDp(edit.drawerId, DockEdge.Top).dp.roundToPx() + inset
        val drawerBottom = windowHeight - gridInsets.getBottom(this) - settings.dockHeightDp(edit.drawerId, DockEdge.Bottom).dp.roundToPx() - inset
        val map = { y: Int -> drawerToEditY(y.toFloat(), drawerTop.toFloat(), drawerBottom - drawerTop, size.height, rows).roundToInt() }
        val top = windowHeight - keyboardPx
        val mapped = map(top)
        if (windowHeight > 0 && mapped < size.height) mapped else null
    }
    // Searching is drawn with the keyboard down, so it has the whole grid. The outline shows while previewing.
    val keyboardTop = coverTop.takeIf { preview }
    // The gesture callbacks below outlive a recomposition, so they read this through state.
    val shownSearching by rememberUpdatedState(searching)
    // The drawer's items, or the search layout, as edits write them back to the draft.
    val withItems = { items: List<GridItem> ->
        if (shownSearching) edit.draft.setKeyboardLayout(edit.drawerId, items) else edit.draft.withItems(edit.drawerId, items)
    }
    // [placeAt], within the keyboard's limits while the search layout is shown.
    val place = { items: List<GridItem>, index: Int, cell: Cell, width: Int, height: Int ->
        if (shownSearching) keyboardPlaceAt(items, index, cell, width, height, columns, rows) else placeAt(items, index, cell, width, height, columns, rows)
    }
    // While dragging, the items as the drag began, each where the drop would put it.
    val items = drag?.start?.cells ?: layout.cells
    val shownCells = drag?.let { it.preview ?: it.start.cells } ?: items
    // While previewing, each item where the keyboard fully up puts it: no drag, so [items] are the layout's cells.
    val rules = if (rulesShown) effectiveRules(items) else emptyList()
    val places = if (preview) {
        solveKeyboard(items, rules, items.map { settings.shrinkMinUnits(it, searchConfig) }, ys, (coverTop ?: ys.last()).toFloat(), 1f)
    } else {
        null
    }

    fun moveDrag(delta: Offset) {
        val d = drag ?: return
        val offset = d.offset + delta
        val item = d.start.cells[d.index]
        // The item's top-left corner as the finger moved it, not the finger, picks the unit: the one whose middle is
        // nearest it, so a drag of whole units lands that many units over.
        val x = d.origin.x + offset.x + (xs[item.column + 1] - xs[item.column]) / 2f
        val y = d.origin.y + offset.y + rowHeights[item.row] / 2f
        val hit = hitCell(x, y, size.width, columns, rowHeights, rowHeights.last())
        val target = Cell(hit.column.coerceIn(0, columns - item.width), hit.row.coerceIn(0, rows - item.height))
        // Always from the layout the drag began with, so passing over items moves them only while over them.
        val preview = if (target == d.target) d.preview else place(d.start.cells, d.index, target, item.width, item.height)
        drag = d.copy(offset = offset, target = target, preview = preview)
    }

    fun drop() {
        val d = drag ?: return
        drag = null
        d.preview?.let { edit.draft = withItems(d.start.withCells(it)) }
    }

    fun resizeBy(delta: Offset, rowRange: IntRange) {
        val r = resize ?: return
        val moved = r.moved + delta
        resize = r.copy(moved = moved)
        val item = r.start.cells[r.index]
        // One unit a step, never narrower than the item's least width.
        val minWidth = settings.minResizeUnits(item.section).first.coerceIn(1, columns)
        val width = if (shownSearching && !edit.draft.searchOnlyOn(edit.drawerId, item.section)) item.width else (item.width + (moved.x / (size.width / columns.toFloat())).roundToInt()).coerceIn(minWidth, columns)
        val height = (item.height + (moved.y / (size.height / rows.toFloat())).roundToInt()).coerceIn(rowRange)
        // A size that would push an item off the grid doesn't happen; the last one that fitted stays.
        val cells = place(r.start.cells, r.index, Cell(item.column, item.row), width, height) ?: return
        edit.draft = withItems(r.start.withCells(cells))
    }

    val dashes = LocalContentColor.current.copy(alpha = 0.5f)
    val refused = MaterialTheme.colorScheme.error.copy(alpha = 0.24f)
    // The unit lines, then the keyboard's area when shown, are the layout's first children, behind every item.
    val first = if (keyboardTop != null) 2 else 1
    Layout(
        content = {
            EditUnitLines(xs, ys)
            if (keyboardTop != null) EditKeyboardArea(dashes)
            // Keyed by item, so the one being dragged or resized keeps its gesture while the others move.
            val seen = mutableMapOf<Section, Int>()
            items.forEachIndexed { i, item ->
                val section = item.section
                key(section, seen.merge(section, 1, Int::plus)) {
                    val cell = shownCells[i]
                    EditItem(
                        settings = settings,
                        section = section,
                        index = i,
                        byKey = byKey,
                        grid = grid,
                        themed = settings.themedIcons,
                        onTheme = edit.draft.drawers.firstOrNull { it.id == edit.drawerId }?.background == DrawerBackground.Theme,
                        search = edit.draft.drawers.firstOrNull { it.id == edit.drawerId }?.search ?: SearchConfig(),
                        selected = section.resizable && section == edit.selected,
                        lifted = drag?.index == i,
                        previewAlpha = places?.get(i)?.alpha ?: 1f,
                        locked = preview,
                        keyboardRule = if (rulesShown) keyboardRuleChoice(item, rules[i], edit, layout, i, searching, searchConfig, cell.height) else null,
                        allApps = (section as? Section.AppBox)?.let { settings.appBox(it.boxId) }?.takeIf { it.kind is AppBoxKind.FreeGrid }
                            ?.let { box -> settings.freeGridApps(box, entries).filterIsInstance<GroupItem.App>().map { it.entry } } ?: allApps,
                        tabNames = tabNames(section),
                        widthCols = cell.width,
                        heightRows = cell.height,
                        heightDp = with(density) { (ys[cell.row + cell.height] - ys[cell.row]).toDp().value.roundToInt() },
                        rows = rows,
                        rowDp = rowDp,
                        onTap = { edit.selected = section.takeIf { it.resizable && it != edit.selected } },
                        onDragStart = { if (!preview) drag = Drag(i, layout, IntOffset(xs[item.column], ys[item.row]), Offset.Zero, Cell(item.column, item.row), layout.cells) },
                        // Lambdas, not references to the local funs: a reference is kept from the first composition, with
                        // the grid's size then, so a drag after the grid changed size (a search screen's taller bar) would
                        // step by the old units.
                        onDrag = { moveDrag(it) },
                        onDragEnd = { drop() },
                        onDragCancel = { drag = null },
                        removable = !keyboard || section != Section.Search,
                        settingsEntry = settingsEntryOf(section, edit.drawerId),
                        onOpenSettings = onOpenSettings,
                        onRemove = {
                            if (section == edit.selected) edit.selected = null
                            edit.draft = if (searching) {
                                // Out of the search layout only; the drawer keeps the item.
                                val entries = layout.drawerItems
                                edit.draft.setKeyboardLayout(edit.drawerId, entries.filterIndexed { k, _ -> k != layout.inGrid[i] })
                            } else {
                                edit.draft.removeSection(edit.drawerId, layout.inGrid[i])
                            }
                        },
                        keyboard = keyboard,
                        searchOnly = searching && settings.searchOnlyOn(edit.drawerId, section),
                        keyboardRows = rows - cell.row,
                        minRows = settings.minResizeUnits(section, edit.draft.drawers.firstOrNull { it.id == edit.drawerId }?.search ?: SearchConfig()).second,
                        // Its size caption stands out toward the sides of the grid with more room.
                        captionToEnd = 2 * cell.column + cell.width < columns,
                        captionBelow = 2 * cell.row + cell.height < rows,
                        onResizeStart = { resize = Resize(i, layout, Offset.Zero) },
                        onResize = { delta, range -> resizeBy(delta, range) },
                        onResizeEnd = { resize = null },
                    )
                }
            }
            // The cells a refused drop would cover, tinted.
            if (drag?.preview == null && drag != null) Box(Modifier.background(refused).testTag(DropRefusedTag))
        },
        modifier = Modifier
            .fillMaxSize()
            .padding(EditGridInset)
            .testTag(EditGridTag)
            .onPlaced { windowHeight = it.findRootCoordinates().size.height }
            .pointerInput(Unit) { detectTapGestures { edit.selected = null } },
    ) { measurables, constraints ->
        fun fixed(cell: Cell, width: Int, height: Int) =
            Constraints.fixed(xs[cell.column + width] - xs[cell.column], ys[cell.row + height] - ys[cell.row])
        val unitLines = measurables[0].measure(Constraints.fixed(size.width, size.height)) to 0
        val area = keyboardTop?.let { measurables[1].measure(Constraints.fixed(size.width, size.height - it)) to it }
        val placeables = items.indices.map { i ->
            val c = shownCells[i]
            val place = places?.get(i)
            if (place == null) {
                measurables[first + i].measure(fixed(Cell(c.column, c.row), c.width, c.height))
            } else {
                measurables[first + i].measure(Constraints.fixed(xs[c.column + c.width] - xs[c.column], (place.bottom - place.top).roundToInt().coerceAtLeast(0)))
            }
        }
        val d = drag
        val tint = d?.let { measurables.getOrNull(first + items.size) }?.measure(d.start.cells[d.index].let { fixed(d.target, it.width, it.height) })
        layout(constraints.maxWidth, constraints.maxHeight) {
            for ((placeable, y) in listOfNotNull(unitLines, area)) placeable.place(0, y)
            placeables.forEachIndexed { i, placeable ->
                if (d != null && d.index == i) {
                    placeable.place(d.origin.x + d.offset.x.roundToInt(), d.origin.y + d.offset.y.roundToInt(), zIndex = 1f)
                } else {
                    // The selected item over the others, so its caption shows where it stands out past it.
                    val selected = items[i].section.let { it.resizable && it == edit.selected }
                    val y = places?.get(i)?.top?.roundToInt() ?: ys[shownCells[i].row]
                    placeable.place(xs[shownCells[i].column], y, zIndex = if (selected) 0.5f else 0f)
                }
            }
            if (d != null) tint?.place(xs[d.target.column], ys[d.target.row], zIndex = 2f)
        }
    }
}

/**
 * Faint lines 1 px wide on every unit edge of a grid whose column edges are [xs] and row edges [ys] px, in
 * outlineVariant at 24%; every 4th, from the grid's top and start edges, at 40% so spans can be counted.
 */
@Composable
private fun EditUnitLines(xs: IntArray, ys: IntArray) {
    val color = MaterialTheme.colorScheme.outlineVariant
    val faint = color.copy(alpha = 0.24f)
    val strong = color.copy(alpha = 0.4f)
    Box(
        Modifier.fillMaxSize().testTag(EditUnitLinesTag).drawBehind {
            // Each line the pixel just after its edge, the last the grid's last pixel, so all show whole and crisp.
            xs.forEachIndexed { i, x ->
                drawRect(if (i % 4 == 0) strong else faint, Offset(x.coerceAtMost(xs.last() - 1).toFloat(), 0f), Size(1f, size.height))
            }
            ys.forEachIndexed { i, y ->
                drawRect(if (i % 4 == 0) strong else faint, Offset(0f, y.coerceAtMost(ys.last() - 1).toFloat()), Size(size.width, 1f))
            }
        },
    )
}

/** The dashes edit mode outlines items and the keyboard with, 6 dp on and 4 off. */
private fun Density.editDashes(): PathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))

/**
 * Where the keyboard will cover the drawer: a rounded area, faintly filled, in a dashed [outline], labelled
 * "Keyboard" at its top start. It takes no touches, so the items over it and the grid under it get them.
 */
@Composable
private fun EditKeyboardArea(outline: Color) {
    val shape = MaterialTheme.shapes.medium
    Box(
        Modifier
            .fillMaxSize()
            .testTag(EditKeyboardTag)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), shape)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawOutline(
                    shape.createOutline(size, layoutDirection, this),
                    outline,
                    style = Stroke(stroke, pathEffect = editDashes()),
                )
            },
    ) {
        Text(
            stringResource(R.string.edit_keyboard_area),
            Modifier.padding(8.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * One item in edit mode, [heightDp] tall: its content, which nothing reaches, under a dashed outline (solid while
 * [selected]), a drag handle at its top start and a ✕ at its top end; a selected one adds its resize handles and
 * size caption. A list box shows as many rows of [allApps] as the drawer does in its [heightRows] ([AppBox.rowsIn]),
 * stretched to fill it, below its [tabNames] (when it has tabs, in a [TABS_STRIP_DP] strip), the first as selected.
 * Search with shows in [search]'s style for a query of "…", Quick results a calculator answer and settings screens.
 * A tap on it calls [onTap]; holding it opens its menu: [settingsEntry]'s label calling [onOpenSettings] with its page,
 * App info for an app ([LocalAppSystem]), Widget settings for a widget that can be reconfigured ([LocalWidgetConfigurer]), and Remove, as its ✕ does, when [removable]. Moving the finger on past touch
 * slop closes the menu and drags the item, as the drag handle does at once.
 */
@Composable
private fun EditItem(
    settings: LauncherSettings,
    section: Section,
    index: Int,
    byKey: Map<String, AppEntry>,
    grid: DrawerGrid,
    themed: Boolean,
    onTheme: Boolean,
    search: SearchConfig,
    selected: Boolean,
    lifted: Boolean,
    previewAlpha: Float,
    locked: Boolean,
    keyboardRule: KeyboardRuleChoice?,
    allApps: List<AppEntry>,
    tabNames: List<String>,
    widthCols: Int,
    heightRows: Int,
    heightDp: Int,
    rows: Int,
    rowDp: Int,
    onTap: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    removable: Boolean,
    settingsEntry: Pair<Int, String>?,
    onOpenSettings: (page: String) -> Unit,
    onRemove: () -> Unit,
    keyboard: Boolean,
    searchOnly: Boolean,
    keyboardRows: Int,
    minRows: Int,
    captionToEnd: Boolean,
    captionBelow: Boolean,
    onResizeStart: () -> Unit,
    onResize: (Offset, IntRange) -> Unit,
    onResizeEnd: () -> Unit,
) {
    val label = editLabel(section, settings, byKey)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)
    val primary = MaterialTheme.colorScheme.primary
    val outline = LocalContentColor.current.copy(alpha = 0.5f)
    var menuOpen by remember { mutableStateOf(false) }
    val system = LocalAppSystem.current
    val scope = rememberCoroutineScope()
    val app = (section as? Section.App)?.let { byKey[it.key] }
    val configurer = LocalWidgetConfigurer.current
    val widgetId = (section as? Section.Widget)?.appWidgetId
    val reconfigurable = remember(widgetId, configurer) { widgetId != null && configurer != null && configurer.canReconfigure(widgetId) }
    var ruleDialog by remember { mutableStateOf(false) }
    val hasMenu = settingsEntry != null || (app != null && system != null) || reconfigurable || removable || keyboardRule != null

    Box(
        Modifier.fillMaxSize().testTag(editItemTag(index)).graphicsLayer { alpha = previewAlpha }.semantics { editItemAlpha = previewAlpha },
    ) {
        // App cells fill their whole cell, as AppCell's own padding already spaces them: any more would clip the label.
        val contentPadding = if (section is Section.App || section is Section.Shortcut || section is Section.AppBox || section == Section.Search || section.searchOnly) 0.dp else 4.dp
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            when (section) {
                Section.Search -> ItemFrame(search.barLook, stringResource(R.string.section_search), onTheme, Modifier.fillMaxSize(), DragHandleSize, 28.dp) {
                    Box(Modifier.fillMaxSize()) {
                        SearchPill(
                            query = "",
                            onQueryChange = {},
                            onSearch = {},
                            onTheme = onTheme,
                            look = search.look,
                            modifier = Modifier.align(Alignment.Center).testTag(EditSearchPillTag),
                            interactive = false,
                        )
                    }
                }
                is Section.AppBox -> {
                    val box = settings.appBox(section.boxId)
                    if (box?.kind is AppBoxKind.Folder) {
                        Box(Modifier.fillMaxSize().wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) {
                            val history = LocalAppHistory.current
                            val shown = byKey.values.toList()
                            val items = remember(settings, box, byKey, history) { settings.folderItems(box, shown, history).installedIn(shown) }
                            UnderHandle(grid, underHandle = true) {
                                FolderCell(box, items, settings, grid.iconSize.dp, grid.showLabels, themed, onOpen = {}, interactive = false, onWallpaper = !onTheme)
                            }
                        }
                    } else {
                        val look = box?.look ?: AppBoxLook()
                        val boxGrid = DrawerGrid(iconSize = look.iconSize, showLabels = look.showLabels)
                        // The columns the drawer shows this box's apps in, across its width in units.
                        val boxColumns = box?.columnsFor(widthCols) ?: widthCols
                        val card = look.style != AppBoxStyle.Bare
                        val colors = cardColors(look, onTheme, MaterialTheme.colorScheme, LocalContentColor.current)
                        CardContent(colors) {
                            Column(
                                Modifier.fillMaxSize().then(
                                    if (card) {
                                        Modifier.padding(2.dp).clip(MaterialTheme.shapes.large)
                                            .background(colors.container).testTag(EditBoxCardTag)
                                    } else {
                                        Modifier
                                    },
                                ),
                            ) {
                                // A titled box's title line as the box draws it, clear of the drag handle and the remove button.
                                val header: @Composable (String) -> Unit = { name ->
                                    AppBoxHeader(name, boxColumns, look.iconSize, card, colors.strip, minStart = DragHandleSize, minEnd = 28.dp, titleTag = EditBoxNameTag)
                                }
                                if (box?.kind is AppBoxKind.FreeGrid) {
                                    // Its name, and up to a row of its apps' icons.
                                    if (look.showTitle) {
                                        header(box.shownTitle)
                                    } else {
                                        Text(
                                            box.name,
                                            Modifier.fillMaxWidth().padding(start = DragHandleSize + 8.dp, end = 28.dp, top = 4.dp).testTag(EditBoxNameTag),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                        for (app in allApps.take(boxColumns)) {
                                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { EditAppCell(app, boxGrid, themed, underHandle = false) }
                                        }
                                    }
                                } else {
                                    if (look.showTitle && box != null) header(box.shownTitle)
                                    if (tabNames.isNotEmpty()) {
                                        Row(Modifier.fillMaxWidth().height(TABS_STRIP_DP.dp), verticalAlignment = Alignment.CenterVertically) {
                                            tabNames.forEachIndexed { i, name ->
                                                Text(
                                                    name,
                                                    Modifier.weight(1f).padding(horizontal = 4.dp),
                                                    color = if (i == 0) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    Box(Modifier.fillMaxWidth().weight(1f)) {
                                        // As many rows of apps as the drawer's list shows in this box, stretched to fill it. Edit
                                        // mode's units can be a little shorter than the drawer's, so a cell may stand out of its row.
                                        val appRows = box?.rowsIn(heightRows) ?: 1
                                        val shown = allApps.take(appRows * boxColumns).chunked(boxColumns)
                                        Column(Modifier.fillMaxSize()) {
                                            repeat(appRows) { r ->
                                                val row = shown.getOrElse(r) { emptyList() }
                                                Row(Modifier.weight(1f)) {
                                                    for ((c, app) in row.withIndex()) {
                                                        Box(Modifier.weight(1f).fillMaxHeight().wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) {
                                                            EditAppCell(app, boxGrid, themed, underHandle = r == 0 && c == 0 && tabNames.isEmpty())
                                                        }
                                                    }
                                                    repeat(boxColumns - row.size) { Box(Modifier.weight(1f)) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                is Section.App -> Box(Modifier.fillMaxSize().wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) {
                    byKey[section.key]?.let { app -> EditAppCell(app, grid, themed, underHandle = true) }
                }
                is Section.Shortcut -> Box(Modifier.fillMaxSize().wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) {
                    UnderHandle(grid, underHandle = true) {
                        ShortcutCell(section, AppIconVersions[section.packageName], emptyList(), grid.iconSize.dp, grid.showLabels, themed)
                    }
                }
                is Section.Widget -> WidgetSection(section.appWidgetId, heightDp, look = settings.widgetLook(section.appWidgetId), onTheme = onTheme)
                Section.SearchWith -> ItemFrame(search.withLook, stringResource(R.string.search_with), onTheme, Modifier.fillMaxSize(), DragHandleSize, 28.dp) {
                    // As the drawer draws it for a query of "…", in the drawer's Search with style.
                    val results = remember(search) { searchResults("…", search) }
                    if (search.withStyle == SearchWithStyle.List) {
                        SearchWithList(results, search.targets, "…", onTheme, {}, {}, Modifier.fillMaxSize(), grid.iconSize.dp.dp, themed, search.withLook.scroll, search.withLook.snap)
                    } else {
                        SearchWithBar(results, search.targets, onTheme, {}, {}, Modifier.fillMaxSize(), grid.iconSize.dp.dp, themed, search.withLook.scroll, search.withLook.snap)
                    }
                }
                Section.QuickResults -> ItemFrame(search.quickLook, stringResource(R.string.section_quick_results), onTheme, Modifier.fillMaxSize(), DragHandleSize, 28.dp) {
                    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
                        // A calculator answer, a shortcut and two settings screens, as many 48 dp lines as its height fits, at most three.
                        val lines = (maxHeight / 48.dp).toInt().coerceIn(1, 3)
                        val quick = search.quick
                        val horizontal = search.quickLook.scroll == BoxScroll.Horizontal
                        SnapList(horizontal, search.quickLook.snap) {
                            if (quick.calculator) item { Box(Modifier.lineWidth(this, horizontal)) { CalculatorLine("42", onTheme) } }
                            val shortcutLines = if (quick.shortcuts && lines > (if (quick.calculator) 1 else 0)) 1 else 0
                            if (shortcutLines > 0) item { Box(Modifier.lineWidth(this, horizontal)) { SearchItemLine(null, stringResource(R.string.section_shortcut), stringResource(R.string.quick_results_sample_shortcut), {}) } }
                            val settingsLines = if (quick.settings) lines - (if (quick.calculator) 1 else 0) - shortcutLines else 0
                            if (settingsLines > 0) item { Box(Modifier.lineWidth(this, horizontal)) { QuickResultsLine(stringResource(R.string.settings_screen_keyboard)) } }
                            if (settingsLines > 1) item { Box(Modifier.lineWidth(this, horizontal)) { QuickResultsLine(stringResource(R.string.settings_screen_wifi)) } }
                            if (!quick.calculator && !quick.shortcuts && !quick.settings) {
                                item {
                                    Box(Modifier.lineWidth(this, horizontal).fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
                                        Text(stringResource(R.string.quick_results_all_off), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // Covers the content, so taps and long presses reach none of it.
        val currentHasMenu by rememberUpdatedState(hasMenu)
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectHoldThenDrag(
                        onTap = { currentOnTap() },
                        onHold = { if (currentHasMenu) menuOpen = true },
                        onDragStart = {
                            menuOpen = false
                            currentOnDragStart()
                        },
                        onDrag = { currentOnDrag(it) },
                        onDragEnd = { currentOnDragEnd() },
                        onDragCancel = { currentOnDragCancel() },
                    )
                }
                .editOutline(selected || lifted, primary, outline),
        )
        LauncherMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.testTag(EditItemMenuTag)) {
            if (settingsEntry != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(settingsEntry.first)) },
                    leadingIcon = { Icon(Icons.Filled.Settings, null) },
                    onClick = {
                        menuOpen = false
                        onOpenSettings(settingsEntry.second)
                    },
                )
            }
            if (app != null && system != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.app_info)) },
                    leadingIcon = { Icon(Icons.Filled.Info, null) },
                    onClick = {
                        menuOpen = false
                        scope.launch(Dispatchers.IO) { system.openAppInfo(app) }
                    },
                )
            }
            if (reconfigurable && widgetId != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.widget_settings)) },
                    leadingIcon = { Icon(Icons.Filled.Settings, null) },
                    onClick = {
                        menuOpen = false
                        configurer?.reconfigure(widgetId)
                    },
                )
            }
            if (widgetId != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.widget_appearance)) },
                    leadingIcon = { Icon(Icons.Filled.Star, null) },
                    onClick = {
                        menuOpen = false
                        onOpenSettings(widgetPage(widgetId))
                    },
                )
            }
            if (keyboardRule != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.edit_keyboard_rule_entry, keyboardRuleLabel(keyboardRule.rule))) },
                    leadingIcon = { Icon(Icons.Filled.Info, null) },
                    onClick = {
                        menuOpen = false
                        ruleDialog = true
                    },
                )
            }
            if (removable) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.widget_remove)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, null) },
                    onClick = {
                        menuOpen = false
                        onRemove()
                    },
                )
            }
        }
        if (ruleDialog && keyboardRule != null) {
            KeyboardRuleDialog(keyboardRule, onDismiss = { ruleDialog = false })
        }
        val move = stringResource(R.string.edit_move, label)
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            shadowElevation = 2.dp,
            // A tap on it selects the item too: on an item a unit or two across it covers all there is to tap.
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(DragHandleSize)
                .semantics { contentDescription = move }
                .pointerInput(Unit) { detectTapGestures { currentOnTap() } }
                .pointerInput(Unit) {
                    detectDragGestures({ currentOnDragStart() }, { currentOnDragEnd() }, { currentOnDragCancel() }) { change, amount ->
                        change.consume()
                        currentOnDrag(amount)
                    }
                },
        ) {
            Icon(painterResource(R.drawable.ic_drag_handle), null, Modifier.padding(4.dp))
        }
        if (removable && !locked) {
            val remove = stringResource(R.string.section_remove, label)
            Surface(
                onClick = onRemove,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = 2.dp,
                modifier = Modifier.matchParentSize().removeButton(DragHandleSize + RemoveButtonSize).size(RemoveButtonSize)
                    .semantics { contentDescription = remove },
            ) {
                Icon(Icons.Filled.Close, null, Modifier.padding(4.dp))
            }
        }
        if (selected && !locked) {
            ResizeHandles(section, label, rows, rowDp, widthCols, heightRows, keyboard, searchOnly, keyboardRows, minRows, captionToEnd, captionBelow, onResizeStart, onResize, onResizeEnd)
        }
    }
}

internal val DragHandleSize = 20.dp

/**
 * What an item's keyboard-rule dialog starts from: its [rule] now (its own, else the default), the rules it [offered]
 * (an app box with Shrink also its [minRows] of apps, 1 to [maxRows]; [maxRows] is null for any other item), and
 * [onConfirm] with the rule and rows picked.
 */
private class KeyboardRuleChoice(val rule: KeyboardRule, val offered: List<KeyboardRule>, val minRows: Int, val maxRows: Int?, val onConfirm: (KeyboardRule, Int?) -> Unit)

/**
 * The [KeyboardRuleChoice] of [item], entry [index] of [layout]'s shown ones and [rule] now: confirming writes it into
 * [edit]'s draft on Searching if [searching], else Normal, at the item's index in the drawer's own list. [heightRows] is its height
 * in units.
 */
private fun keyboardRuleChoice(
    item: GridItem,
    rule: KeyboardRule,
    edit: DrawerEdit,
    layout: EditLayout,
    index: Int,
    searching: Boolean,
    search: SearchConfig,
    heightRows: Int,
): KeyboardRuleChoice {
    val box = (item.section as? Section.AppBox)?.let { edit.draft.appBox(it.boxId) }
    val maxRows = box?.rowsIn(heightRows)?.coerceAtLeast(1)
    return KeyboardRuleChoice(rule, offeredRules(item.section), (item.minRows ?: 1).coerceIn(1, maxRows ?: 1), maxRows) { picked, rows ->
        edit.draft = edit.draft.setKeyboardRule(edit.drawerId, searching, layout.inGrid[index], picked, rows)
    }
}

@Composable
private fun keyboardRuleLabel(rule: KeyboardRule): String = stringResource(
    when (rule) {
        KeyboardRule.MoveUp -> R.string.keyboard_rule_move_up
        KeyboardRule.Shrink -> R.string.keyboard_rule_shrink
        KeyboardRule.Hide -> R.string.keyboard_rule_hide
        KeyboardRule.Stay -> R.string.keyboard_rule_stay
    },
)

/**
 * The small dialog for an item's keyboard rule: a radio button for each rule [choice] offers, and for Shrink on an app
 * box an "At least N rows" stepper. OK calls [KeyboardRuleChoice.onConfirm]; both it and Cancel call [onDismiss].
 */
@Composable
private fun KeyboardRuleDialog(choice: KeyboardRuleChoice, onDismiss: () -> Unit) {
    var rule by remember { mutableStateOf(choice.rule) }
    var rows by remember { mutableIntStateOf(choice.minRows) }
    val maxRows = choice.maxRows
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(KeyboardRuleDialogTag),
        title = { Text(stringResource(R.string.edit_keyboard_rule_title)) },
        text = {
            Column {
                for (offered in choice.offered) {
                    Row(
                        Modifier.fillMaxWidth().selectable(rule == offered, role = Role.RadioButton) { rule = offered }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(rule == offered, onClick = null)
                        Text(keyboardRuleLabel(offered), Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (rule == KeyboardRule.Shrink && maxRows != null) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val less = stringResource(R.string.edit_keyboard_min_rows_less)
                        val more = stringResource(R.string.edit_keyboard_min_rows_more)
                        TextButton(onClick = { rows = (rows - 1).coerceAtLeast(1) }, enabled = rows > 1, modifier = Modifier.semantics { contentDescription = less }) { Text("−") }
                        Text(
                            pluralStringResource(R.plurals.edit_keyboard_min_rows, rows, rows),
                            Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        TextButton(onClick = { rows = (rows + 1).coerceAtMost(maxRows) }, enabled = rows < maxRows, modifier = Modifier.semantics { contentDescription = more }) { Text("+") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                choice.onConfirm(rule, rows.takeIf { rule == KeyboardRule.Shrink && maxRows != null })
                onDismiss()
            }) { Text(stringResource(R.string.edit_keyboard_rule_ok)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.edit_keyboard_rule_cancel)) } },
    )
}

/**
 * The settings page [section]'s menu in drawer [drawerId]'s edit mode leads to, with its entry's label: an app box's
 * own page, the drawer's search bar page for Search, its Search with page for Search with, its Quick results page for Quick results; null for the other items.
 */
private fun settingsEntryOf(section: Section, drawerId: String): Pair<Int, String>? = when (section) {
    is Section.AppBox -> R.string.app_box_settings to boxPage(section.boxId)
    Section.Search -> R.string.search_bar_settings to searchPage(drawerId)
    Section.SearchWith -> R.string.search_with_settings to searchWithPage(drawerId)
    Section.QuickResults -> R.string.quick_results_settings to quickResultsPage(drawerId)
    else -> null
}

/**
 * An edit item's presses: lifting before the long-press timeout calls [onTap]; holding past it calls [onHold], and the
 * finger then moving past touch slop calls [onDragStart] and drags the item as a drag after a long press does, by all
 * the finger moved since the hold, to [onDragEnd] when lifted or [onDragCancel]. Lifting without moving ends it there.
 */
private suspend fun PointerInputScope.detectHoldThenDrag(
    onTap: () -> Unit,
    onHold: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    // Where the finger is when the hold fires.
    var holdAt = down.position
    var cancelled = false
    val up = try {
        withTimeout(viewConfiguration.longPressTimeoutMillis) {
            var up: PointerInputChange? = null
            while (up == null && !cancelled) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                when {
                    change == null || change.isConsumed || change.isOutOfBounds(size, extendedTouchPadding) -> cancelled = true
                    !change.pressed -> up = change
                    else -> holdAt = change.position
                }
            }
            up
        }
    } catch (_: PointerEventTimeoutCancellationException) {
        null
    }
    if (cancelled) return@awaitEachGesture
    if (up != null) {
        // Taken here, before the grid's own tap (which clears the selection) sees it.
        up.consume()
        onTap()
        return@awaitEachGesture
    }
    onHold()
    val moved = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: run {
        // Lifted without moving: taken here, so the grid's own tap doesn't clear the selection.
        currentEvent.changes.forEach { if (it.changedToUpIgnoreConsumed()) it.consume() }
        return@awaitEachGesture
    }
    onDragStart()
    onDrag(moved.position - holdAt)
    val lifted = drag(moved.id) { change ->
        val delta = change.positionChange()
        change.consume()
        onDrag(delta)
    }
    if (lifted) onDragEnd() else onDragCancel()
}

private val RemoveButtonSize = 24.dp

/**
 * Places an item's ✕, in a box filling the item, at its top end; on an item narrower than [room] (its drag handle and
 * ✕ side by side), just above that corner, so the ✕ covers neither the item nor its resize handles.
 */
private fun Modifier.removeButton(room: Dp): Modifier = layout { measurable, constraints ->
    val button = measurable.measure(Constraints())
    val width = constraints.maxWidth
    layout(width, constraints.maxHeight) {
        button.placeRelative(width - button.width, if (width >= room.roundToPx()) 0 else -button.height)
    }
}

/**
 * Places a resize handle, in a box filling its item, at the middle of its bottom edge when [across] (a height handle),
 * else of its end edge, just inside; on an item too small to hold it, just past that edge, so it keeps its size and
 * the two handles don't cover each other.
 */
private fun Modifier.resizeHandle(across: Boolean): Modifier = layout { measurable, constraints ->
    val handle = measurable.measure(Constraints())
    val (width, height) = constraints.maxWidth to constraints.maxHeight
    val fits = handle.width <= width && handle.height <= height
    layout(width, height) {
        if (across) {
            handle.placeRelative((width - handle.width) / 2, if (fits) height - handle.height else height)
        } else {
            handle.placeRelative(if (fits) width - handle.width else width, (height - handle.height) / 2)
        }
    }
}

internal const val EditBoxNameTag = "editBoxName"
internal const val EditBoxCardTag = "editBoxCard"
internal const val EditSearchPillTag = "editSearchPill"

/**
 * An app cell in edit mode. With [underHandle] its content is inset from the start, just enough (the cell's own
 * centring puts the icon half that far over) for the drag handle at the cell's top start not to cover the icon.
 */
@Composable
private fun EditAppCell(app: AppEntry, grid: DrawerGrid, themed: Boolean, underHandle: Boolean) {
    UnderHandle(grid, underHandle) {
        AppCell(app, { emptyList() }, grid.iconSize.dp, grid.showLabels, themed, onClick = {})
    }
}

/** [content], an app-like cell of [grid], inset from the start with [underHandle] as [EditAppCell] is. */
@Composable
private fun UnderHandle(grid: DrawerGrid, underHandle: Boolean, content: @Composable () -> Unit) {
    BoxWithConstraints {
        val spare = maxWidth - grid.iconSize.dp.dp
        val inset = if (underHandle) (DragHandleSize * 2 - spare).coerceIn(0.dp, spare.coerceAtLeast(0.dp)) else 0.dp
        Box(Modifier.padding(start = inset)) { content() }
    }
}

/** A settings screen as Quick results' preview lists it: one 48 dp line "Settings: [label]". */
@Composable
private fun QuickResultsLine(label: String) {
    Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
        SearchItemLine(null, stringResource(R.string.settings_title), label, {})
    }
}

/**
 * A selected item's handles: the right one resizes it a unit column at a time, from its least width to the full
 * width, the bottom one a unit row at a time, from [minRows] to the grid's [rows]; a widget from 1 row within its
 * provider's heights, in rows [rowDp] tall. And its size as "W × H". A widget whose provider can't resize that way
 * gets no handle for it. In a [keyboard] layout (the search layout shown) only the items it holds
 * alone ([searchOnly]: its own app boxes, and on Searching Search with and Quick results) have a width handle, a widget has no handle at all, and the others grow to [keyboardRows] rows. On an item too small to hold the caption it stands out toward its end when
 * [captionToEnd], else its start, and below it when [captionBelow], else above.
 */
@Composable
private fun BoxScope.ResizeHandles(
    section: Section,
    label: String,
    rows: Int,
    rowDp: Int,
    widthCols: Int,
    heightRows: Int,
    keyboard: Boolean,
    searchOnly: Boolean,
    keyboardRows: Int,
    minRows: Int,
    captionToEnd: Boolean,
    captionBelow: Boolean,
    onResizeStart: () -> Unit,
    onResize: (Offset, IntRange) -> Unit,
    onResizeEnd: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val info = remember(section) { (section as? Section.Widget)?.let { AppWidgetManager.getInstance(context).getAppWidgetInfo(it.appWidgetId) } }
    val rowRange = remember(section, info, density, rowDp, rows, keyboard, keyboardRows, heightRows, minRows) {
        // An unknown provider (gone, or none in previews) may take any height a drawer gives a widget, down to 1 unit.
        val range = when {
            keyboard && section is Section.Widget -> heightRows..heightRows
            keyboard -> minRows..maxOf(keyboardRows, heightRows, minRows)
            section is Section.Widget -> widgetRowRange(info?.heightRangeDp(density) ?: 1..WIDGET_HEIGHT_CAP_DP, rowDp)
            else -> minRows..maxOf(rows, minRows)
        }
        range.first.coerceIn(1, rows)..range.last.coerceIn(1, rows)
    }
    val canWiden = (!keyboard || searchOnly) && (info == null || info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0)
    val currentOnResizeStart by rememberUpdatedState(onResizeStart)
    val currentOnResize by rememberUpdatedState(onResize)
    val currentOnResizeEnd by rememberUpdatedState(onResizeEnd)
    val currentRowRange by rememberUpdatedState(rowRange)
    val handle: suspend PointerInputScope.() -> Unit = {
        detectDragGestures({ currentOnResizeStart() }, { currentOnResizeEnd() }, { currentOnResizeEnd() }) { change, amount ->
            change.consume()
            currentOnResize(amount, currentRowRange)
        }
    }
    // Under the handles, so where it stands out past a small item it takes none of their touches.
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.inverseSurface,
        modifier = Modifier.matchParentSize().sizeCaption(20.dp, captionToEnd, captionBelow).testTag(SizeCaptionTag),
    ) {
        Text(
            stringResource(R.string.edit_widget_size, widthCols, heightRows),
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
    if (canWiden) {
        ResizeHandle(across = false, stringResource(R.string.edit_resize_width, label), Modifier.matchParentSize().resizeHandle(across = false), handle)
    }
    if (rowRange.first != rowRange.last) {
        ResizeHandle(across = true, stringResource(R.string.edit_resize_height, label), Modifier.matchParentSize().resizeHandle(across = true), handle)
    }
}

/**
 * Places a size caption, in a box filling its item, [inset] in from the item's bottom end. On an item too small for
 * that (a unit or two across) it stands out past it, from its start edge toward its end when [toEnd], else from its
 * end edge toward its start, and [inset] below it when [below], else above it and its ✕: clear of the item's
 * handles either way.
 */
private fun Modifier.sizeCaption(inset: Dp, toEnd: Boolean, below: Boolean): Modifier = layout { measurable, constraints ->
    val caption = measurable.measure(Constraints())
    val pad = inset.roundToPx()
    val (width, height) = constraints.maxWidth to constraints.maxHeight
    val fits = caption.width + pad <= width && caption.height + pad <= height
    layout(width, height) {
        val x = when {
            fits -> width - pad - caption.width
            toEnd -> 0
            else -> width - caption.width
        }
        val y = when {
            fits -> height - pad - caption.height
            below -> height + pad
            else -> -RemoveButtonSize.roundToPx() - caption.height
        }
        caption.placeRelative(x, y)
    }
}

/**
 * Edit mode's outline of an item: a dashed rounded rectangle in [outline] just inside its bounds, a solid one in
 * [primary] while [selected].
 */
internal fun Modifier.editOutline(selected: Boolean, primary: Color, outline: Color): Modifier = drawBehind {
    val stroke = if (selected) 2.dp.toPx() else 1.5.dp.toPx()
    val inset = 2.dp.toPx()
    drawRoundRect(
        if (selected) primary else outline,
        topLeft = Offset(inset, inset),
        size = Size(size.width - 2 * inset, size.height - 2 * inset),
        cornerRadius = CornerRadius(16.dp.toPx()),
        style = Stroke(stroke, pathEffect = if (selected) null else editDashes()),
    )
}

/**
 * A resize handle named [description]: a primary pill across an edge when [across] (a height handle) or upright beside
 * one (a width handle), in a touch target 48 dp along it and 20 dp deep, dragged by [handle].
 */
@Composable
internal fun ResizeHandle(across: Boolean, description: String, modifier: Modifier, handle: suspend PointerInputScope.() -> Unit) {
    val pill = MaterialTheme.colorScheme.primary
    Box(
        modifier.size(if (across) 48.dp else 20.dp, if (across) 20.dp else 48.dp).semantics { contentDescription = description }.pointerInput(Unit) { handle() },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(if (across) 32.dp else 6.dp, if (across) 6.dp else 32.dp).drawBehind { drawRoundRect(pill, cornerRadius = CornerRadius(3.dp.toPx())) })
    }
}

/** The one dropdown menu of the app: 12 dp corners. */
@Composable
internal fun LauncherMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(expanded, onDismissRequest, modifier, shape = MaterialTheme.shapes.medium, content = content)
}
