package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTargetsTest {
    private val targets = defaultSearchTargets()
    private val youtube = targets[0]

    @Test
    fun defaultsAreTheFourInOrder() {
        assertEquals(listOf("youtube", "maps", "play", "wikipedia"), targets.map { it.id })
        assertEquals(listOf("yt", "maps", "play", "wiki"), targets.map { it.keyword })
        assertEquals(listOf("YouTube", "Maps", "Play Store", "Wikipedia"), targets.map { it.name })
        assertEquals("https://www.youtube.com/results?search_query=%s", youtube.url)
        assertEquals("https://www.google.com/maps/search/?api=1&query=%s", targets[1].url)
        assertEquals("https://play.google.com/store/search?q=%s&c=apps", targets[2].url)
        assertEquals("https://en.wikipedia.org/wiki/Special:Search?search=%s", targets[3].url)
        assertTrue(targets.all { it.enabled && it.builtIn })
        assertFalse(SearchTarget("custom-1", "X", "https://x.com/?q=%s").builtIn)
    }

    @Test
    fun urlForEncodesTheTerm() {
        assertEquals("https://www.youtube.com/results?search_query=cats%20%26%20dogs", youtube.urlFor("cats & dogs"))
        assertNull(youtube.urlFor("  "))
        assertNull(youtube.copy(url = "https://example.com").urlFor("cats"))
    }

    @Test
    fun keywordTargetMatches() {
        assertEquals(youtube to "cats", keywordTarget("yt cats", targets))
        assertEquals(youtube to "cats", keywordTarget("  YT  cats ", targets))
        assertEquals(youtube to "", keywordTarget("yt ", targets))
        assertNull(keywordTarget("yt", targets))
        assertNull(keywordTarget("ytcats", targets))
        assertNull(keywordTarget("cats", targets))
        assertNull(keywordTarget("wikipedia x", targets))
        assertNull(keywordTarget("yt cats", targets.map { if (it.id == "youtube") it.copy(enabled = false) else it }))
    }

    @Test
    fun keywordValidity() {
        assertTrue(isValidKeyword(""))
        assertTrue(isValidKeyword("yt"))
        assertTrue(isValidKeyword("w2"))
        assertFalse(isValidKeyword("y t"))
        assertFalse(isValidKeyword("yt!"))
        assertFalse(isValidKeyword("abcdefghijk"))
    }

    private val kagi = SearchConfig(SearchEngine.Custom, "https://kagi.com/search?q=%s")
    private val ddgImages = "https://duckduckgo.com/?q=%s&ia=images"

    @Test
    fun searchConfigDefaultsAreGoogleNoCustomUrlAndTheFourTargets() {
        assertEquals(SearchEngine.Google, SearchConfig().engine)
        assertEquals("", SearchConfig().customUrl)
        assertEquals(defaultSearchTargets(), SearchConfig().targets)
    }

    @Test
    fun webSearchUrlEncodesTheQueryForEachEngine() {
        assertEquals("https://www.google.com/search?q=cats%20%26%20dogs", SearchConfig().webSearchUrl("cats & dogs"))
        assertEquals("https://duckduckgo.com/?q=a%20b", SearchConfig(SearchEngine.DuckDuckGo).webSearchUrl("a b"))
        assertEquals("https://www.bing.com/search?q=a%20b", SearchConfig(SearchEngine.Bing).webSearchUrl("a b"))
        assertEquals("https://kagi.com/search?q=x", kagi.webSearchUrl("x"))
        val twice = kagi.copy(customUrl = "https://e.com/?a=%s&b=%s")
        assertEquals("https://e.com/?a=hi&b=hi", twice.webSearchUrl("hi"))
    }

    @Test
    fun webSearchUrlIsNullForABlankQueryOrABadCustomUrl() {
        assertNull(SearchConfig().webSearchUrl("  "))
        assertNull(kagi.copy(customUrl = "https://kagi.com/search").webSearchUrl("x"))
        assertNull(kagi.copy(customUrl = "ftp://kagi.com/?q=%s").webSearchUrl("x"))
    }

    @Test
    fun searchEngineNameIsTheLabelOrTheCustomHost() {
        assertEquals("Google", SearchConfig().searchEngineName())
        assertEquals("DuckDuckGo", SearchConfig(SearchEngine.DuckDuckGo).searchEngineName())
        assertEquals("kagi.com", kagi.copy(customUrl = "https://www.kagi.com/search?q=%s").searchEngineName())
        assertNull(kagi.copy(customUrl = "kagi.com").searchEngineName())
    }

    @Test
    fun addSearchTargetAppendsWithACustomId() {
        val s = SearchConfig().addSearchTarget("DDG", ddgImages, "img")
        assertEquals(5, s.targets.size)
        val added = s.targets.last()
        assertTrue(added.id.startsWith("custom-"))
        assertEquals(SearchTarget(added.id, "DDG", ddgImages, "img", true), added)
    }

    @Test
    fun addSearchTargetIgnoresBadInput() {
        val s = SearchConfig()
        assertEquals(s, s.addSearchTarget("X", ddgImages, "YT"))
        assertEquals(s, s.addSearchTarget("X", "https://example.com", "x"))
        assertEquals(s, s.addSearchTarget(" ", ddgImages, "x"))
        assertEquals(s, s.addSearchTarget("X", ddgImages, "a b"))
    }

    @Test
    fun updateRemoveMoveAndEnable() {
        val s = SearchConfig()
        val u = s.updateSearchTarget("youtube", "YT", ddgImages, "yy")
        assertEquals(SearchTarget("youtube", "YT", ddgImages, "yy", true), u.targets[0])
        assertEquals(s, s.updateSearchTarget("youtube", "YT", ddgImages, "maps"))
        assertEquals(s, s.updateSearchTarget("nope", "YT", ddgImages, "yy"))
        assertEquals(s, s.removeSearchTarget("youtube"))
        val added = s.addSearchTarget("DDG", ddgImages, "")
        assertEquals(s, added.removeSearchTarget(added.targets.last().id))
        assertEquals(listOf("maps", "youtube", "play", "wikipedia"), s.moveSearchTarget("youtube", 1).targets.map { it.id })
        assertEquals(listOf("youtube", "maps", "play", "wikipedia"), s.moveSearchTarget("youtube", -1).targets.map { it.id })
        assertEquals(listOf("youtube", "maps", "play", "wikipedia"), s.moveSearchTarget("wikipedia", 1).targets.map { it.id })
        assertEquals(listOf("youtube", "wikipedia", "maps", "play"), s.moveSearchTarget("wikipedia", -2).targets.map { it.id })
        assertFalse(s.setSearchTargetEnabled("maps", false).targets[1].enabled)
        assertTrue(s.setSearchTargetEnabled("maps", false).setSearchTargetEnabled("maps", true).targets[1].enabled)
    }

    @Test
    fun keywordsAreTakenOnlyWithinOneConfig() {
        // Taken in a config that has YouTube on yt, free in one that moved YouTube to tube.
        val two = SearchConfig()
        assertEquals(two, two.addSearchTarget("Videos", ddgImages, "yt"))
        val one = two.updateSearchTarget("youtube", "YouTube", youtube.url, "tube").addSearchTarget("Videos", ddgImages, "yt")
        assertEquals("yt", one.targets.last().keyword)
        assertEquals("yt", two.targets[0].keyword)
    }
}
