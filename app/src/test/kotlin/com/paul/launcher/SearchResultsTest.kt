package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchResultsTest {
    private val google = SearchConfig(SearchEngine.Google)

    /** [google] with every search target disabled, so only the calculator and the web search are left. */
    private val noTargets = google.copy(targets = google.targets.map { it.copy(enabled = false) })

    @Test
    fun anArithmeticQueryGivesTheAnswerThenTheWebSearch() {
        assertEquals(
            listOf(SearchResult.Calculation("4"), SearchResult.WebSearch("Google", "https://www.google.com/search?q=2%2B2")),
            searchResults("2+2", noTargets),
        )
    }

    @Test
    fun aWordGivesOnlyTheWebSearch() {
        assertEquals(listOf(SearchResult.WebSearch("Google", "https://www.google.com/search?q=cats")), searchResults("cats", noTargets))
    }

    @Test
    fun aBlankQueryGivesNothing() {
        assertEquals(emptyList<SearchResult>(), searchResults("  ", google))
        assertEquals(emptyList<SearchResult>(), searchResults("", google))
    }

    @Test
    fun anInvalidCustomUrlGivesNoWebSearch() {
        val custom = noTargets.copy(engine = SearchEngine.Custom, customUrl = "not a url")
        assertEquals(listOf(SearchResult.Calculation("6")), searchResults("2*3", custom))
    }

    @Test
    fun duckDuckGoIsNamed() {
        val results = searchResults("cats", noTargets.copy(engine = SearchEngine.DuckDuckGo))
        assertEquals(listOf(SearchResult.WebSearch("DuckDuckGo", "https://duckduckgo.com/?q=cats")), results)
    }

    private val catTargets = listOf(
        SearchResult.Target("YouTube", "cats", "https://www.youtube.com/results?search_query=cats", keyword = false),
        SearchResult.Target("Maps", "cats", "https://www.google.com/maps/search/?api=1&query=cats", keyword = false),
        SearchResult.Target("Play Store", "cats", "https://play.google.com/store/search?q=cats&c=apps", keyword = false),
        SearchResult.Target("Wikipedia", "cats", "https://en.wikipedia.org/wiki/Special:Search?search=cats", keyword = false),
    )

    @Test
    fun aWordGivesTheWebSearchThenEachTargetInOrder() {
        assertEquals(listOf(SearchResult.WebSearch("Google", "https://www.google.com/search?q=cats")) + catTargets, searchResults("cats", google))
    }

    @Test
    fun aTargetSearchesTheTrimmedQuery() {
        assertEquals(catTargets, searchResults("  cats ", google).drop(1))
    }

    @Test
    fun aDisabledTargetIsLeftOut() {
        val results = searchResults("cats", google.setSearchTargetEnabled("maps", false))
        assertEquals(listOf("YouTube", "Play Store", "Wikipedia"), results.filterIsInstance<SearchResult.Target>().map { it.name })
    }

    @Test
    fun aTargetWithAnInvalidUrlIsLeftOut() {
        val broken = google.copy(targets = google.targets.map { if (it.id == "play") it.copy(url = "not a url") else it })
        assertEquals(listOf("YouTube", "Maps", "Wikipedia"), searchResults("cats", broken).filterIsInstance<SearchResult.Target>().map { it.name })
    }

    @Test
    fun aKeywordGivesOnlyItsTarget() {
        assertEquals(
            listOf(SearchResult.Target("YouTube", "cats", "https://www.youtube.com/results?search_query=cats", keyword = true)),
            searchResults("yt cats", google),
        )
        // Even for arithmetic.
        assertEquals(
            listOf(SearchResult.Target("Wikipedia", "2+2", "https://en.wikipedia.org/wiki/Special:Search?search=2%2B2", keyword = true)),
            searchResults("wiki 2+2", google),
        )
    }

    @Test
    fun aKeywordWithNoTermYetHasNoUrl() {
        assertEquals(listOf(SearchResult.Target("YouTube", "", null, keyword = true)), searchResults("yt ", google))
    }

    @Test
    fun arithmeticStillStartsWithTheAnswer() {
        val results = searchResults("2+2", google)
        assertEquals(SearchResult.Calculation("4"), results.first())
        assertEquals(SearchResult.WebSearch("Google", "https://www.google.com/search?q=2%2B2"), results[1])
        assertEquals(4, results.filterIsInstance<SearchResult.Target>().size)
    }

    @Test
    fun withEveryTargetDisabledAKeywordIsJustPartOfTheQuery() {
        assertEquals(listOf(SearchResult.WebSearch("Google", "https://www.google.com/search?q=yt%20cats")), searchResults("yt cats", noTargets))
    }
}
