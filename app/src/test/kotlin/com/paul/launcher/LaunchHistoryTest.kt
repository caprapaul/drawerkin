package com.paul.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LaunchHistoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val history = LaunchHistory.from(context)
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    @Test
    fun recordThenReadGivesLastUsedAndOpens() {
        history.record("a/A", now - 2 * day)
        history.record("a/A", now - day)
        history.record("b/B", now)

        val read = history.read(now)
        assertEquals(mapOf("a/A" to now - day, "b/B" to now), read.lastUsed)
        assertEquals(mapOf("a/A" to 2, "b/B" to 1), read.opens)
    }

    @Test
    fun nothingReadsFromAnEmptyHistory() {
        assertEquals(AppHistory.EMPTY, history.read(now))
    }

    @Test
    fun opensOlderThanThirtyDaysDontCountButLastUsedStays() {
        history.record("a/A", now - 40 * day)
        history.record("a/A", now - 31 * day)
        history.record("b/B", now - 29 * day)

        val read = history.read(now)
        assertEquals(mapOf("a/A" to now - 31 * day, "b/B" to now - 29 * day), read.lastUsed)
        assertEquals(mapOf("b/B" to 1), read.opens)
    }

    @Test
    fun oldOpensAreDroppedWhenWriting() {
        history.record("a/A", now - 40 * day)
        history.record("a/A", now)
        val stored = context.getSharedPreferences(LaunchHistory.PREFS_NAME, Context.MODE_PRIVATE).getString("opens:a/A", null)
        assertEquals("$now", stored)
    }

    @Test
    fun opensAgeOutAsTimeGoesOn() {
        history.record("a/A", now)
        assertEquals(1, history.read(now + 30 * day).opens["a/A"])
        assertEquals(null, history.read(now + 30 * day + 1).opens["a/A"])
        assertEquals(now, history.read(now + 30 * day + 1).lastUsed["a/A"])
    }

    @Test
    fun atMostTwoHundredOpensAreKeptPerApp() {
        repeat(250) { history.record("a/A", now - 250 + it) }
        history.record("b/B", now)

        val read = history.read(now)
        assertEquals(200, read.opens["a/A"])
        assertEquals(1, read.opens["b/B"])
        assertEquals(now - 1, read.lastUsed["a/A"])
        // The oldest are the ones dropped.
        val stored = context.getSharedPreferences(LaunchHistory.PREFS_NAME, Context.MODE_PRIVATE).getString("opens:a/A", "")!!
        assertEquals(now - 200, stored.split(',').first().toLong())
    }

    @Test
    fun pruneForgetsAppsNotInTheKeys() {
        history.record("a/A", now)
        history.record("b/B", now)
        history.record("c/C@10", now)

        history.prune(setOf("a/A", "c/C@10"))

        val read = history.read(now)
        assertEquals(setOf("a/A", "c/C@10"), read.lastUsed.keys)
        assertEquals(setOf("a/A", "c/C@10"), read.opens.keys)
        val prefs = context.getSharedPreferences(LaunchHistory.PREFS_NAME, Context.MODE_PRIVATE)
        assertTrue(prefs.all.keys.none { it.endsWith("b/B") })
    }

    @Test
    fun nothingIsWrittenToTheSettingsPrefsAndTheExportHasNoHistory() {
        val settingsPrefs = context.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
        val before = settingsPrefs.all
        history.record("a/A", now)

        assertEquals(before, settingsPrefs.all)
        assertFalse(context.getSharedPreferences(LaunchHistory.PREFS_NAME, Context.MODE_PRIVATE).all.isEmpty())
        assertEquals("launcher", SettingsStore.PREFS_NAME)
        assertEquals("launch_history", LaunchHistory.PREFS_NAME)
        val export = exportSettings(LauncherSettings()) { null }
        assertFalse(export.contains("a/A"))
        assertFalse(export.contains("last:"))
        assertFalse(export.contains("opens:"))
    }
}
