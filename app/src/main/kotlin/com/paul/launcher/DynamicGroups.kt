package com.paul.launcher

/** How a dynamic group orders apps, to pick which it keeps and to show them. */
enum class AppOrder { RecentlyUsed, LeastRecentlyUsed, NewestInstalled, OldestInstalled, MostUsed, LeastUsed, NameAZ, NameZA }

/** The groups a dynamic group draws from unless told otherwise: Personal, Work and Private space, which together cover every app. */
val DEFAULT_DYNAMIC_SOURCES = listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID)

/** The most apps a dynamic group may show, and the fewest. */
val DYNAMIC_MAX_RANGE = 1..30

/**
 * What a dynamic group shows: the apps of its [sources] (group ids), the first [max] by [pickBy], listed by [showBy].
 */
data class DynamicRule(
    val pickBy: AppOrder,
    val showBy: AppOrder,
    val max: Int = 8,
    val sources: List<String> = DEFAULT_DYNAMIC_SOURCES,
)

/**
 * When and how often apps were opened, by [AppEntry.key]: [lastUsed] is the time of the last open in epoch milliseconds,
 * [opens] the number of times opened in the last 30 days. An app without an entry was never opened.
 */
data class AppHistory(val lastUsed: Map<String, Long> = emptyMap(), val opens: Map<String, Int> = emptyMap()) {
    companion object {
        val EMPTY = AppHistory()
    }
}

/** [this] and [other] together, the larger value of each key. */
fun AppHistory.merge(other: AppHistory): AppHistory =
    AppHistory(lastUsed.maxPerKey(other.lastUsed), opens.maxPerKey(other.opens))

private fun <V : Comparable<V>> Map<String, V>.maxPerKey(other: Map<String, V>): Map<String, V> {
    val merged = toMutableMap()
    other.forEach { (key, value) -> merged[key] = merged[key]?.let { maxOf(it, value) } ?: value }
    return merged
}

/** [sources] that are known, non-dynamic group ids of [this], in the order of [this]; the default sources when none are left. */
internal fun List<AppGroup>.cleanSources(sources: List<String>): List<String> =
    filter { !it.isDynamic && it.id in sources }.map { it.id }.ifEmpty { DEFAULT_DYNAMIC_SOURCES }

/**
 * The apps dynamic [group] shows of [entries]: those of its rule's sources (each once; a source that is gone or is
 * itself dynamic adds none; Hidden's only when Hidden is a source), ordered by the rule's pickBy, the first max kept,
 * then ordered by showBy. RecentlyUsed and MostUsed leave out apps with no record in [history]. None for a group that
 * isn't dynamic.
 */
fun List<AppGroup>.dynamicApps(group: AppGroup, entries: List<AppEntry>, history: AppHistory): List<AppEntry> {
    val rule = group.dynamic ?: return emptyList()
    val sources = rule.sources.filter { id -> firstOrNull { it.id == id }?.isDynamic == false }
    val pool = sources.flatMap { appsOf(it, entries) }.distinctBy { it.key }
        .filter { rule.pickBy.hasRecord(it, history) }
    val picked = pool.sortedWith(rule.pickBy.comparator(history)).take(rule.max.coerceIn(DYNAMIC_MAX_RANGE))
    return picked.sortedWith(rule.showBy.comparator(history))
}

/** Whether [app] may be picked by this order: RecentlyUsed and MostUsed need it to have been opened. */
private fun AppOrder.hasRecord(app: AppEntry, history: AppHistory): Boolean = when (this) {
    AppOrder.RecentlyUsed -> (history.lastUsed[app.key] ?: 0L) > 0L
    AppOrder.MostUsed -> (history.opens[app.key] ?: 0) > 0
    else -> true
}

/** This order as a comparator; ties go by label ignoring case, then key. */
private fun AppOrder.comparator(history: AppHistory): Comparator<AppEntry> {
    fun last(app: AppEntry) = history.lastUsed[app.key] ?: 0L
    fun opens(app: AppEntry) = history.opens[app.key] ?: 0
    val byLabel = compareBy<AppEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.label }.thenBy { it.key }
    val first: Comparator<AppEntry> = when (this) {
        AppOrder.RecentlyUsed -> compareByDescending { last(it) }
        AppOrder.LeastRecentlyUsed -> compareBy { last(it) }
        AppOrder.NewestInstalled -> compareByDescending { it.installedAt }
        AppOrder.OldestInstalled -> compareBy { it.installedAt }
        AppOrder.MostUsed -> compareByDescending { opens(it) }
        AppOrder.LeastUsed -> compareBy { opens(it) }
        AppOrder.NameAZ -> return byLabel
        AppOrder.NameZA -> compareBy<AppEntry, String>(String.CASE_INSENSITIVE_ORDER.reversed()) { it.label }
    }
    return first.then(byLabel)
}
