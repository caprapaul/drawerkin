package com.paul.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class FolderPopupTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun clearIcons() {
        AppIconVersions.clear()
        AppIconCache.clear()
    }

    private fun appsNamed(names: List<String>) = names.map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }

    private val social = appsNamed(listOf("Camera", "Chrome", "YouTube", "Calendar", "Messages", "Signal", "WhatsApp", "Drive"))
    private val docs = Section.Shortcut(social[0].packageName, "doc-1", "Docs")

    private class FakeShortcuts : ShortcutSystem {
        override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) =
            ShortcutLook(Bitmap.createBitmap(iconPx, iconPx, Bitmap.Config.ARGB_8888).asImageBitmap(), true, null)

        override fun start(shortcut: Section.Shortcut) = true
        override fun syncPins(held: Set<ShortcutKey>) {}
    }

    /** [this] with a folder [name] on its own group holding [members] (apps or shortcuts). */
    private fun LauncherSettings.withFolder(members: List<Any>, name: String = "Social"): LauncherSettings {
        val made = addFolder(name, null)
        val groupId = (made.appBoxes.last().kind as AppBoxKind.Folder).groupId!!
        return members.fold(made) { s, m ->
            if (m is Section.Shortcut) s.setShortcutInGroup(groupId, m, true) else s.setInGroup(groupId, (m as AppEntry).key, true)
        }
    }

    private val LauncherSettings.folderId get() = appBoxes.last().id

    private val LauncherSettings.folderGroup get() = (appBoxes.last().kind as AppBoxKind.Folder).groupId!!

    private val card = hasTestTag(FolderPopupTag)

    private fun inCard(matcher: androidx.compose.ui.test.SemanticsMatcher) = matcher and hasAnyAncestor(card)

    private var saved by mutableStateOf(LauncherSettings())
    private var query by mutableStateOf("")
    private val launched = mutableListOf<String>()

    /** The drawer Home: a search pill on top, the folder under it at the first column of the next row. */
    private fun show(
        settings: LauncherSettings,
        entries: List<AppEntry> = social,
        background: DrawerBackground = DrawerBackground.Theme,
    ) {
        val home = DEFAULT_HOME.copy(
            background = background,
            items = listOf(GridItem(Section.Search, 0, 0, 24, 4), GridItem(Section.AppBox(settings.folderId), 0, 4, 6, 6)),
        )
        saved = settings.copy(drawers = listOf(home, DEFAULT_DRAWER))
        compose.setContent {
            LauncherTheme(wallpaperColors = false) {
                CompositionLocalProvider(LocalShortcutSystem provides FakeShortcuts(), LocalAppBoxActions provides null) {
                    DrawerContent(home, entries, query, { query = it }, { launched += it.key }, { saved = it }, settings = saved)
                }
            }
        }
    }

    private fun open() {
        compose.onNodeWithText("Social").performClick()
    }

    private fun cardItems(): SemanticsNodeInteraction = compose.onNodeWithTag(FolderPopupItemsTag)

    private fun itemsHeightDp(): Float = cardItems().fetchSemanticsNode().size.height / compose.density.density

    @Test
    fun tappingTheFolderShowsTheCardWithItsNameAndAllItsItems() {
        show(LauncherSettings().withFolder(social + docs))

        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
        open()

        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()
        compose.onNode(inCard(hasText("Social"))).assertIsDisplayed()
        for (label in social.map { it.label } + "Docs") compose.onNode(inCard(hasText(label))).assertIsDisplayed()
    }

    @Test
    fun theCardIsAsWideAsTheGridAndSitsEightDpUnderTheCell() {
        show(LauncherSettings().withFolder(social))
        val cell = compose.onNodeWithText("Social").fetchSemanticsNode().boundsInRoot
        open()

        val bounds = compose.onNodeWithTag(FolderPopupTag).fetchSemanticsNode().boundsInRoot
        val d = compose.density.density
        assertEquals(396f * d, bounds.width, 1f)
        assertEquals(cell.bottom + 8f * d, bounds.top, 1f)
    }

    @Test
    fun eighteenItemsMakeTheItemAreaFourAndAHalfRowsAndScrollToTheLast() {
        val many = appsNamed((1..18).map { "App%02d".format(it) })
        show(LauncherSettings().withFolder(many), entries = many)
        open()

        assertEquals(4.5f * rowHeightDp(IconSize.Medium, true), itemsHeightDp(), 1f)
        val range = cardItems().fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!
        assertTrue(range.maxValue() > 0f)
        // The 5th row's label is under the scroll edge until it scrolls in.
        compose.onNode(inCard(hasText("App18")), useUnmergedTree = true).assertIsNotDisplayed()
        cardItems().performScrollToNode(hasText("App18"))
        compose.onNode(inCard(hasText("App18")), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun eightItemsAreTwoRowsAndDoNotScroll() {
        show(LauncherSettings().withFolder(social))
        open()

        assertEquals(2f * rowHeightDp(IconSize.Medium, true), itemsHeightDp(), 1f)
        val range = cardItems().fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!
        assertEquals(0f, range.maxValue(), 0f)
    }

    @Test
    fun tappingAnAppLaunchesItAndClosesTheCard() {
        show(LauncherSettings().withFolder(social))
        open()

        compose.onNode(inCard(hasText("Signal"))).performClick()

        assertEquals(listOf(social[5].key), launched)
        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
    }

    @Test
    fun tappingTheScrimCloses() {
        show(LauncherSettings().withFolder(social))
        open()

        compose.onNodeWithTag(FolderPopupScrimTag).performTouchInput { click(percentOffset(0.5f, 0.9f)) }

        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
    }

    @Test
    fun backCloses() {
        show(LauncherSettings().withFolder(social))
        open()

        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
    }

    @Test
    fun typingInTheSearchClosesIt() {
        show(LauncherSettings().withFolder(social))
        open()
        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()

        query = "ca"
        compose.waitForIdle()

        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
        query = ""
        compose.waitForIdle()
        compose.onNodeWithTag(FolderPopupTag).assertDoesNotExist()
    }

    @Test
    fun anAppsMenuInAnOwnGroupFolderRemovesItFromTheGroup() {
        show(LauncherSettings().withFolder(social))
        val group = saved.folderGroup
        open()

        compose.onNode(inCard(hasText("Signal"))).performTouchInput { longClick() }
        compose.onNodeWithText("Remove from Social").performClick()

        assertFalse(social[5].key in saved.groups.first { it.id == group }.apps)
        assertTrue(social[4].key in saved.groups.first { it.id == group }.apps)
    }

    @Test
    fun anAppsMenuInAPersonalFolderHasNoRemoveLine() {
        val s = LauncherSettings().withFolder(emptyList())
        show(s.setFolderGroup(s.folderId, PERSONAL_ID))
        open()

        compose.onNode(inCard(hasText("Signal"))).performTouchInput { longClick() }

        compose.onNodeWithText("Add to…").assertIsDisplayed()
        compose.onAllNodesWithText("Remove from Social").assertCountEquals(0)
    }

    @Test
    fun theCardsItemsUseTheFoldersOwnIconSize() {
        val s = LauncherSettings().withFolder(social)
        show(s.setBoxLook(s.folderId, AppBoxLook(iconSize = IconSize.Large)))
        open()

        val icon = compose.onAllNodes(hasTestTag(AppIconTag) and hasAnyAncestor(card), useUnmergedTree = true)[0]
        assertEquals(56f * compose.density.density, icon.fetchSemanticsNode().boundsInRoot.width, 0.5f)
    }

    @Test
    fun anEmptyFoldersCardSaysToDragAppsHere() {
        show(LauncherSettings().withFolder(emptyList()))
        open()

        compose.onNode(inCard(hasText("Drag apps here to add them"))).assertIsDisplayed()
    }

    @Test
    fun theCardGoesAboveTheCellWhenItDoesNotFitBelow() {
        val many = appsNamed((1..18).map { "App%02d".format(it) })
        val s = LauncherSettings().withFolder(many)
        val home = DEFAULT_HOME.copy(items = listOf(GridItem(Section.AppBox(s.folderId), 0, 40, 6, 6)))
        saved = s.copy(drawers = listOf(home, DEFAULT_DRAWER))
        compose.setContent {
            LauncherTheme(wallpaperColors = false) {
                DrawerContent(home, many, "", {}, {}, {}, settings = saved)
            }
        }
        val cell = compose.onNodeWithText("Social").fetchSemanticsNode().boundsInRoot
        open()

        val bounds = compose.onNodeWithTag(FolderPopupTag).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.bottom < cell.top)
    }

    /** A round icon of [color] with the first letter of [label], as the mockup draws its apps. */
    private fun roundIcon(px: Int, color: Int, label: String): Bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.drawCircle(px / 2f, px / 2f, px / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = android.graphics.Color.WHITE
            textSize = px * 0.42f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        canvas.drawText(label.take(1), px / 2f, px / 2f - (text.ascent() + text.descent()) / 2f, text)
    }

    /** "Social" open at the mockup's frame (docs/mockups/folders/popup*.png): the cell-looks drawer, Social with 20 apps, so the 5th row is cut. */
    private fun shoot(name: String, mode: ThemeMode, wallpaper: Boolean = false) {
        val tints = listOf(0xFF3949AB, 0xFF263238, 0xFFE53935, 0xFFF9A825, 0xFF1565C0, 0xFF00897B, 0xFFD81B60, 0xFF2E7D32).map { it.toInt() }
        val outside = listOf("Camera", "Chrome", "YouTube", "Calendar", "Weather")
        val inside = listOf(
            "Signal", "WhatsApp", "Mum", "Messages", "Instagram", "Facebook", "Telegram", "Discord",
            "Reddit", "Snapchat", "Gmail", "Slack", "Twitter", "Teams", "Band", "Line", "Skype", "Viber", "Zoom", "Meet",
        )
        val all = appsNamed(outside + inside)
        fun app(label: String) = all.first { it.label == label }
        val s0 = LauncherSettings().withFolder(inside.map(::app), "Social")
        val socialId = s0.folderId
        val s1 = s0.withFolder(emptyList(), "Google")
        val googleId = s1.folderId
        val s2 = s1.withFolder(emptyList(), "Media")
        val mediaId = s2.folderId
        fun cell(section: Section, column: Int, row: Int) = GridItem(section, column * 6, 4 + row * 6, 6, 6)
        val home = DEFAULT_HOME.copy(
            background = if (wallpaper) DrawerBackground.Wallpaper else DrawerBackground.Theme,
            items = listOf(
                GridItem(Section.Search, 0, 0, 24, 4),
                cell(Section.App(app("Camera").key), 0, 0), cell(Section.App(app("Chrome").key), 1, 0),
                cell(Section.App(app("YouTube").key), 2, 0), cell(Section.App(app("Calendar").key), 3, 0),
                cell(Section.AppBox(socialId), 0, 1), cell(Section.AppBox(googleId), 1, 1),
                cell(Section.AppBox(mediaId), 2, 1), cell(Section.App(app("Weather").key), 3, 1),
            ),
        )
        saved = s2.copy(drawers = listOf(home, DEFAULT_DRAWER))
        compose.setContent {
            LauncherTheme(themeMode = mode, wallpaperColors = false) {
                val colors = MaterialTheme.colorScheme
                for ((i, a) in all.withIndex()) {
                    // The card's icons, and the folder cell's 2x2 members.
                    for (size in listOf(48.dp, 18.dp)) {
                        val px = with(LocalDensity.current) { size.roundToPx() }
                        AppIconCache[AppIconKey(a.packageName, a.className, 0, px, false, colors.primaryContainer.toArgb(), colors.onPrimaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb(), a.profile)] =
                            roundIcon(px, tints[i % tints.size], a.label)
                    }
                }
                val background = if (wallpaper) {
                    Modifier.background(Brush.verticalGradient(listOf(Color(0xFFA9CFC6), Color(0xFF6F9F96), Color(0xFF3F6F68), Color(0xFF234845))))
                } else {
                    Modifier.background(colors.surface)
                }
                CompositionLocalProvider(
                    LocalShortcutSystem provides FakeShortcuts(),
                    LocalAppBoxActions provides null,
                    LocalContentColor provides if (wallpaper) Color.White else colors.onSurface,
                ) {
                    Column(Modifier.fillMaxSize().then(background)) {
                        DrawerContent(home, all, "", {}, {}, {}, settings = saved)
                    }
                }
            }
        }
        compose.onAllNodesWithText("Social")[0].performClick()
        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/FolderPopup_$name.png")
    }

    @Test
    fun popupAtTheMockupsFrame() = shoot("light", ThemeMode.Light)

    @Test
    fun popupAtTheMockupsFrameDark() = shoot("dark", ThemeMode.Dark)

    @Test
    fun popupAtTheMockupsFrameOnAWallpaper() = shoot("wallpaper", ThemeMode.Light, wallpaper = true)
}
