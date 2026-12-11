package com.paul.launcher

import android.appwidget.AppWidgetManager
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.content.res.Configuration
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyIsDefined
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.github.takahirom.roborazzi.captureRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowToast
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h860dp")
class AppDrawerTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun clearIcons() {
        privateStoreIconLoader = ::loadPrivateStoreIcon
        AppIconVersions.clear()
        AppIconCache.clear()
    }

    private val apps = listOf("Calendar", "Camera", "Clock", "Maps", "Messages", "Settings")
        .map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
    private val camera = apps[1]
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

    private val launched = mutableListOf<AppEntry>()

    /** The colours [setDrawer]'s drawer was drawn with. */
    private lateinit var scheme: ColorScheme

    /** [setDrawer]'s focus, to clear the search field's as a tap elsewhere would. */
    private lateinit var focus: FocusManager
    private var saved by mutableStateOf(LauncherSettings())
    private var history by mutableStateOf(AppHistory.EMPTY)

    /** How many times the drawer saved its settings. */
    private var saves = 0
    private val swipes = mutableListOf<Gesture>()
    private val lockCalls = mutableListOf<Boolean>()

    /**
     * Shows [drawer], which [settings] holds too (added if missing); what it saves lands in [saved]. With [dragHost], in
     * an [AppDragHost] dropping on it, so its apps can be dragged; [iconColors] gives those apps solid cached icons.
     * The search starts at [query].
     */
    private fun setDrawer(
        settings: LauncherSettings = LauncherSettings(),
        drawer: DrawerConfig = DEFAULT_DRAWER,
        entries: List<AppEntry> = apps,
        workProfile: WorkProfileState = WorkProfileState(false, false),
        onTurnOnWork: () -> Unit = {},
        onPauseWork: () -> Unit = {},
        privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
        onPrivateSpaceLocked: (Boolean) -> Unit = { lockCalls += it },
        onPrivateSpaceSettings: (() -> Unit)? = null,
        privateStore: PrivateStore? = null,
        onInstallInPrivate: ((AppEntry) -> Unit)? = null,
        onOpenGroups: (() -> Unit)? = null,
        dragHost: Boolean = false,
        iconColors: Map<AppEntry, Int> = emptyMap(),
        onSearchTap: (() -> Unit)? = null,
        query: String = "",
        keyboardRoom: KeyboardRoom? = null,
    ) {
        saved = if (settings.drawers.any { it.id == drawer.id }) {
            settings.copy(drawers = settings.drawers.map { if (it.id == drawer.id) drawer else it })
        } else {
            settings.copy(drawers = settings.drawers + drawer)
        }
        compose.setContent {
            LauncherTheme {
                val px = with(LocalDensity.current) { drawer.grid.iconSize.dp.dp.roundToPx() }
                val colors = MaterialTheme.colorScheme
                scheme = colors
                focus = LocalFocusManager.current
                for ((app, color) in iconColors) {
                    AppIconCache[AppIconKey(app.packageName, app.className, 0, px, false, colors.primaryContainer.toArgb(), colors.onPrimaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb(), app.profile)] =
                        Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                }
                var query by remember { mutableStateOf(query) }
                var tab by remember { mutableIntStateOf(0) }
                val content = @androidx.compose.runtime.Composable {
                    CompositionLocalProvider(
                        LocalAppHistory provides history,
                        LocalShortcutIndex provides shortcutIndex,
                        LocalSettingsScreens provides settingsScreens,
                        LocalShortcutSystem provides shortcutSystem,
                    ) {
                        AppDrawer(
                            // A drop saves the drawer's items, so draw them as saved.
                            if (dragHost) saved.drawers.first { it.id == drawer.id } else drawer,
                            entries,
                            query = query,
                            onQueryChange = { query = it },
                            onLaunch = { launched += it },
                            onSettingsChange = {
                                saved = it
                                saves++
                            },
                            onSwipe = { swipes += it },
                            settings = saved,
                            workProfile = workProfile,
                            onTurnOnWork = onTurnOnWork,
                            onPauseWork = onPauseWork,
                            privateSpace = privateSpace,
                            onPrivateSpaceLocked = onPrivateSpaceLocked,
                            onPrivateSpaceSettings = onPrivateSpaceSettings,
                            privateStore = privateStore,
                            onInstallInPrivate = onInstallInPrivate,
                            onOpenGroups = onOpenGroups,
                            tab = tab,
                            onTabChange = { tab = it },
                            onSearchTap = onSearchTap,
                            keyboardRoom = keyboardRoom,
                        )
                    }
                }
                if (dragHost) AppDragHost(remember { AppDrag() }, drawer.id) { content() } else content()
            }
        }
    }

    private fun search(text: String) = compose.onNodeWithTag(SearchFieldTag).performTextInput(text)

    private var shortcutIndex = emptyList<IndexedShortcut>()
    private var shortcutSystem: ShortcutSystem? = null
    private var settingsScreens = emptyList<AvailableSettingsScreen>()

    /** An app's label [text]. */
    private fun appLabel(text: String) = hasText(text)

    @Test
    fun clearButtonEmptiesTheQuery() {
        setDrawer()
        search("ca")

        compose.onNodeWithContentDescription("Clear search").performClick()

        compose.onNodeWithTag(SearchFieldTag).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        compose.onNodeWithContentDescription("Clear search").assertDoesNotExist()
    }

    @Test
    fun aPillThatOpensAnotherDrawerHasNoFieldAndATapCallsIt() {
        var taps = 0
        setDrawer(onSearchTap = { taps++ })

        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).assertCountEquals(0)
        compose.onNodeWithTag(SearchTapTag).assert(hasText("Search apps")).performClick()

        assertEquals(1, taps)
        compose.onAllNodes(isFocused()).assertCountEquals(0)
    }

    private fun lookDrawer(look: SearchLook) = DEFAULT_DRAWER.copy(search = SearchConfig(look = look))

    @Test
    fun theSearchLookDecidesWhetherIconAndHintShow() {
        setDrawer()
        compose.onNodeWithTag(SearchIconTag, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(SearchHintTag, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aLiveFieldWithoutIconOrHintHasNeither() {
        setDrawer(drawer = lookDrawer(SearchLook(showIcon = false, showHint = false)))
        compose.onNodeWithTag(SearchIconTag, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(SearchHintTag, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(SearchFieldTag).assertExists()
    }

    @Test
    fun theIconAndHintSettingsAreIndependent() {
        setDrawer(drawer = lookDrawer(SearchLook(showIcon = false)))
        compose.onNodeWithTag(SearchIconTag, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(SearchHintTag, useUnmergedTree = true).assertExists()
    }

    @Test
    fun theTapPillUsesItsDrawersLook() {
        setDrawer(drawer = lookDrawer(SearchLook(showIcon = false, showHint = false)), onSearchTap = {})
        compose.onNodeWithTag(SearchTapTag).assertExists()
        compose.onNodeWithTag(SearchIconTag, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(SearchHintTag, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun typingWithoutAHintStillShowsTheTextAndClearButton() {
        setDrawer(drawer = lookDrawer(SearchLook(showHint = false)))
        search("ca")
        compose.onNodeWithTag(SearchFieldTag).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("ca")))
        compose.onNodeWithContentDescription("Clear search").assertExists()
    }

    @Test
    fun clearButtonHiddenWhileEmpty() {
        setDrawer()

        compose.onNodeWithContentDescription("Clear search").assertDoesNotExist()
    }

    @Test
    fun typingFiltersByName() {
        setDrawer()
        search("cam")

        compose.onNodeWithText("Camera").assertIsDisplayed()
        compose.onNode(appLabel("Maps")).assertDoesNotExist()
    }

    @Test
    fun typingBoldsTheMatchedLettersOfAMatchsLabel() {
        setDrawer()
        search("cam")

        val label = compose.onNode(appLabel("Camera"), useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("Camera", label.text)
        assertEquals(listOf(AnnotatedString.Range(SpanStyle(fontWeight = FontWeight.Bold), 0, 3)), label.spanStyles)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_searchBold.png")
    }

    @Test
    fun aListBoxViewKeepsItsQuery() {
        val box = LauncherSettings().appBox(ALL_APPS_BOX_ID)!!
        assertEquals("cam", listBoxView(LauncherSettings(), box, apps, "cam", withWorkProfile, privateUnlocked, 0, apps, AppHistory.EMPTY).query)
        assertEquals("", listBoxView(LauncherSettings(), box, apps, "", withWorkProfile, privateUnlocked, 0, apps, AppHistory.EMPTY).query)
    }

    @Test
    fun aTabbedListBoxViewShowsItsGroupsInTheBoxsOwnOrder() {
        val s = LauncherSettings().setBoxGroups(ALL_APPS_BOX_ID, listOf(WORK_ID, PERSONAL_ID)).setBoxTabs(ALL_APPS_BOX_ID, true)
            .setBoxIdleGroups(ALL_APPS_BOX_ID, listOf(HIDDEN_ID, PERSONAL_ID))
        val box = s.appBox(ALL_APPS_BOX_ID)!!
        val view = listBoxView(s, box, apps, "", withWorkProfile, privateUnlocked, 0, apps, AppHistory.EMPTY)
        assertEquals(listOf(WORK_ID, PERSONAL_ID), view.groups.map { it.id })
        assertTrue(view.tabbed)
        val idle = listBoxView(s, box, apps, "", withWorkProfile, privateUnlocked, 0, apps, AppHistory.EMPTY, idle = true)
        assertEquals(listOf(HIDDEN_ID, PERSONAL_ID), idle.groups.map { it.id })
    }

    @Test
    fun filterIgnoresCase() {
        setDrawer()
        search("CAM")

        compose.onNodeWithText("Camera").assertIsDisplayed()
        compose.onNode(appLabel("Maps")).assertDoesNotExist()
    }

    @Test
    fun enterLaunchesTheBestMatch() {
        setDrawer()
        search("m")
        compose.onNodeWithTag(SearchFieldTag).performImeAction()

        // "m" matches Camera, Maps and Messages; Maps and Messages start with it, Maps first A to Z.
        assertEquals(listOf(maps), launched)
    }

    @Test
    fun searchShowsMatchesBestFirstAndEqualOnesByOpens() {
        val messages = apps[4]
        history = AppHistory(opens = mapOf(messages.key to 3))
        setDrawer()
        search("m")

        val inReadingOrder = listOf("Camera", "Maps", "Messages")
            .sortedWith(compareBy({ compose.onNode(appLabel(it)).getBoundsInRoot().top }, { compose.onNode(appLabel(it)).getBoundsInRoot().left }))
        assertEquals(listOf("Messages", "Maps", "Camera"), inReadingOrder)
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(messages), launched)
    }

    @Test
    fun aListBoxViewRanksItsMatchesAndPrivateMatchesWithItsHistory() {
        val s = LauncherSettings().setBoxGroups(ALL_APPS_BOX_ID, listOf(PERSONAL_ID, PRIVATE_ID))
        val box = s.appBox(ALL_APPS_BOX_ID)!!
        val view = { query: String, history: AppHistory -> listBoxView(s, box, withPrivate, query, withWorkProfile, privateUnlocked, 0, withPrivate, history) }
        val opened = AppHistory(opens = mapOf(apps[4].key to 3, privateMaps.key to 2))

        assertEquals(listOf("Maps", "Messages", "Camera"), view("m", AppHistory.EMPTY).matches.map { it.label })
        assertEquals(listOf("Messages", "Maps", "Camera"), view("m", opened).matches.map { it.label })
        assertEquals(listOf(privateBank, privateMaps), view("a", AppHistory.EMPTY).privateMatches)
        assertEquals(listOf(privateMaps, privateBank), view("a", opened).privateMatches)
        // A to Z with a blank query, whatever the history.
        assertEquals(apps.map { it.label }, view("", opened).matches.map { it.label })
    }

    @Test
    fun enterWithNoMatchAndNoWebSearchDoesNothing() {
        setDrawer(drawer = DEFAULT_DRAWER.copy(search = SearchConfig(SearchEngine.Custom)))
        search("zzz")

        compose.onNodeWithText("No apps match").assertIsDisplayed()
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(emptyList<AppEntry>(), launched)
        assertEquals(null, shadowOf(compose.activity).nextStartedActivity)
        assertQuery("zzz")
    }

    private fun assertQuery(text: String) =
        compose.onNodeWithTag(SearchFieldTag).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text)))

    /** Asserts the drawer started a view of [url] in a new task, the browser's web search. */
    private fun assertOpened(url: String) {
        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(url, intent.dataString)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun typingArithmeticShowsTheAnswerLine() {
        setDrawer(drawer = bothItems)
        search("2+2")

        compose.onNodeWithTag(CalculatorLineTag).assertIsDisplayed().assert(hasText("= 4"))
    }

    @Test
    fun aBlankQueryShowsNoResults() {
        setDrawer(drawer = bothItems)
        compose.onNodeWithTag(CalculatorLineTag).assertDoesNotExist()
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
        search("  ")
        compose.onNodeWithTag(CalculatorLineTag).assertDoesNotExist()
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
    }

    @Test
    fun tappingTheAnswerCopiesItAndKeepsTheSearch() {
        setDrawer(drawer = bothItems)
        search("2+2")
        compose.onNodeWithTag(CalculatorLineTag).performClick()

        val clip = compose.activity.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals("4", clip?.getItemAt(0)?.text?.toString())
        assertQuery("2+2")
        compose.onNodeWithTag(SearchFieldTag).assertIsFocused()
        // API 33+ confirms a copy itself.
        assertEquals(null, ShadowToast.getLatestToast())
    }

    @Test
    @Config(sdk = [32])
    fun copyingBelowApi33SaysSoInAToast() {
        setDrawer(drawer = bothItems)
        search("2+2")
        compose.onNodeWithTag(CalculatorLineTag).performClick()

        assertEquals("Copied 4", ShadowToast.getTextOfLatestToast())
    }

    /** Makes [packageName] the default browser, as the system answers which activity views a web page. */
    @Suppress("DEPRECATION")
    private fun defaultBrowser(packageName: String) {
        val browse = Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE)
        val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply { this.packageName = packageName; name = "$packageName.Browser" } }
        shadowOf(compose.activity.packageManager).addResolveInfoForIntent(browse, info)
    }

    @Test
    fun aWebSearchOpensInTheDefaultBrowser() {
        defaultBrowser("org.browser")
        setDrawer(drawer = bothItems)
        search("cats")
        barIcon("Google").performClick()

        assertEquals("org.browser", shadowOf(compose.activity).nextStartedActivity.`package`)
    }

    @Test
    fun aWebSearchWithTheChooserAsDefaultNamesNoBrowser() {
        defaultBrowser("android")
        setDrawer(drawer = bothItems)
        search("cats")
        barIcon("Google").performClick()

        assertEquals(null, shadowOf(compose.activity).nextStartedActivity.`package`)
    }

    @Test
    fun aWebSearchWithNoBrowserSaysSoAndKeepsTheSearch() {
        shadowOf(compose.activity.application).checkActivities(true)
        setDrawer(drawer = bothItems)
        search("cats")
        barIcon("Google").performClick()

        assertEquals("No browser found", ShadowToast.getTextOfLatestToast())
        assertQuery("cats")
    }

    @Test
    fun enterWithNoAppMatchRunsTheWebSearch() {
        setDrawer()
        search("zzz")
        compose.onNodeWithTag(SearchFieldTag).performImeAction()

        assertOpened("https://www.google.com/search?q=zzz")
        assertEquals(emptyList<AppEntry>(), launched)
        assertQuery("")
    }

    @Test
    fun enterWithAnAppMatchStillLaunchesIt() {
        setDrawer()
        search("maps")
        compose.onNodeWithTag(SearchFieldTag).performImeAction()

        assertEquals(listOf(maps), launched)
        assertEquals(null, shadowOf(compose.activity).nextStartedActivity)
    }

    /** The "Search with" bar's icon for the engine or target [name]. */
    private fun barIcon(name: String) = compose.onNode(hasContentDescription("Search $name") and hasAnyAncestor(hasTestTag(SearchWithBarTag)))

    private val youTubeCats = "https://www.youtube.com/results?search_query=cats"

    @Test
    fun theBarUsesTheDrawersOwnSearch() {
        val onlyWikipedia = SearchConfig(SearchEngine.DuckDuckGo).run { copy(targets = targets.map { it.copy(enabled = it.id == "wikipedia") }) }
        // Home's search is Bing with every target; this drawer doesn't use it.
        val settings = LauncherSettings().updateSearch(HOME_ID) { SearchConfig(SearchEngine.Bing) }
        setDrawer(settings = settings, drawer = searchScreen(searchWithAt16, search = onlyWikipedia))
        search("cats")

        assertEquals(listOf("Search DuckDuckGo", "Search Wikipedia"), barIcons())
    }

    @Test
    fun aKeywordOfADisabledTargetIsAPlainWebSearch() {
        setDrawer(drawer = searchScreen(searchWithAt16, search = SearchConfig().setSearchTargetEnabled("youtube", false)))
        search("yt cats")

        assertEquals("Search Google", barIcons().first())
        assertFalse("Search YouTube" in barIcons())
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertOpened("https://www.google.com/search?q=yt%20cats")
    }

    @Test
    fun tappingATargetOpensItWithWhicheverAppClaimsItAndClearsTheSearch() {
        defaultBrowser("org.browser")
        setDrawer(drawer = bothItems)
        search("cats")
        barIcon("YouTube").performScrollTo().performClick()

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(youTubeCats, intent.dataString)
        assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals(null, intent.`package`)
        assertQuery("")
        compose.onNodeWithTag(SearchFieldTag).assertIsNotFocused()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun aTargetNothingCanOpenSaysSoAndKeepsTheSearch() {
        shadowOf(compose.activity.application).checkActivities(true)
        setDrawer(drawer = bothItems)
        search("cats")
        barIcon("YouTube").performScrollTo().performClick()

        assertEquals("No app can open this", ShadowToast.getTextOfLatestToast())
        assertQuery("cats")
    }

    @Test
    fun enterWithAKeywordOpensItsTargetOverAnAppMatch() {
        setDrawer(drawer = bothItems, entries = apps + AppEntry("Cats", "cats", "cats.Main") + AppEntry("YT Cats", "ytcats", "ytcats.Main"))
        search("yt cats")
        // Apps still filter on the whole query, which this one matches.
        compose.onNode(appLabel("YT Cats")).assertIsDisplayed()
        compose.onNodeWithTag(SearchFieldTag).performImeAction()

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(youTubeCats, intent.dataString)
        assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
        assertEquals(null, intent.`package`)
        assertEquals(emptyList<AppEntry>(), launched)
        assertQuery("")
    }

    @Test
    fun aKeywordWithNoTermYetOpensNothing() {
        // An app matches "yt ", but Enter doesn't launch it either.
        setDrawer(drawer = bothItems, entries = apps + AppEntry("YT Music", "ytmusic", "ytmusic.Main"))
        search("yt ")
        compose.onNode(appLabel("YT Music")).assertIsDisplayed()

        assertEquals(listOf("Search YouTube"), barIcons())
        barIcon("YouTube").performClick()
        assertEquals(null, shadowOf(compose.activity).nextStartedActivity)
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(null, shadowOf(compose.activity).nextStartedActivity)
        assertEquals(emptyList<AppEntry>(), launched)
        assertQuery("yt ")
    }

    @Test
    fun searchTargetsStripShot() {
        setDrawer(drawer = bothItems)
        search("cats")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_searchTargets.png")
    }

    @Test
    fun searchKeywordTargetStripShot() {
        setDrawer(drawer = bothItems.copy(background = DrawerBackground.DimmedWallpaper))
        search("yt cats")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_searchKeywordTarget.png")
    }

    /** A drawer "t" with a full-width pill on unit rows 0 to 3 and a full-width card free-grid box under it. */
    private fun cardBoxBelowThePill(onSearchTap: (() -> Unit)? = null) {
        var s = LauncherSettings(groups = DEFAULT_GROUPS + games).addAppBox("Grid", AppBoxKind.FreeGrid("g1", emptyMap()))
        val id = s.appBoxes.last().id
        s = s.setBoxLook(id, AppBoxLook(AppBoxStyle.Card))
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), GridItem(Section.AppBox(id), 0, 4, 19, 16))
        setDrawer(s.copy(drawers = listOf(DEFAULT_HOME, drawer)), drawer, onSearchTap = onSearchTap)
    }

    @Test
    fun theSearchPillSharesItsEdgesWithAFullWidthAppBox() {
        cardBoxBelowThePill()

        val pill = bounds(SearchFieldTag)
        val card = bounds(AppBoxCardTag)
        assertEquals("left", card.left.value, pill.left.value, 0.5f)
        assertEquals("right", card.right.value, pill.right.value, 0.5f)
    }

    @Test
    fun theTapOnlyPillSharesItsEdgesWithAFullWidthAppBox() {
        cardBoxBelowThePill(onSearchTap = {})

        val pill = bounds(SearchTapTag)
        val card = bounds(AppBoxCardTag)
        assertEquals("left", card.left.value, pill.left.value, 0.5f)
        assertEquals("right", card.right.value, pill.right.value, 0.5f)
    }

    /** A drawer "t" with a pinned Maps on unit rows 0 to 5, a full-width pill under it and a full-width card free-grid box under that. */
    private fun cardBoxUnderAPillOnRow1() {
        var s = LauncherSettings(groups = DEFAULT_GROUPS + games).addAppBox("Grid", AppBoxKind.FreeGrid("g1", emptyMap()))
        val id = s.appBoxes.last().id
        s = s.setBoxLook(id, AppBoxLook(AppBoxStyle.Card))
        val drawer = grid(app(maps, 0, 0), GridItem(Section.Search, 0, 6, 19, 4), GridItem(Section.AppBox(id), 0, 10, 19, 16))
        setDrawer(s.copy(drawers = listOf(DEFAULT_HOME, drawer)), drawer)
    }

    private fun mapsIcon() = compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).onFirst().getBoundsInRoot()

    @Test
    fun noRowMovesWhenTheFieldTakesFocusOrTheQueryChanges() {
        cardBoxUnderAPillOnRow1()
        val icon = mapsIcon()
        val pill = bounds(SearchFieldTag)
        val card = bounds(AppBoxCardTag)

        compose.onNodeWithTag(SearchFieldTag).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag(SearchFieldTag).assertIsFocused()
        assertEquals("the row above after focus", icon, mapsIcon())
        assertEquals("the pill after focus", pill, bounds(SearchFieldTag))
        assertEquals("the box under the pill after focus", card, bounds(AppBoxCardTag))

        search("1+1")
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals("the row above after typing", icon, mapsIcon())
        assertEquals("the pill after typing", pill, bounds(SearchFieldTag))
        assertEquals("the box under the pill after typing", card, bounds(AppBoxCardTag))
    }

    @Test
    fun searchResultsStripShot() {
        setDrawer(drawer = bothItems)
        search("2+2")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_searchResults.png")
    }

    @Test
    fun searchResultsGapShot() {
        // Matching apps in the list under the pill.
        setDrawer(drawer = grid(app(maps, 0, 0), GridItem(Section.Search, 0, 6, 19, 4), GridItem(ALL_APPS_ITEM, 0, 10, 19, 42)))
        search("ca")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_searchResultsGap.png")
    }

    @Test
    fun searchResultsStripOnWallpaperShot() {
        setDrawer(drawer = bothItems.copy(background = DrawerBackground.DimmedWallpaper))
        search("a very long query that has to be cut short")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_searchResultsWallpaper.png")
    }

    private val workSlack = AppEntry("Slack", "slack", "slack.Main", profile = 10)
    private val workMaps = maps.copy(profile = 10)
    private val withWork = visibleApps(apps + workSlack + workMaps, "self", "self.Main")

    @Test
    fun pausedWorkHidesWorkAppsAndShowsTurnOnLine() {
        var turnedOn = 0
        setDrawer(entries = withWork, workProfile = WorkProfileState(exists = true, paused = true), onTurnOnWork = { turnedOn++ })

        compose.onNodeWithText("Slack").assertDoesNotExist()
        compose.onAllNodesWithText("Maps").assertCountEquals(1)
        pageListTo(hasTestTag(WorkPausedTag))
        compose.onNodeWithText("Work apps are paused").assertIsDisplayed()
        compose.onNodeWithText("Turn on").assertIsDisplayed().performClick()
        assertEquals(1, turnedOn)
    }

    @Test
    fun pausedWorkLineStaysUnderNoAppsMatch() {
        setDrawer(entries = withWork, workProfile = WorkProfileState(exists = true, paused = true))
        search("zzz")

        val noMatch = compose.onNodeWithText("No apps match").assertIsDisplayed().getBoundsInRoot()
        val line = compose.onNodeWithText("Work apps are paused").assertIsDisplayed().getBoundsInRoot()
        compose.onNodeWithText("Turn on").assertIsDisplayed()
        assertTrue("line ${line.top} should be under ${noMatch.bottom}", line.top >= noMatch.bottom)
    }

    @Test
    fun pausedWorkLineShownWithNoAppsAtAll() {
        setDrawer(entries = listOf(workSlack), workProfile = WorkProfileState(exists = true, paused = true))

        compose.onNodeWithText("Slack").assertDoesNotExist()
        compose.onNodeWithText("No apps match").assertIsDisplayed()
        compose.onNodeWithText("Work apps are paused").assertIsDisplayed()
    }

    @Test
    fun workOnShowsWorkAppsAndNoLine() {
        setDrawer(entries = withWork, workProfile = WorkProfileState(exists = true, paused = false))

        compose.onNodeWithText("Slack").assertIsDisplayed()
        compose.onAllNodesWithText("Maps").assertCountEquals(2)
        compose.onNodeWithTag(WorkPausedTag).assertDoesNotExist()
        compose.onNodeWithText("Work apps are paused").assertDoesNotExist()
    }

    @Test
    fun noWorkProfileShowsNoLine() {
        setDrawer(workProfile = WorkProfileState(exists = false, paused = false))
        search("zzz")

        compose.onNodeWithText("No apps match").assertIsDisplayed()
        compose.onNodeWithText("Work apps are paused").assertDoesNotExist()
    }

    @Test
    fun pausedWorkLineShot() {
        setDrawer(entries = withWork, workProfile = WorkProfileState(exists = true, paused = true))
        pageListTo(hasTestTag(WorkPausedTag))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_workPaused.png")
    }

    private val privateBank = AppEntry("Bank", "bank", "bank.Main", profile = 12, privateSpace = true)
    private val privateMaps = maps.copy(profile = 12, privateSpace = true)
    private val withPrivate = visibleApps(withWork + privateBank + privateMaps, "self", "self.Main")

    private val privateLocked = PrivateSpaceState(exists = true, locked = true)
    private val privateUnlocked = PrivateSpaceState(exists = true, locked = false)
    private val withWorkProfile = WorkProfileState(true, false)

    private fun scrollToPrivate() =
        pageListTo(hasTestTag(PrivateSpaceTag))

    private fun top(text: String) = compose.onNodeWithText(text).getBoundsInRoot().top

    @Test
    fun lockedPrivateSpaceShowsAnUnlockLineAfterThePersonalApps() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked)
        scrollToPrivate()

        compose.onNodeWithText("Private space").assertIsDisplayed()
        compose.onNodeWithText("Unlock").assertIsDisplayed()
        compose.onNodeWithText("Lock").assertDoesNotExist()
        assertTrue(top("Private space") > top("Settings"))
        compose.onNodeWithText("Bank").assertDoesNotExist()
        compose.onNodeWithText("Unlock").performClick()
        assertEquals(listOf(false), lockCalls)
    }

    @Test
    fun lockedPrivateSpaceHiddenByTheSwitchShowsNoLine() {
        val s = LauncherSettings().setHidePrivateSpaceWhenLocked(true)
        setDrawer(s, entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked)

        compose.onNodeWithTag(PrivateSpaceTag).assertDoesNotExist()
        compose.onNodeWithText("Unlock").assertDoesNotExist()
    }

    private var storeOpened = 0
    private val store = PrivateStore("Play Store", "store") { storeOpened++ }

    private fun showStoreDrawer(privateSpace: PrivateSpaceState = privateUnlocked, privateStore: PrivateStore? = store) {
        privateStoreIconLoader = { _, _, size, _, _, _, _ -> Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888) }
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateSpace, privateStore = privateStore)
    }

    @Test
    fun unlockedPrivateSpaceShowsThePlayStoreTileBeforeItsAppsAndATapOpensTheStore() {
        showStoreDrawer()
        pageListTo(hasText("Bank"))
        compose.onNodeWithTag(PrivateStoreTag).assertIsDisplayed()
        compose.onNodeWithText("Play Store").assertIsDisplayed()
        val tile = compose.onNodeWithTag(PrivateStoreTag).getBoundsInRoot()
        val bank = compose.onNodeWithText("Bank").getBoundsInRoot()
        val line = compose.onNodeWithTag(PrivateSpaceTag).getBoundsInRoot()
        assertTrue(tile.top >= line.bottom - 0.5.dp)
        assertTrue(tile.top < bank.bottom && tile.left <= bank.left + 0.5.dp)
        compose.onNodeWithTag(PrivateStoreTag).performClick()
        assertEquals(1, storeOpened)
    }

    @Test
    fun aLongPressOnThePlayStoreTileOpensNoMenu() {
        showStoreDrawer()
        scrollToPrivate()
        compose.onNodeWithTag(PrivateStoreTag).performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("Add to…").assertDoesNotExist()
        compose.onNodeWithTag(DrawerMenuTag).assertDoesNotExist()
    }

    @Test
    fun noPlayStoreTileWhileLocked() {
        showStoreDrawer(privateSpace = privateLocked)
        scrollToPrivate()
        compose.onNodeWithTag(PrivateStoreTag).assertDoesNotExist()
    }

    @Test
    fun noPlayStoreTileWithANullStore() {
        showStoreDrawer(privateStore = null)
        scrollToPrivate()
        compose.onNodeWithTag(PrivateStoreTag).assertDoesNotExist()
        compose.onNodeWithText("Bank").assertIsDisplayed()
    }

    @Test
    fun noPlayStoreTileWhileAQueryIsTyped() {
        showStoreDrawer()
        search("bank")
        compose.onNodeWithText("Bank").assertIsDisplayed()
        compose.onNodeWithTag(PrivateStoreTag).assertDoesNotExist()
    }

    @Test
    fun unlockedPrivateSpaceShowsASettingsButtonNextToLockOnlyWhenGiven() {
        var opened = 0
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked, onPrivateSpaceSettings = { opened++ })
        scrollToPrivate()

        compose.onNodeWithText("Lock").assertIsDisplayed()
        compose.onNodeWithText("Private space settings").assertIsDisplayed().performClick()
        assertEquals(1, opened)
        assertEquals(emptyList<Boolean>(), lockCalls)
    }

    @Test
    fun unlockedPrivateSpaceWithoutASettingsActionShowsNoSettingsButton() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked)
        scrollToPrivate()

        compose.onNodeWithText("Lock").assertIsDisplayed()
        compose.onNodeWithText("Private space settings").assertDoesNotExist()
    }

    @Test
    fun lockedPrivateSpaceShowsNoSettingsButton() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked, onPrivateSpaceSettings = {})
        scrollToPrivate()

        compose.onNodeWithText("Unlock").assertIsDisplayed()
        compose.onNodeWithText("Private space settings").assertDoesNotExist()
    }

    @Test
    fun unlockedPrivateSpaceShowsAHeaderWithLockAndItsAppsAToZ() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked)
        scrollToPrivate()

        compose.onNodeWithText("Private space").assertIsDisplayed()
        compose.onNodeWithText("Unlock").assertDoesNotExist()
        val header = top("Private space")
        assertTrue(header > top("Settings"))
        compose.onNodeWithText("Bank").assertIsDisplayed()
        // Personal, work and the private space's own Maps.
        compose.onAllNodesWithText("Maps").assertCountEquals(3)
        assertEquals(withWork.size + 2, listedCount())
        // Bank before Maps among the private apps, and neither above the header.
        val bank = compose.onNodeWithText("Bank").getBoundsInRoot()
        val privateMapsAt = compose.onAllNodesWithText("Maps").fetchSemanticsNodes().map { it.boundsInRoot }.maxByOrNull { it.top * 1000 + it.left }!!.left
        assertTrue(bank.top > header)
        assertTrue(bank.left.value < privateMapsAt)
        compose.onNodeWithText("Lock").performClick()
        assertEquals(listOf(true), lockCalls)
        compose.onNodeWithText("Bank").performClick()
        assertEquals(listOf(privateBank), launched)
    }

    @Test
    fun searchWhileLockedShowsNoPrivateLine() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked)
        search("ma")

        compose.onNodeWithTag(PrivateSpaceTag).assertDoesNotExist()
        compose.onNodeWithText("Unlock").assertDoesNotExist()
    }

    @Test
    fun searchingAPrivateAppNameWhileUnlockedShowsTheHeaderAndTheApp() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked)
        search("bank")

        compose.onNodeWithText("Private space").assertIsDisplayed()
        compose.onNodeWithText("Bank").assertIsDisplayed()
        compose.onNodeWithText("No apps match").assertDoesNotExist()
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(privateBank), launched)
    }

    @Test
    fun searchingWhileUnlockedWithoutAPrivateMatchHidesTheHeader() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked)
        search("cam")

        compose.onNodeWithTag(PrivateSpaceTag).assertDoesNotExist()
        compose.onNodeWithText("Bank").assertDoesNotExist()
        compose.onNodeWithText("Camera").assertIsDisplayed()
    }

    @Test
    fun withoutAPrivateSpaceNothingIsDrawn() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = PrivateSpaceState(false, false))

        compose.onNodeWithTag(PrivateSpaceTag).assertDoesNotExist()
        compose.onNodeWithText("Unlock").assertDoesNotExist()
    }

    @Test
    fun aPrivateAppsMenuHasNoAddToOrGroups() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked)
        scrollToPrivate()
        compose.onNodeWithText("Bank").performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertDoesNotExist()
        compose.onNodeWithText("Groups…").assertDoesNotExist()
    }

    @Test
    fun anOrdinaryAppsMenuStillHasAddToAndGroups() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked)
        compose.onNodeWithText("Camera").performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onNodeWithText("Groups…").assertIsDisplayed()
    }

    private val installed = mutableListOf<AppEntry>()

    private fun installMenu(app: String, entries: List<AppEntry> = withPrivate, install: Boolean = true) {
        setDrawer(
            entries = entries, workProfile = withWorkProfile, privateSpace = privateUnlocked,
            onInstallInPrivate = if (install) { a -> installed += a } else null,
        )
        compose.onAllNodesWithText(app).onFirst().performTouchInput { longClick() }
    }

    @Test
    fun aPersonalAppsMenuEndsWithInstallInPrivateSpaceWhichRecordsTheAppAndClosesTheMenu() {
        installMenu("Camera")

        compose.onNodeWithText("Install in private space").assertIsDisplayed()
        assertTrue(top("Install in private space") > top("Groups…"))
        compose.onNodeWithText("Install in private space").performClick()
        compose.waitForIdle()
        assertEquals(listOf(withPrivate.first { it.label == "Camera" }), installed)
        compose.onNodeWithText("Groups…").assertDoesNotExist()
    }

    @Test
    fun noInstallLineOnAPersonalAppAlsoAmongThePrivateApps() {
        installMenu("Maps")
        compose.onNodeWithText("Groups…").assertIsDisplayed()
        compose.onNodeWithText("Install in private space").assertDoesNotExist()
    }

    @Test
    fun noInstallLineOnAWorkApp() {
        installMenu("Slack")
        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onNodeWithText("Install in private space").assertDoesNotExist()
    }

    @Test
    fun noInstallLineOnAPrivateApp() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked, onInstallInPrivate = { installed += it })
        scrollToPrivate()
        compose.onNodeWithText("Bank").performTouchInput { longClick() }
        compose.onNodeWithText("Install in private space").assertDoesNotExist()
    }

    @Test
    fun noInstallLineWithoutAnInstallAction() {
        installMenu("Camera", install = false)
        compose.onNodeWithText("Groups…").assertIsDisplayed()
        compose.onNodeWithText("Install in private space").assertDoesNotExist()
    }

    @Test
    fun privateSpaceLockedLineShot() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked)
        scrollToPrivate()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_privateLocked.png")
    }

    @Test
    fun privateSpaceUnlockedShot() {
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked)
        scrollToPrivate()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_privateUnlocked.png")
    }

    @Test
    fun lockedPrivateSpaceAppsAreNeverFound() {
        setDrawer(entries = withPrivate, workProfile = WorkProfileState(true, false), privateSpace = PrivateSpaceState(exists = true, locked = true))
        search("bank")

        compose.onNodeWithText("Bank").assertDoesNotExist()
        compose.onNodeWithText("No apps match").assertIsDisplayed()
    }

    @Test
    fun aPinnedPrivateAppIsNotDrawnWhileLocked() {
        // Pinning refuses private apps; one may still come back from an old backup.
        val drawer = grid(app(privateBank, 0, 0), app(camera, 1, 0))
        setDrawer(drawer = drawer, entries = withPrivate, privateSpace = PrivateSpaceState(exists = true, locked = true))

        compose.onNodeWithText("Camera").assertIsDisplayed()
        compose.onNodeWithText("Bank").assertDoesNotExist()
    }

    @Test
    fun searchNotFocusedOnOpen() {
        setDrawer()

        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed().assertIsNotFocused()
    }

    @Test
    fun longPressAddToOpensListOfDrawersAndPinsInToday() {
        val today = DrawerConfig("today", "Today", emptyMap(), DrawerBackground.Theme, listOf(GridItem(ALL_APPS_ITEM, 0, 0, 4, 1)))
        setDrawer(settings = LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER, today)))
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Remove from Apps").assertDoesNotExist()
        compose.onNodeWithText("Add to…").performClick()
        compose.onNodeWithText("Today").performClick()

        assertEquals(listOf(maps.key), saved.pinnedKeys("today"))
        assertEquals(emptyList<String>(), saved.pinnedKeys(HOME_ID))
    }

    @Test
    fun addToTakesTheCellOfAnUninstalledPinnedApp() {
        // Uninstalled apps in the only six rows the widget leaves.
        val gone = (0..2).map { GridItem(Section.App("gone/$it"), it * 6, 46, 6, 6) }
        val full = DEFAULT_HOME.copy(items = listOf(GridItem(Section.Widget(1), 0, 0, 19, 46)) + gone)
        setDrawer(settings = LauncherSettings(drawers = listOf(full, DEFAULT_DRAWER)))
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Add to…").performClick()
        compose.onNodeWithText("Home").performClick()

        assertEquals(GridItem(Section.App(maps.key), 0, 46, 6, 6), saved.drawers.first { it.id == HOME_ID }.items.last())
    }

    @Test
    fun addToAFullDrawerShowsNoRoomAndChangesNothing() {
        val full = DEFAULT_HOME.copy(items = listOf(GridItem(Section.Widget(1), 0, 0, 19, 52)))
        val settings = LauncherSettings(drawers = listOf(full, DEFAULT_DRAWER))
        setDrawer(settings = settings)
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Add to…").performClick()
        compose.onNodeWithText("Home").performClick()

        assertEquals("No room on Home", ShadowToast.getTextOfLatestToast())
        assertEquals(saved.drawers, settings.drawers.map { if (it.id == DEFAULT_DRAWER.id) DEFAULT_DRAWER else it })
        compose.onNodeWithText("Home").assertIsOff()
    }

    @Test
    fun addToChecksDrawersHoldingTheApp() {
        val today = DrawerConfig("today", "Today", emptyMap(), DrawerBackground.Theme, stacked(Section.App(maps.key)))
        setDrawer(settings = LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER, today)))
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Add to…").performClick()

        compose.onNodeWithText("Today").assertIsOn()
        compose.onNodeWithText("Apps").assertIsOff()
        compose.onNodeWithText("Today").performClick()
        assertEquals(emptyList<String>(), saved.pinnedKeys("today"))
    }

    @Test
    fun longPressPinnedOffersRemoveFromThisDrawerFirst() {
        val here = drawer(Section.App(maps.key), ALL_APPS_ITEM)
        setDrawer(drawer = here)
        compose.onAllNodesWithText("Maps")[0].performTouchInput { longClick() }
        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onNodeWithText("Remove from Test").performClick()

        assertEquals(emptyList<String>(), saved.pinnedKeys("t"))
    }

    @Test
    fun appInAllAppsGridOnlyOffersAddTo() {
        setDrawer(drawer = drawer(Section.App(maps.key), ALL_APPS_ITEM))
        compose.onAllNodesWithText("Maps")[1].performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onNodeWithText("Remove from Test").assertDoesNotExist()
    }

    private fun scrollOffset() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private val many = (1..80).map { AppEntry("App %02d".format(it), "app$it", "app$it.Main") }

    @Test
    fun swipeDownOnScrolledListScrollsInsteadOfLeaving() {
        setDrawer(entries = many)
        compose.onNodeWithTag(AllAppsTag).performTouchInput { swipeUp(startY = bottom - 10f, endY = top + 10f) }
        compose.onNodeWithText("App 01").assertDoesNotExist()
        val scrolled = scrollOffset()
        assertEquals(emptyList<Gesture>(), swipes)

        // Not back at the top yet: the list scrolls and the drawer stays.
        compose.onNodeWithTag(AllAppsTag).performTouchInput { swipeDown(startY = centerY - 100f, endY = centerY + 100f) }
        assertTrue("list should scroll back from $scrolled", scrollOffset() < scrolled)
        assertEquals(emptyList<Gesture>(), swipes)
    }

    @Test
    fun swipeDownAtTopOfListLeaves() {
        setDrawer(entries = many)
        compose.onNodeWithTag(AllAppsTag).performTouchInput { swipeDown(startY = centerY - 100f, endY = centerY + 100f) }

        assertEquals(listOf(Gesture.SwipeDown), swipes)
        // Apps leads nowhere by any other swipe.
        swipes.clear()
        compose.onNodeWithTag(AllAppsTag).performTouchInput { swipeLeft() }
        compose.onNodeWithTag(SearchFieldTag).performTouchInput { swipeUp(startY = centerY, endY = centerY - 400f) }
        assertEquals(emptyList<Gesture>(), swipes)
    }

    @Test
    fun swipesFollowTheDrawersGestures() {
        val gestures = mapOf(Gesture.SwipeLeft to "a", Gesture.SwipeRight to "b", Gesture.SwipeUp to "c")
        setDrawer(drawer = drawer(Section.Search).copy(gestures = gestures))
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.onRoot().performTouchInput { swipeRight() }
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onRoot().performTouchInput { swipeDown() }

        assertEquals(listOf(Gesture.SwipeLeft, Gesture.SwipeRight, Gesture.SwipeUp), swipes)
    }

    @Test
    fun aSwipeWithOnlyAnActionIsReported() {
        val actions = mapOf(Gesture.SwipeLeft to GestureAction.Notifications)
        setDrawer(drawer = drawer(Section.Search).copy(gestures = emptyMap(), actions = actions))
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.onRoot().performTouchInput { swipeRight() }
        compose.onRoot().performTouchInput { swipeUp() }

        assertEquals(listOf(Gesture.SwipeLeft), swipes)
    }

    /** The time [directSwipes] see, in ms. */
    private var clock = 0L

    /** [DrawerSwipes] for [gestures] counting past 100 px, on [clock], reporting to [swipes]. */
    private fun directSwipes(vararg gestures: Gesture) =
        DrawerSwipes(gestures.toSet(), distance = 100f, velocity = 1000f, drags = { null }, now = { clock }) { swipes += it }

    /** Drags [pull] px up or left when negative, along the [vertical] axis or not, from now to [millis] later, and lets go without speed. */
    private fun DrawerSwipes.swipe(pull: Float, vertical: Boolean = true, millis: Long = 100) {
        val half = if (vertical) Offset(0f, pull / 2) else Offset(pull / 2, 0f)
        drag(half)
        clock += millis
        drag(half)
        release(Velocity.Zero)
    }

    @Test
    fun twoQuickSwipesMakeASwipeTwice() {
        val drawer = directSwipes(Gesture.SwipeTwiceUp)
        drawer.swipe(-200f)
        assertEquals(emptyList<Gesture>(), swipes)
        clock += 300
        drawer.swipe(-200f)

        assertEquals(listOf(Gesture.SwipeTwiceUp), swipes)
    }

    @Test
    fun aSlowSecondSwipeCountsFromItsStart() {
        val drawer = directSwipes(Gesture.SwipeTwiceUp)
        drawer.swipe(-200f)
        clock += 400
        drawer.swipe(-200f, millis = 400)

        assertEquals(listOf(Gesture.SwipeTwiceUp), swipes)
    }

    @Test
    fun twoSwipesTooFarApartDoNothing() {
        val drawer = directSwipes(Gesture.SwipeTwiceUp)
        drawer.swipe(-200f)
        clock += 700
        drawer.swipe(-200f)

        assertEquals(emptyList<Gesture>(), swipes)
    }

    @Test
    fun aSwipeTheOtherWayInBetweenForgetsTheFirst() {
        val drawer = directSwipes(Gesture.SwipeTwiceUp)
        drawer.swipe(-200f)
        clock += 100
        drawer.swipe(200f)
        clock += 100
        drawer.swipe(-200f)
        assertEquals(emptyList<Gesture>(), swipes)

        val both = directSwipes(Gesture.SwipeTwiceUp, Gesture.SwipeTwiceDown)
        both.swipe(-200f)
        clock += 100
        both.swipe(200f)
        assertEquals(emptyList<Gesture>(), swipes)
    }

    @Test
    fun threeQuickSwipesMakeOneSwipeTwice() {
        val drawer = directSwipes(Gesture.SwipeTwiceUp)
        repeat(3) {
            drawer.swipe(-200f)
            clock += 100
        }

        assertEquals(listOf(Gesture.SwipeTwiceUp), swipes)
    }

    @Test
    fun aSingleSwipeStillActsAtOnce() {
        directSwipes(Gesture.SwipeUp).swipe(-200f)

        assertEquals(listOf(Gesture.SwipeUp), swipes)
    }

    @Test
    fun aTooShortSwipeDoesNotCountTowardASwipeTwice() {
        val drawer = directSwipes(Gesture.SwipeTwiceUp)
        drawer.swipe(-50f)
        clock += 100
        drawer.swipe(-200f)
        assertEquals(emptyList<Gesture>(), swipes)

        clock += 100
        drawer.swipe(-200f)
        assertEquals(listOf(Gesture.SwipeTwiceUp), swipes)
    }

    @Test
    fun aSwipeTwiceAloneEnablesItsAxis() {
        val drawer = directSwipes(Gesture.SwipeTwiceLeft)

        assertTrue(drawer.horizontal)
        assertFalse(drawer.vertical)
    }

    @Test
    fun contentThatCannotScrollHandsOverASwipeTwice() {
        val drawer = directSwipes(Gesture.SwipeTwiceLeft)
        repeat(2) {
            val left = drawer.onPostScroll(Offset.Zero, Offset(-200f, 0f), NestedScrollSource.UserInput)
            assertEquals(Offset(-200f, 0f), left)
            drawer.release(Velocity.Zero)
            clock += 100
        }

        assertEquals(listOf(Gesture.SwipeTwiceLeft), swipes)
    }

    /** A drawer swiping up and down, with Search across its top 4 unit rows, rows 4 up to [allAppsRow] empty and All apps across the rest. */
    private fun dragDrawer(allAppsRow: Int = 30): DrawerConfig {
        val (columns, rows) = autoGridSize(screen)
        return DEFAULT_DRAWER.copy(
            gestures = mapOf(Gesture.SwipeUp to "elsewhere", Gesture.SwipeDown to HOME_ID),
            items = listOf(GridItem(Section.Search, 0, 0, columns, 4), GridItem(ALL_APPS_ITEM, 0, allAppsRow, columns, rows - allAppsRow)),
        )
    }

    private fun drawerItems() = saved.drawers.first { it.id == DEFAULT_DRAWER.id }.items

    /** The middle, in px, of unit [cell] of a drawer's grid on this screen, inside the 8 dp inset. */
    private fun cellMiddle(cell: Cell): Offset = with(compose.density) {
        val (columns, rows) = autoGridSize(screen)
        Offset((8f + (screen.width - 16f) / columns * (cell.column + 0.5f)).dp.toPx(), (8f + (screen.height - 16f) / rows * (cell.row + 0.5f)).dp.toPx())
    }

    /** The middle, in px, of the icon of the app cell labelled [label] (the first such cell). */
    private fun iconOf(label: String): Offset {
        val cell = compose.onAllNodesWithText(label).onFirst().fetchSemanticsNode().boundsInRoot
        return compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.center }.first { cell.contains(it) }
    }

    /** Presses app [label]'s icon past the long-press timeout, without lifting. */
    private fun pressAndHold(label: String) {
        val from = iconOf(label)
        compose.onNodeWithTag(DrawerTag).performTouchInput { down(from) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 100L)
    }

    /** Long-presses app [label]'s icon, drags it to [to] (px) and lifts the finger there. */
    private fun dragApp(label: String, to: Offset) {
        val from = iconOf(label)
        compose.onNodeWithTag(DrawerTag).performTouchInput {
            down(from)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(to)
            up()
        }
    }

    @Test
    fun draggingAnAppFromAllAppsOntoAFreeCellPinsItThere() {
        val drawer = dragDrawer()
        setDrawer(drawer = drawer, dragHost = true)
        dragApp("Maps", cellMiddle(Cell(6, 12)))

        assertEquals(1, saves)
        // At the unit under the finger, as big as an app of the drawer's grid.
        assertEquals(drawer.items + GridItem(Section.App(maps.key), 6, 12, 6, 6), drawerItems())
        // Pinned, and still in All apps.
        compose.onAllNodesWithText("Maps").assertCountEquals(2)
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    /** The drag drawer with shortcut [docs] pinned at unit (0, 6). */
    private fun shortcutDrawer() = dragDrawer().let { it.copy(items = it.items + GridItem(docs, 0, 6, 6, 6)) }

    private fun shortcutItem() = drawerItems().first { it.section == docs }

    @Test
    fun draggingAPinnedShortcutToAnotherCellSavesItThere() {
        setDrawer(drawer = shortcutDrawer(), dragHost = true)
        val before = shortcutItem()
        dragApp("Docs", cellMiddle(Cell(12, 12)))

        assertEquals(1, saves)
        assertEquals(GridItem(docs, 0, 6, 6, 6), before)
        assertEquals(GridItem(docs, 12, 12, 6, 6), shortcutItem())
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
    }

    @Test
    fun aPlainLongPressOnAPinnedShortcutOpensItsMenuWithoutAMove() {
        setDrawer(drawer = shortcutDrawer(), dragHost = true)
        pressAndHold("Docs")
        compose.onNodeWithTag(DrawerTag).performTouchInput { up() }

        compose.onNode(hasText("Remove from", substring = true)).assertIsDisplayed()
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        assertEquals(0, saves)
        assertEquals(GridItem(docs, 0, 6, 6, 6), shortcutItem())
    }

    @Test
    fun aDragNeitherSwipesNorScrollsAllApps() {
        val many = apps + List(30) { AppEntry("Tool %02d".format(it), "tool$it", "tool$it.Main") }
        setDrawer(drawer = dragDrawer(), entries = many, dragHost = true)
        // Far up, which would swipe to the drawer above, or scroll the list, if the drag didn't take it.
        dragApp("Calendar", cellMiddle(Cell(12, 5)))

        assertEquals(emptyList<Gesture>(), swipes)
        assertEquals(GridItem(Section.App(apps[0].key), 12, 5, 6, 6), drawerItems().last())
        // The list's first row, still in view.
        compose.onAllNodesWithText("Calendar").assertCountEquals(2)
        compose.onAllNodesWithText("Calendar").fetchSemanticsNodes().forEach { assertTrue(it.boundsInRoot.top >= 0f) }
        compose.onNodeWithText("Camera").assertIsDisplayed()
    }

    @Test
    fun aPrivateAppIsNotDragged() {
        // Pinned from an old backup: like pinning, a drag can't place a private app.
        val drawer = dragDrawer().let { it.copy(items = it.items + app(privateBank, 0, 6)) }
        setDrawer(drawer = drawer, entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked, dragHost = true)
        pressAndHold("Bank")
        compose.onNodeWithTag(DrawerTag).performTouchInput { moveTo(cellMiddle(Cell(6, 12))) }

        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        compose.onNodeWithTag(DrawerTag).performTouchInput { up() }
        assertEquals(0, saves)
    }

    @Test
    fun dragRefusedScreenshot() {
        AppIconCache.clear()
        try {
            // All apps right below Search: covered, it fits nowhere else.
            setDrawer(drawer = dragDrawer(allAppsRow = 4), dragHost = true, iconColors = mapOf(maps to 0xFF2E7D32.toInt(), camera to 0xFF1565C0.toInt()))
            pressAndHold("Maps")
            compose.onNodeWithTag(DrawerTag).performTouchInput { moveTo(cellMiddle(Cell(6, 24))) }
            compose.onNodeWithTag(DropRefusedTag).assertIsDisplayed()
            compose.onNodeWithTag(DropTargetTag).assertDoesNotExist()
            repeat(3) {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
            }

            compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_dragRefused.png")
            compose.onNodeWithTag(DrawerTag).performTouchInput { up() }
            assertEquals(0, saves)
        } finally {
            AppIconCache.clear()
        }
    }

    @Test
    fun drawerScreenshot() {
        setDrawer()

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer.png")
    }

    @Test
    fun allAppsTakesAsManyColumnsAsItsAppsFit() {
        val seven = apps + AppEntry("Notes", "notes", "notes.Main")
        val grid = DrawerGrid(IconSize.Large)
        compose.setContent {
            LauncherTheme {
                AppDrawer(
                    DEFAULT_DRAWER.copy(grid = grid, items = packed(grid, Section.Search, ALL_APPS_ITEM)), seven, query = "", onQueryChange = {},
                    onLaunch = {}, onSettingsChange = {}, onSwipe = {},
                )
            }
        }
        // 19 units across, Medium apps 6 wide: three columns.
        val first = compose.onNodeWithText("Calendar").getBoundsInRoot()
        val third = compose.onNodeWithText("Clock").getBoundsInRoot()
        val fourth = compose.onNodeWithText("Maps").getBoundsInRoot()
        assertEquals(first.top, third.top)
        assertTrue(fourth.top > first.top)
        assertEquals(first.left, fourth.left)
    }

    /** How many app icons sit in the top row of what is on screen. */
    private fun iconsInFirstRow(): Int {
        val tops = compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.top }
        return tops.count { it == tops.min() }
    }

    @Test
    fun eachDrawersPinnedAppsSpanItsOwnAppUnits() {
        val home = DEFAULT_HOME.copy(grid = DrawerGrid(IconSize.Small))
        val drawerApps = DEFAULT_DRAWER.copy(grid = DrawerGrid(IconSize.Large))
        val settings = LauncherSettings(drawers = listOf(home, drawerApps))
        val pinned = apps.map { Section.App(it.key) }
        var shown by mutableStateOf(home.copy(items = packed(home.grid, pinned)))
        compose.setContent {
            LauncherTheme {
                AppDrawer(shown, apps, query = "", onQueryChange = {}, onLaunch = {}, onSettingsChange = {}, onSwipe = {}, settings = settings)
            }
        }
        val step = { (compose.onNodeWithText("Camera").getBoundsInRoot().left - compose.onNodeWithText("Calendar").getBoundsInRoot().left).value }

        // Small apps with labels span 5 units of 16 dp, Large ones 6; three of either fit across 19.
        assertEquals("Home pinned", 3, iconsInFirstRow())
        assertEquals("Home", 80f, step(), 1f)
        compose.runOnUiThread { shown = drawerApps.copy(items = packed(drawerApps.grid, pinned)) }
        assertEquals("Apps pinned", 3, iconsInFirstRow())
        assertEquals("Apps", 96f, step(), 1f)
    }

    @Test
    fun eachDrawerUsesItsOwnIconSizeAndRowHeight() {
        val home = DEFAULT_HOME.copy(grid = DrawerGrid(iconSize = IconSize.Small, showLabels = true))
        val drawerApps = DEFAULT_DRAWER.copy(grid = DrawerGrid(iconSize = IconSize.Large, showLabels = false))
        // The list box has its own look, set to what each drawer's grid has.
        val bare = { grid: DrawerGrid -> AppBoxLook(AppBoxStyle.Bare, grid.iconSize, grid.showLabels) }
        var settings by mutableStateOf(LauncherSettings(drawers = listOf(home, drawerApps)).setBoxLook(ALL_APPS_BOX_ID, bare(drawerApps.grid)))
        val sections = listOf(Section.App(maps.key), widget(7, 1), ALL_APPS_ITEM)
        var shown by mutableStateOf(drawerApps.copy(items = packed(drawerApps.grid, sections)))
        compose.setContent {
            LauncherTheme {
                AppDrawer(shown, apps, query = "", onQueryChange = {}, onLaunch = {}, onSettingsChange = {}, onSwipe = {}, settings = settings)
            }
        }

        // Apps: Large icons without labels, so 11 rows.
        compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).onFirst().assertWidthIsEqualTo(56.dp)
        compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).onLast().assertWidthIsEqualTo(56.dp)
        compose.onNodeWithText("Maps").assertDoesNotExist()
        compose.onNodeWithTag("widget:7").assertRowsTall(1, drawerApps.grid)

        // Home: Small icons with labels, so 11 rows too, but of its own.
        compose.runOnUiThread {
            settings = settings.setBoxLook(ALL_APPS_BOX_ID, bare(home.grid))
            shown = home.copy(items = packed(home.grid, sections))
        }
        compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).onFirst().assertWidthIsEqualTo(40.dp)
        compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).onLast().assertWidthIsEqualTo(40.dp)
        compose.onAllNodesWithText("Maps").onFirst().assertIsDisplayed()
        compose.onNodeWithTag("widget:7").assertRowsTall(1, home.grid)
    }

    @Test
    fun drawerIconSizeFollowsSetting() {
        // A pinned app follows its drawer's grid, a list box its own look.
        val items = listOf(GridItem(Section.App(maps.key), 0, 0, 6, 6), GridItem(ALL_APPS_ITEM, 0, 6, 19, 24))
        setDrawer(
            LauncherSettings().setBoxLook(ALL_APPS_BOX_ID, AppBoxLook(iconSize = IconSize.Small)),
            DEFAULT_DRAWER.copy(grid = DrawerGrid(iconSize = IconSize.Large), items = items),
        )

        compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).onFirst()
            .assertWidthIsEqualTo(56.dp).assertHeightIsEqualTo(56.dp)
        compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).onLast().assertWidthIsEqualTo(40.dp)
    }

    private fun drawer(vararg sections: Any, background: DrawerBackground = DrawerBackground.Theme, grid: DrawerGrid = DrawerGrid()) =
        DrawerConfig("t", "Test", emptyMap(), background, packed(grid, *sections), grid)

    @Test
    fun searchPillIs56dpTall() {
        setDrawer()

        assertEquals(56f, compose.onNodeWithTag(SearchFieldTag).getBoundsInRoot().height.value, 0.1f)
    }

    @Test
    fun itemsDrawInReadingOrderOfTheirCells() {
        // All apps first in the list, but on the rows below Search.
        setDrawer(drawer = DrawerConfig("t", "Test", emptyMap(), DrawerBackground.Theme, listOf(GridItem(ALL_APPS_ITEM, 0, 4, 19, 30), GridItem(Section.Search, 0, 0, 19, 4))))

        val grid = compose.onNodeWithTag(AllAppsTag).assertIsDisplayed().getBoundsInRoot()
        val field = compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed().getBoundsInRoot()
        assertTrue("search ${field.bottom} should be above grid ${grid.top}", field.bottom <= grid.top)
    }

    @Test
    fun allAppsTallerThanTheRowsIsCutToTheRowsLeft() {
        val items = listOf(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 19, 60))
        setDrawer(drawer = DrawerConfig("t", "Test", emptyMap(), DrawerBackground.Theme, items))

        val all = compose.onNodeWithTag(AllAppsTag).assertIsDisplayed().getBoundsInRoot()
        // All of the 48 unit rows left.
        assertDp("height", 48 * (screen.height - 16f) / autoGridSize(screen).second, all.height)
        val field = compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed().getBoundsInRoot()
        assertTrue("search ${field.bottom} should be above grid ${all.top}", field.bottom <= all.top)
        // Only what is drawn is cut: the saved height is still 60 units.
        assertEquals(60, saved.drawers.first { it.id == "t" }.items[1].height)
    }

    @Test
    fun sectionsRenderInOrder() {
        setDrawer(drawer = drawer(ALL_APPS_ITEM, Section.Search))

        val grid = compose.onNodeWithTag(AllAppsTag).assertIsDisplayed().getBoundsInRoot()
        val field = compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed().getBoundsInRoot()
        assertTrue("search ${field.top} should be below grid ${grid.top}", field.top > grid.top)
        // The grid takes the height the field leaves.
        assertTrue(field.top >= grid.bottom)
    }

    @Test
    fun searchAtBottomStillFiltersAndEnterLaunches() {
        setDrawer(drawer = drawer(ALL_APPS_ITEM, Section.Search))
        compose.onNodeWithTag(SearchFieldTag).assertIsNotFocused()
        search("ma")

        compose.onNode(appLabel("Maps")).assertIsDisplayed()
        compose.onNodeWithText("Camera").assertDoesNotExist()
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(maps), launched)
    }

    @Test
    fun drawerWithoutSearchHasNoField() {
        setDrawer(drawer = drawer(ALL_APPS_ITEM))

        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
        compose.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun drawerWithoutAllAppsShowsNoGrid() {
        setDrawer(drawer = drawer(Section.Search))

        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        compose.onNodeWithTag(AllAppsTag).assertDoesNotExist()
        compose.onNodeWithText("Maps").assertDoesNotExist()
        // Nothing scrolls.
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertDoesNotExist()
    }

    @Test
    fun widgetSectionRendersBetweenOthers() {
        setDrawer(drawer = drawer(Section.Search, widget(7, 2), ALL_APPS_ITEM))

        val field = compose.onNodeWithTag(SearchFieldTag).getBoundsInRoot()
        val widget = compose.onNodeWithTag("widget:7").assertIsDisplayed().assertRowsTall(2, DrawerGrid()).getBoundsInRoot()
        val grid = compose.onNodeWithTag(AllAppsTag).getBoundsInRoot()
        assertTrue("widget ${widget.top} should be below search ${field.bottom}", widget.top >= field.bottom)
        assertTrue("grid ${grid.top} should be below widget ${widget.bottom}", grid.top >= widget.bottom)
        // Both span the grid's full width.
        assertEquals(grid.left, widget.left)
        assertEquals(grid.right, widget.right)
    }

    @Test
    fun emptyDrawerBackCloses() {
        val settings = LauncherSettings(drawers = listOf(DEFAULT_HOME, DEFAULT_DRAWER.copy(items = emptyList())))
        compose.setContent {
            LauncherTheme {
                LauncherContent(apps, onLaunch = {}, homePresses = 0, settings = settings)
            }
        }
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithTag(DrawerTag).assertIsDisplayed()
        compose.onNodeWithTag(SearchFieldTag).assertDoesNotExist()
        compose.onNodeWithTag(AllAppsTag).assertDoesNotExist()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag(DrawerTag).assertDoesNotExist()
        compose.onNodeWithTag(HomeTag).assertIsDisplayed()
    }

    @Test
    fun widgetRowsFollowIconSizeBesideApp() {
        setDrawer(
            drawer = drawer(Section.App(apps[0].key), widget(7, 3), grid = DrawerGrid(iconSize = IconSize.Large, showLabels = false)),
        )

        // Three rows of Large icons without labels; the full-width widget goes below the app.
        val widget = compose.onNodeWithTag("widget:7").assertIsDisplayed()
            .assertRowsTall(3, DrawerGrid(iconSize = IconSize.Large, showLabels = false)).getBoundsInRoot()
        val app = compose.onNodeWithContentDescription(apps[0].label).assertIsDisplayed().getBoundsInRoot()
        assertTrue("widget ${widget.top} should be below the app ${app.bottom}", widget.top >= app.bottom)
    }

    @Test
    fun drawerShowsItsAppsInOrder() {
        setDrawer(drawer = drawer(Section.App(maps.key), Section.App("gone/gone.Main"), Section.App(camera.key), Section.Search))

        val first = compose.onNodeWithText("Maps").assertIsDisplayed().getBoundsInRoot()
        val second = compose.onNodeWithText("Camera").assertIsDisplayed().getBoundsInRoot()
        val field = compose.onNodeWithTag(SearchFieldTag).getBoundsInRoot()
        // The missing app's cell stays empty: Camera keeps its own, the one after it.
        assertEquals(first.top, second.top)
        assertEquals(first.right.value + first.width.value, second.left.value, 1f)
        assertTrue(field.top >= first.bottom)
        compose.onNodeWithText("Camera").performClick()
        assertEquals(listOf(camera), launched)
    }

    @Test
    fun searchFiltersAllAppsNotPinnedApps() {
        setDrawer(drawer = drawer(Section.App(maps.key), Section.Search, ALL_APPS_ITEM))
        search("cam")

        // Maps stays pinned above the search; the grid holds only Camera.
        compose.onAllNodes(appLabel("Maps")).assertCountEquals(1)
        compose.onNodeWithText("Camera").assertIsDisplayed()
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(camera), launched)
    }

    @Test
    fun widgetsSideBySideInColumns() {
        setDrawer(
            drawer = drawer(
                widget(7, 2, 2), widget(8, 1, 1), Section.App(maps.key),
                grid = DrawerGrid(IconSize.Small),
            ),
        )

        val left = compose.onNodeWithTag("widget:7").assertRowsTall(2, DrawerGrid(IconSize.Small)).getBoundsInRoot()
        val right = compose.onNodeWithTag("widget:8").assertRowsTall(1, DrawerGrid(IconSize.Small)).getBoundsInRoot()
        val app = compose.onNodeWithText("Maps").getBoundsInRoot()
        assertEquals(left.top, right.top)
        assertEquals(left.right, right.left)
        // Two and one Small apps wide, 5 units of 16 dp each: the 4 units left of the 19 hold no app.
        assertEquals(160.dp, left.width)
        assertEquals(80.dp, right.width)
        // The app fills the cell under the shorter widget, beside the taller one.
        assertTrue("app ${app.top} should be below ${right.bottom}", app.top >= right.bottom)
        assertTrue(app.top < left.bottom)
        assertTrue(app.left >= right.left)
    }

    @Test
    fun pinnedAppsSnapToUnitsBesideAllApps() {
        // Pinned apps take 6 units of 16 dp each, so they sit 96 dp apart; All apps spreads its three columns over its
        // 19 units, a little wider.
        setDrawer(drawer = drawer(*apps.map { Section.App(it.key) }.toTypedArray(), ALL_APPS_ITEM))

        val pinned = apps.take(3).map { compose.onAllNodesWithText(it.label)[0].getBoundsInRoot() }
        val listed = apps.take(3).map { compose.onAllNodesWithText(it.label)[1].getBoundsInRoot() }
        assertEquals(listOf(96f, 96f), pinned.zipWithNext { a, b -> (b.left - a.left).value })
        assertEquals(304f / 3, (listed[1].left - listed[0].left).value, 1f)
        assertEquals(pinned[0].left, listed[0].left)
    }

    // The free grid. On the 320 × 860 dp test screen a drawer's grid is 304 × 844 dp from (8, 8): 19 unit columns of
    // 16 dp and 52 unit rows of 844 / 52 = 16.23 dp, each stretched a little to fill it.

    /** One unit row of the test screen's grid, in dp. */
    private val unitRow = 844f / 52

    /** A drawer of [grid] holding [items] at their own cells. */
    private fun grid(vararg items: GridItem, grid: DrawerGrid = DrawerGrid(), gestures: Map<Gesture, String> = emptyMap()) =
        DrawerConfig("t", "Test", gestures, DrawerBackground.Theme, items.toList(), grid)

    /** App [entry] at unit ([column], [row]), as big as a default grid's app: 6 by 6 units. */
    private fun app(entry: AppEntry, column: Int, row: Int) = GridItem(Section.App(entry.key), column, row, 6, 6)

    private fun widgetAt(id: Int, column: Int, row: Int, width: Int = 1, height: Int = 1) = GridItem(Section.Widget(id), column, row, width, height)

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed().getBoundsInRoot()

    /**
     * Brings the node [matcher] finds in the All apps list into view: pages the list to it, or, on a list of one page,
     * which doesn't scroll, leaves it where it is.
     */
    private fun pageListTo(matcher: SemanticsMatcher) {
        val pager = compose.onAllNodes(hasScrollToNodeAction() and hasAnyAncestor(hasTestTag(AllAppsTag)))
        if (pager.fetchSemanticsNodes().isNotEmpty()) pager.onFirst().performScrollToNode(matcher)
    }

    /** Asserts [actual] is [expected] dp, to the pixel an even split leaves over. */
    private fun assertDp(message: String, expected: Float, actual: Dp) = assertEquals(message, expected, actual.value, 1f)

    @Test
    fun widgetAtTopLeftLeavesTheCellsBesideItEmpty() {
        setDrawer(drawer = grid(widgetAt(7, 0, 0, 12, 12), app(maps, 0, 30)))

        val clock = bounds("widget:7")
        assertDp("left", 8f, clock.left)
        assertDp("top", 8f, clock.top)
        assertDp("width", 12 * 16f, clock.width)
        assertDp("height", 12 * unitRow, clock.height)
        // Nothing beside it: the only other item, Maps, is on unit row 30, and nothing moved into the empty cells.
        val drawn = compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(1, drawn.size)
        val maps = compose.onNodeWithText("Maps").getBoundsInRoot()
        assertDp("Maps centred on unit rows 30 to 35", 8 + 33 * unitRow, (maps.top + maps.bottom) / 2)
        assertDp("Maps centred on units 0 to 5", 8 + 3 * 16f, (maps.left + maps.right) / 2)
    }

    @Test
    fun unitsSplitTheAreaIntoEqualCellsStretchedToFillIt() {
        // One unit each down the diagonal, and one in the last unit column and row.
        setDrawer(drawer = grid(*Array(5) { widgetAt(it, it, it) }, widgetAt(5, 18, 51)))

        for (r in 0 until 5) {
            val cell = bounds("widget:$r")
            assertDp("unit $r top", 8 + r * unitRow, cell.top)
            assertDp("unit $r height", unitRow, cell.height)
            assertDp("unit $r left", 8 + r * 16f, cell.left)
            assertDp("unit $r width", 16f, cell.width)
        }
        // The last unit ends at the grid's bottom right: 52 rows of 16 dp would leave 12 dp below.
        assertDp("right", 312f, bounds("widget:5").right)
        assertDp("bottom", 852f, bounds("widget:5").bottom)
    }

    @Test
    fun unitRowsDoNotFollowTheIconSize() {
        // 844 dp hold 52 units whatever the drawer's icon size and labels.
        var shown by mutableStateOf(DrawerGrid())
        compose.setContent {
            LauncherTheme { DrawerContent(grid(widgetAt(1, 3, 51), widgetAt(2, 3, 52), grid = shown), apps, "", {}, {}, {}) }
        }
        for (grid in listOf(DrawerGrid(), DrawerGrid(iconSize = IconSize.Large, showLabels = false), DrawerGrid(IconSize.Small))) {
            compose.runOnUiThread { shown = grid }
            // The last unit row ends at the grid's bottom; the row after it is past the grid, so its widget goes to the
            // first free cell.
            val last = bounds("widget:1")
            assertDp("$grid: last row's height", unitRow, last.height)
            assertDp("$grid: last row ends at the grid's bottom", 852f, last.bottom)
            assertDp("$grid: the widget past them moved to the top", 8f, bounds("widget:2").top)
        }
    }

    @Test
    fun itemBelowTheGridGoesToTheFirstFreeCell() {
        setDrawer(drawer = grid(widgetAt(7, 0, 0, 6, 6), app(maps, 0, 52)))

        val widget = bounds("widget:7")
        val maps = compose.onNodeWithText("Maps").assertIsDisplayed().getBoundsInRoot()
        // Unit row 52 is past the grid's 52 rows: Maps takes unit (6, 0), the first free place it fits.
        assertDp("Maps beside the widget", widget.right.value, maps.left)
        assertTrue("Maps ${maps.top} on row 0", maps.top >= widget.top && maps.bottom <= widget.bottom)
    }

    @Test
    fun itemThatFitsNowhereIsNotDrawn() {
        setDrawer(drawer = grid(widgetAt(7, 0, 0, 19, 52), app(maps, 2, 2)))

        bounds("widget:7")
        compose.onNodeWithText("Maps").assertDoesNotExist()
        compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun searchEightUnitsWideAtRowFortyIsDrawnInItsCells() {
        setDrawer(drawer = grid(GridItem(Section.Search, 4, 40, 8, 4), app(maps, 0, 0)))

        // Units (4, 40) to (11, 43): x 72 to 200 dp, y 657.2 to 722.2 dp. The field fills their width, centred in their
        // height.
        val field = bounds(SearchFieldTag)
        assertDp("left", 72f, field.left)
        assertDp("right", 200f, field.right)
        assertDp("centre", 8 + 42 * unitRow, (field.top + field.bottom) / 2)
        search("ma")
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(maps), launched)
    }

    @Test
    fun allAppsThreeAppsWideScrollsInsideItsBoxOnly() {
        setDrawer(
            drawer = grid(GridItem(ALL_APPS_ITEM, 0, 6, 18, 24), gestures = mapOf(Gesture.SwipeUp to "x", Gesture.SwipeDown to "y")),
            entries = many,
        )

        val box = bounds(AllAppsTag)
        assertDp("left", 8f, box.left)
        assertDp("width", 18 * 16f, box.width)
        assertDp("top", 8 + 6 * unitRow, box.top)
        assertDp("height: its 24 units", 24 * unitRow, box.height)
        // 18 units of 6-unit apps: a 3-column grid, its icons inside the box's columns.
        assertEquals(3, iconsInFirstRow())
        // Bounds in px, which are dp on the test screen's mdpi.
        val icons = compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
        assertTrue(icons.all { it.left >= box.left.value && it.right <= box.right.value })
        // Only All apps scrolls, and a swipe inside it scrolls it rather than leaving.
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(1)
        compose.onNodeWithTag(AllAppsTag).performTouchInput { swipeUp(startY = bottom - 10f, endY = top + 10f) }
        assertTrue("All apps should have scrolled", scrollOffset() > 0f)
        assertEquals(emptyList<Gesture>(), swipes)
        assertDp("the box stays put", 8 + 6 * unitRow, bounds(AllAppsTag).top)
    }

    /** The tops, in dp, of the rows of app icons shown inside the node tagged [tag], top to bottom. */
    private fun iconRowsIn(tag: String): List<Float> {
        val box = compose.onNodeWithTag(tag).getBoundsInRoot()
        // Bounds in px, which are dp on the test screen's mdpi.
        return compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
            .filter { it.top >= box.top.value && it.bottom <= box.bottom.value && it.left >= box.left.value && it.right <= box.right.value }
            .map { it.top }.distinct().sorted()
    }

    @Test
    fun anUndockedListBoxShowsTheRowsItsPlacementFitsNotItsSavedRows() {
        val settings = LauncherSettings().setBoxRows(ALL_APPS_BOX_ID, 2)
        val box = settings.appBox(ALL_APPS_BOX_ID)!!
        // Its saved 2 rows of 84 dp make 11 units; placed 22 units tall, it shows the 4 rows they fit, each a quarter of the box.
        assertEquals(11, box.copy(dock = DockEdge.Bottom).minUnits().second)
        setDrawer(settings, grid(GridItem(ALL_APPS_ITEM, 0, 0, 19, 22)), entries = many)
        assertEquals(4, box.rowsIn(22))
        val rows = iconRowsIn(AllAppsTag)
        assertEquals(4, rows.size)
        assertEquals(bounds(AllAppsTag).height.value / 4, rows[1] - rows[0], 1f)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_undockedBoxRows.png")
    }

    @Test
    fun aDockedBoxStillShowsItsSavedRows() {
        val settings = LauncherSettings(drawers = listOf(DEFAULT_HOME.copy(items = emptyList()), DEFAULT_DRAWER))
            .addAppBox("Dock", AppBoxKind.List(DEFAULT_LIST_GROUPS, false))
            .setDock("b1", DockEdge.Bottom).setDockOn("b1", HOME_ID, true).setBoxRows("b1", 2)
        compose.setContent {
            LauncherTheme {
                LauncherContent(many, onLaunch = {}, homePresses = 0, settings = settings)
            }
        }

        val rows = iconRowsIn(dockedBoxTag("b1"))
        assertEquals(2, rows.size)
        assertEquals(bounds(dockedBoxTag("b1")).height.value / 2, rows[1] - rows[0], 1f)
    }

    @Test
    fun verticalSwipeOnAnEmptyCellFiresTheDrawersGesture() {
        setDrawer(drawer = grid(app(maps, 0, 0), widgetAt(7, 18, 51), gestures = mapOf(Gesture.SwipeUp to "x", Gesture.SwipeDown to "y")))

        // Unit (12, 30) is empty.
        val x = 8 + 12.5f * 16
        val y = 8 + 30.5f * unitRow
        compose.onRoot().performTouchInput { swipe(Offset(x, y), Offset(x, y - 300f)) }
        compose.onRoot().performTouchInput { swipe(Offset(x, y), Offset(x, y + 300f)) }
        assertEquals(listOf(Gesture.SwipeUp, Gesture.SwipeDown), swipes)
    }

    /** Tells the drawer a keyboard [heightPx] tall covers the bottom of the window, or none for 0. */
    private fun keyboard(heightPx: Int) = insets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, heightPx))

    /** Gives the drawer window insets of [type], [insets] px, as the system would; Robolectric has none of its own. */
    private fun insets(type: Int, insets: Insets) = compose.runOnUiThread {
        val composeView = (compose.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0)
        val all = WindowInsetsCompat.Builder().setInsets(type, insets).setVisible(type, insets != Insets.NONE).build()
        ViewCompat.dispatchApplyWindowInsets(composeView, all)
    }

    /** Row edges of a 10-row grid as tall as the test screen's, in px (dp at mdpi). */
    private val tenRows = rowEdges(844, 10)

    /** A full-width pill on the test screen's unit grid, 4 units tall from unit row [row]. */
    private fun pillAt(row: Int) = GridItem(Section.Search, 0, row, 19, 4)

    /** The unit grid's row edges on the test screen, in px (dp at mdpi) from the grid's top, 8 px down. */
    private val unitEdges = rowEdges(844, 52)

    /**
     * How far a keyboard [heightPx] tall raises a Move up entry whose cell ends at unit row [bottomRow] with nothing under
     * it: as far as its bottom is under the keyboard's top, 860 - [heightPx] px down the window, 8 px less down the grid.
     */
    private fun rise(bottomRow: Int, heightPx: Int = 400) = (unitEdges[bottomRow] - (860 - heightPx - 8)).coerceAtLeast(0)

    /** The dp rect of [rect] [by] dp higher. */
    private fun raised(rect: DpRect, by: Int) = DpRect(rect.left, rect.top - by.dp, rect.right, rect.bottom - by.dp)

    @Test
    fun keyboardRaisesTheFocusedSearchJustEnoughAndTakesTheEmptySpaceFirst() {
        setDrawer(drawer = grid(widgetAt(7, 0, 0, 19, 5), pillAt(43)))
        val field = bounds(SearchFieldTag)
        val widget = bounds("widget:7")

        // Not focused: the keyboard covers Search, and nothing moves.
        keyboard(400)
        assertEquals(field, bounds(SearchFieldTag))
        keyboard(0)

        // Focused: Search's cell (unit rows 43 to 46) rises to end at the keyboard's top, 460 dp.
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
        assertDp("Search rose", field.top.value - rise(47), bounds(SearchFieldTag).top)
        // The widget above it, Move up by default, is far enough up that the keyboard takes the empty space between them first.
        assertEquals("the widget stays", widget, bounds("widget:7"))

        // A keyboard that leaves Search clear (it ends at 770.8 dp) moves nothing.
        keyboard(40)
        assertEquals(field, bounds(SearchFieldTag))
        keyboard(400)
        keyboard(0)
        assertEquals(field, bounds(SearchFieldTag))
        assertEquals(widget, bounds("widget:7"))
    }

    /**
     * A drawer with All apps on unit rows 30 to 47 and the pill under it on 48 to 51, both 13 units wide, and widget 7
     * beside them, 6 units wide on rows 30 to 47; its widget look a card, so it draws.
     */
    private fun pillUnderABoxBesideAWidget(widgetRule: KeyboardRule? = null) {
        val drawer = grid(GridItem(ALL_APPS_ITEM, 0, 30, 13, 18), GridItem(Section.Search, 0, 48, 13, 4), widgetAt(7, 13, 30, 6, 18).copy(keyboardRule = widgetRule))
        setDrawer(settings = LauncherSettings().setWidgetLook(7, ItemLook(style = AppBoxStyle.Card, opaque = true)), drawer = drawer)
        fullKeyboard(400)
    }

    @Test
    fun byDefaultThePillAndTheBoxAboveItRiseTogetherAndAWidgetBesideThemStays() {
        pillUnderABoxBesideAWidget()
        val field = bounds(SearchFieldTag)
        val box = bounds(AllAppsTag)
        val widget = bounds("widget:7")

        keyboardUp()
        // The pill's cell ends at the grid's bottom: both rise as far as the keyboard's top is above it, keeping their size.
        val up = rise(52)
        assertDp("the pill rose", field.top.value - up, bounds(SearchFieldTag).top)
        assertEquals("the box rose with it", raised(box, up), bounds(AllAppsTag))
        // The widget shares no column with the pill, so it stays where it is, under the keyboard.
        assertEquals("the widget stays", widget, bounds("widget:7"))

        keyboard(0)
        assertEquals(field, bounds(SearchFieldTag))
        assertEquals(box, bounds(AllAppsTag))
    }

    /** The colour of the window's pixel at [x], [y] (px, dp at mdpi). */
    private fun pixelAt(x: Float, y: Float): Int {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap.getPixel(x.toInt(), y.toInt())
    }

    @Test
    fun aHideWidgetFadesAsTheKeyboardComesUpAndStaysPut() {
        pillUnderABoxBesideAWidget(KeyboardRule.Hide)
        val widget = bounds("widget:7")
        val middle = middle(widget)
        val card = pixelAt(middle.x, middle.y)
        // The drawer's background, in the empty unit rows above everything.
        val background = pixelAt(middle.x, 8 + 10 * unitRow)
        assertNotEquals("the card draws", background, card)

        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(200)
        val half = pixelAt(middle.x, middle.y)
        assertNotEquals("half faded, not whole", card, half)
        assertNotEquals("half faded, not gone", background, half)
        keyboard(400)
        assertEquals("faded out all the way", background, pixelAt(middle.x, middle.y))
        assertEquals("in its cell all the way", widget, bounds("widget:7"))

        keyboard(0)
        assertEquals("whole again", card, pixelAt(middle.x, middle.y))
    }

    @Test
    fun aDrawerWhoseFieldNeverTookFocusDoesNotMoveWithTheKeyboard() {
        pillUnderABoxBesideAWidget(KeyboardRule.Hide)
        val field = bounds(SearchFieldTag)
        val box = bounds(AllAppsTag)
        val middle = middle(bounds("widget:7"))
        val card = pixelAt(middle.x, middle.y)

        for (height in listOf(200, 400)) {
            keyboard(height)
            assertEquals("the pill at $height", field, bounds(SearchFieldTag))
            assertEquals("the box at $height", box, bounds(AllAppsTag))
            assertEquals("the Hide widget whole at $height", card, pixelAt(middle.x, middle.y))
        }
    }

    @Test
    fun aStayBoxStaysAsThePillRisesAndFadesOnceThePillReachesIt() {
        // All apps, Stay, on unit rows 16 to 35, with empty rows 36 to 43 under it and the pill on 44 to 47.
        val drawer = grid(GridItem(ALL_APPS_ITEM, 0, 16, 19, 20, keyboardRule = KeyboardRule.Stay), pillAt(44))
        setDrawer(drawer = drawer, iconColors = mapOf(apps[0] to red))
        fullKeyboard(400)
        val field = bounds(SearchFieldTag)
        val box = bounds(AllAppsTag)
        val calendar = appCell(apps[0])
        assertTrue("Calendar drawn whole", showsColor(red, calendar))

        // A low keyboard raises the pill into the empty rows only: the box is as it was.
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(100)
        assertDp("the pill rose", field.top.value - rise(48, 100), bounds(SearchFieldTag).top)
        assertEquals(box, bounds(AllAppsTag))
        assertTrue("Calendar still whole", showsColor(red, calendar))

        // All the way up the pill rises past the empty rows into the box, which stays where it is, fading.
        keyboard(400)
        assertDp("the pill rose", field.top.value - rise(48), bounds(SearchFieldTag).top)
        assertTrue("the pill over the box", bounds(SearchFieldTag).top < box.bottom)
        assertEquals("the box stays", box, bounds(AllAppsTag))
        assertFalse("Calendar faded", showsColor(red, calendar))
        compose.onRoot().performTouchInput { click(middle(calendar)) }
        assertEquals("a faded box takes no tap", emptyList<AppEntry>(), launched)
    }

    @Test
    fun aShrinkBoxGivesUpItsBottomToTheRisingPillUntilItsLeast() {
        // All apps, Shrink, on unit rows 16 to 43, right above the pill on 44 to 47.
        val entry = GridItem(ALL_APPS_ITEM, 0, 16, 19, 28, keyboardRule = KeyboardRule.Shrink)
        setDrawer(drawer = grid(entry, pillAt(44)), entries = many)
        fullKeyboard(400)
        val box = bounds(AllAppsTag)
        val rowsDown = allAppsRows().size
        val least = LauncherSettings().shrinkMinUnits(entry, SearchConfig())
        assertTrue("its least, $least units, under its 28", least in 1 until 14)

        // A 300 px keyboard: the pill rises and the box's bottom with it, its top where it was, and fewer rows inside.
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(300)
        val shrunk = bounds(AllAppsTag)
        assertDp("its top stays", box.top.value, shrunk.top)
        assertDp("its bottom rose with the pill", box.bottom.value - rise(48, 300), shrunk.bottom)
        val rowsShrunk = allAppsRows().size
        assertTrue("fewer rows, $rowsShrunk under $rowsDown", rowsShrunk < rowsDown)

        // A 700 px keyboard would leave it under its least: it keeps that height and rises.
        keyboard(700)
        val pushed = unclipped(AllAppsTag)
        assertDp("its bottom on the pill's top", 8 + unitEdges[44] - rise(48, 700).toFloat(), pushed.bottom)
        assertDp("its least height", (unitEdges[16 + least] - unitEdges[16]).toFloat(), pushed.height)
        assertTrue("its top rose", pushed.top < box.top - 1.dp)

        keyboard(0)
        assertEquals(box, bounds(AllAppsTag))
        assertEquals(rowsDown, allAppsRows().size)
    }

    @Test
    fun thePillFollowsTheKeyboardBackDown() {
        // Focus goes while the keyboard is still up: the pill stays up with it, and comes down as it goes.
        lateinit var focus: FocusManager
        compose.setContent {
            focus = LocalFocusManager.current
            LauncherTheme { DrawerContent(grid(pillAt(43)), apps, "", {}, {}, {}) }
        }
        val field = bounds(SearchFieldTag)
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
        val up = bounds(SearchFieldTag)
        assertTrue("the field rose", up.top < field.top)
        compose.runOnUiThread { focus.clearFocus(force = true) }
        compose.onNodeWithTag(SearchFieldTag).assertIsNotFocused()
        assertDp("still up while the keyboard is", up.top.value, bounds(SearchFieldTag).top)
        keyboard(200)
        val half = bounds(SearchFieldTag)
        assertTrue("on its way down with the keyboard", half.top > up.top && half.top < field.top)
        keyboard(0)
        assertEquals(field, bounds(SearchFieldTag))

        // Once down, a keyboard that comes up for anything else doesn't move it.
        keyboard(400)
        assertEquals(field, bounds(SearchFieldTag))
    }

    @Test
    fun thePillStaysWhereTheKeyboardPutsItWhateverIsTyped() {
        compose.setContent {
            var query by remember { mutableStateOf("") }
            LauncherTheme { DrawerContent(grid(pillAt(43)), apps, query, { query = it }, {}, {}) }
        }
        val field = bounds(SearchFieldTag)
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
        val blank = bounds(SearchFieldTag)
        assertDp("risen", field.top.value - rise(47), blank.top)

        search("1+1")
        assertEquals(blank, bounds(SearchFieldTag))
    }

    @Test
    fun aPillThatOpensAnotherDrawerNeverMoves() {
        compose.setContent {
            LauncherTheme { DrawerContent(grid(pillAt(43)), apps, "", {}, {}, {}, onSearchTap = {}) }
        }
        val pill = bounds(SearchTapTag)
        keyboard(400)
        assertEquals(pill, bounds(SearchTapTag))
    }

    @Test
    fun keyboardProgressGoesFromNoKeyboardToItsFullHeight() {
        assertEquals(0f, keyboardProgress(0, 400), 0f)
        assertEquals(0.5f, keyboardProgress(200, 400), 0f)
        assertEquals(1f, keyboardProgress(400, 400), 0f)
        assertEquals("clamped above the full height", 1f, keyboardProgress(520, 400), 0f)
    }

    @Test
    fun lerpCellRectMovesCornerAndSizeInAStraightLine() {
        val xs = gridEdges(304, 4)
        // From a 4 × 6 box at (0, 0) to a 4 × 2 one at (0, 1) of the 10-row grid.
        val from = GridItem(ALL_APPS_ITEM, 0, 0, 4, 6)
        val to = GridItem(ALL_APPS_ITEM, 0, 1, 4, 2)
        assertEquals(IntRect(0, 0, 304, tenRows[6]), lerpCellRect(xs, tenRows, from, to, 0f))
        assertEquals(IntRect(0, tenRows[1], 304, tenRows[3]), lerpCellRect(xs, tenRows, from, to, 1f))
        val half = lerpCellRect(xs, tenRows, from, to, 0.5f)
        assertEquals(IntRect(0, (tenRows[1] / 2f).roundToInt(), 304, (tenRows[1] / 2f).roundToInt() + ((tenRows[6] + tenRows[3] - tenRows[1]) / 2f).roundToInt()), half)
        // A cell two columns wide moving two columns over keeps its width all the way.
        val narrow = GridItem(Section.Search, 0, 8, 2, 1)
        val moved = GridItem(Section.Search, 2, 0, 2, 1)
        for (p in listOf(0f, 0.25f, 0.5f, 1f)) assertEquals("width at $p", xs[2] - xs[0], lerpCellRect(xs, tenRows, narrow, moved, p).width)
        assertEquals(IntRect(xs[1], (tenRows[8] / 2f).roundToInt(), xs[3], (tenRows[8] / 2f).roundToInt() + ((tenRows[9] - tenRows[8] + tenRows[1]) / 2f).roundToInt()), lerpCellRect(xs, tenRows, narrow, moved, 0.5f))
    }

    /**
     * A drawer with a keyboard layout: All apps on unit rows 0 to 29, Maps on 30 to 35 and Search on 40 to 43, and with
     * the keyboard up Search on rows 0 to 3, All apps on rows 4 to 15, and no Maps.
     */
    private val withKeyboardLayout = grid(GridItem(ALL_APPS_ITEM, 0, 0, 19, 30), app(maps, 0, 30), pillAt(40))
        .copy(keyboard = listOf(pillAt(0), GridItem(ALL_APPS_ITEM, 0, 4, 19, 12)))

    /** Saves [heightPx] as the keyboard's full height on the portrait test screen, as the launcher does once it came up. */
    private fun fullKeyboard(heightPx: Int) = KeyboardHeight.from(compose.activity).save(Configuration.ORIENTATION_PORTRAIT, heightPx)

    /** Types [text] and lets the search screen come all the way up, over its 200 ms. */
    private fun typeAndSettle(text: String) {
        search(text)
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
    }

    /**
     * How far a 400 px keyboard raises [withKeyboardLayout]'s All apps and Maps, focused with nothing typed: as far as
     * its pill rises, less the 4 empty unit rows between Maps and the pill, which the keyboard takes first. The same for
     * [searchOnlyBox]'s box R, on rows 20 to 35 over a pill on 40.
     */
    private val normalRise get() = rise(44) - (unitEdges[40] - unitEdges[36])

    /** The dp rect of the node tagged [tag], unclipped where the keyboard pushes it past the window's top (px are dp at mdpi). */
    private fun unclipped(tag: String): DpRect = compose.onNodeWithTag(tag).fetchSemanticsNode().let { node ->
        DpRect(node.positionInRoot.x.dp, node.positionInRoot.y.dp, (node.positionInRoot.x + node.size.width).dp, (node.positionInRoot.y + node.size.height).dp)
    }

    /** Whether the window shows a pixel of [color] inside [rect] (dp, px at mdpi). */
    private fun showsColor(color: Int, rect: DpRect): Boolean {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return (rect.top.value.toInt() until rect.bottom.value.toInt()).any { y ->
            (rect.left.value.toInt() until rect.right.value.toInt()).any { x -> bitmap.getPixel(x, y) == color }
        }
    }

    @Test
    fun focusedWithNothingTypedTheDrawerKeepsItsNormalLayoutAsTheKeyboardLeavesIt() {
        val room = KeyboardRoom()
        setDrawer(drawer = withKeyboardLayout, keyboardRoom = room)
        fullKeyboard(400)
        val normal = unclipped(AllAppsTag)

        keyboardUp()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_focusedBlankRisen.png")
        // All apps keeps its 30 units, pushed up by Maps, which the pill pushes once it has risen through the empty rows.
        val risen = unclipped(AllAppsTag)
        assertDp("All apps rose", normal.top.value - normalRise, risen.top)
        assertDp("All apps keeps its height", normal.height.value, risen.height)
        assertDp("All apps keeps its width", normal.width.value, risen.width)
        assertTrue("the field ends above the keyboard", bounds(SearchFieldTag).bottom.value <= 460.5f)
        // Maps, which the keyboard layout leaves out, is still there, risen with All apps.
        compose.onRoot().performTouchInput { click(Offset(56f, 8 + 33 * unitRow - normalRise)) }
        assertEquals(listOf(maps), launched)
        // The docks don't fade yet.
        assertEquals(0f, compose.runOnUiThread<Float?> { room.fade?.invoke() })
    }

    @Test
    fun typedTheSearchScreenMakesWayForTheKeyboardAndIsAsDrawnWithItDown() {
        // A search screen with the pill at the bottom, unit rows 48 to 51, and All apps right above it on 0 to 47.
        setDrawer(drawer = withKeyboardLayout.copy(keyboard = listOf(GridItem(Section.Search, 0, 48, 19, 4), GridItem(ALL_APPS_ITEM, 0, 0, 19, 48))))
        fullKeyboard(400)
        keyboardUp()
        typeAndSettle("a")
        // Both Move up by default: the pill rises to the keyboard's top, and pushes All apps up as far.
        val field = bounds(SearchFieldTag)
        assertDp("the pill's centre risen", 8 + unitEdges[50] - rise(52).toFloat(), (field.top + field.bottom) / 2)
        val box = unclipped(AllAppsTag)
        assertDp("All apps pushed", 8f - rise(52), box.top)
        assertDp("All apps keeps its 48 units", unitEdges[48].toFloat(), box.height)

        // The keyboard down, still typed: each exactly at its cells.
        keyboard(0)
        val down = bounds(SearchFieldTag)
        assertDp("the pill centred in unit rows 48 to 51", 8 + unitEdges[50].toFloat(), (down.top + down.bottom) / 2)
        assertEquals("All apps in unit rows 0 to 47", DpRect(8.dp, 8.dp, 312.dp, (8 + unitEdges[48]).dp), bounds(AllAppsTag))
    }

    @Test
    fun theFirstTypedCharacterEasesTheDrawerIntoItsSearchScreenAndClearingEasesItBack() {
        setDrawer(drawer = withKeyboardLayout)
        fullKeyboard(400)
        keyboardUp()
        val risen = unclipped(AllAppsTag)
        val cell = rowsRect(4, 16)

        compose.mainClock.autoAdvance = false
        search("a")
        compose.mainClock.advanceTimeBy(100)
        val easing = unclipped(AllAppsTag)
        assertTrue("on its way, ${easing.top} between ${risen.top} and ${cell.top}", easing.top > risen.top + 1.dp && easing.top < cell.top - 1.dp)
        assertTrue("on its way, ${easing.height} between ${cell.height} and ${risen.height}", easing.height > cell.height + 1.dp && easing.height < risen.height - 1.dp)
        compose.mainClock.advanceTimeBy(200)
        val up = unclipped(AllAppsTag)
        assertDp("at its keyboard cell", cell.top.value, up.top)
        assertDp("its 12 units", cell.height.value, up.height)

        // Cleared with the keyboard still up, it eases back to its risen normal place.
        compose.onNodeWithTag(SearchFieldTag).performTextClearance()
        compose.mainClock.advanceTimeBy(100)
        val back = unclipped(AllAppsTag)
        assertTrue("on its way back, ${back.top} between ${risen.top} and ${cell.top}", back.top > risen.top + 1.dp && back.top < cell.top - 1.dp)
        compose.mainClock.advanceTimeBy(200)
        compose.mainClock.autoAdvance = true
        assertEquals("back at its risen normal bounds", risen, unclipped(AllAppsTag))
    }

    @Test
    fun withTheKeyboardUpTheDrawerIsInItsKeyboardLayout() {
        val room = KeyboardRoom()
        val red = android.graphics.Color.RED
        setDrawer(drawer = withKeyboardLayout, iconColors = mapOf(maps to red), keyboardRoom = room)
        fullKeyboard(400)
        val mapsCell = DpRect(8.dp, (8 + 30 * unitRow).dp, 104.dp, (8 + 36 * unitRow).dp)
        val onMaps = Offset(56f, 8 + 33 * unitRow)
        assertTrue("Maps shows", showsColor(red, mapsCell))
        compose.onRoot().performTouchInput { click(onMaps) }
        assertEquals(listOf(maps), launched)
        launched.clear()

        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
        typeAndSettle("a")
        // Search fills its keyboard cell, unit rows 0 to 3.
        val field = bounds(SearchFieldTag)
        assertDp("left", 8f, field.left)
        assertDp("right", 312f, field.right)
        assertDp("centre", 8 + 2 * unitRow, (field.top + field.bottom) / 2)
        // All apps fills unit rows 4 to 15, right under the pill's.
        val box = bounds(AllAppsTag)
        assertDp("left", 8f, box.left)
        assertDp("width", 304f, box.width)
        assertDp("top", 8 + 4 * unitRow, box.top)
        assertDp("height: its 12 units", 12 * unitRow, box.height)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_keyboardLayout.png")
        // Maps, left out, has faded out all the way and takes no tap.
        assertFalse("Maps faded out", showsColor(red, mapsCell))
        compose.onRoot().performTouchInput { click(onMaps) }
        assertEquals(emptyList<AppEntry>(), launched)
        // The bottom docks fade as far as the drawer went, so all the way.
        assertEquals(1f, compose.runOnUiThread<Float?> { room.fade?.invoke() })

        // Cleared and down, it is the normal layout again.
        compose.onNodeWithTag(SearchFieldTag).performTextClearance()
        keyboard(0)
        compose.mainClock.advanceTimeBy(300)
        assertTrue("Maps back", showsColor(red, mapsCell))
        assertDp("All apps back at the top", 8f, bounds(AllAppsTag).top)
        assertDp("All apps its 30 units again", 30 * unitRow, bounds(AllAppsTag).height)
    }

    @Test
    fun midwayIntoTheSearchScreenABoxIsBetweenItsCellsAndKeepsItsWidth() {
        setDrawer(drawer = withKeyboardLayout)
        fullKeyboard(400)
        compose.onNodeWithTag(SearchFieldTag).performClick()
        compose.mainClock.autoAdvance = false
        search("a")
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_keyboardLayoutHalfway.png")

        val box = bounds(AllAppsTag)
        compose.mainClock.autoAdvance = true
        assertDp("left", 8f, box.left)
        assertDp("width", 304f, box.width)
        // Some way from 30 units to 12, and as far from unit row 0 to 4: corner and size move together.
        val p = (30 * unitRow - box.height.value) / (18 * unitRow)
        assertTrue("height ${box.height} between 12 and 30 units", p > 0.05f && p < 0.95f)
        assertDp("top", 8 + 4 * unitRow * p, box.top)
    }

    /**
     * The tops, in dp, of the rows of apps All apps shows, top to bottom, after checking each app's cell lies inside the
     * box, so no row is cut off or squeezed past its edges.
     */
    private fun allAppsRows(): List<Float> {
        val box = bounds(AllAppsTag)
        val cells = compose.onAllNodes(hasText("App ", substring = true) and hasAnyAncestor(hasTestTag(AllAppsTag))).fetchSemanticsNodes().map { it.boundsInRoot }
        assertTrue("All apps shows apps", cells.isNotEmpty())
        for (cell in cells) {
            assertTrue(
                "cell $cell inside the box $box",
                cell.left >= box.left.value - 0.5f && cell.right <= box.right.value + 0.5f && cell.top >= box.top.value - 0.5f && cell.bottom <= box.bottom.value + 0.5f,
            )
        }
        return cells.map { it.top }.distinct().sorted()
    }

    @Test
    fun withTheKeyboardUpABoxShowsTheRowsItsKeyboardCellFits() {
        val box = LauncherSettings().appBox(ALL_APPS_BOX_ID)!!
        val up = box.rowsIn(12)
        val down = box.rowsIn(30)
        assertTrue("fewer rows fit 12 units than 30", up in 2 until down)
        // Its Search with item takes the bar out of the box, so every row it shows is apps.
        setDrawer(drawer = searchScreen(searchWithAt16), entries = many)
        fullKeyboard(400)
        val normal = allAppsRows()
        assertEquals(down, normal.size)
        val normalPitch = normal[1] - normal[0]

        // Midway in, with the keyboard still down so nothing rises, the fewer of the two.
        compose.onNodeWithTag(SearchFieldTag).performClick()
        compose.mainClock.autoAdvance = false
        search("a")
        compose.mainClock.advanceTimeBy(100)
        assertEquals(minOf(up, down), allAppsRows().size)
        compose.mainClock.advanceTimeBy(200)
        compose.mainClock.autoAdvance = true

        keyboard(400)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_keyboardLayoutRows.png")
        val keyboardRows = allAppsRows()
        assertEquals("rows in its 12 units", up, keyboardRows.size)
        assertTrue("rows ${keyboardRows[1] - keyboardRows[0]} dp apart, not crammed under $normalPitch", keyboardRows[1] - keyboardRows[0] >= normalPitch - 0.5f)

        compose.onNodeWithTag(SearchFieldTag).performTextClearance()
        keyboard(0)
        compose.mainClock.advanceTimeBy(300)
        assertEquals(down, allAppsRows().size)
    }

    @Test
    fun withTheKeyboardUpABoxInADrawerWithoutAKeyboardLayoutKeepsItsRows() {
        // The pill on unit rows 30 to 33 ends right above a 300 px keyboard, so nothing rises.
        setDrawer(drawer = grid(GridItem(ALL_APPS_ITEM, 0, 0, 19, 30), pillAt(30)), entries = many)
        fullKeyboard(300)
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(300)
        assertEquals(LauncherSettings().appBox(ALL_APPS_BOX_ID)!!.rowsIn(30), allAppsRows().size)
    }

    @Test
    fun withTheKeyboardUpABoxTheKeyboardLayoutLeavesOutKeepsItsRows() {
        // It stays in its cell, fading.
        setDrawer(drawer = grid(GridItem(ALL_APPS_ITEM, 0, 0, 19, 30), pillAt(40)).copy(keyboard = listOf(pillAt(0))), entries = many)
        fullKeyboard(400)
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
        typeAndSettle("a")
        assertEquals(LauncherSettings().appBox(ALL_APPS_BOX_ID)!!.rowsIn(30), allAppsRows().size)
    }

    @Test
    fun aWidgetMovesToItsKeyboardCellWithoutResizing() {
        // 12 units tall at unit row 0, and 6 at row 4 in the keyboard layout: it moves there at its own size.
        setDrawer(drawer = grid(widgetAt(7, 0, 0, 19, 12), pillAt(40)).copy(keyboard = listOf(pillAt(0), widgetAt(7, 0, 4, 19, 6))))
        fullKeyboard(400)
        val widget = bounds("widget:7")
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
        typeAndSettle("a")

        val moved = bounds("widget:7")
        assertDp("below the pill's rows", 8 + 4 * unitRow, moved.top)
        assertEquals(widget.height, moved.height)
        assertEquals(widget.width, moved.width)
    }

    // ---- The search screen: held while anything is typed, and its Search with and Quick results items ----

    /** [withKeyboardLayout] with [searchOnly] in its search screen too, searching with [search]. */
    private fun searchScreen(vararg searchOnly: GridItem, search: SearchConfig = SearchConfig()) =
        withKeyboardLayout.copy(keyboard = withKeyboardLayout.keyboard!! + searchOnly, search = search)

    /** A search screen with both a Search with and a Quick results item. */
    private val bothItems get() = searchScreen(searchWithAt16, quickResultsAt20)

    /** A Search with entry on the search screen's unit rows 16 to 19, right under All apps there. */
    private val searchWithAt16 = GridItem(Section.SearchWith, 0, 16, 19, 4)

    /** A Quick results entry on the search screen's unit rows 20 to 31: 194.8 dp, four 48 dp lines. */
    private val quickResultsAt20 = GridItem(Section.QuickResults, 0, 20, 19, 12)

    /** The dp rect of unit rows [fromRow] up to [toRow] across the whole grid. */
    private fun rowsRect(fromRow: Int, toRow: Int) = DpRect(8.dp, (8 + fromRow * unitRow).dp, 312.dp, (8 + toRow * unitRow).dp)

    private fun assertInside(message: String, inner: DpRect, outer: DpRect) = assertTrue(
        "$message: $inner inside $outer",
        inner.left >= outer.left - 1.dp && inner.right <= outer.right + 1.dp && inner.top >= outer.top - 1.dp && inner.bottom <= outer.bottom + 1.dp,
    )

    /** How many nodes tagged [tag] lie in the first list box. */
    private fun inTheBox(tag: String) = compose.onAllNodes(hasTestTag(tag) and hasAnyAncestor(hasTestTag(AllAppsTag))).fetchSemanticsNodes().size

    @Test
    fun theSearchScreenStaysWhileAnythingIsTypedAndEasesBackOnceCleared() {
        setDrawer(drawer = withKeyboardLayout)
        fullKeyboard(400)
        val normal = bounds(AllAppsTag)
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
        typeAndSettle("a")
        val up = bounds(AllAppsTag)
        assertDp("in its keyboard cell", 8 + 4 * unitRow, up.top)

        keyboard(0)
        assertEquals("the box stays in its keyboard cell with the keyboard down", up, bounds(AllAppsTag))

        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(SearchFieldTag).performTextClearance()
        compose.mainClock.advanceTimeBy(100)
        val easing = bounds(AllAppsTag)
        assertTrue("on its way back, ${easing.top} between ${normal.top} and ${up.top}", easing.top > normal.top + 1.dp && easing.top < up.top - 1.dp)
        compose.mainClock.advanceTimeBy(300)
        compose.mainClock.autoAdvance = true
        assertEquals("back at its normal cell", normal, bounds(AllAppsTag))
    }

    @Test
    fun theSearchWithItemShowsTheBarInItsCellInsteadOfTheBox() {
        setDrawer(drawer = searchScreen(searchWithAt16))
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()

        search("maps")
        compose.onAllNodesWithTag(SearchWithBarTag).assertCountEquals(1)
        assertInside("the bar", bounds(SearchWithBarTag), rowsRect(16, 20))
        assertEquals("no bar in the box", 0, inTheBox(SearchWithBarTag))
        assertEquals(listOf("Search Google", "Search YouTube", "Search Maps", "Search Play Store", "Search Wikipedia"), barIcons())
        // The box still shows its app match.
        compose.onNode(hasText("Maps") and hasAnyAncestor(hasTestTag(AllAppsTag))).assertIsDisplayed()

        compose.onNodeWithTag(SearchFieldTag).performTextClearance()
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
        compose.onNodeWithTag(SearchWithListTag).assertDoesNotExist()
    }

    @Test
    fun theSearchWithItemFadesInOnceSomethingIsTyped() {
        setDrawer(drawer = searchScreen(searchWithAt16))
        compose.mainClock.autoAdvance = false
        search("maps")
        compose.mainClock.advanceTimeBy(50)
        val bar = bounds(SearchWithBarTag)
        // The "Search with" label, 16 dp in, before the icons, which load on their own.
        val label = DpRect(bar.left + 16.dp, bar.top, bar.left + 90.dp, bar.bottom)
        val fading = windowPixels(label)
        compose.mainClock.autoAdvance = true
        compose.mainClock.advanceTimeBy(300)
        assertEquals("in place", bar, bounds(SearchWithBarTag))
        assertFalse("still fading in 50 ms after the first letter", fading.contentEquals(windowPixels(label)))
    }

    /** The window's pixels inside [rect] (dp, px at mdpi), as drawn now. */
    private fun windowPixels(rect: DpRect): IntArray {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        val left = rect.left.value.toInt()
        val top = rect.top.value.toInt()
        val width = rect.width.value.toInt()
        val height = rect.height.value.toInt()
        return IntArray(width * height).also { bitmap.getPixels(it, 0, width, left, top, width, height) }
    }

    @Test
    fun theSearchWithItemAsAListOpensTheEngineAndClearsTheQuery() {
        defaultBrowser("org.browser")
        setDrawer(drawer = searchScreen(searchWithAt16, search = SearchConfig(withStyle = SearchWithStyle.List)))
        search("maps")

        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
        assertInside("the list", bounds(SearchWithListTag), rowsRect(16, 20))
        assertEquals("no list in the box", 0, inTheBox(SearchWithListTag))
        compose.onAllNodesWithTag(SearchWithLineTag).onFirst().performClick()

        assertEquals("https://www.google.com/search?q=maps", shadowOf(compose.activity).nextStartedActivity.dataString)
        assertQuery("")
        compose.onNodeWithTag(SearchWithListTag).assertDoesNotExist()
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
    }

    @Test
    fun theQuickResultsItemShowsTheCalculatorAndShortcutLinesInsteadOfTheBox() {
        shortcutIndex = listOf("incog one", "incog two", "incog three", "incog four", "incog five").mapIndexed { i, l -> IndexedShortcut("chrome", "s$i", l, null, null) }
        shortcutSystem = FakeShortcuts()
        setDrawer(drawer = searchScreen(quickResultsAt20), entries = apps + chrome + AppEntry("Incog Notes", "incog", "incog.Main"))
        val cell = rowsRect(20, 32)

        search("1+1")
        compose.onAllNodesWithTag(CalculatorLineTag).assertCountEquals(1)
        compose.onNodeWithTag(CalculatorLineTag).assert(hasText("= 2"))
        assertInside("the calculator line", bounds(CalculatorLineTag), cell)
        assertEquals("no calculator line in the box", 0, inTheBox(CalculatorLineTag))
        // Search with is not in the box either, and this screen has no item for it.
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()

        compose.onNodeWithTag(SearchFieldTag).performTextClearance()
        search("incog")
        // All five are listed, the cell fits four of them: more than the box's three.
        shortcutLines().assertCountEquals(5)
        // The test screen is mdpi: a px is a dp.
        shortcutLines().fetchSemanticsNodes().take(4).forEach { assertInside("a shortcut line", it.boundsInRoot.let { r -> DpRect(r.left.dp, r.top.dp, r.right.dp, r.bottom.dp) }, cell) }
        assertEquals("no shortcut line in the box", 0, inTheBox(ShortcutLineTag))
        compose.onNode(hasText("Incog Notes") and hasAnyAncestor(hasTestTag(AllAppsTag))).assertIsDisplayed()

        compose.onNodeWithTag(SearchFieldTag).performTextClearance()
        compose.onNodeWithTag(QuickResultsTag).assertDoesNotExist()
    }

    @Test
    fun withBothItemsTheBoxShowsOnlyItsAppMatches() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        setDrawer(drawer = searchScreen(searchWithAt16, quickResultsAt20), entries = apps + chrome + AppEntry("Incog Notes", "incog", "incog.Main"))
        search("incog")
        assertEquals(0, inTheBox(SearchWithBarTag))
        assertEquals(0, inTheBox(ShortcutLineTag))
        compose.onAllNodesWithTag(SearchWithBarTag).assertCountEquals(1)
        shortcutLines().assertCountEquals(1)
        compose.onNode(hasText("Incog Notes") and hasAnyAncestor(hasTestTag(AllAppsTag))).assertIsDisplayed()
    }

    @Test
    fun aSearchScreenWithNeitherItemShowsNoLineOrBar() {
        setDrawer(drawer = withKeyboardLayout)
        search("1+1")
        compose.onNodeWithTag(CalculatorLineTag).assertDoesNotExist()
        compose.onNodeWithTag(QuickResultsTag).assertDoesNotExist()
        compose.onNodeWithTag(SearchFieldTag).performTextClearance()
        search("maps")
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
        compose.onNode(hasText("Maps") and hasAnyAncestor(hasTestTag(AllAppsTag))).assertIsDisplayed()
    }

    @Test
    fun aDrawerWithoutASearchScreenShowsNoSearchResults() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        settingsScreens = listOf(wifiScreen)
        setDrawer(entries = apps + chrome)
        val clear = { compose.onNodeWithTag(SearchFieldTag).performTextClearance() }

        search("2+2")
        compose.onNodeWithTag(CalculatorLineTag).assertDoesNotExist()
        clear()
        search("maps")
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
        compose.onNode(hasText("Maps") and hasAnyAncestor(hasTestTag(AllAppsTag))).assertIsDisplayed()
        clear()
        search("incog")
        compose.onNodeWithTag(ShortcutLineTag).assertDoesNotExist()
        clear()
        search("wifi")
        compose.onNodeWithTag(SettingsLineTag).assertDoesNotExist()
    }

    @Test
    fun aSearchScreenItemTakesNoTapFromTheItemUnderItWhileTheKeyboardIsDown() {
        // Quick results on the search screen's unit rows 28 to 39, over Maps' normal cell on rows 30 to 35.
        setDrawer(drawer = searchScreen(GridItem(Section.QuickResults, 0, 28, 19, 12)))
        compose.onRoot().performTouchInput { click(Offset(56f, 8 + 33 * unitRow)) }
        assertEquals(listOf(maps), launched)
    }

    @Test
    fun searchScreenItemsShot() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        setDrawer(drawer = searchScreen(searchWithAt16, quickResultsAt20), entries = apps + chrome + AppEntry("Incog Notes", "incog", "incog.Main"))
        search("incog")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_searchScreenItems.png")
    }

    // ---- Search-only boxes: a box only the search screen holds, which gets the results and Enter there ----

    /** Box R's normal cell, unit rows 20 to 35, which the search screen leaves out. */
    private val recentCell = rowsRect(20, 36)

    /** Box A's search screen cell, unit rows 4 to 17, which R doesn't use. */
    private val searchOnlyCell = rowsRect(4, 18)

    /**
     * Drawer "t" with a pill on unit rows 40 to 43 and list box R ("b1", Recent) on 20 to 35; its search screen holds
     * the pill on rows 0 to 3 and box A ("b2", [searchOnly], Personal unless given) on rows 4 to 17, which no item holds.
     */
    private fun searchOnlyBox(searchOnly: AppBoxKind = AppBoxKind.List(listOf(PERSONAL_ID), false)) {
        val drawer = grid(GridItem(Section.AppBox("b1"), 0, 20, 19, 16), pillAt(40))
            .copy(keyboard = listOf(pillAt(0), GridItem(Section.AppBox("b2"), 0, 4, 19, 14)))
        val s = LauncherSettings(groups = DEFAULT_GROUPS + games).copy(drawers = listOf(DEFAULT_HOME, drawer))
            .addAppBox("Recent", AppBoxKind.List(listOf(RECENT_ID), false)).addAppBox("All", searchOnly)
        setDrawer(s, drawer)
        fullKeyboard(400)
    }

    /** Focuses the search field and brings the keyboard all the way up. */
    private fun keyboardUp() {
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
    }

    /** The dp bounds of each placed node [matcher] finds: a search-only box, composed but not placed on the normal layout, has none. */
    private fun boundsOf(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
        .map { it.boundsInRoot.let { r -> DpRect(r.left.dp, r.top.dp, r.right.dp, r.bottom.dp) } }

    /** The labels of the apps listed in a list box inside [rect], after checking every listed app of that box lies inside it. */
    private fun listedIn(rect: DpRect): Set<String> {
        val box = boundsOf(hasTestTag(AllAppsTag)).single { it.top >= rect.top - 1.dp && it.top <= rect.bottom }
        assertInside("the box", box, rect)
        return apps.map { it.label }.filter { label ->
            val cells = boundsOf(hasText(label) and hasAnyAncestor(hasTestTag(AllAppsTag))).filter { overlap(it, box) }
            cells.forEach { assertInside(label, it, rect) }
            cells.isNotEmpty()
        }.toSet()
    }

    @Test
    fun aSearchOnlyBoxShowsOnTheSearchScreenAndGetsTheSearchAndEnter() {
        history = twoOpened
        searchOnlyBox()
        val normal = boundsOf(hasTestTag(AllAppsTag)).single()
        assertInside("R", normal, recentCell)
        assertEquals(setOf("Maps", "Clock"), listedIn(recentCell))
        // Where A's first app would be: nothing there with the keyboard down.
        compose.onRoot().performTouchInput { click(Offset(40f, 8 + 7 * unitRow)) }
        assertEquals(emptyList<AppEntry>(), launched)

        keyboardUp()
        typeAndSettle("ca")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_searchOnlyBox.png")
        assertEquals("A lists Personal's matches in its cell", setOf("Calendar", "Camera"), listedIn(searchOnlyCell).intersect(setOf("Calendar", "Camera")))
        // "ca" ranks Calendar first; "cam" leaves Camera, never opened, so in A only.
        search("m")
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(camera), launched)

        searchScreenDown()
        assertEquals("R back at its normal bounds", listOf(normal), boundsOf(hasTestTag(AllAppsTag)))
    }

    /** Clears the search, takes the keyboard down and lets the search screen ease out. */
    private fun searchScreenDown() {
        if (compose.onAllNodesWithTag(SearchFieldTag).fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithTag(SearchFieldTag).performTextClearance()
        keyboard(0)
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    @Test
    fun theSearchOnlyBoxGetsNoCalculatorLine() {
        history = twoOpened
        searchOnlyBox()
        keyboardUp()
        typeAndSettle("1+1")
        compose.onNodeWithTag(CalculatorLineTag).assertDoesNotExist()
    }

    /** [recentCell] where the keyboard puts it, focused with nothing typed and the keyboard up. */
    private val risenRecentCell get() = raised(recentCell, normalRise)

    @Test
    fun withABlankQueryEnterLaunchesTheNormalLayoutsFirstListBoxsFirstApp() {
        history = twoOpened
        searchOnlyBox()
        keyboardUp()
        // The normal layout, risen: R lists Maps and Clock, and A isn't there.
        assertEquals(setOf("Maps", "Clock"), listedIn(risenRecentCell))
        assertEquals("R alone", 1, boundsOf(hasTestTag(AllAppsTag)).size)
        // Where A's third app, Clock, would be in its third column of three: R's row has nothing there, and A takes no tap.
        compose.onRoot().performTouchInput { click(Offset(8 + 304 * 2.5f / 3, 8 + 7 * unitRow)) }
        assertEquals(emptyList<AppEntry>(), launched)
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        // R's first, not A's first, Calendar.
        assertEquals(listOf("Maps"), launched.map { it.label })
        launched.clear()

        keyboardUp()
        typeAndSettle("cam")
        assertTrue("Camera in A", "Camera" in listedIn(searchOnlyCell))
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(camera), launched)
    }

    @Test
    fun aSearchOnlyBoxShowsNothingUntilYouType() {
        history = twoOpened
        searchOnlyBox(AppBoxKind.List(listOf(PERSONAL_ID), false, idleGroups = listOf(RECENT_ID)))
        // Focused with the keyboard still down, so nothing rises over A's cell: its idle Maps would be at its first
        // app's place, and nothing takes a tap there.
        compose.onNodeWithTag(SearchFieldTag).performClick()
        compose.onRoot().performTouchInput { click(Offset(40f, 8 + 7 * unitRow)) }
        assertEquals(emptyList<AppEntry>(), launched)
        keyboard(400)
        assertEquals("R alone", 1, boundsOf(hasTestTag(AllAppsTag)).size)
        assertEquals(setOf("Maps", "Clock"), listedIn(risenRecentCell))

        typeAndSettle("ca")
        assertTrue("Camera in A", "Camera" in listedIn(searchOnlyCell))
        assertFalse("Maps not in A", "Maps" in listedIn(searchOnlyCell))
    }

    @Test
    fun aSearchOnlyFreeGridBoxDrawsInItsCell() {
        searchOnlyBox(AppBoxKind.FreeGrid("g1", emptyMap()))
        keyboardUp()
        typeAndSettle("a")
        assertInside("the free grid", bounds(FreeGridTag), searchOnlyCell)
        val labels = games.apps.map { k -> apps.first { it.key == k }.label }
        for (label in labels) assertInside(label, boundsOf(hasText(label) and hasAnyAncestor(hasTestTag(FreeGridTag))).single(), searchOnlyCell)
    }

    /** The bounds of app [entry]'s cell in the grid: its merged node, as wide as its cells and as tall as an app. */
    private fun appCell(entry: AppEntry) = compose.onNode(appLabel(entry.label)).assertIsDisplayed().getBoundsInRoot()

    /** Whether two dp rects share any area, beyond half a dp. */
    private fun overlap(a: DpRect, b: DpRect) =
        a.left.value < b.right.value - 0.5f && b.left.value < a.right.value - 0.5f && a.top.value < b.bottom.value - 0.5f && b.top.value < a.bottom.value - 0.5f

    @Test
    fun focusingSearchMovesTheAppsToTheirKeyboardUnits() {
        // Search 6 units tall, more than its 56 dp pill, on unit rows 40-45 and Camera and Maps, 6 × 6 units, on rows
        // 20-25; with the keyboard up Search is on rows 0-5, Camera right under it on 6-11 and Maps on 12-17.
        val tallPill = GridItem(Section.Search, 0, 40, 19, 6)
        val drawer = grid(app(camera, 0, 20), app(maps, 6, 20), tallPill)
            .copy(keyboard = listOf(tallPill.copy(row = 0), app(camera, 0, 6), app(maps, 12, 12)))
        setDrawer(drawer = drawer)
        fullKeyboard(400)
        val cameraAt = appCell(camera)
        val mapsAt = appCell(maps)
        assertDp("Camera's cell centred in unit rows 20-25", 8 + 23 * unitRow, (cameraAt.top + cameraAt.bottom) / 2)

        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
        typeAndSettle("a")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_keyboardLayoutUnits.png")
        // The pill centred in its unit rows 0-5: Camera's cell sits centred in its rows 6-11, and Maps in rows 12-17, 12
        // units across.
        val field = bounds(SearchFieldTag)
        assertDp("pill centred in unit rows 0-5", 8 + 3 * unitRow, (field.top + field.bottom) / 2)
        val camera = appCell(camera)
        val maps = appCell(maps)
        assertDp("Camera centred in unit rows 6-11", 8 + 9 * unitRow, (camera.top + camera.bottom) / 2)
        assertDp("Camera's column", cameraAt.left.value, camera.left)
        assertDp("Camera keeps its size", (cameraAt.bottom - cameraAt.top).value, camera.bottom - camera.top)
        assertDp("Maps centred in unit rows 12-17", 8 + 15 * unitRow, (maps.top + maps.bottom) / 2)
        assertDp("Maps 12 units across", 8f + 12 * 16, maps.left)
        assertDp("Maps keeps its size", (mapsAt.right - mapsAt.left).value, maps.right - maps.left)
    }

    @Test
    fun aV6KeyboardLayoutOpensAndMovesWithoutOverlaps() {
        // A v6 drawer of 4 columns, one app a cell: six apps on rows 0 and 1 and Search on row 9; with the keyboard up
        // Search on row 0 and the apps on rows 1 and 2. Migrated, the apps are 6 × 6 units on 5-unit columns.
        val key = { label: String -> apps.first { it.label == label }.key }
        val item = { label: String, column: Int, row: Int -> JSONObject().put("type", "app").put("key", key(label)).put("col", column).put("row", row).put("w", 1).put("h", 1) }
        val labels = listOf("Calendar", "Camera", "Clock", "Maps", "Messages", "Settings")
        val searchAt = { row: Int -> JSONObject().put("type", "search").put("col", 0).put("row", row).put("w", 4).put("h", 1) }
        val drawerJson = JSONObject().put("id", "t").put("name", "Test").put("gestures", JSONObject()).put("background", JSONObject().put("type", "theme"))
            .put("grid", JSONObject().put("columns", "Four").put("rows", "Auto").put("iconSize", "Medium").put("showLabels", true))
            .put("items", JSONArray(labels.mapIndexed { i, l -> item(l, i % 4, i / 4) } + searchAt(9)))
            .put("keyboard", JSONArray(listOf(searchAt(0)) + labels.mapIndexed { i, l -> item(l, i % 4, 1 + i / 4) }))
        val migrated = parseSettings(JSONObject().put("v", 6).put("drawers", JSONArray().put(drawerJson)).toString(), screen = screen)
        val drawer = migrated.drawers.first { it.id == "t" }
        assertTrue(drawer.keyboard!!.filter { it.section is Section.App }.all { it.width == 6 && it.height == 6 })
        setDrawer(settings = migrated, drawer = drawer)
        fullKeyboard(400)

        compose.onNodeWithTag(SearchFieldTag).performClick()
        val down = apps.map(::appCell)
        // Before typing and all the way in, nothing shares any area. Each layout was settled on its own, so on the way
        // items may pass one another (Search rises past the apps, Camera and Messages swap sides); midway each app keeps
        // its size. The keyboard stays down till then, so nothing rises.
        compose.mainClock.autoAdvance = false
        for ((ms, at) in listOf(0L to "before typing", 100L to "midway", 200L to "all the way in")) {
            if (ms == 100L) search("a")
            if (ms > 0) compose.mainClock.advanceTimeBy(ms)
            val cells = apps.map(::appCell)
            val field = bounds(SearchFieldTag)
            cells.forEachIndexed { i, a ->
                assertDp("${apps[i].label}'s width $at", (down[i].right - down[i].left).value, a.right - a.left)
                assertDp("${apps[i].label}'s height $at", (down[i].bottom - down[i].top).value, a.bottom - a.top)
                if (ms == 100L) return@forEachIndexed
                assertFalse("${apps[i].label} under the pill $at", overlap(a, field))
                cells.drop(i + 1).forEachIndexed { j, b -> assertFalse("${apps[i].label} and ${apps[i + 1 + j].label} $at", overlap(a, b)) }
            }
        }
        compose.mainClock.autoAdvance = true
        // All the way in, with the keyboard up, each sits in its keyboard cell, which the drawer leaves above the keyboard.
        keyboard(400)
        val keyboardTop = compose.onRoot().getBoundsInRoot().bottom.value - 400
        apps.forEach { assertTrue("${it.label} above the keyboard", appCell(it).bottom.value <= keyboardTop) }
    }

    @Test
    fun aDrawerWithoutAKeyboardLayoutLeavesTheDocksFadeUnset() {
        val room = KeyboardRoom()
        setDrawer(drawer = grid(pillAt(43)), keyboardRoom = room)
        compose.onNodeWithTag(SearchFieldTag).performClick()
        keyboard(400)
        compose.waitForIdle()
        assertNull(compose.runOnUiThread<(() -> Float)?> { room.fade })
    }

    // ---- A stale layout for the old focused state, left in saved settings: never shown ----

    private val red = android.graphics.Color.RED

    /** A stale layout: the pill on unit rows 0 to 3 and list box R ("b1") on 4 to 15. */
    private val pillAndRecent = listOf(pillAt(0), GridItem(Section.AppBox("b1"), 0, 4, 19, 12))

    private fun tappedEntry(item: GridItem): JSONObject = JSONObject()
        .put("type", if (item.section == Section.Search) "search" else "appBox")
        .also { o -> (item.section as? Section.AppBox)?.let { o.put("box", it.boxId) } }
        .put("col", item.column).put("row", item.row).put("w", item.width).put("h", item.height)

    /**
     * [withKeyboardLayout], with search screen [keyboard] (its own unless given), and the stale layout [stale] saved
     * as a "tapped" array, which settings no longer read, for the old
     * focused state: unless given, [pillAndRecent] and All apps on unit rows 16 to 25, Maps left out. Box R, Recent (Maps and Clock), is on no other layout. Its keyboard comes up 400 px, and Maps' icon is [red].
     */
    private fun withStaleLayout(
        keyboard: List<GridItem>? = withKeyboardLayout.keyboard,
        room: KeyboardRoom? = null,
        stale: List<GridItem> = pillAndRecent + GridItem(ALL_APPS_ITEM, 0, 16, 19, 10),
    ) {
        history = twoOpened
        val saved = LauncherSettings().copy(drawers = listOf(DEFAULT_HOME, withKeyboardLayout.copy(keyboard = keyboard)))
            .addAppBox("Recent", AppBoxKind.List(listOf(RECENT_ID), false))
        // Parsed from JSON whose drawer has a "tapped" array: the layout an older build saved for the focused state.
        val root = JSONObject(saved.toJson())
        val drawerJson = root.getJSONArray("drawers").getJSONObject(1)
        drawerJson.put("tapped", JSONArray(stale.map { tappedEntry(it) }))
        val s = parseSettings(root.toString())
        setDrawer(s, s.drawers[1], iconColors = mapOf(maps to red), keyboardRoom = room)
        fullKeyboard(400)
    }

    /** Box R, the list box that doesn't list Calendar. */
    private val recentBox = hasTestTag(AllAppsTag) and !hasAnyDescendant(hasText("Calendar"))

    /** All apps, the list box that lists Calendar, which R doesn't. */
    private val allAppsList = hasTestTag(AllAppsTag) and hasAnyDescendant(hasText("Calendar"))

    /** The middle of [rect], in px (dp at mdpi). */
    private fun middle(rect: DpRect) = Offset(((rect.left + rect.right) / 2).value, ((rect.top + rect.bottom) / 2).value)

    @Test
    fun aTappedLayoutInSettingsIsIgnoredWhileTheFieldHasFocusAndNothingIsTyped() {
        val room = KeyboardRoom()
        withStaleLayout(room = room)
        val normal = boundsOf(allAppsList).single()

        keyboardUp()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_staleLayoutIgnored.png")
        // All apps where the normal layout and its rule put it, risen as on a drawer without the stale layout, its 30
        // units cut only by the window's top; not on the stale layout's rows 16 to 25.
        val risen = boundsOf(allAppsList).single()
        assertDp("All apps' bottom risen", normal.bottom.value - normalRise, risen.bottom)
        assertTrue("the field ends above the keyboard", bounds(SearchFieldTag).bottom.value <= 460.5f)
        // Maps, which the stale layout leaves out, is still there, risen with All apps.
        compose.onRoot().performTouchInput { click(Offset(56f, 8 + 33 * unitRow - normalRise)) }
        assertEquals(listOf(maps), launched)
        // The docks don't fade.
        assertEquals(0f, compose.runOnUiThread<Float?> { room.fade?.invoke() })
    }

    @Test
    fun aBoxOnlyTheTappedLayoutHoldsNeverShows() {
        withStaleLayout()
        keyboardUp()
        assertEquals("R not drawn, focused with nothing typed", emptyList<DpRect>(), boundsOf(recentBox))
        // Enter goes to the normal layout's All apps, not R: its first app, Calendar, not R's Maps.
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf("Calendar"), launched.map { it.label })
        launched.clear()

        keyboardUp()
        typeAndSettle("a")
        assertEquals("R not drawn once something is typed", emptyList<DpRect>(), boundsOf(recentBox))
    }

    @Test
    fun withoutASearchScreenEnterGoesToTheNormalLayoutsListBoxesWhileAnythingIsTyped() {
        withStaleLayout(keyboard = null, stale = pillAndRecent)
        keyboardUp()
        // "s" matches Settings best, which only All apps, on the normal layout, lists; R, which lists Maps, is only on
        // the stale layout.
        typeAndSettle("s")
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf("Settings"), launched.map { it.label })
    }

    @Test
    fun searchPillFillsItsCellWithNoPencil() {
        setDrawer(drawer = grid(GridItem(Section.Search, 0, 10, 19, 4)))

        val field = bounds(SearchFieldTag)
        compose.onNodeWithContentDescription("Edit layout").assertDoesNotExist()
        assertDp("pill end", 312f, field.right)
    }

    /** A version 3 settings file of drawer [id] with Four columns and [sections] in order, migrated for [screen]. */
    private fun migratedV3(id: String, vararg sections: JSONObject): DrawerConfig {
        val drawer = JSONObject().put("id", id).put("name", id).put("gestures", JSONObject())
            .put("grid", JSONObject().put("columns", "Four").put("iconSize", "Medium").put("showLabels", true))
            .put("sections", JSONArray(sections.toList()))
        val v3 = JSONObject().put("v", 3).put("drawers", JSONArray().put(drawer)).toString()
        return parseSettings(v3, screen = screen).drawers.first { it.id == id }
    }

    private fun v3Widget(id: Int, rows: Int, cols: Int) =
        JSONObject().put("type", "widget").put("appWidgetId", id).put("rows", rows).put("cols", cols)

    /** Shows migrated v3 widgets 2×1, 3×1 and 1×2, and checks they draw at the cells v3 packed them in, in a grid [height] dp tall from [top]. */
    private fun assertMigratedWidgetsKeepTheirCells(top: Float, height: Float, bars: Insets = Insets.NONE) {
        setDrawer(drawer = migratedV3(HOME_ID, v3Widget(1, 1, 2), v3Widget(2, 1, 3), v3Widget(3, 2, 1)))
        insets(WindowInsetsCompat.Type.systemBars(), bars)

        // v3 packed them at (0, 0), (0, 1) and (3, 0) of 4 columns of 76 dp and 10 rows of 84.4 dp; the migration moved
        // them onto units (0, 0), (0, 5) and (14, 0), and they draw there, in the 52 unit rows it counted.
        val row = height / 52
        for ((id, cell) in listOf(1 to Cell(0, 0), 2 to Cell(0, 5), 3 to Cell(14, 0))) {
            val b = bounds("widget:$id")
            assertDp("widget $id left", 8f + cell.column * 16, b.left)
            assertDp("widget $id top", top + cell.row * row, b.top)
        }
        assertDp("widget 3 is two old rows, 11 units, tall", 11 * row, bounds("widget:3").height)
    }

    @Test
    fun migratedV3DrawerDrawsTheCellsItWasSavedWith() = assertMigratedWidgetsKeepTheirCells(top = 8f, height = 844f)

    @Test
    fun migratedV3DrawerKeepsItsCellsInsideSystemBars() =
        // 40 dp of status bar and 60 of navigation bar leave a 744 dp grid: fewer units than the screen's 52, but the
        // drawer keeps the 52 the migration counted, a little shorter.
        assertMigratedWidgetsKeepTheirCells(top = 48f, height = 744f, bars = Insets.of(0, 40, 0, 60))

    @Test
    fun migratedAppsDrawerShowsAllAppsInsideSystemBars() {
        val drawer = migratedV3("apps", JSONObject().put("type", "search"), JSONObject().put("type", "allApps"))
        // Search on old row 0, units 0 to 4; All apps on old rows 1 to 9, from unit 5 to the bottom of the screen's 52.
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 19, 5), GridItem(ALL_APPS_ITEM, 0, 5, 19, 47)), drawer.items)
        setDrawer(drawer = drawer)
        insets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 40, 0, 60))

        val field = bounds(SearchFieldTag)
        val box = bounds(AllAppsTag)
        val top = 48 + 5 * 744f / 52
        assertDp("All apps from unit row 5", top, box.top)
        // Its place, which reaches down to the grid's bottom.
        assertDp("All apps down to the grid's bottom", 860f - 60 - 8, box.bottom)
        assertTrue("Search ${field.bottom} above All apps", field.bottom <= box.top)
        compose.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun appCellKeepsItsLabelOnShorterUnits() {
        // 40 dp of status bar and 60 of navigation bar leave 14.3 dp units: an app's 6 are 85.8 dp, still room for the
        // 84 dp labelled cell, centred in them.
        setDrawer(drawer = migratedV3(HOME_ID, JSONObject().put("type", "app").put("key", maps.key)))
        insets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 40, 0, 60))

        val cell = 6 * 744f / 52
        val label = compose.onNodeWithText("Maps", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        assertDp("label from the cell top", 48f + (cell - 84) / 2 + 8 + 48 + 4, label.top)
        assertDp("label height", 16f, label.height)
        assertTrue("label ${label.bottom} inside the cell ending at ${48 + cell}", label.bottom.value <= 48 + cell)
    }

    @Test
    @Config(shadows = [TouchyWidgetHost::class])
    fun freeGridScreenshot() {
        shadowOf(AppWidgetManager.getInstance(compose.activity)).addBoundWidget(7, widgetInfo("com.example", "Clock"))
        val host = LauncherWidgetHost(compose.activity)
        val drawer = grid(
            GridItem(Section.Search, 0, 0, 12, 4), app(maps, 12, 0),
            widgetAt(7, 0, 6, 12, 12),
            GridItem(ALL_APPS_ITEM, 0, 18, 19, 34),
        )
        compose.setContent {
            CompositionLocalProvider(LocalWidgetHost provides host) {
                LauncherTheme {
                    AppDrawer(drawer, apps, query = "", onQueryChange = {}, onLaunch = {}, onSettingsChange = {}, onSwipe = {})
                }
            }
        }
        compose.runOnUiThread { TouchyWidgetView.made.getValue(7).setBackgroundColor(0xFF6750A4.toInt()) }

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_freeGrid.png")
    }

    @Test
    fun backgroundColours() {
        val scheme = lightColorScheme()
        assertEquals(scheme.background to scheme.onBackground, drawerColors(DrawerBackground.Theme, scheme))
        assertEquals(Color.Transparent to Color.White, drawerColors(DrawerBackground.Wallpaper, scheme))
        assertEquals(Color.Black.copy(alpha = 0.5f) to Color.White, drawerColors(DrawerBackground.DimmedWallpaper, scheme))
        assertEquals(Color(0xFF102030) to Color.White, drawerColors(DrawerBackground.Solid(0xFF102030.toInt()), scheme))
        assertEquals(Color(0xFFF0E8C0) to Color.Black, drawerColors(DrawerBackground.Solid(0xFFF0E8C0.toInt()), scheme))
    }

    @Test
    fun barsFollowTheDrawerBackground() {
        for (scheme in listOf(lightColorScheme(), darkColorScheme())) {
            assertTrue(barsDarkFor(DrawerBackground.Wallpaper, scheme, wallpaperLight = false))
            assertFalse(barsDarkFor(DrawerBackground.Wallpaper, scheme, wallpaperLight = true))
            for (light in listOf(false, true)) {
                assertTrue(barsDarkFor(DrawerBackground.DimmedWallpaper, scheme, light))
                assertFalse(barsDarkFor(DrawerBackground.Solid(0xFFFFFFFF.toInt()), scheme, light))
                assertTrue(barsDarkFor(DrawerBackground.Solid(0xFF000000.toInt()), scheme, light))
            }
        }
        assertFalse(barsDarkFor(DrawerBackground.Theme, lightColorScheme(), wallpaperLight = false))
        assertTrue(barsDarkFor(DrawerBackground.Theme, darkColorScheme(), wallpaperLight = true))
    }

    @Test
    fun solidBackgroundFillsDrawer() {
        setDrawer(drawer = drawer(Section.Search, background = DrawerBackground.Solid(0xFF1B2838.toInt())))

        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        assertEquals(0xFF1B2838.toInt(), bitmap.getPixel(bitmap.width / 2, bitmap.height * 3 / 4))
    }

    @Test
    fun searchBottomScreenshot() {
        setDrawer(drawer = drawer(ALL_APPS_ITEM, Section.Search, background = DrawerBackground.Solid(0xFF1B2838.toInt())))

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_searchBottom.png")
    }

    @Test
    fun dimmedWallpaperScreenshot() {
        setDrawer(drawer = drawer(Section.Search, ALL_APPS_ITEM, background = DrawerBackground.DimmedWallpaper))

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_dimmedWallpaper.png")
    }

    @Test
    fun cachedIconIsDrawnInFirstFrame() {
        AppIconCache.clear()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LauncherTheme {
                val px = with(LocalDensity.current) { DrawerGrid().iconSize.dp.dp.roundToPx() }
                val colors = MaterialTheme.colorScheme
                AppIconCache[AppIconKey(camera.packageName, camera.className, 0, px, false, colors.primaryContainer.toArgb(), colors.onPrimaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb())] =
                    Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                AppCell(camera, { emptyList() }, DrawerGrid().iconSize.dp, true, false, onClick = {})
            }
        }
        compose.onNodeWithTag(AppIconTag, useUnmergedTree = true).assert(keyIsDefined(IconDrawnKey))
    }

    @Test
    fun uncachedIconIsPlaceholderInFirstFrame() {
        AppIconCache.clear()
        compose.mainClock.autoAdvance = false
        compose.setContent { LauncherTheme { AppCell(camera, { emptyList() }, 48, true, false, onClick = {}) } }
        compose.onNodeWithTag(AppIconTag, useUnmergedTree = true).assert(!keyIsDefined(IconDrawnKey))
    }

    @Test
    fun notLoadedShowsNeitherGridNorNoMatch() {
        var loaded by mutableStateOf(false)
        compose.setContent {
            LauncherTheme {
                DrawerContent(DEFAULT_DRAWER, if (loaded) apps else emptyList(), "", {}, {}, {}, loaded = loaded)
            }
        }
        compose.onNodeWithText("No apps match").assertDoesNotExist()
        compose.onNodeWithText("Camera").assertDoesNotExist()
        compose.runOnIdle { loaded = true }
        compose.onNodeWithText("Camera").assertIsDisplayed()
    }

    @Test
    fun loadedEmptyListShowsNoMatch() {
        setDrawer(entries = emptyList())
        compose.onNodeWithText("No apps match").assertIsDisplayed()
    }

    private fun icon(px: Int) = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)

    @Test
    fun changedKeyShowsCachedIconOfNewKey() {
        AppIconCache.clear()
        AppIconVersions.bump(listOf(camera.packageName))
        var shown: Bitmap? = null
        val a = icon(48)
        val b = icon(48)
        compose.setContent {
            LauncherTheme {
                val colors = MaterialTheme.colorScheme
                fun key(v: Int) = AppIconKey(camera.packageName, camera.className, v, 48, false, colors.primaryContainer.toArgb(), colors.onPrimaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb())
                AppIconCache[key(1)] = a
                AppIconCache[key(2)] = b
                shown = rememberAppIcon(camera.packageName, camera.className, 48, false)
            }
        }
        compose.waitForIdle()
        assertSame(a, shown)
        AppIconVersions.bump(listOf(camera.packageName))
        compose.waitForIdle()
        assertSame(b, shown)
    }

    @Test
    fun changedKeyMissReloadsInsteadOfKeepingOldIcon() {
        AppIconCache.clear()
        val loaded = icon(48)
        val loads = mutableListOf<Int>()
        appIconLoader = { _, _, _, _, _, _, _, _, _ -> loaded.also { loads += 1 } }
        try {
            AppIconVersions.bump(listOf(camera.packageName))
            var shown: Bitmap? = null
            val a = icon(48)
            compose.setContent {
                LauncherTheme {
                    val colors = MaterialTheme.colorScheme
                    AppIconCache[AppIconKey(camera.packageName, camera.className, 1, 48, false, colors.primaryContainer.toArgb(), colors.onPrimaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb())] = a
                    shown = rememberAppIcon(camera.packageName, camera.className, 48, false)
                }
            }
            compose.waitForIdle()
            assertSame(a, shown)
            assertEquals(0, loads.size)
            AppIconVersions.bump(listOf(camera.packageName))
            // The IO result comes back through the main looper, which Robolectric only runs when idled.
            repeat(100) {
                if (shown === loaded) return@repeat
                Thread.sleep(20)
                shadowOf(Looper.getMainLooper()).idle()
                compose.waitForIdle()
            }
            assertSame(loaded, shown)
            assertEquals(1, loads.size)
        } finally {
            appIconLoader = ::loadAppIcon
        }
    }

    // Pinned shortcuts.

    /** A [ShortcutSystem] that gives every shortcut [look] and answers [startsOk] to each start it records. */
    private class FakeShortcuts(val look: ShortcutLook = ShortcutLook(null, true, null), val startsOk: Boolean = true) : ShortcutSystem {
        val started = mutableListOf<Section.Shortcut>()
        override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) = look
        override fun start(shortcut: Section.Shortcut) = startsOk.also { started += shortcut }
        override fun syncPins(held: Set<ShortcutKey>) {}
    }

    private val docs = Section.Shortcut(maps.packageName, "route-home", "Docs")

    /** Home holding [items] at their cells, shown with [system]; what it saves lands in [saved]. */
    private fun setHomeWithShortcuts(system: ShortcutSystem, vararg items: GridItem, entries: List<AppEntry> = apps) {
        val home = DEFAULT_HOME.copy(grid = DrawerGrid(), items = items.toList())
        saved = LauncherSettings(drawers = listOf(home, DEFAULT_DRAWER))
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalShortcutSystem provides system) {
                    DrawerContent(saved.drawers.first(), entries, "", {}, { launched += it }, { saved = it }, settings = saved)
                }
            }
        }
    }

    /** Waits for the shortcut's look, loaded on a background thread, to arrive through the main looper. */
    private fun awaitShortcutLook() {
        val loaded = SemanticsMatcher.keyIsDefined(ShortcutEnabledKey)
        repeat(100) {
            if (compose.onAllNodes(loaded).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
        }
        compose.onNode(loaded).assertExists()
    }

    @Test
    fun homeShortcutShowsItsLabelAtItsCell() {
        setHomeWithShortcuts(FakeShortcuts(), GridItem(docs, 12, 6, 6, 6))

        val cell = compose.onNodeWithText("Docs").assertIsDisplayed().getBoundsInRoot()
        // Centred on its 6 × 6 units at (12, 6), like an app.
        assertDp("Docs across units 12 to 17", 8 + 15 * 16f, (cell.left + cell.right) / 2)
        assertDp("Docs down units 6 to 11", 8 + 9 * unitRow, (cell.top + cell.bottom) / 2)
    }

    @Test
    fun tapOnAShortcutStartsIt() {
        val system = FakeShortcuts()
        setHomeWithShortcuts(system, GridItem(docs, 0, 0, 6, 6))
        awaitShortcutLook()

        compose.onNodeWithText("Docs").performClick()
        assertEquals(listOf(docs), system.started)
        assertEquals(null, ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun tapOnADisabledShortcutShowsItsMessage() {
        val system = FakeShortcuts(ShortcutLook(null, false, "Docs was archived"))
        setHomeWithShortcuts(system, GridItem(docs, 0, 0, 6, 6))
        awaitShortcutLook()

        compose.onNodeWithText("Docs").performClick()
        assertEquals("Docs was archived", ShadowToast.getTextOfLatestToast())
        assertEquals(emptyList<Section.Shortcut>(), system.started)
    }

    @Test
    fun shortcutThatDoesNotStartShowsUnavailable() {
        val system = FakeShortcuts(startsOk = false)
        setHomeWithShortcuts(system, GridItem(docs, 0, 0, 6, 6))
        awaitShortcutLook()

        compose.onNodeWithText("Docs").performClick()
        assertEquals("This shortcut isn't available", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun longPressRemoveFromHomeRemovesTheShortcut() {
        setHomeWithShortcuts(FakeShortcuts(), GridItem(docs, 0, 0, 6, 6), app(camera, 6, 0))
        compose.onNodeWithText("Docs").performTouchInput { longClick() }
        compose.onNodeWithText("Remove from Home").performClick()

        assertEquals(listOf(app(camera, 6, 0)), saved.drawers.first().items)
        compose.onNodeWithText("Docs").assertDoesNotExist()
    }

    @Test
    fun shortcutOfAnAppThatIsNotInstalledIsNotShownAndTakesNoCell() {
        val gone = Section.Shortcut("com.example.gone", "x", "Gone")
        // Saved on the widget's cell, before it: were it in the grid, the widget would have to move below it.
        setHomeWithShortcuts(FakeShortcuts(), GridItem(gone, 0, 0, 6, 6), widgetAt(3, 0, 0, 19, 6), GridItem(docs, 0, 6, 6, 6))

        compose.onNodeWithText("Gone").assertDoesNotExist()
        compose.onNodeWithText("Docs").assertIsDisplayed()
        assertDp("widget keeps row 0", 8f, bounds("widget:3").top)
        assertEquals(3, saved.drawers.first().items.size)
    }

    @Test
    fun shortcutOfAWorkAppTheWorkProfileDoesNotListIsNotShown() {
        setHomeWithShortcuts(FakeShortcuts(), GridItem(docs.copy(profile = 11L), 0, 0, 6, 6))
        compose.onNodeWithText("Docs").assertDoesNotExist()
        assertEquals(listOf(GridItem(docs.copy(profile = 11L), 0, 0, 6, 6)), saved.drawers.first().items)
    }

    @Test
    fun shortcutLooksAgainWhenTheShortcutsChange() {
        var enabled = true
        val system = object : ShortcutSystem {
            override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) = ShortcutLook(null, enabled, null)
            override fun start(shortcut: Section.Shortcut) = true
            override fun syncPins(held: Set<ShortcutKey>) {}
        }
        val home = DEFAULT_HOME.copy(grid = DrawerGrid(), items = listOf(GridItem(docs, 0, 0, 6, 6)))
        var shortcutVersion by mutableIntStateOf(0)
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalShortcutSystem provides system, LocalShortcutVersion provides shortcutVersion) {
                    DrawerContent(home, apps, "", {}, {}, {})
                }
            }
        }
        awaitShortcutLook()

        // The app disables it; its onShortcutsChanged bumps the version.
        enabled = false
        shortcutVersion++
        val disabled = SemanticsMatcher.expectValue(ShortcutEnabledKey, false)
        repeat(100) {
            if (compose.onAllNodes(disabled).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
        }
        compose.onNode(disabled).assertExists()
    }

    @Test
    fun shortcutWithoutLabelsIsNamedForAccessibility() {
        val home = DEFAULT_HOME.copy(grid = DrawerGrid(showLabels = false), items = listOf(GridItem(docs, 0, 0, 6, 6)))
        compose.setContent { LauncherTheme { DrawerContent(home, apps, "", {}, {}, {}) } }
        compose.onNodeWithText("Docs").assertDoesNotExist()
        compose.onNodeWithContentDescription("Docs").assertIsDisplayed()
    }

    /** A filled circle [px] wide in [argb], standing for a shortcut's icon. */
    private fun dot(px: Int, argb: Long) = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawCircle(px / 2f, px / 2f, px / 2f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = argb.toInt() })
    }.asImageBitmap()

    @Test
    fun shortcutsScreenshot() {
        val archived = Section.Shortcut(maps.packageName, "old", "Archived")
        val system = object : ShortcutSystem {
            override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) =
                if (shortcut == archived) ShortcutLook(dot(iconPx, 0xFFEF6C00), false, "Gone") else ShortcutLook(dot(iconPx, 0xFF1565C0), true, null)
            override fun start(shortcut: Section.Shortcut) = true
            override fun syncPins(held: Set<ShortcutKey>) {}
        }
        setHomeWithShortcuts(system, app(camera, 0, 0), GridItem(docs, 6, 0, 6, 6), GridItem(archived, 12, 0, 6, 6))
        repeat(2) { awaitShortcutLook() }
        repeat(5) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
        }

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_shortcuts.png")
    }

    @Test
    fun longPressGroupsChecksAndUnchecksAnOwnGroup() {
        setDrawer(settings = LauncherSettings().addGroup("Games"))
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Groups…").performClick()
        compose.onNodeWithText("Groups for Maps").assertIsDisplayed()
        compose.onNodeWithText("Personal").assertDoesNotExist()
        compose.onNodeWithText("Games").assertIsOff()
        compose.onNodeWithText("Games").performClick()

        assertEquals(listOf(maps.key), saved.groups.first { it.id == "g1" }.apps)
        compose.onNodeWithText("Games").assertIsOn()
        compose.onNodeWithText("Games").performClick()
        assertEquals(emptyList<String>(), saved.groups.first { it.id == "g1" }.apps)
    }

    @Test
    fun groupsWithoutOwnGroupsShowsTheHint() {
        setDrawer()
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Groups…").performClick()

        compose.onNodeWithText("Make groups in Settings › Groups").assertIsDisplayed()
    }

    @Test
    fun groupsHintOpensGroupsFromTheDrawer() {
        var opened = 0
        setDrawer(onOpenGroups = { opened++ })
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Groups…").performClick()
        compose.onNodeWithText("Make groups in Settings › Groups").performClick()

        assertEquals(1, opened)
        compose.onNodeWithText("Groups for Maps").assertDoesNotExist()
    }

    private val games = AppGroup("g1", "Games", listOf("clock/clock.Main", "messages/messages.Main"))

    @Test
    fun groupsListsOwnManualGroupsAndHiddenButNoDynamicOne() {
        val favs = AppGroup("g2", "Favs", dynamic = DynamicRule(AppOrder.NameAZ, AppOrder.NameAZ))
        setDrawer(settings = LauncherSettings(groups = DEFAULT_GROUPS + games + favs))
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
        compose.onNodeWithText("Groups…").performClick()

        compose.onNodeWithText("Groups for Maps").assertIsDisplayed()
        compose.onNodeWithText("Games").assertIsDisplayed()
        compose.onNodeWithText("Hidden").assertIsDisplayed()
        compose.onNodeWithText("Recent").assertDoesNotExist()
        compose.onNodeWithText("New").assertDoesNotExist()
        compose.onNodeWithText("Favs").assertDoesNotExist()
    }

    // Dynamic groups. Recent and New are listed above the A to Z of Personal.

    private val recentMaxTwo = AppGroup(RECENT_ID, "Recent", dynamic = DynamicRule(AppOrder.RecentlyUsed, AppOrder.RecentlyUsed, max = 2))
    private val recentByName = AppGroup(RECENT_ID, "Recent", dynamic = DynamicRule(AppOrder.RecentlyUsed, AppOrder.NameAZ))

    /** Maps opened last, then Clock, then Camera. */
    private val opened = AppHistory(lastUsed = mapOf(maps.key to 300L, apps[2].key to 200L, camera.key to 100L))

    private fun dynamicList(
        vararg ids: String,
        groups: List<AppGroup> = DEFAULT_GROUPS,
        entries: List<AppEntry> = apps,
        workProfile: WorkProfileState = WorkProfileState(false, false),
        privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
        tabs: Boolean = false,
        hide: Boolean = false,
        boxRows: Int = 6,
    ) {
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 19, boxRows * 6))
        val s = LauncherSettings(groups = groups).copy(drawers = listOf(DEFAULT_HOME, drawer)).setBoxGroups(ALL_APPS_BOX_ID, ids.toList())
            .setBoxTabs(ALL_APPS_BOX_ID, tabs).setHidePrivateSpaceWhenLocked(hide).setBoxRows(ALL_APPS_BOX_ID, boxRows)
        setDrawer(s, s.drawers.first { it.id == "t" }, entries, workProfile = workProfile, privateSpace = privateSpace)
    }

    /** The nodes called [label] in All apps, in layout order: a Recent section's app comes before its A to Z one. */
    private fun appNodes(label: String) = compose.onAllNodes(hasText(label) and hasAnyAncestor(hasTestTag(AllAppsTag)))

    @Test
    fun aRecentSectionHeadsTheAToZWithTheHistorysAppsInRecencyOrderUpToTheMax() {
        history = opened
        dynamicList(RECENT_ID, PERSONAL_ID, groups = DEFAULT_GROUPS.map { if (it.id == RECENT_ID) recentMaxTwo else it })

        compose.onNodeWithTag(DynamicSectionTag).assertIsDisplayed()
        compose.onNode(hasText("Recent") and hasAnyAncestor(hasTestTag(DynamicSectionTag))).assertIsDisplayed()
        // Maps and Clock, not Camera, once above and once in the A to Z.
        appNodes("Maps").assertCountEquals(2)
        appNodes("Clock").assertCountEquals(2)
        appNodes("Camera").assertCountEquals(1)
        assertEquals(2 + apps.size, listedCount())
        val header = compose.onNodeWithTag(DynamicSectionTag).getBoundsInRoot()
        val firstMaps = appNodes("Maps")[0].getBoundsInRoot()
        val firstClock = appNodes("Clock")[0].getBoundsInRoot()
        assertTrue(header.bottom <= firstMaps.top)
        assertTrue(firstMaps.left < firstClock.left)
        assertEquals(firstMaps.top.value, firstClock.top.value, 0.5f)
        assertTrue(appNodes("Calendar")[0].getBoundsInRoot().top >= firstMaps.bottom)
    }

    @Test
    fun aNewSectionListsByInstalledAtNewestFirst() {
        val dated = apps.mapIndexed { i, a -> a.copy(installedAt = if (a.label == "Messages") 900L else 100L + i) }
        dynamicList(NEW_ID, PERSONAL_ID, entries = dated, groups = DEFAULT_GROUPS.map { if (it.id == NEW_ID) it.copy(dynamic = it.dynamic!!.copy(max = 2)) else it })

        compose.onNode(hasText("New") and hasAnyAncestor(hasTestTag(DynamicSectionTag))).assertIsDisplayed()
        appNodes("Messages").assertCountEquals(2)
        appNodes("Settings").assertCountEquals(2)
        appNodes("Clock").assertCountEquals(1)
        assertTrue(appNodes("Messages")[0].getBoundsInRoot().left < appNodes("Settings")[0].getBoundsInRoot().left)
        assertEquals(2 + apps.size, listedCount())
    }

    @Test
    fun anEmptyDynamicGroupDrawsNoHeader() {
        dynamicList(RECENT_ID, PERSONAL_ID)

        compose.onNodeWithTag(DynamicSectionTag).assertDoesNotExist()
        compose.onNodeWithText("Recent").assertDoesNotExist()
        assertEquals(apps.size, listedCount())
    }

    @Test
    fun theSectionFollowsTheHistory() {
        dynamicList(RECENT_ID, PERSONAL_ID)
        compose.onNodeWithTag(DynamicSectionTag).assertDoesNotExist()

        history = opened
        compose.waitForIdle()
        compose.onNodeWithTag(DynamicSectionTag).assertIsDisplayed()
        appNodes("Maps").assertCountEquals(2)
    }

    @Test
    fun theRecentTabListsItsAppsInShowOrderWithoutAHeader() {
        history = opened
        dynamicList(RECENT_ID, PERSONAL_ID, groups = DEFAULT_GROUPS.map { if (it.id == RECENT_ID) recentByName else it }, tabs = true)

        tab("Recent").assertIsSelected()
        compose.onNodeWithTag(DynamicSectionTag).assertDoesNotExist()
        assertEquals(3, listedCount())
        // Picked by recency, shown A to Z: Camera, Clock, Maps.
        val lefts = listOf("Camera", "Clock", "Maps").map { appNodes(it).onFirst().getBoundsInRoot().left }
        assertEquals(lefts.sorted(), lefts)
        compose.onNodeWithText("Calendar").assertDoesNotExist()

        tab("Personal").performClick()
        assertEquals(apps.size, listedCount())
    }

    @Test
    fun aOneRowBoxOnRecentAloneShowsItsAppsWithoutAHeaderInsideItsBounds() {
        history = opened
        dynamicList(RECENT_ID, groups = DEFAULT_GROUPS.map { if (it.id == RECENT_ID) recentByName else it }, boxRows = 1)

        compose.onNodeWithTag(DynamicSectionTag).assertDoesNotExist()
        compose.onNodeWithText("Recent").assertDoesNotExist()
        assertEquals(3, listedCount())
        val box = compose.onNodeWithTag(AllAppsTag).getUnclippedBoundsInRoot()
        val icon = compose.onAllNodes(hasAnyAncestor(hasTestTag(AllAppsTag)) and hasTestTag(AppIconTag), useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        val label = appNodes("Camera")[0].getUnclippedBoundsInRoot()
        for (b in listOf(icon, label)) {
            assertTrue(b.top >= box.top && b.bottom <= box.bottom && b.left >= box.left && b.right <= box.right)
        }
    }

    @Test
    fun searchingABoxOnRecentAloneListsTheRecentAppsThatMatch() {
        history = opened
        dynamicList(RECENT_ID, boxRows = 1)

        search("ma")
        compose.onNodeWithTag(DynamicSectionTag).assertDoesNotExist()
        appNodes("Maps").assertCountEquals(1)
        compose.onNodeWithText("Clock").assertDoesNotExist()
        compose.onNodeWithText("Messages").assertDoesNotExist()
        assertEquals(1, listedCount())
    }

    @Test
    fun aNonBlankSearchHidesTheSectionAndListsEachMatchOnce() {
        history = opened
        dynamicList(RECENT_ID, PERSONAL_ID)
        appNodes("Maps").assertCountEquals(2)

        search("ma")
        compose.onNodeWithTag(DynamicSectionTag).assertDoesNotExist()
        appNodes("Maps").assertCountEquals(1)
        compose.onNodeWithText("Clock").assertDoesNotExist()
        assertEquals(1, listedCount())
    }

    @Test
    fun aTapOnAnAppInTheSectionLaunchesIt() {
        history = opened
        dynamicList(RECENT_ID, PERSONAL_ID)
        appNodes("Maps")[0].performClick()

        assertEquals(listOf(maps), launched)
        assertEquals(emptyList<Boolean>(), lockCalls)
    }

    // A list box's idle groups: what it shows while its drawer's search is blank.

    /** Maps opened last, then Clock. */
    private val twoOpened = AppHistory(lastUsed = mapOf(maps.key to 300L, apps[2].key to 200L))

    /** Messages installed last, then the rest in reverse list order: Settings, Maps, Clock, Camera, Calendar. */
    private val dated = apps.mapIndexed { i, a -> a.copy(installedAt = if (a.label == "Messages") 900L else 100L + i) }

    /** All apps on Personal with [idle] groups before typing, below Search when [search], on [dated] apps. */
    private fun idleList(vararg idle: String, search: Boolean = true) {
        val box = if (search) GridItem(ALL_APPS_ITEM, 0, 4, 19, 36) else GridItem(ALL_APPS_ITEM, 0, 0, 19, 36)
        val drawer = if (search) grid(GridItem(Section.Search, 0, 0, 19, 4), box) else grid(box)
        val s = LauncherSettings().copy(drawers = listOf(DEFAULT_HOME, drawer)).setBoxGroups(ALL_APPS_BOX_ID, listOf(PERSONAL_ID))
            .setBoxIdleGroups(ALL_APPS_BOX_ID, idle.toList())
        setDrawer(s, drawer, dated)
    }

    @Test
    fun aBoxWithIdleGroupsShowsThemAsTabsUntilYouType() {
        history = twoOpened
        idleList(RECENT_ID, NEW_ID)

        tab("Recent").assertIsSelected()
        tab("New").assertIsDisplayed()
        compose.onNodeWithTag(DynamicSectionTag).assertDoesNotExist()
        assertEquals(2, listedCount())
        assertTrue(appNodes("Maps").onFirst().getBoundsInRoot().left < appNodes("Clock").onFirst().getBoundsInRoot().left)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_idleTabs.png")

        tab("New").performClick()
        tab("New").assertIsSelected()
        assertEquals(apps.size, listedCount())
        // Newest first: Messages before Settings, Calendar last on the second row.
        val messages = appNodes("Messages").onFirst().getBoundsInRoot()
        assertTrue(messages.left < appNodes("Settings").onFirst().getBoundsInRoot().left)
        assertTrue(messages.top < appNodes("Calendar").onFirst().getBoundsInRoot().top)

        search("m")
        compose.onNodeWithTag(TabsTag).assertDoesNotExist()
        // All of Personal's matches, best first: Maps and Messages start with it, Camera only has it inside.
        assertEquals(3, listedCount())
        val lefts = listOf("Maps", "Messages", "Camera").map { appNodes(it).onFirst().getBoundsInRoot().left }
        assertEquals(lefts.sorted(), lefts)

        compose.onNodeWithContentDescription("Clear search").performClick()
        tab("New").assertIsSelected()
        tab("Recent").assertIsDisplayed()
        assertEquals(apps.size, listedCount())
    }

    @Test
    fun aSingleIdleGroupShowsBareAndItsEmptyLineWithNoApps() {
        history = twoOpened
        idleList(RECENT_ID)

        compose.onNodeWithTag(TabsTag).assertDoesNotExist()
        compose.onNodeWithTag(DynamicSectionTag).assertDoesNotExist()
        assertEquals(2, listedCount())
        appNodes("Maps").assertCountEquals(1)
        appNodes("Calendar").assertCountEquals(0)

        history = AppHistory.EMPTY
        compose.waitForIdle()
        assertEquals(0, listedCount())
        compose.onNodeWithText("No apps match").assertIsDisplayed()
    }

    @Test
    fun idleGroupsDoNothingOnADrawerWithoutSearch() {
        history = twoOpened
        idleList(RECENT_ID, NEW_ID, search = false)

        compose.onNodeWithTag(TabsTag).assertDoesNotExist()
        assertEquals(apps.size, listedCount())
        val tops = apps.map { appNodes(it.label).onFirst().getBoundsInRoot() }
        // A to Z: Calendar first, Settings last.
        assertTrue(tops.first().left < tops[1].left)
        assertTrue(tops.first().top < tops.last().top)
    }

    @Test
    fun enterWithABlankQueryLaunchesTheFirstIdleApp() {
        history = twoOpened
        idleList(RECENT_ID, NEW_ID)

        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf("Maps"), launched.map { it.label })
    }

    @Test
    fun aPausedWorkAppIsLeftOutOfTheSection() {
        history = AppHistory(lastUsed = mapOf(workSlack.key to 500L, maps.key to 300L))
        dynamicList(RECENT_ID, PERSONAL_ID, entries = withWork, workProfile = WorkProfileState(exists = true, paused = true))

        appNodes("Maps").assertCountEquals(2)
        compose.onNodeWithText("Slack").assertDoesNotExist()
    }

    @Test
    fun anUnpausedWorkAppIsInTheSection() {
        history = AppHistory(lastUsed = mapOf(workSlack.key to 500L, maps.key to 300L))
        dynamicList(RECENT_ID, PERSONAL_ID, entries = withWork, workProfile = withWorkProfile)

        appNodes("Slack").assertCountEquals(1)
        assertTrue(appNodes("Slack")[0].getBoundsInRoot().top < appNodes("Calendar")[0].getBoundsInRoot().top)
    }

    private val bankHistory = AppHistory(lastUsed = mapOf(privateBank.key to 500L, maps.key to 300L))

    @Test
    fun aLockedPrivateAppInTheSectionHasTheLockBadgeAndATapUnlocks() {
        history = bankHistory
        dynamicList(RECENT_ID, PERSONAL_ID, entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked)

        compose.onNode(hasContentDescription("Locked") and hasText("Bank")).assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Locked")).assertCountEquals(1)
        compose.onAllNodes(hasTestTag(LockBadgeTag), useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Bank").performClick()

        assertEquals(listOf(false), lockCalls)
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun anUnlockedPrivateAppInTheSectionLaunches() {
        history = bankHistory
        dynamicList(RECENT_ID, PERSONAL_ID, entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked)

        compose.onNode(hasContentDescription("Locked")).assertDoesNotExist()
        compose.onNodeWithTag(LockBadgeTag, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Bank").performClick()

        assertEquals(listOf(privateBank), launched)
        assertEquals(emptyList<Boolean>(), lockCalls)
    }

    @Test
    fun aLockedPrivateAppIsLeftOutWhileHideWhenLockedIsOn() {
        history = bankHistory
        dynamicList(RECENT_ID, PERSONAL_ID, entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked, hide = true)

        compose.onNodeWithText("Bank").assertDoesNotExist()
        appNodes("Maps").assertCountEquals(2)
    }

    @Test
    fun aPrivateAppInTheSectionKeepsTheSystemOnlyMenu() {
        history = bankHistory
        dynamicList(RECENT_ID, PERSONAL_ID, entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked)
        compose.onNodeWithText("Bank").performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertDoesNotExist()
        compose.onNodeWithText("Groups…").assertDoesNotExist()
    }

    @Test
    fun recentSectionShot() {
        history = bankHistory
        dynamicList(RECENT_ID, PERSONAL_ID, entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_recentSection.png")
    }

    @Test
    fun aLockedPrivateAppOnTheRecentTabHasTheBadgeAndATapUnlocks() {
        history = bankHistory
        dynamicList(RECENT_ID, PERSONAL_ID, entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked, tabs = true)

        compose.onNode(hasContentDescription("Locked") and hasText("Bank")).assertIsDisplayed()
        compose.onNodeWithText("Bank").performClick()
        assertEquals(listOf(false), lockCalls)
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun searchEnterOnALockedPrivateAppOfTheRecentTabUnlocksInsteadOfLaunching() {
        history = bankHistory
        dynamicList(RECENT_ID, PERSONAL_ID, entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateLocked, tabs = true)

        search("Bank")
        compose.onNodeWithTag(SearchFieldTag).performImeAction()

        assertEquals(listOf(false), lockCalls)
        assertEquals(emptyList<AppEntry>(), launched)
    }

    private fun listing(vararg ids: String, workProfile: WorkProfileState = WorkProfileState(false, false), entries: List<AppEntry> = apps) {
        val s = LauncherSettings(groups = DEFAULT_GROUPS + games).setBoxGroups(ALL_APPS_BOX_ID, ids.toList())
        setDrawer(s, s.drawers.first { it.id == "apps" }, entries, workProfile = workProfile)
    }

    private fun shownLabels() = listOf("Calendar", "Camera", "Clock", "Maps", "Messages", "Settings")
        .filter { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aListOfOneGroupShowsJustItsApps() {
        listing("g1")
        assertEquals(listOf("Clock", "Messages"), shownLabels())
    }

    @Test
    fun twoGroupsShowEachAppOnceAToZ() {
        listing("personal", "g1")
        compose.onAllNodesWithText("Clock").assertCountEquals(1)
        assertEquals(apps.map { it.label }, shownLabels())
    }

    @Test
    fun searchFiltersOnlyTheShownApps() {
        listing("g1")
        search("me")
        compose.onNodeWithText("Messages").assertIsDisplayed()
        compose.onNodeWithText("Camera").assertDoesNotExist()
    }

    @Test
    fun pausedLineNeedsAShownWorkGroup() {
        val paused = WorkProfileState(exists = true, paused = true)
        listing("personal", entries = withWork, workProfile = paused)
        compose.onNodeWithTag(WorkPausedTag).assertDoesNotExist()
    }

    @Test
    fun pausedLineNeedsAShownWorkGroupToo() {
        // Neither line without a listed Work group, nor without a work profile.
        listing("personal", entries = withWork, workProfile = WorkProfileState(exists = true, paused = false))
        compose.onNodeWithTag(WorkOnTag).assertDoesNotExist()
        compose.onNodeWithTag(WorkPausedTag).assertDoesNotExist()
    }

    @Test
    fun noWorkProfileShowsNeitherWorkLine() {
        listing("personal", "work", entries = withWork)
        compose.onNodeWithTag(WorkOnTag).assertDoesNotExist()
        compose.onNodeWithTag(WorkPausedTag).assertDoesNotExist()
    }

    @Test
    fun aRunningPersonalAndWorkListEndsWithTheWorkLineAndItsPauseButton() {
        var paused = 0
        val s = LauncherSettings(groups = DEFAULT_GROUPS + games).setBoxGroups(ALL_APPS_BOX_ID, listOf("personal", "work"))
        setDrawer(s, s.drawers.first { it.id == "apps" }, withWork, workProfile = WorkProfileState(exists = true, paused = false), onPauseWork = { paused++ })
        pageListTo(hasTestTag(WorkOnTag))
        compose.onNodeWithTag(WorkPausedTag).assertDoesNotExist()
        compose.onNodeWithText("Work apps").assertIsDisplayed()
        compose.onNodeWithText("Pause").assertIsDisplayed().performClick()
        assertEquals(1, paused)
    }

    @Test
    fun pausedLineShowsForAPersonalAndWorkList() {
        listing("personal", "work", entries = withWork, workProfile = WorkProfileState(exists = true, paused = true))
        pageListTo(hasTestTag(WorkPausedTag))
        compose.onNodeWithText("Work apps are paused").assertIsDisplayed()
    }

    // Tabs. Games holds personal Clock and work Maps.

    private val tabGames = AppGroup("g1", "Games", listOf(apps[2].key, workMaps.key))

    /** Personal, Work and Games on drawer "t" of Four columns: Search on row 0, the built-in box 6 rows below it, with [tabs]. */
    private fun tabbed(paused: Boolean = false, gestures: Map<Gesture, String> = emptyMap(), tabs: Boolean = true, vararg items: GridItem = arrayOf(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 19, 36)), onTurnOnWork: () -> Unit = {}) {
        val drawer = grid(*items, gestures = gestures)
        val s = LauncherSettings(groups = DEFAULT_GROUPS + tabGames).copy(drawers = listOf(DEFAULT_HOME, drawer)).setBoxGroups(ALL_APPS_BOX_ID, listOf("personal", "work", "g1"))
            .setBoxTabs(ALL_APPS_BOX_ID, tabs)
        setDrawer(s, s.drawers.first { it.id == "t" }, withWork, workProfile = WorkProfileState(exists = true, paused = paused), onTurnOnWork = onTurnOnWork)
    }

    private fun privateTabs(privateSpace: PrivateSpaceState, hide: Boolean = false) {
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 19, 36))
        val s = LauncherSettings().copy(drawers = listOf(DEFAULT_HOME, drawer)).setBoxGroups(ALL_APPS_BOX_ID, listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID))
            .setBoxTabs(ALL_APPS_BOX_ID, true)
            .setHidePrivateSpaceWhenLocked(hide)
        setDrawer(s, s.drawers.first { it.id == "t" }, withPrivate, workProfile = withWorkProfile, privateSpace = privateSpace)
    }

    @Test
    fun theLockedPrivateTabShowsOnlyTheUnlockLine() {
        privateTabs(privateLocked)
        compose.onNodeWithTag(PrivateSpaceTag).assertDoesNotExist()
        tab("Private space").performClick()
        // Opening the tab asks to unlock on its own.
        assertEquals(listOf(false), lockCalls)

        // Its Unlock stays in the bottom bar, to try again.
        compose.onNode(hasText("Unlock") and hasAnyAncestor(hasTestTag(PrivateSpaceBarTag))).assertIsDisplayed()
        assertEquals(0, listedCount())
        compose.onNodeWithText("Camera").assertDoesNotExist()
        compose.onNodeWithText("Unlock").performClick()
        assertEquals(listOf(false, false), lockCalls)
    }

    @Test
    fun openingTheLockedPrivateTabAsksToUnlockOnlyWhenItWasNotSelected() {
        privateTabs(privateLocked)
        tab("Work").performClick()
        assertEquals(emptyList<Boolean>(), lockCalls)
        tab("Private space").performClick()
        assertEquals(listOf(false), lockCalls)
        tab("Private space").performClick()
        tab("Personal").performClick()

        assertEquals(listOf(false), lockCalls)
    }

    @Test
    fun openingTheUnlockedPrivateTabDoesNotAsk() {
        privateTabs(privateUnlocked)
        tab("Private space").performClick()

        compose.onNodeWithText("Lock").assertIsDisplayed()
        assertEquals(emptyList<Boolean>(), lockCalls)
    }

    @Test
    fun theUnlockedPrivateTabShowsLockAndItsApps() {
        privateTabs(privateUnlocked)
        tab("Private space").performClick()

        compose.onNodeWithText("Lock").assertIsDisplayed()
        compose.onNodeWithText("Bank").assertIsDisplayed()
        compose.onNodeWithText("Camera").assertDoesNotExist()
        assertEquals(2, listedCount())
        search("ban")
        compose.onNodeWithText("Bank").assertIsDisplayed()
        compose.onAllNodes(appLabel("Maps")).assertCountEquals(0)
    }

    @Test
    fun lockedWithTheSwitchOnLeavesNoPrivateTab() {
        privateTabs(privateLocked, hide = true)

        tab("Personal").assertIsDisplayed()
        tab("Work").assertIsDisplayed()
        tab("Private space").assertDoesNotExist()
    }

    private fun tab(name: String) = compose.onNode(hasText(name) and hasAnyAncestor(hasTestTag(TabsTag)))

    /** How many apps All apps shows, work ones too. */
    private fun listedCount() = compose.onAllNodes(hasAnyAncestor(hasTestTag(AllAppsTag)) and hasTestTag(AppIconTag), useUnmergedTree = true)
        .fetchSemanticsNodes().size

    @Test
    fun showAsTabsDrawsATabPerGroupAcrossTheTopOfTheBoxInItsStrip() {
        tabbed()

        val box = bounds(AllAppsTag)
        assertDp("box left", 8f, box.left)
        assertDp("box width", 304f, box.width)
        assertDp("box top", 8 + 4 * unitRow, box.top)
        // Its tabs and its rows fill its 36 units.
        assertDp("box height", 36 * unitRow, box.height)
        val strip = bounds(TabsTag)
        assertDp("tabs left", 8f, strip.left)
        assertDp("tabs width", 304f, strip.width)
        assertDp("tabs top", box.top.value, strip.top)
        assertDp("tabs are the strip's height", TABS_STRIP_DP.toFloat(), strip.height)
        val tabs = listOf("Personal", "Work", "Games").map { tab(it).assertIsDisplayed().getBoundsInRoot() }
        val width = 304f / 3
        tabs.forEachIndexed { i, t ->
            assertDp("tab $i fills the height", TABS_STRIP_DP.toFloat(), t.height)
            assertDp("tab $i top", box.top.value, t.top)
            assertDp("tab $i is a third of the width", width, t.width)
            assertDp("tab $i left", 8 + i * width, t.left)
        }
        // The list starts below the tabs.
        val firstApp = compose.onAllNodes(hasAnyAncestor(hasTestTag(AllAppsTag)) and hasTestTag(AppIconTag), useUnmergedTree = true)
            .fetchSemanticsNodes().minOf { it.boundsInRoot.top } / compose.density.density
        assertTrue("$firstApp below ${strip.bottom}", firstApp >= strip.bottom.value)
        tab("Personal").assertIsSelected()
        tab("Work").assertIsNotSelected()
        tab("Games").assertIsNotSelected()
        // Only personal apps: one Maps, no Slack.
        compose.onAllNodesWithText("Maps").assertCountEquals(1)
        compose.onNodeWithText("Slack").assertDoesNotExist()
        assertEquals(apps.size, listedCount())
    }

    @Test
    fun tappingATabShowsOnlyItsGroup() {
        tabbed()
        tab("Games").performClick()

        tab("Games").assertIsSelected()
        tab("Personal").assertIsNotSelected()
        compose.onNodeWithText("Clock").assertIsDisplayed()
        compose.onAllNodesWithText("Maps").assertCountEquals(1)
        compose.onNodeWithText("Camera").assertDoesNotExist()
        compose.onNodeWithText("Slack").assertDoesNotExist()
        assertEquals(2, listedCount())

        tab("Work").performClick()
        compose.onNodeWithText("Slack").assertIsDisplayed()
        compose.onNodeWithText("Clock").assertDoesNotExist()
        assertEquals(2, listedCount())
    }

    @Test
    fun searchFiltersOnlyTheSelectedTab() {
        tabbed()
        tab("Games").performClick()
        search("ma")

        // Work Maps only: personal Maps is in Personal's tab.
        compose.onAllNodes(appLabel("Maps")).assertCountEquals(1)
        assertEquals(1, listedCount())
        compose.onNodeWithText("Clock").assertDoesNotExist()
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(workMaps), launched)
    }

    @Test
    fun openingThePausedWorkTabTurnsOnWorkOnlyWhenItWasNotSelected() {
        var turnedOn = 0
        tabbed(paused = true, onTurnOnWork = { turnedOn++ })
        assertEquals(0, turnedOn)
        tab("Work").performClick()
        assertEquals(1, turnedOn)
        tab("Work").performClick()
        tab("Games").performClick()
        tab("Personal").performClick()
        assertEquals(1, turnedOn)

        // The Work tab's Turn on stays in its bar, to try again.
        tab("Work").performClick()
        assertEquals(2, turnedOn)
        compose.onNode(hasText("Turn on") and hasAnyAncestor(hasTestTag(WorkBarTag))).assertIsDisplayed().performClick()
        assertEquals(3, turnedOn)
    }

    @Test
    fun openingTheRunningWorkTabDoesNotTurnOnWork() {
        var turnedOn = 0
        tabbed(paused = false, onTurnOnWork = { turnedOn++ })
        tab("Work").performClick()

        assertEquals(0, turnedOn)
    }

    @Test
    fun pausedWorkTabShowsOnlyThePausedLine() {
        tabbed(paused = true)
        compose.onNodeWithTag(WorkPausedTag).assertDoesNotExist()
        tab("Work").performClick()

        compose.onNodeWithText("Work apps are paused").assertIsDisplayed()
        compose.onNodeWithText("No apps match").assertDoesNotExist()
        assertEquals(0, listedCount())

        // An own group holding a work app ends with the line.
        tab("Games").performClick()
        compose.onNodeWithText("Clock").assertIsDisplayed()
        compose.onNodeWithText("Work apps are paused").assertIsDisplayed()
        assertEquals(1, listedCount())
    }

    @Test
    fun aHorizontalSwipeStartingOnTheTabsStillFiresTheDrawersSwipe() {
        tabbed(gestures = mapOf(Gesture.SwipeLeft to "x", Gesture.SwipeRight to "y"))
        compose.onNodeWithTag(TabsTag).performTouchInput { swipeLeft() }
        compose.onNodeWithTag(TabsTag).performTouchInput { swipeRight() }

        assertEquals(listOf(Gesture.SwipeLeft, Gesture.SwipeRight), swipes)
        tab("Personal").assertIsSelected()
    }

    @Test
    fun theSelectedTabIsClampedWhenGroupsGo() {
        tabbed()
        tab("Games").performClick()
        compose.runOnUiThread { saved = saved.setBoxGroups(ALL_APPS_BOX_ID, listOf("personal", "work")) }

        tab("Games").assertDoesNotExist()
        tab("Work").assertIsSelected()
        compose.onNodeWithText("Slack").assertIsDisplayed()
    }

    @Test
    fun withoutTabsEveryChosenGroupIsListed() {
        tabbed(tabs = false)
        compose.onNodeWithTag(TabsTag).assertDoesNotExist()
        compose.onAllNodesWithText("Maps").assertCountEquals(2)
        compose.onNodeWithText("Slack").assertIsDisplayed()
    }

    @Test
    fun tabsInsideTheBoxShot() {
        tabbed()
        tab("Games").performClick()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_boxTabs.png")
    }

    /** Drawer "t" with two list boxes side by side: the built-in one on Personal and Work, "b1" on Games and Work; both with tabs when [tabs]. */
    private fun twoBoxes(tabs: Boolean) {
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 10, 36), GridItem(Section.AppBox("b1"), 10, 4, 9, 36))
        val s = LauncherSettings(groups = DEFAULT_GROUPS + tabGames).copy(drawers = listOf(DEFAULT_HOME, drawer))
            .setBoxGroups(ALL_APPS_BOX_ID, listOf(PERSONAL_ID, WORK_ID)).setBoxTabs(ALL_APPS_BOX_ID, tabs)
            .addAppBox("Games box", AppBoxKind.List(listOf("g1", WORK_ID), tabs))
        setDrawer(s, s.drawers.first { it.id == "t" }, withWork, workProfile = WorkProfileState(exists = true, paused = false))
    }

    /** [name]'s tab in the two-column box whose left edge is [left] dp. */
    private fun boxTab(name: String, left: Int) = compose.onNode(
        hasText(name) and hasAnyAncestor(hasTestTag(TabsTag)) and
            SemanticsMatcher("in the box at $left dp") { (it.boundsInRoot.left / compose.density.density - left) in 0f..151f },
    )

    @Test
    fun eachBoxKeepsItsOwnSelectedTab() {
        twoBoxes(tabs = true)
        compose.onAllNodes(hasTestTag(TabsTag)).assertCountEquals(2)
        boxTab("Personal", 8).assertIsSelected()
        boxTab("Work", 160).assertIsSelected()
        boxTab("Games", 160).performClick().assertIsSelected()
        boxTab("Work", 160).assertIsNotSelected()
        boxTab("Personal", 8).assertIsSelected()
        boxTab("Work", 8).performClick().assertIsSelected()
        boxTab("Games", 160).assertIsSelected()
        // Work's Slack in the built-in box; Games' Clock in the other.
        compose.onNodeWithText("Slack").assertIsDisplayed()
        compose.onNodeWithText("Clock").assertIsDisplayed()
    }

    @Test
    fun searchFiltersEveryListBoxAndEnterLaunchesTheFirstBoxsMatch() {
        twoBoxes(tabs = false)
        // Personal Maps on the left, work Maps in both.
        compose.onAllNodesWithText("Maps").assertCountEquals(3)
        search("cl")
        // Clock: personal, so in the built-in box, and in Games.
        compose.onAllNodesWithText("Clock").assertCountEquals(2)
        compose.onAllNodes(appLabel("Maps")).assertCountEquals(0)
        compose.onNodeWithText("Camera").assertDoesNotExist()
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(apps[2]), launched)
    }

    /** Drawer "t" with two list boxes side by side: the built-in one on [left] groups, "b1" on [right]; [extra] groups added to the defaults. */
    private fun sideBySide(
        left: List<String>,
        right: List<String>,
        extra: List<AppGroup>,
        entries: List<AppEntry> = apps,
        privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
    ) {
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 10, 36), GridItem(Section.AppBox("b1"), 10, 4, 9, 36))
        val s = LauncherSettings(groups = DEFAULT_GROUPS + extra).copy(drawers = listOf(DEFAULT_HOME, drawer))
            .setBoxGroups(ALL_APPS_BOX_ID, left).addAppBox("Right box", AppBoxKind.List(right, false))
        setDrawer(s, s.drawers.first { it.id == "t" }, entries, privateSpace = privateSpace)
    }

    @Test
    fun enterLaunchesTheBestMatchOverAWeakerOneInAnEarlierBox() {
        val messages = apps[4]
        sideBySide(listOf("g1"), listOf("g2"), listOf(AppGroup("g1", "Left", listOf(camera.key)), AppGroup("g2", "Right", listOf(messages.key))))
        search("me")

        // Camera has "me" inside; Messages starts with it.
        compose.onNodeWithText("Camera").assertIsDisplayed()
        compose.onNodeWithText("Messages").assertIsDisplayed()
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(messages), launched)
    }

    @Test
    fun enterOnTheBestMatchInALockedPrivateSpaceUnlocksInsteadOfLaunching() {
        history = bankHistory
        val urban = AppEntry("Urban", "urban", "urban.Main")
        sideBySide(
            listOf("g1"), listOf(RECENT_ID), listOf(AppGroup("g1", "Left", listOf(urban.key))),
            entries = visibleApps(withPrivate + urban, "self", "self.Main"), privateSpace = privateLocked,
        )
        search("ban")

        // Urban has "ban" inside, in the earlier box; locked Bank on Recent starts with it.
        compose.onNodeWithText("Urban").assertIsDisplayed()
        compose.onNode(hasContentDescription("Locked") and hasText("Bank")).assertIsDisplayed()
        compose.onNodeWithTag(SearchFieldTag).performImeAction()
        assertEquals(listOf(false), lockCalls)
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun aFreeGridBoxDrawsItsGroupsAppsAndNoListTabs() {
        val drawer = grid(GridItem(Section.AppBox("b1"), 0, 0, 12, 12))
        val s = LauncherSettings(groups = DEFAULT_GROUPS + games).copy(drawers = listOf(DEFAULT_HOME, drawer))
            .addAppBox("Grid", AppBoxKind.FreeGrid("g1", emptyMap()))
        setDrawer(s, s.drawers.first { it.id == "t" })
        compose.onNodeWithTag(AllAppsTag).assertDoesNotExist()
        compose.onNodeWithTag(FreeGridTag).assertIsDisplayed()
        assertEquals(games.apps.map { k -> apps.first { it.key == k }.label }.sorted(), shownLabels().sorted())
    }

    // Hidden. Calendar is the hidden app; Maps also has a work copy.

    private val calendar = apps[0]
    private val allApps = arrayOf(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 19, 24))

    /** The drawer "t" listing [ids] (with Hidden holding [hidden]) over [entries], its items [items]. */
    private fun hiding(vararg ids: String, hidden: List<AppEntry> = listOf(calendar), entries: List<AppEntry> = apps, items: Array<GridItem> = allApps, tabs: Boolean = false) {
        val groups = DEFAULT_GROUPS.map { if (it.id == HIDDEN_ID) it.copy(apps = hidden.map { h -> h.key }) else it }
        val s = LauncherSettings(groups = groups).copy(drawers = listOf(DEFAULT_HOME, grid(*items))).setBoxGroups(ALL_APPS_BOX_ID, ids.toList())
            .setBoxTabs(ALL_APPS_BOX_ID, tabs)
        setDrawer(s, s.drawers.first { it.id == "t" }, entries, workProfile = WorkProfileState(true, false))
    }

    private fun badges() = compose.onAllNodes(hasContentDescription("Hidden")).fetchSemanticsNodes().size

    @Test
    fun aPersonalListLeavesAHiddenAppOut() {
        hiding(PERSONAL_ID)
        compose.onNodeWithText("Calendar").assertDoesNotExist()
        compose.onNodeWithText("Camera").assertIsDisplayed()
        search("cal")
        compose.onNodeWithText("Calendar").assertDoesNotExist()
        compose.onNodeWithText("No apps match").assertIsDisplayed()
        assertEquals(0, badges())
    }

    @Test
    fun aPersonalAndHiddenListShowsTheHiddenAppWithABadge() {
        hiding(PERSONAL_ID, HIDDEN_ID)
        compose.onNodeWithText("Calendar").assertIsDisplayed()
        compose.onNodeWithText("Camera").assertIsDisplayed()
        assertEquals(1, badges())
        compose.onNode(hasContentDescription("Hidden") and hasText("Calendar")).assertExists()
    }

    @Test
    fun hiddenBadgeShot() {
        hiding(PERSONAL_ID, HIDDEN_ID)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppDrawer_hiddenBadge.png")
    }

    @Test
    fun aHiddenOnlyListShowsItsAppsWithoutABadge() {
        hiding(HIDDEN_ID)
        compose.onNodeWithText("Calendar").assertIsDisplayed()
        compose.onNodeWithText("Camera").assertDoesNotExist()
        assertEquals(0, badges())
    }

    @Test
    fun aHiddenOnlyListWithNothingHiddenSaysSo() {
        hiding(HIDDEN_ID, hidden = emptyList())
        compose.onNodeWithText("No hidden apps").assertIsDisplayed()
        search("zzz")
        compose.onNodeWithText("No hidden apps").assertIsDisplayed()
        compose.onNodeWithText("No apps match").assertDoesNotExist()
    }

    @Test
    fun hiddenAppsWithoutAMatchStillSayNoAppsMatch() {
        hiding(HIDDEN_ID)
        search("zzz")
        compose.onNodeWithText("No apps match").assertIsDisplayed()
        compose.onNodeWithText("No hidden apps").assertDoesNotExist()
    }

    @Test
    fun hiddenIsTheLastTabAndTheOtherTabsLeaveItsAppsOut() {
        hiding(PERSONAL_ID, HIDDEN_ID, tabs = true)
        compose.onAllNodes(hasAnyAncestor(hasTestTag(TabsTag)) and hasText("Hidden")).assertCountEquals(1)
        assertTrue(tab("Hidden").getBoundsInRoot().left > tab("Personal").getBoundsInRoot().left)
        tab("Personal").assertIsSelected()
        compose.onNodeWithText("Calendar").assertDoesNotExist()
        compose.onNodeWithText("Camera").assertIsDisplayed()
        tab("Hidden").performClick()
        compose.onNodeWithText("Calendar").assertIsDisplayed()
        compose.onNodeWithText("Camera").assertDoesNotExist()
        assertEquals(0, badges())
    }

    @Test
    fun anEmptyHiddenTabSaysNoHiddenApps() {
        hiding(PERSONAL_ID, HIDDEN_ID, hidden = emptyList(), tabs = true)
        tab("Hidden").performClick()
        compose.onNodeWithText("No hidden apps").assertIsDisplayed()
    }

    @Test
    fun aHiddenAppPinnedToTheDrawerIsStillDrawnWithoutABadge() {
        hiding(PERSONAL_ID, HIDDEN_ID, items = arrayOf(GridItem(Section.App(calendar.key), 0, 0, 6, 6), GridItem(ALL_APPS_ITEM, 0, 6, 19, 24)))
        // The pinned cell plus the badged one in the list.
        compose.onAllNodesWithText("Calendar").assertCountEquals(2)
        assertEquals(1, badges())
        // The pinned cell is the upper one: it has no "Hidden" description, the listed one does.
        val cells = compose.onAllNodesWithText("Calendar").fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }
        assertTrue(SemanticsProperties.ContentDescription !in cells.first().config)
        assertEquals(listOf("Hidden"), cells.last().config[SemanticsProperties.ContentDescription])
    }

    @Test
    fun aHiddenWorkCopyDoesNotHideThePersonalCopy() {
        hiding(PERSONAL_ID, hidden = listOf(workMaps), entries = withWork)
        compose.onNodeWithText("Maps").assertIsDisplayed()
        compose.onAllNodesWithText("Maps").assertCountEquals(1)
        assertEquals(0, badges())
    }

    @Test
    fun theGroupsDialogListsHiddenLastAndChecksHideTheApp() {
        val s = LauncherSettings(groups = DEFAULT_GROUPS.let { it.take(3) + AppGroup("g1", "Games") + it.drop(3) })
        setDrawer(s, DEFAULT_DRAWER)
        compose.onNodeWithText("Calendar").performTouchInput { longClick() }
        compose.onNodeWithText("Groups…").performClick()
        assertTrue(compose.onNodeWithText("Games").getBoundsInRoot().top < compose.onNodeWithText("Hidden").getBoundsInRoot().top)
        compose.onNodeWithText("Make groups in Settings › Groups").assertDoesNotExist()
        compose.onNodeWithText("Hidden").performClick()
        assertEquals(listOf(calendar.key), saved.groups.first { it.id == HIDDEN_ID }.apps)
        compose.onNodeWithText("Hidden").performClick()
        assertEquals(emptyList<String>(), saved.groups.first { it.id == HIDDEN_ID }.apps)
    }

    private fun privateOnlyFor(groups: List<String>, tabs: Boolean, tab: Int = 0): Boolean {
        val s = LauncherSettings().setBoxGroups(ALL_APPS_BOX_ID, groups).setBoxTabs(ALL_APPS_BOX_ID, tabs)
        val box = s.appBox(ALL_APPS_BOX_ID)!!
        return listBoxView(s, box, withPrivate, "", withWorkProfile, privateUnlocked, tab, withPrivate, AppHistory.EMPTY).privateOnly
    }

    @Test
    fun aBoxIsPrivateOnlyWhenItsOnlyShownContentIsThePrivateSpace() {
        assertTrue(privateOnlyFor(listOf(PRIVATE_ID), tabs = false))
        assertTrue(privateOnlyFor(listOf(PERSONAL_ID, PRIVATE_ID), tabs = true, tab = 1))
        assertFalse(privateOnlyFor(listOf(PERSONAL_ID, PRIVATE_ID), tabs = true, tab = 0))
        assertFalse(privateOnlyFor(listOf(PERSONAL_ID, PRIVATE_ID), tabs = false))
        assertFalse(privateOnlyFor(listOf(PERSONAL_ID), tabs = false))
    }

    private val noStore = PrivateStore("No app store", null, present = false) { storeOpened++ }

    @Test
    fun aNoAppStoreTileOpensTheGuideSheetInsteadOfTheStore() {
        showStoreDrawer(privateStore = noStore)
        scrollToPrivate()
        compose.onNodeWithTag(PrivateStoreTag).assertIsDisplayed()
        compose.onNodeWithText("No app store").assertIsDisplayed()
        compose.onNodeWithTag(PrivateStoreGuideTag).assertDoesNotExist()
        compose.onNodeWithTag(PrivateStoreTag).performClick()
        compose.onNodeWithTag(PrivateStoreGuideTag).assertIsDisplayed()
        compose.onNodeWithText("No app store in your private space").assertIsDisplayed()
        compose.onNodeWithTag(PrivateCopyCommandTag).assertDoesNotExist()
        assertEquals(0, storeOpened)
        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(PrivateStoreGuideTag).assertDoesNotExist()
    }

    @Test
    fun theGuideSheetsButtonIsPrivateSpaceSettingsWhenGivenAndDismissesAfterTheTap() {
        var settings = 0
        privateStoreIconLoader = { _, _, size, _, _, _, _ -> Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888) }
        setDrawer(entries = withPrivate, workProfile = withWorkProfile, privateSpace = privateUnlocked, privateStore = noStore, onPrivateSpaceSettings = { settings++ })
        scrollToPrivate()
        compose.onNodeWithTag(PrivateStoreTag).performClick()
        compose.onNodeWithTag(PrivateStoreGuideTag).assertIsDisplayed()
        compose.onNode(hasText("Private space settings") and hasAnyAncestor(hasTestTag(PrivateStoreGuideTag))).performClick()
        compose.waitForIdle()
        assertEquals(1, settings)
        compose.onNodeWithTag(PrivateStoreGuideTag).assertDoesNotExist()
    }

    @Test
    fun theGuideSheetsButtonIsSecuritySettingsWithoutAPrivateSpaceSettingsAction() {
        showStoreDrawer(privateStore = noStore)
        scrollToPrivate()
        compose.onNodeWithTag(PrivateStoreTag).performClick()
        compose.onNodeWithText("Security settings").assertIsDisplayed()
        compose.onNodeWithText("Private space settings").assertDoesNotExist()
    }

    @Test
    fun aPresentStoreTapOpensItWithoutTheGuideSheet() {
        showStoreDrawer()
        scrollToPrivate()
        compose.onNodeWithTag(PrivateStoreTag).performClick()
        assertEquals(1, storeOpened)
        compose.onNodeWithTag(PrivateStoreGuideTag).assertDoesNotExist()
    }

    // ---- Search results in the first list box ----

    /** The icons of the "Search with" bar, by content description, in order. */
    private fun barIcons() = compose.onAllNodes(hasContentDescription("Search ", substring = true) and hasAnyAncestor(hasTestTag(SearchWithBarTag)))
        .fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].joinToString("") }

    @Test
    fun noListBoxShowsTheCalculatorLineOrTheBar() {
        twoBoxes(tabs = false)
        search("1+1")

        compose.onNodeWithTag(CalculatorLineTag).assertDoesNotExist()
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
        compose.onAllNodesWithText("No apps match").assertCountEquals(2)
    }

    @Test
    fun theBarHoldsTheEngineThenEachEnabledTarget() {
        setDrawer(drawer = bothItems)
        search("maps")
        assertEquals(listOf("Search Google", "Search YouTube", "Search Maps", "Search Play Store", "Search Wikipedia"), barIcons())
    }

    @Test
    fun aKeywordQueryShowsThePickedTargetAloneInTheBar() {
        setDrawer(drawer = bothItems)
        search("yt cats")
        assertEquals(listOf("Search YouTube"), barIcons())
    }

    @Test
    fun tappingTheBarsEngineOpensTheSearchAndClearsTheQuery() {
        defaultBrowser("org.browser")
        setDrawer(drawer = bothItems)
        search("cats")
        compose.onNode(hasContentDescription("Search Google") and hasAnyAncestor(hasTestTag(SearchWithBarTag))).performClick()

        assertEquals("https://www.google.com/search?q=cats", shadowOf(compose.activity).nextStartedActivity.dataString)
        assertQuery("")
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
    }

    @Test
    fun aPillThatOpensAnotherDrawerShowsNoBarAndNoCalculatorLine() {
        setDrawer(onSearchTap = {}, query = "1+1")
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
        compose.onNodeWithTag(CalculatorLineTag).assertDoesNotExist()
    }

    @Test
    fun aDrawerWithNoListBoxShowsNoBarAndNoCalculatorLine() {
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), app(apps[0], 0, 4))
        setDrawer(LauncherSettings().copy(drawers = listOf(DEFAULT_HOME, drawer)), drawer)
        search("1+1")
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        compose.onNodeWithTag(SearchWithBarTag).assertDoesNotExist()
        compose.onNodeWithTag(CalculatorLineTag).assertDoesNotExist()
    }

    @Test
    fun searchingAddsNoLineToTheBoxSoNoRowMoves() {
        val many = (1..40).map { AppEntry("Ap$it", "p$it", "p$it.Main") }
        setDrawer(entries = many)
        val label = hasText("Ap", substring = true) and !hasTestTag(SearchFieldTag)
        fun tops() = compose.onAllNodes(label).fetchSemanticsNodes().map { it.boundsInRoot.top }.distinct().sorted()
        val before = tops()
        search("Ap")

        assertTrue("several lines before: $before", before.size >= 3)
        assertEquals(before, tops())
    }

    // ---- Group shortcuts in list boxes ----

    private val dailyNews = Section.Shortcut("chrome", "daily", "Daily news")

    /** A drawer with list box "b1" over its whole width on own group "g1" ("Games") holding Chrome, Maps and the shortcut [dailyNews]. */
    private fun shortcutGroupBox(tabs: Boolean = false, query: String = "") {
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), GridItem(Section.AppBox("b1"), 0, 4, 19, 36))
        val s = LauncherSettings(groups = DEFAULT_GROUPS.let { it.take(5) + AppGroup("g1", "Games") + it.drop(5) })
            .copy(drawers = listOf(DEFAULT_HOME, drawer))
            .setInGroup("g1", chrome.key, true).setInGroup("g1", maps.key, true).setShortcutInGroup("g1", dailyNews, true)
            .addAppBox("Games box", AppBoxKind.List(listOf("g1"), tabs))
        setDrawer(s, s.drawers.first { it.id == "t" }, apps + chrome, query = query)
    }

    /** The labels of Chrome, Daily news and Maps in reading order. */
    private fun readingOrder() = listOf("Chrome", "Daily news", "Maps")
        .sortedWith(compareBy({ top(it).value.roundToInt() }, { compose.onNodeWithText(it).getBoundsInRoot().left.value }))

    @Test
    fun aListBoxOnAnOwnGroupShowsItsShortcutAmongItsAppsByLabel() {
        shortcutGroupBox()

        assertEquals(listOf("Chrome", "Daily news", "Maps"), readingOrder())
    }

    @Test
    fun aTabOfATabbedListShowsTheGroupsShortcut() {
        shortcutGroupBox(tabs = true)

        compose.onNodeWithText("Daily news").assertIsDisplayed()
    }

    @Test
    fun typingInTheSearchLeavesTheListBoxWithAppsOnly() {
        shortcutGroupBox()
        search("chr")

        compose.onNodeWithText("Chrome").assertIsDisplayed()
        compose.onNodeWithText("Daily news").assertDoesNotExist()
    }

    @Test
    fun aShortcutInAListBoxHasGroupsAndRemoveFromItsGroup() {
        shortcutGroupBox()
        compose.onNodeWithText("Daily news").performTouchInput { longClick() }

        compose.onNodeWithText("Remove from Games").assertIsDisplayed()
        compose.onNodeWithText("Groups…").performClick()
        compose.onNodeWithText("Games").performClick()
        assertEquals(emptyList<Section.Shortcut>(), saved.groups.first { it.id == "g1" }.shortcuts)
    }

    @Test
    fun removeFromTheGroupTakesTheShortcutOutOfTheListBox() {
        shortcutGroupBox()
        compose.onNodeWithText("Daily news").performTouchInput { longClick() }
        compose.onNodeWithText("Remove from Games").performClick()

        assertEquals(emptyList<Section.Shortcut>(), saved.groups.first { it.id == "g1" }.shortcuts)
    }

    @Test
    fun aPinnedShortcutsMenuHasGroupsAndSavesTheGroupsItIsPutIn() {
        val s = LauncherSettings(groups = DEFAULT_GROUPS.let { it.take(5) + AppGroup("g1", "Games") + it.drop(5) })
        val drawer = shortcutDrawer()
        setDrawer(s, drawer, dragHost = true, entries = apps)
        pressAndHold("Docs")
        compose.onNodeWithTag(DrawerTag).performTouchInput { up() }

        compose.onNodeWithText("Groups…").performClick()
        compose.onNodeWithText("Hidden").assertDoesNotExist()
        compose.onNodeWithText("Games").performClick()
        assertEquals(listOf(docs), saved.groups.first { it.id == "g1" }.shortcuts)
    }

    // ---- Shortcut lines in the first list box ----

    private val chrome = AppEntry("Chrome", "chrome", "chrome.Main")
    private val incognito = IndexedShortcut("chrome", "incognito", "New incognito tab", null, null)

    private fun shortcutLines() = compose.onAllNodesWithTag(ShortcutLineTag)

    @Test
    fun noListBoxShowsTheShortcutLine() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 10, 36), GridItem(Section.AppBox("b1"), 10, 4, 9, 36))
        val s = LauncherSettings().copy(drawers = listOf(DEFAULT_HOME, drawer)).addAppBox("Games box", AppBoxKind.List(listOf(PERSONAL_ID), false))
        setDrawer(s, s.drawers.first { it.id == "t" }, apps + chrome + AppEntry("Incog Notes", "incog", "incog.Main"))
        search("incog")

        shortcutLines().assertCountEquals(0)
        compose.onAllNodes(hasText("Incog Notes") and hasAnyAncestor(hasTestTag(AllAppsTag))).onFirst().assertIsDisplayed()
    }

    @Test
    fun everyShortcutShowsBestTierFirst() {
        shortcutIndex = listOf("Zed incog", "incog five", "incog four", "incog one", "Incog zero").mapIndexed { i, l -> IndexedShortcut("chrome", "s$i", l, null, null) }
        shortcutSystem = FakeShortcuts()
        setDrawer(drawer = bothItems, entries = apps + chrome)
        search("incog")

        val texts = shortcutLines().fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString("") }
        // Prefix matches first, in label order; the word-prefix one ("Zed incog") is the worst tier and comes last.
        assertEquals(listOf("Chrome: incog five", "Chrome: incog four", "Chrome: incog one", "Chrome: Incog zero", "Chrome: Zed incog"), texts)
    }

    @Test
    fun noShortcutLineFollowsTheAppRowsOnALaterPage() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        val many = (1..8).map { AppEntry("Incog $it", "i$it", "i$it.Main") } + chrome
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 19, 17))
        setDrawer(LauncherSettings().copy(drawers = listOf(DEFAULT_HOME, drawer)), drawer, many)
        search("incog")

        compose.onNode(hasText("Incog 1") and hasAnyAncestor(hasTestTag(AllAppsTag))).assertIsDisplayed()
        shortcutLines().assertCountEquals(0)
    }

    @Test
    fun tappingAShortcutLineStartsItAndClearsTheQuery() {
        val fake = FakeShortcuts()
        shortcutIndex = listOf(incognito)
        shortcutSystem = fake
        setDrawer(drawer = bothItems, entries = apps + chrome)
        search("incog")
        compose.onNodeWithTag(ShortcutLineTag).performClick()

        assertEquals(listOf(Section.Shortcut("chrome", "incognito", "New incognito tab", null)), fake.started)
        assertQuery("")
        shortcutLines().assertCountEquals(0)
    }

    @Test
    fun aShortcutThatDoesNotStartKeepsTheQueryAndToasts() {
        val fake = FakeShortcuts(startsOk = false)
        shortcutIndex = listOf(incognito)
        shortcutSystem = fake
        setDrawer(drawer = bothItems, entries = apps + chrome)
        search("incog")
        compose.onNodeWithTag(ShortcutLineTag).performClick()

        assertEquals(1, fake.started.size)
        assertQuery("incog")
        assertEquals("This shortcut isn't available", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun shortcutsOfAPausedWorkAppsAndALockedPrivateSpaceStayOut() {
        shortcutSystem = FakeShortcuts()
        shortcutIndex = listOf(IndexedShortcut("slack", "w", "Work incog", 10L, null), IndexedShortcut("bank", "p", "Private incog", 12L, null))
        val bank = AppEntry("Bank", "bank", "bank.Main", profile = 12, privateSpace = true)
        setDrawer(drawer = bothItems, entries = withWork + bank, workProfile = WorkProfileState(exists = true, paused = true), privateSpace = privateLocked)
        search("incog")
        shortcutLines().assertCountEquals(0)
    }

    @Test
    fun shortcutsOfARunningWorkAppsAndAnUnlockedPrivateSpaceShow() {
        shortcutSystem = FakeShortcuts()
        shortcutIndex = listOf(IndexedShortcut("slack", "w", "Work incog", 10L, null), IndexedShortcut("bank", "p", "Private incog", 12L, null))
        val bank = AppEntry("Bank", "bank", "bank.Main", profile = 12, privateSpace = true)
        setDrawer(drawer = bothItems, entries = withWork + bank, workProfile = withWorkProfile, privateSpace = privateUnlocked)
        search("incog")
        shortcutLines().assertCountEquals(2)
    }

    @Test
    fun noShortcutLinesWhileThePillIsATapTargetOrTheQueryIsBlank() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        setDrawer(drawer = bothItems, entries = apps + chrome, onSearchTap = {}, query = "incog")
        shortcutLines().assertCountEquals(0)
    }

    @Test
    fun aBlankQueryShowsNoShortcutLines() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        setDrawer(drawer = bothItems, entries = apps + chrome)
        shortcutLines().assertCountEquals(0)
    }

    @Test
    fun aQueryMatchingOnlyAShortcutShowsItsLineInTheQuickResultsItem() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        setDrawer(drawer = bothItems, entries = apps + chrome)
        search("incog")

        shortcutLines().assertCountEquals(1)
    }

    @Test
    fun aTurnedOffAppsShortcutStaysOutWhileAnotherAppsShows() {
        val other = AppEntry("Other", "other", "other.Main")
        shortcutIndex = listOf(incognito, IndexedShortcut("other", "incog2", "Other incognito", null, null))
        shortcutSystem = FakeShortcuts()
        val off = searchScreen(searchWithAt16, quickResultsAt20, search = SearchConfig(quick = QuickResultsConfig(shortcutsOff = setOf(chrome.key))))
        setDrawer(drawer = off, entries = apps + chrome + other)
        search("incog")

        shortcutLines().assertCountEquals(1)
        compose.onNodeWithText("Other incognito", substring = true).assertExists()
    }

    // ---- Settings lines in the first list box ----

    private val wifiScreen = AvailableSettingsScreen(SETTINGS_SCREENS.first { it.id == "wifi" }, "Wi-Fi")
    private val bluetoothScreen = AvailableSettingsScreen(SETTINGS_SCREENS.first { it.id == "bluetooth" }, "Bluetooth")
    private val settingsApp = AppEntry("System", "com.android.settings", "com.android.settings.Main")

    private fun settingsLines() = compose.onAllNodesWithTag(SettingsLineTag)

    private fun settingsLineTexts() = settingsLines().fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString("") }

    @Suppress("DEPRECATION")
    private fun registerSettingsApp() {
        val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = settingsApp.packageName; name = settingsApp.className } }
        shadowOf(compose.activity.packageManager).addResolveInfoForIntent(Intent(android.provider.Settings.ACTION_SETTINGS), info)
    }

    @Test
    fun noListBoxShowsTheSettingsLine() {
        settingsScreens = listOf(wifiScreen, bluetoothScreen)
        registerSettingsApp()
        val drawer = grid(GridItem(Section.Search, 0, 0, 19, 4), GridItem(ALL_APPS_ITEM, 0, 4, 10, 36), GridItem(Section.AppBox("b1"), 10, 4, 9, 36))
        val s = LauncherSettings().copy(drawers = listOf(DEFAULT_HOME, drawer)).addAppBox("Games box", AppBoxKind.List(listOf(PERSONAL_ID), false))
        setDrawer(s, s.drawers.first { it.id == "t" }, apps + settingsApp + AppEntry("Wi-Fi Analyzer", "wa", "wa.Main"))
        search("wi-fi")

        settingsLines().assertCountEquals(0)
        compose.onAllNodes(hasText("Wi-Fi Analyzer") and hasAnyAncestor(hasTestTag(AllAppsTag))).onFirst().assertIsDisplayed()
    }

    @Test
    fun theSettingsLineReadsSettingsWithoutASettingsApp() {
        settingsScreens = listOf(wifiScreen)
        setDrawer(drawer = bothItems)
        search("wifi")
        assertEquals(listOf("Settings: Wi-Fi"), settingsLineTexts())
    }

    @Test
    fun threeShortcutsAndAnExactSettingsScreenShowFourLinesSettingsFirst() {
        shortcutIndex = listOf("wifi one", "wifi two", "wifi three").mapIndexed { i, l -> IndexedShortcut("chrome", "s$i", l, null, null) }
        shortcutSystem = FakeShortcuts()
        settingsScreens = listOf(wifiScreen)
        setDrawer(drawer = bothItems, entries = apps + chrome)
        search("wifi")

        assertEquals(1, settingsLines().fetchSemanticsNodes().size)
        assertEquals(3, shortcutLines().fetchSemanticsNodes().size)
        val texts = compose.onAllNodes(hasTestTag(SettingsLineTag) or hasTestTag(ShortcutLineTag)).fetchSemanticsNodes()
        assertEquals(4, texts.size)
        assertTrue(texts[0].config[SemanticsProperties.Text].joinToString("").startsWith("Settings: "))
    }

    @Test
    fun tappingTheSettingsLineOpensTheScreenAndClearsTheQuery() {
        settingsScreens = listOf(wifiScreen)
        setDrawer(drawer = bothItems)
        search("wifi")
        compose.onNodeWithTag(SettingsLineTag).performClick()

        assertEquals(android.provider.Settings.ACTION_WIFI_SETTINGS, shadowOf(compose.activity.application).nextStartedActivity.action)
        assertQuery("")
        settingsLines().assertCountEquals(0)
    }

    @Test
    fun aSettingsScreenThatDoesNotOpenKeepsTheQueryAndToasts() {
        settingsScreens = listOf(wifiScreen)
        shadowOf(compose.activity.application).checkActivities(true)
        setDrawer(drawer = bothItems)
        search("wifi")
        compose.onNodeWithTag(SettingsLineTag).performClick()

        assertQuery("wifi")
        assertEquals("This settings screen can't be opened", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aQueryMatchingOnlyASettingsScreenShowsItsLineInTheQuickResultsItem() {
        settingsScreens = listOf(wifiScreen)
        setDrawer(drawer = bothItems)
        search("wifi")

        settingsLines().assertCountEquals(1)
    }

    @Test
    fun noSettingsLinesWhileThePillIsATapTargetOrTheQueryIsBlank() {
        settingsScreens = listOf(wifiScreen)
        setDrawer(drawer = bothItems, onSearchTap = {}, query = "wifi")
        settingsLines().assertCountEquals(0)
    }

    @Test
    fun aBlankQueryShowsNoSettingsLines() {
        settingsScreens = listOf(wifiScreen)
        setDrawer(drawer = bothItems)
        settingsLines().assertCountEquals(0)
    }

    @Test
    fun theQuickResultsKindsSwitchedOffShowNowhere() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        settingsScreens = listOf(wifiScreen)
        val entries = apps + chrome
        val clear = { compose.onNodeWithTag(SearchFieldTag).performTextClearance() }
        setDrawer(drawer = searchScreen(quickResultsAt20, search = SearchConfig(quick = QuickResultsConfig(calculator = false, shortcuts = false, settings = false))), entries = entries)
        search("2+2")
        compose.onNodeWithTag(CalculatorLineTag).assertDoesNotExist()
        clear()
        search("incog")
        compose.onNodeWithTag(ShortcutLineTag).assertDoesNotExist()
        clear()
        search("wifi")
        compose.onNodeWithTag(SettingsLineTag).assertDoesNotExist()
    }

    @Test
    fun theQuickResultsKindsSwitchedOnShow() {
        shortcutIndex = listOf(incognito)
        shortcutSystem = FakeShortcuts()
        settingsScreens = listOf(wifiScreen)
        setDrawer(drawer = searchScreen(quickResultsAt20), entries = apps + chrome)
        val clear = { compose.onNodeWithTag(SearchFieldTag).performTextClearance() }
        search("2+2")
        compose.onNodeWithTag(CalculatorLineTag).assertIsDisplayed()
        clear()
        search("incog")
        compose.onNodeWithTag(ShortcutLineTag).assertIsDisplayed()
        clear()
        search("wifi")
        compose.onNodeWithTag(SettingsLineTag).assertIsDisplayed()
    }

    private fun wifiShortcuts(n: Int) {
        shortcutIndex = (1..n).map { IndexedShortcut("chrome", "s$it", "wifi $it", null, null) }
        shortcutSystem = FakeShortcuts()
    }

    @Test
    fun quickResultsWithAHorizontalLookShowsItsSecondLineRightOfTheFirst() {
        wifiShortcuts(3)
        setDrawer(drawer = searchScreen(quickResultsAt20, search = SearchConfig(quickLook = ItemLook(scroll = BoxScroll.Horizontal))), entries = apps + chrome)
        search("wifi")

        // Each line is as wide as the item, so the second shows once the list is dragged a little.
        compose.onNodeWithTag(QuickResultsTag).performTouchInput { swipe(Offset(width - 20f, 20f), Offset(width - 120f, 20f), durationMillis = 1000) }
        compose.waitForIdle()
        val lines = shortcutLines().fetchSemanticsNodes().map { it.positionInRoot }
        assertTrue(lines.size >= 2)
        assertTrue(lines[1].x > lines[0].x)
        assertEquals(lines[0].y, lines[1].y, 0.5f)
    }

    @Test
    fun quickResultsWithTheDefaultLookListsItsLinesDown() {
        wifiShortcuts(3)
        setDrawer(drawer = searchScreen(quickResultsAt20), entries = apps + chrome)
        search("wifi")

        val lines = shortcutLines().fetchSemanticsNodes().map { it.positionInRoot }
        assertTrue(lines[1].y > lines[0].y)
        assertEquals(lines[0].x, lines[1].x, 0.5f)
    }

    @Test
    fun quickResultsScrollsToALineThatDoesNotFit() {
        wifiShortcuts(20)
        setDrawer(drawer = searchScreen(quickResultsAt20), entries = apps + chrome)
        search("wifi")
        compose.onNodeWithText("wifi 20", substring = true).assertDoesNotExist()

        compose.onNodeWithTag(QuickResultsTag).performScrollToNode(hasText("wifi 20", substring = true))
        compose.onNodeWithText("wifi 20", substring = true).assertIsDisplayed()
    }

    private val titledCard = ItemLook(showTitle = true, style = AppBoxStyle.Card)

    /** The titles and cards on screen: exactly [title] and one card, or neither tag at all when [title] is null. */
    private fun assertFramed(title: String?) {
        if (title == null) {
            compose.onAllNodesWithTag(ItemTitleTag).assertCountEquals(0)
            compose.onAllNodesWithTag(ItemCardTag).assertCountEquals(0)
        } else {
            compose.onAllNodesWithTag(ItemTitleTag).assertCountEquals(1)
            compose.onNodeWithTag(ItemTitleTag).assert(hasText(title))
            compose.onAllNodesWithTag(ItemCardTag).assertCountEquals(1)
        }
    }

    private val barAndWidget get() = drawer(Section.Search, widget(7, 2), ALL_APPS_ITEM)

    @Test
    fun theSearchBarShowsItsTitleAndCardFromItsBarLook() {
        setDrawer(drawer = barAndWidget.copy(search = SearchConfig(barLook = titledCard)))
        assertFramed("Search")
    }

    @Test
    fun aPlacedWidgetShowsItsTitleAndCardFromItsLook() {
        // No provider in the test: the title is "Widget".
        setDrawer(settings = LauncherSettings().setWidgetLook(7, titledCard), drawer = barAndWidget)
        assertFramed("Widget")
        compose.onNodeWithTag("widget:7").assert(hasAnyDescendant(hasTestTag(ItemCardTag)))
    }

    @Test
    fun searchWithShowsItsTitleAndCardOnceTyped() {
        setDrawer(drawer = searchScreen(searchWithAt16, search = SearchConfig(withLook = titledCard)))
        compose.onAllNodesWithTag(ItemTitleTag).assertCountEquals(0)
        typeAndSettle("maps")
        assertFramed("Search with")
    }

    @Test
    fun quickResultsShowItsTitleAndCardOnceTyped() {
        setDrawer(drawer = searchScreen(searchWithAt16, quickResultsAt20, search = SearchConfig(quickLook = titledCard)))
        compose.onAllNodesWithTag(ItemTitleTag).assertCountEquals(0)
        typeAndSettle("2+2")
        assertFramed("Quick results")
    }

    @Test
    fun withTheDefaultLooksTheBarAndWidgetHaveNoTitleOrCard() {
        setDrawer(drawer = barAndWidget)
        assertFramed(null)
    }

    @Test
    fun withTheDefaultLooksSearchWithAndQuickResultsHaveNoTitleOrCard() {
        setDrawer(drawer = searchScreen(searchWithAt16, quickResultsAt20))
        typeAndSettle("2+2")
        compose.onAllNodesWithTag(SearchWithBarTag).assertCountEquals(1)
        compose.onAllNodesWithTag(CalculatorLineTag).assertCountEquals(1)
        assertFramed(null)
    }

    @Test
    fun aLookOnOneItemLeavesTheOthersWithoutAFrame() {
        setDrawer(drawer = searchScreen(searchWithAt16, quickResultsAt20, search = SearchConfig(quickLook = titledCard)))
        typeAndSettle("2+2")
        compose.onAllNodesWithTag(SearchWithBarTag).assertCountEquals(1)
        assertFramed("Quick results")
    }
}

/**
 * [parts] as a drawer of [grid] on [screen] shows them after packing from a list, on its unit grid: in [stacked]
 * order, an app or shortcut its [appUnits], Search full width and [SEARCH_MIN_UNITS] tall, a widget its rows and
 * columns of those apps (at most the full width), each in the first place it fits below the last Search or box, which
 * take full-width rows of their own, a box one app tall; then the built-in box grows down to the grid's bottom, the
 * items after it moving down with it.
 */
internal fun packedUnits(screen: ScreenDp, grid: DrawerGrid, vararg parts: Any): List<GridItem> {
    val (columns, rows) = autoGridSize(screen)
    val (appWidth, appHeight) = appUnits(grid)
    val sized = stacked(*parts).map { item ->
        when (item.section) {
            is Section.App, is Section.Shortcut -> item.copy(width = appWidth, height = appHeight)
            Section.Search -> item.copy(width = columns, height = SEARCH_MIN_UNITS)
            is Section.Widget -> item.copy(width = minOf(item.width * appWidth, columns), height = item.height * appHeight)
            Section.SearchWith, Section.QuickResults -> item
            is Section.AppBox -> item.copy(width = columns, height = appHeight)
        }
    }
    val placed = mutableListOf<GridItem>()
    val free = { column: Int, row: Int, item: GridItem ->
        placed.none { column < it.column + it.width && it.column < column + item.width && row < it.row + it.height && it.row < row + item.height }
    }
    var floor = 0
    for (item in sized) {
        placed += if (item.section == Section.Search || item.section is Section.AppBox) {
            item.copy(column = 0, row = maxOf(floor, placed.maxOfOrNull { it.row + it.height } ?: 0)).also { floor = it.row + it.height }
        } else {
            generateSequence(floor) { it + 1 }.firstNotNullOf { row ->
                (0..columns - item.width).firstOrNull { free(it, row, item) }?.let { item.copy(column = it, row = row) }
            }
        }
    }
    val extra = maxOf(0, rows - (placed.maxOfOrNull { it.row + it.height } ?: 0))
    val allApps = placed.indexOfFirst { it.section == ALL_APPS_ITEM }.takeIf { it >= 0 } ?: return placed
    return placed.mapIndexed { i, item ->
        when {
            i == allApps -> item.copy(height = item.height + extra)
            item.row > placed[allApps].row -> item.copy(row = item.row + extra)
            else -> item
        }
    }
}
