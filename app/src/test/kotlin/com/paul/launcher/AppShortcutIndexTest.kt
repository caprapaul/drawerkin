package com.paul.launcher

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import android.os.UserHandle
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppShortcutIndexTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun sc(pkg: String, id: String, profile: Long? = null) = IndexedShortcut(pkg, id, id, profile, null)

    private class FakeSource(var everything: List<IndexedShortcut>, val perPackage: MutableMap<String, List<IndexedShortcut>> = mutableMapOf()) : ShortcutIndexSource {
        val packageCalls = mutableListOf<String>()
        @Volatile var allCalls = 0
        @Volatile var permitted = true
        @Volatile var gate: CountDownLatch? = null
        @Volatile var entered = CountDownLatch(0)

        override fun all(): List<IndexedShortcut> {
            allCalls++
            val snapshot = everything
            entered.countDown()
            gate?.await(10, TimeUnit.SECONDS)
            return snapshot
        }

        override fun ofPackage(packageName: String, user: UserHandle): List<IndexedShortcut> {
            synchronized(packageCalls) { packageCalls += packageName }
            return perPackage[packageName].orEmpty()
        }

        override fun hasPermission() = permitted
    }

    private val original = shortcutIndexSource
    private var loaded: LoadedApps? = null

    @Before
    fun setUp() {
        shadowOf(ApplicationProvider.getApplicationContext<Context>().getSystemService(LauncherApps::class.java)).setHasShortcutHostPermission(true)
    }

    @After
    fun tearDown() {
        shortcutIndexSource = original
    }

    private fun show(source: FakeSource) {
        shortcutIndexSource = { source }
        compose.setContent { loaded = rememberLoadedApps() }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition()) {
            compose.waitForIdle()
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            Thread.sleep(10)
        }
    }

    private fun changed(pkg: String) {
        // The shadow calls every registered callback's onShortcutsChanged.
        val launcherApps = compose.activity.getSystemService(LauncherApps::class.java)
        shadowOf(launcherApps).addDynamicShortcut(ShortcutInfo.Builder(compose.activity, "x").setShortLabel("x").setIntent(android.content.Intent("a")).build())
    }

    @Test
    fun withPackageReplacesOnlyThatPackagesEntriesOfThatProfile() {
        val index = listOf(sc("a", "1"), sc("a", "2"), sc("a", "w", profile = 10L), sc("b", "1"))
        val replaced = index.withPackage("a", null, listOf(sc("a", "3")))
        assertEquals(setOf(sc("a", "3"), sc("a", "w", 10L), sc("b", "1")), replaced.toSet())
        assertEquals(3, replaced.size)
    }

    @Test
    fun withPackageAddsANewPackageAndAnEmptyFreshRemoves() {
        val index = listOf(sc("a", "1"), sc("b", "1"))
        assertEquals(setOf(sc("a", "1"), sc("b", "1"), sc("c", "1")), index.withPackage("c", null, listOf(sc("c", "1"))).toSet())
        assertEquals(listOf(sc("b", "1")), index.withPackage("a", null, emptyList()))
    }

    @Test
    fun theLoadedAppsExposeTheSourcesEntries() {
        val source = FakeSource(listOf(sc("a", "1"), sc("b", "2")))
        show(source)
        waitFor("index") { loaded?.shortcuts?.size == 2 }
        assertEquals(listOf(sc("a", "1"), sc("b", "2")), loaded!!.shortcuts)
    }

    @Test
    fun aShortcutChangeReadsOnlyThatPackage() {
        val source = FakeSource(listOf(sc("a", "1"), sc("b", "1")))
        show(source)
        waitFor("index") { loaded?.shortcuts?.size == 2 }
        val shortcutPackage = compose.activity.packageName
        source.perPackage[shortcutPackage] = listOf(sc(shortcutPackage, "new"))
        changed(shortcutPackage)
        waitFor("update") { loaded!!.shortcuts.contains(sc(shortcutPackage, "new")) }
        assertEquals(listOf(shortcutPackage), synchronized(source.packageCalls) { source.packageCalls.toList() })
        assertEquals(setOf(sc("a", "1"), sc("b", "1"), sc(shortcutPackage, "new")), loaded!!.shortcuts.toSet())
        assertEquals(1, source.allCalls)
    }

    @Test
    fun aPackageChangeBuildsEverythingAgain() {
        val source = FakeSource(listOf(sc("a", "1")))
        show(source)
        waitFor("index") { loaded?.shortcuts?.size == 1 }
        source.everything = listOf(sc("a", "1"), sc("b", "1"))
        val launcherApps = compose.activity.getSystemService(LauncherApps::class.java)
        shadowOf(launcherApps).let { shadow ->
            val callbacks = ShadowCallbacks.of(shadow)
            callbacks.forEach { it.onPackageAdded("b", Process.myUserHandle()) }
        }
        waitFor("rebuild") { loaded!!.shortcuts.size == 2 }
        assertEquals(2, source.allCalls)
    }

    @Test
    fun aPackageUpdateIsNotLostUnderABuildThatStartedBefore() {
        val source = FakeSource(listOf(sc("a", "old")))
        source.gate = CountDownLatch(1)
        source.entered = CountDownLatch(1)
        show(source)
        assertTrue(source.entered.await(10, TimeUnit.SECONDS))
        val pkg = compose.activity.packageName
        source.perPackage[pkg] = listOf(sc(pkg, "fresh"))
        changed(pkg)
        // The callback reaches the main thread; give an update that isn't held back by the build time to run.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        Thread.sleep(300)
        source.gate!!.countDown()
        waitFor("update applied") { loaded!!.shortcuts.contains(sc(pkg, "fresh")) }
        assertEquals(setOf(sc("a", "old"), sc(pkg, "fresh")), loaded!!.shortcuts.toSet())
    }

    @Test
    fun aDeniedBuildRunsAgainOnResume() {
        val source = FakeSource(listOf(sc("a", "1")))
        source.permitted = false
        show(source)
        waitFor("first build") { source.allCalls == 0 && loaded != null }
        Thread.sleep(200)
        assertEquals(emptyList<IndexedShortcut>(), loaded!!.shortcuts)
        source.permitted = true
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitFor("index after resume") { loaded!!.shortcuts.size == 1 }
    }

    @Test
    fun theRealSourceIsEmptyWithoutTheShortcutPermission() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.getSystemService(LauncherApps::class.java)).setHasShortcutHostPermission(false)
        val source = LauncherShortcutIndexSource(context)
        assertEquals(emptyList<IndexedShortcut>(), source.all())
        assertEquals(emptyList<IndexedShortcut>(), source.ofPackage(context.packageName, Process.myUserHandle()))
    }
}

private object ShadowCallbacks {
    /** The callbacks registered on the shadowed LauncherApps, through its private list. */
    fun of(shadow: org.robolectric.shadows.ShadowLauncherApps): List<LauncherApps.Callback> {
        val field = org.robolectric.shadows.ShadowLauncherApps::class.java.getDeclaredField("callbacks").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        return (field.get(null) as List<android.util.Pair<LauncherApps.Callback, android.os.Handler>>).map { it.first }
    }
}
