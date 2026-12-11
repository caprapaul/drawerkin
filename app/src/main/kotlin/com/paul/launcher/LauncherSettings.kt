package com.paul.launcher

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import kotlin.math.roundToInt

/** How many app columns a drawer's grid had before version 7; [count] is null for Auto, which fit as many 88 dp columns as there was room. */
private enum class GridColumns(val count: Int?) { Auto(null), Four(4), Five(5), Six(6) }

/** How many rows a drawer's grid had before version 7; [count] is null for Auto, which fit as many app rows as there was room. */
private enum class GridRows(val count: Int?) { Auto(null), Four(4), Five(5), Six(6), Seven(7), Eight(8) }

/** The web search engines; [template] holds `%s` where the query goes, and [label] and [template] are null for Custom, which uses the owner's own URL. */
enum class SearchEngine(val label: String?, val template: String?) {
    Google("Google", "https://www.google.com/search?q=%s"),
    DuckDuckGo("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    Bing("Bing", "https://www.bing.com/search?q=%s"),
    Custom(null, null),
}

/** Whether [url] is an http(s) address with a host and a `%s` for the query. */
fun isValidSearchUrl(url: String): Boolean {
    val u = url.trim()
    if (!u.startsWith("http://", ignoreCase = true) && !u.startsWith("https://", ignoreCase = true)) return false
    if ("%s" !in u) return false
    return searchUrlHost(u) != null
}

internal fun searchUrlHost(url: String): String? =
    try { URI(url.replace("%s", "q")).host?.takeIf { it.isNotEmpty() } } catch (_: java.net.URISyntaxException) { null }

enum class IconSize(val dp: Int) { Small(40), Medium(48), Large(56) }

/** The swipes, then two-finger swipes, swiping twice and pinching; each can lead to a drawer or run an action. */
enum class Gesture {
    SwipeUp, SwipeDown, SwipeLeft, SwipeRight,
    TwoFingerUp, TwoFingerDown, TwoFingerLeft, TwoFingerRight,
    SwipeTwiceUp, SwipeTwiceDown, SwipeTwiceLeft, SwipeTwiceRight,
    PinchIn, PinchOut,
}

/** The gesture that undoes this one within its family: Up and Down, Left and Right, pinch in and out. */
val Gesture.opposite: Gesture
    get() = when (this) {
        Gesture.SwipeUp -> Gesture.SwipeDown
        Gesture.SwipeDown -> Gesture.SwipeUp
        Gesture.SwipeLeft -> Gesture.SwipeRight
        Gesture.SwipeRight -> Gesture.SwipeLeft
        Gesture.TwoFingerUp -> Gesture.TwoFingerDown
        Gesture.TwoFingerDown -> Gesture.TwoFingerUp
        Gesture.TwoFingerLeft -> Gesture.TwoFingerRight
        Gesture.TwoFingerRight -> Gesture.TwoFingerLeft
        Gesture.SwipeTwiceUp -> Gesture.SwipeTwiceDown
        Gesture.SwipeTwiceDown -> Gesture.SwipeTwiceUp
        Gesture.SwipeTwiceLeft -> Gesture.SwipeTwiceRight
        Gesture.SwipeTwiceRight -> Gesture.SwipeTwiceLeft
        Gesture.PinchIn -> Gesture.PinchOut
        Gesture.PinchOut -> Gesture.PinchIn
    }

/** The one-finger swipe a drawer opened by this gesture slides in by: the same direction, or up for a pinch. */
val Gesture.slide: Gesture
    get() = when (this) {
        Gesture.SwipeUp, Gesture.TwoFingerUp, Gesture.SwipeTwiceUp, Gesture.PinchIn, Gesture.PinchOut -> Gesture.SwipeUp
        Gesture.SwipeDown, Gesture.TwoFingerDown, Gesture.SwipeTwiceDown -> Gesture.SwipeDown
        Gesture.SwipeLeft, Gesture.TwoFingerLeft, Gesture.SwipeTwiceLeft -> Gesture.SwipeLeft
        Gesture.SwipeRight, Gesture.TwoFingerRight, Gesture.SwipeTwiceRight -> Gesture.SwipeRight
    }

/** Whether this is one of the swipe-twice gestures, which only exist where the single swipe of that direction does nothing. */
val Gesture.isSwipeTwice: Boolean
    get() = this == Gesture.SwipeTwiceUp || this == Gesture.SwipeTwiceDown || this == Gesture.SwipeTwiceLeft || this == Gesture.SwipeTwiceRight

enum class ThemeMode { System, Light, Dark }

/** What a swipe or double-tap on a drawer can run instead of leading to another drawer. */
sealed interface GestureAction {
    /** Opens the notification shade. */
    data object Notifications : GestureAction

    /** Opens the shade fully expanded, on the quick settings. */
    data object QuickSettings : GestureAction

    /** Launches app [key] ([AppEntry.key]). */
    data class OpenApp(val key: String) : GestureAction
}

sealed interface DrawerBackground {
    data object Theme : DrawerBackground
    data object Wallpaper : DrawerBackground
    data object DimmedWallpaper : DrawerBackground
    data class Solid(val argb: Int) : DrawerBackground
}

sealed interface Section {
    data object Search : Section

    /** App box [boxId] ([LauncherSettings.appBoxes]) placed like a widget; never a docked one. */
    data class AppBox(val boxId: String) : Section

    /** A pinned app ([AppEntry.key]), [appUnits] of its drawer's grid. */
    data class App(val key: String) : Section

    /** A widget; its size is its [GridItem]'s. */
    data class Widget(val appWidgetId: Int) : Section

    /**
     * A shortcut another app pinned (a site, a contact, a route), as big as an app ([appUnits]). [label] is its short
     * label when it was pinned; [profile] is null in the launcher's own profile, else that profile's user serial.
     */
    data class Shortcut(val packageName: String, val shortcutId: String, val label: String, val profile: Long? = null) : Section

    /** The search bar's providers (engine and targets), placed like a widget; only in a drawer's search screen layout, never in its items. */
    data object SearchWith : Section

    /** The calculator, shortcut and settings result lines, placed like a widget; only in a drawer's search screen layout, never in its items. */
    data object QuickResults : Section
}

/** What tells pinned shortcuts apart: their app, id and profile, not their saved label. */
data class ShortcutKey(val packageName: String, val shortcutId: String, val profile: Long?)

val Section.Shortcut.key: ShortcutKey get() = ShortcutKey(packageName, shortcutId, profile)

/** Whether [this] and [other] are the same item, which a drawer holds at most once unless it is a widget: shortcuts by [key]. */
internal fun Section.sameAs(other: Section): Boolean =
    if (this is Section.Shortcut && other is Section.Shortcut) key == other.key else this == other

/** How a drawer shows its apps: their icon size and whether they show their labels, which set the units each spans ([appUnits]). */
data class DrawerGrid(
    val iconSize: IconSize = IconSize.Medium,
    val showLabels: Boolean = true,
)

/**
 * One drawer. [gestures] maps a swipe on this drawer to the id of the drawer it leads to, never this one, and
 * [actions] a swipe to the action it runs instead; no swipe is in both. [doubleTap] is the action a double-tap runs.
 * [searchTap] is the id of the drawer this drawer's search pill opens, never this one; null stays on this drawer.
 * [search] is the web search engine and targets of this drawer's search bar.
 * Each of [items] has its own cell and size; Search, each app box and each app appear at most once, widgets may repeat.
 * A drawer has two layouts: Normal ([items]) and Searching ([keyboard]: the keyboard is up or anything is typed).
 * [keyboard] is the search screen, shown while the keyboard is up or the query isn't blank: the items it shows plus
 * search-only entries that match none (see [searchOnlyItems]): one [Section.SearchWith], one [Section.QuickResults] and
 * app boxes no item holds, once per box. Each entry has its own cell and size, and it always holds Search; null when the
 * drawer has none. An entry matches an item by section, the nth of equal ones by the nth entry.
 */
data class DrawerConfig(
    val id: String,
    val name: String,
    val gestures: Map<Gesture, String>,
    val background: DrawerBackground,
    val items: List<GridItem>,
    val grid: DrawerGrid = DrawerGrid(),
    val actions: Map<Gesture, GestureAction> = emptyMap(),
    val doubleTap: GestureAction? = null,
    val searchTap: String? = null,
    val search: SearchConfig = SearchConfig(),
    val keyboard: List<GridItem>? = null,
)

/** The [keyboard] entry of each of [items] by index, null for one the keyboard layout leaves out; stale entries match none. */
internal fun DrawerConfig.keyboardMatches(): List<GridItem?> {
    val entries = keyboard.orEmpty()
    return matchEntries(items, entries).map { it?.let { i -> entries[i] } }
}

/** For each of [items] the index in [entries] of its entry: the nth item of a section gets the nth entry of it. */
private fun matchEntries(items: List<GridItem>, entries: List<GridItem>): List<Int?> {
    val bySection = entries.indices.groupBy { entries[it].section }
    val seen = mutableMapOf<Section, Int>()
    return items.map { item -> bySection[item.section]?.getOrNull(seen.merge(item.section, 1, Int::plus)!! - 1) }
}

/** Each of [items] paired with its [keyboard] entry, or null when the keyboard layout leaves it out. */
fun DrawerConfig.keyboardPairs(): List<Pair<GridItem, GridItem?>> = items.zip(keyboardMatches())

/** SearchWith and QuickResults, which no drawer item ever is. */
private fun Section.isSearchOnly(): Boolean = this == Section.SearchWith || this == Section.QuickResults

/**
 * Whether a [keyboard] entry of [section] matches no item of the drawer: SearchWith, QuickResults, or an app box none of
 * [items] holds.
 */
private fun DrawerConfig.isOwn(section: Section): Boolean =
    section.isSearchOnly() || (section is Section.AppBox && items.none { it.section == section })

/**
 * The search screen's entries that match no item in layout order: the [Section.SearchWith] and [Section.QuickResults]
 * entries and the app boxes no item holds; empty without a layout.
 */
fun DrawerConfig.searchOnlyItems(): List<GridItem> = keyboard.orEmpty().filter { isOwn(it.section) }

/**
 * [DrawerConfig] with [entries] as its [keyboard] layout: the ones matching an item, plus the first entry of each own
 * section (see [isOwn]), in their order; null without Search.
 */
private fun DrawerConfig.withKeyboard(entries: List<GridItem>?): DrawerConfig {
    val kept = entries?.let { e ->
        val own = e.indices.filter { isOwn(e[it].section) }.distinctBy { e[it].section }
        (matchEntries(items, e).filterNotNull() + own).sorted().map { e[it] }
    }?.takeIf { k -> k.any { it.section == Section.Search } }
    return copy(keyboard = kept)
}

/** [DrawerConfig] keeping the items [keep] accepts by index, and their keyboard entries. */
internal fun DrawerConfig.keepingItems(keep: (Int, GridItem) -> Boolean): DrawerConfig {
    val kept = items.indices.filter { keep(it, items[it]) }
    val matches = matchEntries(items, keyboard.orEmpty())
    val keyboardEntries = keyboard?.let { k -> (kept.mapNotNull { matches[it] } + k.indices.filter { isOwn(k[it].section) }).sorted().map { k[it] } }
    return copy(items = kept.map { items[it] }).withKeyboard(keyboardEntries)
}

/** [DrawerConfig] without box [boxId]: its item and its search-only entry. */
internal fun DrawerConfig.withoutBox(boxId: String): DrawerConfig {
    val section = Section.AppBox(boxId)
    val d = keepingItems { _, it -> it.section != section }
    return d.copy(keyboard = d.keyboard?.filter { it.section != section })
}

/** Whether [this] drawer holds box [boxId] in its items or on its Searching layout. */
internal fun DrawerConfig.holdsBox(boxId: String): Boolean {
    val section = Section.AppBox(boxId)
    return items.any { it.section == section } || keyboard.orEmpty().any { it.section == section }
}

/** Saves [keyboard] as drawer [drawerId]'s keyboard layout (see [DrawerConfig.keyboard]); entries matching no item are dropped. */
fun LauncherSettings.setKeyboardLayout(drawerId: String, keyboard: List<GridItem>?): LauncherSettings =
    updateDrawer(drawerId) { it.withKeyboard(keyboard) }

/**
 * Gives entry [index] of drawer [drawerId]'s Normal layout ([DrawerConfig.items]) or, when [searching], Searching
 * layout ([DrawerConfig.keyboard]) keyboard [rule] (null for the default, [effectiveRules]) and [minRows] (kept on an app box
 * from 1, else null). Unchanged for an entry that isn't there and a rule not [offeredRules] for its
 * section.
 */
fun LauncherSettings.setKeyboardRule(drawerId: String, searching: Boolean, index: Int, rule: KeyboardRule?, minRows: Int?): LauncherSettings {
    val set = { entries: List<GridItem> ->
        val e = entries.getOrNull(index)
        if (e == null || (rule != null && rule !in offeredRules(e.section))) {
            entries
        } else {
            entries.toMutableList().also { it[index] = e.copy(keyboardRule = rule, minRows = minRows?.takeIf { n -> n >= 1 && e.section is Section.AppBox }) }
        }
    }
    return updateDrawer(drawerId) { d -> if (searching) d.copy(keyboard = d.keyboard?.let(set)) else d.copy(items = set(d.items)) }
}

/** False for a swipe-twice [gesture] whose one-finger swipe of the same direction does something on this drawer. */
fun DrawerConfig.canUse(gesture: Gesture): Boolean = !gesture.isSwipeTwice || gesture.slide !in swipes

/** The swipes that do something on this drawer: lead to a drawer or run an action. */
val DrawerConfig.swipes: Set<Gesture> get() = gestures.keys + actions.keys

/** A screen's size in dp, which the drawers' unit grids are counted for. */
data class ScreenDp(val width: Int, val height: Int)

/** The screen settings are resolved for where none is known: a common phone's. */
val DEFAULT_SCREEN = ScreenDp(411, 860)

/**
 * Everything the owner can set. The [HOME_ID] drawer is always first in [drawers], the built-in [ALL_APPS_BOX_ID] box
 * first in [appBoxes]. [hidePrivateSpaceWhenLocked] leaves Private space out of the lists while the private space is locked.
 * [pauseWorkOnLock] pauses the work apps when the phone locks. [askBiometricsForWork] asks for the phone's biometrics or
 * screen lock before work apps turn on (API 30+).
 */
data class LauncherSettings(
    val drawers: List<DrawerConfig> = defaultDrawers(DEFAULT_SCREEN),
    val themeMode: ThemeMode = ThemeMode.System,
    val wallpaperColors: Boolean = true,
    val themedIcons: Boolean = false,
    val groups: List<AppGroup> = DEFAULT_GROUPS,
    val hidePrivateSpaceWhenLocked: Boolean = false,
    val pauseWorkOnLock: Boolean = false,
    val askBiometricsForWork: Boolean = false,
    val appBoxes: List<AppBox> = defaultAppBoxes(DEFAULT_SCREEN),
    val widgetLooks: Map<Int, ItemLook> = emptyMap(),
)

/** The look of widget [id], the default when none is stored. */
fun LauncherSettings.widgetLook(id: Int): ItemLook = widgetLooks[id] ?: ItemLook()

/** These settings with widget [id] looking as [look]. */
fun LauncherSettings.setWidgetLook(id: Int, look: ItemLook): LauncherSettings = copy(widgetLooks = widgetLooks + (id to look))

private fun SearchConfig.searchTemplate(): String? =
    if (engine == SearchEngine.Custom) customUrl.trim().takeIf { isValidSearchUrl(it) } else engine.template

/** The search address for [query] on the chosen engine, or null when [query] is blank or Custom has no valid URL. */
fun SearchConfig.webSearchUrl(query: String): String? {
    if (query.isBlank()) return null
    val template = searchTemplate() ?: return null
    return fillSearchUrl(template, query)
}

/** [template] with every `%s` replaced by [query], URL-encoded with spaces as `%20`. */
internal fun fillSearchUrl(template: String, query: String): String =
    template.replace("%s", URLEncoder.encode(query, "UTF-8").replace("+", "%20"))

private fun SearchConfig.keywordTaken(keyword: String, exceptId: String?): Boolean =
    keyword.isNotEmpty() && targets.any { it.id != exceptId && it.keyword.equals(keyword, ignoreCase = true) }

private fun SearchConfig.targetFieldsOk(name: String, url: String, keyword: String, exceptId: String?): Boolean =
    name.isNotBlank() && isValidSearchUrl(url) && isValidKeyword(keyword) && !keywordTaken(keyword, exceptId)

/** Appends an enabled own target; ignored when the name is blank, the url or keyword is invalid or the keyword is taken. */
fun SearchConfig.addSearchTarget(name: String, url: String, keyword: String): SearchConfig {
    if (!targetFieldsOk(name, url, keyword, null)) return this
    return copy(targets = targets + SearchTarget("custom-${java.util.UUID.randomUUID()}", name.trim(), url.trim(), keyword))
}

/** Edits target [id]; ignored on the same grounds as [addSearchTarget]. */
fun SearchConfig.updateSearchTarget(id: String, name: String, url: String, keyword: String): SearchConfig {
    if (targets.none { it.id == id } || !targetFieldsOk(name, url, keyword, id)) return this
    return copy(targets = targets.map { if (it.id == id) it.copy(name = name.trim(), url = url.trim(), keyword = keyword) else it })
}

/** Removes an own target; built-ins stay. */
fun SearchConfig.removeSearchTarget(id: String): SearchConfig =
    copy(targets = targets.filterNot { it.id == id && !it.builtIn })

/** Moves target [id] by [by] places, clamped to the list's ends. */
fun SearchConfig.moveSearchTarget(id: String, by: Int): SearchConfig {
    val from = targets.indexOfFirst { it.id == id }
    if (from < 0) return this
    val to = (from + by).coerceIn(0, targets.lastIndex)
    if (to == from) return this
    val list = targets.toMutableList()
    list.add(to, list.removeAt(from))
    return copy(targets = list)
}

fun SearchConfig.setSearchTargetEnabled(id: String, enabled: Boolean): SearchConfig =
    copy(targets = targets.map { if (it.id == id) it.copy(enabled = enabled) else it })

/** The engine's name: its label, a valid custom URL's host without `www.`, else null. */
fun SearchConfig.searchEngineName(): String? =
    engine.label ?: searchTemplate()?.let { searchUrlHost(it)?.removePrefix("www.") }

/** Drawer [drawerId]'s search bar config, or the defaults for an unknown drawer. */
fun LauncherSettings.searchOf(drawerId: String): SearchConfig = drawers.firstOrNull { it.id == drawerId }?.search ?: SearchConfig()

/** Changes drawer [drawerId]'s search bar config; ignored for an unknown drawer. */
fun LauncherSettings.updateSearch(drawerId: String, change: (SearchConfig) -> SearchConfig): LauncherSettings =
    updateDrawer(drawerId) { it.copy(search = change(it.search)) }

/** Gives drawer [toDrawerId] a copy of drawer [fromDrawerId]'s search bar config; ignored for the same or an unknown drawer. */
fun LauncherSettings.copySearch(fromDrawerId: String, toDrawerId: String): LauncherSettings {
    if (fromDrawerId == toDrawerId) return this
    val from = drawers.firstOrNull { it.id == fromDrawerId } ?: return this
    return updateDrawer(toDrawerId) { it.copy(search = from.search) }
}

/** The drawers holding a Search item, in [LauncherSettings.drawers] order: one per search bar. */
fun LauncherSettings.searchBars(): List<DrawerConfig> = drawers.filter { d -> d.items.any { it.section == Section.Search } }

fun LauncherSettings.setHidePrivateSpaceWhenLocked(hide: Boolean): LauncherSettings = copy(hidePrivateSpaceWhenLocked = hide)

fun LauncherSettings.setPauseWorkOnLock(on: Boolean): LauncherSettings = copy(pauseWorkOnLock = on)
fun LauncherSettings.setAskBiometricsForWork(on: Boolean): LauncherSettings = copy(askBiometricsForWork = on)

/** The home screen's drawer: it can't be removed and stays first. */
const val HOME_ID = "home"

val DEFAULT_HOME = DrawerConfig(
    HOME_ID, "Home", mapOf(Gesture.SwipeUp to "apps"), DrawerBackground.Theme, emptyList(),
)

/** The Apps drawer for [screen]: Search across its top [SEARCH_MIN_UNITS] rows and All apps down to the last row of its grid. */
fun defaultApps(screen: ScreenDp): DrawerConfig {
    val (columns, rows) = autoGridSize(screen)
    return DrawerConfig("apps", "Apps", mapOf(Gesture.SwipeDown to HOME_ID), DrawerBackground.Theme, searchAndAllApps(columns, rows))
}

val DEFAULT_DRAWER = defaultApps(DEFAULT_SCREEN)

/** Home and Apps as a fresh install gets them on [screen]. */
fun defaultDrawers(screen: ScreenDp): List<DrawerConfig> = listOf(DEFAULT_HOME, defaultApps(screen))

/** The boxes of a fresh install on [screen]: the built-in one, with as many rows of its look as fit its place in [defaultApps] (at most [MAX_BOX_ROWS]). */
fun defaultAppBoxes(screen: ScreenDp): List<AppBox> {
    val height = defaultApps(screen).items.first { it.section == ALL_APPS_ITEM }.height
    return listOf(ALL_APPS_BOX.let { it.copy(rows = it.rowsFitting(height * GRID_UNIT_DP.toDouble(), it.tabsStripDp).coerceAtMost(MAX_BOX_ROWS)) })
}

/** The settings of a fresh install on [screen]. */
fun defaultSettings(screen: ScreenDp): LauncherSettings = LauncherSettings(drawers = defaultDrawers(screen), appBoxes = defaultAppBoxes(screen))

/** Search across the top [searchHeight] rows of a grid [columns] by [rows], and All apps across every row below it. */
private fun searchAndAllApps(columns: Int, rows: Int, searchHeight: Int = SEARCH_MIN_UNITS): List<GridItem> = listOf(
    GridItem(Section.Search, 0, 0, columns, searchHeight),
    GridItem(ALL_APPS_ITEM, 0, searchHeight, columns, (rows - searchHeight).coerceAtLeast(1)),
)

/** The side in dp of the square unit a drawer's grid counts in, before it is stretched to fill the drawer. */
const val GRID_UNIT_DP = 16

/** How tall Search is in units when added, and the least it is. */
const val SEARCH_MIN_UNITS = 4

/** The height in dp of one app-grid row: AppCell's padding, icon and label line. */
fun rowHeightDp(iconSize: IconSize, showLabels: Boolean): Int = 8 + iconSize.dp + (if (showLabels) 4 + 16 else 0) + 8

fun rowHeightDp(grid: DrawerGrid): Int = rowHeightDp(grid.iconSize, grid.showLabels)

/** The whole units [dp] takes, rounded up. */
internal fun unitsFor(dp: Int): Int = (dp + GRID_UNIT_DP - 1) / GRID_UNIT_DP

/**
 * The units an app or shortcut spans, width by height: its icon and 40 dp across, and its [rowHeightDp] down, each
 * rounded up to whole units.
 */
fun appUnits(iconSize: IconSize, showLabels: Boolean): Pair<Int, Int> = unitsFor(iconSize.dp + 40) to unitsFor(rowHeightDp(iconSize, showLabels))

/** [appUnits] of a drawer's [grid]. */
fun appUnits(grid: DrawerGrid): Pair<Int, Int> = appUnits(grid.iconSize, grid.showLabels)

/** The unit columns and rows of a drawer area [widthDp] by [heightDp]: whole [GRID_UNIT_DP] units inside an 8 dp inset each side, at least 1 each. */
fun autoGridSize(widthDp: Int, heightDp: Int): Pair<Int, Int> =
    ((widthDp - 16) / GRID_UNIT_DP).coerceAtLeast(1) to ((heightDp - 16) / GRID_UNIT_DP).coerceAtLeast(1)

/** [autoGridSize] for [screen]. */
fun autoGridSize(screen: ScreenDp): Pair<Int, Int> = autoGridSize(screen.width, screen.height)

/** [this] in reading order of their cells: top to bottom, then left to right. */
fun List<GridItem>.inReadingOrder(): List<GridItem> = sortedWith(compareBy({ it.row }, { it.column }))

/** Drawer [drawerId]'s grid, or the default one when there is no such drawer. */
fun LauncherSettings.gridOf(drawerId: String): DrawerGrid = drawers.firstOrNull { it.id == drawerId }?.grid ?: DrawerGrid()

/** The height in dp of one app-grid row in drawer [drawerId]. */
fun LauncherSettings.rowHeightDp(drawerId: String): Int = rowHeightDp(gridOf(drawerId))

/**
 * Gives drawer [drawerId] [grid]. When that changes its [appUnits], each of its apps, shortcuts and folders, and their entries in
 * its keyboard layout, takes the new size at its own top-left, in order, moving what it covers as [placeAt] does in
 * its grid for [screen]; one outside the grid, or whose covered items fit nowhere, takes it where it is.
 */
fun LauncherSettings.setGrid(drawerId: String, grid: DrawerGrid, screen: ScreenDp = DEFAULT_SCREEN): LauncherSettings {
    val (width, height) = appUnits(grid)
    if (appUnits(gridOf(drawerId)) == width to height) return updateDrawer(drawerId) { it.copy(grid = grid) }
    val (columns, rows) = gridSizeOf(drawerId, screen)
    val resized = { items: List<GridItem> ->
        items.indices.fold(items) { list, i ->
            val item = list[i]
            if (item.section !is Section.App && item.section !is Section.Shortcut && !isFolder(item.section)) return@fold list
            val inside = item.column >= 0 && item.row >= 0 && item.column + item.width <= columns && item.row + item.height <= rows
            (if (inside) placeAt(list, i, Cell(item.column, item.row), width, height, columns, rows) else null)
                ?: list.toMutableList().also { it[i] = item.copy(width = width, height = height) }
        }
    }
    return updateDrawer(drawerId) { it.copy(grid = grid, items = resized(it.items), keyboard = it.keyboard?.let(resized)) }
}

/** The drawer [gesture] leads to from drawer [drawerId], or null. */
fun LauncherSettings.targetOf(drawerId: String, gesture: Gesture): String? =
    drawers.firstOrNull { it.id == drawerId }?.gestures?.get(gesture)

/** The first gesture (in [Gesture] order) on drawer [fromId] that leads to drawer [targetId], or null. */
fun LauncherSettings.gestureTo(fromId: String, targetId: String): Gesture? {
    val gestures = drawers.firstOrNull { it.id == fromId }?.gestures ?: return null
    return Gesture.entries.firstOrNull { gestures[it] == targetId }
}

/**
 * Makes [gesture] on drawer [drawerId] lead to [targetId] in place of any action on it, or to nothing when null; a
 * target that is the drawer itself or doesn't exist is ignored.
 */
fun LauncherSettings.setGesture(drawerId: String, gesture: Gesture, targetId: String?): LauncherSettings {
    if (targetId != null && (targetId == drawerId || drawers.none { it.id == targetId })) return this
    return updateDrawer(drawerId) { d ->
        if (targetId == null) d.copy(gestures = d.gestures - gesture)
        else if (!d.canUse(gesture)) d
        else d.withoutTwiceOf(gesture).let { it.copy(gestures = it.gestures + (gesture to targetId), actions = it.actions - gesture) }
    }
}

/** The action [gesture] runs on drawer [drawerId], or null. */
fun LauncherSettings.actionOf(drawerId: String, gesture: Gesture): GestureAction? =
    drawers.firstOrNull { it.id == drawerId }?.actions?.get(gesture)

/** Makes [gesture] on drawer [drawerId] run [action] in place of leading to a drawer, or nothing when null. */
fun LauncherSettings.setGestureAction(drawerId: String, gesture: Gesture, action: GestureAction?): LauncherSettings =
    updateDrawer(drawerId) { d ->
        if (action == null) d.copy(actions = d.actions - gesture)
        else if (!d.canUse(gesture)) d
        else d.withoutTwiceOf(gesture).let { it.copy(actions = it.actions + (gesture to action), gestures = it.gestures - gesture) }
    }

/** This drawer without the swipe-twice gesture of the direction of one-finger swipe [gesture]; unchanged for any other gesture. */
private fun DrawerConfig.withoutTwiceOf(gesture: Gesture): DrawerConfig {
    val twice = Gesture.entries.firstOrNull { it.isSwipeTwice && it.slide == gesture && it != gesture } ?: return this
    return copy(gestures = gestures - twice, actions = actions - twice)
}

/**
 * Makes the search pill of drawer [drawerId] open drawer [targetId], or stay on it when null; a target that is the
 * drawer itself or doesn't exist is ignored.
 */
fun LauncherSettings.setSearchTap(drawerId: String, targetId: String?): LauncherSettings {
    if (targetId != null && (targetId == drawerId || drawers.none { it.id == targetId })) return this
    return updateDrawer(drawerId) { it.copy(searchTap = targetId) }
}

/** Makes a double-tap on drawer [drawerId] run [action], or nothing when null. */
fun LauncherSettings.setDoubleTap(drawerId: String, action: GestureAction?): LauncherSettings =
    updateDrawer(drawerId) { it.copy(doubleTap = action) }

/**
 * Adds a drawer called [name] with Home's grid, Search across its top [SEARCH_MIN_UNITS] rows and All apps across the
 * rest, for a grid [columns] by [rows].
 */
fun LauncherSettings.addDrawer(name: String, columns: Int, rows: Int): LauncherSettings {
    val next = (drawers.mapNotNull { Regex("d(\\d+)").matchEntire(it.id)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0) + 1
    val drawer = DrawerConfig(
        "d$next", name, emptyMap(), DrawerBackground.Theme,
        searchAndAllApps(columns.coerceAtLeast(1), rows.coerceAtLeast(SEARCH_MIN_UNITS + 1)), gridOf(HOME_ID),
    )
    return copy(drawers = drawers + drawer)
}

/** Removes drawer [drawerId] and every gesture and search tap leading to it; Home stays. */
fun LauncherSettings.removeDrawer(drawerId: String): LauncherSettings {
    if (drawerId == HOME_ID || drawers.none { it.id == drawerId }) return this
    return copy(
        drawers = drawers.filter { it.id != drawerId }.map { d ->
            val cleaned = if (drawerId in d.gestures.values) d.copy(gestures = d.gestures.filterValues { it != drawerId }) else d
            if (cleaned.searchTap == drawerId) cleaned.copy(searchTap = null) else cleaned
        },
    )
}

fun LauncherSettings.renameDrawer(drawerId: String, name: String): LauncherSettings =
    if (name.isBlank()) this else updateDrawer(drawerId) { it.copy(name = name) }

fun LauncherSettings.setBackground(drawerId: String, background: DrawerBackground): LauncherSettings =
    updateDrawer(drawerId) { it.copy(background = background) }

/**
 * [resolveGrid] of [items] as the drawer draws them, in reading order of their saved cells, each result at its item's
 * index (null for a hidden one, and for an app missing from [installed] or a shortcut of no app in it, which the drawer
 * leaves out; null [installed] leaves none out).
 */
internal fun resolvedInReadingOrder(items: List<GridItem>, columns: Int, rows: Int, installed: Set<String>? = null): List<GridItem?> {
    val packages = installed?.mapTo(HashSet()) { key -> parseAppKey(key).let { it.packageName to it.profile } }
    val order = items.indices
        .filter { i ->
            installed == null || when (val s = items[i].section) {
                is Section.App -> s.key in installed
                is Section.Shortcut -> (s.packageName to s.profile) in packages!!
                else -> true
            }
        }
        .sortedWith(compareBy({ items[it].row }, { items[it].column }))
    val placed = resolveGrid(order.map { items[it] }, columns, rows).placed
    val byIndex = arrayOfNulls<GridItem>(items.size)
    order.forEachIndexed { k, i -> byIndex[i] = placed[k] }
    return byIndex.toList()
}

/**
 * Adds [section] to drawer [drawerId], [width] units by [height] (at least 1 each, the width at most the drawer's
 * columns), in the first free cell of its grid resolved for [screen] ([gridSizeOf], [resolveGrid]: hidden
 * items take no cell, nor do apps missing from [installed], null for no filtering). When it doesn't fit at that size it
 * goes in smaller, down to [minWidth] by [minHeight] ([firstFreeFit]). Null when there is no room; unchanged when it isn't a widget and is there already,
 * and for a box that is unknown or docked.
 */
fun LauncherSettings.addSection(drawerId: String, section: Section, width: Int, height: Int, screen: ScreenDp = DEFAULT_SCREEN, installed: Set<String>? = null, minWidth: Int = width, minHeight: Int = height): LauncherSettings? {
    val d = drawers.firstOrNull { it.id == drawerId } ?: return this
    if (section.isSearchOnly()) return this
    if (section !is Section.Widget && d.items.any { it.section.sameAs(section) }) return this
    if (section is Section.AppBox && appBox(section.boxId)?.dock != null) return this
    if (section is Section.AppBox && appBox(section.boxId) == null) return this
    val (columns, rows) = gridSizeOf(drawerId, screen)
    val w = width.coerceIn(1, columns)
    val h = height.coerceAtLeast(1)
    val resolved = resolvedInReadingOrder(d.items, columns, rows, installed)
    val fit = firstFreeFit(resolved.filterNotNull(), columns, rows, w, h, minWidth, minHeight) ?: return null
    // Shown items keep their shown cells, so the new one can't push a relocated one out of the grid.
    val items = d.items.mapIndexed { i, item -> resolved[i]?.copy(width = item.width, height = item.height) ?: item }
    return updateDrawer(drawerId) { it.copy(items = items + GridItem(section, fit.cell.column, fit.cell.row, fit.width, fit.height)) }
}

/** Removes item [index] of drawer [drawerId]'s items. */
fun LauncherSettings.removeSection(drawerId: String, index: Int): LauncherSettings =
    updateDrawer(drawerId) { d -> d.keepingItems { i, _ -> i != index } }

/**
 * Adds app [key] to drawer [drawerId], its [appUnits], in its first free cell (see [addSection], null when there is
 * none), unless it is there already; a [privateApp] (one of the private space's) is never pinned.
 */
fun LauncherSettings.pinApp(
    drawerId: String,
    key: String,
    screen: ScreenDp = DEFAULT_SCREEN,
    installed: Set<String>? = null,
    privateApp: Boolean = false,
): LauncherSettings? = if (privateApp) this else appUnits(gridOf(drawerId)).let { (w, h) -> addSection(drawerId, Section.App(key), w, h, screen, installed) }

fun LauncherSettings.unpinApp(drawerId: String, key: String): LauncherSettings =
    updateDrawer(drawerId) { d -> d.keepingItems { _, it -> it.section != Section.App(key) } }

/**
 * Adds [shortcut] to drawer [drawerId] in its first free cell, as big as an app ([appUnits]; see [addSection], null
 * when there is none), unless the drawer holds it already.
 */
fun LauncherSettings.addShortcut(
    drawerId: String,
    shortcut: Section.Shortcut,
    screen: ScreenDp = DEFAULT_SCREEN,
    installed: Set<String>? = null,
): LauncherSettings? = appUnits(gridOf(drawerId)).let { (w, h) -> addSection(drawerId, shortcut, w, h, screen, installed) }

/** Removes shortcut [key] from drawer [drawerId]. */
fun LauncherSettings.removeShortcut(drawerId: String, key: ShortcutKey): LauncherSettings =
    updateDrawer(drawerId) { d -> d.keepingItems { _, it -> (it.section as? Section.Shortcut)?.key != key } }

/** The shortcuts some drawer or group holds, which the system keeps pinned for this launcher. */
fun LauncherSettings.heldShortcuts(): Set<ShortcutKey> =
    drawers.flatMap { d -> d.items.mapNotNull { (it.section as? Section.Shortcut)?.key } }.toSet() + groups.flatMap { g -> g.shortcuts.map { it.key } }

/** The app keys pinned in drawer [drawerId], in reading order. */
fun LauncherSettings.pinnedKeys(drawerId: String): List<String> =
    drawers.firstOrNull { it.id == drawerId }?.items?.inReadingOrder()?.mapNotNull { (it.section as? Section.App)?.key }.orEmpty()

/** The ids of the drawers holding app [key]. */
fun LauncherSettings.drawersHolding(key: String): List<String> =
    drawers.filter { d -> d.items.any { it.section == Section.App(key) } }.map { it.id }

/** Unpins app [key] from every drawer, for an app that was uninstalled. */
fun LauncherSettings.removeAppEverywhere(key: String): LauncherSettings {
    if (drawersHolding(key).isEmpty()) return this
    return copy(drawers = drawers.map { d -> d.keepingItems { _, it -> it.section != Section.App(key) } })
}

/** Sizes widget [appWidgetId] in drawer [drawerId] [rows] units tall and [cols] wide, at least one of each. */
fun LauncherSettings.setWidgetSize(drawerId: String, appWidgetId: Int, rows: Int, cols: Int): LauncherSettings =
    updateDrawer(drawerId) { d ->
        val width = cols.coerceAtLeast(1)
        val resized = { items: List<GridItem> ->
            items.map {
                val widget = it.section
                if (widget is Section.Widget && widget.appWidgetId == appWidgetId) it.copy(width = width, height = rows.coerceAtLeast(1)) else it
            }
        }
        d.copy(items = resized(d.items), keyboard = d.keyboard?.let(resized))
    }

fun LauncherSettings.widgetIds(): Set<Int> =
    drawers.flatMap { d -> d.items.mapNotNull { (it.section as? Section.Widget)?.appWidgetId } }.toSet()

private inline fun LauncherSettings.updateDrawer(drawerId: String, change: (DrawerConfig) -> DrawerConfig): LauncherSettings {
    if (drawers.none { it.id == drawerId }) return this
    return copy(drawers = drawers.map { if (it.id == drawerId) change(it) else it })
}

internal const val SETTINGS_VERSION = 7

fun LauncherSettings.toJson(): String = JSONObject()
    .put("v", SETTINGS_VERSION)
    .put("themeMode", themeMode.name)
    .put("wallpaperColors", wallpaperColors)
    .put("themedIcons", themedIcons)
    .put("drawers", JSONArray(drawers.map { it.toJson() }))
    .put("groups", JSONArray(groups.map { it.toJson() }))
    .put("hidePrivateSpaceWhenLocked", hidePrivateSpaceWhenLocked)
    .put("pauseWorkOnLock", pauseWorkOnLock)
    .put("askBiometricsForWork", askBiometricsForWork)
    .put("appBoxes", JSONArray(appBoxes.map { it.toJson() }))
    .put("widgetLooks", JSONArray(widgetIds().sorted().mapNotNull { id -> widgetLooks[id]?.let { JSONObject().put("appWidgetId", id).put("look", it.toJson()) } }))
    .toString()

private fun ItemLook.toJson(): JSONObject =
    JSONObject().put("showTitle", showTitle).put("style", style.name).put("opaque", opaque).put("scroll", scroll.name).put("snap", snap.name)

/** The look in [o]; a missing object, field or unknown name gets its default. */
private fun parseItemLook(o: JSONObject?): ItemLook {
    val d = ItemLook()
    return ItemLook(
        showTitle = o?.optBoolean("showTitle", d.showTitle) ?: d.showTitle,
        style = enumOrNull<AppBoxStyle>(o?.optString("style")) ?: d.style,
        opaque = o?.optBoolean("opaque", d.opaque) ?: d.opaque,
        scroll = enumOrNull<BoxScroll>(o?.optString("scroll")) ?: d.scroll,
        snap = enumOrNull<ScrollSnap>(o?.optString("snap")) ?: d.snap,
    )
}

/** The widget looks in [array], by appWidgetId; entries without an id are dropped. */
private fun parseWidgetLooks(array: JSONArray?): Map<Int, ItemLook> {
    val out = LinkedHashMap<Int, ItemLook>()
    for (i in 0 until (array?.length() ?: 0)) {
        val o = array?.optJSONObject(i)?.takeIf { it.has("appWidgetId") } ?: continue
        out[o.optInt("appWidgetId")] = parseItemLook(o.optJSONObject("look"))
    }
    return out
}

private fun SearchConfig.toJson(): JSONObject =
    JSONObject().put("engine", engine.name).put("customUrl", customUrl).put("targets", JSONArray(targets.map { it.toJson() }))
        .put("look", look.toJson()).put("withStyle", withStyle.name).put("quick", quick.toJson())
        .put("barLook", barLook.toJson()).put("withLook", withLook.toJson()).put("quickLook", quickLook.toJson())

private fun QuickResultsConfig.toJson(): JSONObject =
    JSONObject().put("calculator", calculator).put("shortcuts", shortcuts).put("settings", settings)
        .put("shortcutsOff", JSONArray(shortcutsOff.sorted()))

/** The quick results config in [o]; a missing object or key is on, a missing `shortcutsOff` or a non-string entry in it gives no app off. */
private fun parseQuickResults(o: JSONObject?): QuickResultsConfig =
    if (o == null) QuickResultsConfig() else QuickResultsConfig(
        calculator = o.optBoolean("calculator", true),
        shortcuts = o.optBoolean("shortcuts", true),
        settings = o.optBoolean("settings", true),
        shortcutsOff = o.optJSONArray("shortcutsOff")?.let { a ->
            (0 until a.length()).mapNotNull { (a.opt(it) as? String) }.toSet()
        } ?: emptySet(),
    )

private fun SearchLook.toJson(): JSONObject =
    JSONObject().apply { fill?.let { put("fill", it.name) } }.put("showIcon", showIcon).put("showHint", showHint)

/** The look in [o]; a missing object, field or unknown fill name gets its default. */
private fun parseSearchLook(o: JSONObject?): SearchLook =
    if (o == null) SearchLook() else SearchLook(
        fill = enumOrNull<SearchFill>(o.optString("fill")),
        showIcon = o.optBoolean("showIcon", true),
        showHint = o.optBoolean("showHint", true),
    )

/** The search config in [o] under the keys [engineKey], [urlKey] and [targetsKey]; a missing or unknown field gets its default. */
private fun parseSearchConfig(o: JSONObject?, engineKey: String, urlKey: String, targetsKey: String): SearchConfig {
    if (o == null) return SearchConfig()
    return SearchConfig(
        engine = enumOrNull<SearchEngine>(o.optString(engineKey)) ?: SearchEngine.Google,
        customUrl = o.optString(urlKey, ""),
        targets = parseSearchTargets(o.optJSONArray(targetsKey)),
        look = if (engineKey == "engine") parseSearchLook(o.optJSONObject("look")) else SearchLook(),
        withStyle = if (engineKey == "engine") enumOrNull<SearchWithStyle>(o.optString("withStyle")) ?: SearchWithStyle.Icons else SearchWithStyle.Icons,
        quick = if (engineKey == "engine") parseQuickResults(o.optJSONObject("quick")) else QuickResultsConfig(),
        barLook = if (engineKey == "engine") parseItemLook(o.optJSONObject("barLook")) else ItemLook(),
        withLook = if (engineKey == "engine") parseItemLook(o.optJSONObject("withLook")) else ItemLook(),
        quickLook = if (engineKey == "engine") parseItemLook(o.optJSONObject("quickLook")) else ItemLook(),
    )
}

private fun SearchTarget.toJson(): JSONObject =
    JSONObject().put("id", id).put("name", name).put("url", url).put("keyword", keyword).put("enabled", enabled)

/** The saved targets in order; entries without an id, with a blank name or an invalid url, or repeating an id are dropped, a bad or repeated keyword is blanked. */
private fun parseSearchTargets(array: JSONArray?): List<SearchTarget> {
    if (array == null) return defaultSearchTargets()
    val out = mutableListOf<SearchTarget>()
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        val id = o.optString("id", "")
        val name = o.optString("name", "").trim()
        val url = o.optString("url", "").trim()
        if (id.isEmpty() || name.isEmpty() || !isValidSearchUrl(url) || out.any { it.id == id }) continue
        val keyword = o.optString("keyword", "").let { k -> if (isValidKeyword(k) && out.none { it.keyword.isNotEmpty() && it.keyword.equals(k, ignoreCase = true) }) k else "" }
        out += SearchTarget(id, name, url, keyword, o.optBoolean("enabled", true))
    }
    return out
}

private fun AppBox.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("kind", kind.toJson())
    .put("look", JSONObject().put("style", look.style.name).put("showTitle", look.showTitle).put("iconSize", look.iconSize.name).put("showLabels", look.showLabels).put("columns", look.columns.name).put("scroll", look.scroll.name).put("opaque", look.opaque).put("snap", look.snap.name))
    .put("rows", rows)
    .put("dockOn", JSONArray(dockOn))
    .also { o -> dock?.let { o.put("dock", it.name) } }
    .also { o -> if (title.isNotBlank()) o.put("title", title) }

private fun AppBoxKind.toJson(): JSONObject = when (this) {
    is AppBoxKind.List -> JSONObject().put("type", "list").put("groups", JSONArray(groups)).put("tabs", showAsTabs).put("ordered", true)
        .also { o -> if (idleGroups.isNotEmpty()) o.put("idle", JSONArray(idleGroups)) }
    is AppBoxKind.FreeGrid -> JSONObject().put("type", "freeGrid")
        .put("cells", JSONObject().also { o -> cells.forEach { (key, cell) -> o.put(key, JSONArray(listOf(cell.column, cell.row))) } })
        .also { o -> groupId?.let { o.put("group", it) } }
    is AppBoxKind.Folder -> JSONObject().put("type", "folder").put("icon", icon.toJson()).put("ownsGroup", ownsGroup)
        .also { o -> groupId?.let { o.put("group", it) } }
}

/** A folder's icon as saved: `grid`, `stacked` or `item:<key>`. */
private fun FolderIcon.toJson(): String = when (this) {
    FolderIcon.Grid -> "grid"
    FolderIcon.Stacked -> "stacked"
    is FolderIcon.Item -> "item:$key"
}

/** The folder icon saved as [text] ([FolderIcon.toJson]); anything unreadable is [FolderIcon.Grid]. */
private fun parseFolderIcon(text: String): FolderIcon = when {
    text == "stacked" -> FolderIcon.Stacked
    text.startsWith("item:") && text.length > "item:".length -> FolderIcon.Item(text.removePrefix("item:"))
    else -> FolderIcon.Grid
}

private fun AppGroup.toJson(): JSONObject = JSONObject().put("id", id).put("name", name).also {
    val rule = dynamic
    if (rule != null) {
        it.put("dynamic", JSONObject().put("pick", rule.pickBy.name).put("show", rule.showBy.name).put("max", rule.max).put("sources", JSONArray(rule.sources)))
    } else if (!isSelfFillingGroup(id)) {
        it.put("apps", JSONArray(apps))
        if (shortcuts.isNotEmpty()) it.put("shortcuts", JSONArray(shortcuts.map { s -> s.toJson() }))
    }
}

private fun DrawerConfig.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("gestures", JSONObject().also { o -> gestures.forEach { (g, target) -> o.put(g.name, target) } })
    .put("background", background.toJson())
    .put("items", JSONArray(items.map { it.toJson() }))
    .also { o -> keyboard?.let { k -> o.put("keyboard", JSONArray(k.map { it.toJson() })) } }
    .put("grid", grid.toJson())
    .put("search", search.toJson())
    .also { o ->
        if (actions.isNotEmpty()) o.put("actions", JSONObject().also { a -> actions.forEach { (g, action) -> a.put(g.name, action.toJson()) } })
        doubleTap?.let { o.put("doubleTap", it.toJson()) }
        searchTap?.let { o.put("searchTap", it) }
    }

private fun GestureAction.toJson(): JSONObject = when (this) {
    GestureAction.Notifications -> JSONObject().put("type", "notifications")
    GestureAction.QuickSettings -> JSONObject().put("type", "quickSettings")
    is GestureAction.OpenApp -> JSONObject().put("type", "openApp").put("key", key)
}

private fun DrawerGrid.toJson(): JSONObject = JSONObject()
    .put("iconSize", iconSize.name)
    .put("showLabels", showLabels)

private fun DrawerBackground.toJson(): JSONObject = when (this) {
    DrawerBackground.Theme -> JSONObject().put("type", "theme")
    DrawerBackground.Wallpaper -> JSONObject().put("type", "wallpaper")
    DrawerBackground.DimmedWallpaper -> JSONObject().put("type", "dimmedWallpaper")
    is DrawerBackground.Solid -> JSONObject().put("type", "solid").put("argb", argb)
}

private fun GridItem.toJson(): JSONObject = section.toJson().put("col", column).put("row", row).put("w", width).put("h", height)
    .also { o ->
        keyboardRule?.let { o.put("kb", it.name) }
        minRows?.let { o.put("minRows", it) }
    }

internal fun Section.toJson(): JSONObject = when (this) {
    Section.Search -> JSONObject().put("type", "search")
    is Section.AppBox -> JSONObject().put("type", "appBox").put("box", boxId)
    is Section.App -> JSONObject().put("type", "app").put("key", key)
    is Section.Widget -> JSONObject().put("type", "widget").put("appWidgetId", appWidgetId)
    Section.SearchWith -> JSONObject().put("type", "searchWith")
    Section.QuickResults -> JSONObject().put("type", "quickResults")
    is Section.Shortcut -> JSONObject().put("type", "shortcut").put("package", packageName).put("id", shortcutId).put("label", label)
        .also { o -> profile?.let { o.put("profile", it) } }
}

/** The "v" of saved settings [json], or null when there are none or they don't parse. */
fun settingsVersion(json: String?): Int? {
    if (json.isNullOrBlank()) return null
    return try {
        JSONObject(json).optInt("v", -1)
    } catch (_: JSONException) {
        null
    }
}

/**
 * Whether [json] loads as what it holds: none at all, or a version this launcher reads that parses; not an unreadable
 * or newer file, which loads as the defaults.
 */
fun savedSettingsReadable(json: String?): Boolean =
    json.isNullOrBlank() || (settingsVersion(json) in 1..SETTINGS_VERSION && parseSettingsOrNull(json) != null)

/**
 * The settings saved as [json]. Versions 1 to 6 are read in the grids they were saved for, then moved onto the unit
 * grids of [screen] ([toUnits]). Versions 1 to 3 are migrated: each drawer's items keep the places the drawer packed
 * them in, saved cell by cell for its grid resolved for [screen]; versions 1 and 2 also put their one grid onto every
 * drawer, and in version 1 [pins] (the old home pins, in order) become Home's apps. Versions 1 to 4 start app boxes
 * fresh ([withLegacyBoxes]): All apps becomes the built-in box at the same cell and size, Tabs are dropped and each
 * drawer's list groups ignored. Versions 4 and 5 kept one search config for every bar, which each drawer gets. No
 * settings, or ones that can't be read, give the defaults with [pins] on Home.
 */
fun parseSettings(json: String?, pins: List<String> = emptyList(), screen: ScreenDp = DEFAULT_SCREEN): LauncherSettings =
    parseSettingsOrNull(json, pins, screen) ?: defaultsWithPins(pins, screen)

/** A fresh install's settings on [screen] with [pins] on Home, each its [appUnits]. */
private fun defaultsWithPins(pins: List<String>, screen: ScreenDp): LauncherSettings =
    defaultSettings(screen).let { it.pinnedOnHome(pins, it.gridSizeOf(HOME_ID, screen), appUnits(it.gridOf(HOME_ID))) }

/** Like [parseSettings], but null when [json] is present and can't be read, so a store never saves defaults over it. */
internal fun parseSettingsOrNull(json: String?, pins: List<String> = emptyList(), screen: ScreenDp = DEFAULT_SCREEN): LauncherSettings? {
    val fallback = defaultsWithPins(pins, screen)
    if (json.isNullOrBlank()) return fallback
    return try {
        val root = JSONObject(json)
        when (val version = root.optInt("v", -1)) {
            SETTINGS_VERSION -> parseV7(root, screen)
            in 1 until SETTINGS_VERSION -> {
                val grids = oldGrids(root, version)
                when (version) {
                    6 -> parseV6(root, screen)
                    5 -> parseV5(root, screen)
                    4 -> parseV4(root, screen).withLegacyBoxes()
                    3 -> parseV3(root, screen).withLegacyBoxes()
                    2 -> parseV2(root, screen).withLegacyBoxes()
                    else -> parseV1(root, pins, screen).withLegacyBoxes()
                }.toUnits(screen, grids)
            }
            else -> fallback
        }
    } catch (_: JSONException) {
        null
    }
}

/**
 * [pins] added after Home's items, the apps already there skipped, each [size] (width, height), and Home packed again
 * into a grid [grid] (columns, rows).
 */
private fun LauncherSettings.pinnedOnHome(pins: List<String>, grid: Pair<Int, Int>, size: Pair<Int, Int>): LauncherSettings {
    if (pins.isEmpty()) return this
    return copy(
        drawers = drawers.map { d ->
            if (d.id != HOME_ID) return@map d
            val apps = pins.distinct().filter { key -> d.items.none { it.section == Section.App(key) } }
            val items = d.items.inReadingOrder() + apps.map { GridItem(Section.App(it), 0, 0, size.first, size.second) }
            d.copy(items = packToCells(items, grid.first, grid.second))
        },
    )
}

/** A drawer's grid as saved before version 7: its Columns and Rows besides the icon size and labels [grid] keeps. */
private data class OldGrid(val columns: GridColumns = GridColumns.Auto, val rows: GridRows = GridRows.Auto, val grid: DrawerGrid = DrawerGrid()) {
    /**
     * Its columns and rows in a drawer area [widthDp] by [heightDp], counted as they were then: Auto fits as many 88 dp
     * columns and as many app rows as there is room for inside an 8 dp inset each side, at least 1 each.
     */
    fun size(widthDp: Int, heightDp: Int): Pair<Int, Int> =
        (columns.count ?: ((widthDp - 16) / 88).coerceAtLeast(1)) to (rows.count ?: ((heightDp - 16) / rowHeightDp(grid)).coerceAtLeast(1))

    /** [size] for [screen]. */
    fun size(screen: ScreenDp): Pair<Int, Int> = size(screen.width, screen.height)
}

/** Each drawer's grid by id as version [version] saved it in [root]: before version 3 the one at the top, for every drawer. */
private fun oldGrids(root: JSONObject, version: Int): (String) -> OldGrid {
    if (version < 3) return parseGrid(root).let { grid -> { grid } }
    val array = root.optJSONArray("drawers")
    val grids = mutableMapOf<String, OldGrid>()
    for (i in 0 until (array?.length() ?: 0)) {
        val o = array?.optJSONObject(i) ?: continue
        val id = o.optString("id").takeIf { it.isNotEmpty() } ?: continue
        grids.getOrPut(id) { parseGrid(o.optJSONObject("grid")) }
    }
    return { grids[it] ?: OldGrid() }
}

/** Home and Apps as a fresh install got them before version 7 on [screen], with [grid]: Search across the top row and All apps below. */
private fun oldDefaultDrawers(screen: ScreenDp, grid: OldGrid = OldGrid()): List<DrawerConfig> {
    val (columns, rows) = grid.size(screen)
    return listOf(DEFAULT_HOME.copy(grid = grid.grid), defaultApps(screen).copy(grid = grid.grid, items = searchAndAllApps(columns, rows, searchHeight = 1)))
}

/**
 * Settings read from before version 7, still in their old cells, moved onto the unit grids of [screen]. A drawer's
 * old grid is its [grids] Columns and Rows for the screen less its docks, each box docked its [AppBox.rows] (its old
 * dockRows) of its look, not rounded to units ([oldDockHeightDp]); its old column c becomes unit
 * round(c × old column width / [GRID_UNIT_DP]), and its old row r likewise, each item spanning its start to its end (at least 1). Apps and shortcuts then take [appUnits] at that
 * top-left, Search is at least [SEARCH_MIN_UNITS] tall and a box grows to its [AppBox.minUnits]; [resolveGrid] settles
 * the items in their saved order, and the keyboard layout likewise, one that fits nowhere keeping its unit cell. A
 * docked box's rows stay its dockRows; any other's are as many whole rows of its look as fit the old height of its
 * tallest placement less its title, gap and, for a tabbed list, the one row its tabs took; [DEFAULT_BOX_ROWS] when it
 * is on no drawer.
 */
private fun LauncherSettings.toUnits(screen: ScreenDp, grids: (String) -> OldGrid): LauncherSettings {
    // Each drawer's area inside its inset and docks, in dp, and its old columns and rows.
    val old = drawers.associate { d ->
        val docked = appBoxes.filter { it.dock != null && d.id in it.dockOn }.sumOf { it.oldDockHeightDp }
        val area = (screen.width - 16) to (screen.height - docked - 16)
        d.id to (area to grids(d.id).size(screen.width, screen.height - docked))
    }
    // Where old line [line] of [count] equal parts of [areaDp] falls, in whole units.
    val unit = { line: Int, areaDp: Int, count: Int -> (line.toDouble() * areaDp / (count * GRID_UNIT_DP)).roundToInt() }
    val boxes = appBoxes.map { box ->
        val section = Section.AppBox(box.id)
        val tallest = drawers.flatMap { d ->
            val (area, size) = old.getValue(d.id)
            d.items.filter { it.section == section }.map { it.height.toDouble() * area.second / size.second }
        }.maxOrNull()
        val rows = when {
            box.dock != null -> box.rows
            tallest == null -> DEFAULT_BOX_ROWS
            else -> box.rowsFitting(tallest, if (box.tabbed) rowHeightDp(box.look.iconSize, box.look.showLabels) else 0)
        }
        box.copy(rows = rows.coerceIn(1, MAX_BOX_ROWS))
    }
    val units = copy(appBoxes = boxes)
    return units.copy(
        drawers = drawers.map { d ->
            val (area, size) = old.getValue(d.id)
            val (columns, rows) = units.gridSizeOf(d.id, screen)
            val convert = { item: GridItem ->
                val column = unit(item.column, area.first, size.first)
                val row = unit(item.row, area.second, size.second)
                val width = (unit(item.column + item.width, area.first, size.first) - column).coerceAtLeast(1)
                val height = (unit(item.row + item.height, area.second, size.second) - row).coerceAtLeast(1)
                val (w, h) = when (val section = item.section) {
                    is Section.App, is Section.Shortcut -> appUnits(d.grid)
                    Section.Search -> width to maxOf(height, SEARCH_MIN_UNITS)
                    is Section.AppBox -> units.appBox(section.boxId)?.minUnits()?.let { (mw, mh) -> maxOf(width, mw) to maxOf(height, mh) } ?: (width to height)
                    is Section.Widget, Section.SearchWith, Section.QuickResults -> width to height
                }
                item.copy(column = column, row = row, width = w, height = h)
            }
            val settled = { items: List<GridItem> ->
                val cells = items.map(convert)
                resolveGrid(cells, columns, rows).placed.mapIndexed { i, placed -> placed ?: cells[i] }
            }
            d.copy(items = settled(d.items), keyboard = d.keyboard?.let(settled))
        },
    )
}

/**
 * How tall [this] docked before version 7, in dp, which its drawers' old grids left it: its rows (its old dockRows) of
 * its look, its title line when shown and a Card's gap, not rounded to units as [AppBox.dockHeightDp] is.
 */
private val AppBox.oldDockHeightDp: Int
    get() = rows * rowHeightDp(look.iconSize, look.showLabels) +
        (if (look.showTitle) BOX_TITLE_DP else 0) +
        (if (look.style == AppBoxStyle.Card) BOX_GAP_DP else 0)

/** [items] of a version 1 drawer, in their old order, saved cell by cell as its [grid] packed them on [screen]. */
private fun DrawerConfig.packed(screen: ScreenDp, grid: OldGrid): DrawerConfig {
    val (columns, rows) = grid.size(screen)
    return copy(items = packToCells(items, columns, rows))
}

/**
 * Settings from before app boxes with the built-in box only, its look the icon size and Show labels of the first
 * drawer holding All apps (else the default look), Bare, so the list looks as it did.
 */
private fun LauncherSettings.withLegacyBoxes(): LauncherSettings {
    val grid = drawers.firstOrNull { d -> d.items.any { it.section == ALL_APPS_ITEM } }?.grid
    val look = grid?.let { AppBoxLook(AppBoxStyle.Bare, it.iconSize, it.showLabels) } ?: AppBoxLook()
    return copy(appBoxes = listOf(ALL_APPS_BOX.copy(look = look)))
}

/** Version 4: [parseV5] without boxes, so only All apps, read as the built-in box, stays. */
private fun parseV4(root: JSONObject, screen: ScreenDp): LauncherSettings = parseV5(root, screen, boxes = listOf(ALL_APPS_BOX))

/**
 * Version 5: [parseV6]'s fields but one search config for all bars, at the top, which every drawer gets (the defaults
 * without one).
 */
private fun parseV5(root: JSONObject, screen: ScreenDp, boxes: List<AppBox>? = null): LauncherSettings {
    val search = parseSearchConfig(root, "searchEngine", "customSearchUrl", "searchTargets")
    return parseV6(root, screen, boxes).let { s -> s.copy(drawers = s.drawers.map { it.copy(search = search) }) }
}

/** Version 7: [parseV6]'s fields in units, each box's rows of apps shown as its rows. */
private fun parseV7(root: JSONObject, screen: ScreenDp): LauncherSettings = parseV6(root, screen, units = true)

/**
 * Version 6: [parseV4]'s fields, the app boxes, [boxes] in place of the saved ones when given, and each drawer's search
 * config. Items of an unknown or docked box are dropped. A box's docked rows are its rows, but in [units] (version 7)
 * its rows of apps shown, and a missing drawers list gives the defaults in those [units].
 */
private fun parseV6(root: JSONObject, screen: ScreenDp, boxes: List<AppBox>? = null, units: Boolean = false): LauncherSettings {
    val groups = parseGroups(root.optJSONArray("groups"))
    val drawers = if (root.has("drawers")) {
        parseDrawers(root.getJSONArray("drawers"), legacyGrid = null, withActions = true, units = units) { o, grid ->
            parseItems(o.optJSONArray("items"), appUnits(grid.grid).takeIf { units })
        }
    } else if (units) {
        defaultDrawers(screen)
    } else {
        oldDefaultDrawers(screen)
    }
    val appBoxes = boxes ?: parseAppBoxes(root.optJSONArray("appBoxes"), groups, drawers.map { it.id }.toSet(), units)
    val placeable = appBoxes.filter { it.dock == null }.map { it.id }.toSet()
    val unplaceable = { d: DrawerConfig -> (d.items + d.keyboard.orEmpty()).mapNotNull { (it.section as? Section.AppBox)?.boxId }.filter { it !in placeable }.toSet() }
    return parseTheme(root, drawers.map { d -> unplaceable(d).fold(d) { acc, id -> acc.withoutBox(id) } }).copy(
        groups = groups,
        hidePrivateSpaceWhenLocked = root.optBoolean("hidePrivateSpaceWhenLocked", false),
        pauseWorkOnLock = root.optBoolean("pauseWorkOnLock", false),
        askBiometricsForWork = root.optBoolean("askBiometricsForWork", false),
        appBoxes = appBoxes,
        widgetLooks = parseWidgetLooks(root.optJSONArray("widgetLooks")),
    )
}

/**
 * The boxes in [array]: unique ids, non-blank names, the built-in one first (recreated when missing, and always a list).
 * A list keeps its known [groups] ([DEFAULT_LIST_GROUPS] when none), a free grid its group when it can show it (never a dynamic one) and its
 * cells with columns and rows from 0, a folder its known group (owned only then), never a dock, a dock only the known
 * [drawerIds]; unreadable look fields get their defaults.
 * In [units] (version 7) a box's rows are its saved rows (1 to [MAX_BOX_ROWS]), else its docked rows (at least 1).
 */
private fun parseAppBoxes(array: JSONArray?, groups: List<AppGroup>, drawerIds: Set<String>, units: Boolean): List<AppBox> {
    val seen = mutableSetOf<String>()
    val parsed = mutableListOf<AppBox>()
    for (i in 0 until (array?.length() ?: 0)) {
        val o = array?.optJSONObject(i) ?: continue
        val id = o.optString("id").takeIf { it.isNotEmpty() } ?: continue
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: continue
        val kind = parseBoxKind(o.optJSONObject("kind"), groups) ?: continue
        if (!seen.add(id)) continue
        val look = o.optJSONObject("look")
        val defaults = AppBoxLook()
        val legacyTitled = look?.optString("style") == "TitledCard"
        val dockOn = o.optJSONArray("dockOn")
        val dock = enumOrNull<DockEdge>(o.optString("dock"))?.takeIf { kind !is AppBoxKind.Folder }
        parsed += AppBox(
            id = id,
            name = name,
            kind = if (id == ALL_APPS_BOX_ID && kind !is AppBoxKind.List) ALL_APPS_BOX.kind else kind,
            look = AppBoxLook(
                style = if (legacyTitled) AppBoxStyle.Card else enumOrNull<AppBoxStyle>(look?.optString("style")) ?: defaults.style,
                showTitle = legacyTitled || (look?.optBoolean("showTitle", defaults.showTitle) ?: defaults.showTitle),
                iconSize = enumOrNull<IconSize>(look?.optString("iconSize")) ?: defaults.iconSize,
                showLabels = look?.optBoolean("showLabels", defaults.showLabels) ?: defaults.showLabels,
                columns = enumOrNull<BoxColumns>(look?.optString("columns")) ?: defaults.columns,
                scroll = enumOrNull<BoxScroll>(look?.optString("scroll")) ?: defaults.scroll,
                opaque = look?.optBoolean("opaque", defaults.opaque) ?: defaults.opaque,
                snap = enumOrNull<ScrollSnap>(look?.optString("snap")) ?: defaults.snap,
            ),
            title = o.optString("title", ""),
            dock = dock,
            rows = if (units) o.optInt("rows", DEFAULT_BOX_ROWS).coerceIn(1, MAX_BOX_ROWS) else o.optInt("dockRows", 1).coerceAtLeast(1),
            dockOn = if (dock == null) emptyList() else (0 until (dockOn?.length() ?: 0)).mapNotNull { dockOn?.optString(it)?.takeIf { d -> d in drawerIds } }.distinct(),
        )
    }
    val builtIn = parsed.firstOrNull { it.id == ALL_APPS_BOX_ID } ?: ALL_APPS_BOX
    return listOf(builtIn) + parsed.filter { it.id != ALL_APPS_BOX_ID }
}

/**
 * The box kind in [o], or null for none or an unknown type. A list's groups and idle groups keep their saved order when
 * it is `ordered`; one saved before boxes had their own order (in tap order) takes [inOldShownOrder], as it showed then.
 */
private fun parseBoxKind(o: JSONObject?, groups: List<AppGroup>): AppBoxKind? = when (o?.optString("type")) {
    "list" -> {
        val groupIds = groups.map { it.id }.toSet()
        val array = o.optJSONArray("groups")
        val saved = (0 until (array?.length() ?: 0)).mapNotNull { array?.optString(it)?.takeIf { id -> id in groupIds } }.distinct()
        val idle = o.optJSONArray("idle")
        val savedIdle = (0 until (idle?.length() ?: 0)).mapNotNull { idle?.optString(it)?.takeIf { id -> id in groupIds } }.distinct()
        val ordered = o.optBoolean("ordered", false)
        val ids = if (ordered) saved else groups.inOldShownOrder(saved)
        val idleIds = if (ordered) savedIdle else groups.inOldShownOrder(savedIdle)
        AppBoxKind.List(ids.ifEmpty { DEFAULT_LIST_GROUPS }, o.optBoolean("tabs", false), idleIds)
    }
    "freeGrid" -> {
        val group = o.optString("group").takeIf { id -> id != HIDDEN_ID && id != PRIVATE_ID && groups.any { it.id == id && !it.isDynamic } }
        val saved = o.optJSONObject("cells")
        val cells = saved?.keys()?.asSequence()?.mapNotNull { key ->
            val at = saved.optJSONArray(key) ?: return@mapNotNull null
            val column = at.optInt(0, -1)
            val row = at.optInt(1, -1)
            if (key.isEmpty() || column < 0 || row < 0) null else key to Cell(column, row)
        }?.toMap().orEmpty()
        AppBoxKind.FreeGrid(group, cells)
    }
    "folder" -> {
        val group = o.optString("group").takeIf { id -> groups.any { it.id == id } }
        AppBoxKind.Folder(group, parseFolderIcon(o.optString("icon")), ownsGroup = group != null && o.optBoolean("ownsGroup", false))
    }
    else -> null
}

private fun parseV3(root: JSONObject, screen: ScreenDp): LauncherSettings {
    val drawers = if (root.has("drawers")) parseLegacyDrawers(root.getJSONArray("drawers"), legacyGrid = null, screen) else oldDefaultDrawers(screen)
    return parseTheme(root, drawers)
}

/** Version 2: one grid, at the top, for every drawer. */
private fun parseV2(root: JSONObject, screen: ScreenDp): LauncherSettings {
    val grid = parseGrid(root)
    val drawers = if (root.has("drawers")) {
        parseLegacyDrawers(root.getJSONArray("drawers"), grid, screen)
    } else {
        oldDefaultDrawers(screen, grid)
    }
    return parseTheme(root, drawers)
}

/** [drawers] with the theme settings in [root]. */
private fun parseTheme(root: JSONObject, drawers: List<DrawerConfig>): LauncherSettings {
    val defaults = LauncherSettings()
    return LauncherSettings(
        drawers = drawers,
        themeMode = enumOrNull<ThemeMode>(root.optString("themeMode")) ?: defaults.themeMode,
        wallpaperColors = root.optBoolean("wallpaperColors", defaults.wallpaperColors),
        themedIcons = root.optBoolean("themedIcons", defaults.themedIcons),
    )
}

internal inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? =
    enumValues<E>().firstOrNull { it.name == name }

/** The grid in [o], with the Columns and Rows saved before version 7; a missing or unreadable field gets its default. */
private fun parseGrid(o: JSONObject?): OldGrid {
    val defaults = OldGrid()
    if (o == null) return defaults
    return OldGrid(
        columns = enumOrNull<GridColumns>(o.optString("columns")) ?: defaults.columns,
        rows = enumOrNull<GridRows>(o.optString("rows")) ?: defaults.rows,
        grid = DrawerGrid(
            iconSize = enumOrNull<IconSize>(o.optString("iconSize")) ?: defaults.grid.iconSize,
            showLabels = o.optBoolean("showLabels", defaults.grid.showLabels),
        ),
    )
}

/**
 * Drawers with unique ids, Home first (added when missing), and only gestures leading to another drawer. Each
 * drawer has [legacyGrid], or without one the grid it was saved with, and the items [items] reads from it for that grid.
 * [withActions] reads its actions and keyboard layout too, but no action on a swipe that leads to a drawer; in [units]
 * (version 7) the layout's apps and shortcuts are the drawer's [appUnits].
 */
private fun parseDrawers(
    array: JSONArray,
    legacyGrid: OldGrid?,
    withActions: Boolean = false,
    units: Boolean = false,
    items: (JSONObject, OldGrid) -> List<GridItem>,
): List<DrawerConfig> {
    val seenIds = mutableSetOf<String>()
    val parsed = mutableListOf<DrawerConfig>()
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        val id = o.optString("id").takeIf { it.isNotEmpty() } ?: continue
        if (!seenIds.add(id)) continue
        val gestures = o.optJSONObject("gestures")
        val grid = legacyGrid ?: parseGrid(o.optJSONObject("grid"))
        parsed += DrawerConfig(
            id = id,
            name = o.optString("name").ifBlank { id },
            gestures = Gesture.entries.mapNotNull { g -> gestures?.optString(g.name)?.takeIf { it.isNotEmpty() }?.let { g to it } }.toMap(),
            background = parseBackground(o.optJSONObject("background")),
            items = items(o, grid),
            grid = grid.grid,
            actions = if (withActions) parseActions(o.optJSONObject("actions")) else emptyMap(),
            doubleTap = if (withActions) parseAction(o.optJSONObject("doubleTap")) else null,
            searchTap = o.optString("searchTap").takeIf { it.isNotEmpty() },
            search = parseSearchConfig(o.optJSONObject("search"), "engine", "customUrl", "targets"),
        ).let { d -> if (withActions && o.has("keyboard")) d.withKeyboard(parseItems(o.optJSONArray("keyboard"), appUnits(grid.grid).takeIf { units })) else d }
    }
    val home = parsed.firstOrNull { it.id == HOME_ID } ?: DEFAULT_HOME.copy(grid = legacyGrid?.grid ?: DrawerGrid())
    val drawers = listOf(home) + parsed.filter { it.id != HOME_ID }
    val ids = drawers.map { it.id }.toSet()
    return drawers.map { d ->
        val gestures = d.gestures.filterValues { it != d.id && it in ids }
        val cleaned = d.copy(
            gestures = gestures, actions = d.actions - gestures.keys,
            searchTap = d.searchTap?.takeIf { it != d.id && it in ids },
        )
        val twice = Gesture.entries.filter { it.isSwipeTwice && it.slide in cleaned.swipes }
        cleaned.copy(gestures = cleaned.gestures - twice.toSet(), actions = cleaned.actions - twice.toSet())
    }
}

/** The actions in [o] by swipe name; skips unknown swipes and actions. */
private fun parseActions(o: JSONObject?): Map<Gesture, GestureAction> =
    Gesture.entries.mapNotNull { g -> parseAction(o?.optJSONObject(g.name))?.let { g to it } }.toMap()

/** The action [o] saves, or null for none, an unknown type or an app without a key. */
private fun parseAction(o: JSONObject?): GestureAction? = when (o?.optString("type")) {
    "notifications" -> GestureAction.Notifications
    "quickSettings" -> GestureAction.QuickSettings
    "openApp" -> o.optString("key").takeIf { it.isNotBlank() }?.let { GestureAction.OpenApp(it) }
    else -> null
}

/** [parseDrawers] for versions 2 and 3, whose drawers list sections in order: each packed in its grid for [screen]. */
private fun parseLegacyDrawers(array: JSONArray, legacyGrid: OldGrid?, screen: ScreenDp): List<DrawerConfig> =
    parseDrawers(array, legacyGrid) { o, grid ->
        val (columns, rows) = grid.size(screen)
        val sections = parseSections(o.optJSONArray("sections"), columns) { s ->
            when (s.optString("type")) {
                "app" -> s.optString("key").takeIf { it.isNotEmpty() }?.let { GridItem(Section.App(it), 0, 0, 1, 1) }
                "widget" -> if (s.has("appWidgetId")) {
                    val cols = if (s.isNull("cols")) columns else s.optInt("cols", 1).coerceAtLeast(1)
                    GridItem(Section.Widget(s.optInt("appWidgetId")), 0, 0, cols, s.optInt("rows", 1).coerceAtLeast(1))
                } else {
                    null
                }
                else -> null
            }
        }
        packToCells(sections, columns, rows)
    }

/**
 * Version 1: each drawer had the one swipe on home that opened it. Home becomes the first drawer with those swipes
 * and [pins] as its apps; each drawer goes back home with the opposite swipe, every drawer gets the one grid, and
 * widget heights in dp become rows of it.
 */
private fun parseV1(root: JSONObject, pins: List<String>, screen: ScreenDp): LauncherSettings {
    val grid = parseGrid(root)
    val rowDp = rowHeightDp(grid.grid)
    val columns = grid.size(screen).first
    if (!root.has("drawers")) {
        return LauncherSettings(drawers = oldDefaultDrawers(screen, grid)).pinnedOnHome(pins, grid.size(screen), 1 to 1)
    }
    val array = root.getJSONArray("drawers")
    // Home's id was never one a v1 drawer could get; a drawer with it anyway is dropped.
    val seenIds = mutableSetOf(HOME_ID)
    val homeGestures = mutableMapOf<Gesture, String>()
    val drawers = mutableListOf<DrawerConfig>()
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        val id = o.optString("id").takeIf { it.isNotEmpty() } ?: continue
        if (!seenIds.add(id)) continue
        // Two drawers on one swipe: the first keeps it, as v1 did.
        val gesture = enumOrNull<Gesture>(o.optString("gesture"))?.takeIf { it !in homeGestures }
        if (gesture != null) homeGestures[gesture] = id
        drawers += DrawerConfig(
            id = id,
            name = o.optString("name").ifBlank { id },
            gestures = if (gesture != null) mapOf(gesture.opposite to HOME_ID) else emptyMap(),
            background = parseBackground(o.optJSONObject("background")),
            items = parseSections(o.optJSONArray("sections"), columns) { s ->
                if (s.optString("type") == "widget" && s.has("appWidgetId") && s.has("heightDp")) {
                    val rows = maxOf(1, (s.optInt("heightDp") / rowDp.toFloat()).roundToInt())
                    GridItem(Section.Widget(s.optInt("appWidgetId")), 0, 0, columns, rows)
                } else {
                    null
                }
            },
            grid = grid.grid,
        ).packed(screen, grid)
    }
    val home = DEFAULT_HOME.copy(gestures = homeGestures, grid = grid.grid)
    return LauncherSettings(drawers = listOf(home) + drawers).pinnedOnHome(pins, grid.size(screen), 1 to 1)
}

private fun parseBackground(o: JSONObject?): DrawerBackground = when (o?.optString("type")) {
    "wallpaper" -> DrawerBackground.Wallpaper
    "dimmedWallpaper" -> DrawerBackground.DimmedWallpaper
    "solid" -> if (o.has("argb")) DrawerBackground.Solid(o.optInt("argb")) else DrawerBackground.Theme
    else -> DrawerBackground.Theme
}

/**
 * Before version 4: Search and All apps [columns] wide, and what [other] makes of the rest, in order and not placed
 * yet; skips unknown types and repeats of all but widgets.
 */
private fun parseSections(array: JSONArray?, columns: Int, other: (JSONObject) -> GridItem?): List<GridItem> {
    if (array == null) return emptyList()
    val result = mutableListOf<GridItem>()
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        val item = when (o.optString("type")) {
            "search" -> GridItem(Section.Search, 0, 0, columns, 1)
            "allApps" -> GridItem(ALL_APPS_ITEM, 0, 0, columns, 1)
            else -> other(o)
        } ?: continue
        if (item.section !is Section.Widget && result.any { it.section == item.section }) continue
        result += item
    }
    return result
}

/**
 * The items of version 4 and later: each its section and its cell and size; version 4's All apps is the built-in box
 * and its Tabs are dropped. Skips unknown types, items with a missing or negative cell and repeats of all but widgets;
 * a size below 1 becomes 1, and an app or shortcut is [appSize] (width, height) when given. Its keyboard rule is null
 * when unknown or not [offeredRules] for its section, and its minRows when below 1 or not on an app box.
 */
private fun parseItems(array: JSONArray?, appSize: Pair<Int, Int>? = null): List<GridItem> {
    if (array == null) return emptyList()
    val result = mutableListOf<GridItem>()
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        val section = when (o.optString("type")) {
            "search" -> Section.Search
            "allApps" -> ALL_APPS_ITEM
            "appBox" -> o.optString("box").takeIf { it.isNotEmpty() }?.let { Section.AppBox(it) }
            "app" -> o.optString("key").takeIf { it.isNotEmpty() }?.let { Section.App(it) }
            "widget" -> if (o.has("appWidgetId")) Section.Widget(o.optInt("appWidgetId")) else null
            "shortcut" -> parseShortcut(o)
            "searchWith" -> Section.SearchWith
            "quickResults" -> Section.QuickResults
            else -> null
        } ?: continue
        val column = o.optInt("col", -1)
        val row = o.optInt("row", -1)
        if (column < 0 || row < 0) continue
        if (section !is Section.Widget && result.any { it.section.sameAs(section) }) continue
        val size = appSize?.takeIf { section is Section.App || section is Section.Shortcut }
        val rule = KeyboardRule.entries.firstOrNull { it.name == o.optString("kb") }?.takeIf { it in offeredRules(section) }
        val minRows = o.optInt("minRows", 0).takeIf { it >= 1 && section is Section.AppBox }
        result += GridItem(section, column, row, size?.first ?: o.optInt("w", 1).coerceAtLeast(1), size?.second ?: o.optInt("h", 1).coerceAtLeast(1), rule, minRows)
    }
    return result
}

/** The shortcut in [o], or null when its package, id or label is missing; a profile that isn't a number counts as none. */
internal fun parseShortcut(o: JSONObject): Section.Shortcut? {
    val packageName = o.optString("package").takeIf { it.isNotEmpty() } ?: return null
    val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return null
    if (!o.has("label") || o.isNull("label")) return null
    return Section.Shortcut(packageName, id, o.optString("label"), (o.opt("profile") as? Number)?.toLong())
}
