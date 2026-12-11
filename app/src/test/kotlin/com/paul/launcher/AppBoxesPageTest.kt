package com.paul.launcher

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.paul.launcher.ui.theme.LauncherTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.up
import androidx.compose.ui.test.center
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.captureRoboImage
import org.robolectric.shadows.ShadowToast
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp")
class AppBoxesPageTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(LauncherSettings().addGroup("Games"))

    private fun show(hasWorkProfile: Boolean = true, privateSpace: Boolean = true, apps: List<AppEntry> = emptyList()) {
        compose.setContent {
            LauncherTheme {
                SettingsScreen(
                    state, { state = it }, onBack = {}, hasWorkProfile = hasWorkProfile,
                    privateSpace = PrivateSpaceState(privateSpace, false), apps = apps,
                )
            }
        }
        compose.onNodeWithText("App boxes").performClick()
    }

    private fun openBox(name: String) = compose.onNodeWithContentDescription("Open $name").performClick()

    private fun systemBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun box(id: String) = state.appBox(id)!!

    private fun withBox(kind: AppBoxKind): String {
        state = state.addAppBox("Favorites", kind)
        return state.appBoxes.last().id
    }

    private fun list(id: String) = box(id).kind as AppBoxKind.List

    @Test
    fun listShowsAllAppsFirstWithItsSummary() {
        withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        show()

        val top = { l: String -> compose.onNodeWithContentDescription("Open $l").fetchSemanticsNode().boundsInRoot.top }
        assertTrue(top("All apps") < top("Favorites"))
        compose.onNodeWithText("List · Personal, Work, Private space · Apps").assertIsDisplayed()
        compose.onNodeWithText("Free grid · No group · Not on a drawer").assertIsDisplayed()
    }

    @Test
    fun listSaysDockedAndPlacedBoxes() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        state = state.setDock(id, DockEdge.Bottom)
        show()
        compose.onNodeWithText("List · Personal · Docked at bottom").assertIsDisplayed()
    }

    @Test
    fun newAppBoxCreatesAListAndAFreeGridAndOpensThem() {
        show()
        compose.onNodeWithContentDescription("New app box").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Mine")
        compose.onNodeWithText("Create").performClick()
        assertEquals(AppBoxKind.List(listOf(PERSONAL_ID), false), box("b1").kind)
        assertEquals(listOf(PERSONAL_ID), list("b1").groups)
        compose.onNodeWithText("Show as tabs").assertIsDisplayed()

        systemBack()
        compose.onNodeWithContentDescription("New app box").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Grid")
        compose.onNodeWithText("Free grid").performClick()
        compose.onNodeWithText("Create").performClick()
        assertEquals(AppBoxKind.FreeGrid(null, emptyMap()), box("b2").kind)
        assertEquals("Grid", box("b2").name)
        compose.onNodeWithText("None").assertIsDisplayed()
    }

    @Test
    fun renameChangesTheNameAndBlankIsIgnored() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")
        compose.onNode(hasSetTextAction()).performTextReplacement("Daily")
        assertEquals("Daily", box(id).name)
        compose.onNode(hasSetTextAction()).performTextReplacement("")
        assertEquals("Daily", box(id).name)
    }

    @Test
    fun theTitleFieldShowsOnlyWhileShowTitleIsOnAndSetsTheTitleNotTheName() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")

        compose.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        compose.onNodeWithText("Show title").performClick()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(2)
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("  Tools ")
        assertEquals("Tools", box(id).title)
        assertEquals("Favorites", box(id).name)
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Daily")
        assertEquals("Daily", box(id).name)
        assertEquals("Tools", box(id).title)
        compose.onNodeWithText("Show title").performClick()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(1)
    }

    @Test
    fun builtInBoxRenames() {
        show()
        openBox("All apps")
        compose.onNode(hasSetTextAction()).performTextReplacement("Everything")
        assertEquals("Everything", box(ALL_APPS_BOX_ID).name)
    }

    @Test
    fun showsChipsChangeTheGroupsAndTheLastOneStays() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")

        compose.onAllNodesWithText("Work")[0].performClick()
        assertEquals(listOf(PERSONAL_ID, WORK_ID), list(id).groups)
        compose.onAllNodesWithText("Personal")[0].performClick()
        assertEquals(listOf(WORK_ID), list(id).groups)
        compose.onAllNodesWithText("Work")[0].performClick()
        assertEquals(listOf(WORK_ID), list(id).groups)
    }

    @Test
    fun showsChipsNameWorkAndPrivateSpaceOnlyWhenTheyExist() {
        withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show(hasWorkProfile = false, privateSpace = false)
        openBox("Favorites")
        compose.onNodeWithText("Work").assertDoesNotExist()
        compose.onNodeWithText("Private space").assertDoesNotExist()
        compose.onAllNodesWithText("Games")[0].assertIsDisplayed()
    }

    @Test
    fun listShowsChipsOfferRecentNewAndDynamicGroupsAndToggleThem() {
        state = state.addDynamicGroup("Fresh")
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")

        compose.onAllNodesWithText("Recent")[0].assertIsDisplayed()
        compose.onAllNodesWithText("New")[0].assertIsDisplayed()
        compose.onAllNodesWithText("Fresh")[0].assertIsDisplayed()
        compose.onAllNodesWithText("Recent")[0].performClick()
        assertEquals(listOf(PERSONAL_ID, RECENT_ID), list(id).groups)
        compose.onAllNodesWithText("Recent")[0].assertIsSelected()
    }

    @Test
    fun freeGridGroupChoiceOffersNoDynamicGroup() {
        state = state.addDynamicGroup("Fresh")
        withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        show()
        openBox("Favorites")

        compose.onNodeWithText("Recent").assertDoesNotExist()
        compose.onNodeWithText("New").assertDoesNotExist()
        compose.onNodeWithText("Fresh").assertDoesNotExist()
        compose.onNodeWithText("Games").assertIsDisplayed()
    }

    @Test
    fun showAsTabsSwitchTurnsTabsOnAndOff() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")
        compose.onNodeWithText("Show as tabs").assertIsOff()
        compose.onNodeWithText("Show as tabs").performClick()
        assertTrue(list(id).showAsTabs)
        compose.onNodeWithText("Show as tabs").assertIsOn()
        compose.onNodeWithText("Show as tabs").performClick()
        assertTrue(!list(id).showAsTabs)
    }

    @Test
    fun freeGridGroupChoiceExcludesHiddenAndPrivateSpace() {
        val id = withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        show()
        openBox("Favorites")

        compose.onNodeWithText("None").assertIsSelected()
        compose.onNodeWithText("Hidden").assertDoesNotExist()
        compose.onNodeWithText("Private space").assertDoesNotExist()
        compose.onNodeWithText("Games").performClick()
        assertEquals("g1", (box(id).kind as AppBoxKind.FreeGrid).groupId)
        compose.onNodeWithText("None").assertDoesNotExist()
        compose.onNodeWithText("Games").assertIsSelected()
        compose.onNodeWithText("Work").performClick()
        assertEquals(WORK_ID, (box(id).kind as AppBoxKind.FreeGrid).groupId)
    }

    @Test
    fun theLookTilesShowTheBoxsLookAndSaveStyleAndOpaqueOnThatBoxOnly() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        state = state.addAppBox("Other", AppBoxKind.List(listOf(PERSONAL_ID), false))
        val other = state.appBoxes.last().id
        show()
        openBox("Favorites")

        compose.onNodeWithTag(LookTilesTag).assertIsDisplayed()
        compose.onNodeWithText("Bare").assertIsSelected()
        compose.onNodeWithText("Translucent card").performClick()
        assertEquals(AppBoxStyle.Card, box(id).look.style)
        assertTrue(!box(id).look.opaque)
        compose.onNodeWithText("Translucent card").assertIsSelected()
        compose.onNodeWithText("Card").performClick()
        assertEquals(AppBoxStyle.Card, box(id).look.style)
        assertTrue(box(id).look.opaque)
        compose.onNodeWithText("Card").assertIsSelected()
        compose.onNodeWithText("Translucent card").assertIsNotSelected()
        assertEquals(AppBoxStyle.Bare, box(other).look.style)
        assertTrue(!box(other).look.opaque)
    }

    @Test
    fun aBoxSavedAsAnOpaqueCardOpensWithCardSelected() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        state = state.setBoxLook(id, box(id).look.copy(style = AppBoxStyle.Card, opaque = true))
        show()
        openBox("Favorites")

        compose.onNodeWithText("Card").assertIsSelected()
        compose.onNodeWithText("Translucent card").assertIsNotSelected()
    }

    @Test
    fun lookTilesIconSizeAndLabelsChangeTheLook() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")

        compose.onNodeWithText("Bare").assertIsSelected()
        compose.onNodeWithText("Card").performClick()
        assertEquals(AppBoxStyle.Card, box(id).look.style)
        compose.onAllNodesWithText("Titled card").assertCountEquals(0)
        compose.onNodeWithText("Show title").performClick()
        assertTrue(box(id).look.showTitle)
        assertEquals(AppBoxStyle.Card, box(id).look.style)
        compose.onNodeWithText("Bare").performClick()
        assertEquals(AppBoxStyle.Bare, box(id).look.style)
        assertTrue(box(id).look.showTitle)
        compose.onNodeWithText("Large").performClick()
        assertEquals(IconSize.Large, box(id).look.iconSize)
        compose.onNodeWithText("Small").performClick()
        assertEquals(IconSize.Small, box(id).look.iconSize)
        compose.onNodeWithText("Show labels").performClick()
        assertTrue(!box(id).look.showLabels)
        assertEquals(AppBoxStyle.Bare, box(id).look.style)
        assertTrue(box(id).look.showTitle)
    }

    @Test
    fun columnsRowStartsOnAutoAndSavesTheCountTapped() {
        val id = withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        show()
        openBox("Favorites")

        compose.onNodeWithTag(BoxColumnsTag).assertIsDisplayed()
        compose.onNode(hasText("Auto") and hasAnyAncestor(hasTestTag(BoxColumnsTag))).assertIsSelected()
        compose.onNode(hasText("5") and hasAnyAncestor(hasTestTag(BoxColumnsTag))).performClick()
        assertEquals(BoxColumns.Five, box(id).look.columns)
        compose.onNode(hasText("5") and hasAnyAncestor(hasTestTag(BoxColumnsTag))).assertIsSelected()
    }

    @Test
    fun aBoxPageHasNoRowsStepper() {
        val id = withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        show()
        openBox("Favorites")

        compose.onAllNodesWithTag("boxRows").assertCountEquals(0)
        compose.onAllNodesWithText("Rows").assertCountEquals(0)
        compose.onNodeWithTag(BoxColumnsTag).assertIsDisplayed()
    }

    @Test
    fun boxPageLookScreenshot() {
        val id = withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        state = state.setBoxRows(id, 4)
        show()
        openBox("Favorites")
        compose.onNodeWithTag(BoxColumnsTag).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppBoxesPage_rows.png")
    }

    /** Box [id] alone on Home, as wide as its grid on this screen and [height] units tall from unit row [row] (from the bottom when negative). */
    private fun placeOnHome(id: String, height: Int, row: Int = 0): Pair<Int, Int> {
        val config = compose.activity.resources.configuration
        val (columns, rows) = state.gridSizeOf(HOME_ID, ScreenDp(config.screenWidthDp, config.screenHeightDp))
        val item = GridItem(Section.AppBox(id), 0, if (row < 0) rows + row else row, columns, height)
        state = state.copy(drawers = state.drawers.map { d -> if (d.id == HOME_ID) d.copy(items = listOf(item)) else d })
        return columns to rows
    }

    @Test
    fun aLookChangeTheDrawerHasNoRoomForIsNotSavedAndTheToastNamesTheDrawer() {
        val id = withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        state = state.setBoxRows(id, 2)
        // At the grid's bottom: anything taller would cross it.
        val height = box(id).minUnits().second
        placeOnHome(id, height, row = -height)
        val placed = state
        show()
        openBox("Favorites")

        compose.onNodeWithText("Show title").performClick()
        assertEquals(placed, state)
        assertEquals("No room on Home", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun scrollRowStartsOnAutoAndSavesTheDirectionTapped() {
        val id = withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        show()
        openBox("Favorites")

        compose.onNodeWithTag(BoxScrollTag).assertIsDisplayed()
        compose.onNode(hasText("Auto") and hasAnyAncestor(hasTestTag(BoxScrollTag))).assertIsSelected()
        compose.onNode(hasText("Horizontal") and hasAnyAncestor(hasTestTag(BoxScrollTag))).performClick()
        assertEquals(BoxScroll.Horizontal, box(id).look.scroll)
    }

    @Test
    fun aListBoxsScrollingStartsOnPagesAndRowsSavesItemForThatBoxOnly() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        state = state.addAppBox("Other", AppBoxKind.List(listOf(PERSONAL_ID), false))
        val others = state.appBoxes.filter { it.id != id }
        show()
        openBox("Favorites")

        compose.onNodeWithTag(BoxSnapTag).performScrollTo().assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppBoxesPage_scrolling.png")
        compose.onNode(hasText("Pages") and hasAnyAncestor(hasTestTag(BoxSnapTag))).assertIsSelected()
        compose.onNode(hasText("Rows") and hasAnyAncestor(hasTestTag(BoxSnapTag))).performClick()

        assertEquals(ScrollSnap.Item, box(id).look.snap)
        assertEquals(others, state.appBoxes.filter { it.id != id })
        compose.onNode(hasText("Rows") and hasAnyAncestor(hasTestTag(BoxSnapTag))).assertIsSelected()
    }

    @Test
    fun aFreeGridPageHasNoScrollingChoice() {
        withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        show()
        openBox("Favorites")
        compose.onNodeWithTag(BoxScrollTag).assertIsDisplayed()
        compose.onNodeWithTag(BoxSnapTag).assertDoesNotExist()
    }

    @Test
    fun dockingShowsOneSwitchPerDrawerAndOffHidesThem() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")

        compose.onNodeWithText("Show on Home").assertDoesNotExist()
        compose.onNodeWithText("Not on a drawer yet").assertIsDisplayed()
        compose.onNodeWithText("Top").performClick()
        assertEquals(DockEdge.Top, box(id).dock)
        compose.onNodeWithText("Show on Home").assertIsOff()
        compose.onNodeWithText("Show on Home").performClick()
        assertEquals(listOf(HOME_ID), box(id).dockOn)
        compose.onNodeWithText("Show on Home").assertIsOn()
        compose.onNodeWithText("Show on Apps").performClick()
        assertEquals(setOf(HOME_ID, "apps"), box(id).dockOn.toSet())
        compose.onNodeWithText("Show on Apps").performClick()
        assertEquals(listOf(HOME_ID), box(id).dockOn)
        compose.onNodeWithText("Bottom").performClick()
        assertEquals(DockEdge.Bottom, box(id).dock)
        compose.onNodeWithText("Off").performClick()
        assertNull(box(id).dock)
        compose.onNodeWithText("Show on Home").assertDoesNotExist()
        compose.onAllNodesWithText("Show on Apps").assertCountEquals(0)
    }

    @Test
    fun undockedBoxNamesTheDrawersItIsPlacedOn() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        state = state.placeAppBox(HOME_ID, id)!!
        show()
        openBox("Favorites")
        compose.onNodeWithText("On").assertIsDisplayed()
        compose.onNodeWithText("Home").assertIsDisplayed()
        compose.onNodeWithText("Add to drawer…").assertIsDisplayed()
    }

    @Test
    fun boxHeldOnlyOnASearchScreenNamesThatDrawerAsSearchScreen() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        val entry = GridItem(Section.AppBox(id), 0, 5, 8, 4)
        state = state.copy(drawers = state.drawers.map { d ->
            if (d.id == "apps") d.copy(keyboard = d.items.filter { it.section == Section.Search } + entry) else d
        })
        show()
        compose.onNodeWithText("List · Personal · Apps search screen").assertIsDisplayed()
    }

    @Test
    fun boxHeldInItemsNamesTheDrawerPlainly() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        state = state.placeAppBox(HOME_ID, id)!!
        show()
        compose.onNodeWithText("List · Personal · Home").assertIsDisplayed()
    }

    private val opened = mutableListOf<String>()

    private fun chip(label: String) = hasText(label) and hasClickAction() and !hasAnyAncestor(isDialog())

    /** The box's page with [onOpenPage] recorded, the drawers being Home, Apps and "Extra". */
    private fun showPage(id: String, placeOn: List<String>) {
        state = state.addDrawer("Extra", 4, 6)
        placeOn.forEach { d ->
            val at = if (d == "extra") state.drawers.last().id else d
            state = state.copy(drawers = state.drawers.map { if (it.id == at) it.copy(items = listOf(GridItem(Section.AppBox(id), 0, 0, 4, 1))) else it })
        }
        compose.setContent {
            LauncherTheme {
                AppBoxesPage(
                    state, hasWorkProfile = true, hasPrivateSpace = true, onSettingsChange = { state = it }, onBack = {},
                    openBox = id, onOpenPage = { opened += it },
                )
            }
        }
    }

    @Test
    fun undockedBoxShowsAChipPerDrawerHoldingItAndTappingOneOpensThatDrawer() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        showPage(id, listOf(HOME_ID, "apps"))

        compose.onNode(chip("Apps")).assertIsDisplayed()
        compose.onNodeWithText("Extra").assertDoesNotExist()
        compose.onNode(chip("Apps")).performClick()
        assertEquals(listOf(drawerPage("apps")), opened)
        compose.onNode(chip("Home")).performClick()
        assertEquals(listOf(drawerPage("apps"), drawerPage(HOME_ID)), opened)
    }

    @Test
    fun addToDrawerListsOnlyDrawersNotHoldingTheBoxAndPlacesItOnThePickedOne() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        showPage(id, listOf(HOME_ID))
        val extra = state.drawers.last().id

        compose.onNodeWithText("Add to drawer…").performClick()
        compose.onNode(hasText("Home") and hasAnyAncestor(isDialog())).assertDoesNotExist()
        compose.onNode(hasText("Apps") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNode(hasText("Extra") and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()

        assertTrue(state.drawers.first { it.id == extra }.items.any { it.section == Section.AppBox(id) })
        compose.onNodeWithText("Add an app box").assertDoesNotExist()
        compose.onNode(chip("Extra")).assertIsDisplayed()
        compose.onNode(chip(drawerLabelOf(extra))).performClick()
        assertEquals(listOf(drawerPage(extra)), opened)
    }

    private fun drawerLabelOf(id: String) = state.drawers.first { it.id == id }.name

    @Test
    fun aBoxOnEveryDrawerHasNoAddToDrawerChip() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        showPage(id, listOf(HOME_ID, "apps", "extra"))

        compose.onNodeWithText("Add to drawer…").assertDoesNotExist()
    }

    @Test
    fun newGroupOnAListBoxCreatesAGroupCheckedAmongTheShowsChips() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")

        compose.onAllNodesWithText("New group…")[0].performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Tools")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()

        val group = state.groups.single { it.name == "Tools" }
        assertTrue(group.id in list(id).groups)
        compose.onAllNodesWithText("Tools")[0].assertIsSelected()
    }

    @Test
    fun newGroupOnAFreeGridBecomesItsGroupAndABlankNameCreatesNothing() {
        val id = withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        show()
        openBox("Favorites")
        val before = state.groups

        compose.onNodeWithText("New group…").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals(before, state.groups)

        compose.onNodeWithText("New group…").performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Tools")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()

        val group = state.groups.single { it.name == "Tools" }
        assertEquals(group.id, (box(id).kind as AppBoxKind.FreeGrid).groupId)
        compose.onNodeWithText("Tools").assertIsSelected()
    }

    @Test
    fun deleteRemovesTheBoxAfterConfirmAndCancelKeepsIt() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")

        compose.onNodeWithContentDescription("Delete Favorites").performScrollTo().performClick()
        compose.onNodeWithText("Delete Favorites?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(state.appBox(id) != null)
        compose.onNodeWithContentDescription("Delete Favorites").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        assertNull(state.appBox(id))
        compose.onNodeWithContentDescription("Open All apps").assertIsDisplayed()
    }

    @Test
    fun builtInBoxHasNoDeleteButAnInfoLine() {
        show()
        openBox("All apps")
        compose.onNodeWithContentDescription("Delete All apps").assertDoesNotExist()
        compose.onNodeWithText("The built-in box can't be deleted.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun beforeTypingChipsSetAndClearTheIdleGroups() {
        val id = withBox(AppBoxKind.List(listOf(PERSONAL_ID), false))
        show()
        openBox("Favorites")
        compose.onNodeWithText("Before typing").assertIsDisplayed()
        compose.onNodeWithText("Same apps").assertIsSelected()
        compose.onAllNodesWithText("Recent")[1].performClick()
        assertEquals(listOf(RECENT_ID), list(id).idleGroups)
        assertEquals(listOf(PERSONAL_ID), list(id).groups)
        compose.onNodeWithText("Same apps").assertIsNotSelected()
        compose.onNodeWithText("Same apps").performClick()
        assertEquals(emptyList<String>(), list(id).idleGroups)
        compose.onNodeWithText("Same apps").assertIsSelected()
    }

    @Test
    fun aFreeGridPageHasNoBeforeTyping() {
        withBox(AppBoxKind.FreeGrid(null, emptyMap()))
        show()
        openBox("Favorites")
        compose.onNodeWithText("Before typing").assertDoesNotExist()
    }

    /** A list box whose tabs keep the order given: [addAppBox] sorts them into the groups' order. */
    private fun orderedBox(groups: List<String>, idle: List<String> = emptyList()): String {
        val id = withBox(AppBoxKind.List(groups, true))
        state = state.setBoxGroups(id, groups).setBoxIdleGroups(id, idle)
        return id
    }

    private fun rowY(list: String, id: String) = compose.onNodeWithTag(orderRowTag(list, id)).fetchSemanticsNode().positionInRoot.y

    private fun SemanticsNodeInteraction.customAction(label: String): CustomAccessibilityAction? =
        fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)?.firstOrNull { it.label == label }

    private fun moveRow(list: String, id: String, label: String) {
        val action = compose.onNodeWithTag(orderRowTag(list, id)).customAction(label)!!
        compose.runOnUiThread { action.action() }
        compose.waitForIdle()
    }

    @Test
    fun tabOrderListsTheShownGroupsInOrderAndOnlyWithTabsAndTwoGroups() {
        val id = orderedBox(listOf(PERSONAL_ID, WORK_ID, RECENT_ID))
        show()
        openBox("Favorites")

        compose.onNodeWithText("Tab order").performScrollTo().assertIsDisplayed()
        val personal = rowY(TabOrderTag, PERSONAL_ID)
        val work = rowY(TabOrderTag, WORK_ID)
        val recent = rowY(TabOrderTag, RECENT_ID)
        assertTrue("$personal $work $recent", personal < work && work < recent)
        state = state.setBoxTabs(id, false)
        compose.waitForIdle()
        compose.onAllNodesWithText("Tab order").assertCountEquals(0)
        state = state.setBoxTabs(id, true).setBoxGroups(id, listOf(PERSONAL_ID))
        compose.waitForIdle()
        compose.onAllNodesWithText("Tab order").assertCountEquals(0)
    }

    @Test
    fun draggingARowsHandleTwoRowsUpMovesItToTheTop() {
        val id = orderedBox(listOf(PERSONAL_ID, WORK_ID, RECENT_ID))
        show()
        openBox("Favorites")
        compose.onNodeWithText("Tab order").performScrollTo()

        val rowHeight = rowY(TabOrderTag, WORK_ID) - rowY(TabOrderTag, PERSONAL_ID)
        compose.onNodeWithContentDescription("Drag to reorder Recent").performTouchInput {
            down(center); moveBy(Offset(0f, -2 * rowHeight)); up()
        }
        assertEquals(listOf(RECENT_ID, PERSONAL_ID, WORK_ID), list(id).groups)
    }

    @Test
    fun moveDownOnARowSavesTheNewOrderAndFirstRowHasNoMoveUp() {
        val id = orderedBox(listOf(PERSONAL_ID, WORK_ID, RECENT_ID))
        show()
        openBox("Favorites")
        compose.onNodeWithText("Tab order").performScrollTo()

        assertNull(compose.onNodeWithTag(orderRowTag(TabOrderTag, PERSONAL_ID)).customAction("Move up"))
        assertNull(compose.onNodeWithTag(orderRowTag(TabOrderTag, RECENT_ID)).customAction("Move down"))
        moveRow(TabOrderTag, PERSONAL_ID, "Move down")
        assertEquals(listOf(WORK_ID, PERSONAL_ID, RECENT_ID), list(id).groups)
        moveRow(TabOrderTag, RECENT_ID, "Move up")
        assertEquals(listOf(WORK_ID, RECENT_ID, PERSONAL_ID), list(id).groups)
    }

    @Test
    fun withoutAWorkProfileTheListSkipsWorkAndMovingKeepsItsPlace() {
        val id = orderedBox(listOf(PERSONAL_ID, WORK_ID, RECENT_ID))
        show(hasWorkProfile = false)
        openBox("Favorites")
        compose.onNodeWithText("Tab order").performScrollTo()

        compose.onAllNodesWithTag(orderRowTag(TabOrderTag, WORK_ID)).assertCountEquals(0)
        moveRow(TabOrderTag, RECENT_ID, "Move up")
        assertEquals(listOf(RECENT_ID, PERSONAL_ID, WORK_ID), list(id).groups)
    }

    @Test
    fun beforeTypingOrderMovesIdleGroupsOnly() {
        val id = orderedBox(listOf(PERSONAL_ID, WORK_ID, RECENT_ID), listOf(RECENT_ID, PERSONAL_ID))
        show()
        openBox("Favorites")
        compose.onNodeWithText("Before typing order").performScrollTo().assertIsDisplayed()

        moveRow(IdleOrderTag, RECENT_ID, "Move down")
        assertEquals(listOf(PERSONAL_ID, RECENT_ID), list(id).idleGroups)
        assertEquals(listOf(PERSONAL_ID, WORK_ID, RECENT_ID), list(id).groups)
    }

    @Test
    fun tabOrderScreenshot() {
        val id = orderedBox(listOf(PERSONAL_ID, WORK_ID, RECENT_ID), listOf(RECENT_ID, PERSONAL_ID))
        show()
        openBox("Favorites")
        compose.onNodeWithText("Before typing order").performScrollTo().assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppBoxesPage_tabOrder.png")
    }

    private val mail = AppEntry("Mail", "mail", "mail.Main")
    private val maps = AppEntry("Maps", "maps", "maps.Main")

    /** A folder owning a group of [mail] and [maps], opened on its page with both installed. */
    private fun openFolder(icon: FolderIcon = FolderIcon.Grid): String {
        state = state.addFolder("Media", null)
        val id = state.appBoxes.last().id
        val group = folder(id).groupId!!
        state = state.setInGroup(group, mail.key, true).setInGroup(group, maps.key, true)
        state = state.setFolderIcon(id, icon)
        show(apps = listOf(mail, maps))
        openBox("Media")
        return id
    }

    private fun folder(id: String) = box(id).kind as AppBoxKind.Folder

    @Test
    fun aFolderPageShowsGroupLookTilesIconSizeAndLabelsButNoDocking() {
        openFolder()
        compose.onNodeWithText("Group").assertIsDisplayed()
        compose.onNodeWithText("Own group").assertIsDisplayed()
        for (look in listOf(FolderLook.Grid, FolderLook.Stacked, FolderLook.Item)) compose.onNodeWithTag(folderTileTag(look)).assertIsDisplayed()
        compose.onNodeWithText("2x2 preview").assertIsDisplayed()
        compose.onNodeWithText("Icon size").assertIsDisplayed()
        compose.onNodeWithText("Show labels").assertIsDisplayed()
        compose.onNodeWithText("Icon of").assertDoesNotExist()
        for (gone in listOf("Docking", "Show title", "Columns", "Scroll direction", "Scrolling")) compose.onNodeWithText(gone).assertDoesNotExist()
        compose.onNodeWithText("Add to drawer…").assertExists()
    }

    @Test
    fun pickingPersonalInTheGroupDropdownKeepsTheOldGroup() {
        val id = openFolder()
        val own = folder(id).groupId
        compose.onNodeWithText("Own group").performClick()
        compose.onNode(hasText("Personal") and hasAnyAncestor(isPopup())).performClick()
        assertEquals(AppBoxKind.Folder(PERSONAL_ID, FolderIcon.Grid, ownsGroup = false), box(id).kind)
        assertTrue(state.groups.any { it.id == own })
    }

    @Test
    fun theGroupDropdownNewGroupSetsAFreshGroup() {
        val id = openFolder()
        compose.onNodeWithText("Own group").performClick()
        compose.onNode(hasText("New group…") and hasAnyAncestor(isPopup())).performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Podcasts")
        compose.onNode(hasText("Save") and hasAnyAncestor(isDialog())).performClick()
        val group = state.groups.single { it.name == "Podcasts" }
        assertEquals(group.id, folder(id).groupId)
        assertEquals(false, folder(id).ownsGroup)
    }

    @Test
    fun tappingStackedSavesTheStackedLook() {
        val id = openFolder()
        compose.onNodeWithText("Stacked").performClick()
        assertEquals(FolderIcon.Stacked, folder(id).icon)
        compose.onNodeWithTag(folderTileTag(FolderLook.Stacked)).assertIsSelected()
        compose.onNodeWithTag(folderTileTag(FolderLook.Grid)).assertIsNotSelected()
    }

    @Test
    fun tappingAppIconPicksTheFirstItemAndIconOfPicksAnother() {
        val id = openFolder()
        compose.onNodeWithText("App icon").performClick()
        assertEquals(FolderIcon.Item(mail.key), folder(id).icon)
        compose.onNodeWithText("Icon of").assertIsDisplayed()
        compose.onNodeWithText("Mail").performClick()
        compose.onNode(hasText("Maps") and hasAnyAncestor(isPopup())).performClick()
        assertEquals(FolderIcon.Item(maps.key), folder(id).icon)
    }

    @Test
    fun appIconIsDisabledForAnEmptyFolder() {
        state = state.addFolder("Media", null)
        val id = state.appBoxes.last().id
        show()
        openBox("Media")
        compose.onNodeWithTag(folderTileTag(FolderLook.Item)).assertIsNotEnabled()
        compose.onNodeWithText("App icon").performClick()
        assertEquals(FolderIcon.Grid, folder(id).icon)
        compose.onNodeWithText("Icon of").assertDoesNotExist()
    }

    @Test
    fun newAppBoxFolderWithOwnGroupMakesTheGroupToo() {
        show()
        compose.onNodeWithContentDescription("New app box").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Music")
        compose.onNode(hasText("Folder") and hasAnyAncestor(isDialog())).performClick()
        compose.onNode(hasText("Own group") and hasAnyAncestor(isDialog())).assertIsSelected()
        compose.onNodeWithText("Create").performClick()
        val folder = box("b1")
        assertEquals("Music", folder.name)
        val group = state.groups.single { it.name == "Music" }
        assertEquals(AppBoxKind.Folder(group.id, FolderIcon.Grid, ownsGroup = true), folder.kind)
    }

    @Test
    fun newAppBoxFolderOnPersonalAddsNoGroup() {
        show()
        val groups = state.groups
        compose.onNodeWithContentDescription("New app box").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Music")
        compose.onNode(hasText("Folder") and hasAnyAncestor(isDialog())).performClick()
        compose.onNode(hasText("Personal") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("Create").performClick()
        assertEquals(AppBoxKind.Folder(PERSONAL_ID, FolderIcon.Grid, ownsGroup = false), box("b1").kind)
        assertEquals(groups, state.groups)
    }

    @Test
    fun deletingAFolderThatOwnsItsGroupSaysSoAndRemovesBoth() {
        val id = openFolder()
        compose.onNodeWithContentDescription("Delete Media").performScrollTo().performClick()
        compose.onNodeWithText("Its group Media goes too").assertIsDisplayed()
        compose.onNode(hasText("Delete") and hasAnyAncestor(isDialog())).performClick()
        assertNull(state.appBox(id))
        assertTrue(state.groups.none { it.name == "Media" })
    }

    @Test
    fun deletingAFolderOnAnotherGroupSaysNothingAboutAGroup() {
        val id = openFolder()
        state = state.setFolderGroup(id, PERSONAL_ID)
        compose.onNodeWithContentDescription("Delete Media").performScrollTo().performClick()
        compose.onNodeWithText("Its group", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
    fun folderPageScreenshot() {
        openFolder(FolderIcon.Item(mail.key))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppBoxesPage_folder.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w412dp-h915dp-night-xhdpi")
    fun folderPageDarkScreenshot() {
        openFolder(FolderIcon.Item(mail.key))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppBoxesPage_folder_dark.png")
    }
}
