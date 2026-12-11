package com.paul.launcher

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.paul.launcher.ui.theme.LauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h2800dp-xxhdpi")
class SearchSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(LauncherSettings())

    private val opened = mutableListOf<String>()
    private var backs = 0

    /** The page edits the Apps drawer's search bar. */
    private fun show(id: String = "apps") {
        compose.setContent { LauncherTheme { SearchPage(state, id, { state = it }, onBack = { backs++ }, onOpenPage = { opened += it }) } }
    }

    private fun showList() {
        compose.setContent { LauncherTheme { SearchBarsPage(state, { opened += it }, onBack = { backs++ }) } }
    }

    /** Home holding a Search item too, so it is a second search bar. */
    private fun withHomeBar(s: LauncherSettings = LauncherSettings()) =
        s.copy(drawers = s.drawers.map { if (it.id == HOME_ID) it.copy(items = it.items + GridItem(Section.Search, 0, 0, 4, 1)) else it })

    private val search get() = state.searchOf("apps")

    /** The defaults with [search] on the Apps drawer. */
    private fun withSearch(search: SearchConfig) = LauncherSettings().updateSearch("apps") { search }

    private val urlError = "Use an http(s) address with %s where the search goes"

    @Test
    fun theFourEnginesShowWithTheCurrentOneSelected() {
        show()

        compose.onNodeWithText("Web search").assertIsDisplayed()
        compose.onNodeWithText("Google").assertIsSelected()
        compose.onNodeWithText("DuckDuckGo").assertIsNotSelected()
        compose.onNodeWithText("Bing").assertIsNotSelected()
        compose.onNodeWithText("Custom").assertIsNotSelected()
    }

    @Test
    fun tappingDuckDuckGoStoresIt() {
        show()
        compose.onNodeWithText("DuckDuckGo").performClick()

        assertEquals(SearchEngine.DuckDuckGo, search.engine)
        assertEquals(SearchConfig(), state.searchOf(HOME_ID))
        compose.onNodeWithText("DuckDuckGo").assertIsSelected()
    }

    @Test
    fun itShowsItsOwnDrawersEngine() {
        state = LauncherSettings().updateSearch(HOME_ID) { SearchConfig(SearchEngine.Bing) }.updateSearch("apps") { SearchConfig(SearchEngine.DuckDuckGo) }
        show()

        compose.onNodeWithText("DuckDuckGo").assertIsSelected()
        compose.onNodeWithText("Bing").assertIsNotSelected()
    }

    @Test
    fun theUrlFieldShowsOnlyForCustom() {
        show()
        compose.onNodeWithText("Search URL").assertDoesNotExist()
        compose.onNodeWithText("Custom").performClick()

        compose.onNodeWithText("Search URL").assertIsDisplayed()
    }

    @Test
    fun typingSavesTheCustomUrl() {
        state = withSearch(SearchConfig(SearchEngine.Custom))
        show()
        compose.onNodeWithText("Search URL").performTextInput("https://kagi.com/search?q=%s")

        assertEquals("https://kagi.com/search?q=%s", search.customUrl)
    }

    @Test
    fun theErrorShowsOnlyForAnInvalidNonEmptyUrl() {
        state = withSearch(SearchConfig(SearchEngine.Custom))
        show()
        compose.onNodeWithText(urlError).assertDoesNotExist()
        compose.onNodeWithText("Search URL").performTextInput("https://example.com")
        compose.onNodeWithText(urlError).assertIsDisplayed()
    }

    @Test
    fun noErrorForAValidUrl() {
        state = withSearch(SearchConfig(SearchEngine.Custom, "https://example.com/?q=%s"))
        show()

        compose.onNodeWithText(urlError).assertDoesNotExist()
    }

    @Test
    fun theGroupListsTheFourTargetsWithKeywords() {
        show()
        compose.onNodeWithText("Search targets").assertIsDisplayed()
        for (n in listOf("YouTube", "Maps", "Play Store", "Wikipedia", "yt", "wiki")) compose.onNodeWithText(n).assertIsDisplayed()
    }

    // The first three switches are the Look section's: Show icon, Show hint and the bar's Show title.
    @Test
    fun togglingYouTubeDisablesIt() {
        show()
        compose.onAllNodes(isToggleable())[3].performClick()
        assertEquals(false, search.targets[0].enabled)
    }

    @Test
    fun moveDownOnYouTubePutsMapsFirst() {
        show()
        compose.onAllNodesWithContentDescription("Move down")[0].performClick()
        assertEquals("maps", search.targets[0].id)
        assertEquals(3, compose.onAllNodesWithContentDescription("Move up").fetchSemanticsNodes().size)
    }

    @Test
    fun theFirstRowHasNoMoveUp() {
        show()
        assertEquals(3, compose.onAllNodesWithContentDescription("Move up").fetchSemanticsNodes().size)
        assertEquals(3, compose.onAllNodesWithContentDescription("Move down").fetchSemanticsNodes().size)
    }

    @Test
    fun addingATargetSavesIt() {
        show()
        compose.onNodeWithText("Add search target").performClick()
        compose.onNodeWithText("Name").performTextInput("DuckDuckGo Images")
        compose.onNodeWithText("Search URL").performTextInput("https://duckduckgo.com/?q=%s&ia=images")
        compose.onNodeWithText("Keyword (optional)").performTextInput("img")
        compose.onNodeWithText("Save").performClick()

        val added = search.targets.last()
        assertEquals(5, search.targets.size)
        assertEquals(listOf("DuckDuckGo Images", "https://duckduckgo.com/?q=%s&ia=images", "img"), listOf(added.name, added.url, added.keyword))
    }

    @Test
    fun aTakenKeywordDisablesSave() {
        show()
        compose.onNodeWithText("Add search target").performClick()
        compose.onNodeWithText("Name").performTextInput("X")
        compose.onNodeWithText("Search URL").performTextInput("https://x.com/?q=%s")
        compose.onNodeWithText("Keyword (optional)").performTextInput("yt")

        compose.onNodeWithText("Already used by YouTube").assertIsDisplayed()
        compose.onNodeWithText("Save").assertIsNotEnabled()
    }

    @Test
    fun deleteShowsForOwnTargetsOnly() {
        state = withSearch(SearchConfig().addSearchTarget("Mine", "https://x.com/?q=%s", ""))
        show()
        compose.onNodeWithText("YouTube").performClick()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Mine").performClick()
        compose.onNodeWithText("Delete").performClick()

        assertEquals(4, search.targets.size)
    }

    private val defaultSummary = "Google · YouTube, Maps, Play Store, Wikipedia"

    @Test
    fun theListShowsEachBarWithItsEngineAndEnabledTargets() {
        val noTargets = SearchConfig(SearchEngine.Bing).let { c -> c.copy(targets = c.targets.map { it.copy(enabled = false) }) }
        state = withHomeBar().updateSearch(HOME_ID) { noTargets }
        showList()

        compose.onNodeWithText("Each search bar has its own search engine and targets. A drawer gets a search bar from its page.").assertIsDisplayed()
        compose.onNodeWithText("Bing").assertIsDisplayed()
        compose.onNodeWithText(defaultSummary).assertIsDisplayed()
        compose.onNodeWithText("Apps").assertIsDisplayed()
    }

    @Test
    fun aDrawerWithoutSearchIsNotListed() {
        state = LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER, DrawerConfig("d2", "Plain", emptyMap(), DrawerBackground.Theme, emptyList())))
        showList()

        compose.onNodeWithText("Plain").assertDoesNotExist()
        compose.onNodeWithText("Apps").assertIsDisplayed()
    }

    @Test
    fun withNoBarsTheListSaysSo() {
        state = LauncherSettings().let { s -> s.copy(drawers = s.drawers.map { it.copy(items = it.items.filter { i -> i.section != Section.Search }) }) }
        showList()

        compose.onNodeWithText("No drawer has a search bar yet. Add one from a drawer's page.").assertIsDisplayed()
    }

    @Test
    fun aRedirectingBarShowsWhereItOpens() {
        state = withHomeBar().let { s -> s.copy(drawers = s.drawers.map { if (it.id == HOME_ID) it.copy(searchTap = "apps") else it }) }
        showList()
        compose.onNodeWithText("Opens Apps's search").assertIsDisplayed()
    }

    @Test
    fun tappingARowOpensThatBarsPage() {
        state = withHomeBar()
        showList()
        compose.onNodeWithContentDescription("Open Home").performClick()

        assertEquals(listOf(searchPage(HOME_ID)), opened)
    }

    @Test
    fun aBarsPageIsTitledByItsDrawer() {
        state = withHomeBar()
        show(HOME_ID)
        compose.onNodeWithText("Home search").assertIsDisplayed()
    }

    @Test
    fun aRedirectingBarsPageShowsTheHintAndAChipToTheTarget() {
        state = withHomeBar().let { s -> s.copy(drawers = s.drawers.map { if (it.id == HOME_ID) it.copy(searchTap = "apps") else it }) }
        show(HOME_ID)

        compose.onNodeWithText("Tapping this bar opens Apps's search, so Apps's settings apply here").assertIsDisplayed()
        compose.onNodeWithText("Web search").assertIsDisplayed()
        compose.onNodeWithText("Apps search").performClick()
        assertEquals(listOf(searchPage("apps")), opened)
    }

    @Test
    fun noHintWithoutARedirect() {
        show()
        compose.onNodeWithText("Apps search").assertIsDisplayed() // the title only
        compose.onAllNodesWithText("Apps search").assertCountEquals(1)
    }

    @Test
    fun aChangeOnHomeLeavesAppsAlone() {
        state = withHomeBar()
        show(HOME_ID)
        compose.onNodeWithText("Bing").performClick()

        assertEquals(SearchEngine.Bing, state.searchOf(HOME_ID).engine)
        assertEquals(SearchConfig(), state.searchOf("apps"))
    }

    @Test
    fun drawerSettingsOpensTheDrawersPage() {
        show()
        compose.onNodeWithText("Drawer settings").performClick()
        assertEquals(listOf(drawerPage("apps")), opened)
    }

    @Test
    fun copyIsAbsentWithOneBar() {
        show()
        compose.onNodeWithText("Copy from another search bar").assertDoesNotExist()
    }

    @Test
    fun copyListsTheOtherBarAndCopiesItsConfig() {
        state = withHomeBar().updateSearch(HOME_ID) { SearchConfig(SearchEngine.DuckDuckGo).addSearchTarget("Mine", "https://x.com/?q=%s", "") }
        show()
        compose.onNodeWithText("Copy from another search bar").performClick()

        compose.onNodeWithText("Home").assertIsDisplayed()
        compose.onAllNodesWithText("DuckDuckGo").assertCountEquals(2) // the engine rows, and Home's in the dialog
        compose.onNodeWithText("Home").performClick()

        assertEquals(state.searchOf(HOME_ID), state.searchOf("apps"))
        assertEquals(SearchEngine.DuckDuckGo, search.engine)
    }

    @Test
    fun copyCancelLeavesTheConfig() {
        state = withHomeBar().updateSearch(HOME_ID) { SearchConfig(SearchEngine.Bing) }
        show()
        compose.onNodeWithText("Copy from another search bar").performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(SearchConfig(), search)
        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun opaqueIsSelectedOnAThemeDrawer() {
        state = LauncherSettings().setBackground("apps", DrawerBackground.Theme)
        show()
        compose.onNodeWithText("Opaque").assertIsSelected()
        compose.onNodeWithText("Translucent").assertIsNotSelected()
    }

    @Test
    fun translucentIsSelectedOnAWallpaperDrawer() {
        state = LauncherSettings().setBackground("apps", DrawerBackground.Wallpaper)
        show()
        compose.onNodeWithText("Translucent").assertIsSelected()
        compose.onNodeWithText("Opaque").assertIsNotSelected()
    }

    @Test
    fun tappingTranslucentSavesItForThatDrawerOnly() {
        state = withHomeBar().setBackground("apps", DrawerBackground.Theme)
        show()
        compose.onNodeWithText("Translucent").performClick()

        assertEquals(SearchFill.Translucent, search.look.fill)
        assertEquals(SearchLook(), state.searchOf(HOME_ID).look)
        compose.onNodeWithText("Translucent").assertIsSelected()
    }

    @Test
    fun togglingShowIconOffSavesIt() {
        show()
        compose.onNodeWithText("Show search icon").performClick()
        assertEquals(false, search.look.showIcon)
        assertEquals(true, search.look.showHint)
    }

    @Test
    fun togglingShowHintOffSavesIt() {
        show()
        compose.onNodeWithText("Show hint text").performClick()
        assertEquals(false, search.look.showHint)
        assertEquals(true, search.look.showIcon)
    }

    @Test
    fun copyingAnotherBarsSettingsBringsItsLook() {
        val look = SearchLook(SearchFill.Translucent, showIcon = false, showHint = false)
        state = withHomeBar().updateSearch(HOME_ID) { it.copy(look = look) }
        show()
        compose.onNodeWithText("Copy from another search bar").performClick()
        compose.onNodeWithText("Home").performClick()

        assertEquals(look, search.look)
    }

    @Test
    fun anUnknownDrawerGoesBack() {
        show("gone")
        compose.waitForIdle()
        assertEquals(1, backs)
    }

    @Test
    fun copyingAnotherBarsSettingsBringsItsSearchWithStyle() {
        state = withHomeBar().updateSearch(HOME_ID) { it.copy(withStyle = SearchWithStyle.List) }
        show()
        compose.onNodeWithText("Copy from another search bar").performClick()
        compose.onNodeWithText("Home").performClick()

        assertEquals(SearchWithStyle.List, search.withStyle)
    }

    @Test
    fun theSearchBarPageHasNoSearchWithOrQuickResultsSectionButOneLookChoice() {
        show()
        compose.onNodeWithText("App shortcuts").assertDoesNotExist()
        compose.onNodeWithText("Row of icons").assertDoesNotExist()
        compose.onAllNodesWithTag(LookTilesTag).assertCountEquals(1)
    }

    @Test
    fun theSearchBarLookChoicesSaveInTheBarLookOnly() {
        state = withHomeBar()
        show()
        compose.onNodeWithText("Translucent card").performClick()
        assertEquals(AppBoxStyle.Card, search.barLook.style)
        assertEquals(false, search.barLook.opaque)
        compose.onNodeWithText("Bare").performClick()
        assertEquals(AppBoxStyle.Bare, search.barLook.style)
        assertEquals(ItemLook(), search.withLook)
        assertEquals(ItemLook(), search.quickLook)
        assertEquals(state.searchOf(HOME_ID), LauncherSettings().searchOf(HOME_ID))
    }

    @Test
    fun searchWithRowOpensItsPage() {
        show()
        compose.onNodeWithText("Search with").performClick()
        assertEquals(listOf(searchWithPage("apps")), opened)
    }

    @Test
    fun quickResultsRowOpensItsPage() {
        show()
        compose.onNodeWithText("Quick results").performClick()
        assertEquals(listOf(quickResultsPage("apps")), opened)
    }

    @Test
    fun theSearchWithPageIsTitledByItsDrawer() {
        showWith()
        compose.onNodeWithText("Search with: Apps").assertExists()
    }

    @Test
    fun theQuickResultsPageIsTitledByItsDrawer() {
        showQuick()
        compose.onNodeWithText("Quick results: Apps").assertExists()
    }

    private fun showWith(id: String = "apps") {
        compose.setContent { LauncherTheme { SearchWithPage(state, id, { state = it }, onBack = { backs++ }) } }
    }

    private fun showQuick(id: String = "apps") {
        compose.setContent { LauncherTheme { QuickResultsPage(state, id, { state = it }, onBack = { backs++ }) } }
    }

    @Test
    fun theSearchWithStyleDefaultsToRowOfIcons() {
        showWith()
        compose.onNodeWithText("Row of icons").assertIsSelected()
        compose.onNodeWithText("List").assertIsNotSelected()
    }

    @Test
    fun tappingListSavesTheStyleForThatDrawerOnly() {
        state = withHomeBar()
        showWith()
        compose.onNodeWithText("List").performClick()

        assertEquals(SearchWithStyle.List, search.withStyle)
        assertEquals(SearchWithStyle.Icons, state.searchOf(HOME_ID).withStyle)
        compose.onNodeWithText("List").assertIsSelected()
    }

    @Test
    fun searchWithPageSavesItsLookAndScrollOnly() {
        state = withHomeBar()
        showWith()
        compose.onAllNodesWithTag(LookTilesTag).assertCountEquals(1)
        compose.onNodeWithText("Show title").performClick()
        assertEquals(ItemLook(showTitle = true), search.withLook)
        compose.onNodeWithText("Card").performClick()
        assertEquals(ItemLook(showTitle = true, style = AppBoxStyle.Card, opaque = true), search.withLook)
        scrollTag().assertCountEquals(1)
        scrollTag()[0].onChildren().filterToOne(hasText("Horizontal")).performClick()
        assertEquals(BoxScroll.Horizontal, search.withLook.scroll)
        assertEquals(ItemLook(), search.quickLook)
        assertEquals(ItemLook(), search.barLook)
        assertEquals(SearchConfig(), state.searchOf(HOME_ID))
    }

    @Test
    fun anUnknownDrawerGoesBackFromSearchWith() {
        showWith("gone")
        compose.waitForIdle()
        assertEquals(1, backs)
    }

    @Test
    fun anUnknownDrawerGoesBackFromQuickResults() {
        showQuick("gone")
        compose.waitForIdle()
        assertEquals(1, backs)
    }

    @Test
    fun theQuickResultsPageShowsThreeSwitchesOn() {
        showQuick()
        compose.onNodeWithText("What search shows besides apps").assertExists()
        listOf("Calculator", "App shortcuts", "Settings screens").forEach { compose.onNodeWithText(it).assertExists() }
        for (i in 0..2) compose.onAllNodes(isToggleable())[i].assertIsOn()
    }

    @Test
    fun tappingAppShortcutsSwitchesItOffForThatDrawerOnly() {
        state = withHomeBar()
        showQuick()
        compose.onNodeWithText("App shortcuts").performClick()

        assertEquals(QuickResultsConfig(shortcuts = false), search.quick)
        assertEquals(QuickResultsConfig(), state.searchOf(HOME_ID).quick)
    }

    @Test
    fun quickResultsPageSavesItsLookAndSnapOnly() {
        state = withHomeBar()
        showQuick()
        compose.onAllNodesWithTag(LookTilesTag).assertCountEquals(1)
        compose.onNodeWithText("Show title").performClick()
        assertEquals(ItemLook(showTitle = true), search.quickLook)
        compose.onNodeWithText("Card").performClick()
        assertEquals(ItemLook(showTitle = true, style = AppBoxStyle.Card, opaque = true), search.quickLook)
        compose.onNodeWithText("Snap to items").performClick()
        assertEquals(ScrollSnap.Item, search.quickLook.snap)
        compose.onNodeWithText("Snap to items").performClick()
        assertEquals(ScrollSnap.Free, search.quickLook.snap)
        assertEquals(ItemLook(), search.withLook)
        assertEquals(ItemLook(), search.barLook)
        assertEquals(SearchConfig(), state.searchOf(HOME_ID).copy(quickLook = ItemLook()))
    }

    private fun scrollTag() = compose.onAllNodesWithTag(BoxScrollTag)

    private val alpha = AppEntry("Alpha", "com.alpha", "com.alpha.Main")
    private val bravo = AppEntry("Bravo", "com.bravo", "com.bravo.Main")
    private val charlie = AppEntry("Charlie", "com.charlie", "com.charlie.Main")
    private val index = listOf(
        IndexedShortcut("com.alpha", "a1", "New tab", null, null),
        IndexedShortcut("com.bravo", "b1", "Compose", null, null),
    )

    private fun showQuickWithLink(opened: MutableList<String>) {
        compose.setContent { LauncherTheme { QuickResultsPage(state, "apps", { state = it }, onBack = { backs++ }, onOpenPage = { opened += it }) } }
    }

    private fun showApps(shortcuts: List<IndexedShortcut> = index, id: String = "apps") {
        compose.setContent { LauncherTheme { QuickResultsAppsPage(state, id, listOf(alpha, bravo, charlie), shortcuts, { state = it }, onBack = { backs++ }) } }
    }

    private fun withOff(keys: Set<String>) = state.updateSearch("apps") { it.copy(quick = it.quick.copy(shortcutsOff = keys)) }

    @Test
    fun theQuickResultsPageLinksToShortcutApps() {
        val opened = mutableListOf<String>()
        showQuickWithLink(opened)
        compose.onNodeWithText("Shortcut apps").assertExists()
        compose.onNodeWithText("All apps").assertExists()
        compose.onNodeWithText("Shortcut apps").performClick()
        assertEquals(listOf(quickResultsAppsPage("apps")), opened)
    }

    @Test
    fun theShortcutAppsLinkCountsTheAppsOff() {
        state = withOff(setOf(alpha.key, bravo.key))
        showQuickWithLink(mutableListOf())
        compose.onNodeWithText("2 apps off").assertExists()
        compose.onNodeWithText("All apps").assertDoesNotExist()
    }

    @Test
    fun theShortcutAppsLinkIsDeadWhileAppShortcutsIsOff() {
        state = state.updateSearch("apps") { it.copy(quick = it.quick.copy(shortcuts = false)) }
        val opened = mutableListOf<String>()
        showQuickWithLink(opened)
        compose.onNodeWithText("Shortcut apps").performClick()
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun theShortcutAppsPageListsOnlyAppsWithShortcuts() {
        showApps()
        compose.onNodeWithText("Shortcut apps: Apps").assertExists()
        compose.onNodeWithText("Alpha").assertExists()
        compose.onNodeWithText("Bravo").assertExists()
        compose.onNodeWithText("Charlie").assertDoesNotExist()
    }

    @Test
    fun untickingAnAppTurnsItsShortcutsOffForThatDrawerOnly() {
        state = withHomeBar()
        showApps()
        compose.onNodeWithText("Bravo").performClick()
        assertEquals(setOf(bravo.key), search.quick.shortcutsOff)
        assertEquals(QuickResultsConfig(), state.searchOf(HOME_ID).quick)
        compose.onNodeWithText("Bravo").performClick()
        assertEquals(emptySet<String>(), search.quick.shortcutsOff)
    }

    @Test
    fun theAllAppsSwitchTurnsEveryListedAppOffAndOn() {
        showApps()
        compose.onAllNodes(isToggleable())[0].assertIsOn()
        compose.onNodeWithText("All apps").performClick()
        assertEquals(setOf(alpha.key, bravo.key), search.quick.shortcutsOff)
        compose.onAllNodes(isToggleable())[0].assertIsOff()
        compose.onNodeWithText("All apps").performClick()
        assertEquals(emptySet<String>(), search.quick.shortcutsOff)
    }

    @Test
    fun withNoShortcutsTheShortcutAppsPageShowsAHint() {
        showApps(shortcuts = emptyList())
        compose.onNodeWithText("No app shortcuts found. They show once this launcher is your default home app.").assertExists()
        compose.onNodeWithText("All apps").assertDoesNotExist()
        compose.onAllNodes(isToggleable()).assertCountEquals(0)
    }

    @Test
    fun anUnknownDrawerGoesBackFromShortcutApps() {
        showApps(id = "gone")
        compose.waitForIdle()
        assertEquals(1, backs)
    }
}
