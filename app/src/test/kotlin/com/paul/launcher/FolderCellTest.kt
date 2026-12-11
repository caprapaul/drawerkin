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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.geometry.Offset
import com.github.takahirom.roborazzi.captureRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class FolderCellTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun clearIcons() {
        AppIconVersions.clear()
        AppIconCache.clear()
    }

    private val names = listOf("Camera", "Chrome", "YouTube", "Calendar", "Messages", "Signal", "WhatsApp", "Drive")
    private val apps = names.map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
    private val docs = Section.Shortcut(apps[0].packageName, "doc-1", "Docs")

    /** Gives every shortcut an icon and records nothing else. */
    private class FakeShortcuts : ShortcutSystem {
        override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) =
            ShortcutLook(Bitmap.createBitmap(iconPx, iconPx, Bitmap.Config.ARGB_8888).asImageBitmap(), true, null)

        override fun start(shortcut: Section.Shortcut) = true
        override fun syncPins(held: Set<ShortcutKey>) {}
    }

    /** [this] with a folder "Social" on its own group holding [members] (apps, or shortcuts), looking like [icon]. */
    private fun LauncherSettings.withFolder(members: List<Any>, icon: FolderIcon = FolderIcon.Grid, name: String = "Social"): LauncherSettings {
        val made = addFolder(name, null)
        val groupId = (made.appBoxes.last().kind as AppBoxKind.Folder).groupId!!
        val filled = members.fold(made) { s, m ->
            if (m is Section.Shortcut) s.setShortcutInGroup(groupId, m, true) else s.setInGroup(groupId, (m as AppEntry).key, true)
        }
        return filled.setFolderIcon(filled.appBoxes.last().id, icon)
    }

    private val LauncherSettings.lastFolderId get() = appBoxes.last().id

    private fun folderTag(look: FolderLook) = hasTestTag(folderLookTag(look))

    private fun iconsIn(look: FolderLook) = compose.onAllNodes(hasTestTag(FolderMemberIconTag) and hasAnyAncestor(folderTag(look)), useUnmergedTree = true)

    /** A drawer "Home" with the folder of [settings] at its first cell, 6 by 6 units. */
    private fun homeWith(settings: LauncherSettings, grid: DrawerGrid = DrawerGrid(), background: DrawerBackground = DrawerBackground.Theme): Pair<LauncherSettings, DrawerConfig> {
        val home = DEFAULT_HOME.copy(grid = grid, background = background, items = listOf(GridItem(Section.AppBox(settings.lastFolderId), 0, 0, 6, 6)))
        return settings.copy(drawers = listOf(home, DEFAULT_DRAWER)) to home
    }

    private fun showDrawer(
        settings: LauncherSettings,
        grid: DrawerGrid = DrawerGrid(),
        entries: List<AppEntry> = apps,
        actions: AppBoxActions? = null,
    ): LauncherSettings {
        val (saved, home) = homeWith(settings, grid)
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalShortcutSystem provides FakeShortcuts(), LocalAppBoxActions provides actions) {
                    DrawerContent(home, entries, "", {}, {}, {}, settings = saved)
                }
            }
        }
        return saved
    }

    @Test
    fun a2x2FolderWithFiveAppsShowsItsNameAndFourIcons() {
        showDrawer(LauncherSettings().withFolder(apps.take(5)))

        compose.onNodeWithText("Social").assertIsDisplayed()
        iconsIn(FolderLook.Grid).assertCountEquals(4)
    }

    @Test
    fun a2x2FolderWithOneAppShowsOneIcon() {
        showDrawer(LauncherSettings().withFolder(apps.take(1)))
        iconsIn(FolderLook.Grid).assertCountEquals(1)
    }

    @Test
    fun anEmptyFolderShowsTheGlyphAndNoIcons() {
        showDrawer(LauncherSettings().withFolder(emptyList()))

        compose.onNodeWithTag(folderLookTag(FolderLook.Empty), useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithTag(FolderMemberIconTag, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun aStackedFolderWithFiveAppsDrawsThreeIcons() {
        showDrawer(LauncherSettings().withFolder(apps.take(5), FolderIcon.Stacked))

        iconsIn(FolderLook.Stacked).assertCountEquals(3)
        compose.onAllNodesWithTag(folderLookTag(FolderLook.Grid), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun aStackedFolderWithTwoAppsDrawsTwo() {
        showDrawer(LauncherSettings().withFolder(apps.take(2), FolderIcon.Stacked))

        iconsIn(FolderLook.Stacked).assertCountEquals(2)
    }

    @Test
    fun anItemFolderDrawsThatAppsIconAndTheBadge() {
        showDrawer(LauncherSettings().withFolder(apps.take(5), FolderIcon.Item(apps[2].key)))

        iconsIn(FolderLook.Item).assertCountEquals(1)
        compose.onNodeWithTag(folderLookTag(FolderLook.Item), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun anItemWhoseKeyLeftTheGroupDrawsThe2x2Look() {
        val s = LauncherSettings().withFolder(apps.take(5), FolderIcon.Item(apps[2].key))
        val left = s.setInGroup((s.appBoxes.last().kind as AppBoxKind.Folder).groupId!!, apps[2].key, false)

        assertEquals(FolderIcon.Grid, folderIcon(left.appBoxes.last(), left))
        showDrawer(left)

        iconsIn(FolderLook.Grid).assertCountEquals(4)
        compose.onAllNodesWithTag(folderLookTag(FolderLook.Item), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun anItemNoLongerShownByTheDrawerDrawsThe2x2Look() {
        val s = LauncherSettings().withFolder(apps.take(3), FolderIcon.Item(apps[2].key))

        showDrawer(s, entries = apps.filter { it != apps[2] })

        iconsIn(FolderLook.Grid).assertCountEquals(2)
        compose.onAllNodesWithTag(folderLookTag(FolderLook.Item), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun aPinnedShortcutShowsAmongTheIcons() {
        showDrawer(LauncherSettings().withFolder(listOf(apps[0], docs)), entries = apps)

        iconsIn(FolderLook.Grid).assertCountEquals(2)
        // Its icon is drawn once the system has loaded it.
        compose.waitUntil(5_000) {
            iconsIn(FolderLook.Grid).fetchSemanticsNodes().count { IconDrawnKey in it.config } == 1
        }
    }

    @Test
    fun aShortcutWhoseAppIsUninstalledIsLeftOut() {
        val gone = Section.Shortcut("not.installed", "x", "Gone")
        showDrawer(LauncherSettings().withFolder(listOf(apps[0], gone)), entries = apps)

        iconsIn(FolderLook.Grid).assertCountEquals(1)
    }

    @Test
    fun withLabelsOffTheLabelIsGoneAndTheDescriptionReadsTheCount() {
        showDrawer(LauncherSettings().withFolder(apps.take(5)), grid = DrawerGrid(showLabels = false))

        compose.onNodeWithText("Social").assertDoesNotExist()
        compose.onNodeWithContentDescription("Folder Social, 5 items").assertIsDisplayed()
    }

    @Test
    fun theDescriptionIsSingularForOneItem() {
        showDrawer(LauncherSettings().withFolder(apps.take(1)))

        compose.onNodeWithContentDescription("Folder Social, 1 item").assertIsDisplayed()
    }

    @Test
    fun theIconAreaIsTheDrawersIconSize() {
        showDrawer(LauncherSettings().withFolder(apps.take(5)), grid = DrawerGrid(iconSize = IconSize.Large))

        compose.onNodeWithTag(folderLookTag(FolderLook.Grid), useUnmergedTree = true).let {
            val bounds = it.fetchSemanticsNode().boundsInRoot
            assertEquals(56f * compose.density.density, bounds.width, 0.5f)
        }
    }

    @Test
    fun tapCallsOnOpenAndLongPressOpensTheBoxMenu() {
        var opened = 0
        val editLayout = mutableListOf<String>()
        val settings = mutableListOf<String>()
        val s = LauncherSettings().withFolder(apps.take(2))
        val box = s.appBoxes.last()
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalAppBoxActions provides AppBoxActions({ editLayout += it }, { settings += it })) {
                    FolderCell(box, emptyList(), s, 48, true, false, onOpen = { opened++ })
                }
            }
        }

        compose.onNodeWithText("Social").performClick()
        assertEquals(1, opened)
        compose.onNodeWithTag(AppBoxMenuTag).assertDoesNotExist()

        compose.onNodeWithText("Social").performTouchInput { longClick() }
        compose.onNodeWithText("Edit layout").assertIsDisplayed()
        compose.onNodeWithText("App box settings").assertIsDisplayed().performClick()
        assertEquals(listOf(box.id), settings)
        assertEquals(1, opened)
    }

    @Test
    fun editLayoutInTheMenuCallsTheActionWithTheBox() {
        val editLayout = mutableListOf<String>()
        val s = LauncherSettings().withFolder(apps.take(2))
        val box = s.appBoxes.last()
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalAppBoxActions provides AppBoxActions({ editLayout += it }, {})) {
                    FolderCell(box, emptyList(), s, 48, true, false, onOpen = {})
                }
            }
        }

        compose.onNodeWithText("Social").performTouchInput { longClick() }
        compose.onNodeWithText("Edit layout").performClick()

        assertEquals(listOf(box.id), editLayout)
    }

    @Test
    fun aCellThatIsNotInteractiveHasNeitherTapNorMenu() {
        var opened = 0
        val s = LauncherSettings().withFolder(apps.take(2))
        val box = s.appBoxes.last()
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalAppBoxActions provides AppBoxActions({}, {})) {
                    FolderCell(box, emptyList(), s, 48, true, false, onOpen = { opened++ }, interactive = false)
                }
            }
        }

        compose.onNodeWithText("Social").performClick()
        compose.onNodeWithText("Social").performTouchInput { longClick() }

        assertEquals(0, opened)
        compose.onNodeWithTag(AppBoxMenuTag).assertDoesNotExist()
    }

    @Test
    fun editModeDrawsTheFolderCellWithItsName() {
        // Apps holds the folder where All apps was.
        val s0 = LauncherSettings().withFolder(apps.take(5))
        val id = s0.lastFolderId
        var settings by mutableStateOf(s0.copy(drawers = s0.drawers.map {
            if (it.id == "apps") it.copy(items = listOf(GridItem(Section.AppBox(id), 0, 6, 6, 6))) else it
        }))
        compose.setContent {
            LauncherTheme {
                LauncherContent(apps, onLaunch = {}, homePresses = 0, settings = settings, onSettingsChange = { settings = it }, onOpenSettings = {})
            }
        }
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onRoot().performTouchInput { longClick(Offset(2f, height / 2f)) }
        compose.onNodeWithText("Edit layout").performClick()
        compose.onNodeWithText("Editing layout").assertIsDisplayed()

        iconsIn(FolderLook.Grid).assertCountEquals(4)
        compose.onNodeWithText("Social").assertIsDisplayed()
    }

    @Test
    fun folderLookOfFallsBackToTheGridForAMissingMember() {
        val items = apps.take(2).map(GroupItem::App)

        assertEquals(FolderLook.Empty, folderLookOf(FolderIcon.Stacked, emptyList()))
        assertEquals(FolderLook.Stacked, folderLookOf(FolderIcon.Stacked, items))
        assertEquals(FolderLook.Item, folderLookOf(FolderIcon.Item(apps[1].key), items))
        assertEquals(FolderLook.Grid, folderLookOf(FolderIcon.Item(apps[5].key), items))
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

    /**
     * The folders at the mockup's frame (docs/mockups/folders/cell-looks*.png, 412 x 915): the drawer with four apps,
     * Social (2x2, 5 apps), Google (Stacked), Media (App icon), Weather, Travel (1 item), Folder (empty), then apps.
     */
    private fun shoot(name: String, mode: ThemeMode, wallpaper: Boolean = false) {
        val tints = listOf(0xFF3949AB, 0xFF263238, 0xFFE53935, 0xFFF9A825, 0xFF1565C0, 0xFF00897B, 0xFFD81B60, 0xFF2E7D32).map { it.toInt() }
        val all = listOf(
            "Camera", "Chrome", "YouTube", "Calendar", "Messages", "Signal", "WhatsApp", "Instagram", "Spotify", "Maps", "Weather", "Drive",
            "Files", "Gmail", "Photos", "Settings", "Notes", "Slack",
        ).map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }
        fun app(label: String) = all.first { it.label == label }
        var s = LauncherSettings()
        s = s.withFolder(listOf("Messages", "Signal", "WhatsApp", "Instagram", "Slack").map(::app), FolderIcon.Grid, "Social")
        val social = s.lastFolderId
        s = s.withFolder(listOf("Maps", "Photos", "Gmail").map(::app), FolderIcon.Stacked, "Google")
        val google = s.lastFolderId
        s = s.withFolder(listOf("Spotify", "Notes").map(::app), FolderIcon.Item(app("Spotify").key), "Media")
        val media = s.lastFolderId
        s = s.withFolder(listOf(app("Settings")), FolderIcon.Grid, "Travel")
        val travel = s.lastFolderId
        s = s.withFolder(emptyList(), FolderIcon.Grid, "Folder")
        val empty = s.lastFolderId
        fun cell(section: Section, column: Int, row: Int) = GridItem(section, column * 6, 4 + row * 6, 6, 6)
        val items = listOf(
            GridItem(Section.Search, 0, 0, 24, 4),
            cell(Section.App(app("Camera").key), 0, 0), cell(Section.App(app("Chrome").key), 1, 0),
            cell(Section.App(app("YouTube").key), 2, 0), cell(Section.App(app("Calendar").key), 3, 0),
            cell(Section.AppBox(social), 0, 1), cell(Section.AppBox(google), 1, 1), cell(Section.AppBox(media), 2, 1),
            cell(Section.App(app("Weather").key), 3, 1),
            cell(Section.AppBox(travel), 0, 2), cell(Section.AppBox(empty), 1, 2),
            cell(Section.App(app("Drive").key), 2, 2), cell(Section.App(app("Files").key), 3, 2),
            cell(Section.App(app("Gmail").key), 0, 3), cell(Section.App(app("Maps").key), 1, 3),
            cell(Section.App(app("Photos").key), 2, 3), cell(Section.App(app("Settings").key), 3, 3),
        )
        val home = DEFAULT_HOME.copy(
            items = items,
            background = if (wallpaper) DrawerBackground.Wallpaper else DrawerBackground.Theme,
        )
        val saved = s.copy(drawers = listOf(home, DEFAULT_DRAWER))
        compose.setContent {
            LauncherTheme(themeMode = mode, wallpaperColors = false) {
                val colors = MaterialTheme.colorScheme
                val px = with(LocalDensity.current) { 48.dp.roundToPx() }
                val slot = with(LocalDensity.current) { 18.dp.roundToPx() }
                val fan = with(LocalDensity.current) { 36.dp.roundToPx() }
                for ((i, a) in all.withIndex()) {
                    for (size in listOf(px, slot, fan)) {
                        AppIconCache[AppIconKey(a.packageName, a.className, 0, size, false, colors.primaryContainer.toArgb(), colors.onPrimaryContainer.toArgb(), colors.surfaceContainerHighest.toArgb(), a.profile)] =
                            roundIcon(size, tints[i % tints.size], a.label)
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
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/FolderCell_$name.png")
    }

    @Test
    fun cellLooksAtTheMockupsFrame() = shoot("light", ThemeMode.Light)

    @Test
    fun cellLooksAtTheMockupsFrameDark() = shoot("dark", ThemeMode.Dark)

    @Test
    fun cellLooksAtTheMockupsFrameOnAWallpaper() = shoot("wallpaper", ThemeMode.Light, wallpaper = true)
}
