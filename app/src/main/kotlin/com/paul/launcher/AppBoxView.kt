package com.paul.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal const val AppBoxCardTag = "appBoxCard"
internal const val AppBoxTitleTag = "appBoxTitle"
internal const val AppBoxHeaderTag = "appBoxHeader"
internal const val FreeGridTag = "freeGrid"
internal const val FreeGridEmptyTag = "freeGridEmpty"
internal const val AppBoxMenuTag = "appBoxMenu"

/**
 * One app [box] drawn in its place, in its own look: a Card has a rounded card behind its apps (the search pill's
 * colours: [onTheme] is for the Theme drawer background), [BOX_GAP_DP] / 2 in from its place's top and bottom, a Bare
 * box has no card; with [AppBoxLook.showTitle] an [AppBoxHeader] tops it. The rest of the place, less a list's tabs
 * strip, is its apps area: [rows] equal rows (a docked box's [AppBox.rows], an undocked one's [AppBox.rowsIn] its
 * placement) by [columns] equal columns, each app centred in its slot at the box's icon size and labels, in pages of
 * that many rows ([BoxPages]). A list box shows [list] (see [ListBox]) with the callbacks for it ([onUnlockPrivate] is
 * for a tap on a locked private app); a free-grid box shows [apps] (its group's apps and shortcuts) at their [freeGridLayout] cells, its
 * pages its cell rows in blocks of [rows], or its empty state while [apps]
 * is empty; with [settings], inside an [AppDragHost], its apps are dragged to other cells of it, saved through
 * [onSettingsChange] (see [FreeGrid]), while a list box's are dragged by [onDragStart]. A tap on an app calls
 * [onLaunch], a long press opens its menu of [menuActions] (a shortcut's: [shortcutMenuActions]; a tap runs it). Where there are [LocalAppBoxActions], a long press on the
 * box's empty space (one nothing inside takes) opens the box's menu there: Edit layout and App box settings.
 */
@Composable
internal fun AppBoxView(
    box: AppBox,
    columns: Int,
    onTheme: Boolean,
    themed: Boolean,
    loaded: Boolean,
    onLaunch: (AppEntry) -> Unit,
    menuActions: (AppEntry) -> List<AppMenuAction>,
    modifier: Modifier = Modifier,
    apps: List<GroupItem> = emptyList(),
    shortcutMenuActions: (Section.Shortcut) -> List<AppMenuAction> = { emptyList() },
    list: ListBoxView? = null,
    onTurnOnWork: (() -> Unit)? = null,
    onPauseWork: (() -> Unit)? = null,
    privateSection: PrivateSection? = null,
    onUnlockPrivate: () -> Unit = {},
    onTabSelect: (Int) -> Unit = {},
    onDragStart: (AppEntry) -> ((PointerId, Offset) -> Unit)? = { null },
    settings: LauncherSettings? = null,
    onSettingsChange: (LauncherSettings) -> Unit = {},
    rows: Int = box.rows,
) {
    val look = box.look
    val content = LocalContentColor.current
    val card = look.style != AppBoxStyle.Bare
    val colors = cardColors(look, onTheme, MaterialTheme.colorScheme, content)
    val shape = MaterialTheme.shapes.large
    val grid = DrawerGrid(iconSize = look.iconSize, showLabels = look.showLabels)
    val actions = LocalAppBoxActions.current
    var pressedAt by remember { mutableStateOf(Offset.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxSize()
            .then(if (actions != null) Modifier.pointerInput(actions) { detectBoxLongPress(actions) { pressedAt = it; menuOpen = true } } else Modifier),
    ) {
        // The card fills the place but for half the gap above and below; the apps area takes what the title leaves.
        Column(
            Modifier.fillMaxSize().padding(vertical = if (card) (BOX_GAP_DP / 2).dp else 0.dp)
                .then(if (card) Modifier.clip(shape).background(colors.container).testTag(AppBoxCardTag) else Modifier),
        ) {
            CardContent(colors) {
                if (look.showTitle) AppBoxHeader(box.shownTitle, columns, look.iconSize, card, colors.strip)
                val area = Modifier.fillMaxWidth().weight(1f)
                when (box.kind) {
                    is AppBoxKind.List -> if (list != null) {
                        ListBox(
                            list, columns, rows, look, grid, loaded, themed, onLaunch, menuActions, onTurnOnWork, onPauseWork, privateSection,
                            onUnlockPrivate, onTabSelect, onDragStart, area, shortcutMenuActions,
                        )
                    }
                    is AppBoxKind.FreeGrid -> FreeGrid(box, apps, columns, rows, grid, themed, loaded, onLaunch, menuActions, shortcutMenuActions, quiet = !card, settings, onSettingsChange, area)
                    // Drawn by its own cell, not here.
                    is AppBoxKind.Folder -> Unit
                }
            }
        }
        // A point at the press for the menu to hang from; it stays there while the menu fades out.
        Box(Modifier.offset { IntOffset(pressedAt.x.roundToInt(), pressedAt.y.roundToInt()) }) {
            LauncherMenu(
                expanded = menuOpen && actions != null,
                onDismissRequest = { menuOpen = false },
                modifier = Modifier.testTag(AppBoxMenuTag),
            ) {
                AppBoxMenuItems(box.id, actions) { menuOpen = false }
            }
        }
    }
}

/**
 * A box's apps area as [count] pages, [page] drawing each by its index over the whole area: one page (or none) stays
 * put, more snap one whole page at a time through [state], sideways when [horizontal], else down. Nothing shows or
 * takes a touch outside the area, so apps a box too short for its rows squeezes stay off its title and tabs.
 */
@Composable
internal fun BoxPages(count: Int, horizontal: Boolean, state: PagerState, modifier: Modifier = Modifier, page: @Composable (Int) -> Unit) {
    val area = modifier.clipToBounds()
    when {
        count <= 1 -> Box(area) { page(0) }
        horizontal -> HorizontalPager(state, area) { page(it) }
        else -> VerticalPager(state, area) { page(it) }
    }
}

/** [content]'s children in [count] equal slots filling this, top to bottom when [vertical], else start to end: the nth child fills the nth slot. */
@Composable
internal fun EqualSlots(count: Int, vertical: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxSize()) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val edges = gridEdges(if (vertical) height else width, count.coerceAtLeast(1))
        val placeables = measurables.take(edges.size - 1).mapIndexed { i, m ->
            val size = edges[i + 1] - edges[i]
            m.measure(if (vertical) Constraints.fixed(width, size) else Constraints.fixed(size, height))
        }
        layout(width, height) {
            placeables.forEachIndexed { i, p -> if (vertical) p.place(0, edges[i]) else p.place(edges[i], 0) }
        }
    }
}

/** [content] (an app cell) centred up and down in the slot it is given, as tall as it needs even where the slot is shorter. */
@Composable
internal fun CentredInSlot(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) { content() }
}

/**
 * What a Card box is drawn in: its [container], its title [strip], and for an opaque card the [content] colour and
 * [labelShadow] its contents read in (null: keep the drawer's own, as on a translucent card).
 */
internal class CardColors(val container: Color, val strip: Color, val content: Color?, val labelShadow: Boolean?)

/**
 * The colours of a Card box with [look] on a drawer whose content colour is [content]: a translucent card is the
 * content colour at 12% (`surfaceContainerHigh` on the Theme background [onTheme]); an opaque one is always
 * `surfaceContainerHigh` with a `surfaceContainerHighest` strip, its contents in `onSurface` without a label shadow.
 */
internal fun cardColors(look: AppBoxLook, onTheme: Boolean, scheme: ColorScheme, content: Color): CardColors = when {
    look.opaque && look.style == AppBoxStyle.Card -> CardColors(scheme.surfaceContainerHigh, scheme.surfaceContainerHighest, scheme.onSurface, false)
    onTheme -> CardColors(scheme.surfaceContainerHigh, scheme.surfaceContainerHighest, null, null)
    else -> CardColors(content.copy(alpha = 0.12f), content.copy(alpha = 0.08f), null, null)
}

/** [content] under [colors]'s content colour and label shadow where it has them. */
@Composable
internal fun CardContent(colors: CardColors, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalContentColor provides (colors.content ?: LocalContentColor.current),
        LocalLabelShadow provides (colors.labelShadow ?: LocalLabelShadow.current),
        content = content,
    )
}

/**
 * A box's title line, [BOX_TITLE_DP] tall across the box: [name] in labelMedium on one line with an ellipsis, centred
 * up and down, starting (and ending) where the first (last) icon of a box this wide in [columns] with [iconSize] icons
 * starts (ends), at least [minStart] ([minEnd]) in; on a wallpaper drawer ([LocalLabelShadow]) with the app labels'
 * shadow. On a [card] it is a strip across the card's top: [strip] (see [cardColors]); a Bare box's has none. The name is tagged [titleTag].
 */
@Composable
internal fun AppBoxHeader(
    name: String,
    columns: Int,
    iconSize: IconSize,
    card: Boolean,
    strip: Color,
    minStart: Dp = 0.dp,
    minEnd: Dp = 0.dp,
    titleTag: String = AppBoxTitleTag,
) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(BOX_TITLE_DP.dp).then(if (card) Modifier.background(strip).testTag(AppBoxHeaderTag) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        val edge = ((maxWidth / columns.coerceAtLeast(1) - iconSize.dp.dp) / 2).coerceAtLeast(0.dp)
        val style = MaterialTheme.typography.labelMedium
        Text(
            name,
            Modifier.padding(start = maxOf(edge, minStart), end = maxOf(edge, minEnd)).testTag(titleTag),
            style = if (LocalLabelShadow.current) style.copy(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f)) else style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * What a long press on an app box's empty space offers where it opens the box's menu (a drawer or dock outside edit
 * mode): [editLayout] edits the shown drawer with the box selected, [settings] opens the box's settings page. Null
 * where a long press there does nothing.
 */
internal class AppBoxActions(val editLayout: (boxId: String) -> Unit, val settings: (boxId: String) -> Unit) {
    /** Whether a press that began on a box's empty space is still down; the drawer's own long-press menu leaves such a press alone. */
    var pressing = false
}

internal val LocalAppBoxActions = compositionLocalOf<AppBoxActions?> { null }

/** The items of an app box's long-press menu for box [boxId]: Edit layout and App box settings, each calling [actions] and then [onDone]. */
@Composable
internal fun AppBoxMenuItems(boxId: String, actions: AppBoxActions?, onDone: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.edit_layout)) },
        leadingIcon = { Icon(Icons.Filled.Edit, null) },
        onClick = {
            onDone()
            actions?.editLayout(boxId)
        },
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.app_box_settings)) },
        leadingIcon = { Icon(Icons.Filled.Settings, null) },
        onClick = {
            onDone()
            actions?.settings(boxId)
        },
    )
}

/**
 * Calls [onLongPress] with where a press nothing inside the box took was held still past the long-press timeout,
 * then takes the rest of that press. A press an app, tab or button took (its down consumed), or one that something
 * inside starts to take (a scroll), is left alone. Marks [actions] [AppBoxActions.pressing] while a press it watches is down.
 */
private suspend fun PointerInputScope.detectBoxLongPress(actions: AppBoxActions, onLongPress: (Offset) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown()
    actions.pressing = true
    try {
        val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            do {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            } while (
                change != null && change.pressed && !change.isConsumed &&
                (change.position - down.position).getDistance() <= viewConfiguration.touchSlop
            )
        }
        if (ended == null) {
            onLongPress(down.position)
            do {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    } finally {
        actions.pressing = false
    }
}

/**
 * Free-grid [box]'s [apps] in [columns] equal columns and [boxRows] equal rows filling it, each at its
 * [freeGridLayout] cell, centred in its slot at [grid]'s icon size and labels, empty cells left empty; its cell rows go
 * in pages of [boxRows], down or sideways as its [BoxScroll.horizontal] says for its size ([BoxPages]), another
 * [boxRows] starting again at the first page. With no apps, a [quiet] box says "No apps" and a card stays empty. Inside an [AppDragHost], with [settings], an app can be
 * dragged after its long press to another cell of the page shown: while the drag is over one, the apps show where
 * dropping there would put them ([dropBoxApp]), that cell outlined, or tinted with nothing moved where the drop is
 * refused; releasing there saves the drop through [onSettingsChange]. The dragged app is left out meanwhile, and the
 * box turns a page every [EdgePageHoldMillis] while the icon is held near the end of the page it scrolls toward.
 */
@Composable
private fun FreeGrid(
    box: AppBox,
    apps: List<GroupItem>,
    columns: Int,
    boxRows: Int,
    grid: DrawerGrid,
    themed: Boolean,
    loaded: Boolean,
    onLaunch: (AppEntry) -> Unit,
    menuActions: (AppEntry) -> List<AppMenuAction>,
    shortcutMenuActions: (Section.Shortcut) -> List<AppMenuAction>,
    quiet: Boolean,
    settings: LauncherSettings?,
    onSettingsChange: (LauncherSettings) -> Unit,
    modifier: Modifier,
) {
    if (apps.isEmpty()) {
        Box(modifier.testTag(FreeGridEmptyTag), contentAlignment = Alignment.Center) {
            if (quiet && loaded) {
                Text(
                    stringResource(R.string.no_apps_box),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalContentColor.current.copy(alpha = 0.7f),
                )
            }
        }
        return
    }
    val cols = columns.coerceAtLeast(1)
    val rows = boxRows.coerceAtLeast(1)
    val appDrag = LocalAppDrag.current?.takeIf { settings != null }
    val target = remember { DropTarget() }
    DisposableEffect(appDrag, box.id) {
        appDrag?.boxTargets?.put(target, box.id)
        onDispose { appDrag?.boxTargets?.remove(target) }
    }
    val saved = freeGridLayout(box, apps, cols)
    val pages = (saved.maxOf { it.second.row } / rows) + 1
    // Other rows re-cut the pages: it starts again at the first, rather than at a page that may be gone.
    val pager = key(rows) { rememberPagerState { pages } }
    // The cell a drag of one of the box's apps is over, in the page shown.
    val over by remember(appDrag, box.id, rows) {
        derivedStateOf {
            val base = pager.currentPage * rows
            appDrag?.takeIf { it.dragged?.fromBoxId == box.id }?.let { target.cellAt(it.center) }?.let { Cell(it.column, it.row + base) }
        }
    }
    BoxWithConstraints(modifier.onPlaced { target.viewport = it; target.coordinates = it }) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val horizontal = box.look.scroll.horizontal(width, height)
        val xs = gridEdges(width, cols)
        val ys = gridEdges(height, rows)
        val dropOn = { key: String, cell: Cell -> settings?.dropBoxApp(box.id, key, cell, apps, cols) }
        val dragged = appDrag?.dragged?.takeIf { it.fromBoxId == box.id }
        val marker = over
        val draggedKey = dragged?.memberKey
        val preview = if (draggedKey != null && marker != null) dropOn(draggedKey, marker) else null
        val layout = if (preview != null) freeGridLayout(preview.appBox(box.id) ?: box, apps, cols) else saved
        // The dragged app follows the finger instead.
        val placed = layout.filter { it.first.key != draggedKey }
        val refused = MaterialTheme.colorScheme.error.copy(alpha = 0.24f)
        val outline = LocalContentColor.current
        // Toward the next page (1) or the one before (-1) while the icon is held in a band at that end of the page,
        // half a slot deep and at most a quarter of the page; 0 elsewhere or where there is no such page.
        val toward by remember(appDrag, box.id, horizontal, rows, cols) {
            derivedStateOf {
                val drag = appDrag?.takeIf { it.dragged?.fromBoxId == box.id } ?: return@derivedStateOf 0
                val view = target.viewport?.takeIf { it.isAttached } ?: return@derivedStateOf 0
                val p = drag.center - view.positionInRoot()
                // Along the paging and across it.
                val along = if (horizontal) p.x else p.y
                val beside = if (horizontal) p.y else p.x
                val length = if (horizontal) view.size.width else view.size.height
                val breadth = if (horizontal) view.size.height else view.size.width
                val band = minOf(length / (if (horizontal) cols else rows) / 2f, length / 4f)
                // By the page it settled on, so turning one doesn't stop itself halfway.
                when {
                    beside < 0f || beside >= breadth -> 0
                    along in 0f..band && pager.settledPage > 0 -> -1
                    along in length - band..length.toFloat() && pager.settledPage < pager.pageCount - 1 -> 1
                    else -> 0
                }
            }
        }
        LaunchedEffect(toward) {
            if (toward == 0) return@LaunchedEffect
            while (true) {
                delay(EdgePageHoldMillis)
                val next = pager.settledPage + toward
                if (next !in 0 until pager.pageCount) break
                pager.animateScrollToPage(next)
            }
        }
        SideEffect {
            target.xs = xs
            target.ys = ys
            target.onDrop = { app, cell ->
                // A box drops only its own apps.
                app.memberKey?.let { dropOn(it, Cell(cell.column, cell.row + pager.currentPage * rows)) }?.takeIf { it != settings }?.let(onSettingsChange)
            }
        }
        BoxPages(pages, horizontal, pager, Modifier.fillMaxSize().testTag(FreeGridTag)) { page ->
            val base = page * rows
            val shown = placed.filter { it.second.row in base until base + rows }
            val mark = marker?.takeIf { it.row in base until base + rows }
            Layout(
                content = {
                    for ((item, _) in shown) {
                        key(item.key) {
                            CentredInSlot {
                                when (item) {
                                    is GroupItem.App -> AppCell(
                                        item.entry,
                                        { menuActions(item.entry) },
                                        grid.iconSize.dp,
                                        grid.showLabels,
                                        themed,
                                        onClick = { onLaunch(item.entry) },
                                        onDragStart = appDrag?.let { drag ->
                                            { pointer: PointerId, center: Offset ->
                                                drag.start(DraggedItem.app(item.entry, null, grid.iconSize.dp, themed, fromBoxId = box.id), pointer, center)
                                            }
                                        },
                                    )
                                    is GroupItem.Shortcut -> ShortcutCell(
                                        item.shortcut,
                                        AppIconVersions[item.shortcut.packageName],
                                        shortcutMenuActions(item.shortcut),
                                        grid.iconSize.dp,
                                        grid.showLabels,
                                        themed,
                                        onDragStart = appDrag?.let { drag ->
                                            { pointer: PointerId, center: Offset ->
                                                drag.start(DraggedItem(item.shortcut, null, null, grid.iconSize.dp, themed, fromBoxId = box.id), pointer, center)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (mark != null) {
                        if (preview != null) {
                            Box(Modifier.fillMaxSize().border(2.dp, outline, MaterialTheme.shapes.medium).testTag(DropTargetTag))
                        } else {
                            Box(Modifier.fillMaxSize().background(refused).testTag(DropRefusedTag))
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) { measurables, _ ->
                val fixed = { c: Cell -> Constraints.fixed(xs[c.column + 1] - xs[c.column], ys[c.row - base + 1] - ys[c.row - base]) }
                val placeables = shown.mapIndexed { i, (_, c) -> measurables[i].measure(fixed(c)) }
                val markPlaceable = mark?.let { m -> measurables.getOrNull(shown.size)?.measure(fixed(m)) }
                layout(width, height) {
                    placeables.forEachIndexed { i, p -> shown[i].second.let { c -> p.place(xs[c.column], ys[c.row - base]) } }
                    if (mark != null) markPlaceable?.place(xs[mark.column], ys[mark.row - base], zIndex = 1f)
                }
            }
        }
    }
}

/** The key this drag has in a free grid's cells: an app's key or a shortcut's [shortcutMemberKey], null for neither. */
private val DraggedItem.memberKey: String?
    get() = app?.key ?: (section as? Section.Shortcut)?.let { shortcutMemberKey(it.key) }

/** How long a dragged icon is held near the end of a box's page before the box turns to the next page that way, in ms. */
internal const val EdgePageHoldMillis = 500L

/**
 * One Material 3 tab per name, equal widths filling the box and each its full height, the [selected] one marked with
 * the primary indicator and colour; a tap on one calls [onSelect] with its index. Taps only: drags pass to the drawer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupTabs(names: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag(TabsTag)) {
        // The row is as tall as its tallest tab, so each tab asks for the whole box.
        val height = maxHeight
        val content = LocalContentColor.current
        PrimaryTabRow(selectedTabIndex = selected, containerColor = Color.Transparent, contentColor = content) {
            names.forEachIndexed { i, name ->
                // Its own label rather than Tab's text slot, whose 16 dp each side leaves a narrow tab no room.
                Tab(
                    selected = i == selected,
                    onClick = { onSelect(i) },
                    modifier = Modifier.height(height),
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = content,
                ) {
                    Text(
                        name,
                        Modifier.padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * A list box [columns] wide as [view] has it, filling what it is given: with tabs, [GroupTabs] across its top in a
 * [TABS_STRIP_DP] strip, a tap calling [onTabSelect]; below, its apps area: its dynamic sections and matches in an
 * [AppGrid] of [rows] equal lines by [columns], paging sideways if [look]'s scroll says so for that area's size, ending
 * with the Work line (none when [ListBoxView.workOnly], which docks a WorkBar under the area instead) and
 * [privateSection], or "No apps match" (nothing at all until the apps are [loaded]). A tap on a locked private app calls
 * [onUnlockPrivate]. Another tab starts at its first page. [ListBoxView.shortcuts] are among the apps, their menu
 * [shortcutMenuActions].
 */
@Composable
internal fun ListBox(
    view: ListBoxView,
    columns: Int,
    rows: Int,
    look: AppBoxLook,
    grid: DrawerGrid,
    loaded: Boolean,
    themed: Boolean,
    onLaunch: (AppEntry) -> Unit,
    menuActions: (AppEntry) -> List<AppMenuAction>,
    onTurnOnWork: (() -> Unit)?,
    onPauseWork: (() -> Unit)?,
    privateSection: PrivateSection?,
    onUnlockPrivate: () -> Unit,
    onTabSelect: (Int) -> Unit,
    onDragStart: (AppEntry) -> ((PointerId, Offset) -> Unit)?,
    modifier: Modifier = Modifier,
    shortcutMenuActions: (Section.Shortcut) -> List<AppMenuAction> = { emptyList() },
) {
    Column(modifier.testTag(AllAppsTag)) {
        if (view.tabbed) {
            Box(Modifier.fillMaxWidth().height(TABS_STRIP_DP.dp)) { GroupTabs(view.groups.map { it.name }, view.selectedTab, onTabSelect) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    if (!loaded) {
                        // Nothing until the list arrives, so no "No apps match" flashes.
                    } else if (view.workOnly && view.workPaused) {
                        Text(stringResource(R.string.work_apps_paused), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    } else if (view.matches.isEmpty() && view.shortcuts.isEmpty() && view.sections.isEmpty() && !view.workPaused && privateSection == null) {
                        Text(stringResource(if (view.noneHidden) R.string.no_hidden_apps else R.string.no_apps_match), style = MaterialTheme.typography.bodyLarge)
                    } else {
                        AppGrid(
                            view.matches,
                            columns = columns,
                            onLaunch = onLaunch,
                            menuActions = menuActions,
                            modifier = Modifier.fillMaxSize(),
                            rows = rows,
                            horizontal = look.scroll.horizontal(this@BoxWithConstraints.constraints.maxWidth, this@BoxWithConstraints.constraints.maxHeight),
                            pagesKey = view.selectedTab,
                            snap = look.snap,
                            grid = grid,
                            themed = themed,
                            workPaused = view.workPaused,
                            workListed = view.workListed && !view.workOnly,
                            onTurnOnWork = onTurnOnWork,
                            onPauseWork = onPauseWork,
                            privateSection = privateSection,
                            privateLine = !view.privateOnly,
                            hiddenKeys = view.badged,
                            sections = view.sections,
                            lockedKeys = view.lockedKeys,
                            onUnlockPrivate = onUnlockPrivate,
                            onDragStart = onDragStart,
                            query = view.query,
                            shortcuts = view.shortcuts,
                            shortcutMenuActions = shortcutMenuActions,
                        )
                    }
                }
            }
        }
        if (loaded && view.privateOnly && privateSection != null) PrivateSpaceBar(privateSection)
        if (loaded && view.workOnly && view.workListed) WorkBar(view.workPaused, onTurnOnWork, onPauseWork)
    }
}
