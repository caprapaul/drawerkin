package com.paul.launcher

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetHost
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h860dp")
class HomeScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun clearIcons() {
        appIconLoader = ::loadAppIcon
        appIconPrefetcher = ::appIconRenderer
        AppIconVersions.clear()
        AppIconCache.clear()
    }

    private val apps = listOf("Calendar", "Camera", "Clock", "Maps", "Messages", "Settings")
        .map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
    private val camera = apps[1]
    private val clock = apps[2]
    private val maps = apps[3]

    /** The test screen: Robolectric's 320 dp width and a phone's height: 19 by 52 units. */
    private val screen = ScreenDp(320, 860)

    /** [parts] as a drawer of [grid] on [screen] shows them packed from a list ([packedUnits]). */
    private fun packed(grid: DrawerGrid, vararg parts: Any): List<GridItem> = packedUnits(screen, grid, *parts)

    /**
     * Asserts this node is [rows] app rows of [grid] tall on [screen], each [appUnits] high: the area inside the 8 dp
     * inset split into equal units, to a pixel's rounding.
     */
    private fun SemanticsNodeInteraction.assertRowsTall(rows: Int, grid: DrawerGrid): SemanticsNodeInteraction = apply {
        val unit = (screen.height - 16f) / autoGridSize(screen).second
        val bounds = getBoundsInRoot()
        // Units differ by the pixel left over from an even split.
        assertEquals(rows * appUnits(grid).second * unit, (bounds.bottom - bounds.top).value, 1f)
    }

    /** One unit row of the test screen's grid, in dp: 844 dp over 52. */
    private val unitRow = 844f / 52

    /** [this], written in cells of the 3 × 10 grid the drag tests count in, in units: each cell a Medium app's 6 × 6. */
    private fun GridItem.units() = copy(column = column * APP, row = row * APP, width = width * APP, height = height * APP)

    /** [this] back in cells when it lies on whole cells, else as it is, so an assertion shows the odd units. */
    private fun GridItem.cells() =
        if (listOf(column, row, width, height).all { it % APP == 0 }) copy(column = column / APP, row = row / APP, width = width / APP, height = height / APP) else this

    private var homePresses by mutableIntStateOf(0)
    private var editRequest by mutableStateOf<EditRequest?>(null)
    private val launched = mutableListOf<AppEntry>()
    private var settings by mutableStateOf(LauncherSettings())

    /** How many times [setLauncher]'s launcher saved its settings. */
    private var saves = 0

    private val shades = mutableListOf<Boolean>()

    /** How many times [setLauncher]'s launcher asked for the Settings app. */
    private var settingsOpened = 0
    private val settingsPages = mutableListOf<String?>()

    /** How many times [setLauncher]'s launcher asked to return to the Settings app. */
    private var settingsReturns = 0

    /** What [setLauncher]'s launcher asked of the private space: true to lock it, false to unlock it. */
    private val lockCalls = mutableListOf<Boolean>()

    /** How many times [setLauncher]'s launcher asked to turn on the work apps. */
    private var workTurnOns = 0

    /** The apps' history [setLauncher]'s launcher sees. */
    private var history by mutableStateOf(AppHistory.EMPTY)

    private fun setLauncher(
        pinned: List<AppEntry> = emptyList(),
        entries: List<AppEntry> = apps,
        workProfile: WorkProfileState = WorkProfileState(false, false),
        privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
    ) {
        settings = pinned.fold(settings) { s, app -> s.pinApp(HOME_ID, app.key, screen)!! }
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalAppHistory provides history) {
                    LauncherContent(
                        entries,
                        onLaunch = { launched += it },
                        homePresses = homePresses,
                        editRequest = editRequest,
                        settings = settings,
                        onSettingsChange = {
                            settings = it
                            saves++
                        },
                        onOpenSettings = { settingsOpened++; settingsPages += it },
                        onReturnToSettings = { settingsReturns++ },
                        workProfile = workProfile,
                        privateSpace = privateSpace,
                        onTurnOnWork = { workTurnOns++ },
                        onPrivateSpaceLocked = { lockCalls += it },
                        onShade = { shades += it },
                    )
                }
            }
        }
    }

    private fun setPrivateInstall(privateInstallApp: ((String) -> Unit)?, privateUserId: Int? = null) {
        compose.setContent {
            LauncherTheme {
                LauncherContent(
                    apps, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it },
                    privateSpace = PrivateSpaceState(exists = true, locked = false),
                    privateInstallApp = privateInstallApp, privateUserId = privateUserId,
                )
            }
        }
        openDrawer()
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Install in private space").performClick()
        compose.waitForIdle()
    }

    @Test
    fun installInPrivateSpaceCallsTheStoreRouteWithThePackageAndShowsNoSheet() {
        val opened = mutableListOf<String>()
        setPrivateInstall({ opened += it })

        assertEquals(listOf("maps"), opened)
        compose.onNodeWithTag(PrivateStoreGuideTag).assertDoesNotExist()
    }

    @Test
    fun installInPrivateSpaceWithoutAStoreOpensTheCopyGuideWhichCloseDismisses() {
        setPrivateInstall(null, privateUserId = 11)

        compose.onNodeWithTag(PrivateStoreGuideTag).assertIsDisplayed()
        compose.onNodeWithText("Copy Maps into your private space").assertIsDisplayed()
        compose.onNodeWithTag(PrivateCopyCommandTag).assertTextEquals("adb shell pm install-existing --user 11 maps")
        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(PrivateStoreGuideTag).assertDoesNotExist()
    }

    private fun search() = compose.onNodeWithTag(SearchFieldTag)

    private fun openDrawer() {
        compose.onRoot().performTouchInput { swipeUp() }
        search().assertIsDisplayed()
    }

    private fun assertDrawerClosed() {
        search().assertDoesNotExist()
    }

    @Test
    fun homeShowsOnlyPinnedInPinOrder() {
        setLauncher(pinned = listOf(maps, camera, clock))

        compose.onNodeWithText("Calendar").assertDoesNotExist()
        compose.onNodeWithText("Settings").assertDoesNotExist()
        val bounds = listOf("Maps", "Camera", "Clock").map {
            compose.onAllNodesWithText(it).assertCountEquals(1)
            compose.onNodeWithText(it).assertIsDisplayed().getBoundsInRoot()
        }
        // Reading order: top-to-bottom, then left-to-right.
        for ((first, second) in bounds.zipWithNext()) {
            assertTrue(
                "$first should precede $second",
                first.top < second.top || (first.top == second.top && first.left < second.left),
            )
        }
    }

    @Test
    fun notLoadedHomeShowsAppsOnceLoaded() {
        var loaded by mutableStateOf(false)
        settings = settings.pinApp(HOME_ID, camera.key)!!
        compose.setContent {
            LauncherTheme {
                LauncherContent(
                    if (loaded) apps else emptyList(),
                    onLaunch = {},
                    homePresses = 0,
                    settings = settings,
                    loaded = loaded,
                )
            }
        }
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
        compose.runOnIdle { loaded = true }
        compose.onNodeWithText("Camera").assertIsDisplayed()
    }

    private fun labelShadowed(provided: Boolean): Boolean {
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalLabelShadow provides provided) {
                    AppGrid(apps, columns = 4, onLaunch = {}, menuActions = { emptyList() })
                }
            }
        }
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Camera").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single().layoutInput.style.shadow != null
    }

    @Test
    fun gridCellsBuildNoMenuActionsUntilLongPressed() {
        var calls = 0
        compose.setContent {
            LauncherTheme {
                AppGrid(apps, columns = 4, onLaunch = {}, menuActions = { calls++; listOf(AppMenuAction("Add to…") {}) })
            }
        }
        compose.waitForIdle()
        assertEquals(0, calls)
        compose.onNodeWithText("Add to…").assertDoesNotExist()
        compose.onAllNodes(hasTestTag(MenuDividerTag)).assertCountEquals(0)

        compose.onNodeWithText("Camera").performTouchInput { longClick() }
        compose.onNodeWithText("Add to…").assertIsDisplayed()
        assertEquals(1, calls)
    }

    @Test
    fun pagedGridCellsBuildNoMenuActionsUntilLongPressed() {
        var calls = 0
        val many = (0 until 60).map { AppEntry("App$it", "p$it", "p$it.Main") }
        compose.setContent {
            LauncherTheme {
                AppGrid(many, columns = 4, onLaunch = {}, menuActions = { calls++; listOf(AppMenuAction("Add to…") {}) })
            }
        }
        // Three rows of four a page: two pages on, App24 starts the page; and back.
        repeat(2) { compose.onRoot().performTouchInput { swipeUp() } }
        compose.onNodeWithText("App24").assertIsDisplayed()
        repeat(2) { compose.onRoot().performTouchInput { swipeDown() } }
        compose.waitForIdle()
        assertEquals(0, calls)

        compose.onNodeWithText("App0").performTouchInput { longClick() }
        compose.onNodeWithText("Add to…").assertIsDisplayed()
        assertEquals(1, calls)
    }

    @Test
    fun labelsGetAShadowOnlyOnWallpaperBackgrounds() {
        assertTrue(labelShadowed(true))
    }

    @Test
    fun labelsHaveNoShadowWithoutTheProvider() {
        assertFalse(labelShadowed(false))
    }

    @Test
    fun notLoadedAllAppsShowsNoNoMatch() {
        compose.setContent {
            LauncherTheme { LauncherContent(emptyList(), onLaunch = {}, homePresses = 0, settings = settings, loaded = false) }
        }
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        compose.onNodeWithText("No apps match").assertDoesNotExist()
    }

    @Test
    fun pinnedWorkAppDrawnOnlyWhileWorkIsOn() {
        val work = AppEntry("Slack", "slack", "slack.Main", profile = 10)
        settings = settings.pinApp(HOME_ID, work.key)!!.pinApp(HOME_ID, camera.key)!!
        var workProfile by mutableStateOf(WorkProfileState(exists = true, paused = false))
        compose.setContent {
            LauncherTheme {
                LauncherContent(
                    apps + work,
                    onLaunch = { launched += it },
                    homePresses = 0,
                    settings = settings,
                    onSettingsChange = { settings = it },
                    workProfile = workProfile,
                )
            }
        }
        compose.onNodeWithText("Slack").assertIsDisplayed().performClick()
        assertEquals(listOf(work), launched)

        compose.runOnIdle { workProfile = WorkProfileState(exists = true, paused = true) }
        compose.onNodeWithText("Slack").assertDoesNotExist()
        compose.onNodeWithText("Camera").assertIsDisplayed()
        assertTrue(work.key in settings.drawers.first { it.id == HOME_ID }.items.map { (it.section as? Section.App)?.key })

        compose.runOnIdle { workProfile = WorkProfileState(exists = true, paused = false) }
        compose.onNodeWithText("Slack").assertIsDisplayed()
    }

    @Test
    fun onlyPausedWorkAppsPinnedShowsNothing() {
        val work = AppEntry("Slack", "slack", "slack.Main", profile = 10)
        settings = settings.pinApp(HOME_ID, work.key)!!
        compose.setContent {
            LauncherTheme {
                LauncherContent(apps + work, onLaunch = {}, homePresses = 0, settings = settings, workProfile = WorkProfileState(exists = true, paused = true))
            }
        }
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
        compose.onNodeWithText("Slack").assertDoesNotExist()
    }

    @Test
    fun homeEmptyShowsNothing() {
        setLauncher()

        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
        compose.onNodeWithText("Maps").assertDoesNotExist()
    }

    @Test
    fun tapPinnedLaunches() {
        setLauncher(pinned = listOf(camera, maps))
        compose.onNodeWithText("Maps").performClick()

        assertEquals(listOf(maps), launched)
    }

    @Test
    fun groupsHintOnHomeOpensTheGroupsPage() {
        setLauncher(pinned = listOf(camera, maps))
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Groups…").performClick()
        compose.onNodeWithText("Make groups in Settings › Groups").performClick()
        compose.waitForIdle()

        assertEquals(listOf<String?>(GROUPS_PAGE), settingsPages)
        compose.onNodeWithText("Groups for Maps").assertDoesNotExist()
    }

    @Test
    fun groupsHintInTheAppsDrawerOpensTheGroupsPage() {
        setLauncher()
        openDrawer()
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Groups…").performClick()
        compose.onNodeWithText("Make groups in Settings › Groups").performClick()
        compose.waitForIdle()

        assertEquals(listOf<String?>(GROUPS_PAGE), settingsPages)
    }

    @Test
    fun longPressRemovesFromHome() {
        setLauncher(pinned = listOf(camera, maps))
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Remove from Home").performClick()

        assertEquals(listOf(camera.key), pinnedKeys)
        compose.onNodeWithText("Maps").assertDoesNotExist()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun addToHomeFromDrawerPinsOnHomeDrawer() {
        setLauncher(pinned = listOf(camera))
        openDrawer()
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Add to…").performClick()
        compose.onNodeWithText("Home").performClick()

        assertEquals(listOf(camera.key, maps.key), pinnedKeys)
        compose.onNodeWithText("Done").performClick()
        back()
        compose.onNodeWithText("Maps").assertIsDisplayed()
    }

    @Test
    fun swipeUpOpensDrawer() {
        setLauncher()
        assertDrawerClosed()

        openDrawer()
        compose.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun swipeUpOverPinnedCellOpensDrawer() {
        setLauncher(pinned = listOf(maps))
        compose.onNodeWithText("Maps").performTouchInput { swipeUp(startY = centerY, endY = centerY - 400f) }

        search().assertIsDisplayed()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun backClosesDrawerAndClearsSearch() {
        setLauncher()
        openDrawer()
        search().performTextInput("cam")
        compose.onNode(hasText("Maps")).assertDoesNotExist()
        search().assertIsFocused()

        // Hold the slide-out so the field is still there to show that focus was cleared at once.
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeByFrame()
        search().assertIsNotFocused()
        compose.mainClock.autoAdvance = true
        assertDrawerClosed()

        openDrawer()
        search()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
            .assertIsNotFocused()
        compose.onNodeWithText("Maps").assertIsDisplayed()
    }

    @Test
    fun swipeDownAtTopClosesDrawer() {
        setLauncher()
        openDrawer()
        compose.onNodeWithText("Maps").performTouchInput { swipeDown(startY = centerY, endY = centerY + 400f) }

        assertDrawerClosed()
    }

    @Test
    fun swipeDownOnSearchFieldClosesDrawer() {
        setLauncher()
        openDrawer()
        search().performTouchInput { swipeDown(startY = centerY, endY = centerY + 400f) }

        assertDrawerClosed()
    }

    @Test
    fun homePressClosesDrawer() {
        setLauncher()
        openDrawer()
        homePresses++

        assertDrawerClosed()
    }

    @Test
    fun launchFromDrawerClosesIt() {
        setLauncher()
        openDrawer()
        compose.onNodeWithText("Maps").performClick()

        assertEquals(listOf(maps), launched)
        assertDrawerClosed()
    }

    private fun drawer() = compose.onNodeWithTag(DrawerTag)

    // Asking to unlock the private space on moving to a private app box.

    private val privateLocked = PrivateSpaceState(exists = true, locked = true)

    /** The built-in box (on the Apps drawer) showing only Private space. */
    private fun privateAllApps(s: LauncherSettings = settings) = s.setBoxGroups(ALL_APPS_BOX_ID, listOf(PRIVATE_ID))

    /** [s] with a box "p" showing only Private space placed on Home. */
    private fun privateBoxOnHome(s: LauncherSettings = settings): LauncherSettings {
        val box = AppBox("p", "Private", AppBoxKind.List(listOf(PRIVATE_ID), false))
        return s.copy(
            appBoxes = s.appBoxes + box,
            drawers = s.drawers.map { if (it.id == HOME_ID) it.copy(items = listOf(GridItem(Section.AppBox(box.id), 0, 0, 19, 24))) else it },
        )
    }

    @Test
    fun aSwipeToADrawerWithAPrivateOnlyBoxAsksToUnlockOnce() {
        settings = privateAllApps()
        setLauncher(privateSpace = privateLocked)
        assertEquals(emptyList<Boolean>(), lockCalls)
        openDrawer()

        assertEquals(listOf(false), lockCalls)
        // Its Unlock stays in the box's bottom bar, to try again.
        compose.onNodeWithTag(PrivateSpaceBarTag).assertIsDisplayed()
        compose.onNodeWithText("Unlock").performClick()
        assertEquals(listOf(false, false), lockCalls)
    }

    @Test
    fun recomposingOnTheSameDrawerDoesNotAskAgain() {
        settings = privateAllApps()
        setLauncher(privateSpace = privateLocked)
        openDrawer()
        settings = settings.copy(themedIcons = true)
        compose.waitForIdle()

        assertEquals(listOf(false), lockCalls)
    }

    @Test
    fun backToAHomeWithAPrivateOnlyBoxAsksOnce() {
        settings = privateBoxOnHome(privateAllApps())
        setLauncher(privateSpace = privateLocked)
        // On start Home shows one, and doesn't ask.
        assertEquals(emptyList<Boolean>(), lockCalls)
        openDrawer()
        back()
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()

        assertEquals(listOf(false, false), lockCalls)
    }

    @Test
    fun aHomePressToAHomeWithAPrivateOnlyBoxDoesNotAsk() {
        settings = privateBoxOnHome()
        setLauncher(privateSpace = privateLocked)
        openDrawer()
        homePresses++
        assertDrawerClosed()

        assertEquals(emptyList<Boolean>(), lockCalls)
    }

    @Test
    fun launchingFromADrawerToAHomeWithAPrivateOnlyBoxDoesNotAsk() {
        settings = privateBoxOnHome()
        setLauncher(privateSpace = privateLocked)
        openDrawer()
        compose.onNodeWithText("Maps").performClick()
        assertDrawerClosed()

        assertEquals(listOf(maps), launched)
        assertEquals(emptyList<Boolean>(), lockCalls)
    }

    @Test
    fun aTwoFingerSwipeToADrawerWithAPrivateOnlyBoxAsksOnce() {
        settings = privateAllApps(withDrawerOn(Gesture.TwoFingerUp))
        setLauncher(privateSpace = privateLocked)
        twoFingers(sideBySide(), sideBySide().movedBy(towards(Gesture.TwoFingerUp)))
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()

        assertEquals(listOf(false), lockCalls)
    }

    @Test
    fun anUnlockedSpaceDoesNotAsk() {
        settings = privateBoxOnHome(privateAllApps())
        setLauncher(privateSpace = PrivateSpaceState(exists = true, locked = false))
        openDrawer()
        back()

        assertEquals(emptyList<Boolean>(), lockCalls)
    }

    @Test
    fun aDrawerWithOnlyAMixedBoxDoesNotAsk() {
        // The built-in box shows Personal, Work and Private space.
        setLauncher(privateSpace = privateLocked)
        openDrawer()

        assertEquals(emptyList<Boolean>(), lockCalls)
    }

    // Asking to turn on the work apps on moving to a work app box.

    private val workPaused = WorkProfileState(exists = true, paused = true)

    /** The built-in box (on the Apps drawer) showing only Work. */
    private fun workAllApps(s: LauncherSettings = settings) = s.setBoxGroups(ALL_APPS_BOX_ID, listOf(WORK_ID))

    /** [s] with list boxes showing only [groups], one each, placed on Home one under the other. */
    private fun boxesOnHome(s: LauncherSettings = settings, vararg groups: String): LauncherSettings {
        val boxes = groups.map { AppBox("box-$it", it, AppBoxKind.List(listOf(it), false)) }
        val height = 24 / boxes.size
        return s.copy(
            appBoxes = s.appBoxes + boxes,
            drawers = s.drawers.map { d ->
                if (d.id == HOME_ID) d.copy(items = boxes.mapIndexed { i, box -> GridItem(Section.AppBox(box.id), 0, i * height, 19, height) }) else d
            },
        )
    }

    @Test
    fun aSwipeToADrawerWithAWorkOnlyBoxTurnsOnWorkOnce() {
        settings = workAllApps()
        setLauncher(workProfile = workPaused)
        assertEquals(0, workTurnOns)
        openDrawer()

        assertEquals(1, workTurnOns)
        // Its Turn on stays in the box's bottom bar, to try again.
        compose.onNodeWithTag(WorkBarTag).assertIsDisplayed()
        compose.onNodeWithText("Turn on").performClick()
        assertEquals(2, workTurnOns)
    }

    @Test
    fun recomposingOnTheSameDrawerDoesNotTurnOnWorkAgain() {
        settings = workAllApps()
        setLauncher(workProfile = workPaused)
        openDrawer()
        settings = settings.copy(themedIcons = true)
        compose.waitForIdle()

        assertEquals(1, workTurnOns)
    }

    @Test
    fun backToAHomeWithAWorkOnlyBoxTurnsOnWorkOnce() {
        settings = boxesOnHome(settings, WORK_ID)
        setLauncher(workProfile = workPaused)
        // On start Home shows one, and doesn't ask; the Apps drawer's box is mixed.
        openDrawer()
        assertEquals(0, workTurnOns)
        back()
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()

        assertEquals(1, workTurnOns)
    }

    @Test
    fun aHomePressToAHomeWithAWorkOnlyBoxDoesNotTurnOnWork() {
        settings = boxesOnHome(settings, WORK_ID)
        setLauncher(workProfile = workPaused)
        openDrawer()
        homePresses++
        assertDrawerClosed()

        assertEquals(0, workTurnOns)
    }

    @Test
    fun launchingFromADrawerToAHomeWithAWorkOnlyBoxDoesNotTurnOnWork() {
        settings = boxesOnHome(settings, WORK_ID)
        setLauncher(workProfile = workPaused)
        openDrawer()
        compose.onNodeWithText("Maps").performClick()
        assertDrawerClosed()

        assertEquals(listOf(maps), launched)
        assertEquals(0, workTurnOns)
    }

    @Test
    fun aRunningWorkProfileDoesNotTurnOnWork() {
        settings = boxesOnHome(workAllApps(), WORK_ID)
        setLauncher(workProfile = WorkProfileState(exists = true, paused = false))
        openDrawer()
        back()

        assertEquals(0, workTurnOns)
    }

    @Test
    fun aDrawerWithOnlyAMixedBoxDoesNotTurnOnWork() {
        // The built-in box shows Personal, Work and Private space.
        setLauncher(workProfile = workPaused)
        openDrawer()

        assertEquals(0, workTurnOns)
    }

    @Test
    fun aSwipeToANewPrivateAndANewWorkAppBoxAsksOnlyThePrivateSpace() {
        settings = boxesOnHome(settings, PRIVATE_ID, WORK_ID)
        setLauncher(workProfile = workPaused, privateSpace = privateLocked)
        openDrawer()
        swipe(Gesture.SwipeDown)
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()

        assertEquals(listOf(false), lockCalls)
        assertEquals(0, workTurnOns)
        // The work box keeps its Turn on bar.
        compose.onNodeWithTag(WorkBarTag).assertIsDisplayed()
    }

    /** Steps [n] frames with the clock held, letting the main looper run its posted work after each. */
    private fun frames(n: Int) = repeat(n) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private val pinnedKeys get() = settings.pinnedKeys(HOME_ID)

    /** The default drawers plus one with only the grid, opened from Home by [gesture]. */
    private fun withDrawerOn(gesture: Gesture, id: String = "tools") = LauncherSettings(
        drawers = listOf(
            DEFAULT_HOME.copy(gestures = DEFAULT_HOME.gestures + (gesture to id)),
            DEFAULT_DRAWER,
            DrawerConfig(id, "Tools", mapOf(gesture.opposite to HOME_ID), DrawerBackground.Theme, packed(DrawerGrid(), ALL_APPS_ITEM)),
        ),
    )

    /** Home and only the Apps drawer, opened from Home by [gesture]. */
    private fun appsOn(gesture: Gesture, sections: List<Any> = DEFAULT_DRAWER.sectionOrder()) = LauncherSettings(
        drawers = listOf(
            DEFAULT_HOME.copy(gestures = mapOf(gesture to "apps")),
            DEFAULT_DRAWER.copy(gestures = mapOf(gesture.opposite to HOME_ID), items = packed(DEFAULT_DRAWER.grid, sections)),
        ),
    )

    /** The one-finger swipes: all this screen detects so far. */
    private val swipes = Gesture.entries.filter { it.slide == it }

    private fun swipe(gesture: Gesture) = compose.onRoot().performTouchInput {
        when (gesture.slide) {
            Gesture.SwipeUp -> swipeUp()
            Gesture.SwipeDown -> swipeDown()
            Gesture.SwipeLeft -> swipeLeft()
            else -> swipeRight()
        }
    }

    /**
     * Swipes [gesture] through the middle of the screen across half of it, quickly: past a third, so it moves, while
     * the drawer still has the rest of the way to slide after the finger lifts.
     */
    private fun shortSwipe(gesture: Gesture) = compose.onRoot().performTouchInput {
        val by = when (gesture.slide) {
            Gesture.SwipeUp -> Offset(0f, -height / 2f)
            Gesture.SwipeDown -> Offset(0f, height / 2f)
            Gesture.SwipeLeft -> Offset(-width / 2f, 0f)
            else -> Offset(width / 2f, 0f)
        }
        swipe(center - by / 2f, center + by / 2f, durationMillis = 200)
    }

    private fun assertGridOnlyDrawerOpen() {
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()
        search().assertDoesNotExist()
    }

    @Test
    fun defaultSettingsSwipeUpOpensApps() {
        setLauncher()
        drawer().assertDoesNotExist()
        swipe(Gesture.SwipeUp)

        search().assertIsDisplayed().assertIsNotFocused()
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun swipeDownOpensSwipeDownDrawer() {
        settings = withDrawerOn(Gesture.SwipeDown)
        setLauncher()
        swipe(Gesture.SwipeDown)

        assertGridOnlyDrawerOpen()
    }

    @Test
    fun swipeLeftOpensItsDrawer() {
        settings = withDrawerOn(Gesture.SwipeLeft)
        setLauncher()
        swipe(Gesture.SwipeLeft)

        assertGridOnlyDrawerOpen()
    }

    @Test
    fun swipeRightOpensItsDrawer() {
        settings = withDrawerOn(Gesture.SwipeRight)
        setLauncher()
        swipe(Gesture.SwipeRight)

        assertGridOnlyDrawerOpen()
    }

    @Test
    fun swipeTwiceLeftOpensItsDrawerOnTheSecondSwipe() {
        settings = withDrawerOn(Gesture.SwipeTwiceLeft)
        setLauncher()
        swipe(Gesture.SwipeLeft)
        drawer().assertDoesNotExist()
        swipe(Gesture.SwipeLeft)

        assertGridOnlyDrawerOpen()
    }

    @Test
    fun swipesLeftTooFarApartDoNotMakeASwipeTwice() {
        settings = withDrawerOn(Gesture.SwipeTwiceLeft)
        setLauncher()
        swipe(Gesture.SwipeLeft)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SwipeTwiceWindow + 200))
        swipe(Gesture.SwipeLeft)

        drawer().assertDoesNotExist()
    }

    @Test
    fun gestureWithoutDrawerDoesNothing() {
        setLauncher(pinned = listOf(maps))
        for (gesture in listOf(Gesture.SwipeDown, Gesture.SwipeLeft, Gesture.SwipeRight)) {
            swipe(gesture)
            drawer().assertDoesNotExist()
        }
        assertEquals(emptyList<AppEntry>(), launched)
        compose.onNodeWithText("Maps").assertIsDisplayed()
    }

    /** The default settings with [action] on [gesture] on Home. */
    private fun homeAction(gesture: Gesture, action: GestureAction) = LauncherSettings().setGestureAction(HOME_ID, gesture, action)

    @Test
    fun swipeWithNotificationsOpensTheShadeAndStaysHome() {
        settings = homeAction(Gesture.SwipeDown, GestureAction.Notifications)
        setLauncher(pinned = listOf(maps))
        swipe(Gesture.SwipeDown)

        assertEquals(listOf(false), shades)
        drawer().assertDoesNotExist()
        compose.onNodeWithText("Maps").assertIsDisplayed()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun swipeWithQuickSettingsOpensTheShadeExpanded() {
        settings = homeAction(Gesture.SwipeLeft, GestureAction.QuickSettings)
        setLauncher()
        swipe(Gesture.SwipeLeft)

        assertEquals(listOf(true), shades)
        drawer().assertDoesNotExist()
    }

    @Test
    fun swipeWithOpenAppLaunchesIt() {
        settings = homeAction(Gesture.SwipeRight, GestureAction.OpenApp(camera.key))
        setLauncher()
        swipe(Gesture.SwipeRight)

        assertEquals(listOf(camera), launched)
        assertEquals(emptyList<Boolean>(), shades)
        drawer().assertDoesNotExist()
    }

    @Test
    fun openAppFromADrawerLaunchesItAndGoesHome() {
        settings = LauncherSettings().setGestureAction("apps", Gesture.SwipeLeft, GestureAction.OpenApp(clock.key))
        setLauncher()
        openDrawer()
        swipe(Gesture.SwipeLeft)

        assertEquals(listOf(clock), launched)
        assertDrawerClosed()
    }

    @Test
    fun openAppWithoutItsAppSaysSoAndLaunchesNothing() {
        settings = homeAction(Gesture.SwipeDown, GestureAction.OpenApp("gone/gone.Main"))
        setLauncher()
        swipe(Gesture.SwipeDown)

        assertEquals(emptyList<AppEntry>(), launched)
        assertEquals("App not installed", ShadowToast.getTextOfLatestToast())
        drawer().assertDoesNotExist()
    }

    @Test
    fun aSwipeToADrawerStillMovesThereBesideActions() {
        val actions = mapOf(Gesture.SwipeDown to GestureAction.Notifications, Gesture.SwipeLeft to GestureAction.QuickSettings)
        // Built directly: the setters and parsing never keep both on one swipe, and if they did the drawer wins.
        settings = withDrawerOn(Gesture.SwipeLeft).let { s -> s.copy(drawers = s.drawers.map { if (it.id == HOME_ID) it.copy(actions = actions) else it }) }
        setLauncher()
        swipe(Gesture.SwipeLeft)

        assertGridOnlyDrawerOpen()
        assertEquals(emptyList<Boolean>(), shades)
    }

    @Test
    fun noDrawersSwipeUpDoesNothing() {
        settings = LauncherSettings().removeDrawer("apps")
        setLauncher()
        swipe(Gesture.SwipeUp)

        drawer().assertDoesNotExist()
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
    }

    @Test
    fun reverseSwipeClosesHorizontalDrawer() {
        settings = withDrawerOn(Gesture.SwipeLeft)
        setLauncher()
        swipe(Gesture.SwipeLeft)
        // The opening direction again does not close it.
        swipe(Gesture.SwipeLeft)
        assertGridOnlyDrawerOpen()

        swipe(Gesture.SwipeRight)
        drawer().assertDoesNotExist()
    }

    @Test
    fun reverseSwipeClosesSwipeRightDrawer() {
        settings = withDrawerOn(Gesture.SwipeRight)
        setLauncher()
        swipe(Gesture.SwipeRight)
        swipe(Gesture.SwipeRight)
        assertGridOnlyDrawerOpen()

        swipe(Gesture.SwipeLeft)
        drawer().assertDoesNotExist()
    }

    @Test
    fun swipeUpAtEndClosesSwipeDownDrawer() {
        settings = withDrawerOn(Gesture.SwipeDown)
        setLauncher()
        swipe(Gesture.SwipeDown)
        compose.onNodeWithText("Maps").performTouchInput { swipeDown(startY = centerY, endY = centerY + 400f) }
        assertGridOnlyDrawerOpen()

        // Six apps fit, so the grid is at its end.
        compose.onNodeWithText("Maps").performTouchInput { swipeUp(startY = centerY, endY = centerY - 400f) }
        drawer().assertDoesNotExist()
    }

    @Test
    fun swipeUpOpensAppsAndSwipeDownReturnsHome() {
        setLauncher(pinned = listOf(camera))
        swipe(Gesture.SwipeUp)
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()

        swipe(Gesture.SwipeDown)
        drawer().assertDoesNotExist()
        compose.onNodeWithText("Camera").assertIsDisplayed()
    }

    /** The screen's size (px). */
    private fun screenPx() = with(compose.density) { compose.onRoot().getBoundsInRoot().let { Offset((it.right - it.left).toPx(), (it.bottom - it.top).toPx()) } }

    /** The touch slop (px): a drag counts from where it passed it. */
    private val slop get() = ViewConfiguration.get(compose.activity).scaledTouchSlop.toFloat()

    /** The top left (px) of the node tagged [tag]. */
    private fun topLeftOf(tag: String) = with(compose.density) { compose.onNodeWithTag(tag).getBoundsInRoot().let { Offset(it.left.toPx(), it.top.toPx()) } }

    /** Puts a finger down in the middle of the screen and holds it there. */
    private fun press() = compose.onRoot().performTouchInput { down(center) }

    /** Moves the held finger by [x] and [y] of the screen's size, in [steps] equal moves [stepMillis] apart (which a held clock moves on by too). */
    private fun moveFinger(x: Float, y: Float, steps: Int = 10, stepMillis: Long = 16) = compose.onRoot().performTouchInput {
        val step = Offset(width * x, height * y) / steps.toFloat()
        repeat(steps) { moveBy(step, stepMillis) }
    }

    /** Lifts the held finger, after holding it still for [pauseMillis] so it doesn't fling. */
    private fun lift(pauseMillis: Long = 0) = compose.onRoot().performTouchInput {
        advanceEventTime(pauseMillis)
        up()
    }

    @Test
    fun aDragUpPullsTheAppsDrawerInWithTheFinger() {
        setLauncher()
        val (_, h) = screenPx()
        compose.mainClock.autoAdvance = false
        press()
        moveFinger(0f, -0.4f)
        frames(1)

        // Both follow the finger: Apps' top at 60% of the screen, Home's at -40%.
        assertEquals(0.6f * h, topLeftOf(DrawerTag).y, 0.02f * h)
        assertEquals(-0.4f * h, topLeftOf(HomeTag).y, 0.02f * h)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/DrawerDrag.png")
        // Still on Home: Back does nothing, and Home stays readable.
        back()
        frames(3)
        assertEquals(0.6f * h, topLeftOf(DrawerTag).y, 0.02f * h)
        compose.onNodeWithTag(HomeTag).assertExists()

        // A further 10% moves both by just that: nothing feeds back from their own movement.
        val (drawerAt, homeAt) = topLeftOf(DrawerTag).y to topLeftOf(HomeTag).y
        moveFinger(0f, -0.1f)
        frames(1)
        assertEquals(drawerAt - 0.1f * h, topLeftOf(DrawerTag).y, 1f)
        assertEquals(homeAt - 0.1f * h, topLeftOf(HomeTag).y, 1f)
        compose.mainClock.autoAdvance = true
        lift(pauseMillis = 200)
    }

    @Test
    fun releasedPastAThirdTheAppsDrawerMovesInAndBackReturnsHome() {
        setLauncher()
        press()
        moveFinger(0f, -0.4f)
        lift(pauseMillis = 200)

        search().assertIsDisplayed()
        assertEquals(0f, topLeftOf(DrawerTag).y, 0f)
        back()
        drawer().assertDoesNotExist()
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
    }

    @Test
    fun releasedSlowlyShortOfAThirdItSpringsBackAndKeepsTheQuery() {
        homeWith(Section.Search, ALL_APPS_ITEM)
        search().performTextInput("cam")
        press()
        // 20% in a second: slower than a fling.
        moveFinger(0f, -0.2f, steps = 20, stepMillis = 50)
        compose.onNodeWithTag(DrawerTag).assertExists()
        lift()

        drawer().assertDoesNotExist()
        assertEquals(0f, topLeftOf(HomeTag).y, 0f)
        search().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("cam")))
        compose.onNode(hasText("Maps")).assertDoesNotExist()
        // Back is still Home's.
        back()
        search().assertIsDisplayed()
    }

    @Test
    fun aShortFastFlingUpMovesToTheAppsDrawer() {
        setLauncher()
        press()
        moveFinger(0f, -0.15f, steps = 3)
        lift()

        search().assertIsDisplayed()
        assertEquals(0f, topLeftOf(DrawerTag).y, 0f)
    }

    @Test
    fun aFastFullSwipeSettlesWithoutOvershooting() {
        setLauncher()
        compose.mainClock.autoAdvance = false
        swipe(Gesture.SwipeUp)
        repeat(20) {
            frames(1)
            val top = topLeftOf(DrawerTag).y
            assertTrue("frame $it: Apps' top $top", top >= 0f)
        }
        compose.mainClock.autoAdvance = true
        search().assertIsDisplayed()
    }

    @Test
    fun aFlingBackSpringsBackEvenPastAThird() {
        setLauncher()
        press()
        moveFinger(0f, -0.45f)
        compose.onRoot().performTouchInput { advanceEventTime(200) }
        // Back down 5% fast: still past a third when the finger lifts.
        moveFinger(0f, 0.05f, steps = 3, stepMillis = 10)
        lift()

        drawer().assertDoesNotExist()
        assertEquals(0f, topLeftOf(HomeTag).y, 0f)
    }

    @Test
    fun draggingBackPastTheStartShowsTheOtherSidesDrawer() {
        settings = LauncherSettings(
            drawers = listOf(
                DEFAULT_HOME.copy(gestures = mapOf(Gesture.SwipeLeft to "left", Gesture.SwipeRight to "right")),
                DrawerConfig("left", "Left", mapOf(Gesture.SwipeRight to HOME_ID), DrawerBackground.Theme, packed(DrawerGrid(), Section.App(clock.key))),
                DrawerConfig("right", "Right", mapOf(Gesture.SwipeLeft to HOME_ID), DrawerBackground.Theme, packed(DrawerGrid(), Section.App(maps.key))),
            ),
        )
        setLauncher()
        val (w, _) = screenPx()
        compose.mainClock.autoAdvance = false
        press()
        moveFinger(-0.3f, 0f)
        frames(1)
        compose.onNodeWithText("Clock").assertExists()
        // Left's drawer comes in from the right.
        assertEquals(w - (0.3f * w - slop), topLeftOf(DrawerTag).x, 1f)

        moveFinger(0.6f, 0f)
        frames(1)
        compose.onAllNodesWithTag(DrawerTag).assertCountEquals(1)
        compose.onNodeWithText("Clock").assertDoesNotExist()
        compose.onNodeWithText("Maps").assertExists()
        // 30% the other way from the start, which the drag counts from the touch slop's end.
        assertEquals(-w + (0.3f * w + slop), topLeftOf(DrawerTag).x, 1f)
        assertEquals(0.3f * w + slop, topLeftOf(HomeTag).x, 1f)
        compose.mainClock.autoAdvance = true
        lift()
        compose.onNodeWithText("Maps").assertIsDisplayed()
        assertEquals(0f, topLeftOf(DrawerTag).x, 0f)
    }

    @Test
    fun aSwipeWithAnActionMovesNothingAndActsOnRelease() {
        settings = homeAction(Gesture.SwipeDown, GestureAction.Notifications)
        setLauncher()
        press()
        moveFinger(0f, 0.3f)
        drawer().assertDoesNotExist()
        assertEquals(0f, topLeftOf(HomeTag).y, 0f)
        assertEquals(emptyList<Boolean>(), shades)

        lift()
        assertEquals(listOf(false), shades)
        drawer().assertDoesNotExist()
    }

    private val many = (1..80).map { AppEntry("App %02d".format(it), "app$it", "app$it.Main") }

    private fun scrollOffset() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test
    fun onALaterPageADragDownPagesBackFirstThenPullsHomeInAndBack() {
        setLauncher(entries = many)
        openDrawer()
        val (_, h) = screenPx()
        // A swipe up turns the list to its second page, a whole page on.
        compose.onNodeWithTag(AllAppsTag).performTouchInput { swipeUp() }
        compose.waitForIdle()
        val page = scrollOffset()
        assertTrue("$page", page > 0f)

        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(AllAppsTag).performTouchInput { down(center) }
        // Less than the page: only the list moves.
        moveFinger(0f, 100f / h)
        frames(1)
        assertTrue("${scrollOffset()} of $page", scrollOffset() in 1f..page - 1f)
        assertEquals(0f, topLeftOf(DrawerTag).y, 0f)
        compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()

        // On past the first page's top: the rest pulls the drawer down and Home in, 1:1.
        moveFinger(0f, (page - 100f) / h + 0.3f)
        frames(1)
        assertEquals(0f, scrollOffset(), 0f)
        assertEquals(0.3f * h - slop, topLeftOf(DrawerTag).y, 1f)
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()

        // Back up 10%: the drawer goes back first, the list stays at its top.
        val pulled = topLeftOf(DrawerTag).y
        moveFinger(0f, -0.1f, steps = 10, stepMillis = 50)
        frames(1)
        assertEquals(pulled - 0.1f * h, topLeftOf(DrawerTag).y, 1f)
        assertEquals(0f, scrollOffset(), 0f)

        // A quick flick toward Home short of a third: as the list scrolled, it doesn't count, so Apps springs back.
        moveFinger(0f, 0.03f, steps = 3, stepMillis = 10)
        compose.mainClock.autoAdvance = true
        lift()
        search().assertIsDisplayed()
        assertEquals(0f, topLeftOf(DrawerTag).y, 0f)
        compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()
    }

    @Test
    fun aNewDragTakesOverASettlingMoveWhereItIs() {
        setLauncher()
        val (_, h) = screenPx()
        compose.mainClock.autoAdvance = false
        // Springing back from 20%.
        press()
        moveFinger(0f, -0.2f, steps = 20, stepMillis = 50)
        lift()
        frames(3)
        val back = topLeftOf(DrawerTag).y
        assertTrue("$back", back > 0.8f * h && back < h)
        // Moves that take no time, so the settle doesn't go on before the drag takes it over.
        press()
        moveFinger(0f, -0.1f, stepMillis = 0)
        frames(1)
        assertEquals(back - (0.1f * h - slop), topLeftOf(DrawerTag).y, 1f)

        // Moving on from past a third: the next drag goes the other way, back to Home, from where Apps is.
        moveFinger(0f, -0.2f)
        lift(pauseMillis = 200)
        frames(3)
        val on = topLeftOf(DrawerTag).y
        assertTrue("$on", on > 0f && on < 0.7f * h)
        press()
        moveFinger(0f, 0.1f, stepMillis = 0)
        frames(1)
        assertEquals(on + (0.1f * h - slop), topLeftOf(DrawerTag).y, 1f)
        assertEquals(on + (0.1f * h - slop) - h, topLeftOf(HomeTag).y, 1f)
        compose.mainClock.autoAdvance = true
        lift(pauseMillis = 200)
    }

    @Test
    fun noAppDropTargetWhileASwipeDragsTheDrawers() {
        homeAt(GridItem(Section.App(camera.key), 0, 7, 1, 1))
        compose.onRoot().performTouchInput {
            down(0, Offset(width * 0.75f, height / 2f))
            repeat(10) { moveBy(0, Offset(0f, -height * 0.03f)) }
        }
        drawer().assertExists()
        // Another finger drags Camera, up from where Home has it now.
        val from = iconOf("Camera")
        compose.onRoot().performTouchInput { down(1, from) }
        compose.mainClock.advanceTimeBy(longPressMillis + 100)
        // The long press's menu is a second root until the drag closes it.
        val screen = compose.onAllNodes(isRoot()).onFirst()
        screen.performTouchInput {
            moveBy(1, Offset(0f, -40f))
            moveBy(1, Offset(0f, -40f))
        }
        compose.onNodeWithTag(DraggedAppTag).assertExists()
        compose.onNodeWithTag(DropTargetTag).assertDoesNotExist()

        screen.performTouchInput {
            up(1)
            advanceEventTime(200)
            up(0)
        }
        assertEquals(0, saves)
    }

    /** Home with Up → Apps and Left → Today; Today holds Search and Clock, and its Right leads to Apps. */
    private fun withToday() = LauncherSettings(
        drawers = listOf(
            DEFAULT_HOME.copy(gestures = DEFAULT_HOME.gestures + (Gesture.SwipeLeft to "today")),
            DEFAULT_DRAWER,
            DrawerConfig("today", "Today", mapOf(Gesture.SwipeRight to "apps"), DrawerBackground.Theme, packed(DrawerGrid(), Section.Search, Section.App(clock.key))),
        ),
    )

    private fun assertTodayShown() {
        compose.onNodeWithText("Clock").assertIsDisplayed()
        compose.onNodeWithTag(AllAppsTag).assertDoesNotExist()
        compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()
    }

    private fun assertHomeShown() {
        drawer().assertDoesNotExist()
        compose.onNodeWithText("Camera").assertIsDisplayed()
    }

    @Test
    fun drawerSwipeLeadsToAnotherDrawerNotThroughHome() {
        settings = withToday()
        setLauncher(pinned = listOf(camera))
        swipe(Gesture.SwipeLeft)
        assertTodayShown()
        search().performTextInput("cam")

        compose.mainClock.autoAdvance = false
        shortSwipe(Gesture.SwipeRight)
        frames(6)
        // Mid-move: Today leaves to the right, Apps comes in from the left, Home stays off screen.
        val root = compose.onRoot().getBoundsInRoot()
        val (leaving, entering) = compose.onAllNodesWithTag(DrawerTag).assertCountEquals(2)
            .run { get(0).getBoundsInRoot() to get(1).getBoundsInRoot() }
        assertTrue("Today ${leaving.left} should be right of ${root.left}", leaving.left > root.left)
        assertTrue("Apps ${entering.left} should be left of ${root.left}", entering.left < root.left)
        compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()
        compose.mainClock.autoAdvance = true

        compose.onAllNodesWithTag(DrawerTag).assertCountEquals(1)
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()
        compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()
        // Leaving Today cleared its query: Apps' search starts empty and shows every app.
        search().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))).assertIsNotFocused()
        compose.onNodeWithText("Maps").assertIsDisplayed()
    }

    @Test
    fun drawerSwipeWithoutTargetDoesNothing() {
        settings = withToday()
        setLauncher(pinned = listOf(camera))
        swipe(Gesture.SwipeLeft)
        for (gesture in listOf(Gesture.SwipeUp, Gesture.SwipeDown, Gesture.SwipeLeft)) {
            swipe(gesture)
            assertTodayShown()
        }
    }

    @Test
    fun swipeOnDrawerSlidingOutDoesNothing() {
        settings = withToday()
        setLauncher(pinned = listOf(camera))
        compose.mainClock.autoAdvance = false
        shortSwipe(Gesture.SwipeLeft)
        frames(3)
        // Home is sliding out to the left: its Up would lead to Apps.
        val home = compose.onNodeWithTag(HomeTag).getBoundsInRoot()
        assertTrue("$home", home.left < 0.dp && home.right > 0.dp)
        compose.onRoot().performTouchInput {
            val x = home.right.toPx() / 2
            swipe(Offset(x, height * 0.8f), Offset(x, height * 0.2f), durationMillis = 50)
        }
        compose.mainClock.autoAdvance = true

        assertTodayShown()
    }

    @Test
    fun backFromAnyDrawerReturnsHome() {
        settings = withToday()
        setLauncher(pinned = listOf(camera))
        swipe(Gesture.SwipeLeft)
        swipe(Gesture.SwipeRight)
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()
        back()
        assertHomeShown()

        swipe(Gesture.SwipeLeft)
        assertTodayShown()
        back()
        assertHomeShown()
        // Back on Home stays on Home.
        back()
        assertHomeShown()
    }

    @Test
    fun homePressFromAnyDrawerReturnsHome() {
        settings = withToday()
        setLauncher(pinned = listOf(camera))
        swipe(Gesture.SwipeLeft)
        assertTodayShown()
        homePresses++
        assertHomeShown()

        swipe(Gesture.SwipeLeft)
        swipe(Gesture.SwipeRight)
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()
        homePresses++
        assertHomeShown()
    }

    @Test
    fun removingDrawerReachedFromAnotherReturnsHome() {
        settings = withToday()
        setLauncher(pinned = listOf(camera))
        swipe(Gesture.SwipeLeft)
        swipe(Gesture.SwipeRight)
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()

        settings = settings.removeDrawer("apps")
        assertHomeShown()
        swipe(Gesture.SwipeLeft)
        assertTodayShown()
    }

    @Test
    fun everyCloseClearsQuery() {
        settings = appsOn(Gesture.SwipeLeft, listOf(ALL_APPS_ITEM, Section.Search))
        setLauncher()
        swipe(Gesture.SwipeLeft)
        search().performTextInput("cam")
        compose.onNode(hasText("Maps")).assertDoesNotExist()
        swipe(Gesture.SwipeRight)
        drawer().assertDoesNotExist()

        swipe(Gesture.SwipeLeft)
        search().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))).assertIsNotFocused()
        compose.onNodeWithText("Maps").assertIsDisplayed()
    }

    @Test
    fun removingOpenDrawerClosesIt() {
        settings = withDrawerOn(Gesture.SwipeDown)
        setLauncher(pinned = listOf(camera))
        swipe(Gesture.SwipeDown)
        assertGridOnlyDrawerOpen()

        settings = settings.removeDrawer("tools")
        drawer().assertDoesNotExist()
        // Closed for real: home is readable again, Back stays on home and the remaining drawer still opens.
        compose.onNodeWithText("Camera").assertIsDisplayed()
        back()
        swipe(Gesture.SwipeUp)
        search().assertIsDisplayed()
    }

    @Test
    fun homeHiddenUnderOpenDrawer() {
        setLauncher(pinned = listOf(camera))
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
        compose.onNodeWithText("Camera").assertIsDisplayed()
        openDrawer()
        compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()

        // Home comes back as soon as the drawer starts sliding out.
        compose.mainClock.autoAdvance = false
        back()
        // Wait for the drawer to start moving: home must already be back under it.
        frames(5)
        assertTrue(drawer().getBoundsInRoot().top > 0.dp)
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
        compose.mainClock.autoAdvance = true
        drawer().assertDoesNotExist()
        compose.onNodeWithText("Camera").assertIsDisplayed()
    }

    @Test
    fun drawerSlidesInAndOutOnSwipeSide() {
        setLauncher()
        val root = compose.onRoot().getBoundsInRoot()
        // Which side the drawer is offset toward, a few frames into its animation.
        fun side(): Gesture? {
            frames(6)
            val b = drawer().getBoundsInRoot()
            return when {
                b.top > root.top -> Gesture.SwipeUp
                b.top < root.top -> Gesture.SwipeDown
                b.left > root.left -> Gesture.SwipeLeft
                b.left < root.left -> Gesture.SwipeRight
                else -> null
            }
        }
        for (gesture in swipes) {
            settings = appsOn(gesture)
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            shortSwipe(gesture)
            assertEquals("$gesture drawer entering", gesture, side())
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()

            compose.mainClock.autoAdvance = false
            back()
            assertEquals("$gesture drawer leaving", gesture, side())
            compose.mainClock.autoAdvance = true
            drawer().assertDoesNotExist()
        }
    }

    @Test
    fun tapAndLongPressStillWork() {
        settings = LauncherSettings(
            drawers = listOf(DEFAULT_HOME.copy(gestures = swipes.associateWith { it.name })) +
                swipes.map { DrawerConfig(it.name, it.name, emptyMap(), DrawerBackground.Theme, packed(DrawerGrid(), ALL_APPS_ITEM)) },
        )
        setLauncher(pinned = listOf(camera, maps))
        compose.onNodeWithText("Maps").performClick()
        assertEquals(listOf(maps), launched)

        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Remove from Home").performClick()
        assertEquals(listOf(camera.key), pinnedKeys)

        longPressEmptyArea()
        compose.onNodeWithText("Launcher settings").assertIsDisplayed()
        drawer().assertDoesNotExist()
        assertEquals(listOf(maps), launched)
    }

    /** Home holding [sections], with the default Apps drawer. */
    private fun homeWith(vararg sections: Any, background: DrawerBackground = DrawerBackground.Theme) {
        val home = DEFAULT_HOME.copy(background = background, items = packed(settings.gridOf(HOME_ID), *sections), grid = settings.gridOf(HOME_ID))
        settings = settings.copy(drawers = listOf(home, DEFAULT_DRAWER.copy(grid = settings.gridOf("apps"))))
        setLauncher()
    }

    @Test
    fun homeShowsItsAppsBesideAWidget() {
        homeWith(widget(7, 2, 2), Section.App(camera.key), Section.App(maps.key), Section.App(clock.key))

        val widget = compose.onNodeWithTag("widget:7").assertIsDisplayed().assertRowsTall(2, settings.gridOf(HOME_ID)).getBoundsInRoot()
        val first = compose.onNodeWithText("Camera").assertIsDisplayed().getBoundsInRoot()
        val second = compose.onNodeWithText("Maps").assertIsDisplayed().getBoundsInRoot()
        val third = compose.onNodeWithText("Clock").assertIsDisplayed().getBoundsInRoot()
        // Two apps wide, the widget leaves room for one beside it on the 19 units: Camera beside its first app row, Maps
        // beside its second, Clock below it, each centred in its 6 × 6 units.
        val middle = { b: DpRect -> ((b.top + b.bottom) / 2).value }
        assertEquals(widget.top.value + 3 * unitRow, middle(first), 1f)
        assertEquals(widget.right, first.left)
        assertEquals(first.left, second.left)
        assertEquals(middle(first) + 6 * unitRow, middle(second), 1f)
        assertEquals(widget.left, third.left)
        assertEquals(widget.bottom.value + 3 * unitRow, middle(third), 1f)
    }

    @Test
    fun widgetWithoutProviderShowsUnavailableAndItsMenuRemovesIt() {
        homeWith(widget(-1, 2, 2), Section.App(camera.key))

        compose.onNodeWithTag("widget:-1").assertIsDisplayed()
        compose.onNodeWithText("Widget (unavailable)").assertIsDisplayed()
        compose.onNodeWithTag("widget:-1").performTouchInput { longClick() }
        compose.onNodeWithText("Remove").performClick()

        assertEquals(emptyList<Section>(), settings.drawers.first { it.id == HOME_ID }.items.map { it.section }.filterIsInstance<Section.Widget>())
        compose.onNodeWithText("Widget (unavailable)").assertDoesNotExist()
    }

    @Test
    fun homeWithOnlyMissingAppsShowsNothing() {
        homeWith(Section.App("gone/gone.Main"))

        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
        compose.onNodeWithText("Camera").assertDoesNotExist()
    }

    @Test
    fun homeDoesNotScrollAndSwipesOverWidgets() {
        homeWith(*Array(40) { widget(it, 1) }, ALL_APPS_ITEM)

        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).assertDoesNotExist()
        compose.onNodeWithTag("widget:0").performTouchInput { swipeUp(startY = centerY, endY = centerY - 400f) }
        search().assertIsDisplayed()
    }

    /** Home holding [items] at their own cells, with the default Apps drawer. */
    /** Home holding [items], written in cells. */
    private fun homeAt(vararg items: GridItem) {
        settings = settings.copy(drawers = listOf(DEFAULT_HOME.copy(items = items.map { it.units() }), DEFAULT_DRAWER))
        setLauncher()
    }

    @Test
    fun homeKeepsTheEmptyRowsAboveAWidget() {
        homeAt(GridItem(Section.Widget(7), 0, 4, 3, 1))

        // Units of 16.23 dp from 8 dp down: the 24 above the widget stay empty.
        val widget = compose.onNodeWithTag("widget:7").assertIsDisplayed().getBoundsInRoot()
        assertEquals(8 + 24 * unitRow, widget.top.value, 1f)
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).assertDoesNotExist()
    }

    @Test
    fun swipeUpAnywhereOnHomeOpensItsTarget() {
        homeAt(
            GridItem(Section.Widget(7), 0, 0, 2, 2),
            GridItem(Section.App(maps.key), 2, 0, 1, 1),
            GridItem(ALL_APPS_ITEM, 0, 6, 3, 4),
        )
        val spots = mapOf(
            "widget" to { compose.onNodeWithTag("widget:7").getBoundsInRoot() },
            // The pinned Maps, before the one in All apps.
            "app" to { compose.onAllNodesWithText("Maps").onFirst().getBoundsInRoot() },
            "empty cell" to { DpRect(8.dp + 101.dp * 2, 8.dp + 84.dp * 3, 8.dp + 101.dp * 3, 8.dp + 84.dp * 4) },
            "All apps" to { compose.onNodeWithTag(AllAppsTag).getBoundsInRoot() },
        )
        for ((name, spot) in spots) {
            val at = spot().let { Offset(((it.left + it.right) / 2).value, ((it.top + it.bottom) / 2).value) }
            compose.onRoot().performTouchInput { swipe(at, at - Offset(0f, 300f)) }
            runCatching { search().assertIsDisplayed() }.onFailure { throw AssertionError("swipe up on the $name", it) }
            back()
            drawer().assertDoesNotExist()
        }
    }

    @Test
    fun homeSearchKeepsItsOwnQuery() {
        homeWith(Section.Search, ALL_APPS_ITEM)
        search().performTextInput("cam")
        compose.onNode(hasText("Maps")).assertDoesNotExist()
        compose.onNodeWithText("Camera").performClick()
        assertEquals(listOf(camera), launched)

        // Launching cleared Home's query; the drawer's search starts empty.
        compose.onNodeWithText("Maps").assertIsDisplayed()
        search().performTextInput("ma")
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.9f, endY = height * 0.3f) }
        compose.onNodeWithTag(DrawerTag).assertIsDisplayed()
        search().assert(hasText("ma").not())
    }

    @Test
    fun homeSwipeWithoutTargetKeepsQuery() {
        homeWith(Section.Search, ALL_APPS_ITEM)
        search().performTextInput("ma")
        for (gesture in listOf(Gesture.SwipeDown, Gesture.SwipeLeft, Gesture.SwipeRight)) swipe(gesture)

        drawer().assertDoesNotExist()
        search().assert(hasText("ma"))
    }

    @Test
    fun homeBackgroundFollowsItsSetting() {
        homeWith(Section.App(camera.key), background = DrawerBackground.Solid(0xFF1B2838.toInt()))

        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        assertEquals(0xFF1B2838.toInt(), bitmap.getPixel(bitmap.width / 2, bitmap.height * 3 / 4))
    }

    @Test
    fun homeWidgetScreenshot() {
        homeWith(widget(7, 2, 2), Section.App(camera.key), Section.App(maps.key), Section.App(clock.key))

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/HomeScreen_widget.png")
    }

    @Test
    fun homePinnedScreenshot() {
        setLauncher(pinned = listOf(maps, camera, clock))

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/HomeScreen_pinned.png")
    }
    private fun longPressEmptyArea() {
        compose.onRoot().performTouchInput { longClick(Offset(width / 2f, height * 0.9f)) }
    }

    /** A long press low on the drawer's left margin, which no item fills (All apps fills the rest of Apps' bottom). */
    private fun longPressMargin() {
        compose.onRoot().performTouchInput { longClick(Offset(2f, height * 0.9f)) }
    }

    /** Taps "Launcher settings" in the menu that is open: the Settings app is asked for, once, and the launcher draws no page of its own. */
    private fun assertSettingsAppOpened() {
        compose.onNodeWithText("Launcher settings").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, settingsOpened)
        assertEquals(listOf<String?>(null), settingsPages)
        compose.onNodeWithText("Drawers").assertDoesNotExist()
        compose.onNodeWithText("Backup").assertDoesNotExist()
        compose.onNodeWithText("Launcher settings").assertDoesNotExist()
    }

    @Test
    fun longPressEmptyHomeOpensSettingsMenu() {
        setLauncher(pinned = listOf(camera))
        longPressEmptyArea()
        assertSettingsAppOpened()
        compose.onNodeWithText("Camera").assertIsDisplayed()
    }

    @Test
    fun longPressEmptyHomeCentreOpensSettingsMenu() {
        setLauncher()
        compose.onNodeWithTag(HomeTag).performTouchInput { longClick() }
        assertSettingsAppOpened()
    }

    @Test
    fun longPressPinnedCellShowsRemoveAndAddTo() {
        setLauncher(pinned = listOf(camera, maps))
        compose.onNodeWithText("Maps").performTouchInput { longClick() }

        compose.onNodeWithText("Remove from Home").assertIsDisplayed()
        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onNodeWithText("Launcher settings").assertDoesNotExist()
    }

    private fun menu() = compose.onNodeWithTag(DrawerMenuTag)

    /** The edit mode inside the drawer tagged [tag] ([HomeTag] or [DrawerTag]), titled [name]. */
    private fun assertEditingIn(tag: String, name: String) {
        compose.onNode(hasTestTag(EditLayoutTag) and hasAnyAncestor(hasTestTag(tag))).assertIsDisplayed()
        compose.onNodeWithText(name).assertIsDisplayed()
        compose.onNodeWithText("Editing layout").assertIsDisplayed()
    }

    @Test
    fun longPressEmptyHomeOffersEditLayoutAndEditsHome() {
        setLauncher(pinned = listOf(camera))
        longPressEmptyArea()

        menu().assertIsDisplayed()
        compose.onNodeWithText("Launcher settings").assertIsDisplayed()
        compose.onNodeWithText("Edit home screen").assertDoesNotExist()
        compose.onNodeWithText("Edit layout").assertIsDisplayed().performClick()

        menu().assertDoesNotExist()
        assertEditingIn(HomeTag, "Home")
        drawer().assertDoesNotExist()
    }

    @Test
    fun editRequestForHomeShowsHomeInEditMode() {
        settings = withToday()
        setLauncher(pinned = listOf(camera))
        swipe(Gesture.SwipeLeft)
        assertTodayShown()

        editRequest = EditRequest(1, HOME_ID)
        compose.waitForIdle()

        assertEditingIn(HomeTag, "Home")
    }

    @Test
    fun editRequestForAnotherDrawerShowsItInEditMode() {
        setLauncher(pinned = listOf(camera))
        assertHomeShown()

        editRequest = EditRequest(1, "apps")
        compose.waitForIdle()

        assertEditingIn(DrawerTag, "Apps")
        compose.onNodeWithText("Done").performClick()
        search().assertIsDisplayed()
    }

    @Test
    fun editRequestForAnUnknownDrawerChangesNothing() {
        settings = withToday()
        setLauncher(pinned = listOf(camera))
        swipe(Gesture.SwipeLeft)
        assertTodayShown()

        editRequest = EditRequest(1, "nowhere")
        compose.waitForIdle()

        compose.onNodeWithText("Editing layout").assertDoesNotExist()
        assertTodayShown()
    }

    @Test
    fun homePressAfterAnEditRequestLeavesEditAndGoesHome() {
        setLauncher(pinned = listOf(camera))
        editRequest = EditRequest(1, "apps")
        compose.waitForIdle()
        assertEditingIn(DrawerTag, "Apps")

        homePresses++
        compose.waitForIdle()

        compose.onNodeWithText("Editing layout").assertDoesNotExist()
        assertHomeShown()
    }

    @Test
    fun doneInAnEditRequestForHomeReturnsToSettings() {
        setLauncher(pinned = listOf(camera))
        editRequest = EditRequest(1, HOME_ID)
        compose.waitForIdle()
        assertEditingIn(HomeTag, "Home")

        compose.onNodeWithText("Done").performClick()

        compose.onNodeWithText("Editing layout").assertDoesNotExist()
        assertEquals(1, settingsReturns)
    }

    @Test
    fun backInAnEditRequestForAnotherDrawerReturnsToSettings() {
        setLauncher(pinned = listOf(camera))
        editRequest = EditRequest(1, "apps")
        compose.waitForIdle()
        assertEditingIn(DrawerTag, "Apps")

        back()
        compose.waitForIdle()

        compose.onNodeWithText("Editing layout").assertDoesNotExist()
        assertEquals(1, settingsReturns)
    }

    @Test
    fun homePressInAnEditRequestDoesNotReturnToSettings() {
        setLauncher(pinned = listOf(camera))
        editRequest = EditRequest(1, "apps")
        compose.waitForIdle()
        assertEditingIn(DrawerTag, "Apps")

        homePresses++
        compose.waitForIdle()

        compose.onNodeWithText("Editing layout").assertDoesNotExist()
        assertEquals(0, settingsReturns)
    }

    @Test
    fun doneInALauncherEditDoesNotReturnToSettings() {
        setLauncher(pinned = listOf(camera))
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        assertEditingIn(HomeTag, "Home")

        compose.onNodeWithText("Done").performClick()

        compose.onNodeWithText("Editing layout").assertDoesNotExist()
        assertEquals(0, settingsReturns)
    }

    @Test
    fun aLauncherEditAfterAnEditRequestDoesNotReturnToSettings() {
        setLauncher(pinned = listOf(camera))
        editRequest = EditRequest(1, HOME_ID)
        compose.waitForIdle()
        compose.onNodeWithText("Done").performClick()
        assertEquals(1, settingsReturns)

        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        assertEditingIn(HomeTag, "Home")
        compose.onNodeWithText("Done").performClick()

        compose.onNodeWithText("Editing layout").assertDoesNotExist()
        assertEquals(1, settingsReturns)
    }

    @Test
    fun longPressEmptyAppsDrawerShowsTheSameMenuAndEditsIt() {
        setLauncher(pinned = listOf(camera))
        openDrawer()
        longPressMargin()

        menu().assertIsDisplayed()
        compose.onNodeWithText("Launcher settings").assertIsDisplayed()
        compose.onNodeWithText("Edit home screen").assertDoesNotExist()
        compose.onNodeWithText("Edit layout").assertIsDisplayed().performClick()

        menu().assertDoesNotExist()
        assertEditingIn(DrawerTag, "Apps")
        compose.onNodeWithText("Done").performClick()
        search().assertIsDisplayed()
    }

    @Test
    fun drawerSettingsOpensTheSettingsAppOnThatDrawersPage() {
        setLauncher()
        openDrawer()
        longPressMargin()
        compose.onNodeWithText("Drawer settings").assertIsDisplayed().performClick()
        compose.waitForIdle()

        assertEquals(listOf<String?>(drawerPage("apps")), settingsPages)
        menu().assertDoesNotExist()
    }

    @Test
    fun homeDrawerSettingsOpensTheHomePage() {
        setLauncher()
        compose.onNodeWithTag(HomeTag).performTouchInput { longClick() }
        compose.onNodeWithText("Drawer settings").performClick()
        compose.waitForIdle()

        assertEquals(listOf<String?>(drawerPage(HOME_ID)), settingsPages)
    }

    @Test
    fun homeScreenStartsTheSettingsAppOnTheAskedPage() {
        setHomeScreen()
        compose.onNodeWithTag(HomeTag).performTouchInput { longClick() }
        compose.onNodeWithText("Launcher settings").performClick()
        compose.waitForIdle()
        val plain = shadowOf(compose.activity).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, plain.component?.className)
        assertFalse(plain.hasExtra(EXTRA_SETTINGS_PAGE))
        assertTrue(plain.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

        compose.onNodeWithTag(HomeTag).performTouchInput { longClick() }
        compose.onNodeWithText("Drawer settings").performClick()
        compose.waitForIdle()
        val drawer = shadowOf(compose.activity).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, drawer.component?.className)
        assertEquals(drawerPage(HOME_ID), drawer.getStringExtra(EXTRA_SETTINGS_PAGE))
    }

    @Test
    fun appsDrawerMenuOpensTheSettingsAppAndStaysOnTheDrawer() {
        setLauncher()
        openDrawer()
        longPressMargin()
        assertSettingsAppOpened()

        search().assertIsDisplayed()
        back()
        assertDrawerClosed()
    }

    @Test
    fun longPressAppInDrawerShowsOnlyItsOwnMenu() {
        setLauncher()
        openDrawer()
        compose.onNodeWithText("Maps").performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertIsDisplayed()
        menu().assertDoesNotExist()
    }

    @Test
    fun noDrawerMenuWhileEditing() {
        setLauncher()
        openDrawer()
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        longPressEmptyArea()

        menu().assertDoesNotExist()
        compose.onNodeWithText("Launcher settings").assertDoesNotExist()
    }

    /** The middle, in px, of unit ([column], [row]) of a drawer's grid on this screen, inside the 8 dp inset. */
    private fun unitMiddle(column: Float, row: Float): Offset = with(compose.density) {
        val (columns, rows) = autoGridSize(screen)
        Offset((8f + (screen.width - 16f) / columns * column).dp.toPx(), (8f + (screen.height - 16f) / rows * row).dp.toPx())
    }

    /** The middle, in px, of the top-left unit of cell [cell]: a drop there puts an app at that cell. */
    private fun cellMiddle(cell: Cell): Offset = unitMiddle(cell.column * APP + 0.5f, cell.row * APP + 0.5f)

    /** The middle, in px, of cell [cell], where an app at it is drawn. */
    private fun slotMiddle(cell: Cell): Offset = unitMiddle(cell.column * APP + APP / 2f, cell.row * APP + APP / 2f)

    /** The middle, in px, of the icon of the app cell labelled [label] (the first such cell). */
    private fun iconOf(label: String): Offset {
        val cell = compose.onAllNodesWithText(label).onFirst().fetchSemanticsNode().boundsInRoot
        return compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.center }.first { cell.contains(it) }
    }

    private val longPressMillis get() = ViewConfiguration.getLongPressTimeout().toLong()

    /** Presses app [label]'s icon on the drawer tagged [tag] past the long-press timeout, without lifting. */
    private fun pressAndHold(label: String, tag: String = HomeTag) {
        val from = iconOf(label)
        compose.onNodeWithTag(tag).performTouchInput { down(from) }
        compose.mainClock.advanceTimeBy(longPressMillis + 100)
    }

    /** Long-presses app [label]'s icon on the drawer tagged [tag], drags it to [to] (px) and lifts the finger there. */
    private fun dragApp(label: String, to: Offset, tag: String = HomeTag) {
        val from = iconOf(label)
        compose.onNodeWithTag(tag).performTouchInput {
            down(from)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(to)
            up()
        }
    }

    @Test
    fun aCancelledDragDropsNothing() {
        setLauncher(pinned = listOf(camera, maps))
        val from = iconOf("Camera")
        compose.onNodeWithTag(HomeTag).performTouchInput {
            down(from)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(cellMiddle(Cell(2, 3)))
            cancel()
        }

        assertEquals(0, saves)
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        assertEquals(listOf(GridItem(Section.App(camera.key), 0, 0, 1, 1), GridItem(Section.App(maps.key), 1, 0, 1, 1)), homeItems())
    }

    /** Home's items, in cells. */
    private fun homeItems() = settings.drawers.first { it.id == HOME_ID }.items.map { it.cells() }

    @Test
    fun draggingAPinnedAppOnHomeToAnEmptyCellMovesItThere() {
        setLauncher(pinned = listOf(camera, maps))
        dragApp("Camera", cellMiddle(Cell(2, 3)))

        assertEquals(1, saves)
        assertEquals(listOf(GridItem(Section.App(camera.key), 2, 3, 1, 1), GridItem(Section.App(maps.key), 1, 0, 1, 1)), homeItems())
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        assertEquals(emptyList<AppEntry>(), launched)
        // Drawn at its new cell.
        val camera = compose.onNodeWithText("Camera").assertIsDisplayed().getBoundsInRoot()
        val middle = with(compose.density) { slotMiddle(Cell(2, 3)).x.toDp() }
        assertEquals(middle.value, ((camera.left + camera.right) / 2).value, 1f)
    }

    @Test
    fun draggingAnAppFromHomesAllAppsPinsItWhereDropped() {
        // All apps in as many rows as its 3 cells hold.
        settings = settings.setBoxRows(ALL_APPS_BOX_ID, 3)
        homeAt(GridItem(ALL_APPS_ITEM, 0, 5, 3, 3))
        dragApp("Maps", cellMiddle(Cell(1, 2)))

        assertEquals(1, saves)
        assertEquals(listOf(GridItem(ALL_APPS_ITEM, 0, 5, 3, 3), GridItem(Section.App(maps.key), 1, 2, 1, 1)), homeItems())
        // Still listed in All apps too.
        compose.onAllNodesWithText("Maps").assertCountEquals(2)
    }

    @Test
    fun theAppMenuClosesOnceTheDragStarts() {
        setLauncher(pinned = listOf(camera))
        pressAndHold("Camera")
        compose.onNodeWithText("Add to…").assertIsDisplayed()

        compose.onNodeWithTag(HomeTag).performTouchInput { moveTo(cellMiddle(Cell(1, 4))) }
        compose.onNodeWithText("Add to…").assertDoesNotExist()
        compose.onNodeWithTag(DraggedAppTag).assertIsDisplayed()
        // Over a free cell: outlined, the app lifted out of its old one.
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        compose.onNodeWithText("Camera").assertDoesNotExist()

        compose.onNodeWithTag(HomeTag).performTouchInput { up() }
        assertEquals(listOf(GridItem(Section.App(camera.key), 1, 4, 1, 1)), homeItems())
        compose.onNodeWithText("Add to…").assertDoesNotExist()
    }

    @Test
    fun hoveringOverAnotherAppShowsItPushedAsideBeforeTheDrop() {
        setLauncher(pinned = listOf(camera, maps))
        pressAndHold("Camera")
        compose.onNodeWithTag(HomeTag).performTouchInput { moveTo(cellMiddle(Cell(1, 0))) }

        // Maps goes to the nearest free cell, the one Camera left; nothing is saved yet.
        val at = compose.onNodeWithText("Maps").getBoundsInRoot()
        val middle = with(compose.density) { slotMiddle(Cell(0, 0)).x.toDp() }
        assertEquals(middle.value, ((at.left + at.right) / 2).value, 1f)
        assertEquals(0, saves)

        compose.onNodeWithTag(HomeTag).performTouchInput { up() }
        assertEquals(listOf(GridItem(Section.App(camera.key), 1, 0, 1, 1), GridItem(Section.App(maps.key), 0, 0, 1, 1)), homeItems())
    }

    @Test
    fun theMenuOfAnAllAppsIconClosesOnceTheDragStarts() {
        // Unlike a pinned app, the icon stays in the list while dragged.
        homeAt(GridItem(ALL_APPS_ITEM, 0, 5, 3, 3))
        pressAndHold("Maps")
        compose.onNodeWithText("Add to…").assertIsDisplayed()

        compose.onNodeWithTag(HomeTag).performTouchInput { moveTo(cellMiddle(Cell(1, 2))) }
        compose.onNodeWithText("Add to…").assertDoesNotExist()
        compose.onNodeWithText("Maps").assertIsDisplayed()
        compose.onNodeWithTag(HomeTag).performTouchInput { up() }
        compose.onNodeWithText("Add to…").assertDoesNotExist()
    }

    @Test
    fun aPlainLongPressStillOpensTheMenuWithoutADrag() {
        setLauncher(pinned = listOf(camera))
        pressAndHold("Camera")
        compose.onNodeWithTag(HomeTag).performTouchInput { up() }

        compose.onNodeWithText("Remove from Home").assertIsDisplayed()
        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        assertEquals(0, saves)
    }

    @Test
    fun aTapOnAPinnedAppStillLaunchesIt() {
        setLauncher(pinned = listOf(camera))
        compose.onNodeWithText("Camera").performClick()

        assertEquals(listOf(camera), launched)
        compose.onNodeWithText("Add to…").assertDoesNotExist()
        assertEquals(0, saves)
    }

    @Test
    fun aDragUpDoesNotSwipeToTheAppsDrawer() {
        homeAt(GridItem(Section.App(camera.key), 0, 7, 1, 1))
        steppedUpFromCamera(longPress = true)

        drawer().assertDoesNotExist()
        assertEquals(listOf(GridItem(Section.App(camera.key), 0, 1, 1, 1)), homeItems())
    }

    @Test
    fun aSwipeUpInStepsWithoutALongPressOpensTheAppsDrawer() {
        homeAt(GridItem(Section.App(camera.key), 0, 7, 1, 1))
        steppedUpFromCamera(longPress = false)

        drawer().assertIsDisplayed()
    }

    /** Moves from Camera's icon up to the cell at row 1 in 8 equal 16 ms steps like a finger, after a long press if [longPress], and lifts. */
    private fun steppedUpFromCamera(longPress: Boolean) {
        val from = iconOf("Camera")
        val step = (cellMiddle(Cell(0, 1)) - from) / 8f
        compose.onNodeWithTag(HomeTag).performTouchInput {
            down(from)
            if (longPress) advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(8) {
                moveBy(step)
                advanceEventTime(16)
            }
            up()
        }
    }

    @Test
    fun releasingOnARefusedCellChangesNothing() {
        // All apps fills every row below Camera's: covered, it fits nowhere else.
        homeAt(GridItem(Section.App(camera.key), 0, 0, 1, 1), GridItem(ALL_APPS_ITEM, 0, 1, 3, 9))
        val before = settings
        pressAndHold("Camera")
        compose.onNodeWithTag(HomeTag).performTouchInput { moveTo(cellMiddle(Cell(1, 4))) }
        compose.onNodeWithTag(DropRefusedTag).assertIsDisplayed()
        compose.onNodeWithTag(DropTargetTag).assertDoesNotExist()
        compose.onNodeWithTag(HomeTag).performTouchInput { up() }

        assertEquals(0, saves)
        assertEquals(before, settings)
        compose.onNodeWithTag(DropRefusedTag).assertDoesNotExist()
        compose.onAllNodesWithText("Camera").onFirst().assertIsDisplayed()
    }

    @Test
    fun draggingInTheShownAppsDrawerDropsThereAndKeepsItShown() {
        val appsItems = listOf(GridItem(Section.Search, 0, 0, 3, 1), GridItem(ALL_APPS_ITEM, 0, 5, 3, 3))
        // All apps in as many rows as its 3 cells hold.
        settings = LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(items = appsItems.map { it.units() }))).setBoxRows(ALL_APPS_BOX_ID, 3)
        setLauncher()
        openDrawer()
        dragApp("Maps", cellMiddle(Cell(1, 2)), tag = DrawerTag)

        assertEquals(1, saves)
        assertEquals(appsItems + GridItem(Section.App(maps.key), 1, 2, 1, 1), appsItems())
        assertEquals(emptyList<GridItem>(), homeItems())
        search().assertIsDisplayed()
        compose.onAllNodesWithText("Maps").assertCountEquals(2)
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun aSecondFingerDuringADragReachesNeitherAWidgetNorTheMenu() {
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addBoundWidget(7, widgetInfo("com.example", "Clock"))
        TouchyWidgetView.made.clear()
        val host = LauncherWidgetHost(compose.activity)
        settings = LauncherSettings(drawers = listOf(DEFAULT_HOME.copy(items = (stacked(widget(7, 4)) + GridItem(Section.App(camera.key), 0, 6, 1, 1)).map { it.units() }), DEFAULT_DRAWER))
        compose.setContent {
            CompositionLocalProvider(LocalWidgetHost provides host) {
                LauncherTheme {
                    LauncherContent(apps, onLaunch = { launched += it }, homePresses = 0, settings = settings, onSettingsChange = { settings = it })
                }
            }
        }
        pressAndHold("Camera")
        compose.onNodeWithTag(HomeTag).performTouchInput { moveTo(cellMiddle(Cell(1, 7))) }
        // Another finger on the widget, held as a long press would be.
        compose.onNodeWithTag(HomeTag).performTouchInput { down(1, cellMiddle(Cell(1, 1))) }
        compose.mainClock.advanceTimeBy(longPressMillis + 100)
        compose.onNodeWithTag(HomeTag).performTouchInput {
            up(1)
            up(0)
        }

        assertEquals(emptyList<Int>(), TouchyWidgetView.made.getValue(7).actions)
        menu().assertDoesNotExist()
        compose.onNodeWithTag(WidgetMenuTag).assertDoesNotExist()
        assertEquals(GridItem(Section.App(camera.key), 1, 7, 1, 1), homeItems().last())
    }

    @Test
    fun releasingOutsideTheGridChangesNothing() {
        setLauncher(pinned = listOf(camera))
        val before = settings
        // Into the 8 dp inset above the grid's first row.
        dragApp("Camera", cellMiddle(Cell(1, 0)).copy(y = with(compose.density) { 3.dp.toPx() }))

        assertEquals(0, saves)
        assertEquals(before, settings)
        compose.onNodeWithText("Camera").assertIsDisplayed()
    }

    /** A point (px) 12 dp in from [edge] of the screen, halfway along it: inside its strip and, but for the top and bottom, the grid. */
    private fun inStrip(edge: DragEdge): Offset = with(compose.density) {
        val w = screen.width.dp.toPx()
        val h = screen.height.dp.toPx()
        val d = 12.dp.toPx()
        when (edge) {
            DragEdge.Top -> Offset(w / 2, d)
            DragEdge.Bottom -> Offset(w / 2, h - d)
            DragEdge.Left -> Offset(d, h / 2)
            DragEdge.Right -> Offset(w - d, h / 2)
        }
    }

    /** The launcher's window, under the app menu's popup while that is open. */
    private fun window() = compose.onAllNodes(isRoot()).onFirst()

    /** Moves the finger held down to [to] (px), and lets the launcher take in where the drag is. */
    private fun moveFinger(to: Offset) {
        window().performTouchInput { moveTo(to) }
        compose.waitForIdle()
    }

    private fun lift() = window().performTouchInput { up() }

    /** Long-presses app [label]'s icon on the drawer tagged [tag] and drags it to the middle of the screen, its menu closed. */
    private fun pickUp(label: String, tag: String = HomeTag) {
        pressAndHold(label, tag)
        moveFinger(cellMiddle(Cell(1, 4)))
        compose.onNodeWithText("Add to…").assertDoesNotExist()
    }

    private fun strip(name: String) = compose.onNode(hasTestTag(DragEdgeTag) and hasText(name))

    /** Default Home, and an Apps drawer with free cells: Search across row 0, rows 1 to 4 empty and All apps below. */
    private fun appsWithFreeCells(): List<GridItem> {
        val appsItems = listOf(GridItem(Section.Search, 0, 0, 3, 1), GridItem(ALL_APPS_ITEM, 0, 5, 3, 3))
        settings = LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(items = appsItems.map { it.units() })))
        return appsItems
    }

    /** Apps' items, in cells. */
    private fun appsItems() = settings.drawers.first { it.id == "apps" }.items.map { it.cells() }

    @Test
    fun holdingAnAllAppsIconInTheTopStripShowsHomeWhereItDrops() {
        setLauncher()
        openDrawer()
        pickUp("Maps", DrawerTag)
        moveFinger(inStrip(DragEdge.Top))
        strip("Home").assertIsSelected()
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
        compose.waitForIdle()

        drawer().assertDoesNotExist()
        moveFinger(cellMiddle(Cell(1, 3)))
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        lift()

        assertEquals(1, saves)
        assertEquals(listOf(GridItem(Section.App(maps.key), 1, 3, 1, 1)), homeItems())
        drawer().assertDoesNotExist()
        compose.onNodeWithText("Maps").assertIsDisplayed()
    }

    @Test
    fun aPinnedShortcutHeldAtTheRightEdgeMovesFromHomeToApps() {
        val appsItems = appsWithFreeCells()
        // Apps one swipe left of Home, so the right edge's strip leads there.
        settings = settings.copy(drawers = settings.drawers.map { if (it.id == HOME_ID) it.copy(gestures = mapOf(Gesture.SwipeLeft to "apps")) else it })
        val docs = Section.Shortcut(maps.packageName, "route-home", "Docs")
        settings = settings.addShortcut(HOME_ID, docs, screen)!!
        setLauncher()
        pickUp("Docs")
        moveFinger(inStrip(DragEdge.Right))
        strip("Apps").assertIsSelected()
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
        compose.waitForIdle()

        search().assertIsDisplayed()
        moveFinger(cellMiddle(Cell(2, 2)))
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        lift()

        assertEquals(1, saves)
        assertEquals(appsItems + GridItem(docs, 2, 2, 1, 1), appsItems())
        assertEquals(emptyList<GridItem>(), homeItems())
    }

    @Test
    fun leavingTheStripBeforeTheHoldEndsDoesNotSwitch() {
        setLauncher()
        openDrawer()
        pickUp("Maps", DrawerTag)
        moveFinger(inStrip(DragEdge.Top))
        compose.mainClock.advanceTimeBy(EdgeHoldMillis - 150)
        moveFinger(cellMiddle(Cell(1, 3)))
        strip("Home").assertIsNotSelected()
        compose.mainClock.advanceTimeBy(EdgeHoldMillis * 2)
        compose.waitForIdle()

        search().assertIsDisplayed()
        lift()
        search().assertIsDisplayed()
        assertEquals(emptyList<GridItem>(), homeItems())
    }

    @Test
    fun aPinnedAppHeldInTheBottomStripMovesIntoTheAppsDrawer() {
        val appsItems = appsWithFreeCells()
        setLauncher(pinned = listOf(camera))
        pickUp("Camera")
        moveFinger(inStrip(DragEdge.Bottom))
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
        compose.waitForIdle()

        search().assertIsDisplayed()
        moveFinger(cellMiddle(Cell(2, 2)))
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        lift()

        assertEquals(1, saves)
        assertEquals(appsItems + GridItem(Section.App(camera.key), 2, 2, 1, 1), appsItems())
        assertEquals(emptyList<GridItem>(), homeItems())
        search().assertIsDisplayed()
    }

    @Test
    fun releasingInsideAStripChangesNothing() {
        setLauncher(pinned = listOf(camera))
        val before = settings
        pressAndHold("Camera")
        // 12 dp up from the bottom: in the strip, and over the grid's last row.
        moveFinger(inStrip(DragEdge.Bottom))
        strip("Apps").assertIsSelected()
        compose.onNodeWithTag(DropTargetTag).assertDoesNotExist()
        lift()
        compose.mainClock.advanceTimeBy(EdgeHoldMillis * 2)
        compose.waitForIdle()

        assertEquals(0, saves)
        assertEquals(before, settings)
        drawer().assertDoesNotExist()
        compose.onNodeWithText("Camera").assertIsDisplayed()
        compose.onAllNodesWithTag(DragEdgeTag).assertCountEquals(0)
    }

    @Test
    fun stripsNameTheirDrawersOnlyWhileDraggingAndOnlyOnEdgesWithATarget() {
        setLauncher(pinned = listOf(camera))
        compose.onAllNodesWithTag(DragEdgeTag).assertCountEquals(0)
        compose.onNodeWithText("Apps").assertDoesNotExist()

        pickUp("Camera")
        // Home's one swipe, up, leads to Apps: one strip, 32 dp deep along the bottom.
        compose.onAllNodesWithTag(DragEdgeTag).assertCountEquals(1)
        val bounds = strip("Apps").assertIsDisplayed().assertIsNotSelected().getBoundsInRoot()
        assertEquals(screen.height.toFloat(), bounds.bottom.value, 1f)
        assertEquals(32f, (bounds.bottom - bounds.top).value, 1f)
        assertEquals(screen.width.toFloat(), (bounds.right - bounds.left).value, 1f)
        lift()

        compose.onAllNodesWithTag(DragEdgeTag).assertCountEquals(0)
        compose.onNodeWithText("Apps").assertDoesNotExist()
    }

    @Test
    fun aSideStripRunsDownItsEdgeAndItsDrawerSlidesInFromThere() {
        settings = LauncherSettings(drawers = listOf(DEFAULT_HOME.copy(gestures = mapOf(Gesture.SwipeRight to "apps")), DEFAULT_DRAWER))
        setLauncher(pinned = listOf(camera))
        pickUp("Camera")
        moveFinger(inStrip(DragEdge.Left))

        compose.onAllNodesWithTag(DragEdgeTag).assertCountEquals(1)
        val bounds = strip("Apps").assertIsSelected().getBoundsInRoot()
        assertEquals(0f, bounds.left.value, 1f)
        assertEquals(32f, (bounds.right - bounds.left).value, 1f)
        assertEquals(screen.height.toFloat(), (bounds.bottom - bounds.top).value, 1f)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
        frames(3)
        // Partway in from the left.
        assertTrue(drawer().getBoundsInRoot().left.value < 0f)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(0f, drawer().getBoundsInRoot().left.value, 1f)
        lift()
    }

    @Test
    fun switchingAgainNeedsTheIconToLeaveTheStripAndComeBack() {
        // Both drawers' top edges lead to the other.
        settings = LauncherSettings(drawers = listOf(DEFAULT_HOME.copy(gestures = mapOf(Gesture.SwipeDown to "apps")), DEFAULT_DRAWER))
        setLauncher(pinned = listOf(camera))
        pickUp("Camera")
        moveFinger(inStrip(DragEdge.Top))
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
        compose.waitForIdle()
        search().assertIsDisplayed()

        // Still in Apps' top strip, which leads to Home: held on, nothing moves.
        strip("Home").assertIsSelected()
        compose.mainClock.advanceTimeBy(EdgeHoldMillis * 3)
        compose.waitForIdle()
        search().assertIsDisplayed()

        moveFinger(cellMiddle(Cell(1, 4)))
        moveFinger(inStrip(DragEdge.Top))
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
        compose.waitForIdle()
        drawer().assertDoesNotExist()
        lift()
    }

    @Test
    fun aFingerRestingInACornerSwitchesDrawersOnlyOnce() {
        // Apps' top edge leads to Home, Home's swipe right to Apps: the corner reads as a different edge on each.
        settings = LauncherSettings(drawers = listOf(DEFAULT_HOME.copy(gestures = mapOf(Gesture.SwipeRight to "apps")), DEFAULT_DRAWER))
        setLauncher(pinned = listOf(camera))
        pickUp("Camera")
        moveFinger(with(compose.density) { Offset(20.dp.toPx(), 12.dp.toPx()) })
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
        compose.waitForIdle()
        search().assertIsDisplayed()

        // Bounded by steps, each long enough for a switch: a repeat shows up as Home again.
        repeat(5) {
            compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
            compose.waitForIdle()
            search().assertIsDisplayed()
        }
        lift()
    }

    @Test
    fun nothingDropsWhileTheDrawerSlides() {
        appsWithFreeCells()
        setLauncher(pinned = listOf(camera))
        val before = settings
        pickUp("Camera")
        moveFinger(inStrip(DragEdge.Bottom))
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 50)
        frames(6)
        // Over a free cell of Apps' grid where it is now, partway up.
        val top = drawer().getBoundsInRoot().top
        assertTrue(top.value > 0f)
        moveFinger(cellMiddle(Cell(2, 1)) + Offset(0f, with(compose.density) { top.toPx() }))
        frames(1)
        compose.onNodeWithTag(DropTargetTag).assertDoesNotExist()
        lift()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        assertEquals(0, saves)
        assertEquals(before, settings)
        search().assertIsDisplayed()
    }

    @Test
    fun dragEdgeScreenshot() {
        val home = DEFAULT_HOME.copy(gestures = mapOf(Gesture.SwipeUp to "apps", Gesture.SwipeRight to "work", Gesture.SwipeLeft to "games"))
        val extra = listOf("work" to "Work", "games" to "Games").map { (id, name) -> DrawerConfig(id, name, emptyMap(), DrawerBackground.Theme, emptyList()) }
        settings = LauncherSettings(drawers = listOf(home, DEFAULT_DRAWER) + extra).let { s -> listOf(maps, camera, clock).fold(s) { acc, app -> acc.pinApp(HOME_ID, app.key)!! } }
        setLauncher()
        pickUp("Camera")
        moveFinger(inStrip(DragEdge.Right))
        strip("Games").assertIsSelected()
        frames(3)

        compose.onAllNodes(isRoot()).onFirst().captureRoboImage("build/outputs/roborazzi/HomeScreen_dragEdge.png")
        lift()
    }

    @Test
    fun dragScreenshot() {
        settings = listOf(maps, camera, clock).fold(settings) { s, app -> s.pinApp(HOME_ID, app.key)!! }
        AppIconCache.clear()
        try {
            compose.setContent {
                LauncherTheme {
                    // Solid icons, so the lifted one shows.
                    val px = with(LocalDensity.current) { DrawerGrid().iconSize.dp.dp.roundToPx() }
                    val colors = MaterialTheme.colorScheme
                    for ((app, color) in listOf(maps to 0xFF2E7D32, camera to 0xFF1565C0, clock to 0xFFEF6C00)) {
                        AppIconCache[AppIconKey(app.packageName, app.className, 0, px, false, colors.primaryContainer.toArgb(), colors.onPrimaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb())] =
                            Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).apply { eraseColor(color.toInt()) }
                    }
                    LauncherContent(apps, onLaunch = {}, homePresses = 0, settings = settings, onSettingsChange = { settings = it })
                }
            }
            pressAndHold("Camera")
            compose.onNodeWithTag(HomeTag).performTouchInput { moveTo(cellMiddle(Cell(1, 2)) + Offset(12f, 20f)) }
            compose.onNodeWithTag(DraggedAppTag).assertIsDisplayed()
            frames(3)

            compose.onRoot().captureRoboImage("build/outputs/roborazzi/HomeScreen_drag.png")
            compose.onNodeWithTag(HomeTag).performTouchInput { up() }
        } finally {
            AppIconCache.clear()
        }
    }

    /** Whether the icon of the cell labelled [label] draws a bitmap. */
    private fun iconDrawn(label: String): Boolean =
        compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().parent!!.children
            .single { it.config.getOrNull(SemanticsProperties.TestTag) == AppIconTag }
            .config.contains(IconDrawnKey)

    @Test
    fun bumpRedrawsOnlyThatAppsIcon() {
        settings = listOf(camera, clock).fold(settings) { s, app -> s.pinApp(HOME_ID, app.key)!! }
        AppIconCache.clear()
        val release = CountDownLatch(1)
        val asked = mutableListOf<String>()
        appIconLoader = { _, packageName, _, _, size, _, _, _, _ ->
            synchronized(asked) { asked += packageName }
            release.await(5, TimeUnit.SECONDS)
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        }
        try {
            compose.setContent {
                LauncherTheme {
                    val px = with(LocalDensity.current) { DrawerGrid().iconSize.dp.dp.roundToPx() }
                    val colors = MaterialTheme.colorScheme
                    for (app in listOf(camera, clock)) {
                        AppIconCache[AppIconKey(app.packageName, app.className, 0, px, false, colors.primaryContainer.toArgb(), colors.onPrimaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb())] =
                            Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                    }
                    LauncherContent(listOf(camera, clock), onLaunch = {}, homePresses = 0, settings = settings, onSettingsChange = { settings = it })
                }
            }
            assertTrue(iconDrawn("Camera"))
            assertTrue(iconDrawn("Clock"))

            compose.runOnIdle { AppIconVersions.bump(listOf(camera.packageName)) }
            compose.waitForIdle()
            assertFalse(iconDrawn("Camera"))
            assertTrue(iconDrawn("Clock"))

            release.countDown()
            // The IO result comes back through the main looper, which Robolectric only runs when idled.
            repeat(100) {
                if (iconDrawn("Camera")) return@repeat
                Thread.sleep(20)
                shadowOf(Looper.getMainLooper()).idle()
                compose.waitForIdle()
            }
            assertTrue(iconDrawn("Camera"))
            assertTrue(iconDrawn("Clock"))
            assertEquals(listOf(camera.packageName), synchronized(asked) { asked.toList() })
        } finally {
            release.countDown()
        }
    }

    private fun doubleTapEmptyArea() = compose.onRoot().performTouchInput { doubleClick(Offset(width / 2f, height * 0.9f)) }

    @Test
    fun doubleTapOnEmptyHomeRunsItsAction() {
        settings = LauncherSettings().setDoubleTap(HOME_ID, GestureAction.Notifications)
        setLauncher(pinned = listOf(camera))
        doubleTapEmptyArea()

        assertEquals(listOf(false), shades)
        menu().assertDoesNotExist()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun doubleTapOnEmptyAppsDrawerOpensItsAppAndGoesHome() {
        settings = LauncherSettings().setDoubleTap("apps", GestureAction.OpenApp(clock.key))
        setLauncher()
        openDrawer()
        doubleTapEmptyArea()

        assertEquals(listOf(clock), launched)
        assertDrawerClosed()
    }

    @Test
    fun tapOnAPinnedAppLaunchesWithoutWaitingForADoubleTap() {
        settings = LauncherSettings().setDoubleTap(HOME_ID, GestureAction.Notifications)
        setLauncher(pinned = listOf(camera, maps))
        val timeout = compose.onRoot().fetchSemanticsNode().layoutInfo.viewConfiguration.doubleTapTimeoutMillis
        compose.mainClock.autoAdvance = false
        val start = compose.mainClock.currentTime
        compose.onNodeWithText("Maps").performTouchInput { click() }
        compose.mainClock.advanceTimeByFrame()

        assertTrue("took ${compose.mainClock.currentTime - start}ms", compose.mainClock.currentTime - start < timeout)
        assertEquals(listOf(maps), launched)
        assertEquals(emptyList<Boolean>(), shades)
    }

    @Test
    fun doubleTapOnAPinnedAppDoesntRunTheAction() {
        settings = LauncherSettings().setDoubleTap(HOME_ID, GestureAction.Notifications)
        setLauncher(pinned = listOf(camera, maps))
        compose.onNodeWithText("Maps").performTouchInput { doubleClick() }

        assertEquals(emptyList<Boolean>(), shades)
        assertEquals(listOf(maps, maps), launched)
    }

    @Test
    fun doubleTapOnAWidgetDoesntRunTheAction() {
        homeWith(widget(7, 2, 2), Section.App(camera.key))
        settings = settings.setDoubleTap(HOME_ID, GestureAction.Notifications)
        compose.onNodeWithTag("widget:7").performTouchInput { doubleClick() }

        assertEquals(emptyList<Boolean>(), shades)
        doubleTapEmptyArea()
        assertEquals(listOf(false), shades)
    }

    @Test
    fun noDoubleTapActionWhileEditing() {
        settings = LauncherSettings().setDoubleTap(HOME_ID, GestureAction.Notifications).setDoubleTap("apps", GestureAction.QuickSettings)
        setLauncher(pinned = listOf(camera))
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        doubleTapEmptyArea()
        compose.onNodeWithText("Editing layout").performTouchInput { doubleClick() }

        assertEditingIn(HomeTag, "Home")
        assertEquals(emptyList<Boolean>(), shades)
    }

    private val twoFingerSwipes = listOf(Gesture.TwoFingerUp, Gesture.TwoFingerDown, Gesture.TwoFingerLeft, Gesture.TwoFingerRight)

    /** Two fingers [span] px apart side by side, their middle at [middle] (px; the screen's by default). */
    private fun sideBySide(span: Float = 200f, middle: Offset? = null): Pair<Offset, Offset> {
        val at = middle ?: screenPx() / 2f
        return Pair(at - Offset(span / 2f, 0f), at + Offset(span / 2f, 0f))
    }

    /** [fingers] moved by [by] px. */
    private fun Pair<Offset, Offset>.movedBy(by: Offset) = Pair(first + by, second + by)

    /** How far a two-finger swipe toward [gesture]'s direction moves, in px. */
    private fun towards(gesture: Gesture, by: Float = 300f) = when (gesture.slide) {
        Gesture.SwipeUp -> Offset(0f, -by)
        Gesture.SwipeDown -> Offset(0f, by)
        Gesture.SwipeLeft -> Offset(-by, 0f)
        else -> Offset(by, 0f)
    }

    /** Puts two fingers down at [from] (px), the first first, and moves them together in steps to [to], not lifting them. */
    private fun twoFingersTo(from: Pair<Offset, Offset>, to: Pair<Offset, Offset>) = window().performTouchInput {
        down(0, from.first)
        down(1, from.second)
        for (step in 1..10) {
            updatePointerTo(0, lerp(from.first, to.first, step / 10f))
            updatePointerTo(1, lerp(from.second, to.second, step / 10f))
            move()
        }
    }

    private fun liftTwoFingers() = window().performTouchInput {
        up(0)
        up(1)
    }

    /** Two fingers going down at [from] (px), moving together to [to] and lifting there. */
    private fun twoFingers(from: Pair<Offset, Offset>, to: Pair<Offset, Offset>) {
        twoFingersTo(from, to)
        liftTwoFingers()
    }

    @Test
    fun twoFingerSwipesOpenTheirDrawersWhenTheFingersLift() {
        // Home's one-finger swipes as by default (up to Apps); each two-finger one to the drawer of [appOn]'s app.
        settings = LauncherSettings(
            drawers = listOf(DEFAULT_HOME.copy(gestures = DEFAULT_HOME.gestures + twoFingerSwipes.associateWith { it.name }), DEFAULT_DRAWER) +
                twoFingerSwipes.map {
                    DrawerConfig(it.name, it.name, mapOf(it.opposite to HOME_ID), DrawerBackground.Theme, stacked(Section.App(appOn.getValue(it.slide).key)))
                },
        )
        setLauncher()
        for (gesture in twoFingerSwipes) {
            twoFingersTo(sideBySide(), sideBySide().movedBy(towards(gesture)))
            // No drawer follows the fingers.
            drawer().assertDoesNotExist()
            compose.onNodeWithTag(HomeTag).assertIsDisplayed()
            liftTwoFingers()

            compose.onNodeWithText(appOn.getValue(gesture.slide).label).assertIsDisplayed()
            compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()
            search().assertDoesNotExist()
            back()
            compose.onNodeWithTag(HomeTag).assertIsDisplayed()
        }
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun aTwoFingerSwipeUpOpensItsDrawerAndNotTheOneFingerOnes() {
        settings = withDrawerOn(Gesture.TwoFingerUp)
        setLauncher()
        twoFingers(sideBySide(), sideBySide().movedBy(towards(Gesture.TwoFingerUp)))

        assertGridOnlyDrawerOpen()
    }

    @Test
    fun aOneFingerSwipeStillDoesItsOwnBesideATwoFingerOne() {
        settings = withDrawerOn(Gesture.TwoFingerUp)
        setLauncher()
        swipe(Gesture.SwipeUp)

        search().assertIsDisplayed()
    }

    @Test
    fun withoutTwoFingerGesturesATwoFingerSwipeUpSwipesUpAsOneFingerDoes() {
        setLauncher()
        twoFingers(sideBySide(), sideBySide().movedBy(towards(Gesture.TwoFingerUp)))

        search().assertIsDisplayed()
    }

    @Test
    fun pinchingInRunsItsActionAndOutOpensItsDrawer() {
        settings = homeAction(Gesture.PinchIn, GestureAction.QuickSettings).setGesture(HOME_ID, Gesture.PinchOut, "apps")
        setLauncher()
        // Within the screen's 320 px.
        twoFingers(sideBySide(300f), sideBySide(150f))

        assertEquals(listOf(true), shades)
        drawer().assertDoesNotExist()

        twoFingers(sideBySide(200f), sideBySide(300f))
        search().assertIsDisplayed()
        assertEquals(listOf(true), shades)
    }

    @Test
    fun aTwoFingerGestureOnADrawerRunsThatDrawersOwn() {
        settings = LauncherSettings().setGestureAction("apps", Gesture.TwoFingerLeft, GestureAction.QuickSettings)
        setLauncher()
        openDrawer()
        twoFingers(sideBySide(), sideBySide().movedBy(towards(Gesture.TwoFingerLeft)))

        assertEquals(listOf(true), shades)
        search().assertIsDisplayed()
    }

    @Test
    fun aSecondFingerSendsBackTheDrawerTheFirstWasDraggingIn() {
        settings = homeAction(Gesture.PinchIn, GestureAction.Notifications)
        setLauncher()
        val from = Offset(screenPx().x / 2f, screenPx().y * 0.8f)
        val to = Offset(from.x, screenPx().y * 0.3f)
        // Half the screen up: past a third, so letting go would open Apps.
        window().performTouchInput {
            down(0, from)
            for (step in 1..10) moveTo(0, lerp(from, to, step / 10f))
        }
        search().assertIsDisplayed()
        val pulledTo = drawer().getBoundsInRoot().top
        compose.mainClock.autoAdvance = false
        window().performTouchInput {
            down(1, to - Offset(100f, 0f))
            up(0)
            up(1)
        }
        // On its way back down, not on up.
        frames(3)
        assertTrue(drawer().getBoundsInRoot().top > pulledTo)
        compose.mainClock.autoAdvance = true

        drawer().assertDoesNotExist()
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
        assertEquals(emptyList<Boolean>(), shades)
    }

    @Test
    fun aSecondFingerRightAfterADragsMovesSendsTheDrawerBackToo() {
        settings = homeAction(Gesture.PinchIn, GestureAction.Notifications)
        setLauncher()
        val from = Offset(screenPx().x / 2f, screenPx().y * 0.8f)
        val to = Offset(from.x, screenPx().y * 0.3f)
        // The moves and the second finger at once, before the drawer has taken in the drag.
        window().performTouchInput {
            down(0, from)
            for (step in 1..10) moveTo(0, lerp(from, to, step / 10f))
            down(1, to - Offset(100f, 0f))
            up(0)
            up(1)
        }

        drawer().assertDoesNotExist()
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
    }

    @Test
    fun aDragASecondFingerCancelledIsNotTheFirstOfASwipeTwice() {
        settings = withDrawerOn(Gesture.SwipeTwiceLeft).setGestureAction(HOME_ID, Gesture.PinchIn, GestureAction.Notifications)
        setLauncher()
        val from = screenPx() / 2f + Offset(100f, 0f)
        window().performTouchInput {
            down(0, from)
            for (step in 1..10) moveTo(0, from - Offset(20f * step, 0f))
            down(1, from + Offset(0f, 100f))
            up(0)
            up(1)
        }
        swipe(Gesture.SwipeLeft)
        drawer().assertDoesNotExist()
        // Nor does a swipe left with a two-finger touch between it and the last.
        twoFingers(sideBySide(), sideBySide())
        swipe(Gesture.SwipeLeft)
        drawer().assertDoesNotExist()

        swipe(Gesture.SwipeLeft)
        assertGridOnlyDrawerOpen()
        assertEquals(emptyList<Boolean>(), shades)
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun aTwoFingerGestureWithAFingerOnAWidgetDoesNothingAndTheWidgetLosesTheTouch() {
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addBoundWidget(7, widgetInfo("com.example", "Clock"))
        TouchyWidgetView.made.clear()
        val host = LauncherWidgetHost(compose.activity)
        settings = LauncherSettings(drawers = listOf(DEFAULT_HOME.copy(items = stacked(widget(7, 4))), DEFAULT_DRAWER))
            .setGestureAction(HOME_ID, Gesture.TwoFingerUp, GestureAction.Notifications)
        compose.setContent {
            CompositionLocalProvider(LocalWidgetHost provides host) {
                LauncherTheme {
                    LauncherContent(apps, onLaunch = { launched += it }, homePresses = 0, settings = settings, onShade = { shades += it })
                }
            }
        }
        val onWidget = compose.onNodeWithTag("widget:7").fetchSemanticsNode().boundsInRoot.let { Offset(it.center.x, it.bottom - 20f) }
        val empty = Offset(screenPx().x / 2f, screenPx().y * 0.8f)
        val up = towards(Gesture.TwoFingerUp)
        val touchy = TouchyWidgetView.made.getValue(7)

        twoFingers(Pair(onWidget, empty), Pair(onWidget + up, empty + up))
        // The widget got the first finger, then lost it to the second.
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), touchy.actions)
        touchy.actions.clear()
        twoFingers(Pair(empty, onWidget), Pair(empty + up, onWidget + up))
        assertEquals(emptyList<Int>(), touchy.actions)
        assertEquals(emptyList<Boolean>(), shades)
        drawer().assertDoesNotExist()

        twoFingers(sideBySide(middle = empty), sideBySide(middle = empty).movedBy(up))
        assertEquals(listOf(false), shades)
    }

    @Test
    fun aTwoFingerTouchOnAppsLaunchesNothingAndOpensNoMenu() {
        settings = homeAction(Gesture.TwoFingerUp, GestureAction.Notifications)
        setLauncher(pinned = listOf(camera, maps))
        val fingers = Pair(iconOf("Camera"), iconOf("Maps"))
        // A tap with both.
        twoFingers(fingers, fingers)
        // Both held as a long press would be.
        window().performTouchInput {
            down(0, fingers.first)
            down(1, fingers.second)
        }
        compose.mainClock.advanceTimeBy(longPressMillis + 100)
        liftTwoFingers()

        assertEquals(emptyList<AppEntry>(), launched)
        compose.onNodeWithText("Add to…").assertDoesNotExist()
        menu().assertDoesNotExist()
        drawer().assertDoesNotExist()
        assertEquals(emptyList<Boolean>(), shades)
    }

    @Test
    fun aFingerJoiningATwoFingerTouchLaunchesNothing() {
        settings = homeAction(Gesture.TwoFingerUp, GestureAction.Notifications)
        setLauncher(pinned = listOf(camera, maps))
        val (a, b) = sideBySide(middle = Offset(screenPx().x / 2f, screenPx().y * 0.8f))
        // A third finger taps Maps while two are down, then Camera after one of them lifted.
        window().performTouchInput {
            down(0, a)
            down(1, b)
            down(2, iconOf("Maps"))
            up(2)
            up(0)
            down(2, iconOf("Camera"))
            up(2)
            up(1)
        }

        assertEquals(emptyList<AppEntry>(), launched)
        assertEquals(emptyList<Boolean>(), shades)
    }

    @Test
    fun homeEditGridStartsRightUnderTheTopBar() {
        setLauncher(pinned = listOf(camera))
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()

        val bar = compose.onNodeWithText("Done").getBoundsInRoot()
        val first = compose.onNodeWithTag(editItemTag(0)).getBoundsInRoot()
        assertTrue("first item at ${first.top}, bar ends at ${bar.bottom}", first.top - bar.bottom < 24.dp)
    }

    @Test
    fun noHomeMenuWhileEditingHome() {
        setLauncher()
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        longPressEmptyArea()

        menu().assertDoesNotExist()
        assertEditingIn(HomeTag, "Home")
    }

    /** Stands for the add flow: records what is started; [added] stands for what it finished. */
    private class FakeAdder : WidgetAdder {
        val started = mutableListOf<Triple<String, Int, Int?>>()
        override val added = mutableStateListOf<AddedWidget>()

        override fun add(drawerId: String, provider: AppWidgetProviderInfo, rows: Int, cols: Int?) {
            started += Triple(drawerId, rows, cols)
        }

        override fun placed(widget: AddedWidget) {
            added.remove(widget)
        }
    }

    private fun setLauncher(adder: WidgetAdder) {
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalWidgetAdder provides adder) {
                    LauncherContent(apps, onLaunch = {}, homePresses = homePresses, settings = settings, onSettingsChange = { settings = it })
                }
            }
        }
    }

    private fun itemsOf(id: String) = settings.drawers.first { it.id == id }.items

    @Test
    fun addWidgetInHomeEditModeStartsTheFlowForHomeAndStaysInEditMode() {
        // 150 x 110 dp: 10 by 7 units of 16 dp.
        val clock = widgetInfo("com.example", "Clock", minWidth = 150)
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addInstalledProvidersForProfile(Process.myUserHandle(), clock)
        val adder = FakeAdder()
        setLauncher(adder)
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        compose.onNodeWithContentDescription("Add widget").performClick()
        compose.onNodeWithText("Widgets").assertIsDisplayed()
        compose.onNodeWithText("Clock").performClick()

        assertEquals(listOf(Triple(HOME_ID, 7, 10)), adder.started)
        compose.onNodeWithText("Widgets").assertDoesNotExist()
        assertEditingIn(HomeTag, "Home")
    }

    @Test
    fun backFromThePickerReturnsToEditMode() {
        setLauncher(FakeAdder())
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        compose.onNodeWithContentDescription("Add widget").performClick()
        compose.onNodeWithText("No widgets available").assertIsDisplayed()
        back()

        assertEditingIn(HomeTag, "Home")
    }

    /**
     * Edits drawer [drawerId], has the add flow finish a widget for it, and checks it lands in the edit, selected, and is
     * saved by Done in the first free [cell].
     */
    private fun finishWidgetWhileEditing(drawerId: String, cell: Cell) {
        // Apps without All apps, which would fill it.
        settings = defaultSettings(screen).pinApp(HOME_ID, camera.key, screen)!!.removeSection("apps", 1)
        val before = itemsOf(drawerId)
        val adder = FakeAdder()
        setLauncher(adder)
        if (drawerId != HOME_ID) openDrawer()
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        compose.runOnUiThread { adder.added += AddedWidget(drawerId, Section.Widget(9), 6, 12) }
        compose.waitForIdle()

        assertEquals(emptyList<AddedWidget>(), adder.added)
        // In the edit, not yet saved, and selected: its size caption shows.
        assertEquals(before, itemsOf(drawerId))
        compose.onNode(hasText("12 × 6") and hasAnyAncestor(hasTestTag(SizeCaptionTag))).assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        assertEquals(before + GridItem(Section.Widget(9), cell.column, cell.row, 12, 6), itemsOf(drawerId))
    }

    // Beside Camera, 6 units wide, on the rows it starts.
    @Test
    fun finishedWidgetLandsSelectedAtTheEndOfEditedHome() = finishWidgetWhileEditing(HOME_ID, Cell(6, 0))

    // Below Search, 4 units tall.
    @Test
    fun finishedWidgetLandsSelectedAtTheEndOfEditedAppsDrawer() = finishWidgetWhileEditing("apps", Cell(0, 4))

    @Test
    fun finishedWidgetBelowTheFoldIsScrolledIntoView() {
        settings = settings.copy(drawers = listOf(DEFAULT_HOME.copy(items = stacked(listOf(widget(1, 24), widget(2, 24)))), DEFAULT_DRAWER))
        val adder = FakeAdder()
        setLauncher(adder)
        // Home is all widgets, so it is edited from a widget's menu.
        compose.onNodeWithTag("widget:1").performTouchInput { longClick() }
        compose.onNodeWithText("Resize").performClick()
        compose.runOnUiThread { adder.added += AddedWidget(HOME_ID, Section.Widget(9), 4, 12) }
        compose.waitForIdle()

        // 48 unit rows of widgets above it.
        compose.onNode(hasText("12 × 4") and hasAnyAncestor(hasTestTag(SizeCaptionTag))).assertIsDisplayed()
    }

    @Test
    fun finishedWidgetForADrawerNotBeingEditedGoesStraightIntoTheSettings() {
        settings = settings.removeSection("apps", 1)
        val search = DEFAULT_DRAWER.items.first()
        val adder = FakeAdder()
        adder.added += AddedWidget("apps", Section.Widget(7), 2, null)
        setLauncher(adder)
        compose.waitForIdle()
        // The full width: the 320 dp screen's 19 units, below Search's 4.
        val seven = GridItem(Section.Widget(7), 0, 4, 19, 2)
        assertEquals(listOf(search, seven), itemsOf("apps"))

        // While Home is edited, a widget for Apps still goes to Apps, and Home's edit keeps its own items.
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        compose.runOnUiThread { adder.added += AddedWidget("apps", Section.Widget(8), 1, 2) }
        compose.waitForIdle()
        assertEquals(listOf(search, seven, GridItem(Section.Widget(8), 0, 6, 2, 1)), itemsOf("apps"))
        compose.onNodeWithText("Done").performClick()
        assertEquals(emptyList<GridItem>(), itemsOf(HOME_ID))
        assertEquals(emptyList<AddedWidget>(), adder.added)
    }

    @Test
    fun pinnedAppsFillHomeThreeToARow() {
        // 19 units across, Medium apps 6 wide.
        setLauncher(pinned = apps + AppEntry("Notes", "notes", "notes.Main") + AppEntry("Photos", "photos", "photos.Main"))
        val first = compose.onNodeWithText("Calendar").getBoundsInRoot()
        val third = compose.onNodeWithText("Clock").getBoundsInRoot()
        val fourth = compose.onNodeWithText("Maps").getBoundsInRoot()

        assertEquals(first.top, third.top)
        assertTrue(fourth.top > first.top)
        assertEquals(first.left, fourth.left)
    }

    @Test
    fun drawerListsItsAppsThreeToARow() {
        setLauncher()
        openDrawer()
        val first = compose.onNodeWithText("Calendar").getBoundsInRoot()
        val fourth = compose.onNodeWithText("Maps").getBoundsInRoot()

        assertTrue(fourth.top > first.top)
        assertEquals(first.left, fourth.left)
    }

    @Test
    fun labelsOffHidesTextKeepsDescription() {
        settings = LauncherSettings().withGrid(DrawerGrid(showLabels = false))
        setLauncher(pinned = listOf(camera))

        compose.onNodeWithText("Camera").assertDoesNotExist()
        compose.onNodeWithContentDescription("Camera").performClick()
        assertEquals(listOf(camera), launched)
    }

    /** The app shown by the drawer each gesture leads to from [homeWithTouchyWidget]. */
    private val appOn = swipes.zip(apps).toMap()

    /**
     * Home holding only widget 7, whose view takes every touch it gets, and a drawer on each side, holding the app
     * [appOn] gives for its gesture, the Up one also widget 8, which does the same.
     */
    private fun homeWithTouchyWidget() {
        val info = widgetInfo("com.example", "Clock")
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addBoundWidget(7, info)
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addBoundWidget(8, info)
        TouchyWidgetView.made.clear()
        val host = LauncherWidgetHost(compose.activity)
        settings = LauncherSettings(
            drawers = listOf(
                DEFAULT_HOME.copy(gestures = swipes.associateWith { it.name }, items = stacked(widget(7, 4))),
            ) + swipes.map {
                val widget = if (it == Gesture.SwipeUp) listOf(widget(8, 4)) else emptyList()
                DrawerConfig(it.name, it.name, mapOf(it.opposite to HOME_ID), DrawerBackground.Theme, stacked(Section.App(appOn.getValue(it).key), widget))
            },
        )
        compose.setContent {
            CompositionLocalProvider(LocalWidgetHost provides host) {
                LauncherTheme {
                    LauncherContent(apps, onLaunch = { launched += it }, homePresses = homePresses, settings = settings, onSettingsChange = { settings = it }, onOpenSettings = { settingsPages += it })
                }
            }
        }
        compose.waitForIdle()
        assertEquals(setOf(7), TouchyWidgetView.made.keys)
    }

    private val touchy get() = TouchyWidgetView.made.getValue(7)

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun swipeStartingOnTouchTakingWidgetLeadsToItsDrawer() {
        homeWithTouchyWidget()
        for (gesture in swipes) {
            touchy.actions.clear()
            compose.onNodeWithTag("widget:7").performTouchInput {
                val step = 300f
                when (gesture) {
                    Gesture.SwipeUp -> swipe(center, center + Offset(0f, -step))
                    Gesture.SwipeDown -> swipe(center, center + Offset(0f, step))
                    Gesture.SwipeLeft -> swipe(center, center + Offset(-step, 0f))
                    else -> swipe(center, center + Offset(step, 0f))
                }
            }

            compose.onNodeWithText(appOn.getValue(gesture).label).assertIsDisplayed()
            compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()
            // The widget got the press, then lost it to the swipe rather than taking it as a tap.
            assertEquals("$gesture", MotionEvent.ACTION_DOWN, touchy.actions.first())
            assertEquals("$gesture", MotionEvent.ACTION_CANCEL, touchy.actions.last())
            back()
            compose.onNodeWithTag("widget:7").assertIsDisplayed()
        }
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun swipeStartingOnTouchTakingWidgetInDrawerLeadsHome() {
        homeWithTouchyWidget()
        swipe(Gesture.SwipeUp)
        compose.onNodeWithTag("widget:8").assertIsDisplayed().performTouchInput { swipe(center, center + Offset(0f, 300f)) }
        val inDrawer = TouchyWidgetView.made.getValue(8)

        compose.onNodeWithTag("widget:7").assertIsDisplayed()
        drawer().assertDoesNotExist()
        assertEquals(MotionEvent.ACTION_DOWN, inDrawer.actions.first())
        assertEquals(MotionEvent.ACTION_CANCEL, inDrawer.actions.last())
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun tapOnTouchTakingWidgetReachesIt() {
        homeWithTouchyWidget()
        compose.onNodeWithTag("widget:7").performTouchInput { click() }

        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), touchy.actions)
        compose.onNodeWithTag("widget:7").assertIsDisplayed()
        drawer().assertDoesNotExist()
        widgetMenu().assertDoesNotExist()
    }

    private fun longPressWidget(id: Int) = compose.onNodeWithTag("widget:$id").performTouchInput { longClick() }

    private fun widgetMenu() = compose.onNodeWithTag(WidgetMenuTag)

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun longPressOnTouchTakingWidgetOpensItsMenuInsteadOfATap() {
        homeWithTouchyWidget()
        longPressWidget(7)

        widgetMenu().assertIsDisplayed()
        compose.onNodeWithText("Remove").assertIsDisplayed()
        compose.onNodeWithText("Resize").assertIsDisplayed()
        menu().assertDoesNotExist()
        drawer().assertDoesNotExist()
        // The widget got the press, then lost it to the menu rather than taking it as a tap.
        assertEquals(MotionEvent.ACTION_DOWN, touchy.actions.first())
        assertEquals(MotionEvent.ACTION_CANCEL, touchy.actions.last())
        assertFalse(MotionEvent.ACTION_UP in touchy.actions)
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun slowSwipeStartingOnTouchTakingWidgetStillLeadsToItsDrawer() {
        homeWithTouchyWidget()
        compose.onNodeWithTag("widget:7").performTouchInput { swipe(center, center + Offset(0f, -400f), durationMillis = 2000) }

        compose.onNodeWithText(appOn.getValue(Gesture.SwipeUp).label).assertIsDisplayed()
        widgetMenu().assertDoesNotExist()
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun widgetMenuRemoveTakesTheWidgetOffHome() {
        homeWithTouchyWidget()
        longPressWidget(7)
        compose.onNodeWithText("Remove").performClick()

        widgetMenu().assertDoesNotExist()
        compose.onNodeWithTag("widget:7").assertDoesNotExist()
        assertEquals(emptyList<GridItem>(), itemsOf(HOME_ID))
        compose.onNodeWithTag(EditLayoutTag).assertDoesNotExist()
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun widgetMenuResizeEditsHomeWithTheWidgetSelected() {
        homeWithTouchyWidget()
        longPressWidget(7)
        compose.onNodeWithText("Resize").performClick()

        widgetMenu().assertDoesNotExist()
        assertEditingIn(HomeTag, "Home")
        compose.onNodeWithTag(SizeCaptionTag).assertIsDisplayed()
        assertEquals(stacked(widget(7, 4)), itemsOf(HOME_ID))
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun widgetMenuInADrawerResizesAndRemovesInThatDrawer() {
        homeWithTouchyWidget()
        swipe(Gesture.SwipeUp)
        longPressWidget(8)

        widgetMenu().assertIsDisplayed()
        menu().assertDoesNotExist()
        compose.onNodeWithText("Resize").performClick()
        assertEditingIn(DrawerTag, Gesture.SwipeUp.name)
        compose.onNodeWithTag(SizeCaptionTag).assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()

        longPressWidget(8)
        compose.onNodeWithText("Remove").performClick()
        compose.onNodeWithTag("widget:8").assertDoesNotExist()
        assertEquals(stacked(Section.App(appOn.getValue(Gesture.SwipeUp).key)), itemsOf(Gesture.SwipeUp.name))
        assertEquals(stacked(widget(7, 4)), itemsOf(HOME_ID))
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun widgetMenuAppearanceOnHomeOpensTheWidgetsPage() {
        homeWithTouchyWidget()
        longPressWidget(7)
        compose.onNodeWithText("Appearance").performClick()

        widgetMenu().assertDoesNotExist()
        assertEquals(listOf<String?>(widgetPage(7)), settingsPages)
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun widgetMenuAppearanceInADrawerOpensTheWidgetsPage() {
        homeWithTouchyWidget()
        swipe(Gesture.SwipeUp)
        longPressWidget(8)
        compose.onNodeWithText("Appearance").performClick()

        widgetMenu().assertDoesNotExist()
        assertEquals(listOf<String?>(widgetPage(8)), settingsPages)
    }

    @Test
    fun longPressOnWidgetThatTakesNoTouchOpensOnlyItsMenu() {
        homeWith(widget(7, 2), Section.App(camera.key))
        longPressWidget(7)

        widgetMenu().assertIsDisplayed()
        menu().assertDoesNotExist()
        compose.onNodeWithText("Remove").performClick()

        // The drawer's own menu still opens from an empty spot afterwards.
        longPressEmptyArea()
        menu().assertIsDisplayed()
        widgetMenu().assertDoesNotExist()
    }

    @Test
    fun eachOpeningOfADrawerSelectsItsFirstTabAgain() {
        val slack = AppEntry("Slack", "slack", "slack.Main", profile = 10)
        settings = LauncherSettings().setBoxTabs(ALL_APPS_BOX_ID, true).let { s ->
            s.copy(
                drawers = s.drawers.map { d ->
                    if (d.id != "apps") d else d.copy(items = listOf(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 19, 30)))
                },
            )
        }
        setLauncher(entries = apps + slack, workProfile = WorkProfileState(exists = true, paused = false))
        openDrawer()
        val work = compose.onNode(hasText("Work") and hasAnyAncestor(hasTestTag(TabsTag)))
        val personal = compose.onNode(hasText("Personal") and hasAnyAncestor(hasTestTag(TabsTag)))
        personal.assertIsSelected()
        work.performClick().assertIsSelected()
        compose.onNodeWithText("Slack").assertIsDisplayed()

        back()
        assertDrawerClosed()
        openDrawer()
        personal.assertIsSelected()
        work.assertIsNotSelected()
        compose.onNodeWithText("Slack").assertDoesNotExist()
        compose.onNodeWithText("Maps").assertIsDisplayed()
    }

    @Test
    fun homesTabsGoBackToTheFirstAfterAMoveAway() {
        val slack = AppEntry("Slack", "slack", "slack.Main", profile = 10)
        // Home stays drawn under the other drawers, so its box keeps its state unless the move resets it.
        settings = LauncherSettings().setBoxTabs(ALL_APPS_BOX_ID, true).let { s ->
            s.copy(drawers = s.drawers.map { d -> if (d.id != HOME_ID) d else d.copy(items = listOf(GridItem(ALL_APPS_ITEM, 0, 0, 19, 18))) })
        }
        setLauncher(entries = apps + slack, workProfile = WorkProfileState(exists = true, paused = false))
        val work = compose.onNode(hasText("Work") and hasAnyAncestor(hasTestTag(TabsTag)))
        val personal = compose.onNode(hasText("Personal") and hasAnyAncestor(hasTestTag(TabsTag)))
        work.performClick().assertIsSelected()
        compose.onNodeWithText("Slack").assertIsDisplayed()

        openDrawer()
        back()
        assertDrawerClosed()
        personal.assertIsSelected()
        work.assertIsNotSelected()
        compose.onNodeWithText("Slack").assertDoesNotExist()
    }

    /** [pkg]'s launcher activity, labelled [label], installed in the launcher's own profile. */
    private fun installApp(pkg: String, label: String) {
        val context = compose.activity
        val info = ActivityInfo().apply {
            packageName = pkg
            name = "$pkg.Main"
            nonLocalizedLabel = label
            applicationInfo = ApplicationInfo().apply { packageName = pkg }
        }
        val user = Process.myUserHandle()
        val internalClass = Class.forName("android.content.pm.LauncherActivityInfoInternal")
        val internal = ReflectionHelpers.callConstructor(
            internalClass,
            ReflectionHelpers.ClassParameter.from(ActivityInfo::class.java, info),
            ReflectionHelpers.ClassParameter(Class.forName("android.content.pm.IncrementalStatesInfo"), null),
            ReflectionHelpers.ClassParameter.from(UserHandle::class.java, user),
        )
        val activity = ReflectionHelpers.callConstructor(
            LauncherActivityInfo::class.java,
            ReflectionHelpers.ClassParameter.from(Context::class.java, context),
            ReflectionHelpers.ClassParameter(internalClass, internal),
        )
        shadowOf(context.getSystemService(LauncherApps::class.java)).addActivity(user, activity)
    }

    private val browserSite = Section.Shortcut("com.example.browser", "site-docs", "Docs")

    /** [HomeScreen] over the saved [saved] settings, with Browser installed so its shortcut is shown. */
    private fun setHomeScreen(saved: LauncherSettings = defaultSettings(screen)): SettingsStore {
        installApp("com.example.browser", "Browser")
        val store = SettingsStore.from(compose.activity)
        store.save(saved)
        compose.setContent { LauncherTheme { HomeScreen() } }
        compose.waitForIdle()
        return store
    }

    @Test
    fun homeScreenPrefetchesEachShownAppAtEachDrawersIconSize() {
        val rendered = mutableListOf<AppIconKey>()
        appIconPrefetcher = { _, _ ->
            val render: (AppIconKey) -> Bitmap? = { key ->
                synchronized(rendered) { rendered += key }
                Bitmap.createBitmap(key.sizePx, key.sizePx, Bitmap.Config.ARGB_8888)
            }
            render
        }
        setHomeScreen(defaultSettings(screen).setGrid("apps", DrawerGrid(iconSize = IconSize.Large)))
        val px = { size: IconSize -> with(compose.density) { size.dp.dp.roundToPx() } }
        val expected = listOf(IconSize.Medium, IconSize.Large).map { "com.example.browser" to px(it) }.sortedBy { it.second }
        repeat(100) {
            if (synchronized(rendered) { rendered.size } >= expected.size) return@repeat
            Thread.sleep(20)
            compose.waitForIdle()
        }
        assertEquals(expected, synchronized(rendered) { rendered.map { it.packageName to it.sizePx }.sortedBy { it.second } })
        for (key in synchronized(rendered) { rendered.toList() }) assertEquals(key.sizePx, AppIconCache[key]?.width)
    }

    @Test
    fun packageCallbackBumpsOnlyThatPackagesIconVersion() {
        setHomeScreen()
        shadowOf(compose.activity.getSystemService(LauncherApps::class.java)).notifyPackageAdded("com.example.other")
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
        assertEquals(1, AppIconVersions["com.example.other"])
        assertEquals(0, AppIconVersions["com.example.browser"])
    }

    private val browserKey = "com.example.browser/com.example.browser.Main"

    private fun launchedKeys() = LaunchHistory.from(compose.activity).read(System.currentTimeMillis()).lastUsed.keys

    @Test
    fun launchingAnAppFromADrawerRecordsIt() {
        setHomeScreen()
        assertEquals(emptySet<String>(), launchedKeys())

        openDrawer()
        compose.onNodeWithText("Browser").performClick()
        compose.waitForIdle()

        assertEquals(setOf(browserKey), launchedKeys())
        assertEquals(1, LaunchHistory.from(compose.activity).read(System.currentTimeMillis()).opens[browserKey])
    }

    @Test
    fun aGesturesOpenAppRecordsTheLaunch() {
        setHomeScreen(defaultSettings(screen).setGestureAction(HOME_ID, Gesture.SwipeRight, GestureAction.OpenApp(browserKey)))
        // The apps load on a background thread; a swipe before they are there finds no app to open.
        repeat(100) {
            if (launchedKeys().isNotEmpty()) return@repeat
            compose.onRoot().performTouchInput { swipeRight() }
            compose.waitForIdle()
            Thread.sleep(20)
        }

        assertEquals(setOf(browserKey), launchedKeys())
    }

    @Test
    fun homeScreenShowsShortcutSavedFromOutside() {
        val store = setHomeScreen()
        compose.onNodeWithText("Docs").assertDoesNotExist()

        // As the pin dialog saves it, over the launcher.
        store.save(store.load(screen).addShortcut(HOME_ID, browserSite, screen)!!)
        compose.waitForIdle()

        compose.onNodeWithText("Docs").assertIsDisplayed()
    }

    @Test
    fun shortcutSavedFromOutsideDuringHomeEditIsKeptByDone() {
        val store = setHomeScreen()
        compose.onRoot().performTouchInput { longClick(Offset(width / 2f, height * 0.9f)) }
        compose.onNodeWithText("Edit layout").performClick()
        compose.onNodeWithText("Editing layout", substring = true).assertIsDisplayed()

        store.save(store.load(screen).addShortcut(HOME_ID, browserSite, screen)!!)
        compose.waitForIdle()
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()

        assertEquals(listOf(browserSite), store.load(screen).drawers.first { it.id == HOME_ID }.items.map { it.section })
        compose.onNodeWithText("Docs").assertIsDisplayed()
    }

    @Test
    fun saveFromOutsideToAnotherDrawerLeavesHomeEditAlone() {
        val store = setHomeScreen()
        compose.onRoot().performTouchInput { longClick(Offset(width / 2f, height * 0.9f)) }
        compose.onNodeWithText("Edit layout").performClick()

        val withApps = store.load(screen).removeSection("apps", 1).addShortcut("apps", browserSite, screen)!!
        store.save(withApps)
        compose.waitForIdle()
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()

        assertEquals(withApps, store.load(screen))
    }

    /** A free-grid box of a group of [apps] (Camera and Maps) docked at [edge] on drawers [on], one row tall, added to [base]. */
    private fun withDock(edge: DockEdge, vararg on: String, apps: List<AppEntry> = listOf(camera, maps), base: LauncherSettings = settings): LauncherSettings {
        val group = AppGroup("dockGroup", "Dock", apps.map { it.key })
        return base.copy(
            groups = base.groups + group,
            appBoxes = base.appBoxes + AppBox("dock", "Dock", AppBoxKind.FreeGrid(group.id, emptyMap()), dock = edge, rows = 1, dockOn = on.toList()),
        )
    }

    private fun dock() = compose.onNodeWithTag(dockedBoxTag("dock"))

    /** App [label] in the dock, while it takes part in accessibility. */
    private fun inDock(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag(dockedBoxTag("dock"))))

    /** Tells the launcher a keyboard [heightPx] tall covers the bottom of the window, or none for 0; Robolectric has none of its own. */
    private fun keyboard(heightPx: Int) = compose.runOnUiThread {
        val composeView = (compose.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0)
        val ime = WindowInsetsCompat.Type.ime()
        val insets = WindowInsetsCompat.Builder().setInsets(ime, Insets.of(0, 0, 0, heightPx)).setVisible(ime, heightPx > 0).build()
        ViewCompat.dispatchApplyWindowInsets(composeView, insets)
    }

    @Test
    fun aSettledKeyboardsHeightIsSaved() {
        setLauncher()
        val saved = { KeyboardHeight.from(compose.activity).heightFor(Configuration.ORIENTATION_PORTRAIT, 1000) }
        assertEquals("40% of the window before any keyboard", 400, saved())

        keyboard(700)
        compose.waitForIdle()
        assertEquals(700, saved())
        // Closing it keeps the height it had.
        keyboard(0)
        compose.waitForIdle()
        assertEquals(700, saved())
    }

    @Test
    fun theSearchRisesWithTheKeyboardAndTheBottomDockStaysWhereItIs() {
        settings = withDock(DockEdge.Bottom, HOME_ID).let { s ->
            s.copy(drawers = s.drawers.map { if (it.id == HOME_ID) it.copy(items = listOf(GridItem(Section.Search, 0, 30, 19, 4))) else it })
        }
        setLauncher()
        val field = search().getBoundsInRoot()
        val dock = dock().getBoundsInRoot()

        search().performClick()
        keyboard(500)
        val fieldShift = field.top - search().getBoundsInRoot().top
        assertTrue("the pill rose by $fieldShift", fieldShift > 20.dp)
        // The keyboard covers the dock where it is.
        assertEquals("the dock didn't move", dock, dock().getBoundsInRoot())

        keyboard(0)
        assertEquals(field, search().getBoundsInRoot())
        assertEquals(dock, dock().getBoundsInRoot())
    }

    @Test
    fun aDrawerWithAKeyboardLayoutFadesItsBottomDockInsteadOfSliding() {
        settings = withDock(DockEdge.Bottom, HOME_ID).let { s ->
            s.copy(drawers = s.drawers.map {
                if (it.id == HOME_ID) it.copy(items = listOf(GridItem(Section.Search, 0, 30, 19, 4)), keyboard = listOf(GridItem(Section.Search, 0, 0, 19, 4))) else it
            })
        }
        setLauncher()
        KeyboardHeight.from(compose.activity).save(Configuration.ORIENTATION_PORTRAIT, 500)
        val dock = dock().getBoundsInRoot()
        val dockCamera = inDock("Camera")

        search().performClick()
        keyboard(500)
        search().performTextInput("a")
        compose.mainClock.advanceTimeBy(300)
        // The dock stays where it was, takes no tap, and Search went up to its keyboard cell instead.
        assertEquals(dock, dock().getBoundsInRoot())
        dockCamera.performClick()
        assertEquals(emptyList<AppEntry>(), launched)
        assertTrue("Search on row 0", search().getBoundsInRoot().top < 100.dp)

        search().performTextClearance()
        keyboard(0)
        dockCamera.performClick()
        assertEquals(listOf(camera), launched)
    }

    /** How many colours the bottom dock's pixels show: one where it has faded out to the drawer's background. */
    private fun dockColours(): Int {
        compose.waitForIdle()
        val r = dock().fetchSemanticsNode().boundsInRoot
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        val (left, top) = r.left.toInt() to r.top.toInt()
        val (width, height) = (r.right.toInt() - left) to (r.bottom.toInt() - top)
        return IntArray(width * height).also { bitmap.getPixels(it, 0, width, left, top, width, height) }.distinct().size
    }

    @Test
    fun aDrawerWithASearchScreenKeepsItsBottomDockInPlaceAndFadesItOnceSomethingIsTyped() {
        settings = withDock(DockEdge.Bottom, HOME_ID).let { s ->
            s.copy(drawers = s.drawers.map {
                if (it.id == HOME_ID) it.copy(items = listOf(GridItem(Section.Search, 0, 30, 19, 4)), keyboard = listOf(GridItem(Section.Search, 0, 0, 19, 4))) else it
            })
        }
        setLauncher()
        KeyboardHeight.from(compose.activity).save(Configuration.ORIENTATION_PORTRAIT, 500)
        val field = search().getBoundsInRoot()
        val dock = dock().getBoundsInRoot()

        // Focused with nothing typed: the pill rises as on a drawer without a search screen, and the dock stays where
        // it is, drawn whole, under the keyboard.
        search().performClick()
        keyboard(500)
        val fieldShift = field.top - search().getBoundsInRoot().top
        assertTrue("the pill rose by $fieldShift", fieldShift > 20.dp)
        assertEquals("the dock didn't move", dock, dock().getBoundsInRoot())
        assertTrue("the dock drawn", dockColours() > 1)
        // Its taps go through only while it hasn't faded at all.
        inDock("Camera").performClick()
        assertEquals(listOf(camera), launched)

        // Typed: the search screen comes up, and the dock fades out all the way as it eases back down.
        search().performClick()
        search().performTextInput("a")
        compose.mainClock.advanceTimeBy(300)
        assertEquals("still in place", dock, dock().getBoundsInRoot())
        assertEquals("faded out", 1, dockColours())
    }

    @Test
    fun aDrawerWithOnlyAStaleTappedLayoutKeepsItsBottomDockWhileNothingIsTyped() {
        // A stale layout for the old focused state, left in settings, with Search on row 0: never shown.
        val docked = withDock(DockEdge.Bottom, HOME_ID).let { s ->
            s.copy(drawers = s.drawers.map { if (it.id == HOME_ID) it.copy(items = listOf(GridItem(Section.Search, 0, 30, 19, 4))) else it })
        }
        val root = JSONObject(docked.toJson())
        root.getJSONArray("drawers").getJSONObject(0).put(
            "tapped",
            JSONArray().put(JSONObject().put("type", "search").put("col", 0).put("row", 0).put("w", 19).put("h", 4)),
        )
        settings = parseSettings(root.toString())
        setLauncher()
        KeyboardHeight.from(compose.activity).save(Configuration.ORIENTATION_PORTRAIT, 500)
        val dock = dock().getBoundsInRoot()
        assertTrue("the dock drawn", dockColours() > 1)

        // Focused with nothing typed and the keyboard all the way up: Search rose just clear of the keyboard, not to
        // row 0, and the dock stays where it was, drawn whole, taking taps.
        search().performClick()
        keyboard(500)
        assertTrue("Search not on row 0", search().getBoundsInRoot().top > 100.dp)
        assertEquals("not lifted", dock, dock().getBoundsInRoot())
        assertTrue("the dock drawn", dockColours() > 1)
        inDock("Camera").performClick()
        assertEquals(listOf(camera), launched)
    }

    @Test
    fun aDockedBoxBothDrawersShowStaysTheSameNodeAtTheSameBounds() {
        settings = withDock(DockEdge.Bottom, HOME_ID, "apps")
        setLauncher()
        val node = dock().fetchSemanticsNode().id
        val bounds = dock().getBoundsInRoot()
        compose.mainClock.autoAdvance = false
        shortSwipe(Gesture.SwipeUp)
        frames(3)
        // Apps is still sliding in under it.
        assertTrue(topLeftOf(DrawerTag).y > 0f)
        assertEquals(node, dock().fetchSemanticsNode().id)
        assertEquals(bounds, dock().getBoundsInRoot())
        inDock("Maps").assertIsDisplayed()
        compose.mainClock.autoAdvance = true

        search().assertIsDisplayed()
        assertEquals(node, dock().fetchSemanticsNode().id)
        assertEquals(bounds, dock().getBoundsInRoot())
        inDock("Maps").performClick()
        assertEquals(listOf(maps), launched)
    }

    @Test
    fun aDockedBoxFadesOutToADrawerWithoutItAndTakesNoTaps() {
        settings = withDock(DockEdge.Bottom, HOME_ID)
        setLauncher()
        val bounds = dock().getBoundsInRoot()
        compose.mainClock.autoAdvance = false
        shortSwipe(Gesture.SwipeUp)
        frames(3)
        assertTrue(topLeftOf(DrawerTag).y > 0f)
        // Fading out: still drawn where it was, but out of accessibility and taps.
        assertEquals(bounds, dock().getBoundsInRoot())
        inDock("Maps").assertDoesNotExist()
        dock().performTouchInput { click(Offset(width / 2f, height / 2f)) }
        frames(1)
        assertEquals(emptyList<AppEntry>(), launched)
        compose.mainClock.autoAdvance = true

        search().assertIsDisplayed()
        dock().assertDoesNotExist()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    /** [base] with the dock box an opaque card, which covers what is drawn under it. */
    private fun opaqueDock(base: LauncherSettings) =
        base.copy(appBoxes = base.appBoxes.map { if (it.id == "dock") it.copy(look = AppBoxLook(AppBoxStyle.Card, opaque = true)) else it })

    /** [tag]'s bounds in root px. */
    private fun boundsPx(tag: String) = with(compose.density) { compose.onNodeWithTag(tag).getBoundsInRoot().let { Rect(it.left.toPx(), it.top.toPx(), it.right.toPx(), it.bottom.toPx()) } }

    /** The colour the window draws at [x], [y] (root px), also while the clock is held. */
    private fun pixelAt(x: Float, y: Float): Int {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap.getPixel(x.toInt(), y.toInt())
    }

    /**
     * Starts a slide by [start] with the clock held, steps it until the leading edge of the drawer tagged [incoming]
     * sliding in [down] (from the top) or up is inside the bottom dock, and returns the colours 2 px inside that drawer
     * and 2 px outside it, on the drawer going, there, 40 px into the dock.
     */
    private fun coloursAcrossIncomingEdge(incoming: String, down: Boolean, start: () -> Unit): Pair<Int, Int> {
        val dock = boundsPx(dockedBoxTag("dock"))
        compose.mainClock.autoAdvance = false
        start()
        repeat(120) {
            val drawer = boundsPx(incoming)
            val edge = if (down) drawer.bottom else drawer.top
            if (edge > dock.top + 4f && edge < dock.bottom - 4f) {
                val inside = pixelAt(dock.left + 40f, if (down) edge - 2f else edge + 2f)
                val outside = pixelAt(dock.left + 40f, if (down) edge + 2f else edge - 2f)
                compose.mainClock.autoAdvance = true
                return inside to outside
            }
            frames(1)
        }
        throw AssertionError("$incoming's edge never came into the dock at $dock")
    }

    /** Puts a finger down mid-screen and drags it up [by] px past the touch slop, pulling Apps in that far, and holds it there. */
    private fun holdPullUp(by: Float) = compose.onRoot().performTouchInput {
        down(center)
        repeat(10) { moveBy(Offset(0f, -(slop + by) / 10f), 16) }
    }

    /** The Theme background, as Home draws it at its empty top left. */
    private fun themeBackground() = pixelAt(2f, 2f)

    @Test
    fun theDrawerSlidingInCoversABoxDockedOnlyOnTheDrawerItLeaves() {
        settings = opaqueDock(withDock(DockEdge.Bottom, HOME_ID))
        setLauncher()
        val background = themeBackground()

        val (inside, outside) = coloursAcrossIncomingEdge(DrawerTag, down = false) { holdPullUp(50f) }
        // Under Apps, over Home.
        assertEquals(background, inside)
        assertNotEquals(background, outside)
        // Let go, Apps goes back down and the box stays.
        lift(pauseMillis = 200)
        compose.waitForIdle()
        assertEquals(0f, topLeftOf(HomeTag).y, 0f)
        dock().assertIsDisplayed()
    }

    @Test
    fun aBoxDockedOnBothDrawersStaysOverTheDrawerSlidingIn() {
        settings = opaqueDock(withDock(DockEdge.Bottom, HOME_ID, "apps"))
        setLauncher()
        val background = themeBackground()

        val (inside, outside) = coloursAcrossIncomingEdge(DrawerTag, down = false) { holdPullUp(50f) }
        assertNotEquals(background, inside)
        assertNotEquals(background, outside)
        lift(pauseMillis = 200)
    }

    @Test
    fun homeSlidingBackInCoversABoxDockedOnlyOnTheDrawerItLeaves() {
        settings = opaqueDock(withDock(DockEdge.Bottom, "apps"))
        setLauncher()
        val background = themeBackground()
        openDrawer()
        dock().assertIsDisplayed()

        val (inside, outside) = coloursAcrossIncomingEdge(HomeTag, down = true) { shortSwipe(Gesture.SwipeDown) }
        // Under Home, over Apps.
        assertEquals(background, inside)
        assertNotEquals(background, outside)
        dock().assertDoesNotExist()
    }

    @Test
    fun aSlideDrawsTheBoxesOnlyTheDrawerItLeavesHasAndTheOthersAtOnce() {
        settings = withDock(DockEdge.Bottom, HOME_ID).let { s ->
            s.copy(appBoxes = s.appBoxes + s.appBoxes.single { it.id == "dock" }.copy(id = "shared", dock = DockEdge.Top, dockOn = listOf(HOME_ID, "apps")))
        }
        setLauncher()
        compose.mainClock.autoAdvance = false
        shortSwipe(Gesture.SwipeUp)
        frames(3)
        assertTrue(topLeftOf(DrawerTag).y > 0f)
        dock().assertExists()
        compose.onNodeWithTag(dockedBoxTag("shared")).assertExists()
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun aBoxDockedOnlyOnTheShownDrawerKeepsItsStateThroughASwipeThatSettlesBack() {
        settings = withDock(DockEdge.Bottom, HOME_ID)
        setLauncher()
        val node = inDock("Maps").fetchSemanticsNode().id
        // A pull a tenth of the way, which settles back.
        compose.onRoot().performTouchInput {
            down(center)
            moveBy(Offset(0f, -height * 0.1f))
            up()
        }
        compose.waitForIdle()
        assertEquals(0f, topLeftOf(HomeTag).y, 0f)

        assertEquals(node, inDock("Maps").fetchSemanticsNode().id)
    }

    /** Opens edit mode on drawer [drawerId] (in [tag], titled [name]) with a box docked on it, and its Add widget picker. */
    private fun assertThePickerHidesTheDock(drawerId: String, tag: String, name: String) {
        settings = withDock(DockEdge.Bottom, drawerId)
        setLauncher()
        if (drawerId != HOME_ID) openDrawer()
        editRequest = EditRequest(1, drawerId)
        compose.waitForIdle()
        assertEditingIn(tag, name)
        dock().assertIsDisplayed()

        compose.onNodeWithContentDescription("Add widget").performClick()
        compose.onNodeWithText("No widgets available").assertIsDisplayed()
        dock().assertDoesNotExist()

        back()
        assertEditingIn(tag, name)
        dock().assertIsDisplayed()
    }

    @Test
    fun theWidgetPickerCoversTheDocksOnHome() = assertThePickerHidesTheDock(HOME_ID, HomeTag, "Home")

    @Test
    fun theWidgetPickerCoversTheDocksOnAnotherDrawer() = assertThePickerHidesTheDock("apps", DrawerTag, "Apps")

    @Test
    fun theWidgetPickerAndItsHiddenDocksSurviveRecreation() {
        settings = withDock(DockEdge.Bottom, HOME_ID)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            LauncherTheme {
                LauncherContent(apps, onLaunch = {}, homePresses = 0, settings = settings, onSettingsChange = { settings = it })
            }
        }
        compose.onNodeWithTag(HomeTag).performTouchInput { longClick() }
        compose.onNodeWithText("Edit layout").performClick()
        compose.onNodeWithContentDescription("Add widget").performClick()
        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("No widgets available").assertIsDisplayed()
        dock().assertDoesNotExist()
        back()
        assertEditingIn(HomeTag, "Home")
        dock().assertIsDisplayed()
    }

    @Test
    fun aBottomDockEndsTheGridAboveItAndATopDockPushesItDown() {
        // 52 unit rows on this screen, 46 beside one docked row of 84 dp, which docks in whole units: 6, 96 dp.
        settings = settings.copy(
            drawers = settings.drawers.map {
                if (it.id == HOME_ID) it.copy(items = listOf(GridItem(Section.App(camera.key), 0, 0, 6, 6), GridItem(Section.App(clock.key), 12, 40, 6, 6))) else it
            },
        )
        settings = withDock(DockEdge.Bottom, HOME_ID, apps = listOf(maps))
        setLauncher()
        val dockTop = dock().getBoundsInRoot().top
        val clockCell = compose.onNodeWithText("Clock").getBoundsInRoot()
        assertTrue("$clockCell above $dockTop", clockCell.bottom <= dockTop)
        // Clock fills the last 6 of 46 units, each a 46th of the area between the inset and the dock; its 84 dp cell is
        // centred in them, its icon 8 dp into it.
        val dockHeight = 6f * GRID_UNIT_DP
        assertEquals(dockHeight, compose.onRoot().getBoundsInRoot().bottom.value - dockTop.value, 0.5f)
        assertEquals(46, settings.gridSizeOf(HOME_ID, screen).second)
        val unit = (screen.height - dockHeight - 16f) / 46
        val centring = (6 * unit - 84) / 2
        assertEquals(8f + 40 * unit + centring + 8f, homeIconTops().max(), 1f)

        compose.runOnIdle { settings = withDock(DockEdge.Top, HOME_ID, apps = listOf(maps), base = settings.copy(appBoxes = settings.appBoxes.filter { it.id != "dock" })) }
        val dockBottom = dock().getBoundsInRoot().bottom
        assertEquals(dockHeight, dockBottom.value, 0.5f)
        assertEquals(dockBottom.value + 8f + centring + 8f, homeIconTops().min(), 1f)
    }

    /** The tops, in dp, of the app icons on Home. */
    private fun homeIconTops() = compose.onAllNodes(hasTestTag(AppIconTag) and hasAnyAncestor(hasTestTag(HomeTag)), useUnmergedTree = true)
        .fetchSemanticsNodes().map { with(compose.density) { it.boundsInRoot.top.toDp().value } }

    @Test
    fun anItemThatNoLongerFitsBesideADockIsHidden() {
        val filler = AppBox("filler", "Filler", AppBoxKind.FreeGrid(null, emptyMap()))
        settings = settings.copy(
            appBoxes = settings.appBoxes + filler,
            drawers = settings.drawers.map {
                // The filler down to the last 6 of the 52 units, which Camera fills.
                if (it.id == HOME_ID) it.copy(items = listOf(GridItem(Section.AppBox("filler"), 0, 0, 19, 46), GridItem(Section.App(camera.key), 0, 46, 6, 6))) else it
            },
        )
        setLauncher()
        compose.onNodeWithText("Camera").assertIsDisplayed()

        compose.runOnIdle { settings = withDock(DockEdge.Bottom, HOME_ID, apps = listOf(maps)) }
        inDock("Maps").assertIsDisplayed()
        compose.onNodeWithText("Camera").assertDoesNotExist()
        // Hidden, not removed: it is still saved where it was.
        assertTrue(GridItem(Section.App(camera.key), 0, 46, 6, 6) in settings.drawers.first { it.id == HOME_ID }.items)
    }

    @Test
    fun aSwipeStartingOnADockThatDoesntOverflowSwitchesDrawers() {
        settings = withDock(DockEdge.Bottom, HOME_ID)
        setLauncher()
        val maps = inDock("Maps").getBoundsInRoot()
        compose.onRoot().performTouchInput {
            val from = Offset(((maps.left + maps.right) / 2).toPx(), ((maps.top + maps.bottom) / 2).toPx())
            swipe(from, from - Offset(0f, height / 2f), durationMillis = 200)
        }

        search().assertIsDisplayed()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun openingSettingsLeavesTheDocks() {
        settings = withDock(DockEdge.Top, HOME_ID)
        setLauncher()
        dock().assertIsDisplayed()
        longPressEmptyArea()
        assertSettingsAppOpened()

        dock().assertIsDisplayed()
    }

    private fun boxMenu() = compose.onNodeWithTag(AppBoxMenuTag)

    /** Opens Apps and long-presses its All apps box below its apps, where nothing inside takes the press. */
    private fun longPressAllAppsEmptySpace() {
        setLauncher()
        openDrawer()
        longPressEmptyArea()
    }

    @Test
    @OptIn(ExperimentalRoborazziApi::class)
    fun longPressOnEmptyBoxSpaceShowsTheBoxMenu() {
        longPressAllAppsEmptySpace()

        boxMenu().assertIsDisplayed()
        compose.onNodeWithText("Edit layout").assertIsDisplayed()
        compose.onNodeWithText("App box settings").assertIsDisplayed()
        menu().assertDoesNotExist()
        captureScreenRoboImage("build/outputs/roborazzi/AppBoxMenu.png")
    }

    @Test
    fun appBoxSettingsOpensTheSettingsApp() {
        longPressAllAppsEmptySpace()
        compose.onNodeWithText("App box settings").performClick()

        boxMenu().assertDoesNotExist()
        assertEquals(1, settingsOpened)
        assertEquals(listOf<String?>(boxPage(ALL_APPS_BOX_ID)), settingsPages)
        compose.onNodeWithText("Look").assertDoesNotExist()
    }

    @Test
    fun editLayoutFromABoxEditsTheDrawerWithTheBoxSelected() {
        longPressAllAppsEmptySpace()
        compose.onNodeWithText("Edit layout").performClick()

        boxMenu().assertDoesNotExist()
        assertEditingIn(DrawerTag, "Apps")
        compose.onNodeWithContentDescription("Height of All apps").assertIsDisplayed()
        compose.onNodeWithTag(SizeCaptionTag).assertIsDisplayed()
    }

    @Test
    fun longPressOnAnAppInABoxStillOpensTheAppMenu() {
        setLauncher()
        openDrawer()
        compose.onNodeWithText("Maps").performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertIsDisplayed()
        boxMenu().assertDoesNotExist()
        menu().assertDoesNotExist()
    }

    /** Home with the dock at the bottom, long-pressed right of its two apps, where its third column is empty. */
    private fun longPressDockEmptySpace() {
        settings = withDock(DockEdge.Bottom, HOME_ID)
        setLauncher()
        dock().performTouchInput { longClick(centerRight.copy(x = width - 4f)) }
    }

    @Test
    fun longPressOnADockedBoxsEmptySpaceShowsItsMenuAndEditLayoutSelectsIt() {
        longPressDockEmptySpace()
        boxMenu().assertIsDisplayed()
        menu().assertDoesNotExist()
        compose.onNodeWithText("Edit layout").performClick()

        assertEditingIn(HomeTag, "Home")
        compose.onNodeWithContentDescription("Height of Dock").assertIsDisplayed()
    }

    @Test
    fun appBoxSettingsOnADockedBoxOpensTheSettingsApp() {
        longPressDockEmptySpace()
        compose.onNodeWithText("App box settings").performClick()

        assertEquals(1, settingsOpened)
        assertEquals(listOf<String?>(boxPage("dock")), settingsPages)
        compose.onNodeWithContentDescription("Delete Dock").assertDoesNotExist()
        dock().assertIsDisplayed()
    }

    @Test
    fun longPressOnAnAppInADockedBoxStillOpensTheAppMenu() {
        settings = withDock(DockEdge.Bottom, HOME_ID)
        setLauncher()
        inDock("Maps").performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertIsDisplayed()
        boxMenu().assertDoesNotExist()
    }
    /** Home with Search and Camera, its pill opening [target], then [drawers]; Up leads to Apps. */
    private fun homeTapsTo(target: String?, vararg drawers: DrawerConfig) {
        val home = DEFAULT_HOME.copy(items = packed(DrawerGrid(), Section.Search, Section.App(camera.key)), searchTap = target)
        settings = LauncherSettings(drawers = listOf(home, *drawers))
        setLauncher()
    }

    private fun pill() = compose.onNodeWithTag(SearchTapTag)

    private fun assertNothingFocused() = compose.onAllNodes(isFocused()).assertCountEquals(0)

    /** A drawer [id] with Search over All apps on a [solid] background, whose Down leads Home and pill opens [searchTap]. */
    private fun searchDrawer(id: String, solid: Long, searchTap: String? = null) = DrawerConfig(
        id, id, mapOf(Gesture.SwipeDown to HOME_ID), DrawerBackground.Solid(solid.toInt()),
        packed(DrawerGrid(), Section.Search, ALL_APPS_ITEM), searchTap = searchTap,
    )

    /** The red, green and blue (0 to 255) of the launcher's bottom middle pixel, below the apps, drawn as it is now. */
    private fun bottomColor(): Triple<Int, Int, Int> {
        val view = compose.activity.findViewById<android.view.View>(android.R.id.content)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        val pixel = bitmap.getPixel(view.width / 2, view.height - 4)
        return Triple(android.graphics.Color.red(pixel), android.graphics.Color.green(pixel), android.graphics.Color.blue(pixel))
    }

    @Test
    fun homePillThatOpensAppsSlidesUpAsItsSwipeAndFocusesAppsSearch() {
        homeTapsTo("apps", DEFAULT_DRAWER)
        search().assertDoesNotExist()

        compose.mainClock.autoAdvance = false
        pill().performClick()
        frames(6)
        // Mid-move: Apps comes up from below as Home's swipe up brings it.
        assertTrue("Apps should be sliding up", topLeftOf(DrawerTag).y > 0f)
        assertEquals(0f, topLeftOf(DrawerTag).x, 0f)
        compose.mainClock.autoAdvance = true

        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()
        compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()
        search().assertIsFocused()
        assertEquals(0f, topLeftOf(DrawerTag).y, 0f)
    }

    @Test
    fun homePillOpeningAppsWithAnIdleRecentBoxShowsTheRecentAppsUntilYouType() {
        history = AppHistory(lastUsed = mapOf(maps.key to 300L, clock.key to 200L))
        homeTapsTo("apps", DEFAULT_DRAWER)
        settings = settings.setBoxIdleGroups(ALL_APPS_BOX_ID, listOf(RECENT_ID))

        pill().performClick()
        search().assertIsFocused()
        val inApps = { label: String -> compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag(AllAppsTag))) }
        inApps("Maps").assertIsDisplayed()
        inApps("Clock").assertIsDisplayed()
        inApps("Camera").assertDoesNotExist()
        inApps("Calendar").assertDoesNotExist()

        search().performTextInput("ca")
        inApps("Camera").assertIsDisplayed()
        inApps("Calendar").assertIsDisplayed()
        inApps("Maps").assertDoesNotExist()
    }

    @Test
    fun aPillOpeningADrawerNoSwipeReachesFadesToItAndFocusesItsSearch() {
        val red = 0xFFFF0000
        val blue = 0xFF0000FF
        homeTapsTo(null, DEFAULT_DRAWER.copy(background = DrawerBackground.Solid(red.toInt()), searchTap = "tools"), searchDrawer("tools", blue))
        swipe(Gesture.SwipeUp)
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()

        compose.mainClock.autoAdvance = false
        pill().performClick()
        frames(6)
        // Mid-fade: both drawers in place, Apps' red showing through Tools' blue.
        compose.onAllNodesWithTag(DrawerTag).assertCountEquals(2)
        val mid = bottomColor()
        assertTrue("$mid should mix red and blue", mid.first > 25 && mid.third > 25)
        compose.onAllNodesWithTag(DrawerTag).fetchSemanticsNodes().forEach { assertEquals(0f, it.boundsInRoot.top, 0f) }
        compose.mainClock.autoAdvance = true

        compose.onAllNodesWithTag(DrawerTag).assertCountEquals(1)
        search().assertIsFocused()
        val end = bottomColor()
        assertTrue("$end should be Tools' blue", end.first < 13 && end.third > 242)
    }

    @Test
    fun aSwipeDuringAFadeEndsItWithTheShownDrawerOpaque() {
        val blue = 0xFF0000FF
        homeTapsTo("tools", DEFAULT_DRAWER, searchDrawer("tools", blue))

        compose.mainClock.autoAdvance = false
        pill().performClick()
        frames(4)
        // A slow drag toward Home, let go short of a third: Tools springs back, fully drawn.
        press()
        moveFinger(0f, 0.15f, steps = 20, stepMillis = 50)
        lift(pauseMillis = 200)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        compose.onAllNodesWithTag(DrawerTag).assertCountEquals(1)
        compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()
        val end = bottomColor()
        assertTrue("$end should be Tools' blue", end.first < 13 && end.third > 242)
    }

    @Test
    fun backAfterAFadeArrivalFadesBackToHome() {
        homeTapsTo("tools", DEFAULT_DRAWER, searchDrawer("tools", 0xFF0000FF))
        pill().performClick()
        search().assertIsFocused()

        compose.mainClock.autoAdvance = false
        back()
        frames(6)
        // Mid-fade: Tools stays in place rather than sliding out.
        assertEquals(Offset.Zero, topLeftOf(DrawerTag))
        assertEquals(Offset.Zero, topLeftOf(HomeTag))
        compose.mainClock.autoAdvance = true

        drawer().assertDoesNotExist()
        compose.onNodeWithText("Camera").assertIsDisplayed()
        pill().assertIsDisplayed()
    }

    @Test
    fun aPillOpeningADrawerWithoutSearchJustSwitches() {
        homeTapsTo("tools", DEFAULT_DRAWER, DrawerConfig("tools", "Tools", mapOf(Gesture.SwipeDown to HOME_ID), DrawerBackground.Theme, packed(DrawerGrid(), ALL_APPS_ITEM)))
        pill().performClick()

        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()
        compose.onNodeWithTag(HomeTag).assertIsNotDisplayed()
        search().assertDoesNotExist()
        assertNothingFocused()
    }

    @Test
    fun aPillWithoutSearchTapFocusesItsOwnField() {
        homeTapsTo(null, DEFAULT_DRAWER)
        pill().assertDoesNotExist()

        search().performClick()

        search().assertIsFocused()
        drawer().assertDoesNotExist()
    }

    @Test
    fun aDrawerWhosePillRedirectsGetsNoFocusAndNoChain() {
        homeTapsTo("apps", DEFAULT_DRAWER.copy(searchTap = "tools"), searchDrawer("tools", 0xFF0000FF))
        pill().performClick()

        // On Apps, whose own pill is a tap target: no field there, none focused, and not on to Tools.
        compose.onNodeWithTag(AllAppsTag).assertIsDisplayed()
        pill().assertIsDisplayed()
        search().assertDoesNotExist()
        assertNothingFocused()
        compose.onAllNodesWithTag(DrawerTag).assertCountEquals(1)
        // No request was left pending for Apps: once its pill is a field again, it isn't focused.
        compose.runOnIdle { settings = settings.setSearchTap("apps", null) }
        search().assertIsDisplayed().assertIsNotFocused()
        assertNothingFocused()
    }

    private class QuietShortcuts : ShortcutSystem {
        override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) = ShortcutLook(null, true, null)
        override fun start(shortcut: Section.Shortcut) = true
        override fun syncPins(held: Set<ShortcutKey>) {}
    }

    private val quickShortcuts = listOf("one", "two").map {
        SearchItem.Shortcut(ShortcutMatch(IndexedShortcut("calendar", it, "Do $it", null, null), apps[0], SearchTier.entries.first()))
    }
    private val quickScreen = SettingsScreen("wifi", "action.wifi", 0, 0, listOf("wifi"))
    private val quickItems = quickShortcuts + SearchItem.Screen(SettingsMatch(AvailableSettingsScreen(quickScreen, "Wi-Fi"), SearchTier.entries.first()))

    private fun showQuick(
        calculation: String?,
        items: List<SearchItem>,
        onShortcut: (IndexedShortcut) -> Unit = {},
        onSettings: (SettingsScreen) -> Unit = {},
    ) = compose.setContent {
        MaterialTheme {
            CompositionLocalProvider(LocalShortcutSystem provides QuietShortcuts()) {
                QuickResultsLines(calculation, items, 48, false, false, onShortcut, onSettings, apps[5])
            }
        }
    }

    @Test
    fun quickResultsShowTheCalculationFirstThenEveryItem() {
        showQuick("42", quickItems)
        compose.onNodeWithTag(CalculatorLineTag).assertExists()
        compose.onAllNodesWithTag(ShortcutLineTag).assertCountEquals(2)
        compose.onAllNodesWithTag(SettingsLineTag).assertCountEquals(1)
        val calcY = compose.onNodeWithTag(CalculatorLineTag).getBoundsInRoot().top
        compose.onAllNodesWithTag(ShortcutLineTag).onFirst().getBoundsInRoot().top.let { assertTrue(calcY < it) }
    }

    @Test
    fun quickResultsWithNothingDrawNoLines() {
        showQuick(null, emptyList())
        compose.onNodeWithTag(QuickResultsTag).assertExists()
        for (tag in listOf(CalculatorLineTag, ShortcutLineTag, SettingsLineTag)) compose.onAllNodesWithTag(tag).assertCountEquals(0)
    }

    @Test
    fun tappingAQuickResultLineCallsItsCallback() {
        val shortcuts = mutableListOf<IndexedShortcut>()
        val screens = mutableListOf<SettingsScreen>()
        showQuick(null, quickItems, { shortcuts += it }, { screens += it })
        compose.onAllNodesWithTag(ShortcutLineTag).onFirst().performClick()
        compose.onNodeWithTag(SettingsLineTag).performClick()
        assertEquals(listOf("one"), shortcuts.map { it.id })
        assertEquals(listOf(quickScreen), screens)
    }

    @Test
    fun homeScreenProvidesTheShortcutIndexOnce() {
        val source = java.io.File("src/main/kotlin/com/paul/launcher/HomeScreen.kt").readLines()
        assertEquals(1, source.count { "LocalShortcutIndex provides" in it })
    }

    /**
     * Edits drawer [drawerId] (in a drawer tagged [tag], named [name]) holding its Search, if any, over a "Tools" box, picks App
     * box settings in the box's hold menu, then renames the box from outside the edit, as the Settings app would.
     */
    private fun boxSettingsFromEditMode(drawerId: String, tag: String, name: String) {
        val tools = AppBox("tools", "Tools", AppBoxKind.FreeGrid(null, emptyMap()))
        settings = settings.copy(
            appBoxes = settings.appBoxes + tools,
            drawers = settings.drawers.map { d ->
                if (d.id != drawerId) return@map d
                val search = d.items.filter { it.section == Section.Search }
                d.copy(items = search + GridItem(Section.AppBox(tools.id), 0, search.maxOfOrNull { it.row + it.height } ?: 0, 19, 12))
            },
        )
        setLauncher()
        if (drawerId != HOME_ID) openDrawer()
        longPressEmptyArea()
        compose.onNodeWithText("Edit layout").performClick()
        compose.onNode(hasTestTag(editItemTag(itemsOf(drawerId).lastIndex))).performTouchInput { longClick() }
        compose.onNodeWithTag(EditItemMenuTag).assertIsDisplayed()
        compose.onNodeWithText("App box settings").performClick()

        assertEquals(listOf<String?>(boxPage(tools.id)), settingsPages)
        assertEditingIn(tag, name)
        settings = settings.copy(appBoxes = settings.appBoxes.map { if (it.id == tools.id) it.copy(name = "Games") else it })
        compose.waitForIdle()

        compose.onNodeWithTag(EditBoxNameTag, useUnmergedTree = true).assertTextEquals("Games")
        assertEditingIn(tag, name)
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag(EditLayoutTag).assertDoesNotExist()
        assertEquals("Games", settings.appBox(tools.id)?.name)
        assertEquals(Section.AppBox(tools.id), itemsOf(drawerId).last().section)
    }

    @Test
    fun homeEditBoxSettingsOpensItsPageAndFollowsTheRename() = boxSettingsFromEditMode(HOME_ID, HomeTag, "Home")

    @Test
    fun drawerEditBoxSettingsOpensItsPageAndFollowsTheRename() = boxSettingsFromEditMode("apps", DrawerTag, "Apps")
}

/** A widget view that, like a clickable widget, takes every touch it is offered, and records their actions. */
class TouchyWidgetView(context: Context) : AppWidgetHostView(context) {
    val actions = mutableListOf<Int>()

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        actions += event.actionMasked
        return true
    }

    companion object {
        val made = mutableMapOf<Int, TouchyWidgetView>()
    }
}

/** Robolectric's host shadow, but its views are [TouchyWidgetView]s. */
@Implements(AppWidgetHost::class)
class TouchyWidgetHost : ShadowAppWidgetHost() {
    @Implementation
    override fun createView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        TouchyWidgetView(context).also {
            it.setAppWidget(appWidgetId, appWidget)
            TouchyWidgetView.made[appWidgetId] = it
        }
}

/** The real activity: a Home press while the launcher is in front arrives as a new intent and closes the drawer. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MainActivityHomePressTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun newIntentClosesDrawer() {
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()

        compose.runOnUiThread {
            InstrumentationRegistry.getInstrumentation()
                .callActivityOnNewIntent(compose.activity, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        }

        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
    }
}

/** The units of a Medium app with labels each way: one cell of the 3 × 10 grid the drag tests count in. */
private const val APP = 6
