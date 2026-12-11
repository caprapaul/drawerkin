package com.paul.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h860dp")
class DockedBoxesTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf("Calendar", "Camera", "Clock", "Maps", "Messages", "Settings")
        .map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
    private val camera = apps[1]
    private val maps = apps[3]
    private val launched = mutableListOf<AppEntry>()

    /** A group of Camera and Maps, which the docked boxes show. */
    private val dockGroup = AppGroup("g1", "Dock", listOf(camera.key, maps.key))

    /** A free-grid box of [dockGroup] docked at [edge] on drawers [on], [rows] rows tall in [look]. */
    private fun docked(id: String, edge: DockEdge, on: List<String>, rows: Int = 1, look: AppBoxLook = AppBoxLook()) =
        AppBox(id, id, AppBoxKind.FreeGrid(dockGroup.id, emptyMap()), look, edge, rows, on)

    private var settings by mutableStateOf(LauncherSettings())

    private fun setLauncher(vararg boxes: AppBox) {
        settings = settings.copy(groups = settings.groups + dockGroup, appBoxes = settings.appBoxes + boxes)
        compose.setContent {
            LauncherTheme {
                LauncherContent(apps, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it })
            }
        }
    }

    private fun box(id: String) = compose.onNodeWithTag(dockedBoxTag(id))

    private fun boundsOf(id: String) = box(id).getBoundsInRoot()

    private val rootBottom get() = compose.onRoot().getBoundsInRoot().bottom

    @Test
    fun aBottomBoxShowsOnTheDrawersItDocksOnAndNotOnOthers() {
        setLauncher(docked("b1", DockEdge.Bottom, listOf(HOME_ID)))
        box("b1").assertIsDisplayed()
        compose.onNodeWithText("Camera").assertIsDisplayed()

        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        box("b1").assertDoesNotExist()
    }

    @Test
    fun theUnderLayerHoldsTheBoxesOnlyTheDrawerLeftHasAndTheOverLayerTheRest() {
        val fromOnly = docked("from", DockEdge.Bottom, listOf(HOME_ID))
        val toOnly = docked("to", DockEdge.Bottom, listOf("apps"))
        val both = docked("both", DockEdge.Top, listOf(HOME_ID, "apps"))
        val neither = docked("neither", DockEdge.Top, listOf("other"))
        val boxes = listOf(fromOnly, toOnly, both, neither)
        val held = { layer: DockLayer, move: DockMove -> boxes.filter { layer.holds(it, move) } }
        val slide = DockMove(HOME_ID, "apps") { 0.5f }

        assertEquals(listOf(fromOnly), held(DockLayer.Under, slide))
        assertEquals(listOf(toOnly, both), held(DockLayer.Over, slide))
        assertEquals(listOf(fromOnly, toOnly, both), held(DockLayer.All, slide))
        // At rest nothing is under.
        val rest = DockMove(HOME_ID, HOME_ID) { 1f }
        assertEquals(emptyList<AppBox>(), held(DockLayer.Under, rest))
        assertEquals(listOf(fromOnly, both), held(DockLayer.Over, rest))
    }

    @Test
    fun eachLayerDrawsOnlyItsBoxesInAStackAsTallAsThey() {
        // On Home "from" is nearest the edge and "both" above it; on Apps "both" alone.
        val from = docked("from", DockEdge.Bottom, listOf(HOME_ID), rows = 2)
        val both = docked("both", DockEdge.Bottom, listOf(HOME_ID, "apps"))
        settings = settings.copy(groups = settings.groups + dockGroup, appBoxes = listOf(from, both))
        var layer by mutableStateOf(DockLayer.Under)
        compose.setContent {
            LauncherTheme {
                DockedBoxes(
                    settings,
                    DockMove(HOME_ID, "apps") { 0f },
                    HOME_ID,
                    apps,
                    onLaunch = {},
                    onSettingsChange = {},
                    swipes = DrawerSwipes(emptySet(), 100f, 1000f, { null }) {},
                    onEditLayout = {},
                    onSettings = {},
                    layer = layer,
                )
            }
        }
        box("from").assertExists()
        box("both").assertDoesNotExist()
        compose.onNodeWithTag(dockTag(DockEdge.Bottom)).assertHeightIsEqualTo(from.dockHeightDp.dp)

        compose.runOnUiThread { layer = DockLayer.Over }
        box("from").assertDoesNotExist()
        box("both").assertExists()
        // Up to where "both" reaches on Home, above "from".
        compose.onNodeWithTag(dockTag(DockEdge.Bottom)).assertHeightIsEqualTo((from.dockHeightDp + both.dockHeightDp).dp)
    }

    @Test
    fun theBottomDockFadesAsTheDrawerGoesToItsKeyboardLayoutAndTheTopOneStays() {
        settings = settings.copy(
            groups = settings.groups + dockGroup,
            appBoxes = listOf(docked("top", DockEdge.Top, listOf(HOME_ID)), docked("bottom", DockEdge.Bottom, listOf(HOME_ID))),
        )
        var fade by mutableFloatStateOf(0f)
        compose.setContent {
            LauncherTheme {
                Surface(color = Color.Black) {
                    DockedBoxes(
                        settings,
                        DockMove(HOME_ID, HOME_ID) { 1f },
                        HOME_ID,
                        apps,
                        onLaunch = { launched += it },
                        onSettingsChange = {},
                        swipes = DrawerSwipes(emptySet(), 100f, 1000f, { null }) {},
                        onEditLayout = {},
                        onSettings = {},
                        keyboardFade = { fade },
                    )
                }
            }
        }
        // Each dock's pixels as the window draws them.
        val pixels = { edge: DockEdge ->
            compose.waitForIdle()
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            compose.runOnUiThread { view.draw(Canvas(bitmap)) }
            val at = compose.onNodeWithTag(dockTag(edge)).getBoundsInRoot()
            (at.top.value.toInt() until at.bottom.value.toInt()).flatMap { y -> (at.left.value.toInt() until at.right.value.toInt()).map { x -> bitmap.getPixel(x, y) } }
        }
        val bottom = pixels(DockEdge.Bottom)
        val top = pixels(DockEdge.Top)
        assertTrue("the bottom dock shows something", bottom.distinct().size > 1)

        // All the way: the bottom dock is gone, down to the black under it, and takes no tap; the top one is as it was.
        compose.runOnUiThread { fade = 1f }
        assertEquals(listOf(Color.Black.toArgb()), pixels(DockEdge.Bottom).distinct())
        assertEquals(top, pixels(DockEdge.Top))
        compose.onNode(hasText("Maps") and hasAnyAncestor(hasTestTag(dockedBoxTag("bottom")))).performClick()
        assertEquals(emptyList<AppEntry>(), launched)
        compose.onNode(hasText("Maps") and hasAnyAncestor(hasTestTag(dockedBoxTag("top")))).performClick()
        assertEquals(listOf(maps), launched)

        // Halfway: each pixel halfway between the dock's and the black.
        compose.runOnUiThread { fade = 0.5f }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DockedBoxes_keyboardFade.png")
        pixels(DockEdge.Bottom).zip(bottom).forEach { (half, full) ->
            assertEquals(Color(full).red / 2, Color(half).red, 0.01f)
            assertEquals(Color(full).green / 2, Color(half).green, 0.01f)
            assertEquals(Color(full).blue / 2, Color(half).blue, 0.01f)
        }
        assertEquals(top, pixels(DockEdge.Top))

        compose.runOnUiThread { fade = 0f }
        assertEquals(bottom, pixels(DockEdge.Bottom))
        compose.onNode(hasText("Maps") and hasAnyAncestor(hasTestTag(dockedBoxTag("bottom")))).performClick()
        assertEquals(listOf(maps, maps), launched)
    }

    @Test
    fun aTopAndABottomBoxSitAtTheirEdges() {
        setLauncher(docked("top", DockEdge.Top, listOf(HOME_ID)), docked("bottom", DockEdge.Bottom, listOf(HOME_ID)))

        assertEquals(0f, boundsOf("top").top.value, 0.5f)
        assertEquals(rootBottom.value, boundsOf("bottom").bottom.value, 0.5f)
    }

    @Test
    fun twoBottomBoxesStackWithTheFirstNearestTheEdge() {
        setLauncher(docked("first", DockEdge.Bottom, listOf(HOME_ID)), docked("second", DockEdge.Bottom, listOf(HOME_ID), rows = 2))

        val first = boundsOf("first")
        val second = boundsOf("second")
        assertEquals(rootBottom.value, first.bottom.value, 0.5f)
        assertEquals(first.top.value, second.bottom.value, 0.5f)
    }

    @Test
    fun heightsFollowDockRowsAndLook() {
        setLauncher(
            docked("small", DockEdge.Bottom, listOf(HOME_ID), rows = 2, look = AppBoxLook(AppBoxStyle.Card, IconSize.Small, showLabels = false)),
            docked("titled", DockEdge.Top, listOf(HOME_ID), rows = 1, look = AppBoxLook(AppBoxStyle.Card, IconSize.Large, showTitle = true)),
            docked("bareTitled", DockEdge.Top, listOf(HOME_ID), rows = 1, look = AppBoxLook(AppBoxStyle.Bare, IconSize.Large, showTitle = true)),
        )

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DockedBoxes.png")
        // Each the whole units its rows, title line and Card gap take: 2 × 56 + 8 and 92 + 28 are 120 dp, 8 units.
        box("small").assertHeightIsEqualTo((unitsFor(2 * rowHeightDp(IconSize.Small, false) + BOX_GAP_DP) * GRID_UNIT_DP).dp)
        box("titled").assertHeightIsEqualTo((unitsFor(rowHeightDp(IconSize.Large, true) + BOX_TITLE_DP + BOX_GAP_DP) * GRID_UNIT_DP).dp)
        box("bareTitled").assertHeightIsEqualTo((unitsFor(rowHeightDp(IconSize.Large, true) + BOX_TITLE_DP) * GRID_UNIT_DP).dp)
        box("small").assertHeightIsEqualTo(128.dp)
        box("bareTitled").assertHeightIsEqualTo(128.dp)
        // A docked card is the title and its rows, half the gap in from its slot's top and bottom.
        val slot = boundsOf("titled")
        compose.onNode(hasTestTag(AppBoxCardTag) and hasAnyAncestor(hasTestTag(dockedBoxTag("titled")))).getBoundsInRoot().let {
            assertEquals(slot.top.value + BOX_GAP_DP / 2, it.top.value, 0.5f)
            assertEquals(slot.bottom.value - BOX_GAP_DP / 2, it.bottom.value, 0.5f)
        }
        // A card is 8 dp in from each side; the drawer's insets are none here.
        compose.onNode(hasTestTag(AppBoxCardTag) and hasAnyAncestor(hasTestTag(dockedBoxTag("small")))).getBoundsInRoot().let {
            assertEquals(8f, it.left.value, 0.5f)
            assertEquals(compose.onRoot().getBoundsInRoot().right.value - 8f, it.right.value, 0.5f)
        }
    }

    /** A titled Card box of [dockGroup] docked at the bottom of Home, 2 rows of Medium apps. */
    private val titledCard = docked("card", DockEdge.Bottom, listOf(HOME_ID), rows = 2, look = AppBoxLook(AppBoxStyle.Card, showTitle = true))

    @Test
    fun aDockedBoxIsTheWholeUnitsItsLookAndRowsTake() {
        setLauncher(titledCard)

        // Its 28 dp title, 8 dp gap and 2 rows of 84 dp are 204 dp: 13 whole units, 208 dp.
        assertEquals(13, titledCard.minUnits().second)
        box("card").assertHeightIsEqualTo((titledCard.minUnits().second * GRID_UNIT_DP).dp)
        assertEquals(rootBottom.value - 208f, boundsOf("card").top.value, 0.5f)
        assertEquals(208, settings.dockHeightDp(HOME_ID, DockEdge.Bottom))
    }

    @Test
    fun theDrawerBesideADockHasWholeUnitRows() {
        // Home's grid filled by All apps, so its bounds are the grid's, inside the 8 dp inset.
        val (columns, rows) = LauncherSettings(appBoxes = LauncherSettings().appBoxes + titledCard).gridSizeOf(HOME_ID, ScreenDp(320, 860))
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == HOME_ID) it.copy(items = listOf(GridItem(ALL_APPS_ITEM, 0, 0, columns, rows))) else it })
        setLauncher(titledCard)

        // (860 − 208 − 16) / 16: 39 whole rows, the 12 dp left over spread over them, as beside no dock.
        assertEquals(39, rows)
        val grid = compose.onNodeWithTag(AllAppsTag).getBoundsInRoot()
        val dockTop = boundsOf("card").top
        assertEquals(8f, grid.top.value, 0.5f)
        assertEquals(dockTop.value - 8f, grid.bottom.value, 0.5f)
        val height = grid.bottom.value - grid.top.value
        val unit = height / rows
        assertEquals("$rows rows of the stretched unit fill it", height, rows * unit, 0.01f)
        assertTrue("no strip of a unit or more left: $height dp for $rows rows", height - rows * GRID_UNIT_DP in 0f..<GRID_UNIT_DP.toFloat())
        assertEquals("the same leftover as a drawer beside no dock", (860f - 16) % GRID_UNIT_DP, height - rows * GRID_UNIT_DP, 0.5f)
    }

    @Test
    fun draggingADocksEdgeUpOneRowStepsItsRowsAndItGrowsInWholeUnits() {
        setLauncher(titledCard)
        // Edit layout from the drawer menu, on the 8 dp beside the card.
        box("card").performTouchInput { longClick(centerRight.copy(x = width - 4f)) }
        compose.onNodeWithText("Edit layout").performClick()
        box("card").performClick()
        val handle = compose.onNodeWithContentDescription("Height of card")
        // One row of its look up, past the touch slop, which a drag doesn't count.
        handle.performTouchInput {
            down(center)
            val by = -(rowHeightDp(IconSize.Medium, true).dp.toPx() + viewConfiguration.touchSlop)
            repeat(20) { moveBy(Offset(0f, by / 20)) }
            up()
        }

        // 3 rows: 28 + 8 + 252 = 288 dp, 18 units, live while editing.
        box("card").assertHeightIsEqualTo((titledCard.copy(rows = 3).minUnits().second * GRID_UNIT_DP).dp)
        box("card").assertHeightIsEqualTo(288.dp)
        assertEquals(2, settings.appBox("card")!!.rows)
        compose.onNodeWithText("Done").performClick()
        assertEquals(3, settings.appBox("card")!!.rows)
        assertEquals(288, settings.dockHeightDp(HOME_ID, DockEdge.Bottom))
    }

    @Test
    fun changingADockedBoxsLookChangesItsHeightAndTheDrawerSettlesBesideIt() {
        // Camera on Home's last 6 unit rows beside the dock (39 rows), which a taller look leaves no room for.
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == HOME_ID) it.copy(items = listOf(GridItem(Section.App(camera.key), 0, 33, 6, 6))) else it })
        setLauncher(titledCard)
        val camera = hasText("Camera") and !hasAnyAncestor(hasTestTag(dockedBoxTag("card")))
        assertTrue(compose.onNode(camera).getBoundsInRoot().bottom <= boundsOf("card").top)

        // Large icons: 28 + 8 + 2 × 92 = 220 dp, 14 units; Home keeps 38 rows and Camera moves up to the first free place.
        compose.runOnIdle { settings = settings.setBoxLook("card", titledCard.look.copy(iconSize = IconSize.Large)) }
        box("card").assertHeightIsEqualTo(224.dp)
        assertEquals(38, settings.gridSizeOf(HOME_ID, ScreenDp(320, 860)).second)
        assertTrue(compose.onNode(camera).getBoundsInRoot().bottom <= boundsOf("card").top)
        assertTrue("Camera on the first unit rows", compose.onNode(camera).getBoundsInRoot().top.value < 6 * GRID_UNIT_DP + 8f)
    }

    @Test
    fun aOneRowBoxWithMoreAppsThanColumnsPagesSideways() {
        val all = AppGroup("g2", "All", apps.map { it.key })
        settings = settings.copy(groups = settings.groups + all)
        setLauncher(AppBox("b1", "b1", AppBoxKind.FreeGrid(all.id, emptyMap()), dock = DockEdge.Top, rows = 1, dockOn = listOf(HOME_ID)))
        val inBox = { label: String -> compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag(dockedBoxTag("b1")))) }
        // Home's 3 columns: Calendar, Camera, Clock on the first page, the next row on the page to the right.
        inBox("Calendar").assertIsDisplayed()
        inBox("Settings").assertIsNotDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DockedBoxes_sideways.png")

        box("b1").performTouchInput { swipeLeft() }

        inBox("Settings").assertIsDisplayed()
        inBox("Calendar").assertIsNotDisplayed()
        box("b1").assertIsDisplayed()
    }

    @Test
    fun aOneRowDockedListBoxScrollsSideways() {
        val all = AppGroup("g2", "All", apps.map { it.key })
        settings = settings.copy(groups = settings.groups + all)
        setLauncher(AppBox("l1", "l1", AppBoxKind.List(listOf(all.id), false), dock = DockEdge.Top, rows = 1, dockOn = listOf(HOME_ID)))
        val inBox = { label: String -> compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag(dockedBoxTag("l1")))) }
        // Home's 3 columns: Calendar, Camera, Clock in view; the rest follow in the same row.
        inBox("Calendar").assertIsDisplayed()
        inBox("Settings").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DockedBoxes_listSideways.png")

        box("l1").performTouchInput { swipeLeft() }

        inBox("Settings").assertIsDisplayed()
        inBox("Calendar").assertDoesNotExist()
        box("l1").assertIsDisplayed()
    }

    @Test
    fun aTapLaunchesTheApp() {
        setLauncher(docked("b1", DockEdge.Bottom, listOf(HOME_ID)))
        compose.onNode(hasText("Maps") and hasAnyAncestor(hasTestTag(dockedBoxTag("b1")))).performClick()

        assertEquals(listOf(maps), launched)
    }

    @Test
    fun aDockedListBoxOnRecentAloneShowsItsAppsWithoutAHeaderAndALockedPrivateAppUnlocksOnATap() {
        val bank = AppEntry("Bank", "bank", "bank.Main", profile = 12, privateSpace = true)
        val history = AppHistory(lastUsed = mapOf(bank.key to 500L, maps.key to 300L))
        val unlocks = mutableListOf<Boolean>()
        val list = AppBox("d1", "Dock", AppBoxKind.List(listOf(RECENT_ID), false), dock = DockEdge.Bottom, rows = 1, dockOn = listOf(HOME_ID))
        settings = settings.copy(appBoxes = settings.appBoxes + list)
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalAppHistory provides history) {
                    LauncherContent(
                        apps + bank, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it },
                        privateSpace = PrivateSpaceState(exists = true, locked = true),
                        onPrivateSpaceLocked = { unlocks += it },
                    )
                }
            }
        }

        compose.onNode(hasText("Recent") and hasAnyAncestor(hasTestTag(dockedBoxTag("d1")))).assertDoesNotExist()
        compose.onNode(hasContentDescription("Locked") and hasText("Bank")).assertIsDisplayed()
        compose.onNode(hasText("Maps") and hasAnyAncestor(hasTestTag(dockedBoxTag("d1")))).performClick()
        assertEquals(listOf(maps), launched)
        compose.onNode(hasText("Bank") and hasAnyAncestor(hasTestTag(dockedBoxTag("d1")))).performClick()
        assertEquals(listOf(false), unlocks)
        assertEquals(listOf(maps), launched)
    }

    @Test
    fun aDockedListBoxIgnoresItsIdleGroupsOnADrawerWithSearch() {
        val history = AppHistory(lastUsed = mapOf(maps.key to 300L))
        val list = AppBox("l1", "Dock", AppBoxKind.List(listOf(PERSONAL_ID), false, idleGroups = listOf(RECENT_ID, NEW_ID)), dock = DockEdge.Bottom, rows = 2, dockOn = listOf("apps"))
        settings = settings.copy(appBoxes = settings.appBoxes + list)
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalAppHistory provides history) {
                    LauncherContent(apps, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it })
                }
            }
        }
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()

        val inBox = { label: String -> compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag(dockedBoxTag("l1")))) }
        compose.onNode(hasTestTag(TabsTag) and hasAnyAncestor(hasTestTag(dockedBoxTag("l1")))).assertDoesNotExist()
        // Personal A to Z, not the recent Maps alone.
        inBox("Calendar").assertIsDisplayed()
        inBox("Camera").assertIsDisplayed()
    }

    private val unlocks = mutableListOf<Boolean>()

    /** A tabbed box of Personal and Private space docked at the bottom of drawers [on], with the private space locked. */
    private fun setLockedTabs(on: List<String>) {
        val box = AppBox("t1", "Tabs", AppBoxKind.List(listOf(PERSONAL_ID, PRIVATE_ID), true), dock = DockEdge.Bottom, rows = 2, dockOn = on)
        settings = settings.copy(appBoxes = settings.appBoxes + box)
        compose.setContent {
            LauncherTheme {
                LauncherContent(
                    apps, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it },
                    privateSpace = PrivateSpaceState(exists = true, locked = true),
                    onPrivateSpaceLocked = { unlocks += it },
                )
            }
        }
    }

    private fun dockedTab(name: String) =
        compose.onNode(hasText(name) and hasAnyAncestor(hasTestTag(TabsTag)) and hasAnyAncestor(hasTestTag(dockedBoxTag("t1"))))

    @Test
    fun openingADockedBoxsLockedPrivateTabAsksToUnlockOnlyWhenItWasNotSelected() {
        setLockedTabs(listOf(HOME_ID))
        assertEquals(emptyList<Boolean>(), unlocks)
        dockedTab("Private space").performClick()
        assertEquals(listOf(false), unlocks)
        dockedTab("Private space").performClick()
        dockedTab("Personal").performClick()
        assertEquals(listOf(false), unlocks)

        dockedTab("Private space").performClick()
        // Its Unlock stays in the bottom bar, to try again.
        compose.onNode(hasText("Unlock") and hasAnyAncestor(hasTestTag(PrivateSpaceBarTag)) and hasAnyAncestor(hasTestTag(dockedBoxTag("t1"))))
            .performClick()
        assertEquals(listOf(false, false, false), unlocks)
    }

    @Test
    fun aDockedWorkTabBoxShowsPauseInItsBarAndItCallsBack() {
        var paused = 0
        val box = AppBox("w1", "Work", AppBoxKind.List(listOf(PERSONAL_ID, WORK_ID), true), dock = DockEdge.Bottom, rows = 2, dockOn = listOf(HOME_ID))
        settings = settings.copy(appBoxes = settings.appBoxes + box)
        val slack = AppEntry("Slack", "slack", "slack.Main", profile = 10)
        compose.setContent {
            LauncherTheme {
                LauncherContent(
                    apps + slack, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it },
                    workProfile = WorkProfileState(exists = true, paused = false), onPauseWork = { paused++ },
                )
            }
        }
        val inBox = hasAnyAncestor(hasTestTag(dockedBoxTag("w1")))
        compose.onNode(hasText("Pause") and inBox).assertDoesNotExist()
        compose.onNode(hasText("Work") and hasAnyAncestor(hasTestTag(TabsTag)) and inBox).performClick()
        compose.onNode(hasText("Pause") and hasAnyAncestor(hasTestTag(WorkBarTag)) and inBox).performClick()
        assertEquals(1, paused)
    }

    @Test
    fun openingADockedBoxsPausedWorkTabTurnsOnWorkOnlyWhenItWasNotSelected() {
        var turnedOn = 0
        val box = AppBox("w1", "Work", AppBoxKind.List(listOf(PERSONAL_ID, WORK_ID), true), dock = DockEdge.Bottom, rows = 2, dockOn = listOf(HOME_ID))
        settings = settings.copy(appBoxes = settings.appBoxes + box)
        compose.setContent {
            LauncherTheme {
                LauncherContent(
                    apps, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it },
                    workProfile = WorkProfileState(exists = true, paused = true), onTurnOnWork = { turnedOn++ },
                )
            }
        }
        val inBox = hasAnyAncestor(hasTestTag(dockedBoxTag("w1")))
        val workTab = compose.onNode(hasText("Work") and hasAnyAncestor(hasTestTag(TabsTag)) and inBox)
        assertEquals(0, turnedOn)
        workTab.performClick()
        assertEquals(1, turnedOn)
        workTab.performClick()
        compose.onNode(hasText("Personal") and hasAnyAncestor(hasTestTag(TabsTag)) and inBox).performClick()
        assertEquals(1, turnedOn)

        // Its Turn on stays in the bar, to try again.
        workTab.performClick()
        compose.onNode(hasText("Turn on") and hasAnyAncestor(hasTestTag(WorkBarTag)) and inBox).performClick()
        assertEquals(3, turnedOn)
    }

    private fun swipeToAppsAndBack() {
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
    }

    @Test
    fun aDockedPrivateTabOnBothDrawersStaysOnScreenAndDoesNotAskOnAMove() {
        setLockedTabs(listOf(HOME_ID, "apps"))
        dockedTab("Private space").performClick()
        swipeToAppsAndBack()

        assertEquals(listOf(false), unlocks)
    }

    @Test
    fun aDockedPrivateTabAsksWhenAMoveBringsItBackOnScreen() {
        setLockedTabs(listOf(HOME_ID))
        dockedTab("Private space").performClick()
        swipeToAppsAndBack()

        // It comes back with Back, still on its Private space tab.
        assertEquals(listOf(false, false), unlocks)
    }

    @Test
    fun aDockedPrivateBoxShowsThePlayStoreTileFirstAndATapOpensIt() {
        val bank = AppEntry("Bank", "bank", "bank.Main", profile = 12, privateSpace = true)
        var opened = 0
        val list = AppBox("d1", "Dock", AppBoxKind.List(listOf(PRIVATE_ID), false), dock = DockEdge.Bottom, rows = 1, dockOn = listOf(HOME_ID))
        settings = settings.copy(appBoxes = settings.appBoxes + list)
        compose.setContent {
            LauncherTheme {
                LauncherContent(
                    apps + bank, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it },
                    privateSpace = PrivateSpaceState(exists = true, locked = false),
                    privateStore = PrivateStore("Play Store", "store") { opened++ },
                )
            }
        }

        val tile = compose.onNode(hasTestTag(PrivateStoreTag) and hasAnyAncestor(hasTestTag(dockedBoxTag("d1"))))
        tile.assertIsDisplayed()
        compose.onNode(hasText("Bank") and hasAnyAncestor(hasTestTag(dockedBoxTag("d1")))).assertIsDisplayed()
        tile.performClick()
        assertEquals(1, opened)
    }

    @Test
    fun aDockedBoxsPersonalAppHasInstallInPrivateSpaceInItsMenu() {
        val installed = mutableListOf<AppEntry>()
        settings = settings.copy(groups = settings.groups + dockGroup, appBoxes = settings.appBoxes + docked("b1", DockEdge.Bottom, listOf(HOME_ID)))
        compose.setContent {
            LauncherTheme {
                LauncherContent(
                    apps, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it },
                    privateSpace = PrivateSpaceState(exists = true, locked = false),
                    privateInstallApp = { installed += apps.first { a -> a.packageName == it } },
                )
            }
        }
        compose.onNodeWithText("Camera").performTouchInput { longClick() }
        compose.onNodeWithText("Install in private space").assertIsDisplayed().performClick()

        assertEquals(listOf(camera), installed)
    }

    @Test
    fun aLongPressOpensAllAppsMenu() {
        setLauncher(docked("b1", DockEdge.Bottom, listOf(HOME_ID)))
        compose.onNodeWithText("Camera").performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onNodeWithTag(DrawerMenuTag).assertDoesNotExist()
    }

    @Test
    fun aLongPressOnEmptyDockSpaceOpensTheDrawerMenu() {
        setLauncher(docked("b1", DockEdge.Bottom, listOf(HOME_ID), look = AppBoxLook(AppBoxStyle.Card)))
        // Beside the card, in the 8 dp the dock leaves it at each side.
        box("b1").performTouchInput { longClick(centerRight.copy(x = width - 4f)) }

        compose.onNodeWithTag(DrawerMenuTag).assertIsDisplayed()
        compose.onNodeWithText("Edit layout").assertIsDisplayed()
        compose.onNodeWithTag(AppBoxMenuTag).assertDoesNotExist()
    }

    @Test
    fun aLongPressOnABoxsEmptySpaceOpensTheBoxMenu() {
        setLauncher(docked("b1", DockEdge.Bottom, listOf(HOME_ID)))
        // Right of Camera and Maps, the third column is empty.
        box("b1").performTouchInput { longClick(centerRight.copy(x = width - 4f)) }

        compose.onNodeWithTag(AppBoxMenuTag).assertIsDisplayed()
        compose.onNodeWithText("App box settings").assertIsDisplayed()
        compose.onNodeWithTag(DrawerMenuTag).assertDoesNotExist()
    }

    @Test
    fun aTwoFingerSwipeOnADockRunsTheShownDrawersGesture() {
        // Home: one finger up leads to Apps, two to Tools.
        settings = LauncherSettings(
            drawers = listOf(
                DEFAULT_HOME.copy(gestures = DEFAULT_HOME.gestures + (Gesture.TwoFingerUp to "tools")),
                DEFAULT_DRAWER,
                DrawerConfig("tools", "Tools", mapOf(Gesture.TwoFingerDown to HOME_ID), DrawerBackground.Theme, stacked(ALL_APPS_ITEM)),
            ),
        )
        setLauncher(docked("b1", DockEdge.Bottom, listOf(HOME_ID)))
        box("b1").performTouchInput {
            val from = Pair(center - Offset(80f, 0f), center + Offset(80f, 0f))
            down(0, from.first)
            down(1, from.second)
            for (step in 1..10) {
                updatePointerTo(0, from.first - Offset(0f, 30f * step))
                updatePointerTo(1, from.second - Offset(0f, 30f * step))
                move()
            }
            up(0)
            up(1)
        }

        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()
        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
        box("b1").assertDoesNotExist()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun aBoxMovingBetweenDrawersFadesAndKeepsItsPlaceUnlessBothShowIt() {
        assertEquals(1f, dockFade(onFrom = true, onTo = true, fraction = 0.3f), 0f)
        assertEquals(0.7f, dockFade(onFrom = true, onTo = false, fraction = 0.3f), 0.0001f)
        assertEquals(0.3f, dockFade(onFrom = false, onTo = true, fraction = 0.3f), 0.0001f)

        val first = docked("first", DockEdge.Bottom, listOf(HOME_ID))
        val second = docked("second", DockEdge.Bottom, listOf(HOME_ID, "apps"))
        val s = LauncherSettings().copy(appBoxes = LauncherSettings().appBoxes + first + second)
        assertEquals(first.dockHeightDp, s.dockOffsetDp(HOME_ID, second))
        assertEquals(0, s.dockOffsetDp("apps", second))
        assertNull(s.dockOffsetDp("apps", first))
        assertEquals(first.dockHeightDp + second.dockHeightDp, s.dockHeightDp(HOME_ID, DockEdge.Bottom))
        assertEquals(0, s.dockHeightDp(HOME_ID, DockEdge.Top))
    }
}
