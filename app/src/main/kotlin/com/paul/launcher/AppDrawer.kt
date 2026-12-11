package com.paul.launcher

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.flow.first

/** The most Quick results lines the drawer lists; they scroll when more than fit. */
internal const val QUICK_RESULTS_LIMIT = 20

internal const val SearchFieldTag = "search"

/** The search pill while it is a tap target that opens another drawer's search, not a field. */
internal const val SearchTapTag = "searchTap"
internal const val AllAppsTag = "allApps"
internal const val DrawerTag = "drawer"
internal const val TabsTag = "tabs"

/**
 * A full-screen drawer showing [config] through [DrawerContent] over its background. A swipe that leads somewhere
 * or runs an action by [config]'s gestures and actions, where the content doesn't use it, calls [onSwipe], or goes to
 * [drags] while it follows the swipe (see [DrawerSwipes]). While [edit]
 * is an edit of it, the drawer is in [DrawerEditMode] instead, without swipes, and its Done calls [onEditDone] and an
 * item menu's settings entry [onOpenSettings] with the item's page.
 * [workProfile], [onTurnOnWork], [privateSpace], [onPrivateSpaceLocked], [onPrivateSpaceSettings], [privateStore], [tab], [onTabChange],
 * [onSearchTap], [focusSearch], [onSearchFocused] and [keyboardRoom] go to [DrawerContent].
 */
@Composable
internal fun AppDrawer(
    config: DrawerConfig,
    entries: List<AppEntry>,
    query: String,
    onQueryChange: (String) -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onSettingsChange: (LauncherSettings) -> Unit,
    onSwipe: (Gesture) -> Unit,
    modifier: Modifier = Modifier,
    settings: LauncherSettings = LauncherSettings(),
    edit: DrawerEdit? = null,
    onEditDone: () -> Unit = {},
    onOpenSettings: (page: String) -> Unit = {},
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
    tab: Int = 0,
    onTabChange: (Int) -> Unit = {},
    drags: SwipeDrags? = null,
    onSearchTap: (() -> Unit)? = null,
    focusSearch: Boolean = false,
    onSearchFocused: () -> Unit = {},
    keyboardRoom: KeyboardRoom? = null,
) {
    val swipes = rememberDrawerSwipes(config.swipes, onSwipe, drags)
    val (background, content) = drawerColors(config.background, MaterialTheme.colorScheme)

    Surface(modifier = modifier.fillMaxSize().testTag(DrawerTag), color = background, contentColor = content) {
        if (edit != null) {
            DrawerEditMode(edit, entries.shownWith(workProfile, privateSpace), onEditDone, onOpenSettings, hasWorkProfile = workProfile.exists)
            return@Surface
        }
        DrawerContent(
            config,
            entries,
            query,
            onQueryChange,
            onLaunch,
            onSettingsChange,
            modifier = Modifier.drawerSwipes(swipes),
            settings = settings,
            loaded = loaded,
            workProfile = workProfile,
            onTurnOnWork = onTurnOnWork,
            onPauseWork = onPauseWork,
            privateSpace = privateSpace,
            onPrivateSpaceLocked = onPrivateSpaceLocked,
            onPrivateSpaceSettings = onPrivateSpaceSettings,
            privateStore = privateStore,
            onInstallInPrivate = onInstallInPrivate,
            onOpenGroups = onOpenGroups,
            tab = tab,
            onTabChange = onTabChange,
            onSearchTap = onSearchTap,
            focusSearch = focusSearch,
            onSearchFocused = onSearchFocused,
            keyboardRoom = keyboardRoom,
        )
    }
}

/**
 * What a drawer's grid keeps clear of: the system bars and cutout, not the keyboard (the window keeps its size, and the
 * grid keeps its size too; its items make way for the keyboard's inset by their rules instead, see [DrawerContent]).
 */
internal val GridInsets @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/**
 * [config]'s grid, inset 8 dp from the safe area less the docked boxes shown on it ([DockedBoxes]): as many
 * [GRID_UNIT_DP] unit columns and rows as the screen fits beside the docks ([gridSizeOf], as its cells were saved for),
 * splitting the area into equal cells, each unit a little bigger than [GRID_UNIT_DP] to fill it. Each item shows
 * where [resolveGrid] puts it, filling its cells; items that fit nowhere, and apps and shortcuts of apps that aren't
 * installed, aren't drawn, and empty cells stay empty. An app cell keeps its own height even when a row is shorter. Nothing scrolls but the
 * list boxes (see [ListBox], [listBoxView]), and a free-grid box, which [query] doesn't filter, scrolls too (see [AppBoxView]), each inside its own cells, which
 * [query] filters; Enter in the search field launches the first match, of the first list box in reading order that
 * has one (the built-in box's groups on a drawer without one), or with none runs the web search; while the query starts
 * with a search target's keyword it opens that target instead ([keywordTarget]), and with no term yet does nothing.
 * The boxes show app matches only: the calculator's answer, "Search with" and the shortcut and settings lines
 * ([searchResults]) show only in a search screen's own items (below); no row moves when the field takes focus or the
 * query changes. Drops still go by the rows' own edges. A web search opens in the browser ([openWebSearch])
 * and a target with the app claiming its URL ([openTarget]), and then each clears the search, focus and keyboard as a
 * launch does.
 * As the keyboard comes up, each item of the layout showing makes way for it by its keyboard rule ([solveKeyboard],
 * [effectiveRules]: by default the pill and the items above it in its columns rise just enough to clear it, and the rest
 * stay, covered where it reaches), following the keyboard's inset frame by frame: from the time the field takes focus
 * until the keyboard is down again, so they ride up and back down with it. A pill that is a tap target, or no pill,
 * never moves anything.
 * A drawer whose Search is a field has two states, each showing a layout: Normal ([DrawerConfig.items]) while [query]
 * is blank, whatever the focus and keyboard do, as the keyboard leaves it; Searching while anything is typed. Searching
 * shows its search screen ([DrawerConfig.keyboard]), as the keyboard leaves it too (as drawn while the keyboard is
 * down), which comes up on the first typed character over 200 ms, its items moving to their cells there
 * ([lerpCellRect]), and goes back over 200 ms once the query is blank again; a drawer without one keeps its normal
 * layout. The screen's Search with item
 * ([Section.SearchWith]) shows the "Search with" bar or list ([SearchWithBar], [SearchWithList], by
 * [SearchConfig.withStyle]) and its Quick results item
 * ([Section.QuickResults]) the calculator's answer and the shortcut and settings lines ([QuickResultsLines]), each in
 * its own cell, fading in once something is typed and blank till then; a drawer or screen without such an item shows
 * none of them. The search screen may hold app boxes no item holds ([DrawerConfig.searchOnlyItems]): each shows at its
 * own cell there, as many rows as that fits, fading in as far as the screen is up, and isn't there at all on the
 * normal layout. Enter goes to the list boxes of the layout showing, in its reading order (the built-in box with none
 * there): the search screen's once anything is typed, else the normal layout's. Through [keyboardRoom] the bottom
 * docked boxes ([DockedBoxes]) fade out as far as the search screen is up ([KeyboardRoom]); the keyboard covers them where it reaches. A long
 * press on an app offers "Add to…" (see [AddToDialog]), and on a pinned one "Remove from" the drawer first; both save
 * through [onSettingsChange]; on a pinned shortcut it offers "Remove from" the drawer. While [workProfile] is paused the work apps aren't shown, pinned or in All apps, and
 * a list that lists Work ends with a Work line, "Work apps are paused" with a Turn on button (API 28+, calls
 * [onTurnOnWork]) or "Work apps" with a Pause button (API 28+, calls [onPauseWork]); a work-only box or tab docks a bar
 * with that button instead, and says "Work apps are paused" while paused. A list box with Show as
 * tabs shows one tab per shown group across its top and only the selected tab's group below; a tap on a paused Work
 * tab not yet selected calls [onTurnOnWork] too (API 28+, [asksToTurnOnWorkOnTab]). Each box keeps its own selected tab while [tab] is not 0; a tap on one calls [onTabChange] with 1,
 * and while [tab] is 0 (the caller sets it back on every move) every box is on its first tab. While
 * [privateSpace] is locked its apps are left out everywhere, search included. Where a list shows Private space it
 * ends with its line (see [PrivateSection]; none while searching and locked), or with tabs it is a tab of its own;
 * its apps are never part of the A to Z, and can't be pinned or put in groups. [onPrivateSpaceLocked] locks or unlocks it; its
 * unlocked section also has a settings button while [onPrivateSpaceSettings] is set. Inside an [AppDragHost], a pinned app
 * or one of a list (not a private one) can be dragged after its long press; while the drag is over this drawer's grid
 * as the host's target, outside its edge strips ([DragEdgeStrips]), the items show where dropping on the cell under the
 * icon's middle would put them, the dragged app left out and that cell outlined, or tinted with nothing moved where the
 * drop is refused ([dropItem]). Held instead over the middle of a pinned app or shortcut, not the dragged one, or of a
 * folder (its drop tile, [dropZoneAt]), nothing moves and that item shows its cue: a drop there makes a folder named
 * "Folder" holding both, or puts the item in the folder ([dropOnto]); where that is refused the cell is tinted.
 * Releasing saves the drop through [onSettingsChange]. A pinned app being dragged is
 * left out of its own drawer. A free-grid box's app is dragged only within its box (see [AppBoxView]). An item of an open
 * folder's popup (not a private app) is dragged within its card ([FolderPopup]: reordering a group that stores its
 * members) and, once its middle leaves the card, over the drawer, where a drop takes it out of the folder
 * ([dropOutOfFolder]); dropped back on the folder's own cell, nothing changes.
 * With [onSearchTap] the Search item is the pill with its placeholder and no field, and a tap on it calls
 * [onSearchTap]. Else, while [focusSearch], the search field takes focus and shows the keyboard once it is placed,
 * then calls [onSearchFocused], which should clear [focusSearch].
 */
@Composable
internal fun DrawerContent(
    config: DrawerConfig,
    entries: List<AppEntry>,
    query: String,
    onQueryChange: (String) -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onSettingsChange: (LauncherSettings) -> Unit,
    modifier: Modifier = Modifier,
    settings: LauncherSettings = LauncherSettings(),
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
    tab: Int = 0,
    onTabChange: (Int) -> Unit = {},
    onSearchTap: (() -> Unit)? = null,
    focusSearch: Boolean = false,
    onSearchFocused: () -> Unit = {},
    keyboardRoom: KeyboardRoom? = null,
) {
    val shown = remember(entries, workProfile, privateSpace) { entries.shownWith(workProfile, privateSpace) }
    val byKey = remember(shown) { shown.associateBy { it.key } }
    // Each tabbed box's selected tab; while [tab] is 0 (every move sets it back) they are all on their first.
    var boxTabs by rememberSaveable(stateSaver = BoxTabsSaver) { mutableStateOf(emptyMap<String, Int>()) }
    val tabOf = { boxId: String -> if (tab == 0) 0 else boxTabs[boxId] ?: 0 }
    val selectTab = { boxId: String, i: Int ->
        boxTabs = (if (tab == 0) emptyMap() else boxTabs) + (boxId to i)
        onTabChange(1)
    }
    // The list boxes of [layout] in its reading order.
    val listBoxesOf = { layout: List<GridItem> ->
        layout.inReadingOrder().mapNotNull { item -> (item.section as? Section.AppBox)?.boxId?.takeIf { settings.appBox(it)?.kind is AppBoxKind.List } }
    }
    // The list boxes on this drawer in reading order, or the built-in one for search's Enter when there are none.
    val listBoxIds = listBoxesOf(config.items)
    // Whether a layout with these [pairs] of items and entries keeps a Search field.
    val keepsField = { pairs: List<Pair<GridItem, GridItem?>> -> onSearchTap == null && pairs.any { it.first.section == Section.Search && it.second != null } }
    // With a search screen (a Search field its keyboard layout keeps), the list boxes there in its reading order, those
    // it shares with the normal layout and its own; they alone get the results and Enter. Null without one.
    val searchListIds = config.keyboard?.takeIf { keepsField(config.keyboardPairs()) }?.let(listBoxesOf)
    var searchFocused by remember { mutableStateOf(false) }
    // The list boxes the results and Enter go to, those of the layout showing: once anything is typed the search
    // screen's (the normal one's without one), else the normal layout's.
    val resultBoxIds = if (query.isNotBlank()) searchListIds ?: listBoxIds else listBoxIds
    val history = LocalAppHistory.current
    // A list box with idle groups shows them while this drawer's search is blank; with no search they never show.
    val idle = query.isBlank() && config.items.any { it.section == Section.Search }
    val views = remember(shown, entries, history, settings, query, workProfile, privateSpace, listBoxIds, searchListIds, resultBoxIds, tab, boxTabs, idle) {
        // The built-in box's too where no list box gets the results, for Enter.
        val ids = (listBoxIds + searchListIds.orEmpty()).distinct()
        (if (resultBoxIds.isEmpty()) ids + ALL_APPS_BOX_ID else ids).associateWith { id ->
            listBoxView(settings, settings.appBox(id) ?: ALL_APPS_BOX, shown, query, workProfile, privateSpace, tabOf(id), entries, history, idle)
        }
    }
    val screen = currentScreenDp()
    val removeFrom = stringResource(R.string.remove_from, config.name)
    val folderName = stringResource(R.string.new_folder_name)
    val privatePackages = remember(entries) { entries.filter { it.privateSpace }.map { it.packageName }.toSet() }
    val appMenu = appMenuActions(settings, byKey.keys, onSettingsChange, onInstallInPrivate, privatePackages, onOpenGroups)
    // Remove from this drawer only where the app is one of its pinned items.
    val isPrivateShortcut = { s: Section.Shortcut -> entries.any { it.privateSpace && it.packageName == s.packageName && it.profile == s.profile } }
    val shortcutMenu = shortcutMenuActions(settings, onSettingsChange, isPrivateShortcut, onOpenGroups)
    val menuActions = { app: AppEntry, pinnedHere: Boolean ->
        appMenu(app, if (pinnedHere) AppMenuAction(removeFrom, Icons.Filled.Clear) { onSettingsChange(settings.unpinApp(config.id, app.key)) } else null)
    }
    // What the first list box shows, from this drawer's own search config; nothing while the pill opens another drawer's search.
    val results = remember(query, config.search, onSearchTap == null) { if (onSearchTap == null) searchResults(query, config.search) else emptyList() }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // Runs a web search or opens a target as a launch does: once it opens, the search is cleared.
    val clearIfOpened = { opened: Boolean ->
        if (opened) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            onQueryChange("")
        }
    }
    val shortcutSystem = LocalShortcutSystem.current
    val shortcutIndex = LocalShortcutIndex.current
    // The shortcut and settings lines show only in a search screen's Quick results item, up to QUICK_RESULTS_LIMIT, scrolling in its cell.
    val hasQuickResults = onSearchTap == null && config.searchOnlyItems().any { it.section == Section.QuickResults }
    val quick = config.search.quick
    val shortcuts = remember(shortcutIndex, shown, query, history, hasQuickResults, quick.shortcuts, quick.shortcutsOff) {
        if (hasQuickResults && quick.shortcuts) shortcutMatches(shortcutIndex, shown, query, history, QUICK_RESULTS_LIMIT, quick.shortcutsOff) else emptyList()
    }
    val startShortcut = { shortcut: IndexedShortcut ->
        val section = Section.Shortcut(shortcut.packageName, shortcut.id, shortcut.label, shortcut.profile)
        val started = shortcutSystem?.start(section) ?: false
        clearIfOpened(started)
        if (!started) Toast.makeText(context, context.getString(R.string.shortcut_unavailable), Toast.LENGTH_SHORT).show()
    }
    val settingsScreens = LocalSettingsScreens.current
    val settingsLines = remember(settingsScreens, query, hasQuickResults, quick.settings) {
        if (hasQuickResults && quick.settings) settingsMatches(settingsScreens, query, QUICK_RESULTS_LIMIT) else emptyList()
    }
    val settingsPackage = remember(context, settingsScreens) { settingsAppPackage(context.packageManager) }
    val settingsApp = remember(shown, settingsPackage) { shown.firstOrNull { it.packageName == settingsPackage && it.profile == null } }
    val startSettings = { screen: SettingsScreen ->
        val opened = openSettingsScreen(context, screen)
        clearIfOpened(opened)
        if (!opened) Toast.makeText(context, context.getString(R.string.settings_screen_unavailable), Toast.LENGTH_SHORT).show()
    }
    val webSearch = { url: String -> clearIfOpened(openWebSearch(context, url)) }
    val openTargetUrl = { url: String -> clearIfOpened(openTarget(context, url)) }
    val area = remember { AreaPosition() }
    val ime = WindowInsets.ime
    val imeDensity = LocalDensity.current
    // The items follow the keyboard from the time the field takes focus until the keyboard is down again, so they ride
    // back down with it; a drawer whose field never had focus (one pulled in during a swipe) stays put.
    var followsKeyboard by remember { mutableStateOf(false) }
    LaunchedEffect(searchFocused) {
        if (searchFocused) {
            followsKeyboard = true
        } else {
            snapshotFlow { ime.getBottom(imeDensity) }.first { it == 0 }
            followsKeyboard = false
        }
    }
    // The search screen is up while anything is typed, whatever the focus and keyboard do: it comes up over 200 ms on
    // the first character and goes down over 200 ms once the query is blank again.
    val typed = query.isNotBlank()
    val hold = remember { Animatable(if (typed) 1f else 0f) }
    LaunchedEffect(typed) {
        val target = if (typed) 1f else 0f
        if (hold.value != target) hold.animateTo(target, tween(200))
    }
    val keyboardHeight = remember(context) { KeyboardHeight.from(context) }
    val orientation = LocalConfiguration.current.orientation
    DisposableEffect(keyboardRoom) {
        onDispose { keyboardRoom?.fade = null }
    }
    val appDrag = LocalAppDrag.current
    val dropTarget = remember { DropTarget() }
    DisposableEffect(appDrag, config.id) {
        appDrag?.targets?.put(config.id, dropTarget)
        onDispose { appDrag?.targets?.remove(config.id, dropTarget) }
    }
    // Where on this drawer's grid a drag is while it is the drop target: its cell, and the item whose drop tile holds
    // the icon's middle; only a change of either recomposes.
    val over by remember(appDrag, config.id) {
        derivedStateOf {
            // A box's app drops only on its box; over an open folder's card, the card has the drop.
            appDrag?.takeIf {
                it.dragged?.fromBoxId == null && it.dragged != null && it.targetId == config.id && it.edgeAt(it.center) == null && it.cardAt(it.center) == null
            }
                ?.let { dropTarget.spotAt(it.center) }
        }
    }
    // Drags [app], pinned here when [pinned], else from All apps; private apps can't be pinned, so aren't dragged.
    val dragStart = { app: AppEntry, pinned: Boolean ->
        if (appDrag == null || app.privateSpace) {
            null
        } else {
            { pointer: PointerId, center: Offset ->
                appDrag.start(DraggedItem.app(app, config.id.takeIf { pinned }, config.grid.iconSize.dp, settings.themedIcons), pointer, center)
            }
        }
    }

    // Drags pinned shortcut [shortcut] of this drawer.
    val shortcutDragStart = { shortcut: Section.Shortcut ->
        appDrag?.let { drag ->
            { pointer: PointerId, center: Offset ->
                drag.start(DraggedItem.shortcut(shortcut, config.id, config.grid.iconSize.dp, settings.themedIcons), pointer, center)
            }
        }
    }

    // The folder open in its popup, one at a time; it belongs to this drawer, so another drawer starts with none.
    var openFolder by remember(config.id) { mutableStateOf<OpenFolder?>(null) }
    val folderCells = remember { HashMap<String, LayoutCoordinates>() }
    // The open folder's box while it still is a folder on this drawer, nothing is typed and the drawer is still the shown one.
    val popupBox = openFolder?.let { open ->
        settings.appBox(open.boxId)?.takeIf { box ->
            box.kind is AppBoxKind.Folder && config.items.any { (it.section as? Section.AppBox)?.boxId == box.id } &&
                query.isBlank() && (keyboardRoom != null || !open.shown)
        }
    }
    BackHandler(enabled = popupBox != null) { openFolder = null }
    LaunchedEffect(openFolder, popupBox == null) {
        if (openFolder != null && popupBox == null) openFolder = null
    }
    val labelShadow = config.background == DrawerBackground.Wallpaper || config.background == DrawerBackground.DimmedWallpaper
    CompositionLocalProvider(LocalLabelShadow provides labelShadow) {
        // The area between the docked boxes shown on this drawer ([DockedBoxes]), so nothing sits or drops under them.
        val docks = Modifier.padding(top = settings.dockHeightDp(config.id, DockEdge.Top).dp, bottom = settings.dockHeightDp(config.id, DockEdge.Bottom).dp)
        BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(GridInsets).then(docks).onPlaced { area.coordinates = it }) {
            val density = LocalDensity.current
            val inset = with(density) { GridInset.roundToPx() }
            val width = (constraints.maxWidth - 2 * inset).coerceAtLeast(0)
            val height = (constraints.maxHeight - 2 * inset).coerceAtLeast(0)
            // The units as the migration, edit mode and adding count them, from the whole screen less the docks, so saved
            // cells stay put; the area left inside the bars and docks is split into that many columns and rows.
            val (columns, rows) = settings.gridSizeOf(config.id, screen)
            val xs = gridEdges(width, columns)
            val ys = rowEdges(height, rows)
            val dropOn = { item: DraggedItem, cell: Cell ->
                val folderId = item.fromFolderId
                when {
                    folderId == null -> settings.dropItem(item.fromDrawerId, item.section, config.id, cell, columns, rows, byKey.keys)
                    // Back on the folder's own cell: nothing changes.
                    resolvedInReadingOrder(config.items, columns, rows, byKey.keys).any { it != null && it.covers(cell) && (it.section as? Section.AppBox)?.boxId == folderId } -> settings
                    else -> item.section.memberKey?.let { settings.dropOutOfFolder(folderId, it, config.id, cell, columns, rows, byKey.keys) }
                }
            }
            // The item of this drawer [item] drops onto at [spot] rather than beside: a pinned app or shortcut other than
            // itself, or a folder, whose drop tile holds the icon's middle. Only an item pinned or from a list does; one out
            // of a folder drops by cell alone (and a box's never drops here).
            val ontoOf = { item: DraggedItem, spot: DropSpot ->
                spot.onto?.takeIf { i ->
                    val section = config.items.getOrNull(i)?.section
                    item.fromFolderId == null && section != null &&
                        ((section is Section.App || section is Section.Shortcut) && !section.sameAs(item.section) || settings.isFolder(section))
                }
            }
            // A drop at [spot]: onto the item there ([dropOnto]: a new folder, or into the folder), else on its cell.
            val dropAt = { item: DraggedItem, spot: DropSpot ->
                val onto = ontoOf(item, spot)
                if (onto == null) dropOn(item, spot.cell) else settings.dropOnto(item.fromDrawerId, item.section, config.id, onto, folderName, item.app?.privateSpace == true)
            }
            val resolved = remember(config.items, columns, rows, byKey) { resolvedInReadingOrder(config.items, columns, rows, byKey.keys) }
            val iconDp = config.grid.iconSize.dp
            val showLabels = config.grid.showLabels
            SideEffect {
                dropTarget.xs = xs
                dropTarget.ys = ys
                dropTarget.items = resolved
                dropTarget.iconDp = iconDp
                dropTarget.showLabels = showLabels
                dropTarget.density = density
                dropTarget.onDropAt = { app, spot -> dropAt(app, spot)?.let(onSettingsChange) }
            }
            val dragged = appDrag?.dragged
            val spot = over
            val onto = if (dragged != null && spot != null) ontoOf(dragged, spot) else null
            val preview = if (dragged != null && spot != null) dropAt(dragged, spot) else null
            // Held over an item it would drop onto, nothing moves: that item shows its cue, or the cell the refusal.
            val cued = onto?.let { config.items[it].section }?.takeIf { preview != null }
            val moved = preview?.takeIf { onto == null }
            // The dragged app follows the finger instead: out of its own drawer, and out of the cell it would drop on.
            val lifted = dragged?.takeIf { it.fromDrawerId == config.id || moved != null }?.section
            val shownDrawer = moved?.drawers?.firstOrNull { it.id == config.id } ?: config
            // Each shown item at its cell, with its cell on the Searching layout where the drawer has one.
            val items = placedItems(shownDrawer.items, shownDrawer.keyboardPairs().map { it.second }, byKey, columns, rows)
                .filter { it.first.section != lifted }
            val search = items.firstOrNull { it.first.section == Section.Search }
            // A drawer whose Search is a field changes to its search screen ([DrawerConfig.keyboard]) once something is
            // typed: the pill's cell there, or null without one.
            val searchKeyboard = search?.searching?.takeIf { onSearchTap == null }
            // Each child of the grid with its cells on the two layouts: the items, then the entries no item owns, at
            // their cells on the search screen (its Search with, Quick results and own boxes).
            val searchOwn = if (searchKeyboard == null) emptyList() else placedOwn(items.mapNotNull { it.searching }, shownDrawer.searchOnlyItems(), columns, rows)
            val cells = layoutCells(items, searchOwn, searchKeyboard != null)
            // How far the search screen is up, 0 to 1, easing up on the first typed character and down once the query
            // is blank, whatever the keyboard does; always 0 without one. Read while placing; the hold is state, so a
            // derived state of it follows it.
            val held = { if (searchKeyboard == null) 0f else hold.value }
            // The normal layout as the keyboard leaves it, by its entries' rules; and the search screen likewise, on a
            // drawer with one.
            val normalSolve = remember(cells, settings, config.search) { settings.layoutSolve(cells, config.search) { it.normal } }
            val searchingSolve = remember(cells, settings, config.search, searchKeyboard != null) {
                if (searchKeyboard != null) settings.layoutSolve(cells, config.search) { it.searching } else null
            }
            // Where the keyboard is for the grid, which the items make way for: from the time the field takes focus until
            // the keyboard is down again, else down, so a pill that is a tap target, or no pill, never moves anything.
            // Read while placing and drawing; it reads the focus and the keyboard's inset, which are state.
            val keyboardAt = {
                val at = area.coordinates?.takeIf { followsKeyboard && it.isAttached }
                val root = at?.findRootCoordinates()
                if (at == null || root == null) {
                    KeyboardAt.Down
                } else {
                    val imeBottom = ime.getBottom(density)
                    KeyboardAt(
                        root.size.height - imeBottom - (at.positionInRoot().y + inset),
                        keyboardProgress(imeBottom, keyboardHeight.heightFor(orientation, root.size.height)),
                    )
                }
            }
            val currentHeld by rememberUpdatedState(held)
            val currentKeyboardAt by rememberUpdatedState(keyboardAt)
            val refused = MaterialTheme.colorScheme.error.copy(alpha = 0.24f)
            val outline = LocalContentColor.current
            SideEffect {
                // How far the layout showing is the drawer's search screen: as far as that is up; null without one.
                keyboardRoom?.fade = if (searchKeyboard != null) held else null
            }

            GridCells(
                cells,
                xs,
                ys,
                Modifier
                    .padding(GridInset)
                    .onPlaced { dropTarget.coordinates = it },
                normalSolve = normalSolve,
                searchingSolve = searchingSolve,
                keyboardAt = keyboardAt,
                held = held,
                marker = spot?.cell?.takeIf { cued == null },
                markerContent = {
                    if (preview != null) {
                        Box(Modifier.fillMaxSize().border(2.dp, outline, MaterialTheme.shapes.medium).testTag(DropTargetTag))
                    } else {
                        Box(Modifier.fillMaxSize().background(refused).testTag(DropRefusedTag))
                    }
                },
            ) { index, layouts, cellHeight ->
                val item = layouts.first
                when (val section = item.section) {
                    Section.Search -> ItemFrame(config.search.barLook, stringResource(R.string.section_search), config.background == DrawerBackground.Theme, Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            if (onSearchTap != null) {
                                SearchPill(
                                    query = "",
                                    onQueryChange = {},
                                    onSearch = {},
                                    onTheme = config.background == DrawerBackground.Theme,
                                    look = config.search.look,
                                    modifier = Modifier.weight(1f).clip(CircleShape).clickable(onClick = onSearchTap).testTag(SearchTapTag),
                                    interactive = false,
                                )
                            } else {
                                val focus = remember { FocusRequester() }
                                SearchPill(
                                    query = query,
                                    onQueryChange = onQueryChange,
                                    onSearch = {
                                        val picked = results.firstNotNullOfOrNull { result -> (result as? SearchResult.Target)?.takeIf { it.keyword } }
                                        val target = searchTarget(resultBoxIds.ifEmpty { listOf(ALL_APPS_BOX_ID) }.mapNotNull { views[it] }, query, history)
                                        if (picked != null) {
                                            // A keyword picked a target: it opens, whatever app matches; with no term yet, nothing does.
                                            picked.url?.let(openTargetUrl)
                                        } else if (target != null) {
                                            val (v, app) = target
                                            if (app.key in v.lockedKeys) onPrivateSpaceLocked(false) else onLaunch(app)
                                        } else {
                                            // No app matches: the web search, as its chip runs it.
                                            results.firstNotNullOfOrNull { it as? SearchResult.WebSearch }?.let { webSearch(it.url) }
                                        }
                                    },
                                    onTheme = config.background == DrawerBackground.Theme,
                                    look = config.search.look,
                                    modifier = Modifier.weight(1f),
                                    fieldModifier = Modifier.focusRequester(focus).onFocusChanged { searchFocused = it.isFocused }.testTag(SearchFieldTag),
                                )
                                // Runs once the field is composed and placed in its cell, which the grid's layout composes.
                                if (focusSearch) {
                                    LaunchedEffect(Unit) {
                                        focus.requestFocus()
                                        keyboard?.show()
                                        onSearchFocused()
                                    }
                                }
                            }
                        }
                    }
                    is Section.AppBox -> settings.appBox(section.boxId)?.let { box ->
                        if (box.kind is AppBoxKind.Folder) {
                            Box(Modifier.fillMaxSize().wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) {
                                val items = remember(settings, box, shown, history) { settings.folderItems(box, shown, history).installedIn(shown) }
                                DisposableEffect(box.id) { onDispose { folderCells.remove(box.id) } }
                                FolderCell(
                                    box, items, settings, config.grid.iconSize.dp, config.grid.showLabels, settings.themedIcons,
                                    dropCue = section == cued,
                                    onOpen = {
                                        val cell = folderCells[box.id]
                                        val at = area.coordinates
                                        if (cell != null && at != null && cell.isAttached && at.isAttached) {
                                            openFolder = OpenFolder(box.id, at.localBoundingBoxOf(cell), keyboardRoom != null)
                                        }
                                    },
                                    modifier = Modifier.onGloballyPositioned { folderCells[box.id] = it },
                                )
                            }
                            return@let
                        }
                        val view = views[section.boxId]
                        // While the drawer changes to its search screen, the rows its place on each layout fits, in
                        // whole units, as the keyboard leaves them (see [morphRows], [keyboardPlaces]); recomposed only
                        // when that count changes, not each frame of the way.
                        val morphed by remember(cells, index, box, ys, normalSolve, searchingSolve) {
                            derivedStateOf {
                                val at = keyboardPlaces(cells, normalSolve, searchingSolve, ys, currentKeyboardAt())
                                val normalRows = box.rowsIn(wholeUnits(ys, layouts.normalAt.row, at.normal[index]))
                                val keyboardRows = box.rowsIn(wholeUnits(ys, layouts.searchingAt.row, at.searching[index]))
                                morphRows(normalRows, keyboardRows, currentHeld())
                            }
                        }
                        AppBoxView(
                            box,
                            box.columnsFor(item.width),
                            onTheme = config.background == DrawerBackground.Theme,
                            themed = settings.themedIcons,
                            loaded = loaded,
                            onLaunch = onLaunch,
                            menuActions = { menuActions(it, false) },
                            apps = if (box.kind is AppBoxKind.FreeGrid) settings.freeGridApps(box, shown) else emptyList(),
                            shortcutMenuActions = { s ->
                                val from = (box.kind as? AppBoxKind.FreeGrid)?.groupId?.let(::listOf) ?: view?.groups?.map { it.id }.orEmpty()
                                shortcutMenu(s, removeFromGroupActions(settings, s, from, context, onSettingsChange))
                            },
                            list = view,
                            onTurnOnWork = onTurnOnWork.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P },
                            onPauseWork = onPauseWork.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P },
                            privateSection = view?.privateGroup?.takeIf { view.privateVisible }?.let {
                                PrivateSection(it.name, privateSpace.locked, view.privateMatches, onPrivateSpaceLocked, onPrivateSpaceSettings,
                                    privateStore.takeIf { !privateSpace.locked && query.isBlank() })
                            },
                            onUnlockPrivate = { onPrivateSpaceLocked(false) },
                            onTabSelect = {
                                if (asksToUnlockOnTab(view, it, privateSpace)) onPrivateSpaceLocked(false)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && asksToTurnOnWorkOnTab(view, it, workProfile)) onTurnOnWork()
                                selectTab(section.boxId, it)
                            },
                            onDragStart = { dragStart(it, false) },
                            settings = settings,
                            onSettingsChange = onSettingsChange,
                            rows = morphed,
                        )
                    }
                    is Section.App -> Box(Modifier.fillMaxSize().wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) {
                        val app = byKey.getValue(section.key)
                        AppCell(
                            app,
                            { menuActions(app, true) },
                            config.grid.iconSize.dp,
                            config.grid.showLabels,
                            settings.themedIcons,
                            onClick = { onLaunch(app) },
                            onDragStart = dragStart(app, true),
                            dropCue = section == cued,
                        )
                    }
                    is Section.Shortcut -> Box(Modifier.fillMaxSize().wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) {
                        ShortcutCell(
                            section,
                            AppIconVersions[section.packageName],
                            shortcutMenu(section, listOf(AppMenuAction(removeFrom, Icons.Filled.Clear) { onSettingsChange(settings.removeShortcut(config.id, section.key)) })),
                            config.grid.iconSize.dp,
                            config.grid.showLabels,
                            settings.themedIcons,
                            onDragStart = shortcutDragStart(section),
                            dropCue = section == cued,
                        )
                    }
                    is Section.Widget -> WidgetSection(section.appWidgetId, cellHeight, look = settings.widgetLook(section.appWidgetId), onTheme = config.background == DrawerBackground.Theme)
                    // Bare on the drawer, blank until something is typed, then fading in.
                    Section.SearchWith -> SearchOnlyContent(typed) {
                        val onTheme = config.background == DrawerBackground.Theme
                        ItemFrame(config.search.withLook, stringResource(R.string.search_with), onTheme, Modifier.fillMaxSize()) {
                            if (config.search.withStyle == SearchWithStyle.List) {
                                SearchWithList(
                                    results, config.search.targets, query.trim(), onTheme, webSearch, openTargetUrl,
                                    Modifier.fillMaxSize(), config.grid.iconSize.dp.dp, settings.themedIcons,
                                    config.search.withLook.scroll, config.search.withLook.snap,
                                )
                            } else {
                                SearchWithBar(results, config.search.targets, onTheme, webSearch, openTargetUrl, Modifier.fillMaxSize(), config.grid.iconSize.dp.dp, settings.themedIcons, config.search.withLook.scroll, config.search.withLook.snap)
                            }
                        }
                    }
                    Section.QuickResults -> SearchOnlyContent(typed) {
                        ItemFrame(config.search.quickLook, stringResource(R.string.section_quick_results), config.background == DrawerBackground.Theme, Modifier.fillMaxSize()) {
                            QuickResultsLines(
                                if (quick.calculator) results.firstNotNullOfOrNull { it as? SearchResult.Calculation }?.result else null,
                                searchItems(shortcuts, settingsLines, limit = QUICK_RESULTS_LIMIT),
                                config.grid.iconSize.dp,
                                settings.themedIcons,
                                config.background == DrawerBackground.Theme,
                                startShortcut,
                                startSettings,
                                settingsApp,
                                Modifier.fillMaxSize(),
                                config.search.quickLook.scroll,
                                config.search.quickLook.snap,
                            )
                        }
                    }
                }
            }
            popupBox?.let { box ->
                val open = openFolder ?: return@let
                val kind = box.kind as AppBoxKind.Folder
                val items = remember(settings, box, shown, history) { settings.folderItems(box, shown, history).installedIn(shown) }
                val storesMembers = settings.groups.firstOrNull { it.id == kind.groupId }?.storesMembers == true
                val removeFromFolder = stringResource(R.string.remove_from, box.name)
                // Drags [item] out of the folder, or within it; private apps can't be pinned, so aren't dragged.
                val folderDragStart = { item: GroupItem ->
                    appDrag?.takeIf { (item as? GroupItem.App)?.entry?.privateSpace != true }?.let { drag ->
                        { pointer: PointerId, center: Offset ->
                            drag.start(DraggedItem.folderItem(item, box.id, box.look.iconSize.dp, settings.themedIcons), pointer, center)
                        }
                    }
                }
                FolderPopup(
                    box,
                    items,
                    open.cell,
                    onWallpaper = labelShadow,
                    onClose = { openFolder = null },
                    litCell = {
                        FolderCell(box, items, settings, config.grid.iconSize.dp, config.grid.showLabels, settings.themedIcons, onOpen = {}, interactive = false)
                    },
                    onMove = kind.groupId?.takeIf { storesMembers }?.let { id -> { key, before -> onSettingsChange(settings.moveGroupMember(id, key, before)) } },
                ) { item ->
                    when (item) {
                        is GroupItem.App -> AppCell(
                            item.entry,
                            { menuActions(item.entry, false) + listOfNotNull(
                                kind.groupId?.takeIf { storesMembers }?.let { id ->
                                    AppMenuAction(removeFromFolder, Icons.Filled.Clear) { onSettingsChange(settings.setInGroup(id, item.entry.key, false)) }
                                },
                            ) },
                            box.look.iconSize.dp,
                            box.look.showLabels,
                            settings.themedIcons,
                            onClick = {
                                openFolder = null
                                onLaunch(item.entry)
                            },
                            onDragStart = folderDragStart(item),
                        )
                        is GroupItem.Shortcut -> Box(Modifier.onTapped { openFolder = null }) {
                            ShortcutCell(
                                item.shortcut,
                                AppIconVersions[item.shortcut.packageName],
                                shortcutMenu(item.shortcut, removeFromGroupActions(settings, item.shortcut, listOfNotNull(kind.groupId), context, onSettingsChange)),
                                box.look.iconSize.dp,
                                box.look.showLabels,
                                settings.themedIcons,
                                onDragStart = folderDragStart(item),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * An app's long-press menu items as All apps has them, after [first] when given: "Add to…" (see [AddToDialog]) and
 * "Groups" (see [GroupsDialog]), whose dialogs this shows and which save through [onSettingsChange]; none for a private
 * app, whose menu has only the system's items. [installed] are the shown apps' keys, which pinning checks. A personal
 * app not among [privatePackages] ends with "Install in private space", which calls [installInPrivate] when given.
 */
@Composable
internal fun appMenuActions(
    settings: LauncherSettings,
    installed: Set<String>,
    onSettingsChange: (LauncherSettings) -> Unit,
    installInPrivate: ((AppEntry) -> Unit)? = null,
    privatePackages: Set<String> = emptySet(),
    onOpenGroups: (() -> Unit)? = null,
): (AppEntry, AppMenuAction?) -> List<AppMenuAction> {
    val context = LocalContext.current
    val screen = currentScreenDp()
    var addToApp by remember { mutableStateOf<AppEntry?>(null) }
    var groupsApp by remember { mutableStateOf<AppEntry?>(null) }
    val addTo = stringResource(R.string.add_to)
    val groupsLabel = stringResource(R.string.groups_menu)
    val installLabel = stringResource(R.string.install_in_private)
    addToApp?.let { app ->
        AddToDialog(
            app,
            settings.drawers,
            settings.drawersHolding(app.key),
            onToggle = { id, holds ->
                if (holds) {
                    onSettingsChange(settings.unpinApp(id, app.key))
                } else {
                    val pinned = settings.pinApp(id, app.key, screen, installed, privateApp = app.privateSpace)
                    if (pinned != null) onSettingsChange(pinned) else showNoRoom(context, settings.drawers.first { it.id == id }.name)
                }
            },
            onDismiss = { addToApp = null },
        )
    }
    groupsApp?.let { app ->
        GroupsDialog(
            app.label,
            settings.menuGroups(),
            settings.groupsHolding(app.key),
            onToggle = { id, holds -> onSettingsChange(settings.setInGroup(id, app.key, !holds, privateApp = app.privateSpace)) },
            onDismiss = { groupsApp = null },
            onOpenGroups = onOpenGroups,
        )
    }
    return { app, first ->
        // A private app can't be pinned or put in groups: its menu has only the system's items.
        if (app.privateSpace) emptyList() else listOfNotNull(
            first,
            AppMenuAction(addTo, Icons.Filled.Add) { addToApp = app },
            AppMenuAction(groupsLabel, Icons.Filled.Person) { groupsApp = app },
            if (installInPrivate != null && app.profile == null && app.packageName !in privatePackages) {
                AppMenuAction(installLabel, Icons.Filled.Lock) { installInPrivate(app) }
            } else {
                null
            },
        )
    }
}

/**
 * A pinned shortcut's long-press menu items after [first] (see [shortcutMenuActions]'s result): "Groups" (see
 * [GroupsDialog], your own manual groups only), whose dialog this shows and which saves through [onSettingsChange]; none
 * for a shortcut that [isPrivate] says is the private space's, which never joins groups.
 */
@Composable
internal fun shortcutMenuActions(
    settings: LauncherSettings,
    onSettingsChange: (LauncherSettings) -> Unit,
    isPrivate: (Section.Shortcut) -> Boolean = { false },
    onOpenGroups: (() -> Unit)? = null,
): (Section.Shortcut, List<AppMenuAction>) -> List<AppMenuAction> {
    var groupsShortcut by remember { mutableStateOf<Section.Shortcut?>(null) }
    val groupsLabel = stringResource(R.string.groups_menu)
    groupsShortcut?.let { shortcut ->
        GroupsDialog(
            shortcut.label,
            settings.shortcutMenuGroups(),
            settings.groupsHoldingShortcut(shortcut.key).map { it.id },
            onToggle = { id, holds -> onSettingsChange(settings.setShortcutInGroup(id, shortcut, !holds)) },
            onDismiss = { groupsShortcut = null },
            onOpenGroups = onOpenGroups,
        )
    }
    return { shortcut, first ->
        if (isPrivate(shortcut)) first else first + AppMenuAction(groupsLabel, Icons.Filled.Person) { groupsShortcut = shortcut }
    }
}

/** "Remove from <group>" for each of [groups] holding [shortcut], taking it out through [onSettingsChange]. */
internal fun removeFromGroupActions(
    settings: LauncherSettings,
    shortcut: Section.Shortcut,
    groups: Collection<String>,
    context: Context,
    onSettingsChange: (LauncherSettings) -> Unit,
): List<AppMenuAction> =
    settings.groupsHoldingShortcut(shortcut.key).filter { it.id in groups }.map { group ->
        AppMenuAction(context.getString(R.string.remove_from, group.name), Icons.Filled.Clear) {
            onSettingsChange(settings.setShortcutInGroup(group.id, shortcut, false))
        }
    }

/**
 * What list box [ListBox] shows: one tab per [groups] when [tabbed], [selectedTab] (clamped) selected; [matches], the
 * query's matches of the chosen groups but Private space and the dynamic ones (all of them, or the selected tab's), A
 * to Z with a blank query and best first while searching (see [filterApps]), [badged] the Hidden ones mixed in among
 * another group's; Private space's own [privateMatches], ordered the same, below when [privateVisible]. Each dynamic
 * group with apps is one of [sections], above the A to Z, unless searching or it is the box's only group or a tab (then
 * its apps are the [matches], in its show order with a blank query); [lockedKeys] are those of the
 * sections' or such a tab's apps that are in a locked private space. [privateOnly]: the box's shown content is only the
 * Private space group. [workListed]: the box lists Work (a work profile exists and a listed group is Work or holds a
 * work app), paused or not; [workPaused] is that while the profile is paused. [workOnly]: its shown content is only the
 * Work group. [query] is the search it shows, its apps' matched letters bold (see [AppCell]). [shortcuts] are the pinned
 * shortcuts of its own groups it lists among the [matches], with a blank query only.
 */
internal class ListBoxView(
    val groups: List<AppGroup>,
    val tabbed: Boolean,
    val selectedTab: Int,
    val matches: List<AppEntry>,
    val badged: Set<String>,
    val noneHidden: Boolean,
    val workPaused: Boolean,
    val privateGroup: AppGroup?,
    val privateMatches: List<AppEntry>,
    val privateVisible: Boolean,
    val sections: List<DynamicSection>,
    val lockedKeys: Set<String>,
    val privateOnly: Boolean = false,
    val workListed: Boolean = workPaused,
    val workOnly: Boolean = false,
    val query: String = "",
    val shortcuts: List<Section.Shortcut> = emptyList(),
)

/**
 * List [box] as a drawer shows it of [shown] for [query], tab [tab] selected while it shows tabs: its [shownGroups]; with
 * tabs only the selected tab's group, a Work-only box or tab its Work bar. While [idle] (its drawer's search is
 * there and blank) a box with idle groups ([LauncherSettings.idleGroups]) shows those instead, as tabs when there is
 * more than one whatever its own tabs setting, each as a tab of [shownGroups] shows. Private space is never part of the A
 * to Z: locked, its line shows but not while searching; unlocked, while searching only with a match. A dynamic group
 * isn't either: it takes the apps [history] picks of all [entries] you can launch (not paused work apps, nor a locked
 * private space's while it is hidden when locked, but its apps otherwise). While searching, [history] also orders equal
 * matches, see [ListBoxView].
 */
internal fun listBoxView(
    settings: LauncherSettings,
    box: AppBox,
    shown: List<AppEntry>,
    query: String,
    workProfile: WorkProfileState,
    privateSpace: PrivateSpaceState,
    tab: Int,
    entries: List<AppEntry>,
    history: AppHistory,
    idle: Boolean = false,
): ListBoxView {
    val (groups, tabbed) = settings.boxGroups(box, workProfile.exists, privateSpace, idle)
    val selectedTab = selectedTab(groups, tab)
    val chosenGroups = chosenGroups(groups, tabbed, tab)
    val listedGroups = chosenGroups.filter { it.id != PRIVATE_ID && !it.isDynamic }
    val launchable = entries.filterNot { (workProfile.paused && it.work) || (privateSpace.locked && settings.hidePrivateSpaceWhenLocked && it.privateSpace) }
    val dynamic = chosenGroups.filter { it.isDynamic }.map { DynamicSection(it, settings.groups.appsOf(it.id, launchable, history)) }
    val dynamicTab = if (tabbed || chosenGroups.size == 1) dynamic.singleOrNull() else null
    val sections = if (dynamicTab != null || query.isNotBlank()) emptyList() else dynamic.filter { it.apps.isNotEmpty() }
    val lockedKeys = if (privateSpace.locked) dynamic.flatMap { it.apps }.filter { it.privateSpace }.mapTo(HashSet()) { it.key } else emptySet()
    val privateGroup = chosenGroups.firstOrNull { it.id == PRIVATE_ID }
    val privateMatches = if (privateGroup == null) emptyList() else filterApps(settings.groups.appsOf(PRIVATE_ID, shown), query, history)
    val privateVisible = privateGroup != null &&
        if (privateSpace.locked) query.isBlank() else (query.isBlank() || privateMatches.isNotEmpty())
    val inGroups = listedGroups.flatMap { g -> settings.groups.appsOf(g.id, shown).map { it.key } }.toSet()
    val listed = shown.filter { it.key in inGroups }
    val badged = if (listedGroups.size > 1 && listedGroups.any { it.id == HIDDEN_ID }) {
        settings.groups.appsOf(HIDDEN_ID, shown).map { it.key }.toSet()
    } else {
        emptySet()
    }
    val onlyHidden = listedGroups.isNotEmpty() && listedGroups.all { it.id == HIDDEN_ID }
    // Quick results find shortcuts while searching; a dynamic tab shows only its apps.
    val shortcuts = if (query.isNotBlank() || dynamicTab != null) {
        emptyList()
    } else {
        listedGroups.flatMap { g -> settings.groups.itemsOf(g.id, shown).installedIn(shown) }
            .filterIsInstance<GroupItem.Shortcut>().map { it.shortcut }.distinctBy { it.key }
    }
    val workListed = workProfile.exists && listedGroups.any { g -> g.id == WORK_ID || g.appKeys.any { '@' in it } }
    return ListBoxView(
        groups = groups,
        tabbed = tabbed,
        selectedTab = selectedTab,
        matches = filterApps(dynamicTab?.apps ?: listed, query, history),
        badged = badged,
        noneHidden = onlyHidden && listed.isEmpty(),
        workPaused = workListed && workProfile.paused,
        privateGroup = privateGroup,
        privateMatches = privateMatches,
        privateVisible = privateVisible,
        sections = sections,
        lockedKeys = lockedKeys,
        privateOnly = chosenGroups.singleOrNull()?.id == PRIVATE_ID,
        workListed = workListed,
        workOnly = chosenGroups.singleOrNull()?.id == WORK_ID,
        query = query,
        shortcuts = shortcuts,
    )
}

/**
 * What search's Enter opens of [views] (list boxes in reading order) for [query]: the best [searchMatch] of all their
 * [ListBoxView.matches] and [ListBoxView.privateMatches] with [history], of equal ones the earlier box's, then the earlier
 * one in it; with a blank query the first box's first app. Null when nothing matches.
 */
internal fun searchTarget(views: Collection<ListBoxView>, query: String, history: AppHistory): Pair<ListBoxView, AppEntry>? {
    val candidates = views.asSequence().flatMap { v -> (v.matches + v.privateMatches).asSequence().map { v to it } }
    if (query.isBlank()) return candidates.firstOrNull()
    return candidates.mapNotNull { (v, app) -> searchMatch(app, query, history)?.let { v to it } }
        .minByOrNull { it.second }?.let { (v, match) -> v to match.app }
}

/** Tab [tab] of [groups] tabs, kept in range. */
private fun selectedTab(groups: List<AppGroup>, tab: Int) = tab.coerceIn(0, groups.lastIndex.coerceAtLeast(0))

/**
 * List [box]'s groups and whether it shows them as tabs: while [idle] and it has idle groups ([LauncherSettings.idleGroups]),
 * those, as tabs when there is more than one; else its [shownGroups], as tabs when it is set to.
 */
private fun LauncherSettings.boxGroups(box: AppBox, hasWorkProfile: Boolean, privateSpace: PrivateSpaceState, idle: Boolean): Pair<List<AppGroup>, Boolean> {
    val idleGroups = if (idle) idleGroups(box.id, hasWorkProfile, privateSpace) else emptyList()
    return if (idleGroups.isNotEmpty()) idleGroups to (idleGroups.size > 1) else shownGroups(box.id, hasWorkProfile, privateSpace) to box.tabbed
}

/** Of a list box's [groups], those it lists on tab [tab]: when [tabbed] only the selected tab's, else all. */
private fun chosenGroups(groups: List<AppGroup>, tabbed: Boolean, tab: Int): List<AppGroup> =
    if (tabbed) listOfNotNull(groups.getOrNull(selectedTab(groups, tab))) else groups

/**
 * Whether [box] on tab [tab], [idle] as [listBoxView] takes it, is a list box whose shown content is only group
 * [groupId], as [ListBoxView.privateOnly] and [ListBoxView.workOnly] say, without the apps [listBoxView] needs.
 */
internal fun LauncherSettings.showsOnlyGroup(
    groupId: String,
    box: AppBox,
    hasWorkProfile: Boolean,
    privateSpace: PrivateSpaceState,
    tab: Int,
    idle: Boolean = false,
): Boolean = box.kind is AppBoxKind.List &&
    boxGroups(box, hasWorkProfile, privateSpace, idle).let { (groups, tabbed) -> chosenGroups(groups, tabbed, tab) }.singleOrNull()?.id == groupId

/** Whether [box] on tab [tab], [idle], is a private app box: [showsOnlyGroup] of Private space. */
internal fun LauncherSettings.showsOnlyPrivate(box: AppBox, hasWorkProfile: Boolean, privateSpace: PrivateSpaceState, tab: Int, idle: Boolean = false): Boolean =
    showsOnlyGroup(PRIVATE_ID, box, hasWorkProfile, privateSpace, tab, idle)

/** How far a drawer's grid is inset from the safe area on each side. */
internal val GridInset = 8.dp

/** Where a drawer's grid area was last placed, read while placing it so a move doesn't recompose. */
private class AreaPosition {
    var coordinates: LayoutCoordinates? = null
}

/**
 * What the shown drawer tells its docked boxes ([DockedBoxes]) about its keyboard layouts. Set by [DrawerContent].
 * The docks don't move for the keyboard: it covers them where it reaches.
 */
internal class KeyboardRoom {
    /**
     * How far the shown drawer shows its search screen, 0 to 1, so its bottom docked boxes fade out as it comes up;
     * null on a drawer without one. Read while drawing.
     */
    var fade: (() -> Float)? by mutableStateOf(null)
}

/** How far a keyboard [imeBottom] px up is toward its full height of [fullHeight] px, from 0 (down) to 1 (all the way). */
internal fun keyboardProgress(imeBottom: Int, fullHeight: Int): Float = when {
    imeBottom <= 0 -> 0f
    fullHeight <= 0 -> 1f
    else -> (imeBottom.toFloat() / fullHeight).coerceIn(0f, 1f)
}

/**
 * The rows of apps an undocked box shows while its drawer is [progress] of the way from one layout to the next (0 to 1),
 * its cell fitting [fromRows] on the one and [toRows] on the next: those all the way down, these all the way up, and the
 * fewer of the two on the way, so neither way crams more rows into a cell than it fits.
 */
internal fun morphRows(fromRows: Int, toRows: Int, progress: Float): Int = when {
    progress <= 0f -> fromRows
    progress >= 1f -> toRows
    else -> minOf(fromRows, toRows)
}

/**
 * The px rect, in a grid whose columns start at [xs] and rows at [ys], [p] of the way from item [from]'s cells to item
 * [to]'s: its corner and its size each move in a straight line, so two cells as wide keep the width all the way.
 */
internal fun lerpCellRect(xs: IntArray, ys: IntArray, from: GridItem, to: GridItem, p: Float): IntRect = lerpCellRect(xs, ys, from, to, p, from.drawnPlace(ys), to.drawnPlace(ys))

/**
 * The px rect, in a grid whose columns start at [xs] and rows at [ys], [held] of the way from cell [normal] to
 * [searching], as [lerpCellRect] moves it, rounded once. Its top and bottom on the normal and the searching layout are
 * [normalAt] and [searchingAt], those cells' unless the keyboard moved them ([keyboardPlaces]); its columns are always
 * its cells'.
 */
internal fun lerpCellRect(
    xs: IntArray,
    ys: IntArray,
    normal: GridItem,
    searching: GridItem,
    held: Float,
    normalAt: KeyboardPlace,
    searchingAt: KeyboardPlace,
): IntRect {
    val lerp = { n: Float, s: Float -> (n + (s - n) * held).roundToInt() }
    val widthOf = { c: GridItem -> (xs[c.column + c.width] - xs[c.column]).toFloat() }
    val left = lerp(xs[normal.column].toFloat(), xs[searching.column].toFloat())
    val top = lerp(normalAt.top, searchingAt.top)
    val width = lerp(widthOf(normal), widthOf(searching))
    val height = lerp(normalAt.bottom - normalAt.top, searchingAt.bottom - searchingAt.top)
    return IntRect(left, top, left + width, top + height)
}

/** Whether [this] takes [cell]. */
private fun GridItem.covers(cell: Cell): Boolean = cell.column in column until column + width && cell.row in row until row + height

/** Where [this] cell shows with the keyboard down, in a grid whose rows start at [ys]: its rows, whole. */
internal fun GridItem.drawnPlace(ys: IntArray): KeyboardPlace = KeyboardPlace(ys[row].toFloat(), ys[row + height].toFloat(), 1f)

/** How many whole units [place] is tall, starting at unit row [row] of a grid whose rows start at [ys]. */
internal fun wholeUnits(ys: IntArray, row: Int, place: KeyboardPlace): Int {
    val height = place.bottom - place.top
    var units = 0
    while (row + units + 1 < ys.size && ys[row + units + 1] - ys[row] <= height + 0.5f) units++
    return units
}

/**
 * One layout of a drawer's grid for [solveKeyboard]: the children of [GridCells] it has, by their index there
 * ([indices]), with their cells on it ([entries]), the rules they follow ([rules]) and the least units a Shrink keeps
 * ([minUnits]).
 */
internal class LayoutSolve(val indices: List<Int>, val entries: List<GridItem>, val rules: List<KeyboardRule>, val minUnits: List<Int>)

/**
 * The layout of [cells] that [cellOn] gives each its cell on, null where it leaves one out: those cells, with their
 * [effectiveRules] and [shrinkMinUnits] (of [search]'s looks).
 */
internal fun LauncherSettings.layoutSolve(cells: List<LayoutCells>, search: SearchConfig, cellOn: (LayoutCells) -> GridItem?): LayoutSolve {
    val indices = cells.indices.filter { cellOn(cells[it]) != null }
    val entries = indices.map { cellOn(cells[it])!! }
    return LayoutSolve(indices, entries, effectiveRules(entries), entries.map { shrinkMinUnits(it, search) })
}

/** Where the keyboard is for a drawer's grid: its top [top] px down the grid, and [progress] how far up it is, 0 to 1. */
internal data class KeyboardAt(val top: Float, val progress: Float) {
    companion object {
        /** Down, or not followed: nothing makes way for it. */
        val Down = KeyboardAt(Float.POSITIVE_INFINITY, 0f)
    }
}

/**
 * Where each of [cells] shows on a layout with the keyboard [at] ([solveKeyboard]): those [solve] has where it puts
 * them, and the rest, or all without [solve], at their cell there ([cellOn]), drawn whole.
 */
private fun layoutPlaces(cells: List<LayoutCells>, cellOn: (LayoutCells) -> GridItem, solve: LayoutSolve?, ys: IntArray, at: KeyboardAt): List<KeyboardPlace> {
    val places = cells.mapTo(ArrayList(cells.size)) { cellOn(it).drawnPlace(ys) }
    if (solve != null) solveKeyboard(solve.entries, solve.rules, solve.minUnits, ys, at.top, at.progress).forEachIndexed { k, p -> places[solve.indices[k]] = p }
    return places
}

/** Where each child of [GridCells] shows, by its index, on the normal layout and on the search screen ([keyboardPlaces]). */
internal class KeyboardPlaces(val normal: List<KeyboardPlace>, val searching: List<KeyboardPlace>)

/**
 * Where each of [cells] shows with the keyboard [at], on the normal layout as [normalSolve] places it and on the search
 * screen as [searchingSolve] does, each at its cells there where that is null ([LayoutSolve], [layoutSolve]).
 */
internal fun keyboardPlaces(cells: List<LayoutCells>, normalSolve: LayoutSolve?, searchingSolve: LayoutSolve?, ys: IntArray, at: KeyboardAt): KeyboardPlaces =
    KeyboardPlaces(layoutPlaces(cells, { it.normalAt }, normalSolve, ys, at), layoutPlaces(cells, { it.searchingAt }, searchingSolve, ys, at))

/**
 * A child of [GridCells] at its cells on a drawer's two layouts, Normal and Searching, each null where that layout
 * leaves it out; at least one is set. On a layout without its own cell it sits at its cell on the other
 * ([normalAt], [searchingAt]).
 */
internal data class LayoutCells(val normal: GridItem?, val searching: GridItem?) {
    /** The cell its content is drawn for: its first. */
    val first: GridItem get() = normal ?: searching!!

    val normalAt: GridItem get() = first
    val searchingAt: GridItem get() = searching ?: normal!!

    /** How far it shows, 0 to 1, [held] of the way to Searching: 1 on a layout where it has a cell, else 0. */
    fun alpha(held: Float): Float {
        val shown = { c: GridItem? -> if (c == null) 0f else 1f }
        return shown(normal) + (shown(searching) - shown(normal)) * held
    }
}

/**
 * The items a drawer shows in a grid [columns] by [rows], from [items] and their entries on its Searching layout by
 * index ([searching]: [DrawerConfig.keyboardPairs]): in reading order, without the apps, and the shortcuts of apps,
 * missing from [installed], each at the cell [resolveGrid] gives it, with its entry there at the cell that layout,
 * resolved the same way, gives it, or null where that layout leaves it out or it fits nowhere there.
 */
internal fun placedItems(items: List<GridItem>, searching: List<GridItem?>, installed: Map<String, AppEntry>, columns: Int, rows: Int): List<LayoutCells> {
    val packages = installed.packages()
    val shown = items.indices.filter { items[it].section.isInstalled(installed, packages) }.sortedWith(compareBy({ items[it].row }, { items[it].column }))
    val normal = resolveGrid(shown.map { items[it] }, columns, rows).placed
    // Each shown item's cell on a layout with [entries], by its index in [items].
    val cellsOn = { entries: List<GridItem?> ->
        val keyed = shown.filter { entries[it] != null }.sortedWith(compareBy({ entries[it]!!.row }, { entries[it]!!.column }))
        val placed = resolveGrid(keyed.map { entries[it]!! }, columns, rows).placed
        keyed.indices.associate { keyed[it] to placed[it] }
    }
    val searchingOf = cellsOn(searching)
    return shown.indices.mapNotNull { k -> normal[k]?.let { LayoutCells(it, searchingOf[shown[k]]) } }
}

/**
 * Where a layout's [own] entries, which match no item ([DrawerConfig.searchOnlyItems]),
 * show in a grid [columns] by [rows] beside [taken], the cells the layout gives the drawer's items: each at its own cell
 * where it fits, else at the first free place, and left out where none is left ([resolveGrid]).
 */
internal fun placedOwn(taken: List<GridItem>, own: List<GridItem>, columns: Int, rows: Int): List<GridItem> =
    resolveGrid(taken + own, columns, rows).placed.drop(taken.size).filterNotNull()

/**
 * The children [GridCells] draws for a drawer: its [items] ([placedItems]), then the entries of its own on its
 * Searching layout ([searchingOwn]; [placedOwn]). Without a Searching layout ([hasSearching]) the drawer keeps its
 * normal one, so there each child takes its normal cell.
 */
internal fun layoutCells(items: List<LayoutCells>, searchingOwn: List<GridItem>, hasSearching: Boolean): List<LayoutCells> =
    (items + searchingOwn.map { LayoutCells(null, it) }).map { c -> LayoutCells(c.normal, if (hasSearching) c.searching else c.normal) }

/** A search screen item's [content], shown once something is [typed] and fading in over 150 ms; nothing till then. */
@Composable
private fun SearchOnlyContent(typed: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(typed, Modifier.fillMaxSize(), enter = fadeIn(tween(150)), exit = ExitTransition.None) { content() }
}

/**
 * Takes every touch on this, so nothing inside gets one, while [off], which it reads at each touch event; else lets
 * them through. A new [off] restarts it, so pass the same lambda across recompositions.
 */
internal fun Modifier.touchesOffWhile(off: () -> Boolean): Modifier = pointerInput(off) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (off()) event.changes.forEach { it.consume() }
        }
    }
}

/** The edges of [count] equal parts of [size] px, from 0 to [size]: the pixels left over go one each to the first parts, as LazyVerticalGrid splits its columns. */
internal fun gridEdges(size: Int, count: Int): IntArray = IntArray(count + 1) { c -> c * (size / count) + minOf(c, size % count) }

/** The edges of [count] equal rows of [size] px, from 0 to [size], each rounded to the nearest pixel. */
internal fun rowEdges(size: Int, count: Int): IntArray = IntArray(count + 1) { r -> ((2L * r * size + count) / (2L * count)).toInt() }

/** Tells the owner there is no room left in the drawer called [drawerName]. */
internal fun showNoRoom(context: Context, drawerName: String) {
    Toast.makeText(context, context.getString(R.string.no_room_on, drawerName), Toast.LENGTH_SHORT).show()
}

/** This device's screen in dp, which settings resolve Auto columns and rows for. */
@Composable
internal fun currentScreenDp(): ScreenDp = LocalConfiguration.current.let { ScreenDp(it.screenWidthDp, it.screenHeightDp) }

/** The package and profile of each of [this], which pinned shortcuts are shown for. */
internal fun Map<String, AppEntry>.packages(): Set<Pair<String, Long?>> = values.mapTo(HashSet()) { it.packageName to it.profile }

/**
 * Whether a drawer shows [this]: an app while it is in [installed], a shortcut while some app of its package and
 * profile is in [packages] (see [packages]), and every other item always.
 */
internal fun Section.isInstalled(installed: Map<String, AppEntry>, packages: Set<Pair<String, Long?>>): Boolean = when (this) {
    is Section.App -> key in installed
    is Section.Shortcut -> (packageName to profile) in packages
    else -> true
}

/**
 * [cells] drawn in a grid whose columns start at [xs] and rows at [ys] (each with the far edge last), each child
 * sized to its cells and told its index and its cells' height in dp; with a [marker] cell, [markerContent] fills it over them.
 * Each child sits [held] of the way from its Normal place to its Searching place ([lerpCellRect]; 0 to 1, read while
 * measuring and drawing), a layout that leaves it out taking its cell on the other ([LayoutCells]); its Normal and Searching places are its cells there as the keyboard
 * ([keyboardAt], read likewise) leaves them by [normalSolve] and [searchingSolve] ([keyboardPlaces]), its columns
 * always its cells'. A widget keeps its size and only moves. It
 * shows as far as it is toward the layouts that have it ([LayoutCells.alpha]) and as its places there do
 * ([KeyboardPlace.alpha]), and takes touches only while it shows whole. One with a Normal cell goes under the rest
 * while it doesn't; one without isn't there at all while it doesn't show, so it takes no touch from the items under it then.
 */
@Composable
private fun GridCells(
    cells: List<LayoutCells>,
    xs: IntArray,
    ys: IntArray,
    modifier: Modifier,
    normalSolve: LayoutSolve?,
    searchingSolve: LayoutSolve?,
    keyboardAt: () -> KeyboardAt,
    held: () -> Float = { 0f },
    marker: Cell? = null,
    markerContent: @Composable () -> Unit = {},
    content: @Composable (Int, LayoutCells, Int) -> Unit,
) {
    val density = LocalDensity.current
    val currentHeld by rememberUpdatedState(held)
    // Only the keyboard's place goes through state; the cells and how they make way for it come with the cells, so a
    // measure never pairs one with the other's older ones.
    val currentKeyboardAt by rememberUpdatedState(keyboardAt)
    val heightDp = { cell: GridItem -> with(density) { (ys[cell.row + cell.height] - ys[cell.row]).toDp().value.roundToInt() } }
    val placesFor = { at: KeyboardAt -> keyboardPlaces(cells, normalSolve, searchingSolve, ys, at) }
    // How far child [i] of [cells] shows, for [held] and [at] its places.
    val alphaOf = { i: Int, h: Float, at: KeyboardPlaces -> cells[i].alpha(h) * at.normal[i].alpha.let { it + (at.searching[i].alpha - it) * h } }
    Layout(
        content = {
            // Keyed by item, the nth of equal ones, so a child keeps its state (a widget its view) when others move.
            val seen = mutableMapOf<Section, Int>()
            cells.forEachIndexed { i, cell ->
                val section = cell.first.section
                key(section, seen.merge(section, 1, Int::plus)) {
                    val alpha = remember(cells, i, normalSolve, searchingSolve, ys) { { alphaOf(i, currentHeld(), placesFor(currentKeyboardAt())) } }
                    val notWhole = remember(alpha) { { alpha() < 1f } }
                    Box(Modifier.graphicsLayer { this.alpha = alpha() }.touchesOffWhile(notWhole)) {
                        content(i, cell, heightDp(cell.first))
                    }
                }
            }
            if (marker != null) Box { markerContent() }
        },
        modifier = modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val h = currentHeld()
        val at = placesFor(currentKeyboardAt())
        val rects = cells.mapIndexed { i, it -> lerpCellRect(xs, ys, it.normalAt, it.searchingAt, h, at.normal[i], at.searching[i]) }
        val placeables = cells.mapIndexed { i, cell ->
            // A widget's view is never remeasured on the way: it keeps its own cells' size.
            val size = if (cell.first.section is Section.Widget) lerpCellRect(xs, ys, cell.first, cell.first, 0f) else rects[i]
            measurables[i].measure(Constraints.fixed(size.width, size.height))
        }
        val mark = marker?.let { m -> measurables.getOrNull(cells.size)?.measure(Constraints.fixed(xs[m.column + 1] - xs[m.column], ys[m.row + 1] - ys[m.row])) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { i, placeable ->
                val cell = cells[i]
                val alpha = alphaOf(i, h, at)
                if (cell.normal != null) {
                    // Those fading go under the rest, which may move over them.
                    placeable.place(rects[i].left, rects[i].top, zIndex = if (alpha < 1f) -1f else 0f)
                } else if (alpha > 0f) {
                    placeable.place(rects[i].left, rects[i].top, zIndex = 0f)
                }
            }
            if (marker != null) mark?.place(xs[marker.column], ys[marker.row], zIndex = 1f)
        }
    }
}

/** The drawer's background and content colour for [background]. */
internal fun drawerColors(background: DrawerBackground, scheme: ColorScheme): Pair<Color, Color> = when (background) {
    DrawerBackground.Theme -> scheme.background to scheme.onBackground
    DrawerBackground.Wallpaper -> Color.Transparent to Color.White
    DrawerBackground.DimmedWallpaper -> Color.Black.copy(alpha = 0.5f) to Color.White
    // Above this luminance black text contrasts better than white.
    is DrawerBackground.Solid -> Color(background.argb).let { it to if (it.luminance() > 0.179f) Color.Black else Color.White }
}

/**
 * Whether the status and navigation bars over a drawer with [background] use their dark style (light icons): over the
 * plain wallpaper by its brightness ([wallpaperLight]: whether it is light), else by the drawer's content colour.
 */
internal fun barsDarkFor(background: DrawerBackground, scheme: ColorScheme, wallpaperLight: Boolean): Boolean =
    if (background == DrawerBackground.Wallpaper) !wallpaperLight
    else drawerColors(background, scheme).second.luminance() > 0.5f

/**
 * Moves drawers with the drag of a swipe that leads to one, for [DrawerSwipes]. A pull is how far the drag went along
 * its axis, in px: negative up or left.
 */
internal interface SwipeDrags {
    /** Whether a swipe toward [gesture] drags its drawer into view, rather than acting on release. */
    fun follows(gesture: Gesture): Boolean

    /** A drag along the [vertical] axis or not begins: stops a move that is settling along it, returning the pull it was at, else 0. */
    fun start(vertical: Boolean): Float

    /** The drag is at [pull]. */
    fun drag(vertical: Boolean, pull: Float)

    /** Let go, moving at [velocity] px/s along the axis; a [fling] that doesn't count leaves it to the distance. */
    fun release(vertical: Boolean, velocity: Float, fling: Boolean)

    /** The drag stopped short (a second finger took the touch): settles back as a let-go short of a third does. */
    fun cancel()
}

/** The swipe a pull of [pull] px along the [vertical] axis or not makes: up or left when negative. */
internal fun swipeOf(vertical: Boolean, pull: Float): Gesture = when {
    vertical -> if (pull < 0f) Gesture.SwipeUp else Gesture.SwipeDown
    else -> if (pull < 0f) Gesture.SwipeLeft else Gesture.SwipeRight
}

/** [DrawerSwipes] for [gestures], calling the latest [onSwipe] and [drags]; [drawerSwipes] puts them on a drawer's content. */
@Composable
internal fun rememberDrawerSwipes(gestures: Set<Gesture>, onSwipe: (Gesture) -> Unit, drags: SwipeDrags? = null): DrawerSwipes {
    val density = LocalDensity.current
    val currentOnSwipe by rememberUpdatedState(onSwipe)
    val currentDrags by rememberUpdatedState(drags)
    return remember(density, gestures) {
        with(density) { DrawerSwipes(gestures, SwipeDistance.toPx(), SwipeVelocity.toPx(), { currentDrags }) { currentOnSwipe(it) } }
    }
}

/** How soon after a swipe's release the next one has to start moving to make a swipe twice, in ms. */
internal const val SwipeTwiceWindow = 500L

/** The swipe twice in one-finger [swipe]'s direction. */
private fun twiceOf(swipe: Gesture): Gesture = Gesture.entries.first { it.isSwipeTwice && it.slide == swipe }

/**
 * Takes the drags on this content that it doesn't take itself (empty cells, the search field, sideways), and what
 * scrolling content inside it leaves over through nested scroll, as [swipes]; where they have a two-finger gesture, a
 * second finger [DrawerSwipes.cancel]s the touch's swipe.
 */
internal fun Modifier.drawerSwipes(swipes: DrawerSwipes): Modifier = this
    .then(if (swipes.multiTouch) Modifier.pointerInput(swipes) { cancelOnSecondFinger(swipes) } else Modifier)
    .draggable(swipes.verticalDrag, Orientation.Vertical, enabled = swipes.vertical, onDragStopped = { swipes.release(Velocity(0f, it)) })
    .draggable(swipes.horizontalDrag, Orientation.Horizontal, enabled = swipes.horizontal, onDragStopped = { swipes.release(Velocity(it, 0f)) })
    .nestedScroll(swipes)

/** Tells [swipes] when a touch on this content [begins][DrawerSwipes.begin] and when a second finger goes down during it; takes nothing. */
private suspend fun PointerInputScope.cancelOnSecondFinger(swipes: DrawerSwipes) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    swipes.begin()
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.changes.count { it.pressed } > 1) {
            swipes.cancel()
            return@awaitEachGesture
        }
    } while (event.changes.any { it.pressed })
}

/**
 * Sums the drag nobody else used along the axis it first moved along, and on release calls [onSwipe] with the swipe
 * it made if that is one of [gestures]: past [distance], or a fling that way faster than [velocity] of a gesture that
 * did not scroll the content. A swipe that [drags] follows goes to it instead, from its first move to the release.
 * Scrolling content hands over only what it couldn't scroll, so a swipe there counts once the content can't scroll
 * that way; while [drags] follows the pull, a drag back toward the start takes it back before the content scrolls.
 * A swipe that counts in a direction whose single swipe isn't one of [gestures] but whose swipe twice is waits for
 * the next: one the same way that starts moving within [SwipeTwiceWindow] of its release, by [now], makes the swipe
 * twice; any other release forgets it. A touch [cancel]led (a second finger went down) makes no swipe.
 */
internal class DrawerSwipes(
    private val gestures: Set<Gesture>,
    private val distance: Float,
    private val velocity: Float,
    private val drags: () -> SwipeDrags?,
    private val now: () -> Long = { SystemClock.uptimeMillis() },
    private val onSwipe: (Gesture) -> Unit,
) : NestedScrollConnection {
    val vertical = wants(Gesture.SwipeUp) || wants(Gesture.SwipeDown)
    val horizontal = wants(Gesture.SwipeLeft) || wants(Gesture.SwipeRight)
    val verticalDrag = DraggableState { drag(Offset(0f, it)) }
    val horizontalDrag = DraggableState { drag(Offset(it, 0f)) }

    /** Whether [gestures] has a two-finger swipe or pinch: then a second finger [cancel]s the touch's swipe. */
    val multiTouch = gestures.any { it.isMultiTouch }

    // The axis of this gesture's drag, vertical or not, once it moved.
    private var axis: Boolean? = null
    private var pulled = 0f
    private var scrolledContent = false
    private var startedAt = 0L

    // The last release, when it counted as the first of a swipe twice: its swipe and when.
    private var first: Gesture? = null
    private var firstAt = 0L

    // Whether the touch under way was cancelled: nothing it drags or scrolls counts.
    private var cancelled = false

    /** Whether one-finger [swipe] or its swipe twice is one of [gestures]. */
    private fun wants(swipe: Gesture) = swipe in gestures || twiceOf(swipe) in gestures

    /** The axis of the drag, starting it with [delta] if it hasn't moved yet; null while neither has. */
    private fun axisOf(delta: Offset): Boolean? = axis ?: if (delta == Offset.Zero) null else (abs(delta.y) >= abs(delta.x)).also {
        axis = it
        startedAt = now()
        pulled = drags()?.start(it) ?: 0f
    }

    private fun Offset.along(vertical: Boolean) = if (vertical) y else x

    private fun along(vertical: Boolean, value: Float) = if (vertical) Offset(0f, value) else Offset(value, 0f)

    /** Whether [drags] moves drawers with the pull so far. */
    private fun following(vertical: Boolean) = pulled != 0f && drags()?.follows(swipeOf(vertical, pulled)) == true

    /** A touch begins, which can swipe again. */
    fun begin() {
        cancelled = false
    }

    /**
     * A second finger went down: no swipe comes of this touch. The drag under way neither swipes nor counts as the first
     * of a swipe twice, the one before it is forgotten, and a drawer [drags] moves settles back; until the next touch
     * [begin]s, its drags and scrolls (some may still be on their way) do nothing, so its release doesn't either.
     */
    fun cancel() {
        if (axis != null) drags()?.cancel()
        cancelled = true
        first = null
        axis = null
        pulled = 0f
        scrolledContent = false
    }

    fun drag(delta: Offset) {
        if (cancelled) return
        val vertical = axisOf(delta) ?: return
        pulled += delta.along(vertical)
        drags()?.drag(vertical, pulled)
    }

    fun release(v: Velocity) {
        val vertical = axis
        val previous = first
        first = null
        if (vertical != null) {
            val speed = if (vertical) v.y else v.x
            val gesture = swipeOf(vertical, pulled)
            val along = abs(pulled)
            val fling = !scrolledContent
            if (!following(vertical) && (along > distance || (fling && along > 0f && speed * sign(pulled) > velocity))) {
                when {
                    gesture in gestures -> onSwipe(gesture)
                    twiceOf(gesture) !in gestures -> Unit
                    previous == gesture && startedAt - firstAt <= SwipeTwiceWindow -> onSwipe(twiceOf(gesture))
                    else -> {
                        first = gesture
                        firstAt = now()
                    }
                }
            }
            drags()?.release(vertical, speed, fling)
        }
        axis = null
        pulled = 0f
        scrolledContent = false
    }

    /** [delta] if it moves toward one of [gestures], or its swipe twice, else 0. */
    private fun toward(delta: Float, negative: Gesture, positive: Gesture) =
        if ((delta < 0f && wants(negative)) || (delta > 0f && wants(positive))) delta else 0f

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || cancelled) return Offset.Zero
        val vertical = axisOf(available) ?: return Offset.Zero
        val delta = available.along(vertical)
        // Back toward the start, no further, while the drawers follow the pull.
        if (!following(vertical) || delta == 0f || sign(delta) == sign(pulled)) return Offset.Zero
        val back = if (abs(delta) > abs(pulled)) -pulled else delta
        pulled += back
        drags()?.drag(vertical, pulled)
        return along(vertical, back)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || cancelled) return Offset.Zero
        // Content that can't scroll reports -0, which isn't Offset.Zero.
        if (consumed.x != 0f || consumed.y != 0f) scrolledContent = true
        val vertical = axisOf(available) ?: return Offset.Zero
        val left = if (vertical) {
            toward(available.y, Gesture.SwipeUp, Gesture.SwipeDown)
        } else {
            toward(available.x, Gesture.SwipeLeft, Gesture.SwipeRight)
        }
        if (left == 0f) return Offset.Zero
        pulled += left
        drags()?.drag(vertical, pulled)
        return along(vertical, left)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        // The content doesn't fling while the drawers settle.
        val settles = axis?.let { following(it) } == true
        release(available)
        return if (settles) available else Velocity.Zero
    }
}

/** Keeps each box's selected tab across an activity recreation, as `id:index` strings. */
private val BoxTabsSaver = Saver<Map<String, Int>, List<String>>(
    save = { tabs -> tabs.map { (id, i) -> "$id:$i" } },
    restore = { saved -> saved.associate { it.substringBeforeLast(':') to it.substringAfterLast(':').toInt() } },
)
