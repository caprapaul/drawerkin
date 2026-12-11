package com.paul.launcher

import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class UsageAccessTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    private val mail = AppEntry("Mail", "com.mail", "com.mail.Main")
    private val mailWork = AppEntry("Mail", "com.mail", "com.mail.Main", profile = 10)
    private val mailPrivate = AppEntry("Mail", "com.mail", "com.mail.Main", profile = 11, privateSpace = true)
    private val mailAlt = AppEntry("Mail 2", "com.mail", "com.mail.Alt")
    private val maps = AppEntry("Maps", "com.maps", "com.maps.Main")
    private val self = AppEntry("Launcher", "com.paul.launcher", "com.paul.launcher.Main")

    @Test
    fun everyPersonalEntryOfAPackageGetsTheLatestResumeAndTheCount() {
        val events = listOf(UsageEvent("com.mail", now - 3 * day), UsageEvent("com.mail", now - day), UsageEvent("com.mail", now - 2 * day), UsageEvent("com.maps", now - 5 * day))

        val history = foldUsageEvents(events, listOf(mail, mailAlt, maps), "com.paul.launcher", now)

        assertEquals(mapOf(mail.key to now - day, mailAlt.key to now - day, maps.key to now - 5 * day), history.lastUsed)
        assertEquals(mapOf(mail.key to 3, mailAlt.key to 3, maps.key to 1), history.opens)
    }

    @Test
    fun workAndPrivateEntriesGetNothing() {
        val history = foldUsageEvents(listOf(UsageEvent("com.mail", now - day)), listOf(mail, mailWork, mailPrivate), "x", now)

        assertEquals(setOf(mail.key), history.lastUsed.keys)
        assertEquals(setOf(mail.key), history.opens.keys)
    }

    @Test
    fun theLaunchersOwnPackageIsSkipped() {
        val history = foldUsageEvents(listOf(UsageEvent(self.packageName, now - day)), listOf(self), self.packageName, now)

        assertEquals(AppHistory.EMPTY, history)
    }

    @Test
    fun eventsOlderThanThirtyDaysAreIgnored() {
        val events = listOf(UsageEvent("com.mail", now - 31 * day), UsageEvent("com.mail", now - 29 * day), UsageEvent("com.maps", now - 45 * day))

        val history = foldUsageEvents(events, listOf(mail, maps), "x", now)

        assertEquals(mapOf(mail.key to now - 29 * day), history.lastUsed)
        assertEquals(mapOf(mail.key to 1), history.opens)
    }

    @Test
    fun packagesWithoutAnEntryAreLeftOut() {
        assertEquals(AppHistory.EMPTY, foldUsageEvents(listOf(UsageEvent("com.gone", now)), listOf(mail), "x", now))
    }

    private fun setMode(mode: Int) {
        shadowOf(context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
            .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName, mode)
    }

    @Test
    fun grantedFollowsTheAppOpsMode() {
        setMode(AppOpsManager.MODE_ALLOWED)
        assertTrue(usageAccessGranted(context))
        setMode(AppOpsManager.MODE_DEFAULT)
        assertFalse(usageAccessGranted(context))
        setMode(AppOpsManager.MODE_IGNORED)
        assertFalse(usageAccessGranted(context))
    }

    @Test
    @Config(sdk = [28])
    fun grantedFollowsTheAppOpsModeBeforeApi29() {
        setMode(AppOpsManager.MODE_ALLOWED)
        assertTrue(usageAccessGranted(context))
        setMode(AppOpsManager.MODE_ERRORED)
        assertFalse(usageAccessGranted(context))
    }

    @Test
    fun intentOpensTheUsageAccessScreenOfThePackageOrThePlainOne() {
        val plain = usageAccessIntent(context)
        assertEquals(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS, plain.action)
        // Nothing resolves it under Robolectric, so the plain action is used.
        assertEquals(null, plain.data)

        val pm = shadowOf(context.packageManager)
        pm.addActivityIfNotPresent(android.content.ComponentName("com.android.settings", "UsageAccess"))
        pm.addIntentFilterForActivity(
            android.content.ComponentName("com.android.settings", "UsageAccess"),
            android.content.IntentFilter(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addCategory(android.content.Intent.CATEGORY_DEFAULT)
                addDataScheme("package")
            },
        )
        val own = usageAccessIntent(context)
        assertEquals("package:${context.packageName}", own.data.toString())
    }
}
