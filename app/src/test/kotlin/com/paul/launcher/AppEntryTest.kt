package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppEntryTest {
    private fun app(label: String, pkg: String) = AppEntry(label, pkg, "$pkg.Main")

    @Test
    fun sortsByLabelIgnoringCase() {
        val result = visibleApps(listOf(app("zeta", "a"), app("Alpha", "b"), app("beta", "c"), app("Gamma", "d")), "self", "self.Main")
        assertEquals(listOf("Alpha", "beta", "Gamma", "zeta"), result.map { it.label })
    }

    @Test
    fun excludesSelf() {
        val result = visibleApps(listOf(app("Home", "self"), app("Mail", "mail")), "self", "self.Main")
        assertEquals(listOf("mail"), result.map { it.packageName })
    }

    @Test
    fun dropsOnlyTheHomeActivityOfTheLauncher() {
        val home = AppEntry("Launcher", "com.paul.launcher", "com.paul.launcher.MainActivity")
        val settings = AppEntry("Launcher settings", "com.paul.launcher", "com.paul.launcher.SettingsActivity")
        val result = visibleApps(listOf(home, app("Mail", "mail"), settings), "com.paul.launcher", "com.paul.launcher.MainActivity")
        assertEquals(listOf(settings.key, "mail/mail.Main"), result.map { it.key })
    }

    private val camApps = listOf(app("Camera", "cam"), app("Maps", "maps"), app("WebCam", "web"))

    @Test
    fun filterMatchesAnywhereIgnoringCase() {
        assertEquals(listOf("Camera", "WebCam"), filterApps(camApps, "cam").map { it.label })
        assertEquals(listOf("Camera", "WebCam"), filterApps(camApps, "CAM").map { it.label })
    }

    @Test
    fun filterBlankQueryReturnsAll() {
        assertEquals(camApps, filterApps(camApps, ""))
        assertEquals(camApps, filterApps(camApps, "  "))
    }

    @Test
    fun filterTrimsQuery() {
        assertEquals(listOf("Camera", "WebCam"), filterApps(camApps, " cam ").map { it.label })
    }

    @Test
    fun filterPutsTheBetterMatchFirst() {
        val apps = listOf(app("WebCam", "web"), app("Camera", "cam"))
        assertEquals(listOf("Camera", "WebCam"), filterApps(apps, "cam").map { it.label })
    }

    @Test
    fun pinnedAppsInPinOrder() {
        val result = pinnedApps(camApps, listOf(camApps[2].key, camApps[0].key))
        assertEquals(listOf("WebCam", "Camera"), result.map { it.label })
    }

    @Test
    fun pinnedAppsSkipsMissingKeys() {
        val result = pinnedApps(camApps, listOf("gone/gone.Main", camApps[1].key))
        assertEquals(listOf("Maps"), result.map { it.label })
    }

    @Test
    fun keyIsPackageSlashClass() {
        assertEquals("a.b/a.b.Main", app("X", "a.b").key)
    }

    @Test
    fun workKeyHasSerialSuffix() {
        assertEquals("a.b/a.b.Main@10", app("X", "a.b").copy(profile = 10).key)
        assertFalse(app("X", "a.b").work)
        assertTrue(app("X", "a.b").copy(profile = 10).work)
    }

    @Test
    fun parseAppKeySplitsPersonalAndWorkKeys() {
        assertEquals(AppKey("a.b", "a.b.Main", null), parseAppKey("a.b/a.b.Main"))
        assertEquals(AppKey("a.b", "a.b.Main", 10), parseAppKey("a.b/a.b.Main@10"))
        val work = app("X", "a.b").copy(profile = 10)
        assertEquals(AppKey(work.packageName, work.className, 10), parseAppKey(work.key))
    }

    @Test
    fun personalBeforeWorkWithSameLabelAndSelfDropped() {
        val personal = app("Chrome", "chrome")
        val work = personal.copy(profile = 10)
        val result = visibleApps(listOf(work, app("Home", "self"), app("Zoom", "zoom").copy(profile = 10), personal, app("Alpha", "alpha")), "self", "self.Main")
        assertEquals(listOf(app("Alpha", "alpha"), personal, work, app("Zoom", "zoom").copy(profile = 10)), result)
    }

    @Test
    fun aPrivateAppIsNotWorkAndKeysItsSerial() {
        val bank = AppEntry("Bank", "bank", "bank.Main", profile = 12L, privateSpace = true)
        assertFalse(bank.work)
        assertEquals("bank/bank.Main@12", bank.key)
        assertEquals(AppKey("bank", "bank.Main", 12L), parseAppKey(bank.key))
        assertTrue(AppEntry("Bank", "bank", "bank.Main", profile = 11L).work)
    }
}
