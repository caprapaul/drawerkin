package com.paul.launcher

import android.graphics.Bitmap
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Dragging the items of an open folder's popup: reordering inside the card, and out of it onto a drawer. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h860dp")
class FolderDragTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun clearIcons() {
        AppIconVersions.clear()
        AppIconCache.clear()
    }

    private val apps = listOf("Calendar", "Camera", "Clock", "Maps", "Messages", "Settings")
        .map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
    private val calendar = apps[0]
    private val camera = apps[1]
    private val clock = apps[2]
    private val maps = apps[3]
    private val docs = Section.Shortcut(camera.packageName, "doc-1", "Docs")
    private val bank = AppEntry("Bank", "bank", "bank.Main", profile = 12, privateSpace = true)

    /** The test screen: 19 by 52 units, in cells of a Medium app's [APP] by [APP] units. */
    private val screen = ScreenDp(320, 860)

    private class FakeShortcuts : ShortcutSystem {
        override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) =
            ShortcutLook(Bitmap.createBitmap(iconPx, iconPx, Bitmap.Config.ARGB_8888).asImageBitmap(), true, null)

        override fun start(shortcut: Section.Shortcut) = true
        override fun syncPins(held: Set<ShortcutKey>) {}
    }

    private var settings by mutableStateOf(LauncherSettings())

    /** How many times the launcher saved its settings. */
    private var saves = 0

    private val LauncherSettings.folderId get() = appBoxes.last().id

    private val LauncherSettings.folderGroup get() = (appBoxes.last().kind as AppBoxKind.Folder).groupId!!

    private fun LauncherSettings.membersOf(groupId: String) = groups.first { it.id == groupId }.apps

    /** [this] in units: each cell a Medium app's [APP] by [APP] units. */
    private fun GridItem.units() = copy(column = column * APP, row = row * APP, width = width * APP, height = height * APP)

    /** Home's items, back in cells. */
    private fun homeItems() = settings.drawers.first { it.id == HOME_ID }.items.map { it.copy(column = it.column / APP, row = it.row / APP, width = it.width / APP, height = it.height / APP) }

    /** Apps' items, back in cells. */
    private fun appsItems() = settings.drawers.first { it.id == "apps" }.items.map { it.copy(column = it.column / APP, row = it.row / APP, width = it.width / APP, height = it.height / APP) }

    /**
     * The launcher on Home, which holds only the folder [made] adds, at cell (0, 0); only a swipe left from Home leads to
     * Apps, whose grid is empty, so only Home's right edge strip leads there.
     */
    private fun show(made: LauncherSettings, entries: List<AppEntry> = apps, privateSpace: PrivateSpaceState = PrivateSpaceState(false, false)) {
        val home = DEFAULT_HOME.copy(
            gestures = mapOf(Gesture.SwipeLeft to "apps"),
            items = listOf(GridItem(Section.AppBox(made.folderId), 0, 0, 1, 1).units()),
        )
        val appsDrawer = DEFAULT_DRAWER.copy(items = emptyList())
        settings = made.copy(drawers = listOf(home, appsDrawer))
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalShortcutSystem provides FakeShortcuts()) {
                    LauncherContent(
                        entries,
                        onLaunch = {},
                        homePresses = 0,
                        settings = settings,
                        onSettingsChange = {
                            settings = it
                            saves++
                        },
                        privateSpace = privateSpace,
                    )
                }
            }
        }
    }

    /** A folder called Social on its own group holding [members] (apps or shortcuts), in that order. */
    private fun ownFolder(vararg members: Any): LauncherSettings {
        val made = LauncherSettings().addFolder("Social", null)
        val groupId = made.folderGroup
        return members.fold(made) { s, m ->
            if (m is Section.Shortcut) s.setShortcutInGroup(groupId, m, true) else s.setInGroup(groupId, (m as AppEntry).key, true)
        }
    }

    /** A folder called Social on group [groupId], which it doesn't own. */
    private fun folderOn(groupId: String) = LauncherSettings().addFolder("Social", groupId)

    private fun open() {
        compose.onNodeWithText("Social").performClick()
        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()
    }

    private val inCard = hasAnyAncestor(hasTestTag(FolderPopupTag))

    /** The middle, in px, of the icon of item [label] in the open folder's card. */
    private fun iconInCard(label: String): Offset {
        val cell = compose.onNode(hasText(label) and inCard).fetchSemanticsNode().boundsInRoot
        return compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.center }.first { cell.contains(it) }
    }

    /** The middle, in px, of the top-left unit of cell [cell] of a drawer's grid on this screen, inside the 8 dp inset. */
    private fun cellMiddle(cell: Cell): Offset = with(compose.density) {
        val (columns, rows) = autoGridSize(screen)
        Offset((8f + (screen.width - 16f) / columns * (cell.column * APP + 0.5f)).dp.toPx(), (8f + (screen.height - 16f) / rows * (cell.row * APP + 0.5f)).dp.toPx())
    }

    /** The launcher's window. */
    private fun window() = compose.onAllNodes(isRoot()).onFirst()

    /** Long-presses item [label]'s icon in the card, without lifting. */
    private fun pickUp(label: String) {
        val from = iconInCard(label)
        window().performTouchInput { down(from) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 100L)
    }

    /** Moves the finger held down to [to] (px), and lets the launcher take in where the drag is. */
    private fun moveFinger(to: Offset) {
        window().performTouchInput { moveTo(to) }
        compose.waitForIdle()
    }

    private fun lift() {
        window().performTouchInput { up() }
        compose.waitForIdle()
    }

    /** A point (px) 12 dp in from the screen's right edge, halfway down: in its strip, below the card. */
    private fun inRightStrip(): Offset = with(compose.density) { Offset((screen.width - 12).dp.toPx(), (screen.height / 2).dp.toPx()) }

    @Test
    fun inAnOwnFolderDraggingAnItemOntoAnotherSlotReordersTheGroup() {
        show(ownFolder(calendar, camera, clock, maps))
        open()
        val onCalendar = iconInCard("Calendar")
        pickUp("Maps")
        moveFinger(onCalendar)

        // The others shift to show where it lands, that slot outlined; the drawer under the card shows no drop.
        compose.onNode(hasTestTag(DropTargetTag) and inCard).assertIsDisplayed()
        compose.onAllNodesWithTag(DropTargetTag).assertCountEquals(1)
        assertTrue(iconInCard("Calendar").x > onCalendar.x)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/FolderDrag_reorder.png")
        lift()

        assertEquals(1, saves)
        assertEquals(listOf(maps, calendar, camera, clock).map { it.key }, settings.membersOf(settings.folderGroup))
        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
    }

    @Test
    fun inAPersonalFolderTheSameDragMovesNothing() {
        show(folderOn(PERSONAL_ID))
        open()
        val before = settings
        val onCalendar = iconInCard("Calendar")
        pickUp("Maps")
        moveFinger(onCalendar)

        compose.onNodeWithTag(DraggedAppTag).assertIsDisplayed()
        compose.onNodeWithTag(DropTargetTag).assertDoesNotExist()
        compose.onNodeWithTag(DropRefusedTag).assertDoesNotExist()
        assertEquals(onCalendar, iconInCard("Calendar"))
        lift()

        assertEquals(0, saves)
        assertEquals(before, settings)
        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()
    }

    @Test
    fun draggedOutOfTheCardTheItemLandsOnHomeAndLeavesTheGroup() {
        show(ownFolder(calendar, camera, clock, maps))
        open()
        pickUp("Camera")
        moveFinger(cellMiddle(Cell(2, 5)))

        // The popup closed once the icon left the card; the drag goes on over Home.
        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
        compose.onNodeWithTag(FolderPopupScrimTag).assertDoesNotExist()
        compose.onNodeWithTag(DraggedAppTag).assertIsDisplayed()
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/FolderDrag_out.png")
        lift()

        assertEquals(1, saves)
        assertEquals(GridItem(Section.App(camera.key), 2, 5, 1, 1), homeItems().last())
        assertEquals(listOf(calendar, clock, maps).map { it.key }, settings.membersOf(settings.folderGroup))
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
    }

    @Test
    fun outOfAPersonalFolderTheAppIsPinnedAndPersonalUnchanged() {
        show(folderOn(PERSONAL_ID))
        open()
        val before = settings
        pickUp("Clock")
        moveFinger(cellMiddle(Cell(2, 5)))
        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
        lift()

        assertEquals(GridItem(Section.App(clock.key), 2, 5, 1, 1), homeItems().last())
        assertEquals(before.groups, settings.groups)
    }

    @Test
    fun aShortcutDraggedOutOfAnOwnFolderLandsOnHomeAndLeavesTheGroup() {
        show(ownFolder(calendar, docs))
        open()
        pickUp("Docs")
        moveFinger(cellMiddle(Cell(1, 6)))
        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
        lift()

        assertEquals(GridItem(docs, 1, 6, 1, 1), homeItems().last())
        val group = settings.groups.first { it.id == settings.folderGroup }
        assertEquals(listOf(calendar.key), group.apps)
        assertEquals(emptyList<Section.Shortcut>(), group.shortcuts)
    }

    @Test
    fun releasedOnTheFoldersOwnCellNothingChanges() {
        show(ownFolder(calendar, camera, clock, maps))
        open()
        val before = settings
        pickUp("Clock")
        moveFinger(cellMiddle(Cell(0, 0)))
        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
        lift()

        assertEquals(before, settings)
        assertEquals(listOf(GridItem(Section.AppBox(settings.folderId), 0, 0, 1, 1)), homeItems())
    }

    @Test
    fun heldAtTheRightEdgeItDropsOnAppsAndLeavesTheGroup() {
        show(ownFolder(calendar, camera, clock, maps))
        open()
        pickUp("Camera")
        moveFinger(inRightStrip())
        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
        compose.onNode(hasTestTag(DragEdgeTag) and hasText("Apps")).assertIsSelected()
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
        compose.waitForIdle()

        moveFinger(cellMiddle(Cell(1, 2)))
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        lift()

        assertEquals(listOf(GridItem(Section.App(camera.key), 1, 2, 1, 1)), appsItems())
        assertEquals(listOf(calendar, clock, maps).map { it.key }, settings.membersOf(settings.folderGroup))
        assertEquals(listOf(GridItem(Section.AppBox(settings.folderId), 0, 0, 1, 1)), homeItems())
    }

    @Test
    fun overTheCardTheEdgeStripDoesNotSwitch() {
        show(ownFolder(calendar, camera, clock, maps))
        open()
        val card = compose.onNodeWithTag(FolderPopupTag).fetchSemanticsNode().boundsInRoot
        pickUp("Camera")
        // In the right strip, and still over the card's right end.
        moveFinger(Offset(inRightStrip().x, card.center.y))
        compose.mainClock.advanceTimeBy(EdgeHoldMillis * 2)
        compose.waitForIdle()

        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()
        compose.onNode(hasTestTag(DragEdgeTag) and hasText("Apps")).assertIsNotSelected()
        lift()
        assertEquals(emptyList<GridItem>(), appsItems())
        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()
    }

    @Test
    fun heldAtTheBottomOfTheItemAreaTheCardScrolls() {
        val many = apps + List(18) { AppEntry("Tool %02d".format(it), "tool$it", "tool$it.Main") }
        show(ownFolder(*many.toTypedArray()), entries = many)
        open()
        val items = compose.onNodeWithTag(FolderPopupItemsTag)
        val scroll = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        fun scrolled() = compose.onNode(scroll and hasTestTag(FolderPopupItemsTag)).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertEquals(0f, scrolled())
        val area = items.fetchSemanticsNode().boundsInRoot
        pickUp("Calendar")
        // Just inside the item area's bottom edge.
        moveFinger(Offset(area.center.x, area.bottom - with(compose.density) { 8.dp.toPx() }))
        compose.mainClock.advanceTimeBy(EdgePageHoldMillis * 2 + 600)
        compose.waitForIdle()

        assertTrue(scrolled() > 0f)
        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()
        lift()
    }

    @Test
    fun aPrivateAppInTheCardIsNotDragged() {
        show(folderOn(PRIVATE_ID), entries = apps + bank, privateSpace = PrivateSpaceState(exists = true, locked = false))
        open()
        pickUp("Bank")
        moveFinger(cellMiddle(Cell(2, 5)))

        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        lift()
        assertEquals(0, saves)
        assertFalse(settings.drawers.first { it.id == HOME_ID }.items.any { it.section == Section.App(bank.key) })
    }
}

private const val APP = 6
