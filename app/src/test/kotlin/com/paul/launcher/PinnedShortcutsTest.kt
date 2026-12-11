package com.paul.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLauncherApps

/** What [RecordingLauncherApps] answers and what it was asked. */
internal object ShortcutCalls {
    val queries = mutableListOf<LauncherApps.ShortcutQuery>()
    val pins = mutableListOf<Triple<String, List<String>, UserHandle>>()
    val starts = mutableListOf<Pair<String, String>>()
    var pinned = listOf<ShortcutInfo>()
    var startFails: RuntimeException? = null
    var icon: Drawable? = null

    fun reset() {
        queries.clear()
        pins.clear()
        starts.clear()
        pinned = emptyList()
        startFails = null
        icon = null
    }
}

/** [ShadowLauncherApps] whose shortcut calls are recorded, answering from [ShortcutCalls]. */
@Implements(LauncherApps::class)
class RecordingLauncherApps : ShadowLauncherApps() {
    @Implementation
    override fun getShortcuts(query: LauncherApps.ShortcutQuery, user: UserHandle): List<ShortcutInfo> {
        ShortcutCalls.queries += query
        return ShortcutCalls.pinned
    }

    @Implementation
    fun getShortcutIconDrawable(shortcut: ShortcutInfo, density: Int): Drawable? = ShortcutCalls.icon

    @Implementation
    override fun pinShortcuts(packageName: String, shortcutIds: List<String>, user: UserHandle) {
        ShortcutCalls.pins += Triple(packageName, shortcutIds, user)
    }

    @Implementation
    override fun startShortcut(packageName: String, shortcutId: String, sourceBounds: Rect?, startActivityOptions: Bundle?, user: UserHandle) {
        ShortcutCalls.starts += packageName to shortcutId
        ShortcutCalls.startFails?.let { throw it }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], shadows = [RecordingLauncherApps::class])
class PinnedShortcutsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val system = LauncherShortcutSystem(context)
    private val docs = Section.Shortcut("com.example.docs", "doc-1", "Docs")

    private fun hostPermission(granted: Boolean) =
        shadowOf(context.getSystemService(LauncherApps::class.java)).setHasShortcutHostPermission(granted)

    @After
    fun reset() = ShortcutCalls.reset()

    @Test
    fun withoutHostPermissionLoadIsNotEnabledAndSyncCallsNothing() {
        hostPermission(false)

        val look = system.load(docs, 48, themed = false)
        assertFalse(look.enabled)
        assertEquals(null, look.icon)

        system.syncPins(setOf(docs.key))
        assertEquals(0, ShortcutCalls.queries.size)
        assertEquals(0, ShortcutCalls.pins.size)
    }

    @Test
    fun startIsFalseWhenStartShortcutThrows() {
        hostPermission(true)
        for (e in listOf(ActivityNotFoundException(), SecurityException(), IllegalStateException())) {
            ShortcutCalls.startFails = e
            assertFalse("${e::class.simpleName}", system.start(docs))
        }
        ShortcutCalls.startFails = null
        assertTrue(system.start(docs))
        assertEquals(List(4) { "com.example.docs" to "doc-1" }, ShortcutCalls.starts)
    }

    private fun shortcutPixels(icon: Drawable): android.graphics.Bitmap {
        hostPermission(true)
        ShortcutCalls.pinned = listOf(info(docs.packageName, docs.shortcutId))
        ShortcutCalls.icon = icon
        val look = LauncherShortcutSystem(context, 0, 0, Color.MAGENTA).load(docs, 96, themed = false)
        return look.icon!!.asAndroidBitmap()
    }

    @Test
    fun legacyShortcutIconIsWrappedOnTheBackground() {
        val bmp = shortcutPixels(ColorDrawable(Color.GREEN))
        assertEquals(Color.GREEN, bmp.getPixel(48, 48))
        assertEquals(Color.MAGENTA, bmp.getPixel(8, 48))
        assertEquals(Color.TRANSPARENT, bmp.getPixel(0, 0))
    }

    @Test
    fun adaptiveShortcutIconIsUnchanged() {
        val bmp = shortcutPixels(AdaptiveIconDrawable(ColorDrawable(Color.GREEN), ColorDrawable(Color.GREEN)))
        assertEquals(Color.GREEN, bmp.getPixel(48, 48))
        for (x in 0 until bmp.width) for (y in 0 until bmp.height) assertTrue("($x, $y)", bmp.getPixel(x, y) != Color.MAGENTA)
    }

    /** A shortcut [id] of [packageName], as the system lists it. */
    private fun info(packageName: String, id: String): ShortcutInfo {
        val app = object : ContextWrapper(context) {
            override fun getPackageName() = packageName
        }
        return ShortcutInfo.Builder(app, id).setShortLabel(id).build()
    }

    @Test
    fun syncPinsWhatIsHeldAndUnpinsTheRest() {
        hostPermission(true)
        ShortcutCalls.pinned = listOf(info("docs", "a"), info("docs", "b"), info("maps", "home"), info("chat", "ann"))
        val held = setOf(
            ShortcutKey("docs", "a", null),
            ShortcutKey("chat", "ann", null),
            // Another profile's shortcut doesn't count for this one.
            ShortcutKey("maps", "home", 11L),
        )

        system.syncPins(held)

        val me = Process.myUserHandle()
        assertEquals(setOf(Triple("docs", listOf("a"), me), Triple("maps", emptyList<String>(), me)), ShortcutCalls.pins.toSet())
        assertEquals(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED, shadowQueryFlags(ShortcutCalls.queries.single()))
    }

    private fun shadowQueryFlags(query: LauncherApps.ShortcutQuery): Int =
        LauncherApps.ShortcutQuery::class.java.getDeclaredField("mQueryFlags").apply { isAccessible = true }.getInt(query)

    @Test
    fun pinChangesGiveARemovedIdsPackageTheRest() {
        assertEquals(mapOf("docs" to listOf("a", "c")), pinChanges(mapOf("docs" to setOf("a", "b", "c")), mapOf("docs" to setOf("c", "a"))))
    }

    @Test
    fun pinChangesUnpinAllOfAPackageWithNoneHeld() {
        assertEquals(mapOf("maps" to emptyList<String>()), pinChanges(mapOf("maps" to setOf("home")), emptyMap()))
    }

    @Test
    fun pinChangesLeaveAnUnchangedPackageAlone() {
        val same = mapOf("docs" to setOf("a", "b"))
        assertEquals(emptyMap<String, List<String>>(), pinChanges(same, mapOf("docs" to setOf("b", "a"))))
        // A held shortcut the system lost is pinned again.
        assertEquals(mapOf("chat" to listOf("ann")), pinChanges(same, same + ("chat" to setOf("ann"))))
    }

    @Test
    fun pinSyncRunsOnlyWhenTheHeldSetChanged() {
        val synced = mutableListOf<Set<ShortcutKey>>()
        val ran = mutableListOf<() -> Unit>()
        val fake = object : ShortcutSystem {
            override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean) = ShortcutLook(null, true, null)
            override fun start(shortcut: Section.Shortcut) = true
            override fun syncPins(held: Set<ShortcutKey>) { synced += held }
        }
        val sync = PinSync(fake) { ran += it }

        sync.sync(setOf(docs.key))
        sync.sync(setOf(docs.key))
        // Handed to the background, not run in place.
        assertEquals(emptyList<Set<ShortcutKey>>(), synced)
        sync.sync(emptySet())
        ran.forEach { it() }
        assertEquals(listOf(setOf(docs.key), emptySet()), synced)
    }

    @Test
    fun savedSettingsAreReadableUnlessUnreadableOrNewer() {
        assertTrue(savedSettingsReadable(null))
        assertTrue(savedSettingsReadable(LauncherSettings().addShortcut(HOME_ID, docs)!!.toJson()))
        assertFalse(savedSettingsReadable("{not json"))
        assertFalse(savedSettingsReadable("{\"v\": ${SETTINGS_VERSION + 1}, \"drawers\": []}"))
        assertFalse(savedSettingsReadable("{\"v\": 4, \"drawers\": 7}"))
    }
}
