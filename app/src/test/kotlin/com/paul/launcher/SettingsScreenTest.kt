package com.paul.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.BackEventCompat
import android.appwidget.AppWidgetManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.Lifecycle
import com.github.takahirom.roborazzi.captureRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import androidx.compose.ui.test.assertTextEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp")
class SettingsScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(LauncherSettings())
    private var backs = 0
    private var returns = 0

    private fun show(openPage: String? = null, apps: List<AppEntry> = emptyList(), shortcuts: List<IndexedShortcut> = emptyList(), onEditLayout: ((String) -> Unit)? = null) {
        compose.setContent {
            LauncherTheme {
                SettingsScreen(state, { state = it }, onBack = { backs++ }, onReturnToLauncher = { returns++ }, onEditLayout = onEditLayout, openPage = openPage, apps = apps, shortcuts = shortcuts)
            }
        }
    }

    private fun systemBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1280dp-h800dp")
    fun expandedWidthShowsTheDrawersListBesideTheSelectedDrawersPage() {
        show()
        openDrawersPage()
        compose.onNodeWithContentDescription("Open Apps").performClick()

        compose.onNodeWithContentDescription("Open Home").assertIsDisplayed()
        compose.onNodeWithText("Name").assertIsDisplayed()
        val list = compose.onNodeWithContentDescription("Open Home").getBoundsInRoot()
        val name = compose.onNodeWithText("Name").getBoundsInRoot()
        assertTrue("${list.right} <= ${name.left}", list.right <= name.left)
        // Unclipped size: the detail pane is at most 600 dp wide, its page margins included.
        val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode()
        assertTrue("${field.size.width / compose.density.density}", field.size.width / compose.density.density <= 600f)
        // Picking another drawer swaps the detail without leaving the page.
        compose.onNode(hasSetTextAction()).assertTextEquals("Name", "Apps")
        compose.onNodeWithContentDescription("Open Home").performClick()
        compose.onNode(hasSetTextAction()).assertTextEquals("Name", "Home")
        systemBack()
        compose.onNodeWithText("Name").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open Home").assertIsDisplayed()
        assertEquals(0, backs)
        assertEquals(0, returns)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1280dp-h800dp")
    fun expandedPickingAnotherDrawerOnARequestedDrawerPageKeepsItALauncherPage() {
        show(openPage = drawerPage("apps"))
        compose.onNodeWithContentDescription("Open Home").performClick()
        compose.onNode(hasSetTextAction()).assertTextEquals("Name", "Home")

        systemBack()
        assertEquals(1, returns)
        assertEquals(0, backs)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1280dp-h800dp")
    fun expandedTheListsArrowOnARequestedDrawerPageReturnsToTheLauncher() {
        show(openPage = drawerPage("apps"))
        val arrow = compose.onAllNodesWithContentDescription("Back")[0]
        // The list pane's arrow, not the detail pane's.
        assertTrue(arrow.getBoundsInRoot().left < 360.dp)
        arrow.performClick()

        assertEquals(1, returns)
        assertEquals(0, backs)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1280dp-h800dp")
    fun expandedListEndsWithAnAddDrawerRowThatAddsADrawer() {
        show(openPage = DRAWERS_PAGE)

        val add = compose.onNodeWithContentDescription("Add drawer")
        add.assertIsDisplayed()
        // A list row right under the last drawer, as wide as the drawers' rows, not a floating button.
        val last = compose.onNodeWithContentDescription("Open Apps").getBoundsInRoot()
        val row = add.getBoundsInRoot()
        assertTrue("${row.top} vs ${last.bottom}", row.top >= last.bottom && row.top - last.bottom < 32.dp)
        assertEquals(last.right - last.left, row.right - row.left)
        val before = state.drawers.size
        add.performClick()
        assertEquals(before + 1, state.drawers.size)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1280dp-h800dp")
    fun expandedScreenshot() {
        show(openPage = drawerPage("apps"))

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/SettingsScreen_expanded.png")
    }

    @Test
    fun compactWidthShowsOnlyTheDrawerPage() {
        show(openPage = drawerPage("apps"))

        compose.onNodeWithText("Name").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open Home").assertDoesNotExist()
    }

    @Test
    fun backupIsTheLastCategoryAndOpensItsPage() {
        show()

        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        assertTrue(compose.onNodeWithText("Backup").getBoundsInRoot().top > compose.onNodeWithText("Theme").getBoundsInRoot().top)
        compose.onNodeWithText("Backup").performClick()
        compose.onNodeWithText("Export settings").assertIsDisplayed()
        compose.onNodeWithText("Import settings").assertIsDisplayed()
        systemBack()
        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test
    fun appBoxesCategoryOpensItsPageAndBackReturns() {
        show()

        compose.onNodeWithText("All apps (docked)").assertDoesNotExist()
        compose.onNodeWithText("All apps").assertIsDisplayed()
        compose.onNodeWithText("App boxes").performClick()
        compose.onNodeWithContentDescription("Open All apps").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open All apps").performClick()
        compose.onNodeWithText("Show as tabs").assertIsDisplayed()
        systemBack()
        compose.onNodeWithContentDescription("Open All apps").assertIsDisplayed()
        systemBack()
        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test
    fun searchCategorySitsBetweenGroupsAndThemeAndOpensItsPage() {
        show()

        val top = { t: String -> compose.onNodeWithText(t).getBoundsInRoot().top }
        assertTrue(top("Groups") < top("Search") && top("Search") < top("Theme"))
        compose.onNodeWithText("Apps").assertIsDisplayed()
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Each search bar has its own search engine and targets. A drawer gets a search bar from its page.").assertIsDisplayed()
        systemBack()
        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        assertEquals(0, backs)
    }

    private fun withHomeBar() =
        state.copy(drawers = state.drawers.map { if (it.id == HOME_ID) it.copy(items = it.items + GridItem(Section.Search, 0, 0, 4, 1)) else it })

    @Test
    fun searchSummaryNamesTheBarDrawersOrSaysNone() {
        state = withHomeBar()
        show()
        compose.onNodeWithText("Home, Apps").assertIsDisplayed()
    }

    @Test
    fun searchSummarySaysNoSearchBars() {
        state = state.copy(drawers = state.drawers.map { it.copy(items = it.items.filter { i -> i.section != Section.Search }) })
        show()
        compose.onNodeWithText("No search bars").assertIsDisplayed()
    }

    @Test
    fun searchListOpensABarsPageAndBackWalksOut() {
        state = withHomeBar()
        show()
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithContentDescription("Open Home").performClick()
        compose.onNodeWithText("Home search").assertIsDisplayed()
        compose.onNodeWithText("Web search").performScrollTo().assertIsDisplayed()
        systemBack()
        compose.onNodeWithContentDescription("Open Apps").assertIsDisplayed()
        systemBack()
        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test
    fun openPageSearchBarOpensItsPageAndBackReturnsToTheLauncher() {
        show(openPage = searchPage("apps"))
        compose.onNodeWithText("Apps search").assertIsDisplayed()
        systemBack()
        assertEquals(1, returns)
        assertEquals(0, backs)
    }

    @Test
    fun openPageSearchWithShowsItsPage() {
        show(openPage = searchWithPage("apps"))
        compose.onNodeWithText("Search with: Apps").assertIsDisplayed()
        compose.onNodeWithText("List").assertIsDisplayed()
        compose.onAllNodesWithTag(LookTilesTag).assertCountEquals(1)
    }

    @Test
    fun openPageQuickResultsShowsItsPage() {
        show(openPage = quickResultsPage("apps"))
        compose.onNodeWithText("Quick results: Apps").assertIsDisplayed()
        compose.onNodeWithText("App shortcuts").assertIsDisplayed()
    }

    private val alpha = AppEntry("Alpha", "com.alpha", "com.alpha.Main")
    private val alphaShortcuts = listOf(IndexedShortcut("com.alpha", "a1", "New tab", null, null))

    @Test
    fun openPageShortcutAppsShowsItsPage() {
        show(openPage = quickResultsAppsPage("apps"), apps = listOf(alpha), shortcuts = alphaShortcuts)
        compose.onNodeWithText("Shortcut apps: Apps").assertIsDisplayed()
        compose.onNodeWithText("Alpha").assertIsDisplayed()
    }

    @Test
    fun tappingShortcutAppsOnTheQuickResultsPageOpensItsPage() {
        show(openPage = quickResultsPage("apps"), apps = listOf(alpha), shortcuts = alphaShortcuts)
        compose.onNodeWithText("Shortcut apps").performClick()
        compose.onNodeWithText("Shortcut apps: Apps").assertIsDisplayed()
        // Opened from the requested page: Back goes to it first, then to the launcher.
        systemBack()
        compose.onNodeWithText("Quick results: Apps").assertIsDisplayed()
        assertEquals(0, returns)
        systemBack()
        assertEquals(1, returns)
    }

    @Test
    fun theShortcutAppsPageOfAMissingDrawerGoesBackToTheLauncher() {
        show(openPage = quickResultsAppsPage("gone"), apps = listOf(alpha), shortcuts = alphaShortcuts)
        compose.waitForIdle()
        compose.onNodeWithText("Alpha").assertDoesNotExist()
        assertEquals(1, returns)
    }

    @Test
    fun theSearchWithPageOfAMissingDrawerGoesBackToTheLauncher() {
        show(openPage = searchWithPage("gone"))
        compose.waitForIdle()
        compose.onNodeWithText("List").assertDoesNotExist()
        assertEquals(1, returns)
    }

    @Test
    fun theQuickResultsPageOfAMissingDrawerGoesBackToTheLauncher() {
        show(openPage = quickResultsPage("gone"))
        compose.waitForIdle()
        compose.onNodeWithText("App shortcuts").assertDoesNotExist()
        assertEquals(1, returns)
    }

    private fun withWidgets() = LauncherSettings().let { base ->
        base.copy(drawers = base.drawers.map { it.copy(items = it.items + GridItem(Section.Widget(if (it.id == HOME_ID) 7 else 8), 0, 0, 2, 2)) })
    }

    @Test
    fun openPageWidgetShowsItsAppearanceRowsAndSavesOnlyThatWidgetsLook() {
        state = withWidgets()
        show(openPage = widgetPage(7))
        compose.onNodeWithText("Widget").assertIsDisplayed()
        compose.onNodeWithText("Translucent card").assertIsDisplayed()
        compose.onNodeWithText("Card").performClick()
        assertEquals(ItemLook(style = AppBoxStyle.Card, opaque = true), state.widgetLook(7))
        compose.onNodeWithText("Show title").performClick()

        assertEquals(true, state.widgetLook(7).showTitle)
        assertEquals(ItemLook(), state.widgetLook(8))
        systemBack()
        assertEquals(1, returns)
        assertEquals(0, backs)
    }

    @Test
    fun theWidgetAppearancePageIsTitledWithTheProvidersLabel() {
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addBoundWidget(7, widgetInfo("com.example", "Clock"))
        state = withWidgets()
        show(openPage = widgetPage(7))

        compose.onNodeWithText("Clock").assertIsDisplayed()
        compose.onNodeWithText("Widget").assertDoesNotExist()
    }

    @Test
    fun aWidgetNoDrawerHoldsSaysItIsNoLongerPlacedAndShowsNoRows() {
        state = withWidgets()
        show(openPage = widgetPage(99))

        compose.onNodeWithText("This widget is no longer placed").assertIsDisplayed()
        compose.onNodeWithText("Show title").assertDoesNotExist()
    }

    @Test
    fun theBarEditsItsOwnEngine() {
        state = withHomeBar().updateSearch(HOME_ID) { SearchConfig(SearchEngine.Bing) }.updateSearch("apps") { SearchConfig(SearchEngine.DuckDuckGo) }
        show(openPage = searchPage("apps"))
        compose.onNodeWithText("Google").performScrollTo().performClick()

        assertEquals(SearchConfig(), state.searchOf("apps"))
        assertEquals(SearchConfig(SearchEngine.Bing), state.searchOf(HOME_ID))
    }

    private fun openDrawersPage() = compose.onNodeWithText("Drawers").performClick()

    @Test
    fun pagesChangeThroughAnimatedContent() {
        show()
        compose.mainClock.autoAdvance = false
        openDrawersPage()
        compose.mainClock.advanceTimeBy(100)

        compose.onAllNodesWithText("Drawers").assertCountEquals(2)

        compose.mainClock.advanceTimeBy(300)
        compose.onAllNodesWithText("Drawers").assertCountEquals(1)
    }

    @Test
    fun listShowsDrawersAndThemeOnlyWithSummaries() {
        state = LauncherSettings(themedIcons = true).addDrawer("Today", 4, 8)
        show()

        compose.onNodeWithText("Settings").assertIsDisplayed()
        compose.onNodeWithText("Home screen").assertDoesNotExist()
        compose.onNodeWithText("Drawers").assertIsDisplayed()
        compose.onNodeWithText("Home, Apps, Today · swipe between them").assertIsDisplayed()
        compose.onNodeWithText("Theme").assertIsDisplayed()
        compose.onNodeWithText("Follow system · System colours (Material You) · Themed icons").assertIsDisplayed()
    }

    @Test
    fun summariesFollowTheSettings() {
        state = LauncherSettings(themeMode = ThemeMode.Dark, wallpaperColors = false)
        show()

        compose.onNodeWithText("Dark").assertIsDisplayed()
    }

    private fun openThemePage() = compose.onNodeWithText("Theme").performClick()

    @Test
    fun themePageShowsTheThreeModesWithTheCurrentOneSelected() {
        state = LauncherSettings(themeMode = ThemeMode.Dark)
        show()
        openThemePage()

        compose.onNodeWithText("Light").assertIsNotSelected()
        compose.onNodeWithText("Dark").assertIsSelected()
        compose.onNodeWithText("Follow system").assertIsNotSelected()
    }

    @Test
    fun themePageTappingDarkStoresDark() {
        show()
        openThemePage()
        compose.onNodeWithText("Dark").performClick()

        assertEquals(LauncherSettings(themeMode = ThemeMode.Dark), state)
    }

    @Test
    fun themePageTappingLightAndFollowSystemStoresThem() {
        state = LauncherSettings(themeMode = ThemeMode.Dark)
        show()
        openThemePage()
        compose.onNodeWithText("Light").performClick()
        assertEquals(ThemeMode.Light, state.themeMode)
        compose.onNodeWithText("Follow system").performClick()
        assertEquals(ThemeMode.System, state.themeMode)
    }

    @Test
    fun themePageSwitchesToggleTheirSettings() {
        show()
        openThemePage()
        compose.onNodeWithText("System colours (Material You)").performClick()
        assertEquals(false, state.wallpaperColors)
        compose.onNodeWithText("Themed icons").performClick()
        assertEquals(true, state.themedIcons)
        assertEquals(ThemeMode.System, state.themeMode)
    }

    @Test
    @Config(sdk = [30])
    fun themePageSwitchesAreDisabledBelowTheirSdk() {
        show()
        openThemePage()
        compose.onNodeWithText("System colours (Material You)").assertIsNotEnabled()
        compose.onNodeWithText("Themed icons").assertIsNotEnabled()

        compose.onNodeWithText("System colours (Material You)").performClick()
        compose.onNodeWithText("Themed icons").performClick()
        assertEquals(LauncherSettings(), state)
    }

    @Test
    @Config(sdk = [32])
    fun themedIconsSwitchNeedsAndroid13() {
        show()
        openThemePage()
        compose.onNodeWithText("System colours (Material You)").assertIsEnabled()
        compose.onNodeWithText("Themed icons").assertIsNotEnabled()
    }

    @Test
    fun drawersPageListsHomeFirstAndHomeCannotBeDeleted() {
        state = state.addDrawer("Today", 4, 8)
        show()
        openDrawersPage()

        val home = compose.onNodeWithContentDescription("Open Home").getBoundsInRoot()
        val apps = compose.onNodeWithContentDescription("Open Apps").getBoundsInRoot()
        val today = compose.onNodeWithContentDescription("Open Today").getBoundsInRoot()
        assertTrue(home.top < apps.top && apps.top < today.top)
        compose.onNodeWithContentDescription("Add drawer").assertIsDisplayed()

        compose.onNodeWithContentDescription("Open Home").performClick()
        compose.onNodeWithText("Name").assertIsDisplayed()
        compose.onNodeWithText("Delete drawer").assertDoesNotExist()
        compose.onNodeWithText("Home is always the home screen and can't be deleted.").assertIsDisplayed()
    }

    @Test
    fun homeRowAndPageShowAHouseIconInsteadOfText() {
        show()
        openDrawersPage()

        compose.onAllNodesWithContentDescription("Home screen", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Home screen").assertDoesNotExist()

        compose.onNodeWithContentDescription("Open Home").performClick()

        compose.onAllNodesWithContentDescription("Home screen", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Home screen").assertDoesNotExist()
    }

    @Test
    fun otherDrawersHaveNoHouseIcon() {
        show()
        openDrawersPage()

        compose.onNodeWithContentDescription("Open Apps").performClick()

        compose.onAllNodesWithContentDescription("Home screen", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun otherDrawerRowHasNoHouseIcon() {
        show()
        openDrawersPage()

        // Only Home's row carries the icon, not the Apps row.
        compose.onAllNodesWithContentDescription("Home screen", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun otherDrawersCanBeDeleted() {
        show()
        openDrawersPage()
        compose.onNodeWithContentDescription("Open Apps").performClick()

        compose.onNodeWithText("Delete drawer").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun addDrawerOpensItsPage() {
        show()
        openDrawersPage()
        compose.onNodeWithContentDescription("Add drawer").performClick()

        assertEquals(listOf("Home", "Apps", "Drawer 2"), state.drawers.map { it.name })
        compose.onNodeWithText("Delete drawer").performScrollTo().assertIsDisplayed()
        systemBack()
        compose.onNodeWithContentDescription("Add drawer").assertIsDisplayed()
    }

    @Test
    fun drawerRowsShowOnlyNameAndPreview() {
        state = LauncherSettings()
            .setGesture(HOME_ID, Gesture.SwipeDown, HOME_ID)
            .setBackground("apps", DrawerBackground.DimmedWallpaper).let { s ->
                s.copy(drawers = s.drawers.map { if (it.id == "apps") it.copy(items = stacked(Section.Search, ALL_APPS_ITEM, widget(7, 1, 2))) else it })
            }
        show()
        openDrawersPage()

        compose.onNodeWithText("Apps").assertIsDisplayed()
        listOf("background", "columns", "Search", "All apps", "Widget").forEach {
            compose.onAllNodesWithText(it, substring = true, ignoreCase = true).assertCountEquals(0)
        }
        compose.onAllNodesWithContentDescription("Down: Home", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun unreachableDrawerHasTheInfoIconAndItsPageTheNote() {
        val note = "No gesture opens this drawer yet. Pick it under another drawer's gestures."
        state = state.addDrawer("Notes", 4, 8)
        show()
        openDrawersPage()

        compose.onAllNodesWithContentDescription(note, useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithContentDescription("Open Notes").performClick()
        compose.onNodeWithText(note).performScrollTo().assertIsDisplayed()
        assertTrue(compose.onNodeWithText(note).getBoundsInRoot().top >= compose.onNodeWithText("Double-tap on an empty spot of Notes").getBoundsInRoot().bottom)
        assertTrue(compose.onNodeWithText(note).getBoundsInRoot().bottom <= compose.onNodeWithText("Background").getBoundsInRoot().top)
    }

    @Test
    fun reachableDrawerHasNeither() {
        show()
        openDrawersPage()

        // Home and Apps open each other by default.
        compose.onAllNodesWithContentDescription("No gesture opens this drawer yet. Pick it under another drawer's gestures.", useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithContentDescription("Open Apps").performClick()
        compose.onAllNodesWithText("No gesture opens this drawer yet. Pick it under another drawer's gestures.").assertCountEquals(0)
    }

    @Test
    fun drawerOpenedOnlyByHomesPinchOutIsReachable() {
        state = state.addDrawer("Notes", 4, 8).setGesture(HOME_ID, Gesture.PinchOut, "d1")
        show()
        openDrawersPage()

        compose.onAllNodesWithContentDescription("No gesture opens this drawer yet. Pick it under another drawer's gestures.", useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithContentDescription("Open Notes").performClick()
        compose.onAllNodesWithText("No gesture opens this drawer yet. Pick it under another drawer's gestures.").assertCountEquals(0)
    }

    @Test
    fun drawerRowsAreOneGroupTwoDpApart() {
        state = state.addDrawer("Today", 4, 8)
        show()
        openDrawersPage()
        val bounds = listOf("Home", "Apps", "Today").map { compose.onNodeWithContentDescription("Open $it").getBoundsInRoot() }

        bounds.zipWithNext { above, below ->
            assertEquals(2.dp.value, (below.top - above.bottom).value, 0.1f)
            assertEquals(above.left, below.left)
            assertEquals(above.right, below.right)
        }
    }

    @Test
    fun backWalksPageByPage() {
        show()
        openDrawersPage()
        compose.onNodeWithContentDescription("Open Apps").performClick()
        compose.onNodeWithText("Delete drawer").performScrollTo().assertIsDisplayed()

        systemBack()
        compose.onNodeWithContentDescription("Add drawer").assertIsDisplayed()
        systemBack()
        compose.onNodeWithText("Drawers").assertIsDisplayed()
        compose.onNodeWithText("Theme").assertIsDisplayed()
        assertEquals(0, backs)

        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    private fun swipe(progress: Float, edge: Int = BackEventCompat.EDGE_LEFT) {
        compose.runOnUiThread {
            val d = compose.activity.onBackPressedDispatcher
            d.dispatchOnBackStarted(BackEventCompat(0.1f, 0.5f, 0f, edge))
            d.dispatchOnBackProgressed(BackEventCompat(0.1f, 0.5f, progress, edge))
        }
        compose.waitForIdle()
    }

    @Test
    fun backSwipeShrinksTheDrawerPageAndCancelRestoresIt() {
        show()
        openDrawersPage()
        compose.onNodeWithContentDescription("Open Apps").performClick()
        val full = compose.onNodeWithText("Delete drawer").performScrollTo().getBoundsInRoot()

        swipe(1f)
        val shrunk = compose.onNodeWithText("Delete drawer").getBoundsInRoot()
        assertEquals(0.9f, (shrunk.right - shrunk.left).value / (full.right - full.left).value, 0.01f)

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        // It slides 8 dp toward the swipe's edge: the right edge's page sits 16 dp right of the left edge's.
        swipe(1f, BackEventCompat.EDGE_RIGHT)
        assertEquals(16f, (compose.onNodeWithText("Delete drawer").getBoundsInRoot().left - shrunk.left).value, 0.5f)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        val back = compose.onNodeWithText("Delete drawer").getBoundsInRoot()
        assertEquals((full.right - full.left).value, (back.right - back.left).value, 0.01f)
        assertEquals(0, backs)
    }

    @Test
    fun backSwipeCommitPopsToTheDrawersList() {
        show()
        openDrawersPage()
        compose.onNodeWithContentDescription("Open Apps").performClick()
        swipe(0.6f)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithContentDescription("Add drawer").assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test
    fun backPopsTheHomeDrawerThenDrawers() {
        show()
        openDrawersPage()
        compose.onNodeWithContentDescription("Open Home").performClick()
        compose.onNodeWithText("Home is always the home screen and can't be deleted.").assertIsDisplayed()

        systemBack()
        compose.onNodeWithContentDescription("Add drawer").assertIsDisplayed()
        systemBack()
        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        assertEquals(0, backs)
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun openingOnABoxsPageSitsOverTheListAndBackReturnsToTheLauncherOnce() {
        show(openPage = boxPage(ALL_APPS_BOX_ID))
        compose.onNodeWithText("Show as tabs").assertIsDisplayed()

        systemBack()
        assertEquals(1, returns)
        assertEquals(0, backs)
        // Still drawn while the window leaves; the stop shows the list under it, App boxes not in between.
        compose.onNodeWithText("Show as tabs").assertIsDisplayed()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        compose.onNodeWithText("Show as tabs").assertDoesNotExist()

        // A page the owner opens walks back as ever, never to the launcher.
        compose.onNodeWithText("App boxes").performClick()
        compose.onNodeWithContentDescription("Open All apps").performClick()
        compose.onNodeWithText("Show as tabs").assertIsDisplayed()
        systemBack()
        compose.onNodeWithContentDescription("Open All apps").assertIsDisplayed()
        systemBack()
        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        assertEquals(1, returns)
        assertEquals(0, backs)
        assertFalse(compose.activity.isFinishing)

        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
        assertEquals(1, returns)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1280dp-h800dp")
    fun expandedTheListsArrowOnADrawerOpenedFromARequestedBoxPageGoesBackToTheBoxPage() {
        state = state.copy(drawers = state.drawers.map { if (it.id == HOME_ID) it.copy(items = listOf(GridItem(Section.AppBox(ALL_APPS_BOX_ID), 0, 0, 4, 1))) else it })
        show(openPage = boxPage(ALL_APPS_BOX_ID))
        compose.onNodeWithText("Home").performScrollTo().performClick()

        compose.onAllNodesWithContentDescription("Back")[0].performClick()
        compose.onNodeWithText("Show as tabs").assertIsDisplayed()
        assertEquals(0, returns)
        assertEquals(0, backs)
    }

    @Test
    fun theListReplacesARequestedPageWithoutASlideOnceTheActivityStops() {
        show(openPage = boxPage(ALL_APPS_BOX_ID))
        systemBack()

        compose.mainClock.autoAdvance = false
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        // A slide would keep the box page on screen for 250 ms.
        compose.onNodeWithText("Show as tabs").assertDoesNotExist()
        compose.onNodeWithText("Export or import your layout").assertExists()
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun openingOnAnUnknownPageShowsTheListWithNothingUnderIt() {
        show(openPage = "nowhere")
        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()

        // No page of the screen's own to pop: Back leaves, as on the list.
        systemBack()
        assertTrue(compose.activity.isFinishing)
    }

    /** A raw tap at ([x], [y]) in the root, landing on whatever is there, a page still leaving included. */
    private fun tapAt(x: Dp, y: Dp) = compose.onRoot().performTouchInput { click(Offset(x.toPx(), y.toPx())) }

    @Test
    fun aSecondTapOnTheBackArrowWhileThePageLeavesStaysOnTheList() {
        show()
        openDrawersPage()
        val arrow = compose.onNodeWithContentDescription("Back").getBoundsInRoot()
        compose.mainClock.autoAdvance = false
        tapAt((arrow.left + arrow.right) / 2, (arrow.top + arrow.bottom) / 2)
        compose.mainClock.advanceTimeBy(50)
        // The leaving Drawers page's arrow takes it: there's no page under the list to pop.
        tapAt((arrow.left + arrow.right) / 2, (arrow.top + arrow.bottom) / 2)
        compose.mainClock.advanceTimeBy(500)
        compose.mainClock.autoAdvance = true

        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test
    fun aSecondTapOnARowDoesNotOpenItTwice() {
        show()
        openDrawersPage()
        val row = compose.onNodeWithContentDescription("Open Apps").getBoundsInRoot()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Open Apps").performClick()
        compose.mainClock.advanceTimeBy(50)
        // A second tap on the same spot while the drawer's page slides in.
        tapAt(row.left + 40.dp, (row.top + row.bottom) / 2)
        compose.mainClock.advanceTimeBy(500)
        compose.mainClock.autoAdvance = true

        systemBack()
        compose.onNodeWithContentDescription("Add drawer").assertIsDisplayed()
    }

    @Test
    fun theBackStackSurvivesRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            LauncherTheme { SettingsScreen(state, { state = it }, onBack = { backs++ }, onReturnToLauncher = { returns++ }) }
        }
        openDrawersPage()
        compose.onNodeWithContentDescription("Open Apps").performClick()

        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Delete drawer").performScrollTo().assertIsDisplayed()
        systemBack()
        compose.onNodeWithContentDescription("Add drawer").assertIsDisplayed()
        systemBack()
        compose.onNodeWithText("Export or import your layout").assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test
    fun topBarBackArrowGoesBackOnePage() {
        show()
        openDrawersPage()
        compose.onNodeWithContentDescription("Open Apps").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Add drawer").assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test
    fun previewLayoutPacksBlocksInReadingOrder() {
        val sections = listOf(
            Section.Search,
            widget(1, 2, 2),
            Section.App("a"),
            Section.App("b"),
            widget(2, 1),
            ALL_APPS_ITEM,
        )
        val cells = previewLayout(stacked(sections), columns = 4, maxRows = 4)

        assertEquals(PreviewCell(PreviewKind.Search, 0, 0, 4, 1), cells[0])
        assertEquals(PreviewCell(PreviewKind.Widget, 0, 1, 2, 2), cells[1])
        // The apps go right of the tall widget, the full-width one under it.
        assertEquals(PreviewCell(PreviewKind.App, 2, 1, 1, 1), cells[2])
        assertEquals(PreviewCell(PreviewKind.App, 3, 1, 1, 1), cells[3])
        assertEquals(PreviewCell(PreviewKind.Widget, 0, 3, 4, 1), cells[4])
        // All apps fills what is left: the two cells right of the widget in its second row.
        assertEquals(listOf(PreviewCell(PreviewKind.AllApps, 2, 2, 1, 1), PreviewCell(PreviewKind.AllApps, 3, 2, 1, 1)), cells.drop(5))
    }

    @Test
    fun previewLayoutTakesItemsInReadingOrderOfTheirCells() {
        val items = stacked(Section.Search, widget(1, 2, 2), Section.App("a"))
        assertEquals(previewLayout(items, columns = 4, maxRows = 4), previewLayout(items.reversed(), columns = 4, maxRows = 4))
    }

    @Test
    fun previewLayoutLeavesOutWhatDoesNotFit() {
        val cells = previewLayout(stacked(widget(1, 5, 9), Section.App("a")), columns = 3, maxRows = 2)

        // The widget is cut to the grid and takes it all.
        assertEquals(listOf(PreviewCell(PreviewKind.Widget, 0, 0, 3, 2)), cells)
    }

    @Test
    fun drawerRowPreviewsDrawWidgetsInTheirOwnDrawersApps() {
        // The same 12-unit widget on Apps (Medium apps, 6 units wide: two of them) and Today (Small, 5: three).
        val widget = listOf(widget(1, 6, 12))
        state = LauncherSettings().addDrawer("Today", 24, 52).let { s ->
            s.copy(drawers = s.drawers.map { if (it.id == HOME_ID) it else it.copy(items = stacked(widget)) })
        }.setGrid("d1", DrawerGrid(IconSize.Small))
        show()
        openDrawersPage()

        // The thumbnail's canvas starts 21 dp into the row and is 30 dp wide, four columns of 7.5 dp; its first row's
        // middle is 19 dp down. At 26 dp in, both widgets are drawn; at 38 dp, only the one three columns wide reaches.
        compose.onNodeWithContentDescription("Open Today").assertIsDisplayed()
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        fun pixelsAt(name: String): Pair<Int, Int> {
            val card = compose.onNodeWithContentDescription("Open $name").getBoundsInRoot()
            val px = { x: Dp, y: Dp -> with(compose.density) { bitmap.getPixel((card.left + x).roundToPx(), (card.top + y).roundToPx()) } }
            return px(26.dp, 19.dp) to px(38.dp, 19.dp)
        }
        val (appsWidget, appsBeyond) = pixelsAt("Apps")
        assertNotEquals(appsWidget, appsBeyond)
        val (todayWidget, todayBeyond) = pixelsAt("Today")
        assertEquals(appsWidget, todayWidget)
        assertEquals(todayWidget, todayBeyond)
    }

    private val categories = listOf("Drawers", "App boxes", "Groups", "Search", "Theme", "Backup")

    @Test
    fun categoryRowsAreOneGroupTwoDpApart() {
        show()
        val bounds = categories.map { compose.onNodeWithText(it).getBoundsInRoot() }

        bounds.zipWithNext { above, below ->
            assertEquals(2.dp.value, (below.top - above.bottom).value, 0.1f)
            assertEquals(above.left, below.left)
            assertEquals(above.right, below.right)
        }
    }

    @Test
    fun categoryRowsAreAtLeast72dpTall() {
        show()

        categories.forEach {
            val height = compose.onNodeWithText(it).getBoundsInRoot().height
            assertTrue("$it is $height tall", height >= 72.dp)
        }
    }

    @Test
    fun settingsTitleSits32dpUnderTheTopBar() {
        show()

        // The back button is centred in the bar, so the bar ends as far below the button's centre as it starts above.
        val back = compose.onNodeWithContentDescription("Back").getBoundsInRoot()
        val barBottom = back.top + back.bottom
        val title = compose.onNodeWithText("Settings").getBoundsInRoot()
        assertEquals(32f, (title.top - barBottom).value, 1f)
    }

    @Test
    fun categoriesScreenshot() {
        state = LauncherSettings().addDrawer("Today", 24, 52)
        show()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/SettingsScreen.png")
    }

    @Test
    fun drawerPageGridScreenshot() {
        state = LauncherSettings(
            drawers = listOf(
                DEFAULT_HOME.copy(
                    background = DrawerBackground.Wallpaper,
                    items = stacked(widget(1, 12, 18), List(6) { Section.App("app$it").sized(6, 6) }),
                ),
                DEFAULT_DRAWER,
            ),
        )
        show { }
        openDrawersPage()
        compose.onNodeWithContentDescription("Open Apps").performClick()
        compose.onNodeWithText("App grid").performScrollTo()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/SettingsScreen_home.png")
    }

    @Test
    fun themePageScreenshot() {
        state = LauncherSettings(themedIcons = true)
        show()
        openThemePage()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/SettingsScreen_theme.png")
    }

    @Test
    fun drawersPageScreenshot() {
        state = state.addDrawer("Notes", 4, 8).setBackground("apps", DrawerBackground.DimmedWallpaper)
        show()
        openDrawersPage()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/SettingsScreen_drawers.png")
    }

    private fun show(
        hasWorkProfile: Boolean,
        privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
    ) {
        compose.setContent {
            LauncherTheme {
                SettingsScreen(
                    state, { state = it }, onBack = { backs++ }, onReturnToLauncher = { returns++ }, hasWorkProfile = hasWorkProfile,
                    privateSpace = privateSpace,
                )
            }
        }
    }

    /** Clicks [opener], replaces the dialog's field with [text] and saves. */
    private fun typeAndSave(opener: SemanticsNodeInteraction, text: String) {
        opener.performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.onNodeWithText("Save").performClick()
    }

    private fun openGroupsPage() = compose.onNodeWithText("Groups").performClick()

    @Test
    fun groupsCategoryOpensThePage() {
        show(hasWorkProfile = true)
        compose.onNodeWithText("Personal, Work, Recent, New, Hidden").assertIsDisplayed()
        openGroupsPage()

        compose.onNodeWithText("Your personal apps").assertIsDisplayed()
        compose.onNodeWithText("Your work apps").assertIsDisplayed()
        compose.onNodeWithContentDescription("New group").assertIsDisplayed()
    }

    @Test
    fun renamingWorkSavesIt() {
        show(hasWorkProfile = true)
        openGroupsPage()
        compose.onNodeWithContentDescription("Open Work").performClick()
        typeAndSave(compose.onNodeWithText("Rename"), "Office")

        assertEquals(listOf("Personal", "Office", "Private space", "Recent", "New", "Hidden"), state.groups.map { it.name })
        compose.onNodeWithText("Office").assertIsDisplayed()
    }

    @Test
    fun newGroupAppears() {
        show(hasWorkProfile = true)
        openGroupsPage()
        typeAndSave(compose.onNodeWithContentDescription("New group"), "Games")

        assertEquals(listOf("personal", "work", "private", "recent", "new", "g1", "hidden"), state.groups.map { it.id })
        compose.onNodeWithText("Games").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open Games").assertIsDisplayed()
        compose.onAllNodesWithText("0 apps").assertCountEquals(2) // Games and Hidden (Recent and New say how they pick)
    }

    @Test
    fun workRowIsHiddenWithoutAWorkProfile() {
        show(hasWorkProfile = false)
        openGroupsPage()

        compose.onNodeWithText("Your personal apps").assertIsDisplayed()
        compose.onNodeWithText("Your work apps").assertDoesNotExist()
    }

    @Test
    fun groupsPageScreenshot() {
        state = state.addGroup("Games").addGroup("Reading").setInGroup("g1", "a/b", true).setInGroup("g1", "c/d", true)
        show(hasWorkProfile = true)
        openGroupsPage()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/SettingsScreen_groups.png")
    }

    @Test
    fun privateSpaceRowIsHiddenWithoutAPrivateSpace() {
        show(hasWorkProfile = true)
        openGroupsPage()

        compose.onNodeWithContentDescription("Open Private space").assertDoesNotExist()
        compose.onNodeWithText("Hide when locked").assertDoesNotExist()
    }
}
