package com.paul.launcher

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class AddToMenuTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = AppEntry("Calendar", "calendar", "calendar.Main")
    private fun drawer(id: String, name: String) = DrawerConfig(id, name, emptyMap(), DrawerBackground.Theme, emptyList())
    private val drawers = listOf(DEFAULT_HOME, drawer("apps", "Apps"), drawer("today", "Today"), drawer("work", "Work"))
    private val toggled = mutableListOf<Pair<String, Boolean>>()
    private var dismissed = 0

    private fun show(holding: List<String>) {
        compose.setContent {
            LauncherTheme {
                AddToDialog(app, drawers, holding, onToggle = { id, holds -> toggled += id to holds }, onDismiss = { dismissed++ })
            }
        }
    }

    @Test
    fun listsHomeFirstThenTheOtherDrawers() {
        show(holding = emptyList())

        compose.onNodeWithText("Add Calendar to").assertIsDisplayed()
        val tops = listOf("Home", "Apps", "Today", "Work").map {
            compose.onAllNodesWithText(it).assertCountEquals(1)
            compose.onNodeWithText(it).assertIsDisplayed().getBoundsInRoot().top
        }
        assertEquals(tops.sorted(), tops)
    }

    @Test
    fun homeRowHasNoHomeScreenSubtitle() {
        show(holding = emptyList())

        compose.onNodeWithText("Home screen").assertDoesNotExist()
    }

    @Test
    fun screenshot() {
        show(holding = listOf(HOME_ID, "today"))

        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/AddTo.png")
    }

    @Test
    fun checksTheDrawersHoldingTheApp() {
        show(holding = listOf(HOME_ID, "today"))

        for (d in drawers) {
            val row = compose.onNodeWithText(d.name)
            if (d.id in listOf(HOME_ID, "today")) row.assertIsOn() else row.assertIsOff()
        }
    }

    @Test
    fun tappingUncheckedAddsAndCheckedRemoves() {
        show(holding = listOf("today"))
        compose.onNodeWithText("Work").performClick()
        compose.onNodeWithText("Today").performClick()

        assertEquals(listOf("work" to false, "today" to true), toggled)
    }

    @Test
    fun doneDismisses() {
        show(holding = emptyList())
        compose.onNodeWithText("Done").performClick()

        assertEquals(1, dismissed)
        assertTrue(toggled.isEmpty())
    }

    @Test
    fun groupsDialogListsOwnGroupsCheckedAndToggles() {
        val toggledGroups = mutableListOf<Pair<String, Boolean>>()
        compose.setContent {
            LauncherTheme {
                GroupsDialog(app.label, listOf(AppGroup("g1", "Games"), AppGroup("g2", "Study")), listOf("g2"), { id, holds -> toggledGroups += id to holds }, {})
            }
        }

        compose.onNodeWithText("Groups for Calendar").assertIsDisplayed()
        compose.onNodeWithText("Games").assertIsOff()
        compose.onNodeWithText("Study").assertIsOn()
        compose.onNodeWithText("Games").performClick()
        compose.onNodeWithText("Study").performClick()
        assertEquals(listOf("g1" to false, "g2" to true), toggledGroups)
    }

    @Test
    fun groupsDialogForAShortcutListsOwnGroupsWithoutHiddenAndCallsBackTheCheckedOne() {
        val s = LauncherSettings().addGroup("Games").addGroup("Study")
        val shortcut = Section.Shortcut("calendar", "daily", "Daily news")
        val toggledGroups = mutableListOf<Pair<String, Boolean>>()
        compose.setContent {
            LauncherTheme {
                GroupsDialog(shortcut.label, s.shortcutMenuGroups(), s.groupsHoldingShortcut(shortcut.key).map { it.id }, { id, holds -> toggledGroups += id to holds }, {})
            }
        }

        compose.onNodeWithText("Groups for Daily news").assertIsDisplayed()
        compose.onNodeWithText("Hidden").assertDoesNotExist()
        compose.onNodeWithText("Games").assertIsOff()
        compose.onNodeWithText("Study").performClick()
        assertEquals(listOf("g2" to false), toggledGroups)
    }

    @Test
    fun groupsDialogWithoutGroupsShowsTheHint() {
        compose.setContent { LauncherTheme { GroupsDialog(app.label, emptyList(), emptyList(), { _, _ -> }, {}) } }

        compose.onNodeWithText("Make groups in Settings › Groups").assertIsDisplayed().assertHasNoClickAction()
    }

    @Test
    fun groupsHintOpensGroupsAndClosesTheDialogWhenGiven() {
        var opened = 0
        var dismissed = 0
        compose.setContent { LauncherTheme { GroupsDialog(app.label, emptyList(), emptyList(), { _, _ -> }, { dismissed++ }, onOpenGroups = { opened++ }) } }

        compose.onNodeWithText("Make groups in Settings › Groups").assertHasClickAction().performClick()
        assertEquals(1, opened)
        assertEquals(1, dismissed)
    }

    @Test
    fun groupsDialogListsHiddenLastAndToggles() {
        val toggledGroups = mutableListOf<Pair<String, Boolean>>()
        compose.setContent {
            LauncherTheme {
                GroupsDialog(app.label, listOf(AppGroup("g1", "Games"), AppGroup(HIDDEN_ID, "Hidden")), listOf(HIDDEN_ID), { id, holds -> toggledGroups += id to holds }, {})
            }
        }

        compose.onNodeWithText("Make groups in Settings › Groups").assertDoesNotExist()
        assertTrue(compose.onNodeWithText("Games").getBoundsInRoot().top < compose.onNodeWithText("Hidden").getBoundsInRoot().top)
        compose.onNodeWithText("Hidden").assertIsOn()
        compose.onNodeWithText("Hidden").performClick()
        assertEquals(listOf(HIDDEN_ID to true), toggledGroups)
    }

    @Test
    fun groupsDialogWithOnlyHiddenShowsTheHintAboveIt() {
        compose.setContent { LauncherTheme { GroupsDialog(app.label, listOf(AppGroup(HIDDEN_ID, "Hidden")), emptyList(), { _, _ -> }, {}) } }

        compose.onNodeWithText("Make groups in Settings › Groups").assertIsDisplayed()
        compose.onNodeWithText("Hidden").assertIsDisplayed()
        assertTrue(compose.onNodeWithText("Make groups in Settings › Groups").getBoundsInRoot().top < compose.onNodeWithText("Hidden").getBoundsInRoot().top)
    }
}
