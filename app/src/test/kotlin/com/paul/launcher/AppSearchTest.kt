package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchTest {
    private fun app(label: String, profile: Long? = null) =
        AppEntry(label, label.lowercase().filter { it.isLetterOrDigit() }, "Main", profile)

    private fun tier(label: String, query: String) = searchMatch(app(label), query)?.tier.also { checkSpans(label, query) }

    private fun labels(apps: List<AppEntry>, query: String, history: AppHistory = AppHistory.EMPTY) =
        filterApps(apps, query, history).map { it.label }.also { apps.forEach { checkSpans(it.label, query) } }

    /** Every pair the tests score: [matchedSpans] marks letters of [label] exactly when [searchMatch] matches it. */
    private fun checkSpans(label: String, query: String) {
        val spans = matchedSpans(label, query)
        assertEquals("$label / $query", searchMatch(app(label), query) == null, spans.isEmpty())
        assertTrue("$label / $query: $spans", spans.all { it.first in label.indices && it.last in label.indices })
    }

    @Test
    fun theLabelItselfIsExact() {
        assertEquals(SearchTier.Exact, tier("Maps", "maps"))
        assertEquals(SearchTier.Exact, tier("YouTube  Music", " youtube   MUSIC "))
    }

    @Test
    fun theLabelsStartIsAPrefix() {
        assertEquals(SearchTier.Prefix, tier("Camera", "cam"))
        assertEquals(SearchTier.Prefix, tier("WhatsApp", "whatsap"))
    }

    @Test
    fun aWordsStartInsideTheLabelIsAWordStart() {
        assertEquals(SearchTier.WordStart, tier("YouTube Music", "mus"))
        assertEquals(SearchTier.WordStart, tier("WebCam", "cam"))
        assertEquals(SearchTier.WordStart, tier("YouTube", "tube"))
        assertEquals(SearchTier.WordStart, tier("Files by Google", "goo"))
        assertEquals(SearchTier.WordStart, tier("Mp3 Player", "3"))
    }

    @Test
    fun aMultiWordQueryMatchesFromAWordStart() {
        assertEquals(SearchTier.WordStart, tier("YouTube Music", "tube mus"))
        assertEquals(listOf("YouTube Music"), labels(listOf(app("YouTube"), app("YouTube Music"), app("Music")), "tube mus"))
    }

    @Test
    fun lettersOfWordInitialsInOrderAreInitials() {
        assertEquals(SearchTier.Initials, tier("YouTube Music", "ytm"))
        assertEquals(SearchTier.Initials, tier("Google Maps", "gm"))
        assertEquals(SearchTier.Initials, tier("Google Play Store", "gs"))
        assertEquals(SearchTier.LaterInitials, tier("My Google Maps", "gm"))
        assertNull(tier("Google Maps", "mg"))
        assertNull(tier("Google Maps", "g m"))
    }

    @Test
    fun initialsUsingTheFirstWordComeFirst() {
        assertEquals(listOf("Google Maps", "My Google Maps"), labels(listOf(app("My Google Maps"), app("Google Maps")), "gm"))
    }

    @Test
    fun theQueryAnywhereElseContains() {
        assertEquals(SearchTier.Contains, tier("Camera", "mer"))
        assertEquals(SearchTier.Contains, tier("Scamsite", "cams"))
    }

    @Test
    fun oneTypoAtAWordMatches() {
        assertEquals(SearchTier.Typo, tier("Spotify", "spotfy"))
        assertEquals(SearchTier.Typo, tier("YouTube", "yuotube"))
        assertEquals(SearchTier.Typo, tier("WhatsApp", "whatsaap"))
        assertEquals(SearchTier.Typo, tier("Google Calendar", "calendra"))
        assertEquals(listOf("Spotify"), labels(listOf(app("Sky"), app("Spotify"), app("Shazam")), "spotfy"))
    }

    @Test
    fun twoTyposMatchOnlyFromEightLetters() {
        assertEquals(SearchTier.Typo, tier("Calculator", "calcualter"))
        assertNull(tier("Spotify", "xpotfy"))
    }

    @Test
    fun queriesUnderFourLettersNeverMatchATypo() {
        assertNull(tier("YouTube", "yuo"))
        assertNull(tier("Sky", "spo"))
        assertNull(tier("Maps", "mpa"))
    }

    @Test
    fun anUnrelatedQueryMatchesNothing() {
        assertEquals(emptyList<String>(), labels(listOf(app("Calendar"), app("Sky"), app("YouTube Music")), "xyz"))
    }

    @Test
    fun accentsAndCaseAreIgnored() {
        assertEquals(SearchTier.Exact, tier("Café", "cafe"))
        assertEquals(SearchTier.Exact, tier("Cafe", "CAFÉ"))
        assertEquals(SearchTier.WordStart, tier("Crème Brûlée", "brul"))
    }

    @Test
    fun betterTiersComeFirst() {
        val apps = listOf("Cmas Tree", "Scamsite", "Go Call A Mom Show", "Call A Mom Show", "WebCams", "Camshot", "Cams", "Maps").map { app(it) }
        assertEquals(
            listOf("Cams", "Camshot", "WebCams", "Call A Mom Show", "Go Call A Mom Show", "Scamsite", "Cmas Tree"),
            labels(apps, "cams"),
        )
        assertEquals(
            listOf(SearchTier.Exact, SearchTier.Prefix, SearchTier.WordStart, SearchTier.Initials, SearchTier.LaterInitials, SearchTier.Contains, SearchTier.Typo),
            filterApps(apps, "cams").map { searchMatch(it, "cams")?.tier },
        )
    }

    @Test
    fun equalMatchesGoByOpensThenLastUsedThenLabel() {
        val apps = listOf(app("Mail"), app("maps"), app("Mastodon"), app("Magic"))
        val history = AppHistory(
            lastUsed = mapOf(apps[1].key to 100L, apps[2].key to 200L, apps[0].key to 900L),
            opens = mapOf(apps[1].key to 5, apps[2].key to 5),
        )
        assertEquals(listOf("Mastodon", "maps", "Mail", "Magic"), labels(apps, "ma", history))
        assertEquals(listOf("Magic", "Mail", "maps", "Mastodon"), labels(apps, "ma"))
    }

    @Test
    fun equalMatchesWithTheSameLabelGoByKey() {
        val work = app("Maps", profile = 10)
        val personal = app("Maps")
        assertEquals(listOf(personal, work), filterApps(listOf(work, personal), "map"))
    }

    @Test
    fun aBetterTierBeatsMoreOpens() {
        val apps = listOf(app("Camera"), app("WebCam"))
        val history = AppHistory(opens = mapOf(apps[1].key to 50))
        assertEquals(listOf("Camera", "WebCam"), labels(apps, "cam", history))
    }

    @Test
    fun aBlankQueryReturnsTheAppsUnchanged() {
        val apps = listOf(app("Zoom"), app("Camera"))
        val history = AppHistory(opens = mapOf(apps[1].key to 3))
        assertSame(apps, filterApps(apps, "", history))
        assertSame(apps, filterApps(apps, "   "))
        assertNull(searchMatch(apps[0], " "))
    }

    @Test
    fun matchedSpansMarkTheLettersOfTheTierTheScorerPicks() {
        // Exact and Prefix: the label's start.
        assertEquals(listOf(0..2), matchedSpans("Camera", "cam"))
        assertEquals(listOf(0..3), matchedSpans("Maps", "MAPS"))
        // WordStart: the run at the first word starting with the query.
        assertEquals(listOf(3..6), matchedSpans("WebCams", "cams"))
        assertEquals(listOf(3..5), matchedSpans("My Cam Cam", "cam"))
        // Initials and LaterInitials: each initial the query's letters land on.
        assertEquals(listOf(0..0, 5..5, 7..7, 11..11), matchedSpans("Call A Mom Show", "cams"))
        assertEquals(listOf(3..3, 8..8, 10..10, 14..14), matchedSpans("Go Call A Mom Show", "cams"))
        // Initials side by side merge into one range.
        assertEquals(listOf(0..0, 2..3), matchedSpans("A 1C", "a1c"))
        // Contains: the first occurrence.
        assertEquals(listOf(1..4), matchedSpans("Scamsite", "cams"))
        assertEquals(listOf(2..2), matchedSpans("Camera", "m"))
        assertEquals(listOf(1..3), matchedSpans("Xcamxcam", "cam"))
        // Typo: the window it accepted.
        assertEquals(SearchTier.Typo, tier("Calculator", "calcualter"))
        assertEquals(listOf(0..9), matchedSpans("Calculator", "calcualter"))
        assertEquals(listOf(7..13), matchedSpans("Google Calendar", "calendra"))
    }

    @Test
    fun matchedSpansAreInTheLabelsOwnIndices() {
        assertEquals(listOf(6..9), matchedSpans("Crème Brûlée", "brul"))
        // Decomposed: the û's mark is inside, the é's after the l is not; a range ending on u takes its mark.
        val decomposed = "Cre\u0300me Bru\u0302le\u0301e"
        assertEquals(SearchTier.WordStart, tier(decomposed, "brul"))
        assertEquals(listOf(7..11), matchedSpans(decomposed, "brul"))
        assertEquals(listOf(7..10), matchedSpans(decomposed, "bru"))
        // The query's single space spans the label's double one; leading spaces shift the rest.
        assertEquals(listOf(3..10), matchedSpans("YouTube  Music", "tube mu"))
        assertEquals(listOf(0..13), matchedSpans("YouTube  Music", " youtube   MUSIC "))
        assertEquals(listOf(2..4), matchedSpans("  Camera", "cam"))
    }

    @Test
    fun aBlankQueryOrNoMatchMarksNothing() {
        assertEquals(emptyList<IntRange>(), matchedSpans("Camera", ""))
        assertEquals(emptyList<IntRange>(), matchedSpans("Camera", "   "))
        assertEquals(emptyList<IntRange>(), matchedSpans("Camera", "xyz"))
        assertEquals(emptyList<IntRange>(), matchedSpans("", "cam"))
    }

    private fun sc(label: String, pkg: String = "chrome", id: String = label, profile: Long? = null, activity: String? = null) =
        IndexedShortcut(pkg, id, label, profile, activity)

    private fun shortcutIds(
        index: List<IndexedShortcut>,
        apps: List<AppEntry>,
        query: String,
        history: AppHistory = AppHistory.EMPTY,
        limit: Int = 3,
        off: Set<String> = emptySet(),
    ) = shortcutMatches(index, apps, query, history, limit, off).map { it.shortcut.id }

    @Test
    fun aTurnedOffAppsShortcutsAreDroppedBeforeTheLimit() {
        val alpha = app("Alpha")
        val bravo = app("Bravo")
        val index = listOf(sc("open", pkg = "alpha", id = "a"), sc("opener", pkg = "bravo", id = "b"))
        assertEquals(listOf("a", "b"), shortcutIds(index, listOf(alpha, bravo), "open"))
        assertEquals(listOf("b"), shortcutIds(index, listOf(alpha, bravo), "open", off = setOf(alpha.key)))
        assertEquals(listOf("b"), shortcutIds(index, listOf(alpha, bravo), "open", limit = 1, off = setOf(alpha.key)))
    }

    @Test
    fun turningOffAPersonalAppKeepsItsWorkCopysShortcuts() {
        val personal = app("Alpha")
        val work = app("Alpha", profile = 10L)
        val index = listOf(sc("open", pkg = "alpha", id = "p"), sc("open", pkg = "alpha", id = "w", profile = 10L))
        assertEquals(listOf("w"), shortcutIds(index, listOf(personal, work), "open", off = setOf(personal.key)))
    }

    @Test
    fun shortcutAppsListsEachAppWithShortcutsOnceByLabelPersonalFirst() {
        val bravo = app("bravo")
        val alpha = app("Alpha")
        val alphaWork = app("Alpha", profile = 10L)
        val none = app("Charlie")
        val index = listOf(
            sc("x", pkg = "bravo", id = "1"), sc("y", pkg = "bravo", id = "2"), sc("z", pkg = "alpha", id = "3"),
            sc("w", pkg = "alpha", id = "4", profile = 10L), sc("q", pkg = "ghost", id = "5"),
        )
        assertEquals(listOf(alpha, alphaWork, bravo), shortcutApps(index, listOf(bravo, none, alphaWork, alpha)))
    }

    @Test
    fun shortcutsMatchOnTheirOwnLabelNotTheAppName() {
        val chrome = listOf(app("Chrome"))
        val index = listOf(sc("New incognito tab"), sc("New tab"))
        val found = shortcutMatches(index, chrome, "inc", AppHistory.EMPTY)
        assertEquals(listOf("New incognito tab"), found.map { it.shortcut.id })
        assertEquals(SearchTier.WordStart, found.single().tier)
        assertEquals(chrome.single(), found.single().app)
        assertEquals(emptyList<String>(), shortcutIds(index, chrome, "chrome"))
    }

    @Test
    fun aBetterTierBeatsHistoryThenOpensThenLastUsed() {
        val a = app("Alpha")
        val b = app("Bravo")
        val c = app("Charlie")
        val index = listOf(
            sc("reopen", pkg = "alpha", id = "contains-a"), sc("open", pkg = "bravo", id = "exact-b"),
            sc("opener", pkg = "charlie", id = "prefix-c"), sc("zz open", pkg = "alpha", id = "wordstart-a"),
        )
        val history = AppHistory(mapOf(a.key to 9L, b.key to 1L, c.key to 5L), mapOf(a.key to 50, b.key to 1, c.key to 3))
        assertEquals(listOf("exact-b", "prefix-c", "wordstart-a", "contains-a"), shortcutIds(index, listOf(a, b, c), "open", history, limit = 10))
        // equal tiers: more opens first, then later lastUsed
        val tied = listOf(sc("open", pkg = "alpha", id = "x-a"), sc("open", pkg = "bravo", id = "x-b"), sc("open", pkg = "charlie", id = "x-c"))
        assertEquals(listOf("x-a", "x-c", "x-b"), shortcutIds(tied, listOf(a, b, c), "open", history))
        val sameOpens = AppHistory(mapOf(a.key to 1L, b.key to 3L, c.key to 2L), mapOf(a.key to 2, b.key to 2, c.key to 2))
        assertEquals(listOf("x-b", "x-c", "x-a"), shortcutIds(tied, listOf(a, b, c), "open", sameOpens))
    }

    @Test
    fun limitKeepsTheBestAndABlankQueryNone() {
        val chrome = listOf(app("Chrome"))
        val index = listOf(sc("tab e"), sc("tab d"), sc("tab a"), sc("tab c"), sc("tab b"))
        assertEquals(listOf("tab a", "tab b", "tab c"), shortcutIds(index, chrome, "tab"))
        assertEquals(5, shortcutIds(index, chrome, "tab", limit = 10).size)
        assertEquals(emptyList<String>(), shortcutIds(index, chrome, ""))
        assertEquals(emptyList<String>(), shortcutIds(index, chrome, "  "))
    }

    @Test
    fun aShortcutWithoutAShownAppIsDropped() {
        val personal = app("Slack")
        val index = listOf(sc("new tab", pkg = "slack", id = "p"), sc("new tab", pkg = "slack", id = "w", profile = 10L), sc("new tab", pkg = "bank", id = "b", profile = 11L))
        assertEquals(listOf("p"), shortcutIds(index, listOf(personal), "new"))
        assertEquals(listOf("p", "w"), shortcutIds(index, listOf(personal, app("Slack", 10L)), "new"))
    }

    @Test
    fun aShortcutBelongsToItsActivityOrThePackagesFirstApp() {
        val first = AppEntry("One", "pkg", "pkg.One")
        val second = AppEntry("Two", "pkg", "pkg.Two")
        val index = listOf(
            IndexedShortcut("pkg", "to-two", "go", null, "pkg.Two"), IndexedShortcut("pkg", "to-first", "go", null, null),
            IndexedShortcut("pkg", "to-gone", "go", null, "pkg.Gone"),
        )
        val found = shortcutMatches(index, listOf(first, second), "go", AppHistory.EMPTY, limit = 10)
        assertEquals(mapOf("to-two" to second, "to-first" to first), found.associate { it.shortcut.id to it.app })
    }

    // ---- Settings screens ----

    private fun screen(id: String, label: String, vararg words: String) =
        AvailableSettingsScreen(SettingsScreen(id, "action.$id", 0, 0, words.toList()), label)

    private val wlan = screen("wifi", "WLAN", "wifi", "wlan", "internet")
    private val bluetooth = screen("bluetooth", "Bluetooth", "bt")

    private fun ids(matches: List<SettingsMatch>) = matches.map { it.screen.screen.id }

    @Test
    fun aSettingsScreenMatchesByItsWordWhenTheLabelDoesNot() {
        val matches = settingsMatches(listOf(wlan, bluetooth), "wifi")
        assertEquals(listOf("wifi"), ids(matches))
        assertEquals(SearchTier.Exact, matches[0].tier)
    }

    @Test
    fun aSettingsScreenMatchesByItsLabelAndNothingMatchesZzz() {
        val matches = settingsMatches(listOf(wlan, bluetooth), "blue")
        assertEquals(listOf("bluetooth"), ids(matches))
        assertEquals(SearchTier.Prefix, matches[0].tier)
        assertTrue(settingsMatches(listOf(wlan, bluetooth), "zzz").isEmpty())
    }

    @Test
    fun aBlankQueryMatchesNoSettingsScreen() {
        assertTrue(settingsMatches(listOf(wlan, bluetooth), "").isEmpty())
        assertTrue(settingsMatches(listOf(wlan, bluetooth), "  ").isEmpty())
    }

    @Test
    fun settingsScreensComeByTierThenCatalogOrderAndTheFirstThreeShow() {
        val screens = listOf(screen("a", "My net"), screen("b", "Net b"), screen("c", "Net c"), screen("d", "Net"), screen("e", "Net e"))
        // Exact "Net" first, then the Prefix ones in catalog order, then the word-start one is the one left out.
        assertEquals(listOf("d", "b", "c"), ids(settingsMatches(screens, "net")))
        assertEquals(listOf("d", "b", "c", "e", "a"), ids(settingsMatches(screens, "net", limit = 5)))
    }

    private fun shortcutAt(id: String, tier: SearchTier) =
        ShortcutMatch(IndexedShortcut("p", id, id, null, null), app("Owner"), tier)

    private fun settingsAt(id: String, tier: SearchTier) = SettingsMatch(screen(id, id), tier)

    private fun describe(items: List<SearchItem>) = items.map {
        when (it) {
            is SearchItem.Shortcut -> "shortcut:" + it.match.shortcut.id
            is SearchItem.Screen -> "settings:" + it.match.screen.screen.id
        }
    }

    @Test
    fun anExactSettingsScreenComesBeforePrefixShortcuts() {
        val items = searchItems(listOf(shortcutAt("s1", SearchTier.Prefix), shortcutAt("s2", SearchTier.Prefix)), listOf(settingsAt("w", SearchTier.Exact)))
        assertEquals(listOf("settings:w", "shortcut:s1", "shortcut:s2"), describe(items))
    }

    @Test
    fun aShortcutComesBeforeASettingsScreenOfTheSameTier() {
        val items = searchItems(listOf(shortcutAt("s1", SearchTier.Prefix)), listOf(settingsAt("w", SearchTier.Prefix)))
        assertEquals(listOf("shortcut:s1", "settings:w"), describe(items))
    }

    @Test
    fun neverMoreThanThreeSearchItemsInAll() {
        val shortcuts = (1..3).map { shortcutAt("s$it", SearchTier.Prefix) }
        val settings = (1..3).map { settingsAt("w$it", SearchTier.Prefix) }
        assertEquals(listOf("shortcut:s1", "shortcut:s2", "shortcut:s3"), describe(searchItems(shortcuts, settings)))
        assertEquals(3, searchItems(shortcuts.take(2), settings).size)
    }
}
