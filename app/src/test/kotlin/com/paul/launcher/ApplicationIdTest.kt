package com.paul.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ApplicationIdTest {
    private val applicationId = "io.github.caprapaul.drawerkin"

    @Test
    fun activityLivesInApplicationPackage() {
        assertEquals("com.paul.launcher", MainActivity::class.java.packageName)
    }

    @Test
    fun applicationIdIsDrawerkin() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(applicationId, context.packageName)
    }

    @Test
    fun scriptsInstallTheApplicationId() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (name in listOf("emulator.sh", "emulator-smoke.sh", "install-phone.sh")) {
            val pkgLines = File("../scripts/$name").readLines().filter { it.startsWith("PKG=") }
            assertEquals("$name PKG= lines", listOf("PKG=$applicationId"), pkgLines)
            assertEquals("$name PKG vs packageName", context.packageName, pkgLines.single().removePrefix("PKG="))
        }
    }

    @Test
    fun scriptsNameComponentsWithTheFullClass() {
        // `pkg/.Cls` only resolves when the class lives in the application id's package.
        for (name in listOf("emulator.sh", "emulator-smoke.sh", "install-phone.sh")) {
            val short = File("../scripts/$name").readLines().filter { it.contains("\$PKG/.") }
            assertEquals("$name shortened components", emptyList<String>(), short)
        }
    }

    @Test
    fun scriptsDoNotPipePackageListIntoGrepQuiet() {
        // Under `set -o pipefail`, `grep -q` quits at the first match and the writer dies of SIGPIPE,
        // so the pipeline reports failure and the `if` never sees the package.
        for (name in listOf("emulator.sh", "emulator-smoke.sh", "install-phone.sh")) {
            val piped = File("../scripts/$name").readLines()
                .filter { it.contains("pm list packages") && it.contains("| grep -q") }
            assertEquals("$name pipes pm list into grep -q", emptyList<String>(), piped)
        }
    }
}
