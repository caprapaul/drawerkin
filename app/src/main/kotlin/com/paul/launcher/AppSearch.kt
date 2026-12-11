package com.paul.launcher

import java.text.Normalizer

/** How an app's label matches a search query, best first. */
enum class SearchTier {
    /** The label is the query. */
    Exact,

    /** The label starts with the query. */
    Prefix,

    /** The query starts at a word inside the label. */
    WordStart,

    /** The query's letters are initials of the label's words in order, the first word's among them. */
    Initials,

    /** The query's letters are initials of later words in order. */
    LaterInitials,

    /** The query is anywhere in the label. */
    Contains,

    /** The query is one typo (two from 8 letters) away from the label's text at a word. */
    Typo,
}

/**
 * [app]'s match for a search query: the better [tier] first, then the more [opens], the later [lastUsed], the label A to Z
 * ignoring case, the key.
 */
class SearchMatch(val app: AppEntry, val tier: SearchTier, val opens: Int, val lastUsed: Long) : Comparable<SearchMatch> {
    override fun compareTo(other: SearchMatch): Int = ORDER.compare(this, other)

    private companion object {
        val ORDER = compareBy<SearchMatch> { it.tier }.thenByDescending { it.opens }.thenByDescending { it.lastUsed }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.app.label }.thenBy { it.app.key }
    }
}

/**
 * The apps matching [query], best first by [SearchMatch] with [history]; a blank query returns [apps] unchanged. Label
 * and query are lowercased with accents dropped and the query trimmed, its spaces collapsed; see [SearchTier].
 */
fun filterApps(apps: List<AppEntry>, query: String, history: AppHistory = AppHistory.EMPTY): List<AppEntry> {
    val scorer = Scorer(query)
    if (scorer.blank) return apps
    return apps.mapNotNull { scorer.match(it, history) }.sorted().map { it.app }
}

/** [app]'s match for [query] with [history], null when it doesn't match or the query is blank. */
fun searchMatch(app: AppEntry, query: String, history: AppHistory = AppHistory.EMPTY): SearchMatch? =
    Scorer(query).takeIf { !it.blank }?.match(app, history)

/**
 * [shortcut]'s match for a search query, with the [app] it belongs to: the better [tier] first, then the app's more
 * opens, its later last use, the shortcut's label A to Z ignoring case, the app's label, the shortcut's id.
 */
internal class ShortcutMatch(val shortcut: IndexedShortcut, val app: AppEntry, val tier: SearchTier)

/** The app of [apps] that [shortcut] belongs to: the one in its package and profile with its activity, else the package's first app in that profile; null when there is none. */
private fun resolveShortcutApp(shortcut: IndexedShortcut, byPackage: Map<Pair<String, Long?>, List<AppEntry>>): AppEntry? {
    val candidates = byPackage[shortcut.packageName to shortcut.profile] ?: return null
    return if (shortcut.activity != null) candidates.firstOrNull { it.className == shortcut.activity } else candidates.first()
}

/**
 * The best [limit] shortcuts of [index] whose own label matches [query], best first (by tier, then [history] of their
 * app, then label); a blank query returns none. A shortcut belongs to the app of [apps] in its package and profile with
 * its activity, else to the package's first app in that profile, and is dropped when there is none or when that app's
 * key is in [off], before the best [limit] are taken.
 */
internal fun shortcutMatches(
    index: List<IndexedShortcut>,
    apps: List<AppEntry>,
    query: String,
    history: AppHistory,
    limit: Int = 3,
    off: Set<String> = emptySet(),
): List<ShortcutMatch> {
    val scorer = Scorer(query)
    if (scorer.blank) return emptyList()
    val byPackage = apps.groupBy { it.packageName to it.profile }
    val matches = index.mapNotNull { shortcut ->
        val app = resolveShortcutApp(shortcut, byPackage)?.takeIf { it.key !in off } ?: return@mapNotNull null
        scorer.tier(shortcut.label)?.let { ShortcutMatch(shortcut, app, it) }
    }
    val order = compareBy<ShortcutMatch> { it.tier }
        .thenByDescending { history.opens[it.app.key] ?: 0 }
        .thenByDescending { history.lastUsed[it.app.key] ?: 0L }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.shortcut.label }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.app.label }
        .thenBy { it.shortcut.id }
    return matches.sortedWith(order).take(limit)
}

/** The distinct apps of [apps] that at least one shortcut of [index] belongs to (as [shortcutMatches] resolves it), by label ignoring case, personal before work. */
internal fun shortcutApps(index: List<IndexedShortcut>, apps: List<AppEntry>): List<AppEntry> {
    val byPackage = apps.groupBy { it.packageName to it.profile }
    return index.mapNotNull { resolveShortcutApp(it, byPackage) }.distinct()
        .sortedWith(compareBy<AppEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.label }.thenBy { it.profile != null })
}

/** [screen]'s match for a search query: the best [tier] of its label and its words. */
internal class SettingsMatch(val screen: AvailableSettingsScreen, val tier: SearchTier)

/**
 * The first [limit] of [screens] whose label or one of whose English words matches [query], best tier first, equal
 * tiers in catalog order; a blank query returns none.
 */
internal fun settingsMatches(screens: List<AvailableSettingsScreen>, query: String, limit: Int = 3): List<SettingsMatch> {
    val scorer = Scorer(query)
    if (scorer.blank) return emptyList()
    return screens.mapNotNull { available ->
        val tier = (listOf(available.label) + available.screen.words).mapNotNull { scorer.tier(it) }.minOrNull()
        tier?.let { SettingsMatch(available, it) }
    }.sortedBy { it.tier }.take(limit)
}

/** One search item line of a list box: an app's shortcut or a Settings screen. */
internal sealed interface SearchItem {
    val tier: SearchTier

    class Shortcut(val match: ShortcutMatch) : SearchItem {
        override val tier get() = match.tier
    }

    class Screen(val match: SettingsMatch) : SearchItem {
        override val tier get() = match.tier
    }
}

/** The best [limit] of [shortcuts] and [settings] together by tier, a shortcut before a screen of the same tier. */
internal fun searchItems(shortcuts: List<ShortcutMatch>, settings: List<SettingsMatch>, limit: Int = 3): List<SearchItem> =
    (shortcuts.map { SearchItem.Shortcut(it) } + settings.map { SearchItem.Screen(it) }).sortedBy { it.tier }.take(limit)

/**
 * The letters of [label] that [query] matched, as [searchMatch]'s tier picks them, in [label]'s own char indices:
 * ascending, merged ranges, empty for a blank query or no match. Exact and Prefix match the label's start, WordStart
 * the run at the first word that starts with the query, Initials and LaterInitials each word initial the query's letters
 * land on, Contains the first occurrence, Typo the label window it accepted first. A range takes in the marks its last
 * letter loses in folding.
 */
internal fun matchedSpans(label: String, query: String): List<IntRange> {
    val scorer = Scorer(query)
    if (scorer.blank) return emptyList()
    val folded = fold(label)
    val spans = ArrayList<IntRange>()
    if (scorer.tier(folded, spans) == null) return emptyList()
    val merged = ArrayList<IntRange>(spans.size)
    for (span in spans) {
        val first = folded.origins[span.first]
        val last = folded.originEnds[span.last] - 1
        val prev = merged.lastOrNull()
        if (prev != null && first <= prev.last + 1) merged[merged.lastIndex] = prev.first..maxOf(prev.last, last) else merged += first..last
    }
    return merged
}

/**
 * A label lowercased without accents or extra spaces, and where its first [words] words start: after a space or
 * punctuation, at a camelCase hump or a letter/digit change. Each char of [text] came from the label's chars
 * [origins] until [originEnds] (its code point, and the marks folding dropped after it).
 */
internal class FoldedText(val text: String, val wordStarts: IntArray, val words: Int, val origins: IntArray, val originEnds: IntArray)

private val MARKS = Regex("\\p{Mn}+")

internal fun fold(label: String): FoldedText {
    val plain = MARKS.replace(Normalizer.normalize(label, Normalizer.Form.NFD), "")
    // Where each char of plain came from, decomposing one code point at a time: that gives the same chars, only marks
    // NFD reorders across code points may land elsewhere, so as many. A code point that folds to nothing (a lone mark)
    // widens the one before.
    val plainFrom = IntArray(plain.length)
    val plainUntil = IntArray(plain.length)
    var made = 0
    var at = 0
    while (at < label.length) {
        val end = at + Character.charCount(label.codePointAt(at))
        val count = if (end == at + 1 && label[at] < '\u00C0') 1 else MARKS.replace(Normalizer.normalize(label.substring(at, end), Normalizer.Form.NFD), "").length
        if (count == 0) {
            var j = made - 1
            while (j >= 0 && plainUntil[j] == at) plainUntil[j--] = end
        }
        repeat(minOf(count, plain.length - made)) {
            plainFrom[made] = at
            plainUntil[made++] = end
        }
        at = end
    }
    val text = StringBuilder(plain.length)
    val starts = IntArray(plain.length)
    val origins = IntArray(plain.length)
    val originEnds = IntArray(plain.length)
    var words = 0
    for (i in plain.indices) {
        val c = plain[i]
        origins[text.length] = plainFrom[i]
        originEnds[text.length] = plainUntil[i]
        if (c.isWhitespace()) {
            if (text.isNotEmpty() && text.last() != ' ') text.append(' ')
            continue
        }
        val prev = plain.getOrNull(i - 1)
        val start = c.isLetterOrDigit() && (
            prev == null || !prev.isLetterOrDigit() || prev.isLetter() != c.isLetter() ||
                (c.isUpperCase() && (prev.isLowerCase() || (prev.isUpperCase() && plain.getOrNull(i + 1)?.isLowerCase() == true)))
            )
        if (start) starts[words++] = text.length
        text.append(c.lowercaseChar())
    }
    if (text.lastOrNull() == ' ') text.setLength(text.length - 1)
    return FoldedText(text.toString(), starts, words, origins, originEnds)
}

/** Scores labels against one folded query, reusing its buffers for typo distances. */
private class Scorer(query: String) {
    private val q = fold(query).text
    val blank = q.isEmpty()
    private val initials = q.length >= 2 && q.all { it.isLetterOrDigit() }
    private val maxTypos = if (q.length >= 8) 2 else 1
    private var before = IntArray(q.length + 1)
    private var row = IntArray(q.length + 1)
    private var next = IntArray(q.length + 1)

    /** [label]'s tier, null when it doesn't match. */
    fun tier(label: String): SearchTier? = tier(fold(label))

    fun match(app: AppEntry, history: AppHistory): SearchMatch? =
        tier(fold(app.label))?.let { SearchMatch(app, it, history.opens[app.key] ?: 0, history.lastUsed[app.key] ?: 0L) }

    /** [label]'s tier, null when it doesn't match; with [spans], the matched ranges of [label]'s text are added to it, ascending. */
    fun tier(label: FoldedText, spans: MutableList<IntRange>? = null): SearchTier? {
        val t = label.text
        val tier = when {
            t == q -> SearchTier.Exact
            t.startsWith(q) -> SearchTier.Prefix
            (0 until label.words).any { t.startsWith(q, label.wordStarts[it]) } -> SearchTier.WordStart
            else -> initialsTier(label, spans) ?: when {
                t.contains(q) -> SearchTier.Contains
                else -> typoWindow(label)?.let { window ->
                    spans?.add(window)
                    SearchTier.Typo
                }
            }
        }
        if (spans != null) {
            when (tier) {
                SearchTier.Exact, SearchTier.Prefix -> spans += q.indices
                SearchTier.WordStart -> spans += (0 until label.words).first { t.startsWith(q, label.wordStarts[it]) }
                    .let { label.wordStarts[it] until label.wordStarts[it] + q.length }
                SearchTier.Contains -> spans += t.indexOf(q).let { it until it + q.length }
                else -> Unit
            }
        }
        return tier
    }

    /** Initials or LaterInitials, adding the initials matched to [spans] if given. */
    private fun initialsTier(label: FoldedText, spans: MutableList<IntRange>?): SearchTier? {
        if (!initials || label.words < q.length) return null
        val t = label.text
        // Whether q from [from] is an in-order subsequence of the initials from word [word]; if so, with spans, adds them.
        fun follows(from: Int, word: Int): Boolean {
            var w = word
            val found = if (spans == null) null else IntArray(q.length - from)
            for (i in from until q.length) {
                while (w < label.words && t[label.wordStarts[w]] != q[i]) w++
                if (w == label.words) return false
                found?.set(i - from, label.wordStarts[w])
                w++
            }
            found?.forEach { spans?.add(it..it) }
            return true
        }
        return when {
            t[label.wordStarts[0]] == q[0] && follows(1, 1) -> SearchTier.Initials.also { spans?.add(0, label.wordStarts[0]..label.wordStarts[0]) }
            follows(0, 0) -> SearchTier.LaterInitials
            else -> null
        }
    }

    /** The first window of [label]'s text, from a word's start, within the allowed typos of [q], null if none. */
    private fun typoWindow(label: FoldedText): IntRange? {
        if (q.length < 4) return null
        val t = label.text
        for (w in 0 until label.words) {
            val start = label.wordStarts[w]
            var lastEnd = -1
            for (length in q.length - 1..q.length + 1) {
                val end = minOf(start + length, t.length)
                if (end == lastEnd) continue
                lastEnd = end
                if (q.length - (end - start) <= maxTypos && distance(t, start, end) <= maxTypos) return start until end
            }
        }
        return null
    }

    /** Optimal string alignment distance from [q] to [t] between [start] and [end]. */
    private fun distance(t: String, start: Int, end: Int): Int {
        for (i in 0..q.length) row[i] = i
        for (j in start until end) {
            next[0] = j - start + 1
            for (i in 1..q.length) {
                val cost = if (q[i - 1] == t[j]) 0 else 1
                var d = minOf(row[i] + 1, next[i - 1] + 1, row[i - 1] + cost)
                if (i > 1 && j > start && q[i - 1] == t[j - 1] && q[i - 2] == t[j]) d = minOf(d, before[i - 2] + 1)
                next[i] = d
            }
            val oldest = before
            before = row
            row = next
            next = oldest
        }
        return row[q.length]
    }
}
