package com.paul.launcher

import android.content.Context
import android.os.Build
import android.os.UserHandle
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowUserManager

/**
 * Profiles named by strings: [managed] are work profiles and [privateSpaces] the private space on API 35+, [paused] have
 * quiet mode on, [apps] by profile, [installed] the install times by "profile/label" (0 when missing).
 */
internal class FakeProfiles(
    override val profiles: List<String>,
    val managed: Set<String> = emptySet(),
    val privateSpaces: Set<String> = emptySet(),
    val paused: Set<String> = emptySet(),
    val apps: Map<String, List<String>> = emptyMap(),
    val installed: Map<String, Long> = emptyMap(),
) : ProfileSource<String> {
    override val self = "me"
    override fun isManaged(user: String) = user in managed
    override fun isPrivate(user: String) = user in privateSpaces
    override fun isPaused(user: String) = user in paused
    override fun serial(user: String) = 10L + profiles.indexOf(user)
    override fun activities(user: String) =
        apps[user].orEmpty().map { AppEntry(it, it.lowercase(), "${it.lowercase()}.Main", installedAt = installed["$user/$it"] ?: 0L) }
}

class WorkProfileTest {
    private val apps = mapOf("me" to listOf("Chrome", "Maps"), "work" to listOf("Chrome", "Slack"), "private" to listOf("Bank"))
    private fun entry(label: String, profile: Long? = null) = AppEntry(label, label.lowercase(), "${label.lowercase()}.Main", profile)

    @Test
    fun mainAndManagedProfileAppsAreLoadedWithTheirProfile() {
        val loaded = loadProfiles(FakeProfiles(listOf("me", "work"), managed = setOf("work"), apps = apps), sdk = Build.VERSION_CODES.VANILLA_ICE_CREAM)

        assertEquals(listOf(entry("Chrome"), entry("Maps"), entry("Chrome", 11), entry("Slack", 11)), loaded.apps)
        assertEquals(WorkProfileState(exists = true, paused = false), loaded.work)
    }

    @Test
    fun everyProfilesAppsKeepTheirInstallTime() {
        val installed = mapOf("me/Chrome" to 100L, "me/Maps" to 200L, "work/Chrome" to 300L, "work/Slack" to 400L, "private/Bank" to 500L)
        val source = FakeProfiles(listOf("me", "work", "private"), managed = setOf("work"), privateSpaces = setOf("private"), apps = apps, installed = installed)
        val loaded = loadProfiles(source, sdk = Build.VERSION_CODES.VANILLA_ICE_CREAM)

        assertEquals(listOf(100L, 200L, 300L, 400L, 500L), loaded.apps.map { it.installedAt })
        assertEquals(listOf("Chrome", "Maps", "Chrome", "Slack", "Bank"), loaded.apps.map { it.label })
        assertEquals(listOf(null, null, 11L, 11L, 12L), loaded.apps.map { it.profile })
    }

    @Test
    fun noOtherProfileGivesOnlyPersonalApps() {
        val loaded = loadProfiles(FakeProfiles(listOf("me"), apps = apps))

        assertEquals(listOf(entry("Chrome"), entry("Maps")), loaded.apps)
        assertEquals(WorkProfileState(exists = false, paused = false), loaded.work)
    }

    @Test
    fun onApi35OnlyAManagedProfileIsWork() {
        val source = FakeProfiles(listOf("me", "private", "work"), managed = setOf("work"), apps = apps)

        assertSame("work", source.workProfile(Build.VERSION_CODES.VANILLA_ICE_CREAM))
        val noWork = FakeProfiles(listOf("me", "private"), apps = apps)
        assertEquals(listOf(entry("Chrome"), entry("Maps")), loadProfiles(noWork, Build.VERSION_CODES.VANILLA_ICE_CREAM).apps)
    }

    @Test
    fun onApi35APrivateProfileAloneIsNeverWork() {
        val source = FakeProfiles(listOf("me", "private"), privateSpaces = setOf("private"), apps = apps)

        assertEquals(PickedProfiles(work = null, privateSpace = "private"), source.pickProfiles(Build.VERSION_CODES.VANILLA_ICE_CREAM))
        assertEquals(WorkProfileState(exists = false, paused = false), loadProfiles(source, Build.VERSION_CODES.VANILLA_ICE_CREAM).work)
    }

    @Test
    fun belowApi35TheFirstOtherProfileIsWork() {
        val source = FakeProfiles(listOf("me", "private", "work"), apps = apps)

        assertSame("private", source.workProfile(Build.VERSION_CODES.UPSIDE_DOWN_CAKE))
    }

    @Test
    fun quietModeOnGivesPaused() {
        val loaded = loadProfiles(FakeProfiles(listOf("me", "work"), managed = setOf("work"), paused = setOf("work"), apps = apps), sdk = Build.VERSION_CODES.VANILLA_ICE_CREAM)

        assertEquals(WorkProfileState(exists = true, paused = true), loaded.work)
    }

    @Test
    fun pausedLeavesOutWorkApps() {
        val all = listOf(entry("Chrome"), entry("Chrome", 11), entry("Slack", 11))

        assertEquals(listOf(entry("Chrome")), all.shownWith(WorkProfileState(exists = true, paused = true)))
        assertEquals(all, all.shownWith(WorkProfileState(exists = true, paused = false)))
    }
}

/** Adds a work profile, user 10, to Robolectric's profiles (0x20 is the hidden UserInfo.FLAG_MANAGED_PROFILE). */
internal fun addWorkProfile(context: Context) =
    shadowOf(context.getSystemService(UserManager::class.java)).addProfile(0, 10, "Work", 0x20)

/** [pauseWork] against the system's profiles. */
@RunWith(RobolectricTestRunner::class)
class PauseWorkTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(sdk = [34])
    fun pausesAWorkProfile() {
        addWorkProfile(context)

        assertTrue(pauseWork(context))
        assertEquals(WorkProfileState(exists = true, paused = true), workState(context))
    }

    @Test
    @Config(sdk = [34])
    fun returnsFalseWithoutAWorkProfile() {
        assertFalse(pauseWork(context))
        assertEquals(WorkProfileState(exists = false, paused = false), workState(context))
    }

    @Test
    @Config(sdk = [34])
    fun returnsFalseWhenRefused() {
        addWorkProfile(context)
        shadowOf(context.getSystemService(UserManager::class.java)).enforcePermissionChecks(true)

        assertFalse(pauseWork(context))
    }

    @Test
    @Config(sdk = [34], shadows = [DecliningUserManagerShadow::class])
    fun returnsFalseWhenDeclined() {
        addWorkProfile(context)

        assertFalse(pauseWork(context))
    }

    @Test
    @Config(sdk = [27])
    fun returnsFalseBelowApi28() {
        addWorkProfile(context)

        assertFalse(pauseWork(context))
        assertEquals(WorkProfileState(exists = true, paused = false), workState(context))
    }
}

/** Robolectric's user manager, where the system declines every quiet mode change without throwing. */
@Implements(UserManager::class)
class DecliningUserManagerShadow : ShadowUserManager() {
    @Implementation
    override fun requestQuietModeEnabled(enableQuietMode: Boolean, userHandle: UserHandle): Boolean = false
}
