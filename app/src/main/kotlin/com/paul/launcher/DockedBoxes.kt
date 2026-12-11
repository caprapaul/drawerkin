package com.paul.launcher

import android.os.Build
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** The stack of docked boxes at [edge]. */
internal fun dockTag(edge: DockEdge) = "dock:${edge.name}"

/** Docked box [boxId] in its stack. */
internal fun dockedBoxTag(boxId: String) = "docked:$boxId"

/**
 * What the docks show for while drawers move: drawer [from] going to [to], [fraction] (0 to 1) of the way; the shown
 * drawer as both while nothing moves.
 */
internal class DockMove(val from: String, val to: String, val fraction: () -> Float)

/** The boxes docked at [edge] on drawer [drawerId], in [LauncherSettings.appBoxes] order: the first nearest the edge. */
internal fun LauncherSettings.dockedOn(drawerId: String, edge: DockEdge): List<AppBox> =
    appBoxes.filter { it.dock == edge && drawerId in it.dockOn }

/** How tall the stack docked at [edge] on drawer [drawerId] is, in dp: what the drawer's grid leaves to it. */
internal fun LauncherSettings.dockHeightDp(drawerId: String, edge: DockEdge): Int = dockedOn(drawerId, edge).sumOf { it.dockHeightDp }

/** How far docked [box] sits from its edge on drawer [drawerId], in dp: the boxes before it at that edge; null when not docked there. */
internal fun LauncherSettings.dockOffsetDp(drawerId: String, box: AppBox): Int? {
    val edge = box.dock ?: return null
    val stack = dockedOn(drawerId, edge)
    val at = stack.indexOfFirst { it.id == box.id }
    return if (at < 0) null else stack.take(at).sumOf { it.dockHeightDp }
}

/** Which of the boxes docked on the drawers a [DockMove] is between a [DockedBoxes] draws. */
internal enum class DockLayer {
    /** All of them. */
    All,

    /** Those docked on the drawer the move leaves but not on the one it goes to, which slides in over them. */
    Under,

    /** All but [Under]'s, over both drawers. */
    Over;

    /** Whether this layer draws [box] during [move]. */
    fun holds(box: AppBox, move: DockMove): Boolean {
        val onFrom = move.from in box.dockOn
        val onTo = move.to in box.dockOn
        val under = onFrom && !onTo
        return (onFrom || onTo) && when (this) {
            All -> true
            Under -> under
            Over -> !under
        }
    }
}

/**
 * The docked boxes' contents by box id, shared by the [DockedBoxes] of each [DockLayer], so a box that goes from one
 * layer to the other keeps its state (the page it shows, an open menu).
 */
internal class DockSlots {
    private val slots = HashMap<String, @Composable (@Composable () -> Unit) -> Unit>()

    /** [content] of box [boxId], kept as it moves between layers. */
    @Composable
    fun Slot(boxId: String, content: @Composable () -> Unit) {
        slots.getOrPut(boxId) { movableContentOf { it: @Composable () -> Unit -> it() } }(content)
    }
}

/** How opaque a docked box is [fraction] of the way between a drawer it is [onFrom] or not and one it is [onTo] or not. */
internal fun dockFade(onFrom: Boolean, onTo: Boolean, fraction: Float): Float =
    (if (onFrom) 1f else 0f) * (1f - fraction) + (if (onTo) 1f else 0f) * fraction

/**
 * The boxes of [settings] docked on the drawers [move] is between that [layer] holds ([DockLayer.holds]): a stack
 * under the top bars and one above the bottom ones, inset as the drawers' grids ([GridInsets]), each box full width
 * (8 dp in for a Card or Titled card) and [AppBox.dockHeightDp] tall, at its [dockOffsetDp] from its edge, each
 * stack as tall as its boxes reach (an Over stack whose boxes are all under stays, empty, for the swipe it may hold).
 * A box both drawers show stays still and opaque; one only one shows moves and fades ([dockFade]) with the move. Drawn
 * over the drawers as [DockLayer.All] or [DockLayer.Over], which slide under them; as [DockLayer.Under] between the
 * drawer [move] leaves and the one sliding in over it. Each box's content is kept in [slots], which the layers drawn
 * together share. Only the boxes [shownId] shows take touches and show up to accessibility. Each box is an [AppBoxView] with its look, [entries] its
 * apps, in the columns its look fits across the drawers' unit grid ([AppBox.columnsFor]); a tap launches through [onLaunch], a long press gives All
 * apps' menu ([appMenuActions]); a free-grid box's apps are dragged to other cells of it, saved through
 * [onSettingsChange] (see [AppBoxView]). Drags that no box scrolls with go to [swipes], the shown drawer's. A long press on a
 * box's empty space opens its menu ([onEditBox], [onBoxSettings] with its id), on other empty dock space the drawer's
 * [DrawerMenu] ([onEditLayout], [onDrawerSettings], [onSettings]), a double-tap runs [onDoubleTap], a two-finger swipe or pinch of [multiTouch]
 * [onMultiTouch], none unless [menuEnabled]. While [edit]
 * is set the boxes' apps take no touches, and each box on its drawer is a [DockEditFrame]; while [topAt] is set (edit
 * mode, root px) the top stack starts no higher. Neither moves for the keyboard, which covers them where it reaches. The
 * bottom stack fades out [keyboardFade] of the way (0 to 1, read while drawing), as the shown drawer changes to its keyboard layout, and takes no touches while
 * it is any way faded; the top stack stays. [allEntries] are all the apps, also those [entries] leaves out (a
 * locked private space's), from which a dynamic group picks (see [listBoxView]). A tabbed box shows its tab in [tabs]
 * (else its first), and a tap on one calls [onTabSelect]; one on a locked Private space tab not yet selected asks to
 * unlock it too ([asksToUnlockOnTab]), one on a paused Work tab not yet selected calls [onTurnOnWork] ([asksToTurnOnWorkOnTab]).
 */
@Composable
internal fun DockedBoxes(
    settings: LauncherSettings,
    move: DockMove,
    shownId: String,
    entries: List<AppEntry>,
    onLaunch: (AppEntry) -> Unit,
    onSettingsChange: (LauncherSettings) -> Unit,
    swipes: DrawerSwipes,
    onEditLayout: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onDrawerSettings: () -> Unit = {},
    onEditBox: (boxId: String) -> Unit = {},
    onBoxSettings: (boxId: String) -> Unit = {},
    edit: DrawerEdit? = null,
    menuEnabled: Boolean = true,
    onDoubleTap: (() -> Unit)? = null,
    multiTouch: Set<Gesture> = emptySet(),
    onMultiTouch: ((Gesture) -> Unit)? = null,
    topAt: (() -> Float)? = null,
    keyboardFade: () -> Float = { 0f },
    loaded: Boolean = true,
    workProfile: WorkProfileState = WorkProfileState(false, false),
    onTurnOnWork: () -> Unit = {},
    onPauseWork: () -> Unit = {},
    privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
    onPrivateSpaceLocked: (Boolean) -> Unit = {},
    onPrivateSpaceSettings: (() -> Unit)? = null,
    privateStore: PrivateStore? = null,
    onInstallInPrivate: ((AppEntry) -> Unit)? = null,
    onOpenGroups: (() -> Unit)? = null,
    allEntries: List<AppEntry> = entries,
    tabs: Map<String, Int> = emptyMap(),
    onTabSelect: (boxId: String, tab: Int) -> Unit = { _, _ -> },
    layer: DockLayer = DockLayer.All,
    slots: DockSlots = remember { DockSlots() },
) {
    val history = LocalAppHistory.current
    // Each edge's boxes on either drawer that this layer draws. The Over layer keeps an edge's stack while all its
    // boxes are under, so a swipe begun on it goes on.
    val stacks = DockEdge.entries.associateWith { edge -> settings.appBoxes.filter { it.dock == edge && DockLayer.All.holds(it, move) } }
        .filterValues { it.isNotEmpty() }
        .mapValues { (_, boxes) -> boxes.filter { layer.holds(it, move) } }
        .filterValues { it.isNotEmpty() || layer == DockLayer.Over }
    if (stacks.isEmpty()) return
    val byKey = remember(entries) { entries.associateBy { it.key } }
    val privatePackages = remember(allEntries) { allEntries.filter { it.privateSpace }.map { it.packageName }.toSet() }
    val appMenu = appMenuActions(settings, byKey.keys, onSettingsChange, onInstallInPrivate, privatePackages, onOpenGroups)
    val context = LocalContext.current
    val shortcutMenu = shortcutMenuActions(
        settings, onSettingsChange, { s -> allEntries.any { it.privateSpace && it.packageName == s.packageName && it.profile == s.profile } }, onOpenGroups,
    )
    val background = (settings.drawers.firstOrNull { it.id == shownId } ?: DEFAULT_HOME).background
    val content = drawerColors(background, MaterialTheme.colorScheme).second
    val labelShadow = background == DrawerBackground.Wallpaper || background == DrawerBackground.DimmedWallpaper
    val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val fade by rememberUpdatedState(keyboardFade)
    val faded = remember { { fade() > 0f } }
    val editing = edit != null
    CompositionLocalProvider(LocalContentColor provides content, LocalLabelShadow provides labelShadow) {
        Box(modifier.fillMaxSize().windowInsetsPadding(GridInsets).onPlaced { area[0] = it }) {
            // A box spans the drawers' grid width, in units.
            val columns = autoGridSize(currentScreenDp()).first
            for ((edge, boxes) in stacks) {
                val top = edge == DockEdge.Top
                val align = if (top) Alignment.TopCenter else Alignment.BottomCenter
                // As far as this layer's boxes reach on either drawer, so its empty space covers no other layer's boxes.
                val height = boxes.maxOfOrNull { box ->
                    maxOf(settings.dockOffsetDp(move.from, box) ?: 0, settings.dockOffsetDp(move.to, box) ?: 0) + box.dockHeightDp
                } ?: 0
                key(edge) {
                    DrawerMenu(
                        shownId,
                        enabled = menuEnabled && !editing,
                        onEditLayout = onEditLayout,
                        onSettings = onSettings,
                        onDrawerSettings = onDrawerSettings,
                        onEditBox = onEditBox,
                        onBoxSettings = onBoxSettings,
                        // A dock holds app boxes only, never a widget.
                        onWidgetAppearance = {},
                        onDoubleTap = onDoubleTap,
                        multiTouch = multiTouch,
                        onMultiTouch = onMultiTouch,
                        modifier = Modifier
                            .align(align)
                            .height(height.dp)
                            .offset {
                                // In edit mode the top stack sits below the edit bar.
                                val at = topAt?.takeIf { top } ?: return@offset IntOffset.Zero
                                val origin = area[0]?.takeIf { it.isAttached }?.positionInRoot()?.y ?: 0f
                                IntOffset(0, (at() - origin).roundToInt().coerceAtLeast(0))
                            }
                            // The bottom stack makes way for the shown drawer's keyboard layout.
                            .then(if (top) Modifier else Modifier.graphicsLayer { alpha = 1f - fade() }.touchesOffWhile(faded))
                            .then(if (editing) Modifier else Modifier.drawerSwipes(swipes))
                            .testTag(dockTag(edge)),
                    ) {
                        for (box in boxes) {
                            key(box.id) {
                                val fromAt = settings.dockOffsetDp(move.from, box)
                                val toAt = settings.dockOffsetDp(move.to, box)
                                val view = if (box.kind is AppBoxKind.List) {
                                    listBoxView(settings, box, entries, "", workProfile, privateSpace, tabs[box.id] ?: 0, allEntries, history)
                                } else {
                                    null
                                }
                                Box(
                                    Modifier
                                        .align(align)
                                        .fillMaxWidth()
                                        .height(box.dockHeightDp.dp)
                                        .offset {
                                            val from = fromAt ?: toAt ?: 0
                                            val to = toAt ?: from
                                            val y = (from + (to - from) * move.fraction()).dp.roundToPx()
                                            IntOffset(0, if (top) y else -y)
                                        }
                                        .graphicsLayer { alpha = dockFade(fromAt != null, toAt != null, move.fraction()) }
                                        .testTag(dockedBoxTag(box.id)),
                                ) {
                                    slots.Slot(box.id) {
                                        AppBoxView(
                                            box,
                                            box.columnsFor(columns),
                                            onTheme = background == DrawerBackground.Theme,
                                            themed = settings.themedIcons,
                                            loaded = loaded,
                                            onLaunch = onLaunch,
                                            menuActions = { appMenu(it, null) },
                                            apps = if (box.kind is AppBoxKind.FreeGrid) settings.freeGridApps(box, entries) else emptyList(),
                                            shortcutMenuActions = { s ->
                                                val from = (box.kind as? AppBoxKind.FreeGrid)?.groupId?.let(::listOf) ?: view?.groups?.map { it.id }.orEmpty()
                                                shortcutMenu(s, removeFromGroupActions(settings, s, from, context, onSettingsChange))
                                            },
                                            list = view,
                                            onTurnOnWork = onTurnOnWork.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P },
                                            onPauseWork = onPauseWork.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P },
                                            privateSection = view?.privateGroup?.takeIf { view.privateVisible }?.let {
                                                PrivateSection(it.name, privateSpace.locked, view.privateMatches, onPrivateSpaceLocked, onPrivateSpaceSettings,
                                                    privateStore.takeIf { !privateSpace.locked })
                                            },
                                            onUnlockPrivate = { onPrivateSpaceLocked(false) },
                                            onTabSelect = {
                                                if (asksToUnlockOnTab(view, it, privateSpace)) onPrivateSpaceLocked(false)
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && asksToTurnOnWorkOnTab(view, it, workProfile)) onTurnOnWork()
                                                onTabSelect(box.id, it)
                                            },
                                            settings = settings,
                                            onSettingsChange = onSettingsChange,
                                            modifier = Modifier
                                                .then(if (!editing && shownId in box.dockOn) Modifier else Inert)
                                                .then(if (box.look.style == AppBoxStyle.Bare) Modifier else Modifier.padding(horizontal = 8.dp)),
                                        )
                                        if (edit != null && edit.drawerId in box.dockOn) DockEditFrame(edit, box, top)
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
 * Docked [box] in [edit]'s edit mode, at the [top] edge or the bottom: a dashed outline, which a tap makes solid,
 * selecting it, or back. While selected, a height handle on its inner edge (the bottom one of a top box, else the
 * top) steps its [AppBox.rows] one per row of its look dragged, by [setBoxRows], live in [edit]'s draft; its height
 * follows in whole units ([AppBox.dockHeightDp]).
 */
@Composable
private fun BoxScope.DockEditFrame(edit: DrawerEdit, box: AppBox, top: Boolean) {
    val section = Section.AppBox(box.id)
    val selected = edit.selected == section
    val screen = currentScreenDp()
    val rowPx = with(LocalDensity.current) { rowHeightDp(box.look.iconSize, box.look.showLabels).dp.toPx() }
    val currentEdit by rememberUpdatedState(edit)
    val currentScreen by rememberUpdatedState(screen)
    val currentRowPx by rememberUpdatedState(rowPx)
    // The rows the box had when the drag began, and how far the handle has moved since, in px.
    val drag = remember { floatArrayOf(0f, 0f) }
    val resize: suspend PointerInputScope.() -> Unit = {
        detectDragGestures(onDragStart = {
            drag[0] = (currentEdit.draft.appBox(box.id)?.rows ?: 1).toFloat()
            drag[1] = 0f
        }) { change, amount ->
            change.consume()
            drag[1] += amount.y
            // Toward the drawer's middle makes it taller: up for a bottom box, down for a top one.
            val rows = drag[0].toInt() + ((if (top) drag[1] else -drag[1]) / currentRowPx).roundToInt()
            currentEdit.draft = currentEdit.draft.setBoxRows(box.id, rows, currentScreen)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(section) { detectTapGestures { currentEdit.selected = section.takeIf { currentEdit.selected != it } } }
            .editOutline(selected, MaterialTheme.colorScheme.primary, LocalContentColor.current.copy(alpha = 0.5f)),
    )
    if (selected) {
        ResizeHandle(
            across = true,
            stringResource(R.string.edit_resize_height, box.name),
            Modifier.align(if (top) Alignment.BottomCenter else Alignment.TopCenter),
            resize,
        )
    }
}

/** Takes no touches, keeping them from what it holds, and hides it from accessibility. */
private val Inert = Modifier
    .clearAndSetSemantics {}
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
