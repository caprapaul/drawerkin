package com.paul.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Dropping a dragged app or shortcut onto the middle of a pinned item to make a folder, or onto a folder to add to it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class FolderDropTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun clearIcons() {
        AppIconVersions.clear()
        AppIconCache.clear()
    }

    private val all = listOf(
        "Camera", "Chrome", "YouTube", "Calendar", "Weather", "Clock", "Drive", "Files", "Gmail", "Maps", "Photos",
        "Settings", "Messages", "Signal", "WhatsApp", "Notes", "Mum", "Instagram", "Meet", "Duo", "Music",
    ).map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main") }

    private fun app(label: String) = all.first { it.label == label }

    private val docs = Section.Shortcut(app("Drive").packageName, "doc-1", "Docs")

    private class FakeShortcuts : ShortcutSystem {
        override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) =
            ShortcutLook(Bitmap.createBitmap(iconPx, iconPx, Bitmap.Config.ARGB_8888).asImageBitmap(), true, null)

        override fun start(shortcut: Section.Shortcut) = true
        override fun syncPins(held: Set<ShortcutKey>) {}
    }

    private var settings by mutableStateOf(LauncherSettings())

    /** How many times the drawer saved its settings. */
    private var saves = 0

    /** A folder called [name] on its own group holding [members] (apps or shortcuts), drawn as [icon]. */
    private fun LauncherSettings.withFolder(name: String, members: List<Any>, icon: FolderIcon = FolderIcon.Grid): LauncherSettings {
        val made = addFolder(name, null)
        val groupId = (made.appBoxes.last().kind as AppBoxKind.Folder).groupId!!
        val filled = members.fold(made) { s, m ->
            if (m is Section.Shortcut) s.setShortcutInGroup(groupId, m, true) else s.setInGroup(groupId, (m as AppEntry).key, true)
        }
        return filled.setFolderIcon(filled.appBoxes.last().id, icon)
    }

    private fun LauncherSettings.folderNamed(name: String) = appBoxes.first { it.name == name }

    private fun LauncherSettings.groupOf(box: AppBox) = groups.first { it.id == (box.kind as AppBoxKind.Folder).groupId }

    /** Item [section] at cell ([column], [row]) of the mockup's grid: 4 columns of 6 units under Search's 4 rows. */
    private fun cell(section: Section, column: Int, row: Int) = GridItem(section, column * 6, 4 + row * 6, 6, 6)

    private fun pinned(label: String, column: Int, row: Int) = cell(Section.App(app(label).key), column, row)

    private fun homeItems() = settings.drawers.first { it.id == HOME_ID }.items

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
     * Home, Search at its top and [items] below, of [made], drawn by [DrawerContent] inside a drag host whose target it
     * is, with round mockup icons; on [wallpaper] over the mockup's gradient.
     */
    private fun show(made: LauncherSettings, items: List<GridItem>, mode: ThemeMode = ThemeMode.Light, wallpaper: Boolean = false) {
        val tints = listOf(0xFF3949AB, 0xFF263238, 0xFFE53935, 0xFFF9A825, 0xFF00897B, 0xFFD81B60, 0xFF0288D1, 0xFF8E24AA, 0xFF2E7D32, 0xFFEF6C00, 0xFF1565C0)
            .map { it.toInt() }
        val home = DEFAULT_HOME.copy(
            background = if (wallpaper) DrawerBackground.Wallpaper else DrawerBackground.Theme,
            items = listOf(GridItem(Section.Search, 0, 0, 24, 4)) + items,
        )
        settings = made.copy(drawers = listOf(home))
        compose.setContent {
            LauncherTheme(themeMode = mode, wallpaperColors = false) {
                val colors = MaterialTheme.colorScheme
                for ((i, a) in all.withIndex()) {
                    // The cells' icons, and the folders' 2x2 members and stacked icons.
                    for (size in listOf(48.dp, 18.dp, 36.dp)) {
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
                val drag = remember { AppDrag() }
                CompositionLocalProvider(
                    LocalShortcutSystem provides FakeShortcuts(),
                    LocalAppBoxActions provides null,
                    LocalContentColor provides if (wallpaper) Color.White else colors.onSurface,
                ) {
                    AppDragHost(drag, HOME_ID, Modifier.fillMaxSize().then(background)) {
                        DrawerContent(
                            settings.drawers.first { it.id == HOME_ID },
                            all,
                            "",
                            {},
                            {},
                            {
                                settings = it
                                saves++
                            },
                            settings = settings,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** The bounds (px) of the drawer item called [label], its cell's column as its label names it. */
    private fun cellOf(label: String): Rect = compose.onNode(hasText(label)).fetchSemanticsNode().boundsInRoot

    /** The middle (px) of item [label]'s icon: 8 dp down its cell, a Medium icon. */
    private fun iconOf(label: String): Offset = cellOf(label).let { Offset(it.center.x, it.top + with(compose.density) { 32.dp.toPx() }) }

    /** The middle (px) of unit ([column], [row]) of Home's grid at this frame: 24 by 56 units inside the 8 dp inset. */
    private fun unitMiddle(column: Int, row: Int): Offset = with(compose.density) {
        Offset((8f + 396f / 24 * (column + 0.5f)).dp.toPx(), (8f + 899f / 56 * (row + 0.5f)).dp.toPx())
    }

    private fun window() = compose.onAllNodes(isRoot()).onFirst()

    /** Long-presses the icon at [at] (px), without lifting. */
    private fun pickUp(at: Offset) {
        window().performTouchInput { down(at) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 100L)
    }

    private fun moveFinger(to: Offset) {
        window().performTouchInput { moveTo(to) }
        compose.waitForIdle()
    }

    private fun lift() {
        window().performTouchInput { up() }
        compose.waitForIdle()
    }

    /** The mockups' drop-make rows (drop-make.png): Signal is the one dragged. */
    private val makeRows = listOf(
        pinned("Camera", 0, 0), pinned("Chrome", 1, 0), pinned("YouTube", 2, 0), pinned("Calendar", 3, 0),
        pinned("Weather", 0, 1), pinned("Clock", 1, 1), pinned("Drive", 2, 1), pinned("Files", 3, 1),
        pinned("Gmail", 0, 2), pinned("Maps", 1, 2), pinned("Photos", 2, 2), pinned("Settings", 3, 2),
        pinned("Messages", 0, 3), pinned("Signal", 1, 3), pinned("WhatsApp", 2, 3), pinned("Notes", 3, 3),
    )

    @Test
    fun signalDroppedOnChromesMiddleMakesAFolderOfBothInChromesCell() {
        show(LauncherSettings(), makeRows)
        val chrome = homeItems().first { it.section == Section.App(app("Chrome").key) }
        pickUp(iconOf("Signal"))
        moveFinger(iconOf("Chrome") + Offset(4f, -6f))
        lift()

        assertEquals(1, saves)
        val folder = settings.folderNamed("Folder")
        assertEquals(chrome.copy(section = Section.AppBox(folder.id)), homeItems().first { it.section == Section.AppBox(folder.id) })
        assertEquals(listOf(app("Chrome").key, app("Signal").key), settings.groupOf(folder).apps)
        assertTrue(homeItems().none { it.section == Section.App(app("Signal").key) || it.section == Section.App(app("Chrome").key) })
        // Signal's old cell is empty, nothing else moved.
        assertTrue(homeItems().none { it.column == 6 && it.row == 22 })
        assertEquals(makeRows.filter { it.section != Section.App(app("Signal").key) && it.section != Section.App(app("Chrome").key) }, homeItems().filter { it.section is Section.App })
    }

    @Test
    fun heldNearChromesCellEdgeChromeMovesAsideAndNoFolderIsMade() {
        show(LauncherSettings(), makeRows)
        val boxes = settings.appBoxes
        pickUp(iconOf("Signal"))
        // The top-left unit of Chrome's cell: in its cell, outside its drop tile.
        moveFinger(unitMiddle(6, 4))
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        compose.onAllNodesWithTag(DropCueTag).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        lift()

        assertEquals(boxes, settings.appBoxes)
        assertEquals(GridItem(Section.App(app("Signal").key), 6, 4, 6, 6), homeItems().first { it.section == Section.App(app("Signal").key) })
        val chrome = homeItems().first { it.section == Section.App(app("Chrome").key) }
        assertNotEquals(6 to 4, chrome.column to chrome.row)
    }

    @Test
    fun heldOverChromesMiddleChromeShowsItsCueAndNothingMoves() {
        show(LauncherSettings(), makeRows)
        val others = listOf("Camera", "Chrome", "YouTube", "Calendar", "Weather", "Drive", "Notes")
        val before = others.map(::cellOf)
        pickUp(iconOf("Signal"))
        moveFinger(iconOf("Chrome") + Offset(-10f, 10f))

        val cue = compose.onNodeWithTag(DropCueTag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(cellOf("Chrome").contains(cue.center))
        assertEquals(before, others.map(::cellOf))
        compose.onAllNodesWithTag(DropTargetTag).fetchSemanticsNodes().let { assertEquals(0, it.size) }

        // At the cell's edge the cue goes and Chrome moves aside.
        moveFinger(unitMiddle(6, 4))
        compose.onAllNodesWithTag(DropCueTag, useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        assertNotEquals(before[1], cellOf("Chrome"))
        lift()
    }

    @Test
    fun heldOverItsOwnCellsMiddleSignalDropsByCell() {
        show(LauncherSettings(), makeRows)
        val signal = iconOf("Signal")
        pickUp(signal)
        moveFinger(signal + Offset(30f, 30f))
        compose.onNodeWithTag(DropTargetTag).assertIsDisplayed()
        compose.onAllNodesWithTag(DropRefusedTag).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        lift()

        assertEquals(1, saves)
        assertTrue(settings.appBoxes.none { it.kind is AppBoxKind.Folder })
    }

    @Test
    fun aPinnedShortcutDroppedOnChromesMiddleMakesAFolderOfBoth() {
        show(LauncherSettings(), makeRows.map { if (it.section == Section.App(app("Signal").key)) it.copy(section = docs) else it })
        pickUp(iconOf("Docs"))
        moveFinger(iconOf("Chrome"))
        compose.onNodeWithTag(DropCueTag, useUnmergedTree = true).assertExists()
        lift()

        val folder = settings.folderNamed("Folder")
        val group = settings.groupOf(folder)
        assertEquals(listOf(app("Chrome").key, shortcutMemberKey(docs.key)), group.apps)
        assertEquals(listOf(docs), group.shortcuts)
        assertTrue(homeItems().none { it.section == docs })
        assertEquals(Section.AppBox(folder.id), homeItems().first { it.column == 6 && it.row == 4 }.section)
    }

    @Test
    fun signalHeldOverAPinnedShortcutsMiddleCuesItAndMakesAFolderOfBoth() {
        show(LauncherSettings(), makeRows.map { if (it.section == Section.App(app("WhatsApp").key)) it.copy(section = docs) else it })
        pickUp(iconOf("Signal"))
        moveFinger(iconOf("Docs"))
        val cue = compose.onNodeWithTag(DropCueTag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(cellOf("Docs").contains(cue.center))
        lift()

        val group = settings.groupOf(settings.folderNamed("Folder"))
        assertEquals(listOf(shortcutMemberKey(docs.key), app("Signal").key), group.apps)
        assertEquals(Section.AppBox(settings.folderNamed("Folder").id), homeItems().first { it.column == 12 && it.row == 22 }.section)
    }

    /** Home with Social (own group: Calendar, Camera) and Mine (on Personal) on the first row, and All apps below. */
    private fun showFoldersAndAllApps() {
        val made = LauncherSettings().withFolder("Social", listOf(app("Calendar"), app("Camera")))
        val mine = made.addFolder("Mine", PERSONAL_ID)
        show(
            mine,
            listOf(cell(Section.AppBox(made.folderNamed("Social").id), 0, 0), cell(Section.AppBox(mine.folderNamed("Mine").id), 1, 0), GridItem(ALL_APPS_ITEM, 0, 10, 24, 46)),
        )
    }

    @Test
    fun whatsAppFromAllAppsDroppedOnAnOwnFolderJoinsItsGroupLast() {
        showFoldersAndAllApps()
        val items = homeItems()
        pickUp(iconOf("WhatsApp"))
        moveFinger(iconOf("Social"))
        compose.onNodeWithTag(DropCueTag, useUnmergedTree = true).assertExists()
        compose.onAllNodesWithTag(DropRefusedTag).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        lift()

        assertEquals(1, saves)
        assertEquals(listOf("Calendar", "Camera", "WhatsApp").map { app(it).key }, settings.groupOf(settings.folderNamed("Social")).apps)
        assertEquals(items, homeItems())
    }

    @Test
    fun whatsAppFromAllAppsOnAPersonalFolderIsRefused() {
        showFoldersAndAllApps()
        val before = settings
        pickUp(iconOf("WhatsApp"))
        moveFinger(iconOf("Mine"))
        compose.onNodeWithTag(DropRefusedTag).assertIsDisplayed()
        compose.onAllNodesWithTag(DropCueTag, useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        lift()

        assertEquals(0, saves)
        assertEquals(before, settings)
    }

    @Test
    fun anItemDraggedOutOfAFolderOntoChromesMiddleDropsByCellOnly() {
        val made = LauncherSettings().withFolder("Social", listOf(app("Mum"), app("Meet")))
        show(made, listOf(pinned("Camera", 0, 0), pinned("Chrome", 1, 0), cell(Section.AppBox(made.folderNamed("Social").id), 0, 1)))
        val onChrome = iconOf("Chrome")
        compose.onNodeWithText("Social").performClick()
        compose.onNodeWithTag(FolderPopupTag).assertIsDisplayed()
        val mum = compose.onAllNodesWithTag(FolderPopupTag).onFirst().fetchSemanticsNode().boundsInRoot.let { card ->
            compose.onAllNodes(hasText("Mum")).fetchSemanticsNodes().map { it.boundsInRoot }.first { card.contains(it.center) }
        }
        pickUp(Offset(mum.center.x, mum.top + with(compose.density) { 32.dp.toPx() }))
        moveFinger(onChrome)
        compose.onAllNodesWithTag(DropCueTag, useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        lift()

        // Placed on the cell under it, Chrome pushed aside rather than put in a folder.
        assertEquals(listOf(settings.folderNamed("Social")), settings.appBoxes.filter { it.kind is AppBoxKind.Folder })
        assertTrue(homeItems().any { it.section == Section.App(app("Mum").key) })
        assertTrue(homeItems().any { it.section == Section.App(app("Chrome").key) })
        assertEquals(listOf(app("Meet").key), settings.groupOf(settings.folderNamed("Social")).apps)
    }

    /** Signal held over Chrome's middle on the drop-make mockup's drawer (docs/mockups/folders/drop-make*.png). */
    private fun shootMake(name: String, mode: ThemeMode, wallpaper: Boolean = false) {
        show(LauncherSettings(), makeRows, mode, wallpaper)
        pickUp(iconOf("Signal"))
        // The mockup's 28 dp nudge is the tile's very edge; 24 dp stays inside it.
        moveFinger(iconOf("Chrome") + with(compose.density) { Offset(24.dp.toPx(), 0f) })
        compose.onNodeWithTag(DropCueTag, useUnmergedTree = true).assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/FolderDrop_make_$name.png")
        lift()
    }

    @Test
    fun dropMakeAtTheMockupsFrame() = shootMake("light", ThemeMode.Light)

    @Test
    fun dropMakeAtTheMockupsFrameDark() = shootMake("dark", ThemeMode.Dark)

    @Test
    fun dropMakeAtTheMockupsFrameOnAWallpaper() = shootMake("wallpaper", ThemeMode.Light, wallpaper = true)

    /**
     * Signal held over folder [over] on the drop-into mockup's drawer (docs/mockups/folders/drop-into*.png): Social
     * (2x2), Google (stacked) and Media (one member's icon) between the rows of apps.
     */
    private fun shootInto(name: String, mode: ThemeMode, wallpaper: Boolean = false, over: String = "Social") {
        val social = LauncherSettings().withFolder("Social", listOf("Drive", "Duo", "Instagram", "Mum", "Meet").map(::app))
        val google = social.withFolder("Google", listOf("Maps", "Photos", "Camera").map(::app), FolderIcon.Stacked)
        val media = google.withFolder("Media", listOf(app("Music"), app("YouTube")), FolderIcon.Item(app("Music").key))
        val rows = listOf(
            pinned("Camera", 0, 0), pinned("Chrome", 1, 0), pinned("YouTube", 2, 0), pinned("Calendar", 3, 0),
            cell(Section.AppBox(media.folderNamed("Social").id), 0, 1), cell(Section.AppBox(media.folderNamed("Google").id), 1, 1),
            cell(Section.AppBox(media.folderNamed("Media").id), 2, 1), pinned("Weather", 3, 1),
            pinned("Gmail", 0, 2), pinned("Maps", 1, 2), pinned("Photos", 2, 2), pinned("Settings", 3, 2),
            pinned("Messages", 0, 3), pinned("Signal", 1, 3), pinned("WhatsApp", 2, 3), pinned("Notes", 3, 3),
        )
        show(media, rows, mode, wallpaper)
        pickUp(iconOf("Signal"))
        // Left of the middle, where the mockup holds it right: the held icon, opaque here, would hide the plus badge.
        moveFinger(iconOf(over) + with(compose.density) { Offset(-24.dp.toPx(), 0f) })
        compose.onNodeWithTag(DropCueTag, useUnmergedTree = true).assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/FolderDrop_into_$name.png")
        lift()
    }

    @Test
    fun dropIntoAtTheMockupsFrame() = shootInto("light", ThemeMode.Light)

    @Test
    fun dropIntoAtTheMockupsFrameDark() = shootInto("dark", ThemeMode.Dark)

    @Test
    fun dropIntoAtTheMockupsFrameOnAWallpaper() = shootInto("wallpaper", ThemeMode.Light, wallpaper = true)

    @Test
    fun dropIntoAStackedFolder() = shootInto("stacked", ThemeMode.Light, over = "Google")

    @Test
    fun dropIntoAnItemFolder() = shootInto("item", ThemeMode.Light, over = "Media")
}
