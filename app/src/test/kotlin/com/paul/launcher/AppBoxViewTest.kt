package com.paul.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.test.onRoot
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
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
@Config(sdk = [35], qualifiers = "w320dp-h860dp")
class AppBoxViewTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf("Calendar", "Camera", "Clock", "Maps", "Messages", "Settings")
        .map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
    private val launched = mutableListOf<AppEntry>()
    private val menus = mutableListOf<AppEntry>()
    private val shortcutMenus = mutableListOf<Section.Shortcut>()

    private fun free(
        style: AppBoxStyle = AppBoxStyle.Bare,
        cells: Map<String, Cell> = emptyMap(),
        group: String? = "g1",
        icon: IconSize = IconSize.Medium,
        labels: Boolean = true,
        scroll: BoxScroll = BoxScroll.Auto,
        title: Boolean = false,
        rows: Int = DEFAULT_BOX_ROWS,
        snap: ScrollSnap = ScrollSnap.Page,
    ) = AppBox("b1", "Games", AppBoxKind.FreeGrid(group, cells), AppBoxLook(style, icon, labels, scroll = scroll, showTitle = title, snap = snap), rows = rows)

    /** Draws [box] [width] dp wide (4 columns, of 80 dp at 320) and [height] dp tall, showing [shown] in [rows] rows. */
    private fun show(box: AppBox, shown: List<AppEntry> = apps, height: Int = 400, width: Int = 320, rows: Int = box.rows, items: List<GroupItem>? = null) {
        compose.setContent {
            LauncherTheme {
                Box(Modifier.width(width.dp).height(height.dp)) {
                    AppBoxView(
                        box, 4, onTheme = true, themed = false, loaded = true,
                        onLaunch = { launched += it },
                        menuActions = { app -> listOf(AppMenuAction("Add to…") { menus += app }) },
                        apps = items ?: shown.map(GroupItem::App),
                        shortcutMenuActions = { s -> listOf(AppMenuAction("Remove from Games") { shortcutMenus += s }) },
                        rows = rows,
                    )
                }
            }
        }
    }

    private fun left(label: String) = compose.onNodeWithText(label).getBoundsInRoot().left.value
    private fun top(label: String) = compose.onNodeWithText(label).getBoundsInRoot().top.value

    /** Where app [label]'s cell is placed, in dp, in view or not. */
    private fun placed(label: String) = with(compose.density) { compose.onNodeWithText(label).fetchSemanticsNode().positionInRoot.let { Offset(it.x.toDp().value, it.y.toDp().value) } }

    @Test
    fun cardWithoutTitleHasTheCardOnly() {
        show(free(AppBoxStyle.Card))

        compose.onNodeWithTag(AppBoxCardTag).assertIsDisplayed()
        compose.onAllNodesWithTag(AppBoxTitleTag).assertCountEquals(0)
    }

    @Test
    fun cardWithTitleShowsTheBoxName() {
        show(free(AppBoxStyle.Card, title = true))

        compose.onNodeWithTag(AppBoxCardTag).assertIsDisplayed()
        compose.onNodeWithTag(AppBoxTitleTag).assertIsDisplayed()
        compose.onNodeWithText("Games").assertIsDisplayed()
    }

    @Test
    fun theTitleLineShowsTheTitleOrTheNameWhenTheTitleIsBlank() {
        val named = AppBox("b1", "Work stuff", AppBoxKind.FreeGrid("g1", emptyMap()), AppBoxLook(AppBoxStyle.Card, showTitle = true))
        show(named.copy(title = "Tools"))

        compose.onNodeWithTag(AppBoxTitleTag).assertTextEquals("Tools")
        compose.onAllNodesWithText("Work stuff").assertCountEquals(0)
    }

    @Test
    fun aBlankTitleShowsTheNameOnTheTitleLine() {
        show(AppBox("b1", "Work stuff", AppBoxKind.FreeGrid("g1", emptyMap()), AppBoxLook(AppBoxStyle.Card, showTitle = true)))

        compose.onNodeWithTag(AppBoxTitleTag).assertTextEquals("Work stuff")
    }

    @Test
    fun bareWithTitleShowsTheBoxNameWithoutACard() {
        show(free(AppBoxStyle.Bare, title = true))

        compose.onAllNodesWithTag(AppBoxCardTag).assertCountEquals(0)
        compose.onNodeWithTag(AppBoxTitleTag).assertIsDisplayed()
        compose.onNodeWithText("Games").assertIsDisplayed()
    }

    @Test
    fun aTitledCardHasAHeaderStripAcrossItsTopWithTheTitleAtTheFirstIconsEdge() {
        show(free(AppBoxStyle.Card, title = true))

        val card = compose.onNodeWithTag(AppBoxCardTag).getBoundsInRoot()
        val strip = compose.onNodeWithTag(AppBoxHeaderTag).assertIsDisplayed().getBoundsInRoot()
        assertEquals(28f, strip.height.value, 0.5f)
        assertEquals(card.top.value, strip.top.value, 0.5f)
        assertEquals(card.left.value, strip.left.value, 0.5f)
        assertEquals(card.right.value, strip.right.value, 0.5f)
        // 320 dp in 4 columns of 80 with 48 dp icons: the first icon starts 16 dp in, and so does the title.
        val title = compose.onNodeWithTag(AppBoxTitleTag).getBoundsInRoot()
        assertEquals(card.left.value + (320f / 4 - IconSize.Medium.dp) / 2, title.left.value, 1f)
        assertEquals(left("Calendar") + (80f - IconSize.Medium.dp) / 2, title.left.value, 1f)
        // Centred up and down in the strip.
        assertEquals((strip.top.value + strip.bottom.value) / 2, (title.top.value + title.bottom.value) / 2, 1f)
    }

    private var scheme: ColorScheme? = null

    /** Draws a titled Card of [apps] 320 by 400 dp, on the Theme background ([onTheme]) or not, with the labels' [shadow] or not. */
    private fun showTitled(onTheme: Boolean, shadow: Boolean = false, opaque: Boolean = false, style: AppBoxStyle = AppBoxStyle.Card) {
        compose.setContent {
            LauncherTheme {
                scheme = MaterialTheme.colorScheme
                CompositionLocalProvider(LocalLabelShadow provides shadow, LocalContentColor provides if (shadow) Color.White else LocalContentColor.current) {
                    Box(Modifier.width(320.dp).height(400.dp)) {
                        AppBoxView(free(style, title = true).let { it.copy(look = it.look.copy(opaque = opaque)) }, 4, onTheme = onTheme, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() }, apps = apps.map(GroupItem::App))
                    }
                }
            }
        }
    }

    /** The colours at the strip's end, clear of the title, and at the card's bottom end, clear of its apps. */
    private fun stripAndCard(): Pair<Int, Int> {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(image)) }
        val strip = compose.onNodeWithTag(AppBoxHeaderTag).getBoundsInRoot()
        val card = compose.onNodeWithTag(AppBoxCardTag).getBoundsInRoot()
        return with(compose.density) {
            val x = (strip.right - 24.dp).roundToPx()
            image.getPixel(x, ((strip.top + strip.bottom) / 2).roundToPx()) to image.getPixel(x, (card.bottom - 24.dp).roundToPx())
        }
    }

    private fun channels(c: Int) = listOf(c shr 16 and 0xff, c shr 8 and 0xff, c and 0xff)

    @Test
    fun onTheThemeBackgroundTheStripIsSurfaceContainerHighestOnSurfaceContainerHigh() {
        showTitled(onTheme = true)

        val (strip, card) = stripAndCard()
        assertEquals(channels(scheme!!.surfaceContainerHighest.toArgb()), channels(strip))
        assertEquals(channels(scheme!!.surfaceContainerHigh.toArgb()), channels(card))
    }

    @Test
    fun offTheThemeBackgroundTheStripIsTheContentColourAt8PercentOverTheCard() {
        showTitled(onTheme = false)

        // The content colour is black here: 8% of it over the card darkens each channel by 8%.
        val (strip, card) = stripAndCard()
        channels(card).zip(channels(strip)).forEach { (c, s) -> assertEquals(c * 0.92f, s.toFloat(), 2f) }
    }

    @Test
    fun anOpaqueCardOnAWallpaperIsSurfaceContainerHighWithItsStripAndLabelsOnSurface() {
        showTitled(onTheme = false, shadow = true, opaque = true)

        val (strip, card) = stripAndCard()
        assertEquals(channels(scheme!!.surfaceContainerHighest.toArgb()), channels(strip))
        assertEquals(channels(scheme!!.surfaceContainerHigh.toArgb()), channels(card))
        assertEquals(null, titleStyle().shadow)
        assertEquals(scheme!!.onSurface, labelStyle("Calendar").color)
    }

    @Test
    fun aTranslucentCardOnAWallpaperKeepsTheContentColourAndShadow() {
        showTitled(onTheme = false, shadow = true)

        assertEquals(Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f), titleStyle().shadow)
        assertEquals(Color.White, labelStyle("Calendar").color)
    }

    @Test
    fun aBareBoxKeepsItsLabelColourAndShadowEvenWithOpaqueSet() {
        showTitled(onTheme = false, shadow = true, opaque = true, style = AppBoxStyle.Bare)

        assertEquals(Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f), titleStyle().shadow)
        assertEquals(Color.White, labelStyle("Calendar").color)
    }

    @Test
    fun aBareBoxWithOpaqueSetHasNoContentOverride() {
        val colors = cardColors(AppBoxLook(AppBoxStyle.Bare, opaque = true), false, lightColorScheme(), Color.White)
        assertEquals(null, colors.content)
        assertEquals(null, colors.labelShadow)
    }

    private fun labelStyle(text: String): TextStyle {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.first().layoutInput.style
    }

    @Test
    fun cardColoursAreTheContentColourAt12PercentUnlessOpaqueOrOnTheTheme() {
        val scheme = lightColorScheme()
        val translucent = cardColors(AppBoxLook(AppBoxStyle.Card), false, scheme, Color.White)
        assertEquals(Color.White.copy(alpha = 0.12f), translucent.container)
        assertEquals(null, translucent.content)
        val opaque = cardColors(AppBoxLook(AppBoxStyle.Card, opaque = true), false, scheme, Color.White)
        assertEquals(scheme.surfaceContainerHigh, opaque.container)
        assertEquals(scheme.surfaceContainerHighest, opaque.strip)
        assertEquals(scheme.onSurface, opaque.content)
        assertEquals(false, opaque.labelShadow)
        assertEquals(scheme.surfaceContainerHigh, cardColors(AppBoxLook(AppBoxStyle.Card), true, scheme, Color.White).container)
    }

    /** The text style the box title is laid out with. */
    private fun titleStyle(): TextStyle {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(AppBoxTitleTag).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.first().layoutInput.style
    }

    @Test
    fun onAWallpaperTheTitleHasTheLabelsShadow() {
        showTitled(onTheme = false, shadow = true)

        assertEquals(Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f), titleStyle().shadow)
    }

    @Test
    fun onTheThemeBackgroundTheTitleHasNoShadow() {
        showTitled(onTheme = true)

        assertEquals(null, titleStyle().shadow)
    }

    /**
     * Look C at the mockup's frame (docs/mockups/app-box/c-header*.png, 412 x 915): the search pill, a titled free grid
     * "Social" over two of eight drawer rows, a titled list "All apps" over five, and a titled "Dock" in its docked
     * height, on the Theme background in [mode], or on a stand-in wallpaper.
     */
    private fun shootLookC(name: String, mode: ThemeMode, wallpaper: Boolean = false) {
        val names = listOf(
            "Calendar", "Camera", "Chrome", "Clock", "Contacts", "Drive", "Files", "Gmail", "Maps", "Meet", "Music", "News", "Notes", "Photos",
            "Podcasts", "Settings", "Spotify", "Translate", "Wallet", "Weather", "YouTube", "Authenticator", "Calculator", "Docs", "Keep", "Phone",
            "Signal", "Tasks",
        )
        val all = names.map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
        val social = listOf("Messages", "Signal", "WhatsApp", "Instagram").map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
        val dock = listOf("Phone", "Messages", "Chrome", "Camera").map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
        val look = AppBoxLook(AppBoxStyle.Card, showTitle = true)
        // One row each for Social and the dock, and as many as fit All apps' five drawer rows.
        val grid = AppBox("social", "Social", AppBoxKind.FreeGrid("g1", emptyMap()), look, rows = 1)
        val list = AppBox("all", "All apps", AppBoxKind.List(DEFAULT_LIST_GROUPS, false), look.copy(scroll = BoxScroll.Vertical), rows = 4)
        val docked = AppBox("dock", "Dock", AppBoxKind.FreeGrid("g2", emptyMap()), look, DockEdge.Bottom, rows = 1)
        compose.setContent {
            LauncherTheme(themeMode = mode, wallpaperColors = false) {
                val background = if (wallpaper) {
                    Modifier.background(Brush.verticalGradient(listOf(Color(0xFFDCE6F5), Color(0xFF7FA3D9), Color(0xFF3A5A7A), Color(0xFF1B2A33))))
                } else {
                    Modifier.background(MaterialTheme.colorScheme.surface)
                }
                val content = if (wallpaper) Color.White else MaterialTheme.colorScheme.onSurface
                CompositionLocalProvider(LocalContentColor provides content, LocalLabelShadow provides wallpaper) {
                    Column(Modifier.fillMaxSize().then(background)) {
                        Spacer(Modifier.height(40.dp))
                        // The drawer grid: what the status bar, the dock and the gesture area leave, 8 dp in, in 8 rows.
                        val gridDp = 915 - 40 - 24 - docked.dockHeightDp
                        val cell = (gridDp - 16) / 8f
                        Column(Modifier.padding(8.dp).height((gridDp - 16).dp)) {
                            Box(Modifier.height(cell.dp), contentAlignment = Alignment.Center) {
                                SearchPill("", {}, {}, onTheme = !wallpaper, look = SearchLook(), interactive = false)
                            }
                            AppBoxView(grid, 4, onTheme = !wallpaper, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() },
                                apps = social.map(GroupItem::App), modifier = Modifier.height((2 * cell).dp))
                            AppBoxView(list, 4, onTheme = !wallpaper, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() },
                                list = listView(all), modifier = Modifier.height((5 * cell).dp))
                        }
                        AppBoxView(docked, 4, onTheme = !wallpaper, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() },
                            apps = dock.map(GroupItem::App), modifier = Modifier.padding(horizontal = 8.dp).height(docked.dockHeightDp.dp))
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppBoxLookC_$name.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
    fun lookCAtTheMockupsFrame() {
        shootLookC("light", ThemeMode.Light)
        compose.onAllNodesWithTag(AppBoxHeaderTag).assertCountEquals(3)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
    fun lookCAtTheMockupsFrameDark() = shootLookC("dark", ThemeMode.Dark)

    @Test
    @Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
    fun lookCAtTheMockupsFrameOnAWallpaper() = shootLookC("wallpaper", ThemeMode.Light, wallpaper = true)

    @Test
    fun anUntitledCardHasNoStrip() {
        show(free(AppBoxStyle.Card))
        compose.onAllNodesWithTag(AppBoxHeaderTag).assertCountEquals(0)
    }

    @Test
    fun aTitledBareBoxHasItsTitleButNoStrip() {
        show(free(AppBoxStyle.Bare, title = true))
        compose.onAllNodesWithTag(AppBoxHeaderTag).assertCountEquals(0)
        compose.onNodeWithTag(AppBoxTitleTag).assertIsDisplayed()
    }

    @Test
    fun aCardFillsItsPlaceHalfTheGapInFromItsTopAndBottom() {
        show(free(AppBoxStyle.Card, title = true), height = 300)

        val card = compose.onNodeWithTag(AppBoxCardTag).getBoundsInRoot()
        assertEquals(4f, card.top.value, 0.5f)
        assertEquals(292f, card.height.value, 0.5f)
    }

    private val eight = apps + listOf("Notes", "Photos").map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }

    @Test
    fun aTitledCardOfTwoRowsOfLargeIconsAtItsMinimumShowsEveryLabelWhole() {
        // Docked, its least height holds its rows.
        val box = free(AppBoxStyle.Card, icon = IconSize.Large, title = true, rows = 2).copy(dock = DockEdge.Bottom)
        show(box, eight, height = box.minUnits().second * GRID_UNIT_DP)

        val card = compose.onNodeWithTag(AppBoxCardTag).getBoundsInRoot()
        val title = compose.onNodeWithTag(AppBoxHeaderTag).getBoundsInRoot()
        for (app in eight) {
            val label = compose.onNode(hasText(app.label), useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
            assertTrue(
                "${app.label} at $label, card $card under $title",
                label.top >= title.bottom && label.bottom <= card.bottom && label.left >= card.left && label.right <= card.right,
            )
        }
        // Notes starts the second row.
        assertEquals(left("Calendar"), left("Notes") - 2 * 80f, 1f)
        assertTrue(top("Notes") > top("Calendar"))
    }

    @Test
    fun aBoxTwiceItsMinimumHeightSpreadsItsRows() {
        val box = free(AppBoxStyle.Card, icon = IconSize.Large, title = true, rows = 2).copy(dock = DockEdge.Bottom)
        show(box, eight, height = 2 * box.minUnits().second * GRID_UNIT_DP)

        // Space between the first row's cells and the second's.
        val gap = compose.onNodeWithText("Messages").getBoundsInRoot().top - compose.onNodeWithText("Calendar").getBoundsInRoot().bottom
        assertTrue("$gap", gap > 0.dp)
        // Evenly: the two rows split what the title leaves of the card.
        val card = compose.onNodeWithTag(AppBoxCardTag).getBoundsInRoot()
        val title = compose.onNodeWithTag(AppBoxHeaderTag).getBoundsInRoot()
        assertEquals((card.bottom - title.bottom).value / 2, top("Messages") - top("Calendar"), 1f)
    }

    @Test
    fun aBoxTooShortForItsRowsKeepsItsAppsOffItsTitle() {
        // Three rows in 60 dp: each app is taller than its row.
        show(free(AppBoxStyle.Card, title = true), height = 60 + BOX_TITLE_DP + BOX_GAP_DP)

        compose.onNodeWithTag(AppBoxTitleTag).performClick()
        assertEquals(emptyList<AppEntry>(), launched)
    }

    @Test
    fun aBareBoxsAppsAreaFillsItsPlaceUnderItsTitleWithoutTheGap() {
        show(free(AppBoxStyle.Bare, title = true), height = 300)

        val grid = compose.onNodeWithTag(FreeGridTag).getBoundsInRoot()
        assertEquals(BOX_TITLE_DP.toFloat(), grid.top.value, 0.5f)
        assertEquals(300f - BOX_TITLE_DP, grid.height.value, 0.5f)
    }

    @Test
    fun bareWithoutTitleHasNeitherCardNorTitle() {
        show(free(AppBoxStyle.Bare))

        compose.onAllNodesWithTag(AppBoxCardTag).assertCountEquals(0)
        compose.onAllNodesWithTag(AppBoxTitleTag).assertCountEquals(0)
    }

    @Test
    fun iconSizeAndLabelsFollowTheBoxLook() {
        show(free(icon = IconSize.Large, labels = true), apps.take(1))
        val large = compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true)[0].getBoundsInRoot()
        assertEquals(56f, (large.right - large.left).value, 0.5f)
        compose.onNodeWithText("Calendar").assertIsDisplayed()
    }

    @Test
    fun smallIconsWithoutLabels() {
        show(free(icon = IconSize.Small, labels = false), apps.take(1))
        val small = compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true)[0].getBoundsInRoot()
        assertEquals(40f, (small.right - small.left).value, 0.5f)
        compose.onNodeWithText("Calendar").assertDoesNotExist()
    }

    @Test
    fun appsSitAtTheirSavedCellsWithAGapBetween() {
        val box = free(cells = mapOf(apps[0].key to Cell(0, 0), apps[1].key to Cell(3, 0), apps[2].key to Cell(1, 2)))
        show(box, apps.take(3))

        // Column 3 of 4: 240 dp in, a 2-column gap between Calendar and Camera.
        assertTrue(left("Camera") > left("Calendar") + 160f)
        assertTrue(left("Clock") in left("Calendar") + 40f..left("Camera") - 40f)
        // Row 2 of the 3 rows splitting the 400 dp is two of them below row 0.
        assertEquals(2 * 400f / 3, top("Clock") - top("Calendar"), 1f)
    }

    @Test
    fun aFreeGridDrawsAGroupsShortcutAtItsCellAndItsMenuIsTheShortcuts() {
        val news = Section.Shortcut("calendar", "daily", "Daily news")
        val box = free(cells = mapOf(apps[0].key to Cell(0, 0), shortcutMemberKey(news.key) to Cell(3, 0)))
        show(box, items = listOf(GroupItem.App(apps[0]), GroupItem.Shortcut(news)))

        assertTrue(left("Daily news") > left("Calendar") + 160f)
        compose.onNodeWithText("Daily news").performTouchInput { longClick() }
        compose.onNodeWithText("Remove from Games").performClick()
        assertEquals(listOf(news), shortcutMenus)
    }

    @Test
    fun anAppSavedPastTheWidthMovesToTheFirstFreeCell() {
        val box = free(cells = mapOf(apps[0].key to Cell(0, 0), apps[1].key to Cell(7, 0)))
        show(box, apps.take(2))

        // Camera's column 7 is outside the 4 columns: it takes the first free cell, row 0 column 1.
        assertEquals(top("Calendar"), top("Camera"), 1f)
        assertTrue(left("Camera") > left("Calendar"))
    }

    @Test
    fun moreRowsThanAPagePageDownToTheLastApp() {
        val many = (1..20).map { AppEntry("App%02d".format(it), "p$it", "p$it.Main") }
        // Two rows of 4 a page; 20 apps need 5 rows. Wider than tall, it pages down only as told to.
        show(free(scroll = BoxScroll.Vertical, rows = 2), many, height = 2 * rowHeightDp(IconSize.Medium, true))
        compose.onNodeWithText("App20").assertIsNotDisplayed()

        compose.onNodeWithTag(FreeGridTag).performScrollToNode(hasText("App20"))

        compose.onNodeWithText("App20").assertIsDisplayed()
    }

    @Test
    fun aBoxWiderThanTallPagesSidewaysOneWholePageAtATime() = checkFreeGridPagesSideways(ScrollSnap.Page)

    @Test
    fun aFreeGridSetToScrollFreelyStillPagesSideways() = checkFreeGridPagesSideways(ScrollSnap.Free)

    private fun checkFreeGridPagesSideways(snap: ScrollSnap) {
        // One row a page, 4 columns of 80 dp: Calendar to Maps, then Messages and Settings.
        show(free(rows = 1, snap = snap), height = rowHeightDp(IconSize.Medium, true), width = 320)
        val first = placed("Calendar")
        for (label in listOf("Camera", "Clock", "Maps")) assertEquals(first.y, placed(label).y, 1f)
        assertEquals(3 * 80f, placed("Maps").x - first.x, 1f)
        compose.onNodeWithText("Messages").assertIsNotDisplayed()

        compose.onNodeWithTag(FreeGridTag).performTouchInput { swipeLeft() }

        // A whole page on: Messages where Calendar was.
        assertEquals(first.x, placed("Messages").x, 1f)
        assertEquals(first.y, placed("Messages").y, 1f)
        compose.onNodeWithText("Settings").assertIsDisplayed()
        compose.onNodeWithText("Calendar").assertIsNotDisplayed()
    }

    @Test
    fun theSameBoxPagingDownIgnoresASidewaysSwipeAndPagesUpAWholePage() {
        show(free(scroll = BoxScroll.Vertical, rows = 1), height = rowHeightDp(IconSize.Medium, true), width = 320)
        val first = placed("Calendar")
        compose.onNodeWithText("Messages").assertIsNotDisplayed()

        compose.onNodeWithTag(FreeGridTag).performTouchInput { swipeLeft() }
        compose.onNodeWithText("Messages").assertIsNotDisplayed()
        compose.onNodeWithTag(FreeGridTag).performTouchInput { swipeUp() }

        compose.onNodeWithText("Messages").assertIsDisplayed()
        assertEquals(first.x, placed("Messages").x, 1f)
        assertEquals(first.y, placed("Messages").y, 1f)
    }

    @Test
    fun aFreeGridPagesByTheRowsItIsGivenNotItsSavedRows() {
        val many = (1..12).map { AppEntry("App%02d".format(it), "p$it", "p$it.Main") }
        // Saved 1 row, shown 2 of 200 dp: App01 to App08 on the first page, App09 to App12 on the next.
        show(free(scroll = BoxScroll.Vertical, rows = 1), many, height = 400, rows = 2)
        assertEquals(200f, placed("App05").y - placed("App01").y, 1f)
        compose.onNodeWithText("App08").assertIsDisplayed()
        compose.onNodeWithText("App09").assertIsNotDisplayed()

        compose.onNodeWithTag(FreeGridTag).performTouchInput { swipeUp() }

        compose.onNodeWithText("App09").assertIsDisplayed()
        compose.onNodeWithText("App12").assertIsDisplayed()
        compose.onNodeWithText("App01").assertIsNotDisplayed()
    }

    @Test
    fun aTallAutoBoxPagesDown() {
        val many = (1..20).map { AppEntry("App%02d".format(it), "p$it", "p$it.Main") }
        // 300 dp holds 3 rows and a part; 20 apps in 4 columns need 5.
        show(free(), many, height = 300, width = 200)
        assertEquals(placed("App01").x, placed("App05").x, 1f)
        compose.onNodeWithText("App20").assertIsNotDisplayed()

        compose.onNodeWithTag(FreeGridTag).performTouchInput { swipeUp() }

        compose.onNodeWithText("App20").assertIsDisplayed()
    }

    @Test
    fun tapLaunches() {
        show(free(), apps.take(2))
        compose.onNodeWithText("Camera").performClick()

        assertEquals(listOf(apps[1]), launched)
    }

    @Test
    fun longPressShowsAddToAndGroups() {
        compose.setContent {
            LauncherTheme {
                Box(Modifier.width(320.dp).height(400.dp)) {
                    AppBoxView(
                        free(), 4, onTheme = true, themed = false, loaded = true,
                        onLaunch = {},
                        menuActions = { listOf(AppMenuAction("Add to…") {}, AppMenuAction("Groups…") {}) },
                        apps = apps.take(2).map(GroupItem::App),
                    )
                }
            }
        }
        compose.onNodeWithText("Camera").performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onNodeWithText("Groups…").assertIsDisplayed()
    }

    @Test
    fun noGroupBareShowsTheQuietLine() {
        show(free(group = null), emptyList())

        compose.onNodeWithText("No apps").assertIsDisplayed()
    }

    @Test
    fun noGroupCardIsTheEmptyCard() {
        show(free(AppBoxStyle.Card, group = null), emptyList())

        compose.onNodeWithTag(AppBoxCardTag).assertIsDisplayed()
        compose.onNodeWithTag(FreeGridEmptyTag).assertIsDisplayed()
        compose.onNodeWithText("No apps").assertDoesNotExist()
    }

    // ---- List boxes ----

    private val tenApps = (1..10).map { AppEntry("App$it", "app$it", "app$it.Main") }
    private var turnedOn = 0

    private fun listView(
        matches: List<AppEntry>,
        sections: List<DynamicSection> = emptyList(),
        workPaused: Boolean = false,
        query: String = "",
    ) = ListBoxView(
        groups = emptyList(), tabbed = false, selectedTab = 0, matches = matches, badged = emptySet(), noneHidden = false,
        workPaused = workPaused, privateGroup = null, privateMatches = emptyList(), privateVisible = false,
        sections = sections, lockedKeys = emptySet(), query = query,
    )

    /**
     * Draws a list box [width] by [height] dp, [boxColumns] columns of [rows] saved rows, showing [view] in [shownRows] rows;
     * [privateSection] ends its list; [labels] whether its cells show labels; it scrolls as [snap], its apps dragged by [onDragStart].
     */
    private fun showList(
        view: ListBoxView,
        scroll: BoxScroll = BoxScroll.Auto,
        width: Int = 360,
        height: Int = 80,
        privateSection: PrivateSection? = null,
        rows: Int = DEFAULT_BOX_ROWS,
        shownRows: Int = rows,
        labels: Boolean = true,
        boxColumns: Int = 4,
        snap: ScrollSnap = ScrollSnap.Page,
        onDragStart: (AppEntry) -> ((PointerId, Offset) -> Unit)? = { null },
    ) {
        val look = AppBoxLook(AppBoxStyle.Bare, IconSize.Medium, labels, scroll = scroll, snap = snap)
        val box = AppBox("l1", "All", AppBoxKind.List(DEFAULT_LIST_GROUPS, false), look, rows = rows)
        compose.setContent {
            LauncherTheme {
                Box(Modifier.width(width.dp).height(height.dp)) {
                    AppBoxView(
                        box, boxColumns, onTheme = true, themed = false, loaded = true,
                        onLaunch = { launched += it },
                        menuActions = { emptyList() },
                        list = view,
                        onTurnOnWork = { turnedOn++ },
                        onPauseWork = { paused++ },
                        privateSection = privateSection,
                        rows = shownRows,
                        onDragStart = onDragStart,
                    )
                }
            }
        }
    }

    private var paused = 0

    /** The ranges of [label]'s cell label drawn bold; fails on any other span or if the label's text isn't [label]. */
    private fun boldIn(label: String): List<IntRange> {
        val text = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals(label, text.text)
        return text.spanStyles.map {
            assertEquals(SpanStyle(fontWeight = FontWeight.Bold), it.item)
            it.start until it.end
        }
    }

    @Test
    fun whileSearchingAListBoldsTheMatchedLettersOfItsAppsLabels() {
        showList(listView(filterApps(apps, "cam") + apps.first { it.label == "Clock" }, query = "cam"), BoxScroll.Vertical, height = 300)
        assertEquals(listOf(0..2), boldIn("Camera"))
        assertEquals(emptyList<IntRange>(), boldIn("Clock"))
    }

    @Test
    fun whileSearchingAListBoldsTheMatchedLettersOfItsPrivateApps() {
        val scanner = AppEntry("Doc Camscan", "camscan", "camscan.Main", profile = 12, privateSpace = true)
        val section = PrivateSection("Private space", locked = false, apps = listOf(scanner), onLocked = {})
        showList(listView(filterApps(apps, "cam"), query = "cam"), BoxScroll.Vertical, height = 300, privateSection = section)
        assertEquals(listOf(0..2), boldIn("Camera"))
        assertEquals(listOf(4..6), boldIn("Doc Camscan"))
    }

    @Test
    fun aBlankQueryLeavesTheLabelsPlain() {
        showList(listView(apps), BoxScroll.Vertical, height = 300)
        assertEquals(emptyList<IntRange>(), boldIn("Camera"))
    }

    @Test
    fun withoutLabelsASearchedCellIsStillNamedByItsPlainLabel() {
        showList(listView(filterApps(apps, "cam"), query = "cam"), BoxScroll.Vertical, height = 300, labels = false)
        compose.onNodeWithContentDescription("Camera").assertIsDisplayed()
        compose.onNodeWithText("Camera").assertDoesNotExist()
    }

    private fun workOnlyView(workPaused: Boolean) = ListBoxView(
        groups = emptyList(), tabbed = false, selectedTab = 0, matches = if (workPaused) emptyList() else tenApps, badged = emptySet(), noneHidden = false,
        workPaused = workPaused, privateGroup = null, privateMatches = emptyList(), privateVisible = false,
        sections = emptyList(), lockedKeys = emptySet(), workListed = true, workOnly = true,
    )

    private fun showWorkOnly(workPaused: Boolean) {
        val box = AppBox("l1", "Work", AppBoxKind.List(listOf(WORK_ID), false), AppBoxLook(AppBoxStyle.Bare, IconSize.Medium, true, scroll = BoxScroll.Vertical))
        compose.setContent {
            LauncherTheme {
                Box(Modifier.width(360.dp).height(240.dp)) {
                    AppBoxView(
                        box, 4, onTheme = true, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() },
                        list = workOnlyView(workPaused), onTurnOnWork = { turnedOn++ }, onPauseWork = { paused++ },
                    )
                }
            }
        }
    }

    @Test
    fun aRunningWorkOnlyBoxHasPauseInItsBottomBarAndNoLineInItsGrid() {
        showWorkOnly(workPaused = false)
        compose.onNodeWithTag(WorkOnTag).assertDoesNotExist()
        compose.onNodeWithTag(WorkPausedTag).assertDoesNotExist()
        val bar = compose.onNodeWithTag(WorkBarTag).assertIsDisplayed().getBoundsInRoot()
        assertTrue(bar.bottom.value - bar.top.value >= 48f)
        assertEquals(240f, bar.bottom.value, 1f)
        compose.onNode(hasText("Pause") and hasAnyAncestor(hasTestTag(WorkBarTag))).performClick()
        assertEquals(1, paused)
        compose.onNodeWithText("Turn on").assertDoesNotExist()
    }

    @Test
    fun aPausedWorkOnlyBoxHasTurnOnInItsBarAndSaysPausedInItsArea() {
        showWorkOnly(workPaused = true)
        compose.onNodeWithTag(WorkPausedTag).assertDoesNotExist()
        compose.onNodeWithText("No apps match").assertDoesNotExist()
        compose.onNodeWithText("Work apps are paused").assertIsDisplayed()
        compose.onNode(hasText("Turn on") and hasAnyAncestor(hasTestTag(WorkBarTag))).performClick()
        assertEquals(1, turnedOn)
        compose.onNodeWithText("Pause").assertDoesNotExist()
    }

    @Test
    fun aRunningListWithWorkEndsWithTheWorkOnLineAndNoBar() {
        val view = listView(tenApps).let {
            ListBoxView(it.groups, false, 0, it.matches, emptySet(), false, false, null, emptyList(), false, emptyList(), emptySet(), workListed = true)
        }
        showList(view, scroll = BoxScroll.Vertical, height = 600)
        compose.onNodeWithTag(WorkBarTag).assertDoesNotExist()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(WorkOnTag))
        compose.onNodeWithText("Work apps").assertIsDisplayed()
        compose.onNodeWithText("Pause").performClick()
        assertEquals(1, paused)
    }

    private val bank = AppEntry("Bank", "bank", "bank.Main", profile = 12, privateSpace = true)

    private fun privateOnlyView(group: AppGroup? = null) =
        ListBoxView(
            groups = emptyList(), tabbed = false, selectedTab = 0, matches = emptyList(), badged = emptySet(), noneHidden = false,
            workPaused = false, privateGroup = group, privateMatches = emptyList(), privateVisible = true,
            sections = emptyList(), lockedKeys = emptySet(), privateOnly = true,
        )

    private var locks = mutableListOf<Boolean>()
    private var settingsTaps = 0

    private fun showPrivate(
        locked: Boolean,
        apps: List<AppEntry> = emptyList(),
        scroll: BoxScroll = BoxScroll.Vertical,
        title: Boolean = false,
        withSettings: Boolean = true,
        mixed: Boolean = false,
        height: Int = 200,
        store: PrivateStore? = null,
    ) {
        val section = PrivateSection("Private space", locked, apps, { locks += it }, if (withSettings) ({ settingsTaps++ }) else null, store)
        val box = AppBox("l1", "Mine", AppBoxKind.List(DEFAULT_LIST_GROUPS, false), AppBoxLook(AppBoxStyle.Bare, IconSize.Medium, true, scroll = scroll, showTitle = title))
        val view = privateOnlyView().let { if (mixed) ListBoxView(emptyList(), false, 0, emptyList(), emptySet(), false, false, null, emptyList(), true, emptyList(), emptySet()) else it }
        compose.setContent {
            LauncherTheme {
                Box(Modifier.width(360.dp).height(height.dp).testTag("outer")) {
                    AppBoxView(box, 4, onTheme = true, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() }, list = view, privateSection = section)
                }
            }
        }
    }

    private fun checkLockedBar(scroll: BoxScroll, title: Boolean = false) {
        showPrivate(locked = true, scroll = scroll, title = title)
        compose.onNodeWithText("Private space").assertDoesNotExist()
        compose.onAllNodesWithText("Unlock").assertCountEquals(1)
        val outer = compose.onNodeWithTag("outer").getBoundsInRoot()
        val bar = compose.onNodeWithTag(PrivateSpaceBarTag).getBoundsInRoot()
        assertEquals(outer.bottom.value, bar.bottom.value, 1f)
        assertTrue(bar.bottom.value - bar.top.value >= 48f)
        assertEquals(outer.left.value, bar.left.value, 1f)
        assertEquals(outer.right.value, bar.right.value, 1f)
        val unlock = compose.onNodeWithText("Unlock").getBoundsInRoot()
        assertEquals((outer.left.value + outer.right.value) / 2, (unlock.left.value + unlock.right.value) / 2, 1f)
        compose.onNodeWithText("Unlock").performClick()
        assertEquals(listOf(false), locks)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aLockedPrivateOnlyBoxHasOneUnlockDockedAtTheBottomCentreAndNoName() = checkLockedBar(BoxScroll.Vertical)

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aLockedSidewaysPrivateOnlyBoxHasTheSameBar() = checkLockedBar(BoxScroll.Horizontal)

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aLockedPrivateOnlyBoxWithShowTitleShowsTheBoxNameButNotPrivateSpace() {
        checkLockedBar(BoxScroll.Vertical, title = true)
        compose.onNodeWithText("Mine").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun anUnlockedPrivateOnlyBoxDocksLockAndSettingsAndTheBarStaysWhileTheAppsPage() {
        val many = (1..30).map { AppEntry("P$it", "p$it", "p$it.Main", profile = 12, privateSpace = true) }
        showPrivate(locked = false, apps = many)
        compose.onNodeWithText("Private space").assertDoesNotExist()
        compose.onNodeWithTag(PrivateSpaceTag).assertDoesNotExist()
        val before = compose.onNodeWithTag(PrivateSpaceBarTag).getBoundsInRoot()
        val outer = compose.onNodeWithTag("outer").getBoundsInRoot()
        assertEquals(outer.bottom.value, before.bottom.value, 1f)
        val apps = compose.onNodeWithText("P1").getBoundsInRoot()
        assertTrue(apps.bottom.value <= before.top.value + 0.5f)
        compose.onNodeWithText("Lock").assertIsDisplayed()
        compose.onNodeWithText("Private space settings").assertIsDisplayed()

        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("P30"))
        compose.onNodeWithText("P30").assertIsDisplayed()
        assertEquals(before, compose.onNodeWithTag(PrivateSpaceBarTag).getBoundsInRoot())

        compose.onNodeWithText("Lock").performClick()
        assertEquals(listOf(true), locks)
        compose.onNodeWithText("Private space settings").performClick()
        assertEquals(1, settingsTaps)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun anUnlockedSidewaysPrivateOnlyBoxKeepsTheBarAtTheBottom() {
        val many = (1..30).map { AppEntry("P$it", "p$it", "p$it.Main", profile = 12, privateSpace = true) }
        showPrivate(locked = false, apps = many, scroll = BoxScroll.Horizontal, height = 240)
        val before = compose.onNodeWithTag(PrivateSpaceBarTag).getBoundsInRoot()
        val outer = compose.onNodeWithTag("outer").getBoundsInRoot()
        assertEquals(outer.bottom.value, before.bottom.value, 1f)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("P30"))
        assertEquals(before, compose.onNodeWithTag(PrivateSpaceBarTag).getBoundsInRoot())
    }

    private val playStore = PrivateStore("Play Store", null) {}

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aPrivateBoxShowsThePlayStoreTileFirstAmongItsApps() {
        showPrivate(locked = false, apps = listOf(bank), store = playStore)
        compose.onNodeWithTag(PrivateStoreTag).assertIsDisplayed()
        compose.onNodeWithText("Play Store").assertIsDisplayed()
        val tile = compose.onNodeWithTag(PrivateStoreTag).getBoundsInRoot()
        val app = compose.onNodeWithText("Bank").getBoundsInRoot()
        assertTrue(tile.left.value < app.left.value && tile.top.value <= app.top.value + 0.5f)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aSidewaysPrivateBoxShowsThePlayStoreTileFirstAmongItsApps() {
        showPrivate(locked = false, apps = listOf(bank), store = playStore, scroll = BoxScroll.Horizontal, height = 240)
        compose.onNodeWithTag(PrivateStoreTag).assertIsDisplayed()
        val tile = compose.onNodeWithTag(PrivateStoreTag).getBoundsInRoot()
        val app = compose.onNodeWithText("Bank").getBoundsInRoot()
        assertTrue(tile.left.value < app.left.value || tile.top.value < app.top.value)
        assertEquals(tile.right.value - tile.left.value, app.right.value - app.left.value, 8f)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aLockedPrivateBoxShowsNoPlayStoreTile() {
        showPrivate(locked = true, store = playStore)
        compose.onNodeWithTag(PrivateStoreTag).assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun withoutASettingsActionTheBarHasOnlyLock() {
        showPrivate(locked = false, apps = listOf(bank), withSettings = false)
        compose.onNodeWithText("Lock").assertIsDisplayed()
        compose.onNodeWithText("Private space settings").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aMixedBoxKeepsThePrivateSpaceLineAndHasNoBar() {
        showPrivate(locked = true, mixed = true)
        compose.onNodeWithTag(PrivateSpaceBarTag).assertDoesNotExist()
        compose.onNodeWithTag(PrivateSpaceTag).assertIsDisplayed()
        compose.onNodeWithText("Private space").assertIsDisplayed()
    }

    private val listNodes get() = compose.onNodeWithTag(AllAppsTag)

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aListBoxWiderThanTallPagesSidewaysOneWholePageAtATime() {
        showList(listView(tenApps), height = rowHeightDp(IconSize.Medium, true), rows = 1)

        // 360 dp wide, 4 columns of 90 dp: App1 to App4 make the first page.
        val first = placed("App1")
        for (i in 2..4) assertEquals(first.y, placed("App$i").y, 1f)
        assertEquals(3 * 90f, placed("App4").x - first.x, 1f)
        compose.onNodeWithText("App5").assertDoesNotExist()

        listNodes.performTouchInput { swipeLeft() }
        assertEquals(first.x, placed("App5").x, 1f)
        assertEquals(first.y, placed("App5").y, 1f)
        compose.onNodeWithText("App1").assertDoesNotExist()
        compose.onNodeWithText("App9").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun theSameListBoxPagingDownIgnoresASidewaysSwipeAndPagesUp() {
        showList(listView(tenApps), BoxScroll.Vertical, height = rowHeightDp(IconSize.Medium, true), rows = 1)
        val first = placed("App1")
        compose.onNodeWithText("App5").assertDoesNotExist()

        listNodes.performTouchInput { swipeLeft() }
        compose.onNodeWithText("App5").assertDoesNotExist()
        listNodes.performTouchInput { swipeUp() }

        // A whole page down: App5 where App1 was.
        assertEquals(first.x, placed("App5").x, 1f)
        assertEquals(first.y, placed("App5").y, 1f)
    }

    @Test
    fun aListBoxTallerThanWidePagesDownOneWholePageUnderAuto() {
        val many = (1..40).map { AppEntry("App$it", "app$it", "app$it.Main") }
        // 3 rows of 4 a page.
        showList(listView(many), width = 300, height = 600)
        val first = placed("App1")
        assertEquals(first.x, placed("App5").x, 1f)
        compose.onNodeWithText("App13").assertDoesNotExist()

        listNodes.performTouchInput { swipeLeft() }
        compose.onNodeWithText("App13").assertDoesNotExist()
        listNodes.performTouchInput { swipeUp() }

        assertEquals(first.x, placed("App13").x, 1f)
        assertEquals(first.y, placed("App13").y, 1f)
        compose.onNodeWithText("App1").assertDoesNotExist()
        compose.onNodeWithText("App25").assertDoesNotExist()
    }

    @Test
    fun withHorizontalScrollATallListPagesSidewaysOneWholePage() {
        val many = (1..40).map { AppEntry("App$it", "app$it", "app$it.Main") }
        showList(listView(many), BoxScroll.Horizontal, width = 300, height = 600)
        val first = placed("App1")

        listNodes.performTouchInput { swipeUp() }
        compose.onNodeWithText("App13").assertDoesNotExist()
        listNodes.performTouchInput { swipeLeft() }

        assertEquals(first.x, placed("App13").x, 1f)
        assertEquals(first.y, placed("App13").y, 1f)
        compose.onNodeWithText("App1").assertDoesNotExist()
        compose.onNodeWithText("App25").assertDoesNotExist()
    }

    @Test
    fun aListOnOnePageDoesNotScroll() {
        // 10 apps fill 3 of the 3 rows of 4.
        showList(listView(tenApps), BoxScroll.Vertical, height = 300)
        val first = placed("App1")
        compose.onAllNodes(hasScrollToNodeAction()).assertCountEquals(0)

        listNodes.performTouchInput { swipeUp() }
        listNodes.performTouchInput { swipeLeft() }

        assertEquals(first, placed("App1"))
        compose.onNodeWithText("App10").assertIsDisplayed()
    }

    private val thirtyApps = (1..30).map { AppEntry("App$it", "app$it", "app$it.Main") }

    /** 30 apps in 3 columns, 10 lines of 100 dp shown 3 at a time down, scrolling as [snap]; where App1 starts. */
    private fun showThirtyDown(snap: ScrollSnap): Offset {
        showList(listView(thirtyApps), BoxScroll.Vertical, width = 360, height = 300, rows = 3, boxColumns = 3, snap = snap)
        return placed("App1")
    }

    /** A slow drag of [lines] 100 dp lines up (sideways: [lines] 90 dp columns left), then the list left to settle. */
    private fun slowSwipe(lines: Float, horizontal: Boolean = false) {
        listNodes.performTouchInput {
            if (horizontal) {
                swipeLeft(startX = centerX + 120.dp.toPx(), endX = centerX + 120.dp.toPx() - lines * 90.dp.toPx(), durationMillis = 3000)
            } else {
                swipeUp(startY = bottom - 10f, endY = bottom - 10f - lines * 100.dp.toPx(), durationMillis = 3000)
            }
        }
        compose.waitForIdle()
    }

    /** How far, in dp along the list, app [label]'s placed cells sit from [first] (App1's start), or null with none placed. */
    private fun shift(label: String, first: Offset, horizontal: Boolean = false): Float? = with(compose.density) {
        compose.onAllNodesWithText(label).fetchSemanticsNodes().firstOrNull { it.layoutInfo.isPlaced }?.positionInRoot?.let {
            if (horizontal) it.x.toDp().value - first.x else it.y.toDp().value - first.y
        }
    }

    /** The lines, by the number of the app starting each, placed at App1's start [first]. */
    private fun linesAtStart(first: Offset, starts: IntProgression, horizontal: Boolean = false) =
        starts.filter { shift("App$it", first, horizontal)?.let { d -> kotlin.math.abs(d) < 1f } == true }

    @Test
    fun aRowsListComesToRestWithAWholeLineAtItsTop() {
        val first = showThirtyDown(ScrollSnap.Item)

        slowSwipe(1.7f)

        // The second or third line (App4 or App7) starts the area, whole.
        val at = linesAtStart(first, 1..28 step 3)
        assertTrue("lines at the top: $at", at == listOf(4) || at == listOf(7))
        compose.onNodeWithText("App1").assertIsNotDisplayed()
    }

    @Test
    fun aFreeListStopsWhereTheSwipeLeavesIt() {
        val first = showThirtyDown(ScrollSnap.Free)

        slowSwipe(1.7f)

        // Scrolled, but no line starts the area: App7's line is cut at the top.
        assertEquals(emptyList<Int>(), linesAtStart(first, 1..28 step 3))
        val seventh = shift("App7", first)!!
        assertTrue("App7 at $seventh", seventh < 200f - 1f && seventh > 0f)
    }

    @Test
    fun anAppOfARowsListIsDraggedOutAndTheListStaysPut() = checkDraggedOut(ScrollSnap.Item)

    @Test
    fun anAppOfAFreeListIsDraggedOutAndTheListStaysPut() = checkDraggedOut(ScrollSnap.Free)

    private fun checkDraggedOut(snap: ScrollSnap) {
        val dragged = mutableListOf<AppEntry>()
        showList(
            listView(thirtyApps), BoxScroll.Vertical, width = 360, height = 300, rows = 3, boxColumns = 3, snap = snap,
            onDragStart = { app -> { _, _ -> dragged += app } },
        )
        val first = placed("App4")
        val from = compose.onNodeWithText("App4").getBoundsInRoot().let { with(compose.density) { Offset(((it.left + it.right) / 2).toPx(), ((it.top + it.bottom) / 2).toPx()) } }

        listNodes.performTouchInput {
            down(from)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(0f, -150.dp.toPx()))
            up()
        }
        compose.waitForIdle()

        assertEquals(listOf("App4"), dragged.map { it.label })
        assertEquals(0f, shift("App4", first)!!, 1f)
    }

    @Test
    fun aRowsListScrolledToItsEndShowsItsLastLineAtTheBottom() {
        val first = showThirtyDown(ScrollSnap.Item)

        repeat(4) { listNodes.performTouchInput { swipeUp() } }

        // 10 lines: the 10th (App28 to App30) is the third shown, with no empty page after it.
        assertEquals(listOf(22), linesAtStart(first, 1..28 step 3))
        assertEquals(200f, shift("App28", first)!!, 1f)
    }

    @Test
    fun aPagesListStillTurnsAWholePage() {
        val first = showThirtyDown(ScrollSnap.Page)

        slowSwipe(1.7f)

        // 3 lines of 3 a page: App10 starts the second.
        assertEquals(listOf(10), linesAtStart(first, 1..28 step 3))
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aSidewaysRowsListComesToRestWithAWholeColumnAtItsStart() {
        // One line of 4 columns of 90 dp across 360 dp.
        showList(listView(tenApps), BoxScroll.Horizontal, height = rowHeightDp(IconSize.Medium, true), rows = 1, snap = ScrollSnap.Item)
        val first = placed("App1")

        slowSwipe(1.7f, horizontal = true)

        // App2 or App3 starts the area, whole.
        val at = linesAtStart(first, 1..10, horizontal = true)
        assertTrue("columns at the start: $at", at == listOf(2) || at == listOf(3))
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aSidewaysFreeListStopsBetweenColumns() {
        showList(listView(tenApps), BoxScroll.Horizontal, height = rowHeightDp(IconSize.Medium, true), rows = 1, snap = ScrollSnap.Free)
        val first = placed("App1")

        slowSwipe(1.7f, horizontal = true)

        assertEquals(emptyList<Int>(), linesAtStart(first, 1..10, horizontal = true))
        assertTrue(shift("App3", first, horizontal = true)!! < 180f - 1f)
    }

    /** The middle, up and down, of the node [node] in dp. */
    private fun middle(node: androidx.compose.ui.test.SemanticsNodeInteraction) = node.getBoundsInRoot().let { (it.top + it.bottom).value / 2 }

    @Test
    fun aListWithTwoSectionHeadersAndFourRowsHasPagesOfExactlyFourLines() {
        val recent = AppGroup("recent", "Recent", emptyList())
        val frequent = AppGroup("frequent", "Frequent", emptyList())
        // Lines: Recent, App1 App2, Frequent, App3 | App1 to App4, App5 to App8, App9 App10.
        val view = listView(tenApps, sections = listOf(DynamicSection(recent, tenApps.take(2)), DynamicSection(frequent, tenApps.slice(2..2))))
        showList(view, BoxScroll.Vertical, height = 400, rows = 4)

        // Four lines of 100 dp: each header takes a line of its own.
        val headers = compose.onAllNodesWithTag(DynamicSectionTag)
        headers.assertCountEquals(2)
        assertEquals(50f, middle(headers[0]), 1f)
        assertEquals(150f, middle(compose.onNodeWithText("App2")), 1f)
        assertEquals(250f, middle(headers[1]), 1f)
        assertEquals(350f, middle(compose.onNodeWithText("App3")), 1f)
        compose.onNodeWithText("App4").assertDoesNotExist()

        listNodes.performTouchInput { swipeUp() }

        // The A to Z starts the second page.
        compose.onAllNodesWithTag(DynamicSectionTag).assertCountEquals(0)
        assertEquals(50f, middle(compose.onNodeWithText("App4")), 1f)
        assertEquals(150f, middle(compose.onNodeWithText("App5")), 1f)
        assertEquals(250f, middle(compose.onNodeWithText("App9")), 1f)
    }

    @Test
    fun aListShowsTheRowsItIsGivenNotItsSavedRows() {
        // Saved 4 rows, shown 2: lines of 200 dp, App1 to App4 then App5 to App8, App9 on the next page.
        showList(listView(tenApps), BoxScroll.Vertical, height = 400, rows = 4, shownRows = 2)

        assertEquals(100f, middle(compose.onNodeWithText("App1")), 1f)
        assertEquals(300f, middle(compose.onNodeWithText("App5")), 1f)
        compose.onNodeWithText("App9").assertDoesNotExist()

        listNodes.performTouchInput { swipeUp() }

        assertEquals(100f, middle(compose.onNodeWithText("App9")), 1f)
    }

    @Test
    fun aListEndsWithTheWorkPausedLineThenThePrivateSpaceAndItsAppsALineEach() {
        val bank = AppEntry("Bank", "bank", "bank.Main", profile = 12, privateSpace = true)
        val section = PrivateSection("Private space", locked = false, apps = listOf(bank), onLocked = {})
        // Lines: App1 to App4, App5 to App8, App9 App10 | Work apps are paused, Private space, Bank.
        showList(listView(tenApps, workPaused = true), BoxScroll.Vertical, height = 300, privateSection = section)
        compose.onNodeWithTag(WorkPausedTag).assertDoesNotExist()

        listNodes.performTouchInput { swipeUp() }

        val paused = compose.onNodeWithTag(WorkPausedTag).assertIsDisplayed()
        assertEquals(50f, middle(paused), 1f)
        // The name and Turn on side by side in the line.
        val name = compose.onNodeWithText("Work apps are paused").getBoundsInRoot()
        val button = compose.onNodeWithText("Turn on").getBoundsInRoot()
        assertTrue(name.right.value <= button.left.value + 0.5f)
        compose.onNodeWithText("Turn on").performClick()
        assertEquals(1, turnedOn)
        assertEquals(150f, middle(compose.onNodeWithTag(PrivateSpaceTag)), 1f)
        assertEquals(250f, middle(compose.onNodeWithText("Bank")), 1f)
    }

    private var tabIcon by mutableStateOf(IconSize.Small)

    /** A titled Card list showing [tenApps] under Personal and Work tabs, its icons [tabIcon], 360 by [height] dp, 4 columns of 3 rows. */
    private fun showTabbed(height: Int = 400) {
        val groups = listOf(AppGroup("a", "Personal", emptyList()), AppGroup("b", "Work", emptyList()))
        val view = ListBoxView(
            groups = groups, tabbed = true, selectedTab = 0, matches = tenApps, badged = emptySet(), noneHidden = false, workPaused = false,
            privateGroup = null, privateMatches = emptyList(), privateVisible = false, sections = emptyList(), lockedKeys = emptySet(),
        )
        compose.setContent {
            LauncherTheme {
                val box = AppBox("l1", "Mine", AppBoxKind.List(listOf("a", "b"), true), AppBoxLook(AppBoxStyle.Card, tabIcon, true, showTitle = true))
                Box(Modifier.width(360.dp).height(height.dp)) {
                    AppBoxView(box, 4, onTheme = true, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() }, list = view)
                }
            }
        }
    }

    @Test
    fun aTabbedListsStripIs48DpAtSmallAndLargeIcons() {
        showTabbed()
        for (icon in listOf(IconSize.Small, IconSize.Large)) {
            compose.runOnIdle { tabIcon = icon }
            val strip = compose.onNodeWithTag(TabsTag).getBoundsInRoot()
            assertEquals("$icon", TABS_STRIP_DP.toFloat(), strip.height.value, 0.5f)
            // Under the title, the rows under it: the first of 3 in what is left of the card.
            assertEquals(compose.onNodeWithTag(AppBoxHeaderTag).getBoundsInRoot().bottom.value, strip.top.value, 0.5f)
            val card = compose.onNodeWithTag(AppBoxCardTag).getBoundsInRoot()
            assertEquals((strip.bottom.value + (card.bottom - strip.bottom).value / 6), middle(compose.onNodeWithText("App1")), 1f)
        }
    }

    @Test
    fun anotherTabStartsAtItsFirstPage() = checkAnotherTabStartsAtTheTop(ScrollSnap.Page)

    @Test
    fun anotherTabOfARowsListStartsAtItsFirstLine() = checkAnotherTabStartsAtTheTop(ScrollSnap.Item)

    private fun checkAnotherTabStartsAtTheTop(snap: ScrollSnap) {
        var tab by mutableStateOf(0)
        val many = (1..30).map { AppEntry("App$it", "app$it", "app$it.Main") }
        val groups = listOf(AppGroup("a", "Personal", emptyList()), AppGroup("b", "Work", emptyList()))
        compose.setContent {
            LauncherTheme {
                // Each tab lists the same apps, so only the reset to the first page tells them apart.
                val view = ListBoxView(
                    groups = groups, tabbed = true, selectedTab = tab, matches = many, badged = emptySet(), noneHidden = false, workPaused = false,
                    privateGroup = null, privateMatches = emptyList(), privateVisible = false, sections = emptyList(), lockedKeys = emptySet(),
                )
                val box = AppBox("l1", "Mine", AppBoxKind.List(listOf("a", "b"), true), AppBoxLook(scroll = BoxScroll.Vertical, snap = snap))
                Box(Modifier.width(360.dp).height(400.dp)) {
                    AppBoxView(box, 4, onTheme = true, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() }, list = view, onTabSelect = { tab = it })
                }
            }
        }
        val first = placed("App1")
        // Less than a page's drag, flung on to the next page (or lines on).
        listNodes.performTouchInput { swipeUp(startY = bottom - 10f, endY = centerY) }
        assertEquals(emptyList<Int>(), linesAtStart(first, 1..1))
        if (snap == ScrollSnap.Page) {
            compose.onNodeWithText("App1").assertDoesNotExist()
            compose.onNodeWithText("App13").assertIsDisplayed()
        }

        compose.onNode(hasText("Work") and hasAnyAncestor(hasTestTag(TabsTag))).performClick()

        compose.onNodeWithText("App1").assertIsDisplayed()
        assertEquals(listOf(1), linesAtStart(first, 1..1))
        if (snap == ScrollSnap.Page) compose.onNodeWithText("App13").assertDoesNotExist()
    }

    @Test
    fun aListOnItsSecondPageWhoseRowsChangeShowsItsFirstPage() {
        var rows by mutableStateOf(3)
        val many = (1..30).map { AppEntry("App$it", "app$it", "app$it.Main") }
        val box = AppBox("l1", "All", AppBoxKind.List(DEFAULT_LIST_GROUPS, false), AppBoxLook(scroll = BoxScroll.Vertical))
        compose.setContent {
            LauncherTheme {
                Box(Modifier.width(360.dp).height(400.dp)) {
                    AppBoxView(box, 4, onTheme = true, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() }, list = listView(many), rows = rows)
                }
            }
        }
        // 3 rows of 4 a page: App13 starts the second.
        listNodes.performTouchInput { swipeUp() }
        compose.onNodeWithText("App13").assertIsDisplayed()

        // 2 rows a page: still on the second page, it would show App9 to App16.
        compose.runOnIdle { rows = 2 }

        compose.onNodeWithText("App1").assertIsDisplayed()
        compose.onNodeWithText("App9").assertDoesNotExist()
    }

    @Test
    fun aFreeGridOnItsLastPageWhoseRowsChangeShowsItsFirstPage() {
        var rows by mutableStateOf(2)
        val many = (1..12).map { AppEntry("App%02d".format(it), "p$it", "p$it.Main") }
        compose.setContent {
            LauncherTheme {
                Box(Modifier.width(320.dp).height(400.dp)) {
                    AppBoxView(free(scroll = BoxScroll.Vertical), 4, onTheme = true, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() }, apps = many.map(GroupItem::App), rows = rows)
                }
            }
        }
        // 2 rows of 4 a page: App09 to App12 on the second, the last.
        compose.onNodeWithTag(FreeGridTag).performTouchInput { swipeUp() }
        compose.onNodeWithText("App09").assertIsDisplayed()

        // 1 row a page, 3 pages: the first, not the second's App05 to App08.
        compose.runOnIdle { rows = 1 }
        compose.onNodeWithText("App01").assertIsDisplayed()
        compose.onNodeWithText("App05").assertIsNotDisplayed()

        // On its last page, 3 rows make one page, fewer than the page it was on.
        compose.onNodeWithTag(FreeGridTag).performTouchInput { swipeUp() }
        compose.onNodeWithTag(FreeGridTag).performTouchInput { swipeUp() }
        compose.onNodeWithText("App09").assertIsDisplayed()
        compose.runOnIdle { rows = 3 }
        compose.onNodeWithText("App01").assertIsDisplayed()
        compose.onNodeWithText("App12").assertIsDisplayed()
    }

    /** Solid icons for [apps] at [iconSize], a fill each in turn, so a shot shows where each icon is; [AppIconCache] holds them until cleared. */
    @androidx.compose.runtime.Composable
    private fun SolidIcons(apps: List<AppEntry>, iconSize: IconSize) {
        val px = with(LocalDensity.current) { iconSize.dp.dp.roundToPx() }
        val colors = MaterialTheme.colorScheme
        val fills = listOf(0xFF2E7D32, 0xFF1565C0, 0xFFEF6C00, 0xFF6A1B9A, 0xFFC62828, 0xFF00838F)
        apps.forEachIndexed { i, app ->
            AppIconCache[AppIconKey(app.packageName, app.className, 0, px, false, colors.primaryContainer.toArgb(), colors.onPrimaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb())] =
                Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).apply { eraseColor(fills[i % fills.size].toInt()) }
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
    fun aTitledLargeIconCardInASmallDrawerScreenshot() {
        val loose = listOf("Phone", "Chrome", "Files", "Keep").map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
        val box = AppBox("fg", "Favourites", AppBoxKind.FreeGrid("gg", emptyMap()), AppBoxLook(AppBoxStyle.Card, IconSize.Large, showTitle = true), rows = 2)
        val (appWidth, appHeight) = appUnits(IconSize.Small, true)
        // Its 2 rows of Large icons under its title.
        val boxHeight = unitsFor(BOX_TITLE_DP + BOX_GAP_DP + 2 * rowHeightDp(IconSize.Large, true))
        assertEquals(2, box.rowsIn(boxHeight))
        val home = DEFAULT_HOME.copy(
            grid = DrawerGrid(IconSize.Small),
            items = listOf(GridItem(Section.Search, 0, 0, 99, SEARCH_MIN_UNITS), GridItem(Section.AppBox("fg"), 0, SEARCH_MIN_UNITS, 99, boxHeight)) +
                loose.mapIndexed { i, app -> GridItem(Section.App(app.key), i * appWidth, SEARCH_MIN_UNITS + boxHeight, appWidth, appHeight) },
        )
        val base = LauncherSettings()
        val settings = base.copy(
            drawers = listOf(home) + base.drawers.filter { it.id != HOME_ID },
            groups = base.groups + AppGroup("gg", "Favourites", eight.map { it.key }),
            appBoxes = base.appBoxes + box,
        )
        AppIconCache.clear()
        try {
            compose.setContent {
                LauncherTheme(themeMode = ThemeMode.Light, wallpaperColors = false) {
                    SolidIcons(eight, IconSize.Large)
                    SolidIcons(loose, IconSize.Small)
                    LauncherContent(eight + loose, onLaunch = {}, homePresses = 0, settings = settings)
                }
            }
            val card = compose.onNodeWithTag(AppBoxCardTag).getBoundsInRoot()
            for (app in eight) {
                val label = compose.onNode(hasText(app.label), useUnmergedTree = true).getBoundsInRoot()
                assertTrue("${app.label} at $label in $card", label.top >= card.top && label.bottom <= card.bottom)
            }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppBox_largeCardInSmallDrawer.png")
        } finally {
            AppIconCache.clear()
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
    fun aTabbedListScreenshot() {
        tabIcon = IconSize.Medium
        AppIconCache.clear()
        try {
            compose.setContent {
                LauncherTheme(themeMode = ThemeMode.Light, wallpaperColors = false) {
                    SolidIcons(tenApps, IconSize.Medium)
                    val groups = listOf(AppGroup("a", "Personal", emptyList()), AppGroup("b", "Work", emptyList()))
                    val view = ListBoxView(
                        groups = groups, tabbed = true, selectedTab = 0, matches = tenApps, badged = emptySet(), noneHidden = false, workPaused = false,
                        privateGroup = null, privateMatches = emptyList(), privateVisible = false, sections = emptyList(), lockedKeys = emptySet(),
                    )
                    val box = AppBox("l1", "All apps", AppBoxKind.List(listOf("a", "b"), true), AppBoxLook(AppBoxStyle.Card, IconSize.Medium, true, showTitle = true))
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(8.dp)) {
                        Spacer(Modifier.height(32.dp))
                        AppBoxView(
                            box, box.columnsFor(24), onTheme = true, themed = false, loaded = true, onLaunch = {}, menuActions = { emptyList() }, list = view,
                            modifier = Modifier.height((box.minUnits().second * GRID_UNIT_DP).dp),
                        )
                    }
                }
            }
            compose.onNodeWithTag(TabsTag).assertIsDisplayed()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/AppBox_tabbedList.png")
        } finally {
            AppIconCache.clear()
        }
    }

    // ---- On a drawer ----

    private var saved by mutableStateOf(LauncherSettings())

    @Test
    fun searchFiltersAListBoxButNotAFreeGridBoxOnTheSameDrawer() {
        var s = LauncherSettings().addGroup("Games")
        s = s.setInGroup("g1", apps[0].key, true).setInGroup("g1", apps[3].key, true)
        s = s.addAppBox("Grid", AppBoxKind.FreeGrid("g1", emptyMap()))
        val boxId = s.appBoxes.last().id
        val drawer = DEFAULT_DRAWER.copy(
            items = listOf(
                GridItem(Section.Search, 0, 0, 19, 4),
                GridItem(ALL_APPS_ITEM, 0, 4, 19, 18),
                GridItem(Section.AppBox(boxId), 0, 22, 19, 12),
            ),
        )
        saved = s.copy(drawers = s.drawers.map { if (it.id == drawer.id) drawer else it })
        compose.setContent {
            LauncherTheme {
                var query by androidx.compose.runtime.remember { mutableStateOf("") }
                AppDrawer(drawer, apps, query, { query = it }, { launched += it }, { saved = it }, {}, settings = saved)
            }
        }
        // Calendar and Maps are in both boxes.
        compose.onAllNodesWithText("Calendar").assertCountEquals(2)
        compose.onAllNodesWithText("Maps").assertCountEquals(2)

        compose.onNodeWithTag(SearchFieldTag).performTextInput("cam")

        // The list keeps Camera only; the free grid still shows Calendar and Maps.
        compose.onNodeWithText("Camera").assertIsDisplayed()
        compose.onAllNodesWithText("Calendar").assertCountEquals(1)
        compose.onAllNodes(hasText("Maps")).assertCountEquals(1)
        compose.onNodeWithText("Clock").assertDoesNotExist()
    }

    // ---- Dragging a free-grid box's apps ----

    private var saves = 0
    private val camera = apps[1]
    private val clock = apps[2]
    private val maps = apps[3]

    /**
     * Home holding [home], drawer "apps" (a swipe up from Home) holding [appsItems], and free-grid box "fg" on a group of
     * [inGroup], nothing saved, docked at [dock] on Home [rows] rows tall when set, scrolling as [scroll] says.
     */
    private fun dragSettings(
        home: List<GridItem>,
        appsItems: List<GridItem> = emptyList(),
        inGroup: List<AppEntry> = listOf(camera, clock, maps),
        dock: DockEdge? = null,
        rows: Int = 2,
        scroll: BoxScroll = BoxScroll.Vertical,
    ): LauncherSettings {
        val base = LauncherSettings()
        return base.copy(
            drawers = listOf(
                DEFAULT_HOME.copy(items = home),
                DrawerConfig("apps", "Apps", mapOf(Gesture.SwipeDown to HOME_ID), DrawerBackground.Theme, appsItems),
            ),
            groups = base.groups + AppGroup("gg", "Games", inGroup.map { it.key }),
            appBoxes = base.appBoxes + AppBox("fg", "Grid", AppBoxKind.FreeGrid("gg", emptyMap()), AppBoxLook(scroll = scroll), dock = dock, rows = rows, dockOn = listOfNotNull(HOME_ID.takeIf { dock != null })),
        )
    }

    /** Box "fg" from unit row [row] of a drawer's grid, three default apps (18 units) wide and [height] app rows (6 units each) tall. */
    private fun boxItem(row: Int = 0, height: Int = 2) = GridItem(Section.AppBox("fg"), 0, row, 18, height * 6)

    private fun launcher(settings: LauncherSettings) {
        saved = settings
        compose.setContent {
            LauncherTheme {
                LauncherContent(apps, onLaunch = { launched += it }, homePresses = 0, settings = saved, onSettingsChange = { saved = it; saves++ })
            }
        }
    }

    private fun savedCells() = (saved.appBox("fg")!!.kind as AppBoxKind.FreeGrid).cells

    /** The middle, in px, of cell [cell] of the free grid tagged under [within] (the shown one when null), 3 columns by [rows] rows a page. */
    private fun boxCell(cell: Cell, within: String? = null, rows: Int = 2): Offset = with(compose.density) {
        val grid = if (within == null) compose.onNodeWithTag(FreeGridTag) else compose.onNode(hasTestTag(FreeGridTag) and hasAnyAncestor(hasTestTag(within)))
        val b = grid.getBoundsInRoot()
        Offset((b.left + (b.right - b.left) * (cell.column + 0.5f) / 3).toPx(), (b.top + (b.bottom - b.top) * (cell.row + 0.5f) / rows).toPx())
    }

    /**
     * The middle, in px, of the top-left unit of cell [cell] of a drawer's grid on this 320 × 860 dp screen, each cell a
     * default app's 6 × 6 units of the 19 × 52 inside the 8 dp inset: a drop there puts an app at that cell.
     */
    private fun drawerCell(cell: Cell): Offset = with(compose.density) {
        Offset((8f + 304f / 19 * (cell.column * 6 + 0.5f)).dp.toPx(), (8f + 844f / 52 * (cell.row * 6 + 0.5f)).dp.toPx())
    }

    /** The middle, in px, of the icon of the app cell labelled [label] (the first such cell). */
    private fun iconOf(label: String): Offset {
        val cell = compose.onAllNodesWithText(label).onFirst().fetchSemanticsNode().boundsInRoot
        return compose.onAllNodesWithTag(AppIconTag, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.center }.first { cell.contains(it) }
    }

    /** Presses app [label]'s icon past the long-press timeout and, when [to] is set, moves the finger there, without lifting. */
    private fun pressAndHold(label: String, to: Offset? = null) {
        val from = iconOf(label)
        screen().performTouchInput { down(from) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 100L)
        if (to != null) screen().performTouchInput { moveTo(to) }
    }

    /** Long-presses app [label]'s icon, drags it to [to] (px) and lifts the finger there. */
    private fun dragApp(label: String, to: Offset) {
        pressAndHold(label, to)
        screen().performTouchInput { up() }
    }

    /** The activity's root, not a menu's popup. */
    private fun screen() = compose.onAllNodes(isRoot()).onFirst()

    private fun lift() = screen().performTouchInput { up() }

    @Test
    fun aBoxAppDraggedToAnEmptyCellIsSavedThereAndItsOldCellIsLeftEmpty() {
        launcher(dragSettings(listOf(boxItem())))
        // Camera, Clock and Maps along row 0; Maps to row 1's first cell, which shows the drop marker first.
        pressAndHold("Maps", boxCell(Cell(0, 1)))
        compose.onNodeWithTag(DraggedAppTag).assertIsDisplayed()
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        compose.onAllNodesWithTag(DragEdgeTag).assertCountEquals(0)
        // Lifted out of the box while it follows the finger.
        compose.onAllNodesWithText("Maps").assertCountEquals(0)
        lift()

        assertEquals(1, saves)
        assertEquals(mapOf(camera.key to Cell(0, 0), clock.key to Cell(1, 0), maps.key to Cell(0, 1)), savedCells())
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        assertEquals(left("Camera"), left("Maps"), 1f)
        // The second of the box's two rows.
        assertEquals(compose.onNodeWithTag(FreeGridTag).getBoundsInRoot().height.value / 2, top("Maps") - top("Camera"), 1f)
        // Nothing pinned on the drawer.
        assertEquals(listOf(boxItem()), saved.drawers.first { it.id == HOME_ID }.items)
    }

    @Test
    fun aBoxAppDraggedOntoAnotherSwapsThem() {
        launcher(dragSettings(listOf(boxItem())))
        pressAndHold("Maps", boxCell(Cell(0, 0)))
        // Camera already shows in Maps' cell.
        assertTrue(left("Camera") > left("Clock"))
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        lift()

        assertEquals(mapOf(maps.key to Cell(0, 0), clock.key to Cell(1, 0), camera.key to Cell(2, 0)), savedCells())
        assertTrue(left("Camera") > left("Clock"))
        assertTrue(left("Clock") > left("Maps"))
    }

    @Test
    fun releasedOutsideTheBoxNothingChangesAndNoDrawerPinsIt() {
        val settings = dragSettings(listOf(boxItem()))
        launcher(settings)
        // On Home's empty grid below the box, which would pin a drawer's app: no marker there.
        pressAndHold("Maps", drawerCell(Cell(1, 5)))
        compose.onAllNodesWithTag(DropTargetTag).assertCountEquals(0)
        compose.onAllNodesWithTag(DropRefusedTag).assertCountEquals(0)
        lift()
        // At the bottom edge, held past a drawer switch, and released there.
        pressAndHold("Maps", with(compose.density) { Offset(160.dp.toPx(), 850.dp.toPx()) })
        compose.mainClock.advanceTimeBy(EdgeHoldMillis + 200)
        compose.onAllNodesWithTag(DragEdgeTag).assertCountEquals(0)
        lift()

        assertEquals(0, saves)
        assertEquals(settings, saved)
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        // Still on Home, the box as it was.
        compose.onAllNodesWithText("Maps").assertCountEquals(1)
        assertTrue(left("Maps") > left("Clock"))
    }

    @Test
    fun inADockedBoxAnAppMovesToAnEmptyCellAndSwaps() {
        launcher(dragSettings(emptyList(), dock = DockEdge.Bottom, rows = 2))
        val dock = dockedBoxTag("fg")
        dragApp("Maps", boxCell(Cell(1, 1), dock))

        assertEquals(mapOf(camera.key to Cell(0, 0), clock.key to Cell(1, 0), maps.key to Cell(1, 1)), savedCells())

        dragApp("Camera", boxCell(Cell(1, 1), dock))

        assertEquals(mapOf(maps.key to Cell(0, 0), clock.key to Cell(1, 0), camera.key to Cell(1, 1)), savedCells())
        assertEquals(left("Clock"), left("Camera"), 1f)
        assertTrue(top("Camera") > top("Clock"))
        assertEquals(listOf(DEFAULT_HOME.copy(items = emptyList())), saved.drawers.filter { it.id == HOME_ID })
    }

    @Test
    fun theBoxOnASecondDrawerShowsTheNewArrangement() {
        launcher(dragSettings(listOf(boxItem()), appsItems = listOf(boxItem(row = 24))))
        dragApp("Maps", boxCell(Cell(0, 1)))

        screen().performTouchInput { swipeUp() }
        compose.waitForIdle()

        // The Apps drawer's placement: Maps under Camera there too.
        assertEquals(left("Camera"), left("Maps"), 1f)
        assertTrue(top("Maps") > top("Camera"))
        assertTrue(top("Camera") > 4 * 84f)
    }

    @Test
    fun aCellOutsideTheBoxsNarrowestPlacementIsMarkedRefusedAndDropsNothing() {
        // Also 2 wide on Apps: column 2 isn't the box's.
        launcher(dragSettings(listOf(boxItem()), appsItems = listOf(GridItem(Section.AppBox("fg"), 0, 0, 12, 12))))
        pressAndHold("Camera", boxCell(Cell(2, 1)))
        compose.onNodeWithTag(DropRefusedTag).assertIsDisplayed()
        compose.onNodeWithTag(DropTargetTag).assertDoesNotExist()
        lift()

        assertEquals(0, saves)
    }

    @Test
    fun heldNearTheBottomEdgeTheBoxPagesDownSoTheDropLandsInALowerRow() {
        // One row a page: Calendar, Camera, Clock, then Maps, Messages, Settings on the second page.
        launcher(dragSettings(listOf(boxItem(height = 1)), inGroup = apps, rows = 1))
        val bottom = with(compose.density) { compose.onNodeWithTag(FreeGridTag).getBoundsInRoot().bottom.toPx() - 4.dp.toPx() }
        pressAndHold("Calendar", Offset(boxCell(Cell(2, 0), rows = 1).x, bottom))
        // Held there from the next frame on, past the hold and the page's turn.
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(EdgePageHoldMillis + 500)
        compose.waitForIdle()
        lift()

        // Onto Settings, in row 1 on the second page, not Clock above it.
        assertEquals(Cell(2, 1), savedCells()[apps[0].key])
        assertEquals(Cell(0, 0), savedCells()[apps[5].key])
        assertEquals(Cell(2, 0), savedCells()[clock.key])
    }

    @Test
    fun heldNearTheRightEdgeASidewaysBoxPagesOnSoTheDropLandsOnTheNextPage() {
        // Wider than tall, one row a page: Calendar, Camera, Clock in view, Maps, Messages, Settings on the page to the right.
        launcher(dragSettings(listOf(boxItem(height = 1)), inGroup = apps, rows = 1, scroll = BoxScroll.Auto))
        compose.onNodeWithText("Settings").assertIsNotDisplayed()
        val b = compose.onNodeWithTag(FreeGridTag).getBoundsInRoot()
        val right = with(compose.density) { Offset(b.right.toPx() - 4.dp.toPx(), ((b.top + b.bottom) / 2).toPx()) }
        pressAndHold("Calendar", right)
        // Held there from the next frame on, past the hold and the page's turn.
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(EdgePageHoldMillis + 500)
        compose.waitForIdle()
        lift()

        // Onto Settings, in column 2 of row 1, not Clock in column 2 of row 0.
        assertEquals(Cell(2, 1), savedCells()[apps[0].key])
        assertEquals(Cell(0, 0), savedCells()[apps[5].key])
        assertEquals(Cell(2, 0), savedCells()[clock.key])
    }

    @Test
    fun aSidewaysBoxAppDropsOnAnEmptyCellOfItsPage() {
        // Camera and Clock along the one row; column 2 is empty but in view.
        launcher(dragSettings(listOf(boxItem(height = 1)), inGroup = listOf(camera, clock), rows = 1, scroll = BoxScroll.Auto))
        val b = compose.onNodeWithTag(FreeGridTag).getBoundsInRoot()
        dragApp("Camera", with(compose.density) { Offset((b.left + (b.right - b.left) * 2.5f / 3).toPx(), ((b.top + b.bottom) / 2).toPx()) })

        assertEquals(mapOf(camera.key to Cell(2, 0), clock.key to Cell(1, 0)), savedCells())
    }

    @Test
    fun aDrawersBoxDropsByTheRowsItsPlacementFitsNotItsSavedRows() {
        // Saved 3 rows, but its 12 units fit 2: Maps to the second of 2 rows, not the third of 3.
        launcher(dragSettings(listOf(boxItem()), rows = 3))
        dragApp("Maps", boxCell(Cell(0, 1)))

        assertEquals(mapOf(camera.key to Cell(0, 0), clock.key to Cell(1, 0), maps.key to Cell(0, 1)), savedCells())
        assertEquals(compose.onNodeWithTag(FreeGridTag).getBoundsInRoot().height.value / 2, top("Maps") - top("Camera"), 1f)
    }

    @Test
    fun aLongPressWithoutMovingOpensTheMenu() {
        launcher(dragSettings(listOf(boxItem())))
        pressAndHold("Maps")
        lift()

        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onNodeWithTag(DraggedAppTag).assertDoesNotExist()
        assertEquals(0, saves)
    }

    @Test
    fun aListBoxsAppStillPinsOntoTheDrawer() {
        launcher(dragSettings(listOf(boxItem(), GridItem(ALL_APPS_ITEM, 0, 24, 18, 28))))
        // Calendar is only in the list.
        dragApp("Calendar", drawerCell(Cell(1, 2)))

        assertEquals(1, saves)
        assertEquals(GridItem(Section.App(apps[0].key), 6, 12, 6, 6), saved.drawers.first { it.id == HOME_ID }.items.last())
        assertEquals(emptyMap<String, Cell>(), savedCells())
    }

    /** Shows [settings] with solid icons for Camera, Clock and Maps, drags Maps onto Camera's cell of the box [within] and shoots it as [name]. */
    private fun dragShot(settings: LauncherSettings, name: String, within: String? = null) {
        saved = settings
        AppIconCache.clear()
        try {
            compose.setContent {
                LauncherTheme {
                    SolidIcons(listOf(maps, camera, clock), IconSize.Medium)
                    LauncherContent(apps, onLaunch = {}, homePresses = 0, settings = saved, onSettingsChange = { saved = it })
                }
            }
            pressAndHold("Maps", boxCell(Cell(0, 0), within) + Offset(12f, 20f))
            compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
            screen().captureRoboImage("build/outputs/roborazzi/$name.png")
            lift()
        } finally {
            AppIconCache.clear()
        }
    }

    @Test
    fun boxDragScreenshot() {
        val s = dragSettings(listOf(boxItem()))
        dragShot(s.copy(appBoxes = s.appBoxes.map { if (it.id == "fg") it.copy(look = it.look.copy(showTitle = true)) else it }), "AppBoxView_drag")
    }

    @Test
    fun dockedBoxDragScreenshot() {
        dragShot(dragSettings(emptyList(), dock = DockEdge.Bottom, rows = 2), "AppBoxView_dockedDrag", dockedBoxTag("fg"))
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h860dp")
    fun aPrivateBoxNoAppStoreTileOpensTheGuideSheet() {
        showPrivate(locked = false, apps = listOf(bank), store = PrivateStore("No app store", null, present = false) {})
        compose.onNodeWithText("No app store").assertIsDisplayed()
        compose.onNodeWithTag(PrivateStoreTag).performClick()
        compose.onNodeWithTag(PrivateStoreGuideTag).assertIsDisplayed()
        compose.onNodeWithText("No app store in your private space").assertIsDisplayed()
    }
}
