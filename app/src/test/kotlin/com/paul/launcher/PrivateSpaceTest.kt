package com.paul.launcher

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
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
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
class PrivateSpaceTest {
    private val apps = mapOf("me" to listOf("Chrome"), "work" to listOf("Slack"), "private" to listOf("Bank", "Store"))
    private val all = listOf("me", "work", "private")
    private fun entry(label: String, profile: Long? = null, privateSpace: Boolean = false) =
        AppEntry(label, label.lowercase(), "${label.lowercase()}.Main", profile, privateSpace)

    private val unlocked = PrivateSpaceState(exists = true, locked = false)

    @Test
    fun installInPrivateIsOfferedOnlyWhileTheSpaceExistsAndIsUnlocked() {
        assertNull(installInPrivateAction(PrivateSpaceState(exists = false, locked = false), { }) { })
        assertNull(installInPrivateAction(PrivateSpaceState(exists = true, locked = true), { }) { })
        assertNotNull(installInPrivateAction(unlocked, null) { })
    }

    @Test
    fun installInPrivateGoesThroughTheStoreWhenThereIsOne() {
        val stored = mutableListOf<String>()
        val copied = mutableListOf<AppEntry>()
        installInPrivateAction(unlocked, { stored += it }) { copied += it }!!(entry("Maps"))

        assertEquals(listOf("maps"), stored)
        assertEquals(emptyList<AppEntry>(), copied)
    }

    @Test
    fun installInPrivateCopiesWithoutAStore() {
        val copied = mutableListOf<AppEntry>()
        installInPrivateAction(unlocked, null) { copied += it }!!(entry("Maps"))

        assertEquals(listOf(entry("Maps")), copied)
    }

    @Test
    fun onApi35TheManagedProfileIsWorkAndThePrivateOneIsPrivateSpace() {
        val source = FakeProfiles(all, managed = setOf("work"), privateSpaces = setOf("private"), apps = apps)

        assertEquals(PickedProfiles(work = "work", privateSpace = "private"), source.pickProfiles(Build.VERSION_CODES.VANILLA_ICE_CREAM))
        val loaded = loadProfiles(source, Build.VERSION_CODES.VANILLA_ICE_CREAM)
        assertEquals(
            listOf(entry("Chrome"), entry("Slack", 11), entry("Bank", 12, privateSpace = true), entry("Store", 12, privateSpace = true)),
            loaded.apps,
        )
        assertEquals(WorkProfileState(exists = true, paused = false), loaded.work)
        assertEquals(PrivateSpaceState(exists = true, locked = false), loaded.privateSpace)
    }

    @Test
    fun belowApi35ThereIsNoPrivateSpace() {
        val source = FakeProfiles(all, managed = setOf("work"), privateSpaces = setOf("private"), apps = apps)

        assertEquals(null, source.pickProfiles(Build.VERSION_CODES.UPSIDE_DOWN_CAKE).privateSpace)
        val loaded = loadProfiles(source, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertEquals(PrivateSpaceState(exists = false, locked = false), loaded.privateSpace)
        assertEquals(emptyList<AppEntry>(), loaded.apps.filter { it.privateSpace })
    }

    @Test
    fun aQuietPrivateProfileIsLocked() {
        val source = FakeProfiles(all, managed = setOf("work"), privateSpaces = setOf("private"), paused = setOf("private"), apps = apps)

        val loaded = loadProfiles(source, Build.VERSION_CODES.VANILLA_ICE_CREAM)
        assertEquals(PrivateSpaceState(exists = true, locked = true), loaded.privateSpace)
        assertEquals(WorkProfileState(exists = true, paused = false), loaded.work)
    }

    @Test
    fun noPrivateProfileGivesNoPrivateSpace() {
        val source = FakeProfiles(listOf("me", "work"), managed = setOf("work"), paused = setOf("work"), apps = apps)

        assertEquals(PrivateSpaceState(exists = false, locked = false), loadProfiles(source, Build.VERSION_CODES.VANILLA_ICE_CREAM).privateSpace)
    }

    @Test
    fun lockedLeavesOutPrivateAppsOnly() {
        val entries = listOf(entry("Chrome"), entry("Slack", 11), entry("Bank", 12, privateSpace = true))
        val work = WorkProfileState(exists = true, paused = false)

        assertEquals(listOf(entry("Chrome"), entry("Slack", 11)), entries.shownWith(work, PrivateSpaceState(exists = true, locked = true)))
        assertEquals(entries, entries.shownWith(work, PrivateSpaceState(exists = true, locked = false)))
        assertEquals(listOf(entry("Chrome"), entry("Bank", 12, privateSpace = true)), entries.shownWith(work.copy(paused = true)))
    }

    private fun sender(): IntentSender = PendingIntent.getBroadcast(
        ApplicationProvider.getApplicationContext(), 0, Intent("settings"), PendingIntent.FLAG_IMMUTABLE,
    ).intentSender

    @Test
    fun settingsActionIsNullBelowApi36WithoutFetching() {
        var fetches = 0
        val action = privateSpaceSettingsAction(35, { fetches++; sender() }, {})

        assertNull(action)
        assertEquals(0, fetches)
    }

    @Test
    fun settingsActionIsNullWhenThereIsNoSender() {
        assertNull(privateSpaceSettingsAction(36, { null }, {}))
    }

    @Test
    fun settingsActionStartsTheSenderFetchedAtTapTime() {
        val first = sender()
        val second = PendingIntent.getBroadcast(
            ApplicationProvider.getApplicationContext(), 1, Intent("other"), PendingIntent.FLAG_IMMUTABLE,
        ).intentSender
        val senders = ArrayDeque(listOf(first, second))
        val started = mutableListOf<IntentSender>()
        val action = privateSpaceSettingsAction(36, { senders.removeFirst() }, { started += it })

        assertNotNull(action)
        action!!.invoke()
        assertEquals(listOf(second), started)
    }

    @Test
    fun settingsActionDoesNothingWhenTheSenderIsGoneAtTapTime() {
        var available: IntentSender? = sender()
        val started = mutableListOf<IntentSender>()
        val action = privateSpaceSettingsAction(36, { available }, { started += it })!!

        available = null
        action()
        assertEquals(emptyList<IntentSender>(), started)
    }

    /**
     * A context that records the options each sender is started with, or throws as if the sender were gone, or as if
     * its intent resolved to nothing ([unresolved]).
     */
    private class StartRecorder(private val gone: Boolean = false, private val unresolved: Boolean = false) :
        ContextWrapper(ApplicationProvider.getApplicationContext()) {
        val options = mutableListOf<Bundle?>()

        override fun startIntentSender(intent: IntentSender, fillInIntent: Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int, options: Bundle?) {
            if (gone) throw IntentSender.SendIntentException()
            if (unresolved) throw ActivityNotFoundException("No Activity found to handle Intent { act=android.intent.action.MAIN cat=[android.intent.category.APP_MARKET] }")
            this.options += options
        }
    }

    @Test
    // SDK 35: Robolectric runs SDK 36 only on Java 21 and the devShell has 17. API 35 stores the modes it doesn't know
    // (allow-if-visible is API 36) as ALLOWED, so the bundle shows the opt-in and the constant shows the mode.
    @Config(sdk = [35])
    @Suppress("DEPRECATION") // MODE_BACKGROUND_ACTIVITY_START_ALLOWED is what API 35 stores.
    fun settingsStartLetsTheVisibleLauncherStartTheSystemSender() {
        val context = StartRecorder()

        assertTrue(startPrivateSpaceSettings(context, sender()))

        // ActivityOptions.fromBundle is hidden, so read the key ComponentOptions writes the sender's mode under.
        val modes = context.options.map { it?.getInt("android.pendingIntent.backgroundActivityAllowed", -1) }
        assertEquals(listOf(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED), modes)
        assertEquals(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE, privateSpaceSettingsStartMode)
    }

    @Test
    @Config(sdk = [35])
    fun settingsStartIgnoresASenderThatIsGone() {
        assertFalse(startPrivateSpaceSettings(StartRecorder(gone = true), sender()))
    }

    @Test
    @Config(sdk = [35])
    fun settingsStartIgnoresASenderThatResolvesToNothing() {
        assertFalse(startPrivateSpaceSettings(StartRecorder(unresolved = true), sender()))
    }

    private fun otherSender(): IntentSender = PendingIntent.getBroadcast(
        ApplicationProvider.getApplicationContext(), 2, Intent("market"), PendingIntent.FLAG_IMMUTABLE,
    ).intentSender

    @Test
    fun installActionIsNullBelowApi35WithoutFetching() {
        var fetches = 0
        val action = privateSpaceInstallAction(34, { fetches++; sender() }, {})

        assertNull(action)
        assertEquals(0, fetches)
    }

    @Test
    fun installActionIsNullWhenThereIsNoSender() {
        assertNull(privateSpaceInstallAction(35, { null }, {}))
    }

    @Test
    fun installActionStartsTheSenderFetchedAtTapTime() {
        val first = sender()
        val second = otherSender()
        val senders = ArrayDeque(listOf(first, second))
        val started = mutableListOf<IntentSender>()
        val action = privateSpaceInstallAction(35, { senders.removeFirst() }, { started += it })

        assertNotNull(action)
        assertEquals(emptyList<IntentSender>(), started)
        action!!.invoke()
        assertEquals(listOf(second), started)
    }

    @Test
    fun installActionDoesNothingWhenTheSenderIsGoneAtTapTime() {
        var available: IntentSender? = sender()
        val started = mutableListOf<IntentSender>()
        val action = privateSpaceInstallAction(35, { available }, { started += it })!!

        available = null
        action()
        assertEquals(emptyList<IntentSender>(), started)
    }

    @Test
    fun installIsOnlyOfferedForAnOpenPrivateSpace() {
        var calls = 0
        val action = { calls++; "install" }

        assertNull(whenPrivateSpaceOpen(null, action))
        assertNull(whenPrivateSpaceOpen(PrivateSpaceState(exists = false, locked = false), action))
        assertNull(whenPrivateSpaceOpen(PrivateSpaceState(exists = true, locked = true), action))
        assertEquals(0, calls)
        assertEquals("install", whenPrivateSpaceOpen(PrivateSpaceState(exists = true, locked = false), action))
    }

    @Test
    @Suppress("DEPRECATION") // MODE_BACKGROUND_ACTIVITY_START_ALLOWED is the mode API 35 has.
    fun startModeIsAllowedOnApi35AndAllowIfVisibleOnApi36() {
        assertEquals(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED, pendingIntentStartMode(35))
        assertEquals(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE, pendingIntentStartMode(36))
    }

    @Test
    @Config(sdk = [35])
    @Suppress("DEPRECATION") // MODE_BACKGROUND_ACTIVITY_START_ALLOWED is what API 35 stores.
    fun installStartLendsTheLauncherRightOnApi35() {
        val context = StartRecorder()

        assertTrue(startPrivateSpaceInstall(context, sender()))

        val modes = context.options.map { it?.getInt("android.pendingIntent.backgroundActivityAllowed", -1) }
        assertEquals(listOf(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED), modes)
    }

    @Test
    @Config(sdk = [35])
    fun installStartIgnoresASenderThatIsGone() {
        assertFalse(startPrivateSpaceInstall(StartRecorder(gone = true), sender()))
    }

    @Test
    @Config(sdk = [35])
    fun installStartOfAMarketThatIsntInTheSpaceReturnsFalseInsteadOfCrashing() {
        val context = StartRecorder(unresolved = true)

        assertFalse(startPrivateSpaceInstall(context, sender()))
        assertEquals(emptyList<Bundle?>(), context.options)
    }

    private fun marketActivity(packageName: String) = ResolveInfo().apply {
        activityInfo = ActivityInfo().apply { this.packageName = packageName; name = "$packageName.Market"; exported = true }
    }

    private val marketIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MARKET)

    @Test
    fun privateStoreMatchFindsAuroraAloneInTheSpaceWithTheSpacesLabel() {
        val apps = listOf(entry("Chrome"), AppEntry("Aurora Store (space)", "com.aurora.store", "x.Main", 12, true))
        val match = privateStoreMatch(KnownStorePackages, apps)!!
        assertEquals("com.aurora.store", match.packageName)
        assertEquals("Aurora Store (space)", match.label)
    }

    @Test
    fun privateStoreMatchPrefersTheEarlierCandidateOverListOrder() {
        val apps = listOf(
            AppEntry("Aurora", "com.aurora.store", "x.Main", 12, true),
            AppEntry("Play Store", "com.android.vending", "x.Main", 12, true),
        )
        assertEquals("com.android.vending", privateStoreMatch(KnownStorePackages, apps)!!.packageName)
        assertEquals("com.aurora.store", privateStoreMatch(listOf("com.aurora.store", "com.android.vending"), apps)!!.packageName)
    }

    @Test
    fun privateStoreMatchTakesAnUnknownPackageThatIsAPersonalMarketCandidate() {
        val apps = listOf(AppEntry("Odd Store", "odd.store", "x.Main", 12, true))
        assertEquals("odd.store", privateStoreMatch(listOf("odd.store") + KnownStorePackages, apps)!!.packageName)
    }

    @Test
    fun privateStoreMatchIgnoresACopyOutsideThePrivateSpace() {
        val apps = listOf(AppEntry("Aurora", "com.aurora.store", "x.Main", null, false), AppEntry("Aurora", "com.aurora.store", "x.Main", 11, false))
        assertNull(privateStoreMatch(KnownStorePackages, apps))
    }

    @Test
    fun privateStoreMatchIsNullWithNoCandidateInTheSpace() {
        assertNull(privateStoreMatch(KnownStorePackages, listOf(entry("Bank", 12, privateSpace = true))))
        assertNull(privateStoreMatch(emptyList(), listOf(AppEntry("Aurora", "com.aurora.store", "x.Main", 12, true))))
    }

    @Test
    @Suppress("DEPRECATION")
    fun privateStoreCandidatesListTheDefaultMarketThenOtherMarketsThenTheKnownListOnce() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pm = shadowOf(context.packageManager)
        pm.addResolveInfoForIntent(marketIntent, marketActivity("odd.default"))
        pm.addResolveInfoForIntent(marketIntent, marketActivity("odd.other"))
        pm.addResolveInfoForIntent(marketIntent, marketActivity("com.aurora.store"))
        val candidates = privateStoreCandidates(context)
        assertEquals(listOf("odd.default", "odd.other", "com.aurora.store"), candidates.take(3))
        assertEquals(KnownStorePackages.filter { it != "com.aurora.store" }, candidates.drop(3))
        assertEquals(candidates.size, candidates.distinct().size)
    }

    @Test
    fun privateStoreCandidatesAreTheKnownListWhenNoMarketAnswers() {
        assertEquals(KnownStorePackages, privateStoreCandidates(ApplicationProvider.getApplicationContext()))
    }

    @Test
    fun aStoreMatchedInTheSpaceHidesTheTileAndAnEmptySpaceShowsNoAppStore() {
        val withAurora = listOf(AppEntry("Aurora", "com.aurora.store", "x.Main", 12, true))
        val match = privateStoreMatch(KnownStorePackages, withAurora)
        assertNull(privateStore({}, match?.packageName, match?.label, withAurora, "App store", "No app store"))
        val empty = emptyList<AppEntry>()
        val none = privateStoreMatch(KnownStorePackages, empty)
        val tile = privateStore({}, none?.packageName, none?.label, empty, "App store", "No app store")!!
        assertFalse(tile.present)
        assertEquals("No app store", tile.label)
    }

    @Test
    fun privateStoreIsNullWithoutAnInstallAction() {
        assertNull(privateStore(null, "store", "Play Store", emptyList(), "App store", "No app store"))
    }

    @Test
    fun privateStoreIsNullWhenThePrivateAppsAlreadyHoldTheStore() {
        val apps = listOf(entry("Bank", 12, privateSpace = true), entry("Store", 12, privateSpace = true))
        assertNull(privateStore({}, "store", "Play Store", apps, "App store", "No app store"))
    }

    @Test
    fun privateStoreHasTheStoresLabelAndPackageAndOpensTheInstallAction() {
        var opened = 0
        val store = privateStore({ opened++ }, "store", "Play Store", listOf(entry("Bank", 12, privateSpace = true)), "App store", "No app store")!!
        assertEquals("Play Store", store.label)
        assertEquals("store", store.packageName)
        assertTrue(store.present)
        store.open()
        assertEquals(1, opened)
    }

    @Test
    fun privateStoreTakesTheFallbackLabelWithoutOne() {
        assertEquals("App store", privateStore({}, "store", null, emptyList(), "App store", "No app store")!!.label)
    }

    @Test
    fun privateStoreWithoutAPackageStillGivesAStore() {
        val store = privateStore({}, null, null, listOf(entry("Bank", 12, privateSpace = true)), "App store", "No app store")!!
        assertEquals("No app store", store.label)
        assertNull(store.packageName)
        assertFalse(store.present)
    }

    @Test
    fun privateStoreWithoutAPackageIgnoresAnyLabel() {
        val store = privateStore({}, null, "Play Store", emptyList(), "App store", "No app store")!!
        assertEquals("No app store", store.label)
        assertFalse(store.present)
    }

    @Test
    fun privateStoreTilesDefaultToPresentOnlyWithAPackage() {
        assertTrue(PrivateStore("Play Store", "store") {}.present)
        assertFalse(PrivateStore("Play Store", null) {}.present)
    }

    @Test
    fun installAppActionIsNullBelowApi35WithoutFetching() {
        val fetched = mutableListOf<String>()
        assertNull(privateSpaceInstallAppAction(34, true, { fetched += it; sender() }, { false }, {}, { true }))
        assertEquals(emptyList<String>(), fetched)
    }

    @Test
    fun installAppActionIsNullWithoutAStoreInTheSpaceWithoutFetching() {
        val fetched = mutableListOf<String>()
        assertNull(privateSpaceInstallAppAction(35, false, { fetched += it; sender() }, { false }, {}, { true }))
        assertEquals(emptyList<String>(), fetched)
    }

    @Test
    fun installAppActionFetchesTheTappedAppsPageAtTapTimeAndStartsIt() {
        val fetched = mutableListOf<String>()
        val started = mutableListOf<IntentSender>()
        val page = otherSender()
        val action = privateSpaceInstallAppAction(35, true, { fetched += it; page }, { false }, {}, { started += it; true })

        assertNotNull(action)
        assertEquals(emptyList<String>(), fetched)
        action!!.invoke("com.example.bank")
        assertEquals(listOf("com.example.bank"), fetched)
        assertEquals(listOf(page), started)
    }

    @Test
    fun installAppActionStartsNothingWhenTheFetchGivesNoSender() {
        val started = mutableListOf<IntentSender>()
        val action = privateSpaceInstallAppAction(35, true, { null }, { false }, {}, { started += it; true })!!

        action("com.example.bank")
        assertEquals(emptyList<IntentSender>(), started)
    }

    @Test
    fun packageCopyIsNeededWithoutAnInstaller() {
        assertTrue(needsPackageCopy(null) { true })
    }

    @Test
    fun packageCopyIsNeededWhenTheInstallerIsNotInTheSpace() {
        assertTrue(needsPackageCopy("com.android.vending") { false })
    }

    @Test
    fun packageCopyIsNotNeededWhenTheInstallerIsInTheSpace() {
        val asked = mutableListOf<String>()
        assertFalse(needsPackageCopy("com.android.vending") { asked += it; true })
        assertEquals(listOf("com.android.vending"), asked)
    }

    @Test
    fun installAppActionCopiesThePackageBeforeStartingTheSenderWhenTheDecisionSaysCopy() {
        val events = mutableListOf<String>()
        val action = privateSpaceInstallAppAction(35, true, { otherSender() }, { true }, { events += "copy $it" }, { events += "start"; true })!!

        action("com.example.bank")
        assertEquals(listOf("copy com.example.bank", "start"), events)
    }

    @Test
    fun installAppActionDoesNotCopyWhenTheInstallerIsInTheSpace() {
        val events = mutableListOf<String>()
        val action = privateSpaceInstallAppAction(35, true, { otherSender() }, { false }, { events += "copy $it" }, { events += "start"; true })!!

        action("com.example.bank")
        assertEquals(listOf("start"), events)
    }

    @Test
    fun installAppActionDoesNotCopyWhenThereIsNoSender() {
        val copied = mutableListOf<String>()
        val action = privateSpaceInstallAppAction(35, true, { null }, { true }, { copied += it }, { true })!!

        action("com.example.bank")
        assertEquals(emptyList<String>(), copied)
    }

    @Test
    fun installAppActionBelowApi35OrWithoutAStoreStaysNullWithTheCopyHook() {
        assertNull(privateSpaceInstallAppAction(34, true, { sender() }, { true }, {}, { true }))
        assertNull(privateSpaceInstallAppAction(35, false, { sender() }, { true }, {}, { true }))
    }

    @Test
    fun copyPackageForStorePutsThePackageOnTheClipboardAndNamesTheStoreInAToast() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        copyPackageForStore(context, "com.example.app", "Aurora Store")

        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("com.example.app", clip.getItemAt(0).text.toString())
        val toast = ShadowToast.getTextOfLatestToast()
        assertTrue(toast, "com.example.app" in toast && "Aurora Store" in toast)
    }

    @Test
    fun copyCommandPutsAnInstalledAppIntoTheSpacesUser() {
        assertEquals("adb shell pm install-existing --user 11 com.example", privateCopyCommand(11, "com.example"))
    }

    @Test
    fun copyCommandWithoutAUserIdCarriesAPlaceholder() {
        assertEquals("adb shell pm install-existing --user <id> com.example", privateCopyCommand(null, "com.example"))
    }

    @Test
    fun privateSpaceUserIdIsNullWithoutASpace() {
        assertNull(privateSpaceUserId(ApplicationProvider.getApplicationContext()))
    }

    @Test
    fun aUserHandlesHashCodeIsItsUserId() {
        // UserHandle.of is hidden; a uid is the user id times 100000 plus the app id.
        assertEquals(11, UserHandle.getUserHandleForUid(11 * 100_000 + 10_123).hashCode())
    }

    @Test
    fun openSecuritySettingsStartsTheSecuritySettingsIntentAndIsFalseWhenNothingResolvesIt() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertTrue(openSecuritySettings(context))
        val started = org.robolectric.Shadows.shadowOf(context as android.app.Application).nextStartedActivity
        assertEquals(android.provider.Settings.ACTION_SECURITY_SETTINGS, started.action)
        assertTrue((started.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        val refusing = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) = throw ActivityNotFoundException()
        }
        assertFalse(openSecuritySettings(refusing))
    }

    // Private app boxes and asking to unlock on a move.

    private val locked = PrivateSpaceState(exists = true, locked = true)

    private fun list(id: String, vararg groups: String, tabs: Boolean = false, dockOn: List<String> = emptyList()) =
        AppBox(id, id, AppBoxKind.List(groups.toList(), tabs), dock = DockEdge.Bottom.takeIf { dockOn.isNotEmpty() }, dockOn = dockOn)

    /** Home with [placed] boxes on it, the default Apps drawer (the built-in box, mixed), and the [docked] boxes. */
    private fun withBoxes(placed: List<AppBox> = emptyList(), docked: List<AppBox> = emptyList(), apps: List<AppBox> = emptyList()) = LauncherSettings(
        drawers = listOf(
            DEFAULT_HOME.copy(items = placed.mapIndexed { i, box -> GridItem(Section.AppBox(box.id), 0, i, 4, 1) }),
            DEFAULT_DRAWER.copy(items = DEFAULT_DRAWER.items + apps.mapIndexed { i, box -> GridItem(Section.AppBox(box.id), 0, 20 + i, 4, 1) }),
        ),
        appBoxes = listOf(ALL_APPS_BOX) + placed + docked + apps,
    )

    private fun LauncherSettings.privateOnHome(space: PrivateSpaceState = locked, dockTabs: Map<String, Int> = emptyMap()) =
        privateAppBoxesOn(HOME_ID, false, space, dockTabs)

    private fun LauncherSettings.asksFromApps(space: PrivateSpaceState = locked, dockTabs: Map<String, Int> = emptyMap()) =
        asksToUnlockOnMove("apps", HOME_ID, false, space, dockTabs)

    @Test
    fun aBoxShowingOnlyPrivateSpaceIsAPrivateAppBoxAndAMoveToItAsks() {
        val s = withBoxes(placed = listOf(list("p", PRIVATE_ID)))

        assertEquals(setOf(ShownBox(HOME_ID, "p")), s.privateOnHome())
        assertTrue(s.asksFromApps())
        assertFalse(s.asksToUnlockOnMove(HOME_ID, "apps", false, locked, emptyMap()))
        assertFalse(s.asksToUnlockOnMove(HOME_ID, HOME_ID, false, locked, emptyMap()))
    }

    @Test
    fun aTabbedBoxIsAPrivateAppBoxOnItsPrivateSpaceTab() {
        // Placed ones arrive on their first tab, in the box's own order.
        assertTrue(withBoxes(placed = listOf(list("p", PRIVATE_ID, HIDDEN_ID, tabs = true))).asksFromApps())
        assertFalse(withBoxes(placed = listOf(list("p", PERSONAL_ID, PRIVATE_ID, tabs = true))).asksFromApps())
        // Docked ones keep their own tab.
        val docked = withBoxes(docked = listOf(list("d", PERSONAL_ID, PRIVATE_ID, tabs = true, dockOn = listOf(HOME_ID))))
        assertEquals(setOf(ShownBox(null, "d")), docked.privateOnHome(dockTabs = mapOf("d" to 1)))
        assertTrue(docked.asksFromApps(dockTabs = mapOf("d" to 1)))
        assertFalse(docked.asksFromApps(dockTabs = mapOf("d" to 0)))
        assertFalse(docked.asksFromApps())
    }

    @Test
    fun mixedAndFreeGridBoxesAreNotPrivateAppBoxes() {
        val free = AppBox("f", "f", AppBoxKind.FreeGrid(PRIVATE_ID, emptyMap()))
        val s = withBoxes(placed = listOf(list("m", PERSONAL_ID, PRIVATE_ID), free))

        assertEquals(emptySet<ShownBox>(), s.privateOnHome())
        assertFalse(s.asksFromApps())
    }

    @Test
    fun aLockedSpaceHiddenWhenLockedLeavesNoPrivateAppBox() {
        val s = withBoxes(placed = listOf(list("p", PRIVATE_ID))).setHidePrivateSpaceWhenLocked(true)

        assertEquals(emptySet<ShownBox>(), s.privateOnHome())
        assertFalse(s.asksFromApps())
    }

    @Test
    fun anUnlockedOrMissingSpaceNeverAsks() {
        val s = withBoxes(placed = listOf(list("p", PRIVATE_ID)))

        assertFalse(s.asksFromApps(unlocked))
        val missing = PrivateSpaceState(exists = false, locked = false)
        assertEquals(emptySet<ShownBox>(), s.privateOnHome(missing))
        assertFalse(s.asksFromApps(missing))
        assertFalse(s.asksFromApps(PrivateSpaceState(exists = false, locked = true)))
    }

    @Test
    fun aBoxDockedOnBothDrawersStaysOnScreenAndDoesNotAsk() {
        val both = withBoxes(docked = listOf(list("d", PRIVATE_ID, dockOn = listOf(HOME_ID, "apps"))))
        assertFalse(both.asksFromApps())
        val homeOnly = withBoxes(docked = listOf(list("d", PRIVATE_ID, dockOn = listOf(HOME_ID))))
        assertTrue(homeOnly.asksFromApps())
        // Placed on both, it slides out with one drawer and in with the other.
        val p = list("p", PRIVATE_ID)
        assertTrue(withBoxes(placed = listOf(p), apps = listOf(p)).copy(appBoxes = listOf(ALL_APPS_BOX, p)).asksFromApps())
    }

    @Test
    fun anIdleBoxIsJudgedOnItsIdleGroups() {
        val s = withBoxes(placed = listOf(list("p", PERSONAL_ID))).setBoxIdleGroups("p", listOf(PRIVATE_ID))
        val box = s.appBox("p")!!

        assertTrue(s.showsOnlyPrivate(box, false, locked, 0, idle = true))
        assertFalse(s.showsOnlyPrivate(box, false, locked, 0, idle = false))
    }

    @Test
    fun aMoveAsksForABoxIdleOnPrivateSpaceOnlyOnADrawerWithSearch() {
        val p = list("p", PERSONAL_ID)
        // Apps holds Search, so the box arrives idle there; Home doesn't, so it lists Personal.
        val onApps = withBoxes(apps = listOf(p)).setBoxIdleGroups("p", listOf(PRIVATE_ID))
        assertTrue(onApps.asksToUnlockOnMove(HOME_ID, "apps", false, locked, emptyMap()))
        val onHome = withBoxes(placed = listOf(p)).setBoxIdleGroups("p", listOf(PRIVATE_ID))
        assertFalse(onHome.asksFromApps())
        // A docked box has no search of its own.
        val docked = withBoxes(docked = listOf(list("d", PERSONAL_ID, dockOn = listOf("apps")))).setBoxIdleGroups("d", listOf(PRIVATE_ID))
        assertFalse(docked.asksToUnlockOnMove(HOME_ID, "apps", false, locked, emptyMap()))
    }

    @Test
    fun selectingALockedPrivateSpaceTabAsksOnlyWhenItWasNotSelected() {
        val s = LauncherSettings().setBoxGroups(ALL_APPS_BOX_ID, listOf(PERSONAL_ID, PRIVATE_ID)).setBoxTabs(ALL_APPS_BOX_ID, true)
        fun view(tab: Int, space: PrivateSpaceState = locked) =
            listBoxView(s, s.appBox(ALL_APPS_BOX_ID)!!, emptyList(), "", WorkProfileState(false, false), space, tab, emptyList(), AppHistory.EMPTY)

        assertTrue(asksToUnlockOnTab(view(0), 1, locked))
        assertFalse(asksToUnlockOnTab(view(1), 1, locked))
        assertFalse(asksToUnlockOnTab(view(1), 0, locked))
        assertFalse(asksToUnlockOnTab(view(0, unlocked), 1, unlocked))
        assertFalse(asksToUnlockOnTab(null, 1, locked))
    }

    // Work app boxes and asking to turn on work apps on a move.

    private val paused = WorkProfileState(exists = true, paused = true)

    private fun LauncherSettings.workOnHome(work: WorkProfileState = paused, dockTabs: Map<String, Int> = emptyMap()) =
        groupAppBoxesOn(WORK_ID, HOME_ID, work.exists, unlocked, dockTabs)

    private fun LauncherSettings.asksWorkFromApps(
        work: WorkProfileState = paused,
        space: PrivateSpaceState = unlocked,
        dockTabs: Map<String, Int> = emptyMap(),
    ) = asksToTurnOnWorkOnMove("apps", HOME_ID, work, space, dockTabs)

    @Test
    fun aBoxShowingOnlyWorkIsAWorkAppBoxAndAMoveToItAsks() {
        val s = withBoxes(placed = listOf(list("w", WORK_ID)))

        assertTrue(s.showsOnlyGroup(WORK_ID, s.appBox("w")!!, true, unlocked, 0))
        assertFalse(s.showsOnlyGroup(PRIVATE_ID, s.appBox("w")!!, true, unlocked, 0))
        assertEquals(setOf(ShownBox(HOME_ID, "w")), s.workOnHome())
        assertTrue(s.asksWorkFromApps())
        assertFalse(s.asksToTurnOnWorkOnMove(HOME_ID, "apps", paused, unlocked, emptyMap()))
        assertFalse(s.asksToTurnOnWorkOnMove(HOME_ID, HOME_ID, paused, unlocked, emptyMap()))
    }

    @Test
    fun aTabbedBoxIsAWorkAppBoxOnItsWorkTab() {
        // Placed ones arrive on their first tab, in the box's own order.
        assertTrue(withBoxes(placed = listOf(list("w", WORK_ID, HIDDEN_ID, tabs = true))).asksWorkFromApps())
        assertFalse(withBoxes(placed = listOf(list("w", PERSONAL_ID, WORK_ID, tabs = true))).asksWorkFromApps())
        // Docked ones keep their own tab.
        val docked = withBoxes(docked = listOf(list("d", PERSONAL_ID, WORK_ID, tabs = true, dockOn = listOf(HOME_ID))))
        assertEquals(setOf(ShownBox(null, "d")), docked.workOnHome(dockTabs = mapOf("d" to 1)))
        assertTrue(docked.asksWorkFromApps(dockTabs = mapOf("d" to 1)))
        assertFalse(docked.asksWorkFromApps(dockTabs = mapOf("d" to 0)))
    }

    @Test
    fun mixedAndFreeGridBoxesAreNotWorkAppBoxes() {
        val free = AppBox("f", "f", AppBoxKind.FreeGrid(WORK_ID, emptyMap()))
        val s = withBoxes(placed = listOf(list("m", PERSONAL_ID, WORK_ID), free))

        assertEquals(emptySet<ShownBox>(), s.workOnHome())
        assertFalse(s.asksWorkFromApps())
    }

    @Test
    fun aRunningOrMissingWorkProfileNeverAsks() {
        val s = withBoxes(placed = listOf(list("w", WORK_ID)))

        assertFalse(s.asksWorkFromApps(WorkProfileState(exists = true, paused = false)))
        val missing = WorkProfileState(exists = false, paused = false)
        assertEquals(emptySet<ShownBox>(), s.workOnHome(missing))
        assertFalse(s.asksWorkFromApps(missing))
        assertFalse(s.asksWorkFromApps(WorkProfileState(exists = false, paused = true)))
    }

    @Test
    fun aWorkBoxDockedOnBothDrawersStaysOnScreenAndDoesNotAsk() {
        assertFalse(withBoxes(docked = listOf(list("d", WORK_ID, dockOn = listOf(HOME_ID, "apps")))).asksWorkFromApps())
        assertTrue(withBoxes(docked = listOf(list("d", WORK_ID, dockOn = listOf(HOME_ID)))).asksWorkFromApps())
    }

    @Test
    fun aMoveToANewPrivateAndANewWorkAppBoxAsksOnlyThePrivateSpace() {
        val s = withBoxes(placed = listOf(list("p", PRIVATE_ID), list("w", WORK_ID)))

        assertTrue(s.asksToUnlockOnMove("apps", HOME_ID, true, locked, emptyMap()))
        assertFalse(s.asksWorkFromApps(space = locked))
        // With the space unlocked, or no private app box new on screen, work asks.
        assertTrue(s.asksWorkFromApps(space = unlocked))
        assertTrue(withBoxes(placed = listOf(list("w", WORK_ID))).asksWorkFromApps(space = locked))
    }

    @Test
    fun selectingAPausedWorkTabAsksOnlyWhenItWasNotSelected() {
        val s = LauncherSettings().setBoxGroups(ALL_APPS_BOX_ID, listOf(PERSONAL_ID, WORK_ID, HIDDEN_ID)).setBoxTabs(ALL_APPS_BOX_ID, true)
        fun view(tab: Int, work: WorkProfileState = paused) =
            listBoxView(s, s.appBox(ALL_APPS_BOX_ID)!!, emptyList(), "", work, unlocked, tab, emptyList(), AppHistory.EMPTY)

        assertTrue(asksToTurnOnWorkOnTab(view(0), 1, paused))
        assertFalse(asksToTurnOnWorkOnTab(view(1), 1, paused))
        assertFalse(asksToTurnOnWorkOnTab(view(0), 2, paused))
        assertFalse(asksToTurnOnWorkOnTab(view(1), 0, paused))
        val running = WorkProfileState(exists = true, paused = false)
        assertFalse(asksToTurnOnWorkOnTab(view(0, running), 1, running))
        assertFalse(asksToTurnOnWorkOnTab(null, 1, paused))
    }
}
