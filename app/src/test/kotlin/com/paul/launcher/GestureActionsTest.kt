package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureActionsTest {
    /** Stands in for StatusBarManager: records which of its methods ran. */
    class FakeStatusBar {
        val calls = mutableListOf<String>()

        fun expandNotificationsPanel() {
            calls += "notifications"
        }

        fun expandSettingsPanel() {
            calls += "settings"
        }
    }

    class Denied {
        fun expandNotificationsPanel(): Unit = throw SecurityException("no EXPAND_STATUS_BAR")
    }

    @Test
    fun notificationsExpandTheNotificationsPanel() {
        val bar = FakeStatusBar()
        assertTrue(expandShade(bar, quickSettings = false))
        assertEquals(listOf("notifications"), bar.calls)
    }

    @Test
    fun quickSettingsExpandTheSettingsPanel() {
        val bar = FakeStatusBar()
        assertTrue(expandShade(bar, quickSettings = true))
        assertEquals(listOf("settings"), bar.calls)
    }

    @Test
    fun noServiceIsFalse() {
        assertFalse(expandShade(null, quickSettings = false))
    }

    @Test
    fun noSuchMethodIsFalse() {
        assertFalse(expandShade(Any(), quickSettings = false))
        // Denied has the notifications method only.
        assertFalse(expandShade(Denied(), quickSettings = true))
    }

    @Test
    fun aThrowingCallIsFalse() {
        assertFalse(expandShade(Denied(), quickSettings = false))
    }
}
