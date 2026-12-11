package com.paul.launcher

import android.app.Application
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.paul.launcher.ui.theme.LauncherTheme
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AppMenuTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun d(id: String, manifest: Boolean, rank: Int, enabled: Boolean = true) = ShortcutDescriptor(id, id, manifest, rank, enabled)

    @Test
    fun menuShortcutsDropsDisabled() {
        assertEquals(listOf("a"), menuShortcuts(listOf(d("a", true, 0), d("b", true, 1, enabled = false))).map { it.id })
    }

    @Test
    fun menuShortcutsPutsManifestBeforeDynamic() {
        assertEquals(listOf("m", "x"), menuShortcuts(listOf(d("x", false, 0), d("m", true, 5))).map { it.id })
    }

    @Test
    fun menuShortcutsOrdersEachByRank() {
        val all = listOf(d("d2", false, 2), d("m1", true, 1), d("d1", false, 1), d("m0", true, 0))
        assertEquals(listOf("m0", "m1", "d1", "d2"), menuShortcuts(all).map { it.id })
    }

    @Test
    fun menuShortcutsKeepsFourOfSix() {
        val all = (0 until 6).map { d("s$it", false, it) }
        assertEquals(listOf("s0", "s1", "s2", "s3"), menuShortcuts(all).map { it.id })
    }

    private class FakeSystem(var extras: AppMenuExtras) : AppSystem {
        val started = mutableListOf<String>()
        val infos = mutableListOf<AppEntry>()
        val uninstalls = mutableListOf<AppEntry>()
        @Volatile var loaded = false
        override fun menuExtras(app: AppEntry): AppMenuExtras { loaded = true; return extras }
        override fun startShortcut(app: AppEntry, shortcut: AppShortcut) { started += shortcut.id }
        override fun openAppInfo(app: AppEntry) { infos += app }
        override fun uninstall(app: AppEntry) { uninstalls += app }
    }

    private val maps = AppEntry("Maps", "maps", "maps.Main")
    private val twoShortcuts = AppMenuExtras(listOf(AppShortcut("home", "Navigate home", null), AppShortcut("saved", "Saved", null)), true)

    private fun show(system: AppSystem?) {
        compose.setContent {
            LauncherTheme {
                CompositionLocalProvider(LocalAppSystem provides system) {
                    AppCell(maps, { listOf(AppMenuAction("Add to…") {}) }, 48, true, false, onClick = {})
                }
            }
        }
        compose.onNodeWithText("Maps").performTouchInput { longClick() }
    }

    private fun top(text: String) = compose.onNodeWithText(text).getBoundsInRoot().top

    @Test
    fun menuListsShortcutsThenDrawerEntriesThenAppInfoAndUninstall() {
        show(FakeSystem(twoShortcuts))
        compose.waitUntil(5000) { compose.onAllNodes(hasText("Navigate home")).fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithTag(MenuDividerTag).assertExists()
        assertTrue(top("Navigate home") < top("Saved"))
        assertTrue(top("Saved") < top("Add to…"))
        assertTrue(top("Add to…") < top("App info"))
        assertTrue(top("App info") < top("Uninstall"))
    }

    @Test
    fun tappingAShortcutStartsIt() {
        val system = FakeSystem(twoShortcuts)
        show(system)
        compose.waitUntil(5000) { compose.onAllNodes(hasText("Navigate home")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Navigate home").performClick()
        compose.waitUntil(5000) { system.started.isNotEmpty() }

        assertEquals(listOf("home"), system.started)
        compose.onNodeWithText("Saved").assertDoesNotExist()
    }

    @Test
    fun appInfoOpensTheAppDetails() {
        val system = FakeSystem(AppMenuExtras(emptyList(), true))
        show(system)
        compose.onNodeWithText("App info").performClick()
        compose.waitUntil(5000) { system.infos.isNotEmpty() }

        assertEquals(listOf(maps), system.infos)
    }

    @Test
    fun cannotUninstallLeavesUninstallOut() {
        show(FakeSystem(AppMenuExtras(emptyList(), false)))
        compose.waitUntil(5000) { compose.onAllNodes(hasText("Uninstall")).fetchSemanticsNodes().isEmpty() }

        compose.onNodeWithText("App info").assertExists()
        compose.onNodeWithText("Uninstall").assertDoesNotExist()
    }

    @Test
    fun noShortcutsNoDivider() {
        val system = FakeSystem(AppMenuExtras(emptyList(), true))
        show(system)

        compose.waitUntil(5000) { system.loaded }
        compose.waitForIdle()
        compose.onNodeWithText("Add to…").assertExists()
        compose.onAllNodesWithTag(MenuDividerTag).assertCountEquals(0)
    }

    @Test
    fun withoutASystemTheMenuHasOnlyTheDrawerEntries() {
        show(null)

        compose.onNodeWithText("Add to…").assertExists()
        compose.onNodeWithText("App info").assertDoesNotExist()
        compose.onNodeWithText("Uninstall").assertDoesNotExist()
    }

    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun addShortcut(): LauncherApps {
        val launcherApps = context.getSystemService(LauncherApps::class.java)
        val info = android.content.pm.ShortcutInfo.Builder(context, "home")
            .setShortLabel("Navigate home").setActivity(android.content.ComponentName("maps", "maps.Main")).setIntent(Intent(Intent.ACTION_VIEW)).build()
        shadowOf(launcherApps).addDynamicShortcut(info)
        return launcherApps
    }

    @Test
    fun withoutShortcutHostPermissionThereAreNoShortcuts() {
        shadowOf(addShortcut()).setHasShortcutHostPermission(false)

        assertEquals(emptyList<AppShortcut>(), LauncherAppSystem(context).menuExtras(maps).shortcuts)
    }

    @Test
    fun uninstallStartsADeleteIntentForThePackage() {
        LauncherAppSystem(context).uninstall(maps)

        val intent = shadowOf(context).nextStartedActivity
        assertEquals(Intent.ACTION_DELETE, intent.action)
        assertEquals("package:maps", intent.data.toString())
        assertEquals(Process.myUserHandle(), intent.getParcelableExtra(Intent.EXTRA_USER, android.os.UserHandle::class.java))
    }

    @Test
    fun aGoneProfileDoesNothing() {
        val system = LauncherAppSystem(context)
        val gone = maps.copy(profile = 999)

        assertEquals(AppMenuExtras(emptyList(), false), system.menuExtras(gone))
        system.uninstall(gone)
        assertFalse(shadowOf(context).nextStartedActivity != null)
    }

    @Test
    fun theLauncherItselfCannotBeUninstalled() {
        val self = "com.paul.launcher"
        assertFalse(mayUninstall(AppEntry("Launcher settings", self, "$self.SettingsActivity"), self))
        assertTrue(mayUninstall(AppEntry("Maps", "maps", "maps.Main"), self))
    }
}
