package com.paul.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class SystemSettingsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun resolver(pkg: String, label: String?, appLabel: String = "Einstellungen") = ResolveInfo().apply {
        activityInfo = ActivityInfo().apply {
            packageName = pkg
            name = "$pkg.Screen"
            exported = true
            nonLocalizedLabel = label
            applicationInfo = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = appLabel }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolvable(action: String, label: String? = "x", pkg: String = "com.android.settings") =
        shadowOf(context.packageManager).addResolveInfoForIntent(Intent(action), resolver(pkg, label))

    private fun screen(id: String) = SETTINGS_SCREENS.single { it.id == id }

    @Test
    fun catalogIdsAreUniqueAndFallbackLabelsNonBlank() {
        assertEquals(SETTINGS_SCREENS.size, SETTINGS_SCREENS.map { it.id }.toSet().size)
        for (s in SETTINGS_SCREENS) assertTrue(s.id, context.getString(s.fallbackLabel).isNotBlank())
    }

    @Test
    fun onlyResolvableScreensAreListedInCatalogOrder() {
        resolvable(Settings.ACTION_SOUND_SETTINGS)
        resolvable(Settings.ACTION_WIFI_SETTINGS)
        resolvable(Settings.ACTION_BLUETOOTH_SETTINGS)
        assertEquals(listOf("wifi", "bluetooth", "sound"), availableSettingsScreens(context).map { it.screen.id })
    }

    @Test
    fun theLabelComesFromTheActivityWhenItHasOneOfItsOwn() {
        resolvable(Settings.ACTION_WIFI_SETTINGS, "Wifi-Netz")
        assertEquals("Wifi-Netz", availableSettingsScreens(context).single().label)
    }

    @Test
    fun anActivityWithoutItsOwnLabelGivesTheFallback() {
        resolvable(Settings.ACTION_WIFI_SETTINGS, null)
        assertEquals("Wi-Fi", availableSettingsScreens(context).single().label)
    }

    @Test
    fun anActivityLabelledLikeItsAppGivesTheFallback() {
        resolvable(Settings.ACTION_WIFI_SETTINGS, "Einstellungen")
        assertEquals("Wi-Fi", availableSettingsScreens(context).single().label)
    }

    @Test
    @Config(sdk = [26])
    fun dataUsageIsLeftOutBeforeItsSdk() {
        resolvable(Settings.ACTION_DATA_USAGE_SETTINGS)
        assertTrue(availableSettingsScreens(context).isEmpty())
    }

    @Test
    @Config(sdk = [35])
    fun dataUsageIsKeptFromItsSdk() {
        resolvable(Settings.ACTION_DATA_USAGE_SETTINGS)
        assertEquals(listOf("data_usage"), availableSettingsScreens(context).map { it.screen.id })
    }

    @Test
    fun developerNeedsDevelopmentSettingsEnabled() {
        resolvable(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        Settings.Global.putInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0)
        assertTrue(availableSettingsScreens(context).isEmpty())
        Settings.Global.putInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1)
        assertEquals(listOf("developer"), availableSettingsScreens(context).map { it.screen.id })
    }

    @Test
    fun settingsAppPackageIsTheOneResolvingActionSettings() {
        val pm = context.packageManager
        assertNull(settingsAppPackage(pm))
        resolvable(Settings.ACTION_SETTINGS, "Settings", "com.android.settings")
        assertEquals("com.android.settings", settingsAppPackage(pm))
    }

    @Test
    fun openSettingsScreenStartsItsActionInANewTask() {
        assertTrue(openSettingsScreen(context, screen("wifi")))
        val started = shadowOf(context as android.app.Application).nextStartedActivity
        assertNotNull(started)
        assertEquals(Settings.ACTION_WIFI_SETTINGS, started.action)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun openSettingsScreenReturnsFalseWhenStartActivityThrows() {
        for (error in listOf<RuntimeException>(android.content.ActivityNotFoundException(), SecurityException())) {
            val throwing = object : android.content.ContextWrapper(context) {
                override fun startActivity(intent: Intent) = throw error
            }
            assertFalse(openSettingsScreen(throwing, screen("wifi")))
        }
        assertNull(shadowOf(context as android.app.Application).nextStartedActivity)
    }
}
