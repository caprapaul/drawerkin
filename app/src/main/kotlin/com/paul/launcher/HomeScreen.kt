package com.paul.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Constraints
import kotlin.math.sign
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the launcher knows of when apps were opened: its own launches, with the system's usage history merged in while
 * usage access is granted. Forgets the launches of apps no longer in [loaded]; those of work and private apps stay
 * while their profile is paused or locked, as they may be missing from the list only for that.
 */
private fun readHistory(context: Context, launches: LaunchHistory, loaded: ProfileApps?): AppHistory {
    val now = System.currentTimeMillis()
    if (loaded != null) {
        val installed = loaded.apps.mapTo(HashSet()) { it.key }
        if (loaded.work.paused || loaded.privateSpace.locked) {
            installed += launches.read(now).lastUsed.keys.filter { parseAppKey(it).profile != null }
        }
        launches.prune(installed)
    }
    val own = launches.read(now)
    return if (usageAccessGranted(context)) own.merge(systemHistory(context, loaded?.apps.orEmpty(), now)) else own
}

/** A request to edit the layout of drawer [drawerId]; each has its own [serial], so asking again for the same drawer counts. */
internal data class EditRequest(val serial: Int, val drawerId: String)

/** The apps' history of being opened, for the dynamic groups; empty until read. */
internal val LocalAppHistory = staticCompositionLocalOf { AppHistory.EMPTY }

/** Every app's shortcuts, for the drawer search to match; empty until read. */
internal val LocalShortcutIndex = compositionLocalOf { emptyList<IndexedShortcut>() }

/** The Settings screens this phone can open, for the drawer search to match; empty until read. */
internal val LocalSettingsScreens = compositionLocalOf { emptyList<AvailableSettingsScreen>() }

internal const val AppIconTag = "appIcon"

/** Set on an [AppIconTag] node that draws a bitmap, absent on the empty placeholder. */
internal val IconDrawnKey = SemanticsPropertyKey<Boolean>("iconDrawn")

internal const val HomeTag = "home"

internal const val WorkPausedTag = "workPaused"
internal const val WorkOnTag = "workOn"
internal const val WorkBarTag = "workBar"

/** How far a drag must travel, or how fast it must fling, to move to another drawer. */
internal val SwipeDistance = 48.dp
internal val SwipeVelocity = 500.dp // per second

/** The drawer that drawer [drawerId]'s search pill opens: its [DrawerConfig.searchTap] while that drawer exists, else null. */
internal fun LauncherSettings.searchTapOf(drawerId: String): String? =
    drawers.firstOrNull { it.id == drawerId }?.searchTap?.takeIf { t -> t != drawerId && drawers.any { it.id == t } }

/**
 * The launcher's drawers with the installed apps. [wallpaperLight] is whether the wallpaper is light; the bars' style
 * over the shown drawer ([barsDarkFor]) goes to [onBarsDarkChange] each time it changes.
 */
@Composable
internal fun HomeScreen(
    homePresses: Int = 0,
    editRequest: EditRequest? = null,
    wallpaperLight: Boolean = false,
    onBarsDarkChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val loadedApps = rememberLoadedApps()
    val loaded = loadedApps.profiles
    val entries = loaded?.apps ?: emptyList()
    // Bumped by each launch and each return to the launcher, which read the history again.
    var historyReads by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { historyReads++ }
    val launchHistory = remember(context) { LaunchHistory.from(context) }
    val history by produceState(AppHistory.EMPTY, loaded, historyReads) {
        value = withContext(Dispatchers.IO) { readHistory(context, launchHistory, loaded) }
    }
    val settingsStore = remember(context) { SettingsStore.from(context) }
    val workUnlockGate = remember { WorkUnlockGate() }
    var settings by rememberSavedSettings(settingsStore)

    // Home stays home: swallow back. The launcher's own handler, registered later, wins while a drawer is shown.
    BackHandler {}

    val appSystem = remember(context) { LauncherAppSystem(context) }
    val container = MaterialTheme.colorScheme.primaryContainer.toArgb()
    val glyph = MaterialTheme.colorScheme.onPrimaryContainer.toArgb()
    val legacy = MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
    // Every shown app's icon at each drawer's icon size, rendered once the list is there so a scroll finds them drawn.
    val shown = remember(loaded) { loaded?.let { it.apps.shownWith(it.work, it.privateSpace) } }
    val density = LocalDensity.current
    val iconSizesPx = settings.drawers.mapTo(HashSet()) { with(density) { it.grid.iconSize.dp.dp.roundToPx() } }
    LaunchedEffect(shown, settings.themedIcons, container, glyph, legacy, iconSizesPx) {
        shown?.let { prefetchAppIcons(context, it, iconSizesPx, settings.themedIcons, container, glyph, legacy) }
    }
    val shortcutSystem = remember(context, container, glyph, legacy) { LauncherShortcutSystem(context, container, glyph, legacy) }
    // A language change relabels the screens, an install or update of the Settings app may change which ones open.
    val locales = LocalConfiguration.current.locales
    val settingsScreens by produceState(emptyList<AvailableSettingsScreen>(), context, locales, loaded) {
        value = withContext(Dispatchers.IO) { settingsScreensSource(context) }
    }
    CompositionLocalProvider(
        LocalAppSystem provides appSystem,
        LocalShortcutSystem provides shortcutSystem,
        LocalShortcutVersion provides loadedApps.shortcutChanges,
        LocalAppHistory provides history,
        LocalShortcutIndex provides loadedApps.shortcuts,
        LocalSettingsScreens provides settingsScreens,
    ) {
        LauncherContent(
            entries,
            loaded = loaded != null,
            onLaunch = { app ->
                launchHistory.record(app.key, System.currentTimeMillis())
                historyReads++
                // The app or its profile may have been removed since the list was loaded.
                userOf(context, app.profile)?.let { user ->
                    try {
                        context.launcherApps().startMainActivity(ComponentName(app.packageName, app.className), user, null, null)
                    } catch (_: RuntimeException) {
                    }
                }
            },
            homePresses = homePresses,
            editRequest = editRequest,
            settings = settings,
            onSettingsChange = {
                settings = it
                settingsStore.save(it)
            },
            onOpenSettings = { page ->
                val intent = Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (page != null) intent.putExtra(EXTRA_SETTINGS_PAGE, page)
                context.startActivity(intent)
            },
            onReturnToSettings = {
                context.startActivity(Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            workProfile = loaded?.work ?: WorkProfileState(false, false),
            onTurnOnWork = { requestTurnOnWork(context, workUnlockGate, settings.askBiometricsForWork) },
            onPauseWork = { pauseWork(context) },
            privateSpace = loaded?.privateSpace ?: PrivateSpaceState(false, false),
            onPrivateSpaceLocked = { setPrivateSpaceLocked(context, it) },
            onPrivateSpaceSettings = loadedApps.privateSettings,
            privateStore = loadedApps.privateStore,
            privateInstallApp = loadedApps.privateInstallApp,
            privateUserId = loadedApps.privateUserId,
            onShade = { quickSettings ->
                if (!openShade(context, quickSettings)) Toast.makeText(context, R.string.shade_failed, Toast.LENGTH_SHORT).show()
            },
            wallpaperLight = wallpaperLight,
            onBarsDarkChange = onBarsDarkChange,
        )
    }
}

/**
 * One drawer of [settings] at a time, Home (the [HOME_ID] drawer, drawn by [DrawerContent]) at start. A swipe on
 * the shown drawer leads to its target by that drawer's gestures (see [drawerSwipes]), or runs its action there
 * ([onShade] opens the notification shade, or the quick settings when true). A swipe toward a drawer drags it in with
 * the finger, the shown one going out the other way, and on release moves there past a third of the way or on a fling
 * toward it, else springs back; a new drag takes over one still settling. A two-finger swipe or pinch on the shown
 * drawer or its docks does the same when a finger lifts, where that drawer has one (see [DrawerMenu]); once a second
 * finger is down, nothing in the drawer takes the touch, and a drawer the first one dragged in springs back. Back, a change of
 * [homePresses], a launch from a drawer or removing the shown drawer lead to Home. Owns the search query, which
 * every move clears along with focus and keyboard, as do a launch from Home and a change of [homePresses], and the
 * selected tab of a drawer's Tabs item, which every move sets back to the first. A long
 * press on an empty spot of any drawer opens its [DrawerMenu] (Launcher settings calls [onOpenSettings] with null, Drawer settings with the drawer's page; it starts the
 * Settings app, the launcher draws no settings page), on a widget the widget's menu: Remove takes it off
 * the drawer through [onSettingsChange], Resize edits the drawer with it selected; on an app box's empty spot (placed
 * or docked) the box's menu: Edit layout edits the shown drawer with the box selected, App box settings calls
 * [onOpenSettings] with the box's page. A double-tap on an empty spot runs
 * the drawer's double-tap action, if it has one. A drawer's menu
 * puts that drawer in edit mode: no swipes until Done, Back or a change of
 * [homePresses] saves the edit through [onSettingsChange] and leaves it. An edit item menu's settings entry saves the
 * edit likewise but stays in it, and calls [onOpenSettings] with the item's page; [settings] that then change from
 * outside the edit restart it from them. A new [editRequest] shows its drawer in edit
 * mode likewise, saving an edit under way first; one for an unknown drawer is ignored. Done or Back (not a change of
 * [homePresses]) in an edit a request started calls [onReturnToSettings] after saving it and leaving edit mode; an edit
 * started in the launcher doesn't, and starting one clears the request's mark. Widgets the add flow finishes go in by
 * [PlaceAddedWidgets]. While [workProfile] is paused no drawer gets the work apps, so pinned ones aren't drawn but
 * stay pinned, and All apps ends with a line whose Turn on calls [onTurnOnWork]. While [privateSpace] is locked no
 * drawer gets the private apps, and Settings never does; [onPrivateSpaceLocked] locks or unlocks it, and is asked to
 * unlock it when a swipe or Back moves to a drawer showing a private app box the drawer left didn't show
 * ([asksToUnlockOnMove]), never on another move nor when the launcher comes back to the front; such a move to a work
 * app box while [workProfile] is paused calls [onTurnOnWork] likewise, unless it asks to unlock ([asksToTurnOnWorkOnMove]). Owns the
 * [AppDrag] of an app icon dragged out of a drawer (see [AppDragHost]), which drops on the shown drawer, not while a
 * move slides or a swipe drags, and goes on while that changes; no drawer or widget menu opens meanwhile. Holding the icon at an edge
 * shows the drawer that edge's swipe leads to ([edgeTarget], see [DragEdgeStrips]), sliding in from that edge. An
 * empty Home shows its grid instead of its hint while an app is dragged, so it can be dropped on. The boxes docked on
 * the drawers a move is between show over them ([DockedBoxes]), still while the drawers slide, but for those only on the
 * drawer a slide leaves, which the drawer sliding in covers ([DockLayer.Under]); none show while edit mode's widget
 * picker does; in edit mode their apps are inert, and the edited drawer's can be selected and their height dragged.
 * A tap on the search pill of a drawer whose search opens another ([searchTapOf]) moves there as the shown drawer's
 * swipe to it would, or fades the shown drawer out and that one in where no swipe leads there, and then focuses its
 * search field with the keyboard up, unless it has none or its own pill opens another drawer. Back and Home from a
 * drawer a fade reached fade back to Home. Whether the bars over the shown drawer use their dark style ([barsDarkFor],
 * by [wallpaperLight] over the plain wallpaper) goes to [onBarsDarkChange] when it changes: on a move, not during a drag.
 */
@Composable
internal fun LauncherContent(
    entries: List<AppEntry>,
    onLaunch: (AppEntry) -> Unit,
    homePresses: Int,
    modifier: Modifier = Modifier,
    editRequest: EditRequest? = null,
    settings: LauncherSettings = LauncherSettings(),
    onSettingsChange: (LauncherSettings) -> Unit = {},
    onOpenSettings: (String?) -> Unit = {},
    onReturnToSettings: () -> Unit = {},
    loaded: Boolean = true,
    workProfile: WorkProfileState = WorkProfileState(false, false),
    onTurnOnWork: () -> Unit = {},
    onPauseWork: () -> Unit = {},
    privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
    onPrivateSpaceLocked: (Boolean) -> Unit = {},
    onPrivateSpaceSettings: (() -> Unit)? = null,
    privateStore: PrivateStore? = null,
    privateInstallApp: ((String) -> Unit)? = null,
    privateUserId: Int? = null,
    onShade: (quickSettings: Boolean) -> Unit = {},
    wallpaperLight: Boolean = false,
    onBarsDarkChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    var copyFor by remember { mutableStateOf<AppEntry?>(null) }
    val installInPrivate = installInPrivateAction(privateSpace, privateInstallApp) { copyFor = it }
    copyFor?.let { app ->
        PrivateStoreGuideSheet(
            onPrivateSpaceSettings,
            onDismiss = { copyFor = null },
            copy = PrivateCopy(app.label, privateCopyCommand(privateUserId, app.packageName)),
        )
    }
    val apps = remember(entries, workProfile, privateSpace) { entries.shownWith(workProfile, privateSpace) }
    var shownId by rememberSaveable { mutableStateOf(HOME_ID) }
    // The swipe that led to the shown drawer: Back and Home slide it out the way it came, or fade it out when a fade
    // led there.
    var arrivedWith by rememberSaveable { mutableStateOf(Gesture.SwipeUp) }
    var arrivedByFade by rememberSaveable { mutableStateOf(false) }
    // While a move runs: the drawer sliding out, the swipe both slide by, and how far along it is (0 to 1).
    var leavingId by remember { mutableStateOf<String?>(null) }
    var slide by remember { mutableStateOf(Gesture.SwipeUp) }
    var progress by remember { mutableStateOf(Animatable(1f)) }
    // Whether the move fades instead: the drawer leaving fades out and the shown one in, both in place.
    var fading by remember { mutableStateOf(false) }
    // While a swipe drags a drawer in, and until it settles back, never with leavingId: that drawer, coming in by
    // slide, and how far while a finger holds it (else as far as progress).
    var pullTarget by remember { mutableStateOf<String?>(null) }
    var held by remember { mutableStateOf<Float?>(null) }
    // The animation of the current move, which a newer one stops.
    val moving = remember { arrayOfNulls<Job>(1) }
    // The drawers' size, which a pull is a fraction of.
    var size by remember { mutableStateOf(IntSize.Zero) }
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    // The selected tab, an index into the shown drawer's groups.
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var edit by rememberSaveable(stateSaver = DrawerEdit.Saver) { mutableStateOf<DrawerEdit?>(null) }
    // The drawer whose search field is to take focus, with the keyboard, once placed; it clears this then.
    var focusSearchOf by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val clearSearch = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        query = ""
        focusSearchOf = null
    }
    // Makes [move] the move, running it to [to] from [velocity] (of the way per second), then [done]. It stops at
    // either end rather than overshoot when a fast fling starts it.
    val settle = { move: Animatable<Float, AnimationVector1D>, to: Float, velocity: Float, done: () -> Unit ->
        moving[0]?.cancel()
        move.updateBounds(0f, 1f)
        progress = move
        moving[0] = scope.launch {
            move.animateTo(to, spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.001f), velocity)
            done()
        }
    }
    // Shows drawer [id] after a swipe [gesture] reached it from the shown one, or a fade when null: clears the search
    // and the tab.
    val arrive = { id: String, gesture: Gesture? ->
        clearSearch()
        tab = 0
        leavingId = shownId
        shownId = id
        pullTarget = null
        held = null
        fading = gesture == null
        arrivedByFade = gesture == null
        if (gesture != null) {
            slide = gesture
            arrivedWith = gesture
        }
    }
    // Shows drawer [id], sliding it in by [gesture] and the shown one out the other way, or fading when null.
    val show = { id: String, gesture: Gesture? ->
        clearSearch()
        tab = 0
        if (id != shownId) {
            arrive(id, gesture)
            settle(Animatable(0f), 1f, 0f) {
                leavingId = null
                fading = false
            }
        }
    }
    val goHome = { show(HOME_ID, if (arrivedByFade) null else arrivedWith.opposite) }
    val currentSettings by rememberUpdatedState(settings)
    val currentOnSettingsChange by rememberUpdatedState(onSettingsChange)
    // Each docked tabbed box's selected tab.
    var dockTabs by remember { mutableStateOf(emptyMap<String, Int>()) }
    // A swipe or Back from drawer [from] to [to] asks to unlock the private space when [to] shows a private app box
    // [from] didn't ([asksToUnlockOnMove]), else to turn on work apps when it shows a work app box [from] didn't
    // ([asksToTurnOnWorkOnMove]). Other moves (a Home press, a launch, …) don't ask, nor edit mode, which has no
    // swipes and its own Back.
    val askOnMove = { from: String, to: String ->
        if (currentSettings.asksToUnlockOnMove(from, to, workProfile.exists, privateSpace, dockTabs)) onPrivateSpaceLocked(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && currentSettings.asksToTurnOnWorkOnMove(from, to, workProfile, privateSpace, dockTabs)) {
            onTurnOnWork()
        }
    }
    // Whether the open edit was started by an [editRequest] (from Settings), so that Done or Back returns there.
    var editFromRequest by rememberSaveable { mutableStateOf(false) }
    // Edits drawer [id] with [selected] (a widget or app box) selected.
    val startEdit = { id: String, selected: Section? ->
        clearSearch()
        editFromRequest = false
        edit = DrawerEdit(id, currentSettings).also { it.selected = selected }
    }
    val currentOnOpenSettings by rememberUpdatedState(onOpenSettings)
    // Opens the Settings app on [page] (a route such as boxPage(id)), or its category list for null.
    val openSettings = { page: String? -> currentOnOpenSettings(page) }
    val removeWidget = { id: String, appWidgetId: Int ->
        val index = currentSettings.drawers.firstOrNull { it.id == id }?.items
            ?.indexOfFirst { (it.section as? Section.Widget)?.appWidgetId == appWidgetId } ?: -1
        currentOnSettingsChange(currentSettings.removeSection(id, index))
    }
    val finishEdit = {
        edit?.let { currentOnSettingsChange(it.appliedTo(currentSettings)) }
        edit = null
        editFromRequest = false
    }
    val currentOnReturnToSettings by rememberUpdatedState(onReturnToSettings)
    // Done or Back: saves and leaves the edit, and returns to Settings when a request started it.
    val doneEdit = {
        val back = editFromRequest
        finishEdit()
        if (back) currentOnReturnToSettings()
    }
    // An edit item menu's settings entry: saves the edit, which stays open, and opens the item's settings [page].
    val openEditSettings = { page: String ->
        edit?.let { currentOnSettingsChange(it.save(currentSettings)) }
        openSettings(page)
    }
    // Launches [app] as a tap on it in drawer [fromId] does.
    val launchFrom = { fromId: String, app: AppEntry ->
        onLaunch(app)
        if (fromId == HOME_ID) clearSearch() else goHome()
    }
    // Runs [action] on the shown drawer.
    val runAction = { action: GestureAction ->
        when (action) {
            GestureAction.Notifications -> onShade(false)
            GestureAction.QuickSettings -> onShade(true)
            is GestureAction.OpenApp -> entries.firstOrNull { it.key == action.key }?.let { launchFrom(shownId, it) }
                ?: Toast.makeText(context, R.string.app_not_installed, Toast.LENGTH_SHORT).show()
        }
    }
    // Swipes on a drawer sliding out don't count.
    val swipeFrom = { fromId: String, gesture: Gesture ->
        if (fromId == shownId) {
            val target = currentSettings.targetOf(fromId, gesture)
            val action = currentSettings.actionOf(fromId, gesture)
            if (target != null) {
                askOnMove(fromId, target)
                show(target, gesture.slide)
            } else if (action != null) {
                runAction(action)
            }
        }
    }
    val currentSwipeFrom by rememberUpdatedState(swipeFrom)
    // A tap on drawer [fromId]'s search pill, which opens drawer [target]: slides as the shown drawer's swipe to it
    // would, else fades, then has its search field focused unless it has none or its own pill opens another drawer.
    val searchTapFrom = { fromId: String, target: String ->
        if (fromId == shownId) {
            show(target, currentSettings.gestureTo(fromId, target)?.slide)
            val hasField = currentSettings.drawers.firstOrNull { it.id == target }?.items.orEmpty().any { it.section == Section.Search }
            if (hasField && currentSettings.searchTapOf(target) == null) focusSearchOf = target
        }
    }
    // Drawer [id]'s search pill's tap, while it opens another drawer.
    val pillTapOf = { id: String -> settings.searchTapOf(id)?.let { target -> { searchTapFrom(id, target) } } }
    val installed = remember(apps) { apps.associateBy { it.key } }
    PlaceAddedWidgets(edit, settings, installed.keys, onSettingsChange)
    // Settings changed outside the edit (the Settings app saved, a shortcut was pinned) restart its draft from them, so
    // edit mode shows them and Done doesn't undo them; the edit's own saves leave it.
    LaunchedEffect(settings, edit) { edit?.followOutside(settings) }

    val shownRemoved = shownId != HOME_ID && settings.drawers.none { it.id == shownId }
    LaunchedEffect(shownRemoved) {
        if (shownRemoved) goHome()
    }
    BackHandler(enabled = shownId != HOME_ID) {
        askOnMove(shownId, HOME_ID)
        goHome()
    }
    // Not saveable: a recreated activity starts counting from 0 again, which must not leave the drawer.
    var seenHomePresses by remember { mutableIntStateOf(homePresses) }
    LaunchedEffect(homePresses) {
        if (homePresses != seenHomePresses) {
            seenHomePresses = homePresses
            finishEdit()
            goHome()
        }
    }
    // Not saveable, like seenHomePresses: a recreated activity gets its requests anew.
    var handledEdit by remember { mutableStateOf<EditRequest?>(null) }
    LaunchedEffect(editRequest) {
        if (editRequest != null && editRequest != handledEdit) {
            handledEdit = editRequest
            val id = editRequest.drawerId
            // An edit under way is saved first, and the new one starts from the result.
            val base = edit?.appliedTo(currentSettings)?.also(currentOnSettingsChange) ?: currentSettings
            if (base.drawers.any { it.id == id }) {
                if (id == HOME_ID) goHome() else show(id, base.gestureTo(shownId, id)?.slide ?: Gesture.SwipeUp)
                clearSearch()
                edit = DrawerEdit(id, base)
                editFromRequest = true
            }
        }
    }
    // Where drawer [id] sits, as a fraction of its size: sliding in or out during a move or a swipe's drag, or null when off screen.
    val offsetOf = { id: String ->
        val p = held ?: progress.value
        val from = when (slide.slide) {
            Gesture.SwipeUp -> Offset(0f, 1f)
            Gesture.SwipeDown -> Offset(0f, -1f)
            Gesture.SwipeLeft -> Offset(1f, 0f)
            else -> Offset(-1f, 0f) // SwipeRight; `slide` is always a one-finger swipe
        }
        when (id) {
            pullTarget -> from * (1f - p)
            shownId -> when {
                pullTarget != null -> from * -p
                leavingId != null && !fading -> from * (1f - p)
                else -> Offset.Zero
            }
            leavingId -> if (fading) Offset.Zero else from * -p
            else -> null
        }
    }
    // How opaque drawer [id] is: fading out or in during a fade, else fully.
    val alphaOf = { id: String ->
        when {
            !fading -> 1f
            id == leavingId -> 1f - progress.value
            id == shownId -> progress.value
            else -> 1f
        }
    }

    // Where drawer [id] is drawn: in a slide, the drawer it leaves, then the boxes docked only there ([DockLayer.Under]),
    // then the drawer sliding in, then the other boxes, the dragged app and the edge strips (at 0). In a fade, in turn.
    val incoming = pullTarget ?: shownId.takeIf { leavingId != null && !fading }
    val zOf = { id: String -> if (id == incoming) UNDER_DOCKS_Z + 1f else UNDER_DOCKS_Z - 1f }

    val home = settings.drawers.firstOrNull { it.id == HOME_ID } ?: DEFAULT_HOME
    val (homeBackground, homeContent) = drawerColors(home.background, MaterialTheme.colorScheme)
    val homeEdit = edit?.takeIf { it.drawerId == HOME_ID }
    val appDrag = remember { AppDrag() }
    // No drawer or widget menus while an app is dragged, from other fingers either.
    val dragging = appDrag.dragged != null

    val swipeVelocity = with(LocalDensity.current) { SwipeVelocity.toPx() }
    val sizeAlong = { vertical: Boolean -> (if (vertical) size.height else size.width).coerceAtLeast(1).toFloat() }
    // The sign of a pull toward [gesture].
    val signOf = { gesture: Gesture -> if (gesture == Gesture.SwipeUp || gesture == Gesture.SwipeLeft) -1f else 1f }
    // Only the shown drawer's swipes drag, and only toward a drawer; while an app is dragged none starts.
    val followsFrom = { fromId: String, gesture: Gesture ->
        fromId == shownId && (appDrag.dragged == null || pullTarget != null) &&
            currentSettings.targetOf(fromId, gesture).let { it != null && it != fromId }
    }
    // A drag on drawer [fromId] takes over a move settling along its axis where it is: a drawer settling back keeps
    // being dragged, and a slide turns into a drag back to the drawer it leaves, if the opposite swipe leads there.
    // Any other move ends at once.
    val startPull = start@{ fromId: String, vertical: Boolean ->
        if (fromId != shownId || appDrag.dragged != null) return@start 0f
        moving[0]?.cancel()
        val p = held ?: progress.value
        // A fade ends at once, both drawers opaque again.
        val leaving = leavingId.takeIf { !fading }
        fading = false
        val along = (slide == Gesture.SwipeUp || slide == Gesture.SwipeDown) == vertical
        leavingId = null
        if (along && pullTarget != null) {
            held = p
        } else if (along && leaving != null && currentSettings.targetOf(shownId, slide.opposite) == leaving) {
            slide = slide.opposite
            pullTarget = leaving
            held = 1f - p
        } else {
            pullTarget = null
            held = null
        }
        (held ?: 0f) * signOf(slide) * sizeAlong(vertical)
    }
    val dragPull = { fromId: String, vertical: Boolean, pull: Float ->
        if (fromId == shownId) {
            val gesture = swipeOf(vertical, pull)
            pullTarget = if (pull != 0f && followsFrom(fromId, gesture)) currentSettings.targetOf(fromId, gesture) else null
            held = if (pullTarget != null) (abs(pull) / sizeAlong(vertical)).coerceIn(0f, 1f) else null
            if (pullTarget != null) slide = gesture
        }
    }
    // Moves on past a third of the way or on a fling toward the dragged drawer, else back, unless flung back.
    val releasePull = { fromId: String, vertical: Boolean, velocity: Float, fling: Boolean ->
        val target = pullTarget
        val at = held
        if (fromId == shownId && target != null && at != null) {
            val toward = velocity * signOf(slide)
            val on = if (fling && abs(toward) > swipeVelocity) toward > 0f else at > 1f / 3
            val move = Animatable(at)
            held = null
            if (on) {
                askOnMove(fromId, target)
                arrive(target, slide)
                settle(move, 1f, toward / sizeAlong(vertical)) { leavingId = null }
            } else {
                settle(move, 0f, toward / sizeAlong(vertical)) { pullTarget = null }
            }
        }
    }
    // Settles a drag that stopped short back, as a let-go short of a third does.
    val cancelPull = { fromId: String ->
        val at = held
        if (fromId == shownId && pullTarget != null && at != null) {
            held = null
            settle(Animatable(at), 0f, 0f) { pullTarget = null }
        }
    }
    // Drawer [id]'s swipe drags, by the functions above as they are now.
    val dragsOf = { id: String ->
        object : SwipeDrags {
            override fun follows(gesture: Gesture) = followsFrom(id, gesture)
            override fun start(vertical: Boolean) = startPull(id, vertical)
            override fun drag(vertical: Boolean, pull: Float) = dragPull(id, vertical, pull)
            override fun release(vertical: Boolean, velocity: Float, fling: Boolean) = releasePull(id, vertical, velocity, fling)
            override fun cancel() = cancelPull(id)
        }
    }
    val homeSwipes = rememberDrawerSwipes(home.swipes, { currentSwipeFrom(HOME_ID, it) }, dragsOf(HOME_ID))

    // Where holding a dragged app at each edge leads from the shown drawer, by the drawer's name.
    val edgeNames = DragEdge.entries.mapNotNull { edge ->
        settings.edgeTarget(shownId, edge)?.let { id -> edge to (settings.drawers.firstOrNull { it.id == id } ?: DEFAULT_HOME).name }
    }.toMap()
    val shownConfig = settings.drawers.firstOrNull { it.id == shownId } ?: home
    // What the shown drawer tells its docks about its keyboard layouts; the keyboard covers the docks where it reaches.
    val keyboardRoom = remember { KeyboardRoom() }
    // A drawer that changes to its search screen fades its bottom docks out as it does.
    val dockFade = { keyboardRoom.fade?.invoke() ?: 0f }
    // Edit mode outlines where the keyboard sits by its height as it last came up.
    RecordKeyboardHeight()
    val shownContent = drawerColors(shownConfig.background, MaterialTheme.colorScheme).second
    val barsDark = barsDarkFor(shownConfig.background, MaterialTheme.colorScheme, wallpaperLight)
    val currentOnBarsDarkChange by rememberUpdatedState(onBarsDarkChange)
    LaunchedEffect(barsDark) { currentOnBarsDarkChange(barsDark) }
    // The docks' own swipes, the shown drawer's.
    val dockSwipes = rememberDrawerSwipes(shownConfig.swipes, { currentSwipeFrom(shownId, it) }, dragsOf(shownId))

    // Nothing to drop on while a move slides or a swipe drags.
    AppDragHost(appDrag, targetId = shownId.takeIf { leavingId == null && pullTarget == null }, modifier = modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size = it }
                // Home is opaque: skip it while off screen, so a wallpaper background shows the wallpaper.
                .placedAt { offsetOf(HOME_ID) }
                .graphicsLayer { alpha = alphaOf(HOME_ID) }
                .zIndex(zOf(HOME_ID))
                .testTag(HomeTag),
            color = homeBackground,
            contentColor = homeContent,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    // No swipes or menu while editing.
                    .then(if (homeEdit != null) Modifier else Modifier.drawerSwipes(homeSwipes))
                    // Hidden from accessibility (and the smoke test's UI dump) while a drawer or Settings covers it.
                    .then(if (shownId != HOME_ID) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                DrawerMenu(
                    HOME_ID,
                    enabled = edit == null && !dragging,
                    onEditLayout = { startEdit(HOME_ID, null) },
                    onSettings = { openSettings(null) },
                    onDrawerSettings = { openSettings(drawerPage(HOME_ID)) },
                    onRemoveWidget = { removeWidget(HOME_ID, it) },
                    onResizeWidget = { startEdit(HOME_ID, Section.Widget(it)) },
                    onWidgetAppearance = { openSettings(widgetPage(it)) },
                    onEditBox = { startEdit(HOME_ID, Section.AppBox(it)) },
                    onBoxSettings = { openSettings(boxPage(it)) },
                    onDoubleTap = home.doubleTap?.let { { runAction(it) } },
                    multiTouch = home.multiTouch,
                    onMultiTouch = { currentSwipeFrom(HOME_ID, it) },
                ) {
                    if (homeEdit != null) {
                        DrawerEditMode(homeEdit, apps, doneEdit, openEditSettings, hasWorkProfile = workProfile.exists)
                    } else {
                        DrawerContent(
                            home,
                            apps,
                            query = if (pullTarget == HOME_ID && shownId != HOME_ID) "" else query,
                            onQueryChange = { query = it },
                            onLaunch = { launchFrom(HOME_ID, it) },
                            onSettingsChange = onSettingsChange,
                            settings = settings,
                            loaded = loaded,
                            workProfile = workProfile,
                            onTurnOnWork = onTurnOnWork,
                            onPauseWork = onPauseWork,
                            privateSpace = privateSpace,
                            onPrivateSpaceLocked = onPrivateSpaceLocked,
                            onPrivateSpaceSettings = onPrivateSpaceSettings,
                            onOpenGroups = { openSettings(GROUPS_PAGE) },
                            privateStore = privateStore,
                            onInstallInPrivate = installInPrivate,
                            tab = if (pullTarget == HOME_ID && shownId != HOME_ID) 0 else tab,
                            onTabChange = { tab = it },
                            onSearchTap = pillTapOf(HOME_ID),
                            focusSearch = focusSearchOf == HOME_ID,
                            onSearchFocused = { focusSearchOf = null },
                            keyboardRoom = keyboardRoom.takeIf { shownId == HOME_ID },
                        )
                    }
                }
            }
        }
        // A drawer being pulled in is drawn without the shown drawer's search and tab, as `show()` will clear them on release.
        // Home is drawn above; filtered rather than skipped in the loop, so a drawer keeps its state (a focused search) as the list changes.
        for (id in listOfNotNull(leavingId, shownId, pullTarget).distinct().filter { it != HOME_ID }) {
            key(id) {
                // Kept so a drawer removed from the settings can still slide out.
                val config = settings.drawers.firstOrNull { it.id == id }
                var lastConfig by remember { mutableStateOf(config) }
                if (config != null && config != lastConfig) lastConfig = config
                lastConfig?.let { drawer ->
                    DrawerMenu(
                        id,
                        enabled = edit == null && id == shownId && !dragging,
                        onEditLayout = { startEdit(id, null) },
                        onSettings = { openSettings(null) },
                        onDrawerSettings = { openSettings(drawerPage(id)) },
                        onRemoveWidget = { removeWidget(id, it) },
                        onResizeWidget = { startEdit(id, Section.Widget(it)) },
                        onWidgetAppearance = { openSettings(widgetPage(it)) },
                        onEditBox = { startEdit(id, Section.AppBox(it)) },
                        onBoxSettings = { openSettings(boxPage(it)) },
                        onDoubleTap = drawer.doubleTap?.let { { runAction(it) } },
                        multiTouch = drawer.multiTouch,
                        onMultiTouch = { currentSwipeFrom(id, it) },
                        modifier = Modifier
                            .placedAt { offsetOf(id) }
                            .graphicsLayer { alpha = alphaOf(id) }
                            .zIndex(zOf(id)),
                    ) {
                        AppDrawer(
                            drawer,
                            apps,
                            query = if (id == pullTarget && id != shownId) "" else query,
                            onQueryChange = { query = it },
                            onLaunch = { launchFrom(id, it) },
                            onSettingsChange = onSettingsChange,
                            onSwipe = { currentSwipeFrom(id, it) },
                            settings = settings,
                            edit = edit?.takeIf { it.drawerId == id },
                            onEditDone = doneEdit,
                            onOpenSettings = openEditSettings,
                            loaded = loaded,
                            workProfile = workProfile,
                            onTurnOnWork = onTurnOnWork,
                            onPauseWork = onPauseWork,
                            privateSpace = privateSpace,
                            onPrivateSpaceLocked = onPrivateSpaceLocked,
                            onPrivateSpaceSettings = onPrivateSpaceSettings,
                            onOpenGroups = { openSettings(GROUPS_PAGE) },
                            privateStore = privateStore,
                            onInstallInPrivate = installInPrivate,
                            tab = if (id == pullTarget && id != shownId) 0 else tab,
                            onTabChange = { tab = it },
                            drags = dragsOf(id),
                            onSearchTap = pillTapOf(id),
                            focusSearch = focusSearchOf == id,
                            onSearchFocused = { focusSearchOf = null },
                            keyboardRoom = keyboardRoom.takeIf { id == shownId },
                        )
                    }
                }
            }
        }
        val pulled = pullTarget
        val leaving = leavingId
        val dockMove = when {
            pulled != null -> DockMove(shownId, pulled) { held ?: progress.value }
            leaving != null -> DockMove(leaving, shownId) { progress.value }
            else -> DockMove(shownId, shownId) { 1f }
        }
        val dockSlots = remember { DockSlots() }
        val docks: @Composable (DockLayer, Float) -> Unit = { layer, z ->
            DockedBoxes(
                // While editing, as the edit has them.
                edit?.draft ?: settings,
                dockMove,
                shownId,
                apps,
                onLaunch = { launchFrom(shownId, it) },
                onSettingsChange = onSettingsChange,
                swipes = dockSwipes,
                onEditLayout = { startEdit(shownId, null) },
                onSettings = { openSettings(null) },
                onDrawerSettings = { openSettings(drawerPage(shownId)) },
                onEditBox = { startEdit(shownId, Section.AppBox(it)) },
                onBoxSettings = { openSettings(boxPage(it)) },
                edit = edit,
                menuEnabled = !dragging,
                onDoubleTap = shownConfig.doubleTap?.let { { runAction(it) } },
                multiTouch = shownConfig.multiTouch,
                onMultiTouch = { currentSwipeFrom(shownId, it) },
                topAt = edit?.let { e -> { e.dockTop } },
                keyboardFade = if (edit == null) dockFade else { { 0f } },
                loaded = loaded,
                workProfile = workProfile,
                onTurnOnWork = onTurnOnWork,
                onPauseWork = onPauseWork,
                privateSpace = privateSpace,
                onPrivateSpaceLocked = onPrivateSpaceLocked,
                onPrivateSpaceSettings = onPrivateSpaceSettings,
                onOpenGroups = { openSettings(GROUPS_PAGE) },
                privateStore = privateStore,
                onInstallInPrivate = installInPrivate,
                allEntries = entries,
                tabs = dockTabs,
                onTabSelect = { boxId, i -> dockTabs = dockTabs + (boxId to i) },
                modifier = Modifier.zIndex(z),
                layer = layer,
                slots = dockSlots,
            )
        }
        // None while the widget picker covers the whole screen.
        if (edit?.picking != true) {
            // A slide's boxes docked on the drawer it leaves and not the one sliding in go between the two, the rest over both.
            if (!fading) docks(DockLayer.Under, UNDER_DOCKS_Z)
            docks(if (fading) DockLayer.All else DockLayer.Over, 0f)
        }
        DragEdgeStrips(appDrag, edgeNames, shownContent) { edge ->
            currentSettings.edgeTarget(shownId, edge)?.let { show(it, edge.gesture) }
        }
    }
}

/** Where the [DockLayer.Under] docked boxes are drawn among a move's drawers (see `zOf` in [LauncherContent]); all below the other boxes, at 0. */
private const val UNDER_DOCKS_Z = -2f

/** Measures as usual and is placed shifted by [fraction] of its size, or not at all (so neither drawn nor touchable) while it returns null. */
private fun Modifier.placedAt(fraction: () -> Offset?): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        fraction()?.let { placeable.place((it.x * placeable.width).roundToInt(), (it.y * placeable.height).roundToInt()) }
    }
}

/**
 * [entries] as a box's apps area shows them, filling it: a flat sequence of lines cut into pages of [rows] equal lines
 * ([BoxPages]), paging sideways when [horizontal], else down, or with [snap] Item or Free scrolling them as one list
 * ([ScrollingPages]); another [pagesKey] or [rows] starts at the first page. A line is a
 * row of [columns] equal slots, each holding an [AppCell] of [grid]'s icon size and labels centred, dragged by
 * [onDragStart]'s callback for it, if any (the private section's apps never are), or one line across. Above [entries],
 * each of [sections] is a header line with its group's name, then its apps' rows (a private one is never dragged).
 * While [workListed] (by default while [workPaused]), a last line says "Work apps are paused" with a Turn on button
 * calling [onTurnOnWork] if there is one ("No apps match" the line above it when [entries] is empty), or, while not
 * [workPaused], "Work apps" with a Pause button calling [onPauseWork] if there is one. Then [privateSection]: its line
 * (unless not [privateLine]) and its apps' rows. The apps whose keys are in [hiddenKeys] get an eye-off badge (see
 * [AppCell]). The apps whose keys are in [lockedKeys] have a lock badge, and a tap on one calls [onUnlockPrivate]
 * instead of [onLaunch]. The app cells bold the letters [query] matched in their labels. The [shortcuts] (pinned ones of
 * the box's groups) are among [entries], by label, each with a menu of [shortcutMenuActions].
 */
@Composable
internal fun AppGrid(
    entries: List<AppEntry>,
    columns: Int,
    onLaunch: (AppEntry) -> Unit,
    menuActions: (AppEntry) -> List<AppMenuAction>,
    modifier: Modifier = Modifier,
    rows: Int = DEFAULT_BOX_ROWS,
    horizontal: Boolean = false,
    pagesKey: Any? = null,
    snap: ScrollSnap = ScrollSnap.Page,
    grid: DrawerGrid = DrawerGrid(),
    themed: Boolean = false,
    workPaused: Boolean = false,
    workListed: Boolean = workPaused,
    onTurnOnWork: (() -> Unit)? = null,
    onPauseWork: (() -> Unit)? = null,
    privateSection: PrivateSection? = null,
    privateLine: Boolean = true,
    hiddenKeys: Set<String> = emptySet(),
    sections: List<DynamicSection> = emptyList(),
    lockedKeys: Set<String> = emptySet(),
    onUnlockPrivate: () -> Unit = {},
    onDragStart: (AppEntry) -> ((PointerId, Offset) -> Unit)? = { null },
    query: String = "",
    shortcuts: List<Section.Shortcut> = emptyList(),
    shortcutMenuActions: (Section.Shortcut) -> List<AppMenuAction> = { emptyList() },
) {
    val cols = columns.coerceAtLeast(1)
    val perPage = rows.coerceAtLeast(1)
    // An app's slot, keyed [key].
    val appSlot = { key: String, app: AppEntry, hidden: Boolean, locked: Boolean, drag: ((PointerId, Offset) -> Unit)? ->
        GridSlot(key) {
            AppCell(
                app, { menuActions(app) }, grid.iconSize.dp, grid.showLabels, themed,
                onClick = { if (locked) onUnlockPrivate() else onLaunch(app) },
                onDragStart = drag,
                hidden = hidden,
                locked = locked,
                query = query,
            )
        }
    }
    val lines = buildList {
        val appRows = { slots: List<GridSlot> -> slots.chunked(cols).forEach { add(GridRow(it.first().key, it)) } }
        for (section in sections) {
            val id = "dynamic:" + section.group.id
            add(GridRow(id) { DynamicSectionHeader(section.group.name) })
            appRows(section.apps.map { appSlot("$id:${it.key}", it, false, it.key in lockedKeys, if (it.privateSpace) null else onDragStart(it)) })
        }
        appRows(
            entries.withShortcuts(shortcuts).map { item ->
                when (item) {
                    is GroupItem.App -> appSlot(item.entry.key, item.entry, item.entry.key in hiddenKeys, item.entry.key in lockedKeys, onDragStart(item.entry))
                    is GroupItem.Shortcut -> GridSlot(item.key) {
                        ShortcutCell(
                            item.shortcut,
                            AppIconVersions[item.shortcut.packageName],
                            shortcutMenuActions(item.shortcut),
                            grid.iconSize.dp,
                            grid.showLabels,
                            themed,
                        )
                    }
                }
            },
        )
        if (workListed) {
            if (workPaused && entries.isEmpty()) add(GridRow("noMatch") { NoMatchLine() })
            add(GridRow(if (workPaused) WorkPausedTag else WorkOnTag) { if (workPaused) WorkPausedLine(onTurnOnWork) else WorkOnLine(onPauseWork) })
        }
        if (privateSection != null) {
            if (privateLine) add(GridRow(PrivateSpaceTag) { PrivateSpaceLine(privateSection) })
            val store = privateSection.store?.takeIf { !privateSection.locked }?.let { store ->
                GridSlot("private:store") { PrivateStoreCell(store, grid.iconSize.dp, grid.showLabels, themed, privateSection.onSettings) }
            }
            appRows(listOfNotNull(store) + privateSection.apps.map { appSlot("private:" + it.key, it, false, false, null) })
        }
    }
    val pages = lines.chunked(perPage)
    val page = @Composable { index: Int ->
        EqualSlots(perPage, vertical = true) {
            for (line in pages.getOrElse(index) { emptyList() }) {
                key(line.key) {
                    val slots = line.slots
                    if (slots == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { line.across() }
                    } else {
                        EqualSlots(cols, vertical = false) {
                            for (slot in slots) key(slot.key) { CentredInSlot(slot.content) }
                        }
                    }
                }
            }
        }
    }
    if (snap == ScrollSnap.Page || pages.size <= 1) {
        // Other rows re-cut the pages: it starts again at the first, rather than at a page that may be gone.
        val state = key(pagesKey, perPage) { rememberPagerState { pages.size } }
        BoxPages(pages.size, horizontal, state, modifier) { page(it) }
    } else {
        ScrollingPages(pages.size, pages.last().size, perPage, cols, horizontal, snap == ScrollSnap.Item, pagesKey, modifier, page)
    }
}

/** [this] with [shortcuts] among them A to Z by label, ignoring case, each after the apps of an equal label; [this] as it is without shortcuts. */
internal fun List<AppEntry>.withShortcuts(shortcuts: List<Section.Shortcut>): List<GroupItem> {
    val apps = map { GroupItem.App(it) }
    if (shortcuts.isEmpty()) return apps
    val label = { item: GroupItem -> if (item is GroupItem.App) item.entry.label else (item as GroupItem.Shortcut).shortcut.label }
    return (apps + shortcuts.map { GroupItem.Shortcut(it) }).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, label))
}

/**
 * A box's apps area as [count] pages of [perPage] equal lines of [columns] slots, [page] drawing each by its index, in
 * one list scrolling sideways when [horizontal], else down, with a normal fling; the last page holds [lastLines] lines,
 * and down it is only as tall as them. With [snap] it always comes to rest with a whole line (a column sideways) at
 * the area's start. Another [pagesKey] or [perPage] starts at the first line.
 */
@Composable
private fun ScrollingPages(
    count: Int,
    lastLines: Int,
    perPage: Int,
    columns: Int,
    horizontal: Boolean,
    snap: Boolean,
    pagesKey: Any?,
    modifier: Modifier,
    page: @Composable (Int) -> Unit,
) {
    val state = remember(pagesKey, perPage) { LazyListState() }
    val units = if (horizontal) columns else perPage
    val fling = if (snap) {
        val density = LocalDensity.current
        val provider = remember(state, units, density) { LineSnap(state, units, with(density) { MIN_SNAP_FLING_VELOCITY.toPx() }) }
        rememberSnapFlingBehavior(provider)
    } else {
        ScrollableDefaults.flingBehavior()
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        // A page is laid out over the whole area, but the last one down ends after its last line.
        val pageModifier = { index: Int ->
            val h = if (!horizontal && index == count - 1) gridEdges(height, perPage)[lastLines] else height
            Modifier.layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(width, h) { placeable.place(0, 0) }
            }
        }
        val items: LazyListScope.() -> Unit = {
            items(count) { index -> Box(pageModifier(index)) { page(index) } }
        }
        if (horizontal) {
            LazyRow(Modifier.fillMaxSize(), state, flingBehavior = fling, content = items)
        } else {
            LazyColumn(Modifier.fillMaxSize(), state, flingBehavior = fling, content = items)
        }
    }
}

/** How fast a fling must be to snap on to the next line rather than back to the nearest; as Compose's own snapping lists. */
private val MIN_SNAP_FLING_VELOCITY = 400.dp

/**
 * Snaps [state]'s list of pages, each cut into [units] equal lines along the list, to a line's start: a slow fling
 * to the nearest, a faster one on past where its decay would end, less a line, then to the next line its way.
 */
private class LineSnap(val state: LazyListState, val units: Int, val minVelocity: Float) : SnapLayoutInfoProvider {
    override fun calculateApproachOffset(velocity: Float, decayOffset: Float): Float {
        val line = state.layoutInfo.mainAxisSize / units.toFloat()
        return (abs(decayOffset) - line).coerceAtLeast(0f) * sign(velocity)
    }

    override fun calculateSnapOffset(velocity: Float): Float {
        val first = state.layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0f
        val into = -first.offset
        // Line edges of a full page; a shorter last page ends at its own size.
        val edges = gridEdges(state.layoutInfo.mainAxisSize, units).filter { it < first.size } + first.size
        val before = (edges.lastOrNull { it <= into } ?: 0) - into
        val after = (edges.firstOrNull { it >= into } ?: first.size) - into
        return when {
            abs(velocity) < minVelocity -> if (-before <= after) before.toFloat() else after.toFloat()
            velocity > 0 -> after.toFloat()
            else -> before.toFloat()
        }
    }
}

/** The size of the list's viewport along its axis. */
private val LazyListLayoutInfo.mainAxisSize: Int
    get() = if (orientation == Orientation.Vertical) viewportSize.height else viewportSize.width

/** One slot of an [AppGrid] line, keyed [key]: an app or the app store's tile. */
private class GridSlot(val key: String, val content: @Composable () -> Unit)

/** One line of an [AppGrid], keyed [key]: a row of app [slots], or, without them, [across] drawn across the line. */
private class GridRow(val key: String, val slots: List<GridSlot>? = null, val across: @Composable () -> Unit = {})

/**
 * The Private space line of an All apps list: locked, [name] with a lock in front and an Unlock button; unlocked, [name]
 * as a header with a Lock button and, with [onSettings], a Private space settings button, followed by its [apps]. Lock
 * and Unlock call [onLocked] with the locked state wanted; the settings button calls [onSettings].
 */
internal class PrivateSection(
    val name: String,
    val locked: Boolean,
    val apps: List<AppEntry>,
    val onLocked: (Boolean) -> Unit,
    val onSettings: (() -> Unit)? = null,
    val store: PrivateStore? = null,
)

internal const val PrivateSpaceTag = "privateSpace"
internal const val PrivateStoreTag = "privateStore"
internal const val PrivateSpaceBarTag = "privateSpaceBar"

/** A dynamic [group]'s [apps] as a list box shows them, above its A to Z under a header with the group's name. */
internal class DynamicSection(val group: AppGroup, val apps: List<AppEntry>)

internal const val DynamicSectionTag = "dynamicSection"

/** Set on an [AppCell]'s lock badge. */
internal const val LockBadgeTag = "lockBadge"

/** A line of an [AppGrid] tagged [tag]: [title], then [actions], across the grid's width, centred up and down. */
@Composable
private fun GridLine(
    tag: String,
    title: @Composable RowScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        title()
        actions()
    }
}

/** [text] as a [GridLine]'s title: it takes the line's spare width on one line, cut with an ellipsis. */
@Composable
private fun RowScope.LineText(text: String) {
    Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

internal const val QuickResultsTag = "quickResults"

/**
 * The Quick results item: 48 dp lines, top-aligned and scrolling when they overflow: [calculation] as a [CalculatorLine]
 * when it isn't null, then [items] as the shortcut and settings lines an [AppGrid] draws. With [scroll] Horizontal the
 * lines sit side by side, each as wide as the list; [snap] Item stops on a whole line. Draws nothing with none of them.
 */
@Composable
internal fun QuickResultsLines(
    calculation: String?,
    items: List<SearchItem>,
    iconDp: Int,
    themed: Boolean,
    onTheme: Boolean,
    onShortcut: (IndexedShortcut) -> Unit,
    onSettings: (SettingsScreen) -> Unit,
    settingsApp: AppEntry?,
    modifier: Modifier = Modifier,
    scroll: BoxScroll = BoxScroll.Auto,
    snap: ScrollSnap = ScrollSnap.Free,
) {
    val horizontal = scroll == BoxScroll.Horizontal
    SnapList(horizontal, snap, modifier.testTag(QuickResultsTag)) {
        if (calculation != null) {
            item { Box(Modifier.lineWidth(this, horizontal)) { CalculatorLine(calculation, onTheme) } }
        }
        items(items) { item ->
            Box(Modifier.lineWidth(this, horizontal).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                when (item) {
                    is SearchItem.Shortcut -> {
                        val shortcut = item.match.shortcut
                        ShortcutMatchLine(shortcut, item.match.app.label, iconDp, themed) { onShortcut(shortcut) }
                    }
                    is SearchItem.Screen -> {
                        val screen = item.match.screen
                        SettingsMatchLine(screen, settingsApp, iconDp, themed) { onSettings(screen.screen) }
                    }
                }
            }
        }
    }
}

internal const val ShortcutLineTag = "shortcutLine"

/**
 * A search match for [shortcut] of the app labelled [owner] as an [AppGrid] line: its icon, loaded by
 * [LocalShortcutSystem] on a background thread while the line is composed, and again when [LocalShortcutVersion] changes.
 */
@Composable
private fun ShortcutMatchLine(shortcut: IndexedShortcut, owner: String, iconDp: Int, themed: Boolean, onClick: () -> Unit) {
    val iconPx = with(LocalDensity.current) { iconDp.dp.coerceAtMost(SEARCH_LINE_ICON_MAX).roundToPx() }
    val system = LocalShortcutSystem.current
    val version = LocalShortcutVersion.current
    val section = Section.Shortcut(shortcut.packageName, shortcut.id, shortcut.label, shortcut.profile)
    val icon by produceState<ImageBitmap?>(null, system, section, iconPx, themed, version) {
        value = system?.let { withContext(Dispatchers.IO) { it.load(section, iconPx, themed) }.icon }
    }
    SearchItemLine(icon, owner, shortcut.label, onClick, iconDp.dp)
}

internal const val SettingsLineTag = "settingsLine"

/** A search match for [screen] as an [AppGrid] line: the icon of the Settings app [app] (a gap without it), "Settings: Wi-Fi". */
@Composable
private fun SettingsMatchLine(screen: AvailableSettingsScreen, app: AppEntry?, iconDp: Int, themed: Boolean, onClick: () -> Unit) {
    val iconPx = with(LocalDensity.current) { iconDp.dp.coerceAtMost(SEARCH_LINE_ICON_MAX).roundToPx() }
    val icon = app?.let { rememberAppIcon(it.packageName, it.className, iconPx, themed) }
    SearchItemLine(icon?.asImageBitmap(), app?.label ?: stringResource(R.string.settings_title), screen.label, onClick, iconDp.dp, SettingsLineTag)
}

private val SEARCH_LINE_ICON_MAX = 40.dp

/**
 * A search match drawn across an [AppGrid] line like a [GridLine]: [icon] at [iconSize] (at most 40 dp; a same-size gap
 * while it is null), then one ellipsized line "[owner]: [label]" with the owner dimmed. The whole line calls [onClick]; it is tagged [tag].
 */
@Composable
internal fun SearchItemLine(icon: ImageBitmap?, owner: String, label: String, onClick: () -> Unit, iconSize: Dp = SEARCH_LINE_ICON_MAX, tag: String = ShortcutLineTag) {
    val size = iconSize.coerceAtMost(SEARCH_LINE_ICON_MAX)
    val dim = LocalContentColor.current.copy(alpha = 0.6f)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(size).testTag(AppIconTag).semantics { this[IconDrawnKey] = true }) }
            ?: Spacer(Modifier.size(size).testTag(AppIconTag))
        Spacer(Modifier.width(12.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = dim)) { append("$owner: ") }
                append(label)
            },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "No apps match" as an [AppGrid] line, centred. */
@Composable
private fun NoMatchLine() {
    Text(
        stringResource(R.string.no_apps_match),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A dynamic group's header [name], laid out like [PrivateSpaceLine]'s. */
@Composable
private fun DynamicSectionHeader(name: String) {
    GridLine(DynamicSectionTag, title = { LineText(name) })
}

/** [PrivateSection]'s line, laid out like [WorkPausedLine]. */
@Composable
private fun PrivateSpaceLine(section: PrivateSection) {
    GridLine(
        PrivateSpaceTag,
        title = {
            if (section.locked) Icon(Icons.Filled.Lock, null, Modifier.padding(end = 8.dp).size(20.dp))
            LineText(section.name)
        },
        actions = {
            TextButton(
                onClick = { section.onLocked(!section.locked) },
                colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
            ) {
                Text(stringResource(if (section.locked) R.string.private_unlock else R.string.private_lock))
            }
            if (!section.locked && section.onSettings != null) {
                TextButton(onClick = section.onSettings, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) {
                    Text(stringResource(R.string.private_space_settings))
                }
            }
        },
    )
}

/**
 * [PrivateSection]'s buttons docked at the bottom of a private app box, centred: Unlock with a lock while locked;
 * unlocked, Lock and, with [PrivateSection.onSettings], Private space settings.
 */
@Composable
internal fun PrivateSpaceBar(section: PrivateSection) {
    val colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(PrivateSpaceBarTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { section.onLocked(!section.locked) }, colors = colors) {
            if (section.locked) Icon(Icons.Filled.Lock, null, Modifier.padding(end = 8.dp).size(18.dp))
            Text(stringResource(if (section.locked) R.string.private_unlock else R.string.private_lock))
        }
        if (!section.locked && section.onSettings != null) {
            TextButton(onClick = section.onSettings, colors = colors) { Text(stringResource(R.string.private_space_settings)) }
        }
    }
}

/** "Work apps are paused", and a Turn on button calling [onTurnOn] if there is one. */
@Composable
private fun WorkPausedLine(onTurnOn: (() -> Unit)?) {
    GridLine(
        WorkPausedTag,
        title = { LineText(stringResource(R.string.work_apps_paused)) },
        actions = {
            if (onTurnOn != null) {
                // In the drawer's content colour, which a wallpaper background makes white.
                TextButton(onClick = onTurnOn, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) {
                    Text(stringResource(R.string.turn_on_work))
                }
            }
        },
    )
}

/** "Work apps", and a Pause button calling [onPause] if there is one. */
@Composable
private fun WorkOnLine(onPause: (() -> Unit)?) {
    GridLine(
        WorkOnTag,
        title = { LineText(stringResource(R.string.work_apps)) },
        actions = {
            if (onPause != null) {
                TextButton(onClick = onPause, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) {
                    Text(stringResource(R.string.pause_work))
                }
            }
        },
    )
}

/** The button docked at the bottom of a work app box, centred: Turn on while [paused], else Pause; none without its callback. */
@Composable
internal fun WorkBar(paused: Boolean, onTurnOn: (() -> Unit)?, onPause: (() -> Unit)?) {
    val onClick = if (paused) onTurnOn else onPause
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(WorkBarTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onClick != null) {
            TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) {
                Text(stringResource(if (paused) R.string.turn_on_work else R.string.pause_work))
            }
        }
    }
}

/**
 * One app: tap runs [onClick]; long-press opens a menu of [menuActions]. With [onDragStart], moving the finger past
 * touch slop after the long press, without lifting it, closes the menu and calls it with the pointer and the middle of
 * the icon in root px, moved as far as the finger has. A [hidden] app has an eye-off badge at the icon's bottom-start
 * corner and "Hidden" in its content description; a [locked] one (a private app while its space is locked) has a lock
 * badge there and "Locked". Its label draws the letters [query] matched in bold (see [matchedSpans]). While
 * [dropCue], a dragged item held over its icon would make a folder with it: [DropMakeCue] grows in behind the icon.
 */
@Composable
internal fun AppCell(
    app: AppEntry,
    menuActions: () -> List<AppMenuAction>,
    iconDp: Int,
    showLabels: Boolean,
    themed: Boolean,
    onDragStart: ((PointerId, Offset) -> Unit)? = null,
    hidden: Boolean = false,
    locked: Boolean = false,
    query: String = "",
    dropCue: Boolean = false,
    onClick: () -> Unit,
) {
    val iconPx = with(LocalDensity.current) { iconDp.dp.roundToPx() }
    val icon = rememberAppIcon(app.packageName, app.className, iconPx, themed, app.profile)
    var menuOpen by remember { mutableStateOf(false) }
    val watch = remember { CellDrag() }
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val system = LocalAppSystem.current
    // Set with menuOpen and never cleared, so the menu stays composed for its fade-out.
    var everOpened by remember { mutableStateOf(false) }
    val hiddenLabel = if (hidden || everOpened) stringResource(R.string.hidden_badge) else ""
    val lockedLabel = if (locked) stringResource(R.string.locked_badge) else ""
    Box {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .then(
                    if (onDragStart == null) {
                        Modifier
                    } else {
                        Modifier.pointerInput(Unit) {
                            dragAfterLongPress(watch) { pointer, center ->
                                menuOpen = false
                                currentOnDragStart?.invoke(pointer, center)
                            }
                        }
                    },
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        watch.longPressed = true
                        everOpened = true
                        menuOpen = true
                    },
                )
                // Without a visible label the cell is still named for accessibility and tests.
                .then(
                    when {
                        !showLabels && hidden -> Modifier.semantics { contentDescription = "${app.label}, $hiddenLabel" }
                        !showLabels && locked -> Modifier.semantics { contentDescription = "${app.label}, $lockedLabel" }
                        !showLabels -> Modifier.semantics { contentDescription = app.label }
                        hidden -> Modifier.semantics { contentDescription = hiddenLabel }
                        locked -> Modifier.semantics { contentDescription = lockedLabel }
                        else -> Modifier
                    },
                )
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val iconModifier = Modifier.size(iconDp.dp).onPlaced { watch.icon = it }.testTag(AppIconTag)
            Box {
                DropMakeCue(dropCue, iconDp)
                icon?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = iconModifier.semantics { this[IconDrawnKey] = true }) }
                    ?: Spacer(iconModifier)
                if (hidden || locked) {
                    val badge = Modifier
                        .align(Alignment.BottomStart)
                        .size(16.dp)
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .padding(2.dp)
                    if (hidden) {
                        Icon(painterResource(R.drawable.ic_visibility_off), null, badge, tint = MaterialTheme.colorScheme.onSurface)
                    } else {
                        Icon(Icons.Filled.Lock, null, badge.testTag(LockBadgeTag), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            if (showLabels) {
                val label = remember(app.label, query) {
                    buildAnnotatedString {
                        append(app.label)
                        for (span in matchedSpans(app.label, query)) addStyle(SpanStyle(fontWeight = FontWeight.Bold), span.first, span.last + 1)
                    }
                }
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = labelStyle())
            }
        }
        if (everOpened) {
            AppCellMenu(app, menuOpen, menuActions, system, onDismiss = { menuOpen = false })
        }
    }
}

/** [app]'s long-press menu: its shortcuts, a divider, [menuActions], then the system's items. Built only once the cell's menu has opened. */
@Composable
private fun AppCellMenu(app: AppEntry, menuOpen: Boolean, menuActions: () -> List<AppMenuAction>, system: AppSystem?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    // A binder call, so read each time the menu opens, not while the grid draws.
    var extras by remember { mutableStateOf<AppMenuExtras?>(null) }
    LaunchedEffect(menuOpen, app) {
        if (menuOpen && system != null) extras = withContext(Dispatchers.IO) { system.menuExtras(app) } else if (!menuOpen) extras = null
    }
    LauncherMenu(expanded = menuOpen, onDismissRequest = onDismiss) {
        val shortcuts = extras?.shortcuts.orEmpty()
        for (shortcut in shortcuts) {
            DropdownMenuItem(
                text = { Text(shortcut.label) },
                leadingIcon = shortcut.icon?.let { icon -> { Icon(BitmapPainter(icon), null, Modifier.size(24.dp), tint = Color.Unspecified) } },
                onClick = {
                    onDismiss()
                    system?.let { s -> scope.launch(Dispatchers.IO) { s.startShortcut(app, shortcut) } }
                },
            )
        }
        if (shortcuts.isNotEmpty()) HorizontalDivider(Modifier.testTag(MenuDividerTag))
        for (action in menuActions()) {
            DropdownMenuItem(
                text = { Text(action.label) },
                leadingIcon = action.icon?.let { icon -> { Icon(icon, null) } },
                onClick = {
                    onDismiss()
                    action.onClick()
                },
            )
        }
        if (system != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.app_info)) },
                leadingIcon = { Icon(Icons.Filled.Info, null) },
                onClick = {
                    onDismiss()
                    scope.launch(Dispatchers.IO) { system.openAppInfo(app) }
                },
            )
            if (extras?.canUninstall != false) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.uninstall)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, null) },
                    onClick = {
                        onDismiss()
                        scope.launch(Dispatchers.IO) { system.uninstall(app) }
                    },
                )
            }
        }
    }
}

/** What an [AppCell]'s drag watcher knows: whether the long press of the current press opened the menu, and where the icon is. */
private class CellDrag {
    var longPressed = false
    var icon: LayoutCoordinates? = null
}

/**
 * Watches an app cell's presses, after its [combinedClickable] has taken them, taking nothing: once [watch] says the
 * press's long press opened the menu, the finger moving past touch slop from where it was then calls [onStart] with
 * the pointer and the middle of the icon in root px, moved as far as the finger has since the press.
 */
private suspend fun PointerInputScope.dragAfterLongPress(watch: CellDrag, onStart: (PointerId, Offset) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    watch.longPressed = false
    var last = down.position
    // Where the finger was when the long press fired.
    var from: Offset? = null
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
        if (!change.pressed) return@awaitEachGesture
        if (watch.longPressed && from == null) from = last
        last = change.position
        val start = from ?: continue
        if ((change.position - start).getDistance() > viewConfiguration.touchSlop) {
            val icon = watch.icon?.takeIf { it.isAttached } ?: return@awaitEachGesture
            onStart(down.id, icon.localToRoot(Offset(icon.size.width / 2f, icon.size.height / 2f)) + (change.position - down.position))
            return@awaitEachGesture
        }
    }
}

/** Set on a [ShortcutCell] once its look has loaded: whether the shortcut can run. */
internal val ShortcutEnabledKey = SemanticsPropertyKey<Boolean>("shortcutEnabled")

/**
 * A pinned shortcut drawn like an [AppCell]: its icon, loaded by [LocalShortcutSystem] on a background thread and
 * again when [version] (its package's [AppIconVersions] entry) or [LocalShortcutVersion] changes, and its saved
 * label. A disabled one is faded. Tap runs it; one that isn't enabled, or doesn't start, shows a toast with the app's
 * message, else "This shortcut isn't available". Long-press opens a menu of [menuActions]; with [onDragStart], moving
 * the finger after it drags like an [AppCell]'s. [dropCue] shows [DropMakeCue] as an [AppCell]'s does.
 */
@Composable
internal fun ShortcutCell(
    shortcut: Section.Shortcut,
    version: Int,
    menuActions: List<AppMenuAction>,
    iconDp: Int,
    showLabels: Boolean,
    themed: Boolean,
    onDragStart: ((PointerId, Offset) -> Unit)? = null,
    dropCue: Boolean = false,
) {
    val context = LocalContext.current
    val iconPx = with(LocalDensity.current) { iconDp.dp.roundToPx() }
    val system = LocalShortcutSystem.current
    val shortcutVersion = LocalShortcutVersion.current
    // Null until loaded, and without a system: drawn enabled, without an icon.
    val look by produceState<ShortcutLook?>(null, system, shortcut.key, version, shortcutVersion, iconPx, themed) {
        value = system?.let { withContext(Dispatchers.IO) { it.load(shortcut, iconPx, themed) } }
    }
    val enabled = look?.enabled ?: true
    var menuOpen by remember { mutableStateOf(false) }
    val watch = remember { CellDrag() }
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val onClick = {
        if (system != null && (!enabled || !system.start(shortcut))) {
            val message = look?.disabledMessage ?: context.getString(R.string.shortcut_unavailable)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    Box {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .then(
                    if (onDragStart == null) {
                        Modifier
                    } else {
                        Modifier.pointerInput(Unit) {
                            dragAfterLongPress(watch) { pointer, center ->
                                menuOpen = false
                                currentOnDragStart?.invoke(pointer, center)
                            }
                        }
                    },
                )
                .combinedClickable(onClick = onClick, onLongClick = {
                    watch.longPressed = true
                    menuOpen = true
                })
                .then(if (showLabels) Modifier else Modifier.semantics { contentDescription = shortcut.label })
                .then(look?.let { l -> Modifier.semantics { this[ShortcutEnabledKey] = l.enabled } } ?: Modifier)
                .alpha(if (enabled) 1f else DisabledAlpha)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box {
                DropMakeCue(dropCue, iconDp)
                look?.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(iconDp.dp).onPlaced { watch.icon = it }.testTag(AppIconTag).semantics { this[IconDrawnKey] = true }) }
                    ?: Spacer(Modifier.size(iconDp.dp).onPlaced { watch.icon = it }.testTag(AppIconTag))
            }
            if (showLabels) {
                Text(shortcut.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = labelStyle())
            }
        }
        LauncherMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            for (action in menuActions) {
                DropdownMenuItem(
                    text = { Text(action.label) },
                    leadingIcon = action.icon?.let { icon -> { Icon(icon, null) } },
                    onClick = {
                        menuOpen = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

/** Set on the cue an item shows while a dragged item held over it would drop onto it ([DropMakeCue], a folder's). */
internal const val DropCueTag = "dropCue"

/**
 * Behind an [iconDp] icon, the box's only other sized child, while [shown]: a rounded square [DropTileOutside] past
 * each side of it, `primaryContainer` with a 2 dp `primary` ring, growing in from its middle (the mockup's drop-make).
 */
@Composable
internal fun BoxScope.DropMakeCue(shown: Boolean, iconDp: Int) {
    val grow by animateFloatAsState(if (shown) 1f else 0f, label = "dropMakeCue")
    if (!shown && grow == 0f) return
    val shape = MaterialTheme.shapes.large
    Box(
        Modifier
            .matchParentSize()
            .requiredSize(iconDp.dp + DropTileOutside * 2)
            .graphicsLayer {
                scaleX = grow
                scaleY = grow
            }
            .background(MaterialTheme.colorScheme.primaryContainer, shape)
            .border(2.dp, MaterialTheme.colorScheme.primary, shape)
            .then(if (shown) Modifier.testTag(DropCueTag) else Modifier),
    )
}

/** How opaque a disabled shortcut is drawn. */
private const val DisabledAlpha = 0.38f

/** Whether app labels carry a shadow: on while the drawer shows the wallpaper behind them. */
internal val LocalLabelShadow = compositionLocalOf { false }

@Composable
internal fun labelStyle(): TextStyle {
    val style = MaterialTheme.typography.labelMedium
    return if (LocalLabelShadow.current) style.copy(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f)) else style
}

/**
 * The app store's tile among the private apps, laid out like an [AppCell]: the store's icon (a shopping cart on a
 * container while it can't be read) and, with [showLabels], its label. Not an app: no menu, no drag. A tap calls
 * [PrivateStore.open], or opens [PrivateStoreGuideSheet] (with [onSettings]) while the space has no store.
 */
@Composable
internal fun PrivateStoreCell(store: PrivateStore, iconDp: Int, showLabels: Boolean, themed: Boolean, onSettings: (() -> Unit)? = null) {
    var guide by remember { mutableStateOf(false) }
    if (guide) PrivateStoreGuideSheet(onSettings, onDismiss = { guide = false })
    val iconPx = with(LocalDensity.current) { iconDp.dp.roundToPx() }
    val icon = rememberPrivateStoreIcon(store.packageName, iconPx, themed)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = if (store.present) store.open else { { guide = true } })
            .then(if (!showLabels) Modifier.semantics { contentDescription = store.label } else Modifier)
            .testTag(PrivateStoreTag)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val iconModifier = Modifier.size(iconDp.dp).testTag(AppIconTag)
        if (icon != null) {
            Image(icon.asImageBitmap(), contentDescription = null, modifier = iconModifier.semantics { this[IconDrawnKey] = true })
        } else {
            Box(iconModifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.ShoppingCart, null, Modifier.size((iconDp * 0.5f).dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        if (showLabels) {
            Text(store.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = labelStyle())
        }
    }
}

/** A guide step numbered [n]; the parts of [text] between backticks are commands, set in monospace without the backticks. */
private fun guideStep(n: Int, text: String): AnnotatedString = buildAnnotatedString {
    append("$n. ")
    text.split('`').forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(part) } else append(part)
    }
}

internal const val PrivateStoreGuideTag = "privateStoreGuide"
internal const val PrivateCopyCommandTag = "privateCopyCommand"

/**
 * The guide for a private space without an app store: how to get one in, with the commands selectable. With [copy] it
 * leads with the adb command that copies that app into the space. The filled button opens the system's settings:
 * [onSettings] (Private space settings) or, without it, the Security settings; either dismisses the sheet, as Close does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivateStoreGuideSheet(onSettings: (() -> Unit)?, onDismiss: () -> Unit, copy: PrivateCopy? = null) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.testTag(PrivateStoreGuideTag).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (copy == null) {
                Text(stringResource(R.string.private_store_guide_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.private_store_guide_body), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(stringResource(R.string.private_copy_title, copy.appLabel), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.private_copy_body), style = MaterialTheme.typography.bodyMedium)
                SelectionContainer {
                    Text(copy.command, Modifier.testTag(PrivateCopyCommandTag), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(R.string.private_copy_or_store), style = MaterialTheme.typography.bodyMedium)
            }
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(R.string.private_store_guide_step1, R.string.private_store_guide_step2, R.string.private_store_guide_step3).forEachIndexed { i, step ->
                        Text(guideStep(i + 1, stringResource(step)), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onDismiss) { Text(stringResource(R.string.private_store_guide_close)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    if (onSettings != null) onSettings() else openSecuritySettings(context)
                    onDismiss()
                }) {
                    Text(stringResource(if (onSettings != null) R.string.private_space_settings else R.string.private_store_guide_security))
                }
            }
        }
    }
}
