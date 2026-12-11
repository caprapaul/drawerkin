package com.paul.launcher

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf
import androidx.compose.ui.test.performTextReplacement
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
@Config(sdk = [35], qualifiers = "w400dp-h1600dp")
class GroupsPageTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(LauncherSettings().addGroup("Games"))

    private val mail = AppEntry("Mail", "p.mail", "p.mail.Main")
    private val workMail = AppEntry("Mail", "p.mail", "p.mail.Main", profile = 10L)
    private val calc = AppEntry("Calc", "p.calc", "p.calc.Main")
    private val vault = AppEntry("Vault", "p.vault", "p.vault.Main", profile = 11L, privateSpace = true)
    private val apps = listOf(mail, workMail, vault, calc, AppEntry("Self", "io.github.caprapaul.drawerkin", "com.paul.launcher.MainActivity"))

    private val lockCalls = mutableListOf<Boolean>()
    private var settingsCalls = 0
    private var batteryRequests = 0

    private fun show(
        appList: List<AppEntry> = apps,
        hasWorkProfile: Boolean = true,
        privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
        onPrivateSpaceSettings: (() -> Unit)? = null,
        unrestricted: Boolean = false,
    ) {
        compose.setContent {
            LauncherTheme {
                SettingsScreen(
                    state, { state = it }, onBack = {}, hasWorkProfile = hasWorkProfile, apps = appList,
                    privateSpace = privateSpace, onPrivateSpaceLocked = { lockCalls += it }, onPrivateSpaceSettings = onPrivateSpaceSettings,
                    batteryUnrestricted = { unrestricted }, onRequestUnrestrictedBattery = { batteryRequests++ },
                )
            }
        }
        compose.onNodeWithText("Groups").performClick()
    }

    private fun openCard(name: String) = compose.onNodeWithContentDescription("Open $name").performClick()

    private fun systemBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun members(id: String) = state.groups.first { it.id == id }.apps

    @Test
    fun cardOpensThePageAndBackReturns() {
        show()
        openCard("Games")
        compose.onNodeWithText("Rename").assertIsDisplayed()
        compose.onNodeWithText("New group").assertDoesNotExist()
        systemBack()
        compose.onNodeWithContentDescription("Open Games").assertIsDisplayed()

        openCard("Games")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Open Games").assertIsDisplayed()
    }

    @Test
    fun checklistListsPersonalAndWorkAppsAToZ() {
        state = state.setInGroup("g1", calc.key, true)
        show()
        openCard("Games")

        compose.onAllNodesWithText("Mail").assertCountEquals(2)
        compose.onNodeWithText("Vault").assertDoesNotExist()
        compose.onNodeWithText("Self").assertDoesNotExist()
        val top = { l: String -> compose.onAllNodesWithText(l)[0].fetchSemanticsNode().boundsInRoot.top }
        assert(top("Calc") < top("Mail"))
        compose.onNodeWithText("Calc").assertIsOn()
        compose.onAllNodesWithText("Mail")[0].assertIsOff()
    }

    private val news = Section.Shortcut("p.calc", "daily", "Daily news")

    @Test
    fun theGroupsPageListsItsShortcutsUnderAHeadingAndTheRemoveButtonTakesOneOut() {
        state = state.setInGroup("g1", calc.key, true).setShortcutInGroup("g1", news, true)
        show()
        compose.onNodeWithText("2 items").assertIsDisplayed()
        openCard("Games")

        compose.onNodeWithTag(ShortcutsHeadingTag).assertIsDisplayed()
        compose.onNodeWithText("Daily news").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove Daily news from this group").performClick()
        assertEquals(listOf(calc.key), members("g1"))
        compose.onNodeWithTag(ShortcutsHeadingTag).assertDoesNotExist()
    }

    @Test
    fun aGroupWithoutShortcutsCountsAppsAndShowsNoShortcutsHeading() {
        state = state.setInGroup("g1", calc.key, true)
        show()
        compose.onNodeWithText("1 app").assertIsDisplayed()
        openCard("Games")

        compose.onNodeWithTag(ShortcutsHeadingTag).assertDoesNotExist()
    }

    @Test
    fun tappingRowsTogglesAndThreeInARowAllStay() {
        state = state.setInGroup("g1", calc.key, true)
        show()
        openCard("Games")

        compose.onNodeWithText("Calc").performClick()
        assertEquals(emptyList<String>(), members("g1"))
        compose.onNodeWithText("Calc").performClick()
        compose.onAllNodesWithText("Mail")[0].performClick()
        compose.onAllNodesWithText("Mail")[1].performClick()
        assertEquals(setOf(calc.key, mail.key, workMail.key), members("g1").toSet())
    }

    @Test
    fun searchNarrowsAndClearingBringsRowsBack() {
        show()
        openCard("Games")
        compose.onNode(hasSetTextAction()).performTextReplacement("cal")
        compose.onNodeWithText("Calc").assertIsDisplayed()
        compose.onNodeWithText("Mail").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("")
        compose.onAllNodesWithText("Mail").assertCountEquals(2)
    }

    @Test
    fun hiddenHasTheChecklistWithSeparateWorkAndPersonalRows() {
        show()
        openCard("Hidden")
        compose.onAllNodesWithText("Mail")[1].performClick()
        assertEquals(listOf(workMail.key), members(HIDDEN_ID))
        compose.onNodeWithText("Calc").performClick()
        assertEquals(setOf(workMail.key, calc.key), members(HIDDEN_ID).toSet())
    }

    @Test
    fun personalAndWorkPagesHaveRenameAndNoChecklist() {
        show()
        for (name in listOf("Personal", "Work")) {
            openCard(name)
            compose.onNodeWithText("Rename").assertIsDisplayed()
            compose.onNodeWithText("Calc").assertDoesNotExist()
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            compose.onNodeWithContentDescription("Delete $name").assertDoesNotExist()
            compose.onNodeWithText("Lock").assertDoesNotExist()
            compose.onNodeWithText("Unlock").assertDoesNotExist()
            compose.onNodeWithText("Hide when locked").assertDoesNotExist()
            systemBack()
        }
    }

    @Test
    fun noAppsMeansAnEmptyListWithNoMessage() {
        show(appList = emptyList())
        openCard("Games")
        compose.onNodeWithText("Rename").assertIsDisplayed()
        compose.onNodeWithText("Calc").assertDoesNotExist()
    }

    @Test
    fun renameOnThePageRenamesAndTheTitleFollows() {
        show()
        openCard("Games")
        compose.onNodeWithText("Rename").performClick()
        compose.onNode(hasSetTextAction() and hasText("Games")).performTextReplacement("Play")
        compose.onNodeWithText("Save").performClick()

        assertEquals("Play", state.groups.first { it.id == "g1" }.name)
        compose.onNodeWithText("Play").assertIsDisplayed()
        compose.onNodeWithText("Games").assertDoesNotExist()
    }

    @Test
    fun cardTapDoesNotOpenTheRenameDialog() {
        show()
        openCard("Games")
        compose.onNodeWithText("Rename group").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText("Games")).assertDoesNotExist()
    }

    @Test
    fun aGroupGoneWhileOpenFallsBackToTheList() {
        show()
        openCard("Games")
        state = state.removeGroup("g1")
        compose.waitForIdle()
        compose.onNodeWithContentDescription("New group").assertIsDisplayed()
    }

    @Test
    fun hiddenCardShowsItsCountAndHasNoDelete() {
        state = state.setInGroup(HIDDEN_ID, calc.key, true)
        show()
        compose.onNodeWithContentDescription("Open Hidden").assertIsDisplayed()
        compose.onNodeWithText("1 app").assertIsDisplayed()
        compose.onNodeWithContentDescription("Delete Hidden").assertDoesNotExist()
        openCard("Hidden")
        compose.onNodeWithContentDescription("Delete Hidden").assertDoesNotExist()
    }

    private val locked = PrivateSpaceState(exists = true, locked = true)

    @Test
    fun groupsListRowsHaveNoButtons() {
        show(privateSpace = locked, onPrivateSpaceSettings = { settingsCalls++ })
        for (text in listOf("Unlock", "Lock", "Hide when locked")) compose.onNodeWithText(text).assertDoesNotExist()
        compose.onAllNodes(hasContentDescription("Delete ", substring = true)).assertCountEquals(0)
        compose.onNodeWithContentDescription("Private space settings").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open Private space").assertIsDisplayed()
        compose.onNodeWithText("Locked").assertIsDisplayed()
    }

    @Test
    fun ownGroupPageDeletesAfterConfirmAndReturnsToTheList() {
        show()
        openCard("Games")
        compose.onNodeWithContentDescription("Delete Games").performClick()
        compose.onNodeWithText("Delete Games?").assertIsDisplayed()
        compose.onNodeWithText("Delete").performClick()
        compose.waitForIdle()

        assertEquals(listOf("personal", "work", "private", "recent", "new", "hidden"), state.groups.map { it.id })
        compose.onNodeWithContentDescription("New group").assertIsDisplayed()
    }

    @Test
    fun cancellingDeleteKeepsTheGroup() {
        show()
        openCard("Games")
        compose.onNodeWithContentDescription("Delete Games").performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(7, state.groups.size)
        compose.onNodeWithContentDescription("Delete Games").assertIsDisplayed()
    }

    @Test
    fun privateSpacePageUnlocksLocksAndHides() {
        show(privateSpace = locked, onPrivateSpaceSettings = { settingsCalls++ })
        openCard("Private space")
        compose.onNodeWithContentDescription("Delete Private space").assertDoesNotExist()
        compose.onNodeWithText("Rename").assertIsDisplayed().performClick()
        compose.onNode(hasSetTextAction() and hasText("Private space")).performTextReplacement("Vault")
        compose.onNodeWithText("Save").performClick()
        assertEquals("Vault", state.groups.first { it.id == PRIVATE_ID }.name)
        compose.onNodeWithText("Unlock").performClick()
        assertEquals(listOf(false), lockCalls)
        compose.onNodeWithContentDescription("Private space settings").assertIsDisplayed().performClick()
        assertEquals(1, settingsCalls)
        assertEquals(false, state.hidePrivateSpaceWhenLocked)
        compose.onNodeWithText("Hide when locked").performClick()
        assertEquals(true, state.hidePrivateSpaceWhenLocked)
    }

    @Test
    fun workPageHasThePauseSwitchOffByDefaultAndToggles() {
        show()
        openCard("Work")
        compose.onNodeWithText("Pause when the phone locks").assertIsDisplayed()
        compose.onNodeWithText("Work apps pause as the screen turns off.", substring = true).assertIsDisplayed()
        assertEquals(false, state.pauseWorkOnLock)
        compose.onNodeWithText("Pause when the phone locks").performClick()
        assertEquals(true, state.pauseWorkOnLock)
    }

    @Test
    fun workPageHasTheBiometricsSwitchOffByDefaultAndToggles() {
        show()
        openCard("Work")
        compose.onNodeWithText("Ask for biometrics to turn on").assertIsDisplayed()
        compose.onNodeWithText("Turn on first asks for your fingerprint", substring = true).assertIsDisplayed()
        assertEquals(false, state.askBiometricsForWork)
        compose.onNodeWithText("Ask for biometrics to turn on").performClick()
        assertEquals(true, state.askBiometricsForWork)
    }

    @Test
    @Config(sdk = [29])
    fun workPageHasNoBiometricsSwitchBelowApi30() {
        show()
        openCard("Work")
        compose.onNodeWithText("Pause when the phone locks").assertIsDisplayed()
        compose.onNodeWithText("Ask for biometrics to turn on").assertDoesNotExist()
    }

    @Test
    fun workPageShowsOptimisedBatteryRowWithAllowWhileSwitchOn() {
        state = state.setPauseWorkOnLock(true)
        show()
        openCard("Work")
        compose.onNodeWithTag(UnrestrictedBatteryTag).assertIsDisplayed()
        compose.onNodeWithText("Battery: optimised").assertIsDisplayed()
        compose.onNodeWithText("Allow").performClick()
        assertEquals(1, batteryRequests)
    }

    @Test
    fun workPageShowsUnrestrictedBatteryRowWithoutAllowWhenExempt() {
        state = state.setPauseWorkOnLock(true)
        show(unrestricted = true)
        openCard("Work")
        compose.onNodeWithText("Battery: unrestricted").assertIsDisplayed()
        compose.onNodeWithText("Allow").assertDoesNotExist()
    }

    @Test
    fun workPageShowsNoBatteryRowWhileTheSwitchIsOff() {
        show()
        openCard("Work")
        compose.onNodeWithTag(UnrestrictedBatteryTag).assertDoesNotExist()
    }

    @Test
    fun personalAndPrivatePagesHaveNoPauseSwitch() {
        show(privateSpace = locked)
        openCard("Personal")
        compose.onNodeWithText("Pause when the phone locks").assertDoesNotExist()
        compose.onNodeWithText("Ask for biometrics to turn on").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        openCard("Private space")
        compose.onNodeWithText("Pause when the phone locks").assertDoesNotExist()
        compose.onNodeWithText("Ask for biometrics to turn on").assertDoesNotExist()
    }

    @Test
    fun unlockedPrivateSpacePageLocksAndHasNoSettingsButtonWithoutTheAction() {
        show(privateSpace = PrivateSpaceState(exists = true, locked = false))
        compose.onNodeWithText("Unlocked").assertIsDisplayed()
        openCard("Private space")
        compose.onNodeWithContentDescription("Private space settings").assertDoesNotExist()
        compose.onNodeWithText("Lock").performClick()
        assertEquals(listOf(true), lockCalls)
    }

    @Test
    fun checklistRowsAre56dpTallWith40dpIcons() {
        state = state.setInGroup("g1", calc.key, true)
        show(appList = listOf(mail, calc), hasWorkProfile = false)
        openCard("Games")

        val density = compose.density.density
        listOf("Calc", "Mail").forEach {
            val height = compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.height / density
            assertEquals("$it row height", 56f, height, 1f)
        }
        compose.onAllNodesWithTag(AppRowIconTag, useUnmergedTree = true).assertCountEquals(2)
        compose.onAllNodesWithTag(AppRowIconTag, useUnmergedTree = true).fetchSemanticsNodes().forEach {
            assertEquals(40f, it.boundsInRoot.width / density, 0.5f)
            assertEquals(40f, it.boundsInRoot.height / density, 0.5f)
        }
    }

    @Test
    fun groupRowsAreOneGroupTwoDpApart() {
        show()
        val bounds = listOf("Recent", "New", "Games").map { compose.onNodeWithContentDescription("Open $it").getBoundsInRoot() }
        bounds.zipWithNext { above, below ->
            assertEquals(2.dp.value, (below.top - above.bottom).value, 0.1f)
            assertEquals(above.left, below.left)
            assertEquals(above.right, below.right)
        }
    }

    @Test
    fun groupsPagePrivateSpaceShot() {
        show(privateSpace = locked, onPrivateSpaceSettings = { settingsCalls++ })
        openCard("Private space")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/SettingsScreen_groupsPrivate.png")
    }

    private fun rule(id: String) = state.groups.first { it.id == id }.dynamic!!

    private fun withDynamic(): String {
        state = state.addDynamicGroup("Fresh")
        return state.groups.last { it.name == "Fresh" }.id
    }

    private fun setUsageAccess(mode: Int) {
        val context = compose.activity
        shadowOf(context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
            .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName, mode)
    }

    private fun pickOrder(row: String, order: String) {
        compose.onNodeWithText(row).performClick()
        compose.onAllNodesWithText(order)[compose.onAllNodesWithText(order).fetchSemanticsNodes().size - 1].performClick()
    }

    @Test
    fun recentAndNewAreListedAfterPrivateSpaceWithTheirSummary() {
        show(privateSpace = PrivateSpaceState(true, false))
        val tops = listOf("Private space", "Recent", "New", "Games").map { compose.onNodeWithContentDescription("Open $it").getBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("Recently used, up to 8").assertIsDisplayed()
        compose.onNodeWithText("Newest installed, up to 8").assertIsDisplayed()
    }

    @Test
    fun recentPageHasRenameButNoDeleteAndNoChecklist() {
        show()
        openCard("Recent")
        compose.onNodeWithText("Rename").assertIsDisplayed()
        compose.onNodeWithContentDescription("Delete Recent").assertDoesNotExist()
        compose.onNodeWithText("Search").assertDoesNotExist()
        compose.onNodeWithText("Calc").assertDoesNotExist()
    }

    @Test
    fun newGroupDialogMakesDynamicOrManualGroups() {
        show()
        compose.onNodeWithContentDescription("New group").performClick()
        compose.onNodeWithText("Manual").assertIsSelected()
        compose.onNode(hasSetTextAction()).performTextReplacement("Hand")
        compose.onNodeWithText("Save").performClick()
        assertNull(state.groups.first { it.name == "Hand" }.dynamic)

        compose.onNodeWithContentDescription("New group").performClick()
        compose.onNodeWithText("Dynamic").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Auto")
        compose.onNodeWithText("Save").performClick()
        assertNotNull(state.groups.first { it.name == "Auto" }.dynamic)
    }

    @Test
    fun upToStepperStopsAtOneAndThirty() {
        val id = withDynamic()
        state = state.setDynamicRule(id, rule(id).copy(max = 2))
        show()
        openCard("Fresh")
        compose.onNodeWithContentDescription("Fewer apps").performClick()
        assertEquals(1, rule(id).max)
        compose.onNodeWithContentDescription("Fewer apps").assertIsNotEnabled()
        compose.onNodeWithContentDescription("More apps").performClick()
        assertEquals(2, rule(id).max)
        state = state.setDynamicRule(id, rule(id).copy(max = 29))
        compose.waitForIdle()
        compose.onNodeWithContentDescription("More apps").performClick()
        assertEquals(30, rule(id).max)
        compose.onNodeWithContentDescription("More apps").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Fewer apps").assertIsEnabled()
    }

    @Test
    fun pickAndShowDropdownsSetTheOrders() {
        val id = withDynamic()
        show()
        openCard("Fresh")
        compose.onNodeWithText("Which apps get in").assertIsDisplayed()
        compose.onNodeWithText("The order they're shown in").assertIsDisplayed()
        pickOrder("Pick", "Most used")
        assertEquals(AppOrder.MostUsed, rule(id).pickBy)
        pickOrder("Show", "Name Z to A")
        assertEquals(AppOrder.NameZA, rule(id).showBy)
        assertEquals(AppOrder.MostUsed, rule(id).pickBy)
        compose.onNodeWithText("Pick").performClick()
        listOf("Recently used", "Least recently used", "Newest installed", "Oldest installed", "Most used", "Least used", "Name A to Z", "Name Z to A")
            .forEach { assertTrue(it, compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()) }
    }

    @Test
    fun fromChipsToggleSourcesAndTheLastOneStays() {
        val id = withDynamic()
        show(privateSpace = PrivateSpaceState(true, false))
        openCard("Fresh")
        compose.onNodeWithText("Recent").assertDoesNotExist()
        compose.onNodeWithText("New").assertDoesNotExist()
        compose.onAllNodesWithText("Fresh").assertCountEquals(1) // the page title only, no chip
        compose.onNodeWithText("Hidden").performClick()
        assertEquals(listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID, HIDDEN_ID), rule(id).sources)
        listOf("Work", "Private space", "Hidden").forEach { compose.onNodeWithText(it).performClick() }
        assertEquals(listOf(PERSONAL_ID), rule(id).sources)
        compose.onNodeWithText("Personal").performClick()
        assertEquals(listOf(PERSONAL_ID), rule(id).sources)
        compose.onNodeWithText("Games").performClick()
        assertEquals(listOf(PERSONAL_ID, "g1"), rule(id).sources)
    }

    @Test
    fun fromChipsNameWorkAndPrivateSpaceOnlyWhenTheyExist() {
        withDynamic()
        show(hasWorkProfile = false, privateSpace = PrivateSpaceState(false, false))
        openCard("Fresh")
        compose.onNodeWithText("Personal").assertIsDisplayed()
        compose.onNodeWithText("Work").assertDoesNotExist()
        compose.onNodeWithText("Private space").assertDoesNotExist()
    }

    @Test
    fun noUsageLineWhenNeitherOrderGoesByUsage() {
        val id = withDynamic()
        state = state.setDynamicRule(id, DynamicRule(AppOrder.NewestInstalled, AppOrder.NameAZ))
        show()
        openCard("Fresh")
        compose.onNodeWithText("Counts apps opened from the launcher").assertDoesNotExist()
        compose.onNodeWithText("Grant usage access").assertDoesNotExist()
        compose.onNodeWithText("Counts every app you open (usage access on)").assertDoesNotExist()
    }

    @Test
    fun usageLineOffersTheGrantButtonWithoutAccess() {
        withDynamic()
        setUsageAccess(AppOpsManager.MODE_DEFAULT)
        show()
        openCard("Fresh")
        compose.onNodeWithText("Counts apps opened from the launcher").assertIsDisplayed()
        compose.onNodeWithText("Grant usage access").performClick()
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS, started.action)
    }

    @Test
    fun usageLineSaysAccessIsOnWhenGranted() {
        withDynamic()
        setUsageAccess(AppOpsManager.MODE_ALLOWED)
        show()
        openCard("Fresh")
        compose.onNodeWithText("Counts every app you open (usage access on)").assertIsDisplayed()
        compose.onNodeWithText("Grant usage access").assertDoesNotExist()
    }

    @Test
    fun deletingAnOwnDynamicGroupRemovesIt() {
        val id = withDynamic()
        show()
        openCard("Fresh")
        compose.onNodeWithContentDescription("Delete Fresh").performClick()
        compose.onNodeWithText("Delete").performClick()
        assertTrue(state.groups.none { it.id == id })
    }
}
