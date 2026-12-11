package com.paul.launcher

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.paul.launcher.ui.theme.groupShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext

private const val CATEGORY_COUNT = 6

/** From this width in dp the Drawers page and a drawer's page sit side by side (the expanded width class). */
private const val EXPANDED_WIDTH_DP = 840

/** The width of the Drawers list in the expanded layout, and the most the drawer's page takes. */
private val ListPane = 360.dp
private val DetailMax = 600.dp
private const val LIST = ""
internal const val DRAWERS_PAGE = "drawers"
internal const val APP_BOXES_PAGE = "appBoxes"
internal const val GROUPS_PAGE = "groups"
internal const val SEARCH_PAGE = "search"
private const val THEME_PAGE = "theme"
private const val BACKUP_PAGE = "backup"
private const val DRAWER_PREFIX = "drawer/"
private const val GROUP_PREFIX = "groups/"
private const val APP_BOX_PREFIX = "appBoxes/"
private const val SEARCH_PREFIX = "search/"
private const val WIDGET_PREFIX = "widgets/"
private const val SEARCH_WITH_PREFIX = "searchWith/"
private const val QUICK_RESULTS_PREFIX = "quickResults/"
private const val QUICK_RESULTS_APPS_PREFIX = "quickResultsApps/"

/** The route of drawer [drawerId]'s page, for [SettingsScreen]'s openPage. */
internal fun drawerPage(drawerId: String): String = DRAWER_PREFIX + drawerId

/** The route of app box [boxId]'s page, for [SettingsScreen]'s openPage. */
internal fun boxPage(boxId: String): String = APP_BOX_PREFIX + boxId

/** The route of drawer [drawerId]'s search bar page, for [SettingsScreen]'s openPage. */
internal fun searchPage(drawerId: String): String = SEARCH_PREFIX + drawerId

/** The route of drawer [drawerId]'s Search with page, for [SettingsScreen]'s openPage. */
internal fun searchWithPage(drawerId: String): String = SEARCH_WITH_PREFIX + drawerId

/** The route of drawer [drawerId]'s Quick results page, for [SettingsScreen]'s openPage. */
internal fun quickResultsPage(drawerId: String): String = QUICK_RESULTS_PREFIX + drawerId

/** The route of drawer [drawerId]'s Shortcut apps page, for [SettingsScreen]'s openPage. */
internal fun quickResultsAppsPage(drawerId: String): String = QUICK_RESULTS_APPS_PREFIX + drawerId

/** The route of the Appearance page of the placed widget [appWidgetId], for [SettingsScreen]'s openPage. */
internal fun widgetPage(appWidgetId: Int): String = WIDGET_PREFIX + appWidgetId

/** The route of group [groupId]'s page, for [SettingsScreen]'s openPage. */
internal fun groupPage(groupId: String): String = GROUP_PREFIX + groupId

/** The page above [page]: the Drawers page for a drawer's, the Groups page for a group's, the App boxes page for a box's, the Search page for a search bar's, a search bar's page for its Search with and Quick results pages, a Quick results page for its Shortcut apps page, else the category list (a widget's too). */
private fun parentOf(page: String): String = when {
    page.startsWith(DRAWER_PREFIX) -> DRAWERS_PAGE
    page.startsWith(GROUP_PREFIX) -> GROUPS_PAGE
    page.startsWith(APP_BOX_PREFIX) -> APP_BOXES_PAGE
    page.startsWith(SEARCH_WITH_PREFIX) -> searchPage(page.removePrefix(SEARCH_WITH_PREFIX))
    page.startsWith(QUICK_RESULTS_APPS_PREFIX) -> quickResultsPage(page.removePrefix(QUICK_RESULTS_APPS_PREFIX))
    page.startsWith(QUICK_RESULTS_PREFIX) -> searchPage(page.removePrefix(QUICK_RESULTS_PREFIX))
    page.startsWith(SEARCH_PREFIX) -> SEARCH_PAGE
    else -> LIST
}

/** How deep [page] sits: 0 for the list, 1 for a category, 2 for a drawer, group or box inside one, 3 for a search bar's Search with or Quick results page, 4 for a Quick results page's Shortcut apps page. */
private fun pageDepth(page: String): Int = when {
    page == LIST -> 0
    page.startsWith(QUICK_RESULTS_APPS_PREFIX) -> 4
    parentOf(page) == LIST -> 1
    page.startsWith(SEARCH_WITH_PREFIX) || page.startsWith(QUICK_RESULTS_PREFIX) -> 3
    else -> 2
}

/** Whether [route] names a page of [SettingsScreen]: the list, a category, or a drawer, group or box with an id. */
private fun isPage(route: String): Boolean =
    route in setOf(LIST, DRAWERS_PAGE, APP_BOXES_PAGE, GROUPS_PAGE, SEARCH_PAGE, THEME_PAGE, BACKUP_PAGE) ||
        listOf(DRAWER_PREFIX, GROUP_PREFIX, APP_BOX_PREFIX, SEARCH_PREFIX, WIDGET_PREFIX, SEARCH_WITH_PREFIX, QUICK_RESULTS_APPS_PREFIX, QUICK_RESULTS_PREFIX).any { route.startsWith(it) && route.length > it.length }

/** A page on [SettingsScreen]'s back stack; [fromLauncher] marks a page the launcher asked for, which Back leaves for the launcher. */
private data class StackEntry(val route: String, val fromLauncher: Boolean = false)

/** Whether the launcher can ask for [route]: a page of the screen other than the category list. */
private fun isRequestable(route: String): Boolean = route != LIST && isPage(route)

/** The back stack for Settings opened on [route]: the category list with [route] on top as a launcher page; just the list for null or an unknown route. */
private fun stackFor(route: String?): List<StackEntry> =
    listOf(StackEntry(LIST)) + listOfNotNull(route?.takeIf(::isRequestable)?.let { StackEntry(it, fromLauncher = true) })

// The launcher marks are saved with the routes, so a launcher page stays one through a recreation.
private val StackSaver = listSaver<List<StackEntry>, Any>(
    save = { stack -> stack.flatMap { listOf(it.route, it.fromLauncher) } },
    restore = { saved -> saved.chunked(2).map { (route, fromLauncher) -> StackEntry(route as String, fromLauncher as Boolean) } },
)

/**
 * Full-screen launcher settings: a list of categories (Drawers, App boxes, Groups, Search, Theme, Backup), each opening a page of its own,
 * and the drawers opening the drawer page. Stateless: every change goes out through [onSettingsChange]. The edit
 * layout buttons call [onEditLayout] with the drawer's id, and are hidden while it is null. Pages open over each other as
 * a back stack, so Back returns to the page the owner came from, and [onBack] runs only for Back on the category list.
 * The launcher's page requests are detours: route [openPage] ([drawerPage], [boxPage], [groupPage] or a category's
 * constant) opens over the category list, and each route from [pageRequests] over the page the owner left open. Back
 * on such a page pops it and calls [onReturnToLauncher]; the page stays drawn until the activity stops, so the
 * leaving window never shows the page under it. Private space is named
 * among the groups only while [privateSpace] exists; [onPrivateSpaceLocked] locks or unlocks it, and [onPrivateSpaceSettings] opens the system's settings for it.
 */
@Composable
internal fun SettingsScreen(
    settings: LauncherSettings,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onEditLayout: ((String) -> Unit)? = null,
    openPage: String? = null,
    pageRequests: Flow<String> = emptyFlow(),
    onReturnToLauncher: () -> Unit = {},
    hasWorkProfile: Boolean = false,
    installed: Set<String>? = null,
    apps: List<AppEntry> = emptyList(),
    shortcuts: List<IndexedShortcut> = emptyList(),
    privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
    onPrivateSpaceLocked: (Boolean) -> Unit = {},
    onPrivateSpaceSettings: (() -> Unit)? = null,
    context: Context = LocalContext.current,
    batteryUnrestricted: () -> Boolean = { ignoresBatteryOptimizations(context) },
    onRequestUnrestrictedBattery: () -> Unit = { requestUnrestrictedBattery(context) },
) {
    var stack by rememberSaveable(stateSaver = StackSaver) { mutableStateOf(stackFor(openPage)) }
    // The launcher page Back just popped, still drawn while the window leaves for the launcher; the activity's stop drops it.
    var leaving by remember { mutableStateOf<String?>(null) }
    // A stack set from outside the owner's taps (a launcher request, a return to the launcher) shows without the slide.
    var quietStack by remember { mutableStateOf<List<StackEntry>?>(null) }
    val page = leaving ?: stack.last().route
    // Shadows the parameter, which only seeds the stack above.
    val openPage: (String) -> Unit = { if (it != stack.last().route) stack = stack + StackEntry(it) }
    // Back on the top page: a launcher page goes back to the launcher, any other to the page under it.
    val pop: () -> Unit = {
        val top = stack.last()
        stack = stack.dropLast(1)
        if (top.fromLauncher) {
            leaving = top.route
            quietStack = stack
            onReturnToLauncher()
        }
    }
    // On the wide Drawers page picking a drawer swaps the selected one (a launcher page stays one) instead of opening over it.
    val selectDrawer: (String) -> Unit = { route ->
        val top = stack.last()
        stack = if (top.route.startsWith(DRAWER_PREFIX)) stack.dropLast(1) + top.copy(route = route) else stack + StackEntry(route)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { leaving = null }
    LaunchedEffect(pageRequests) {
        pageRequests.collect { route ->
            if (!isRequestable(route)) return@collect
            // A request for the page on top marks it rather than opening it twice.
            stack = (if (stack.last().route == route) stack.dropLast(1) else stack) + StackEntry(route, fromLauncher = true)
            quietStack = stack
            leaving = null
        }
    }
    val screen = currentScreenDp()
    // The drawer page follows a back swipe (F17); the other pages just pop. `progress` and `edge` feed the drawer page's graphicsLayer.
    val progress = remember { Animatable(0f) }
    var edge by remember { mutableStateOf(BackEventCompat.EDGE_LEFT) }
    // The page being swiped: only it takes the swipe's shape, so the next page to open is never drawn shrunk.
    var swipedPage by remember { mutableStateOf<String?>(null) }
    val compactDrawerPage = page.startsWith(DRAWER_PREFIX) && screen.width < EXPANDED_WIDTH_DP
    PredictiveBackHandler(enabled = stack.size > 1) { events ->
        if (!compactDrawerPage) {
            events.collect { }
            pop()
            return@PredictiveBackHandler
        }
        swipedPage = page
        progress.snapTo(0f)
        try {
            events.collect { progress.snapTo(it.progress); edge = it.swipeEdge }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { progress.animateTo(0f, spring()) }
            throw e
        }
        // Committed: pop; the page leaves at the swipe's size over the usual slide and fade.
        pop()
    }
    // A page opening (the stack grows) clears the swipe at once; a pop keeps it for the page still leaving.
    var stackSize by remember { mutableIntStateOf(stack.size) }
    LaunchedEffect(stack.size) {
        if (stack.size > stackSize) {
            progress.snapTo(0f)
            swipedPage = null
        }
        stackSize = stack.size
    }
    AnimatedContent(
        targetState = page,
        // On a wide screen picking another drawer changes only the detail pane, so the list doesn't animate.
        contentKey = { if (screen.width >= EXPANDED_WIDTH_DP && it.startsWith(DRAWER_PREFIX)) DRAWERS_PAGE else it },
        transitionSpec = {
            if (stack === quietStack) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val dir = if (pageDepth(targetState) > pageDepth(initialState)) 1 else -1
                (slideInHorizontally(tween(250)) { dir * it / 6 } + fadeIn(tween(250))) togetherWith
                    (slideOutHorizontally(tween(250)) { -dir * it / 6 } + fadeOut(tween(250)))
            }
        },
        label = "settingsPage",
    ) { p ->
        // Only the page on top goes back: a page still leaving (its stale-route effect, a second tap) mustn't pop the one under it.
        val back = { if (stack.last().route == p) pop() }
        when {
            screen.width >= EXPANDED_WIDTH_DP && (p == DRAWERS_PAGE || p.startsWith(DRAWER_PREFIX)) -> {
                val selected = p.removePrefix(DRAWER_PREFIX).takeIf { p.startsWith(DRAWER_PREFIX) }
                Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    DrawersPage(
                        settings,
                        onOpen = { id -> selectDrawer(drawerPage(id)) },
                        onAdd = { name ->
                            val (columns, rows) = autoGridSize(screen)
                            val next = settings.addDrawer(name, columns, rows)
                            onSettingsChange(next)
                            selectDrawer(drawerPage(next.drawers.last().id))
                        },
                        // The list's arrow leaves Drawers in one tap; only the detail pane's Back clears the selection.
                        onBack = {
                            if (stack.last().route == p) {
                                // Decide from the top entry first: a drawer the owner opened from a launcher-requested page goes back there.
                                if (stack.last().fromLauncher) pop() else {
                                    stack = stack.dropLastWhile { it.route.startsWith(DRAWER_PREFIX) && !it.fromLauncher }
                                    if (stack.last().route == DRAWERS_PAGE) pop()
                                }
                            }
                        },
                        modifier = Modifier.width(ListPane),
                        selected = selected,
                        addAsRow = true,
                    )
                    if (selected != null) {
                        DrawerEditor(
                            settings, selected, onSettingsChange,
                            // Back clears the selection instead of leaving the page.
                            onBack = back,
                            modifier = Modifier.weight(1f, fill = false).widthIn(max = DetailMax),
                            onEditLayout = onEditLayout, installed = installed, hasWorkProfile = hasWorkProfile,
                            apps = apps, hasPrivateSpace = privateSpace.exists, onOpenPage = openPage,
                        )
                    }
                }
            }
            p == DRAWERS_PAGE -> DrawersPage(
                settings,
                onOpen = { openPage(drawerPage(it)) },
                onAdd = { name ->
                    val (columns, rows) = autoGridSize(screen)
                    val next = settings.addDrawer(name, columns, rows)
                    onSettingsChange(next)
                    openPage(drawerPage(next.drawers.last().id))
                },
                onBack = back,
                modifier = modifier,
            )
            p == APP_BOXES_PAGE || p.startsWith(APP_BOX_PREFIX) -> AppBoxesPage(
                settings,
                hasWorkProfile,
                privateSpace.exists,
                onSettingsChange,
                back,
                modifier,
                openBox = p.removePrefix(APP_BOX_PREFIX).takeIf { p.startsWith(APP_BOX_PREFIX) },
                onOpenBox = { if (it == null) back() else openPage(boxPage(it)) },
                installed = installed,
                apps = apps,
                onOpenPage = openPage,
            )
            p == GROUPS_PAGE || p.startsWith(GROUP_PREFIX) -> GroupsPage(
                settings,
                hasWorkProfile,
                onSettingsChange,
                back,
                modifier,
                privateSpace,
                onPrivateSpaceLocked,
                onPrivateSpaceSettings,
                batteryUnrestricted = batteryUnrestricted,
                onRequestUnrestrictedBattery = onRequestUnrestrictedBattery,
                apps = apps,
                openGroup = p.removePrefix(GROUP_PREFIX).takeIf { p.startsWith(GROUP_PREFIX) },
                onOpenGroup = { if (it == null) back() else openPage(groupPage(it)) },
            )
            p == SEARCH_PAGE -> SearchBarsPage(settings, openPage, back, modifier)
            p.startsWith(SEARCH_WITH_PREFIX) -> SearchWithPage(settings, p.removePrefix(SEARCH_WITH_PREFIX), onSettingsChange, back, modifier)
            p.startsWith(QUICK_RESULTS_APPS_PREFIX) -> QuickResultsAppsPage(settings, p.removePrefix(QUICK_RESULTS_APPS_PREFIX), apps, shortcuts, onSettingsChange, back, modifier)
            p.startsWith(QUICK_RESULTS_PREFIX) -> QuickResultsPage(settings, p.removePrefix(QUICK_RESULTS_PREFIX), onSettingsChange, back, modifier, onOpenPage = openPage)
            p.startsWith(SEARCH_PREFIX) -> SearchPage(settings, p.removePrefix(SEARCH_PREFIX), onSettingsChange, back, modifier, onOpenPage = openPage)
            p.startsWith(WIDGET_PREFIX) -> WidgetAppearancePage(settings, p.removePrefix(WIDGET_PREFIX).toIntOrNull(), onSettingsChange, back, modifier)
            p == THEME_PAGE -> ThemePage(settings, onSettingsChange, back, modifier)
            p == BACKUP_PAGE -> BackupPage(settings, onSettingsChange, back, modifier)
            p.startsWith(DRAWER_PREFIX) -> DrawerEditor(
                settings,
                p.removePrefix(DRAWER_PREFIX),
                onSettingsChange,
                onBack = back,
                modifier = modifier.predictiveBackShape({ if (p == swipedPage) progress.value else 0f }, { edge }, 28.dp),
                onEditLayout = onEditLayout,
                installed = installed,
                hasWorkProfile = hasWorkProfile,
                apps = apps,
                hasPrivateSpace = privateSpace.exists,
                onOpenPage = openPage,
            )
            else -> CategoryList(settings, hasWorkProfile, privateSpace.exists, openPage, onBack, modifier)
        }
    }
}

/** The page's scale while a back swipe is at [progress] (0 to 1): down to 90%. */
internal fun predictiveBackScale(progress: Float): Float = 1f - 0.1f * progress.coerceIn(0f, 1f)

/** The page's slide in dp at [progress]: up to 8 dp toward the swipe's [edge] (left edge: negative). */
internal fun predictiveBackSlide(progress: Float, edge: Int): Float =
    8f * progress.coerceIn(0f, 1f) * (if (edge == BackEventCompat.EDGE_RIGHT) 1f else -1f)

/** Scales, slides and rounds the corners of the page by the back swipe's progress; read in the layer, so a frame doesn't recompose the page. */
private fun Modifier.predictiveBackShape(progress: () -> Float, edge: () -> Int, corner: Dp): Modifier =
    graphicsLayer {
        val p = progress()
        val scale = predictiveBackScale(p)
        scaleX = scale
        scaleY = scale
        translationX = predictiveBackSlide(p, edge()).dp.toPx()
        shape = RoundedCornerShape(corner.toPx() * p.coerceIn(0f, 1f))
        clip = p > 0f
    }

/** The back arrow, [title] (with [titleExtra] beside it) and a scrolling column for a settings page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    titleExtra: (@Composable () -> Unit)? = null,
    floatingAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The bar leaves as the list scrolls (enterAlways) and the list runs under the bars; a 90% strip keeps the status bar legible.
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val statusBar = WindowInsets.statusBars
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .imePadding()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        ) {
            val appBarHeight = 64.dp
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                    .padding(top = with(LocalDensity.current) { statusBar.getTop(this).toDp() } + appBarHeight),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                content()
                Box(Modifier.navigationBarsPadding().height(if (floatingAction != null) 88.dp else 24.dp))
            }
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(title, Modifier.semantics { heading() })
                        titleExtra?.invoke()
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                ),
                scrollBehavior = scrollBehavior,
            )
            if (floatingAction != null) {
                Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp)) { floatingAction() }
            }
        }
    }
}

@Composable
private fun CategoryList(
    settings: LauncherSettings,
    hasWorkProfile: Boolean,
    hasPrivateSpace: Boolean,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    SettingsPage("", onBack, modifier) {
        Text(
            stringResource(R.string.settings_title),
            Modifier.padding(top = 32.dp, bottom = 16.dp),
            style = MaterialTheme.typography.displaySmall,
        )
        val colors = MaterialTheme.colorScheme
        val groups = settings.groups
            .filter { (hasWorkProfile || it.id != WORK_ID) && (hasPrivateSpace || it.id != PRIVATE_ID) }
            .joinToString(", ") { it.name }
        SettingsGroup {
            CategoryRow(
                0, stringResource(R.string.category_drawers), drawersSummary(settings),
                colors.secondaryContainer, colors.onSecondaryContainer, { Icon(painterResource(R.drawable.ic_drawer), null) },
            ) { onOpen(DRAWERS_PAGE) }
            CategoryRow(
                1, stringResource(R.string.category_app_boxes), appBoxesSummary(settings),
                colors.tertiaryContainer, colors.onTertiaryContainer, { Icon(painterResource(R.drawable.ic_app_box), null) },
            ) { onOpen(APP_BOXES_PAGE) }
            CategoryRow(
                2, stringResource(R.string.category_groups), groups,
                colors.primaryContainer, colors.onPrimaryContainer, { Icon(Icons.Filled.Person, null) },
            ) { onOpen(GROUPS_PAGE) }
            CategoryRow(
                3, stringResource(R.string.category_search), searchBarsSummary(settings),
                colors.primaryContainer, colors.onPrimaryContainer, { Icon(Icons.Filled.Search, null) },
            ) { onOpen(SEARCH_PAGE) }
            CategoryRow(
                4, stringResource(R.string.category_theme), themeSummary(settings),
                colors.tertiaryContainer, colors.onTertiaryContainer, { Icon(painterResource(R.drawable.ic_palette), null) },
            ) { onOpen(THEME_PAGE) }
            CategoryRow(
                5, stringResource(R.string.category_backup), stringResource(R.string.summary_backup),
                colors.secondaryContainer, colors.onSecondaryContainer, { Icon(painterResource(R.drawable.ic_backup), null) },
            ) { onOpen(BACKUP_PAGE) }
        }
    }
}

/** Row [index] of the six categories: a tonal 48 dp icon square, the [title] and its [summary]. */
@Composable
private fun CategoryRow(
    index: Int,
    title: String,
    summary: String,
    iconContainer: Color,
    iconColor: Color,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    SettingsRow(
        headline = title,
        supporting = summary,
        shape = groupShape(index, CATEGORY_COUNT),
        leading = {
            Box(Modifier.size(48.dp).background(iconContainer, MaterialTheme.shapes.large), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides iconColor, content = icon)
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun drawersSummary(settings: LauncherSettings): String =
    stringResource(R.string.summary_drawers, settings.drawers.joinToString(", ") { it.name })

@Composable
private fun themeSummary(settings: LauncherSettings): String {
    val mode = stringResource(
        when (settings.themeMode) {
            ThemeMode.System -> R.string.theme_follow_system
            ThemeMode.Light -> R.string.theme_light
            ThemeMode.Dark -> R.string.theme_dark
        },
    )
    val parts = listOfNotNull(
        mode,
        stringResource(R.string.theme_wallpaper_colours).takeIf { settings.wallpaperColors },
        stringResource(R.string.theme_themed_icons).takeIf { settings.themedIcons },
    )
    return parts.joinToString(stringResource(R.string.summary_separator))
}

@Composable
private fun DrawersPage(
    settings: LauncherSettings,
    onOpen: (String) -> Unit,
    onAdd: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
    selected: String? = null,
    addAsRow: Boolean = false,
) {
    val defaultName = stringResource(R.string.drawers_default_name, settings.drawers.size)
    val addDescription = stringResource(R.string.drawers_add)
    SettingsPage(
        stringResource(R.string.category_drawers),
        onBack,
        modifier,
        // The expanded list ends with an Add drawer row instead.
        floatingAction = if (addAsRow) null else ({
            ExtendedFloatingActionButton(
                onClick = { onAdd(defaultName) },
                icon = { Icon(Icons.Filled.Add, null) },
                // The button hides its own text from the semantics.
                text = { Text(addDescription) },
                modifier = Modifier.semantics { contentDescription = addDescription },
            )
        }),
    ) {
        Text(stringResource(R.string.drawers_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
        SettingsGroup {
            settings.drawers.forEachIndexed { i, drawer -> DrawerRow(settings, drawer, i, drawer.id == selected) { onOpen(drawer.id) } }
        }
        if (addAsRow) {
            SettingsGroup {
                SettingsRow(
                    headline = addDescription,
                    modifier = Modifier.semantics { contentDescription = addDescription },
                    leading = { Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Add, null) } },
                    onClick = { onAdd(defaultName) },
                )
            }
        }
    }
}

@Composable
private fun DrawerRow(settings: LauncherSettings, drawer: DrawerConfig, index: Int, selected: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.drawer_open, drawer.name)
    SettingsRow(
        headline = drawer.name,
        modifier = Modifier.semantics { contentDescription = description },
        leading = { DrawerPreview(drawer.inAppCells(), PREVIEW_COLUMNS, Modifier.size(40.dp, 56.dp), maxRows = 4) },
        trailing = when {
            drawer.id == HOME_ID -> ({ HomeIcon() })
            !isReachable(settings, drawer.id) -> ({
                Icon(Icons.Filled.Info, stringResource(R.string.drawer_not_reachable), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            })
            else -> null
        },
        shape = groupShape(index, settings.drawers.size),
        onClick = onClick,
        selected = selected,
    )
}

@Composable
internal fun HomeIcon() {
    Icon(Icons.Filled.Home, stringResource(R.string.drawer_home_badge), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
}

/** The arrow of swipe [gesture], pointing the way the finger moves. */
@Composable
internal fun GestureArrow(gesture: Gesture, modifier: Modifier = Modifier) {
    val turn = when (gesture.slide) {
        Gesture.SwipeUp -> 0f
        Gesture.SwipeRight -> 90f
        Gesture.SwipeDown -> 180f
        else -> 270f // SwipeLeft
    }
    val icon = when (gesture) {
        Gesture.PinchIn -> R.drawable.ic_pinch_in
        Gesture.PinchOut -> R.drawable.ic_pinch_out
        Gesture.TwoFingerUp, Gesture.TwoFingerDown, Gesture.TwoFingerLeft, Gesture.TwoFingerRight -> R.drawable.ic_two_finger_up
        Gesture.SwipeTwiceUp, Gesture.SwipeTwiceDown, Gesture.SwipeTwiceLeft, Gesture.SwipeTwiceRight -> R.drawable.ic_swipe_twice_up
        else -> R.drawable.ic_arrow_up
    }
    val pinch = gesture == Gesture.PinchIn || gesture == Gesture.PinchOut
    Icon(painterResource(icon), null, modifier.size(18.dp).rotate(if (pinch) 0f else turn))
}

/** The columns the drawer previews draw. */
private const val PREVIEW_COLUMNS = 4

/** [this] as the previews draw it, an app a cell: each widget as many app widths and heights ([appUnits]) as its units span, rounded up. */
private fun DrawerConfig.inAppCells(): DrawerConfig {
    val (width, height) = appUnits(grid)
    return copy(
        items = items.map {
            if (it.section is Section.Widget) it.copy(width = (it.width + width - 1) / width, height = (it.height + height - 1) / height) else it
        },
    )
}
