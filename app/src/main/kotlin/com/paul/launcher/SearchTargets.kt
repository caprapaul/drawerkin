package com.paul.launcher

/** A site the drawer can search: [url] is a template with `%s` where the search goes, [keyword] ("" for none) picks it by typing. */
data class SearchTarget(
    val id: String,
    val name: String,
    val url: String,
    val keyword: String = "",
    val enabled: Boolean = true,
)

private val BUILT_IN_TARGET_IDS = setOf("youtube", "maps", "play", "wikipedia")

val SearchTarget.builtIn: Boolean get() = id in BUILT_IN_TARGET_IDS

fun defaultSearchTargets(): List<SearchTarget> = listOf(
    SearchTarget("youtube", "YouTube", "https://www.youtube.com/results?search_query=%s", "yt"),
    SearchTarget("maps", "Maps", "https://www.google.com/maps/search/?api=1&query=%s", "maps"),
    SearchTarget("play", "Play Store", "https://play.google.com/store/search?q=%s&c=apps", "play"),
    SearchTarget("wikipedia", "Wikipedia", "https://en.wikipedia.org/wiki/Special:Search?search=%s", "wiki"),
)

enum class SearchFill { Opaque, Translucent }

/**
 * How a search bar looks: its [fill] (null follows the drawer background: Opaque on Theme, Translucent on the others),
 * whether it shows the search icon ([showIcon]) and the placeholder hint ([showHint]).
 */
data class SearchLook(val fill: SearchFill? = null, val showIcon: Boolean = true, val showHint: Boolean = true)

/** Whether a bar with this look is drawn opaque (Theme colours) on [background], else translucent over it. */
fun SearchLook.opaqueOn(background: DrawerBackground): Boolean =
    fill?.let { it == SearchFill.Opaque } ?: (background == DrawerBackground.Theme)

/** How a search bar shows its providers: a row of icons, or a list. */
enum class SearchWithStyle { Icons, List }

/**
 * Which kinds of line a search bar's Quick results show: the [calculator]'s answer, app [shortcuts] and [settings] screens.
 * [shortcutsOff] holds the `AppEntry.key`s (`package/class`, `@serial` for a work app) of apps whose shortcuts stay out;
 * stored as the apps that are off, so an app installed later shows its shortcuts.
 */
data class QuickResultsConfig(
    val calculator: Boolean = true,
    val shortcuts: Boolean = true,
    val settings: Boolean = true,
    val shortcutsOff: Set<String> = emptySet(),
)

/** One search bar's web search: its [engine], the url [customUrl] uses while it is Custom, its [targets] in order, its [look], its [withStyle] and its [quick] results. */
data class SearchConfig(
    val engine: SearchEngine = SearchEngine.Google,
    val customUrl: String = "",
    val targets: List<SearchTarget> = defaultSearchTargets(),
    val look: SearchLook = SearchLook(),
    val withStyle: SearchWithStyle = SearchWithStyle.Icons,
    val quick: QuickResultsConfig = QuickResultsConfig(),
    val barLook: ItemLook = ItemLook(),
    val withLook: ItemLook = ItemLook(),
    val quickLook: ItemLook = ItemLook(),
)

/** The address for [term] on this target, or null when [term] is blank or the url is not a valid search url. */
fun SearchTarget.urlFor(term: String): String? =
    if (term.isBlank() || !isValidSearchUrl(url)) null else fillSearchUrl(url.trim(), term)

private val KEYWORD = Regex("[\\p{L}\\p{N}]{1,10}")

/** Whether [keyword] is empty (none) or 1-10 letters or digits. */
fun isValidKeyword(keyword: String): Boolean = keyword.isEmpty() || KEYWORD.matches(keyword)

/**
 * The enabled target whose keyword starts [query] (leading spaces ignored, case-insensitive) followed by a space, with
 * the rest of the query trimmed; null when there is none.
 */
fun keywordTarget(query: String, targets: List<SearchTarget>): Pair<SearchTarget, String>? {
    val q = query.trimStart(' ')
    val target = targets.firstOrNull {
        it.enabled && it.keyword.isNotEmpty() && q.length > it.keyword.length &&
            q.startsWith(it.keyword, ignoreCase = true) && q[it.keyword.length] == ' '
    } ?: return null
    return target to q.substring(target.keyword.length).trim()
}
