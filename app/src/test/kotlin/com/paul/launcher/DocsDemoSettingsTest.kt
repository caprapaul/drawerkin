package com.paul.launcher

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The docs screenshots' demo layout (scripts/docs-demo-settings.json) still reads as the current settings format. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DocsDemoSettingsTest {
    // Gradle runs unit tests in app/.
    private val json = File("../scripts/docs-demo-settings.json").readText()

    @Test
    fun fixtureIsTheCurrentVersionAndParses() {
        assertEquals(SETTINGS_VERSION, settingsVersion(json))
        assertNotNull(parseSettingsOrNull(json))
    }

    @Test
    fun homeHoldsAnAppBoxAndAFolderOfTwoOrMoreApps() {
        val settings = parseSettings(json)
        val boxes = settings.drawers.first { it.id == HOME_ID }.items
            .mapNotNull { (it.section as? Section.AppBox)?.let { s -> settings.appBox(s.boxId) } }
        val appsOf = { groupId: String? -> settings.groups.firstOrNull { it.id == groupId }?.apps.orEmpty() }

        val boxApps = boxes.mapNotNull { (it.kind as? AppBoxKind.FreeGrid)?.groupId }.map(appsOf)
        val folderApps = boxes.mapNotNull { (it.kind as? AppBoxKind.Folder)?.groupId }.map(appsOf)
        assertTrue("Home needs an app box of 2+ apps, got $boxApps", boxApps.any { it.size >= 2 })
        assertTrue("Home needs a folder of 2+ apps, got $folderApps", folderApps.any { it.size >= 2 })
    }
}
