package com.paul.launcher

import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.github.takahirom.roborazzi.captureRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class BackupPageTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val temp = TemporaryFolder()

    private val settings = LauncherSettings().let { s ->
        s.copy(drawers = s.drawers.map { d -> if (d.id == HOME_ID) d.copy(items = d.items + GridItem(Section.Widget(7), 0, 0, 2, 2)) else d })
    }
    private val changes = mutableListOf<LauncherSettings>()
    private var onExported: (Uri?) -> Unit = {}
    private var onImported: (Uri?) -> Unit = {}
    private val asked = mutableListOf<String>()

    private fun show(shown: LauncherSettings = settings) {
        compose.setContent {
            LauncherTheme {
                BackupPage(
                    shown,
                    { changes += it },
                    onBack = {},
                    pickers = { exported, imported ->
                        onExported = exported
                        onImported = imported
                        BackupPickers({ asked += it }, {})
                    },
                )
            }
        }
    }

    private fun file(text: String): Uri = Uri.fromFile(temp.newFile().also { it.writeText(text) })

    private fun toast(expected: String) {
        until { ShadowToast.getTextOfLatestToast() == expected }
    }

    /** Waits for the IO work, letting the main looper run what it posts meanwhile. */
    private fun until(condition: () -> Boolean) {
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
    }

    private fun waitForDialog() = until { compose.onAllNodesWithText("Replace your layout?").fetchSemanticsNodes().isNotEmpty() }

    private fun importFile(text: String) {
        show()
        val uri = file(text)
        compose.runOnUiThread { onImported(uri) }
    }

    @Test
    fun exportAsksForTodaysFileNameAndWritesTheSettings() {
        show()
        compose.onNodeWithText("Export settings").performClick()
        assertEquals(listOf("drawerkin-settings-${LocalDate.now()}.json"), asked)

        val target = temp.newFile()
        compose.runOnUiThread { onExported(Uri.fromFile(target)) }
        toast("Settings exported")
        assertEquals(exportSettings(settings) { null }, target.readText())
    }

    @Test
    fun exportToAnUnopenableUriSaysSo() {
        show()
        compose.runOnUiThread { onExported(Uri.fromFile(File(temp.root, "missing/dir/file.json"))) }
        toast("Couldn't save the file")
    }

    @Test
    fun cancelledExportDoesNothing() {
        show()
        compose.runOnUiThread { onExported(null) }
        compose.waitForIdle()
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun importOfAnExportedFileAsksThenReplaces() {
        importFile(exportSettings(settings) { null })
        waitForDialog()
        compose.onNodeWithText("1 widget can't come back: it shows as unavailable, add it again.").assertExists()
        assertEquals(emptyList<LauncherSettings>(), changes)

        compose.onNodeWithText("Replace").performClick()
        toast("Settings imported")
        assertEquals(1, changes.size)
        val widgets = changes.single().drawers.flatMap { it.items }.map { it.section }.filterIsInstance<Section.Widget>()
        assertEquals(listOf(Section.Widget(-1)), widgets)
    }

    @Test
    fun cancellingTheImportChangesNothing() {
        importFile(exportSettings(settings) { null })
        waitForDialog()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertEquals(emptyList<LauncherSettings>(), changes)
        compose.onNodeWithText("Replace your layout?").assertDoesNotExist()
    }

    @Test
    fun aFileThatIsNotSettingsIsRefused() {
        importFile("hello")
        toast("This file isn't launcher settings")
        assertEquals(emptyList<LauncherSettings>(), changes)
    }

    @Test
    fun aNewerFileIsRefused() {
        importFile("""{"v": 99, "drawers": []}""")
        toast("This file is from a newer version of the launcher")
        assertEquals(emptyList<LauncherSettings>(), changes)
    }

    @Test
    fun aFileOverOneMegabyteIsNotSettings() {
        importFile(exportSettings(settings) { null } + " ".repeat(1_000_001))
        toast("This file isn't launcher settings")
    }

    @Test
    fun anUnreadableFileSaysSo() {
        show()
        compose.runOnUiThread { onImported(Uri.fromFile(File(temp.root, "gone.json"))) }
        toast("Couldn't read the file")
        assertEquals(emptyList<LauncherSettings>(), changes)
    }

    @Test
    fun backupRowsAreOneGroupTwoDpApart() {
        show()
        val export = compose.onNodeWithText("Export settings").getBoundsInRoot()
        val import = compose.onNodeWithText("Import settings").getBoundsInRoot()

        assertEquals(2.dp.value, (import.top - export.bottom).value, 0.1f)
        assertEquals(export.left, import.left)
        assertEquals(export.right, import.right)
    }

    @Test
    fun backupRowsAreAtLeast72dpTall() {
        show()

        listOf("Export settings", "Import settings").forEach {
            val height = compose.onNodeWithText(it).getBoundsInRoot().height
            assertTrue("$it is $height tall", height >= 72.dp)
        }
    }

    @Test
    fun backupPageScreenshot() {
        show()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/BackupPage.png")
    }
}
