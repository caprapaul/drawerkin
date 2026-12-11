package com.paul.launcher

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp")
class SettingsActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<SettingsActivity>()

    private val screen = ScreenDp(400, 1600)
    private val store get() = SettingsStore.from(compose.activity)

    private fun systemBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    /** [page] asked for by the launcher while Settings is open. */
    private fun requestPage(page: String) {
        val intent = Intent(compose.activity, SettingsActivity::class.java).putExtra(EXTRA_SETTINGS_PAGE, page)
        compose.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(compose.activity, intent) }
        compose.waitForIdle()
    }

    private val homeDrawerNote = "Home is always the home screen and can't be deleted."

    @Test
    fun showsTheCategoryList() {
        for (category in listOf("Drawers", "Groups", "Theme", "Backup")) {
            compose.onNodeWithText(category).assertIsDisplayed()
        }
    }

    @Test
    fun changingASettingSavesIt() {
        compose.onNodeWithText("Theme").performClick()
        compose.onNodeWithText("Dark").performClick()
        compose.waitForIdle()

        assertEquals(ThemeMode.Dark, store.load(screen).themeMode)
    }

    @Test
    fun aSaveMadeOutsideShowsOnScreen() {
        compose.onNodeWithText("Follow system", substring = true).assertIsDisplayed()

        // As the launcher saves it, in the same process.
        store.save(store.load(screen).copy(themeMode = ThemeMode.Dark, wallpaperColors = false))
        compose.waitForIdle()

        compose.onNodeWithText("Dark", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Follow system", substring = true).assertDoesNotExist()
    }

    @Test
    fun editLayoutStartsTheLauncherOnThatDrawerAndStaysOpen() {
        compose.onNodeWithText("Drawers").performClick()
        compose.onNodeWithText("Apps").performClick()
        compose.onNodeWithText("Edit layout").performScrollTo().performClick()
        compose.waitForIdle()

        val started = shadowOf(compose.activity.application).nextStartedActivity
        assertNotNull(started)
        assertEquals(MainActivity::class.java.name, started.component?.className)
        assertEquals("com.paul.launcher.action.EDIT_LAYOUT", started.action)
        assertEquals("apps", started.getStringExtra(EXTRA_DRAWER_ID))
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun backOnTheCategoryListFinishesIt() {
        systemBack()

        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun theCategoryListsBackArrowFinishesIt() {
        compose.onNodeWithContentDescription("Back").performClick()

        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun backFromAPageOnlyReturnsToTheList() {
        compose.onNodeWithText("Theme").performClick()
        compose.onNodeWithText("Light").assertIsDisplayed()
        systemBack()

        assertFalse(compose.activity.isFinishing)
        compose.onNodeWithText("Drawers").assertIsDisplayed()
    }

    @Test
    fun anIntentForAPageDeliveredWhileOpenShowsIt() {
        compose.onNodeWithText("Theme").performClick()
        compose.onNodeWithText("Light").assertIsDisplayed()

        requestPage(drawerPage(HOME_ID))
        compose.onNodeWithText(homeDrawerNote).performScrollTo().assertIsDisplayed()
        systemBack()

        assertReturnedToTheLauncher()
        // The page under it shows only once the window has left.
        compose.onNodeWithText(homeDrawerNote).assertExists()
        leaveAndComeBack(compose.activityRule.scenario)
        compose.onNodeWithText("Light").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add drawer").assertDoesNotExist()
    }

    @Test
    fun theBackArrowOnARequestedPageReturnsToTheLauncher() {
        compose.onNodeWithText("Theme").performClick()

        requestPage(drawerPage(HOME_ID))
        compose.onNodeWithText(homeDrawerNote).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()

        assertReturnedToTheLauncher()
        leaveAndComeBack(compose.activityRule.scenario)
        compose.onNodeWithText("Light").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add drawer").assertDoesNotExist()
    }

    @Test
    fun aRequestedPageStaysALauncherPageThroughRecreation() {
        requestPage(drawerPage(HOME_ID))

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()

        compose.onNodeWithText(homeDrawerNote).performScrollTo().assertIsDisplayed()
        systemBack()
        assertReturnedToTheLauncher()
        leaveAndComeBack(compose.activityRule.scenario)
        compose.onNodeWithText("Drawers").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add drawer").assertDoesNotExist()
    }

    @Test
    fun aPageOpenedFromARequestedPageGoesBackToItFirst() {
        requestPage(searchPage("apps"))
        compose.onNodeWithText("Apps search").assertIsDisplayed()
        compose.onNodeWithText("Search with").performScrollTo().performClick()
        compose.onNodeWithText("Search with: Apps").assertIsDisplayed()

        systemBack()
        compose.onNodeWithText("Apps search").assertIsDisplayed()
        assertFalse(shadowOf(compose.activity).isTaskMovedToBack)
        systemBack()
        assertReturnedToTheLauncher()
    }

    @Test
    fun aRequestedPageShowsWithoutASlide() {
        compose.onNodeWithText("Theme").performClick()
        compose.onNodeWithText("Light").assertIsDisplayed()

        compose.mainClock.autoAdvance = false
        requestPage(drawerPage(HOME_ID))
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        // A slide would keep Theme on screen for 250 ms.
        compose.onNodeWithText("Light").assertDoesNotExist()
        compose.onNodeWithText(homeDrawerNote).assertExists()
        compose.mainClock.autoAdvance = true
    }

    private fun assertReturnedToTheLauncher() {
        assertTrue(shadowOf(compose.activity).isTaskMovedToBack)
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun anIntentWithoutAPageKeepsTheOpenPage() {
        compose.onNodeWithText("Theme").performClick()

        val intent = Intent(compose.activity, SettingsActivity::class.java)
        compose.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(compose.activity, intent) }
        compose.waitForIdle()

        compose.onNodeWithText("Light").assertIsDisplayed()
    }
}

/** Settings started on a page, as the launcher's links start it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp")
class SettingsActivityPageTest {
    @get:Rule
    val compose = AndroidComposeTestRule(
        ActivityScenarioRule<SettingsActivity>(
            Intent(ApplicationProvider.getApplicationContext(), SettingsActivity::class.java)
                .putExtra(EXTRA_SETTINGS_PAGE, boxPage(ALL_APPS_BOX_ID)),
        ),
    ) { rule -> var activity: SettingsActivity? = null; rule.scenario.onActivity { activity = it }; activity!! }

    private fun systemBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun launchingOnABoxsPageShowsItAndBackReturnsToTheLauncher() {
        compose.onNodeWithText("Show as tabs").assertIsDisplayed()

        systemBack()
        assertTrue(shadowOf(compose.activity).isTaskMovedToBack)
        assertFalse(compose.activity.isFinishing)
        // Settings is left on the category list, not on App boxes.
        leaveAndComeBack(compose.activityRule.scenario)
        compose.onNodeWithText("Drawers").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open All apps").assertDoesNotExist()
    }

    @Test
    fun theOpenPageSurvivesRecreation() {
        compose.onNodeWithContentDescription("Back").performClick()
        leaveAndComeBack(compose.activityRule.scenario)
        compose.onNodeWithText("Drawers").assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()

        // The restored stack, not the intent's page.
        compose.onNodeWithText("Drawers").assertIsDisplayed()
        compose.onNodeWithText("Show as tabs").assertDoesNotExist()
    }

    @Test
    fun settingsActivityPassesTheShortcutIndexOnce() {
        val source = java.io.File("src/main/kotlin/com/paul/launcher/SettingsActivity.kt").readLines()
        assertEquals(1, source.count { "shortcuts = loadedApps.shortcuts" in it })
    }
}

/** Settings goes behind the launcher (stopped) and shows again, as after a return to the launcher. */
private fun leaveAndComeBack(scenario: ActivityScenario<SettingsActivity>) {
    scenario.moveToState(Lifecycle.State.CREATED)
    scenario.moveToState(Lifecycle.State.RESUMED)
    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
}
