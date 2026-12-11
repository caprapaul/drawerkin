package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppGroupsTest {
    private val entries = visibleApps(
        listOf(
            AppEntry("Chess", "chess", "Main"),
            AppEntry("Mail", "mail", "Main"),
            AppEntry("Mail", "mail", "Main", profile = 10L),
            AppEntry("Ludo", "ludo", "Main"),
            AppEntry("Zombies", "zombies", "Main"),
            AppEntry("Atlas", "atlas", "Main"),
            AppEntry("Bingo", "bingo", "Main"),
        ),
        selfPackage = "self",
        homeClass = "self.Main",
    )
    private fun key(label: String, work: Boolean = false) = entries.first { it.label == label && it.work == work }.key
    private fun names(list: List<AppEntry>) = list.map { it.label + if (it.work) "*" else "" }

    @Test
    fun builtInGroupsFillFromTheProfiles() {
        val s = LauncherSettings()
        assertEquals(listOf("Atlas", "Bingo", "Chess", "Ludo", "Mail", "Zombies"), names(s.groups.appsOf(PERSONAL_ID, entries)))
        assertEquals(listOf("Mail*"), names(s.groups.appsOf(WORK_ID, entries)))
    }

    private fun hiding(vararg keys: String) = keys.fold(LauncherSettings().addGroup("Games")) { s, k -> s.setInGroup(HIDDEN_ID, k, true) }
        .setInGroup("g1", key("Chess"), true).setInGroup("g1", key("Mail", work = true), true)

    @Test
    fun anAppInHiddenAppearsOnlyThroughHiddenAndComesBackWhenTakenOut() {
        val s = hiding(key("Chess"), key("Mail", work = true))
        assertEquals(listOf("Atlas", "Bingo", "Ludo", "Mail", "Zombies"), names(s.groups.appsOf(PERSONAL_ID, entries)))
        assertEquals(emptyList<String>(), names(s.groups.appsOf(WORK_ID, entries)))
        assertEquals(emptyList<String>(), names(s.groups.appsOf("g1", entries)))
        assertEquals(listOf("Chess", "Mail*"), names(s.groups.appsOf(HIDDEN_ID, entries)))
        val back = s.setInGroup(HIDDEN_ID, key("Chess"), false).setInGroup(HIDDEN_ID, key("Mail", work = true), false)
        assertEquals(listOf("Mail*"), names(back.groups.appsOf(WORK_ID, entries)))
        assertEquals(listOf("Atlas", "Bingo", "Chess", "Ludo", "Mail", "Zombies"), names(back.groups.appsOf(PERSONAL_ID, entries)))
        assertEquals(listOf("Chess", "Mail*"), names(back.groups.appsOf("g1", entries)))
        assertEquals(emptyList<String>(), names(back.groups.appsOf(HIDDEN_ID, entries)))
    }

    @Test
    fun workAndPersonalCopiesAreHiddenSeparately() {
        val s = hiding(key("Mail", work = true))
        assertEquals(listOf("Atlas", "Bingo", "Chess", "Ludo", "Mail", "Zombies"), names(s.groups.appsOf(PERSONAL_ID, entries)))
        assertEquals(listOf("Mail*"), names(s.groups.appsOf(HIDDEN_ID, entries)))
    }

    @Test
    fun setInGroupHiddenAddsAndRemovesOnceAndIgnoresAPrivateApp() {
        val s = LauncherSettings().setInGroup(HIDDEN_ID, "a/b", true).setInGroup(HIDDEN_ID, "a/b", true)
        assertEquals(listOf("a/b"), s.groups.last().apps)
        assertEquals(LauncherSettings(), s.setInGroup(HIDDEN_ID, "a/b", false).setInGroup(HIDDEN_ID, "a/b", false))
        assertEquals(LauncherSettings(), LauncherSettings().setInGroup(HIDDEN_ID, "a/b", true, privateApp = true))
    }

    @Test
    fun hiddenCanBeRenamedButNotRemoved() {
        val s = LauncherSettings().setInGroup(HIDDEN_ID, "a/b", true)
        assertEquals(s, s.removeGroup(HIDDEN_ID))
        assertEquals("Secret", s.renameGroup(HIDDEN_ID, "Secret").groups.last().name)
    }

    @Test
    fun addGroupInsertsBeforeHidden() {
        val s = LauncherSettings().addGroup("A").addGroup("B")
        assertEquals(listOf("personal", "work", "private", "recent", "new", "g1", "g2", HIDDEN_ID), s.groups.map { it.id })
    }

    @Test
    fun shownGroupsKeepHiddenWhereTheBoxPutsIt() {
        val s = LauncherSettings().setBoxGroups(ALL_APPS_BOX_ID, listOf(HIDDEN_ID, PERSONAL_ID))
        assertEquals(listOf(HIDDEN_ID, PERSONAL_ID), s.shownGroups(ALL_APPS_BOX_ID, hasWorkProfile = true).map { it.id })
        val last = s.setBoxGroups(ALL_APPS_BOX_ID, listOf(PERSONAL_ID, HIDDEN_ID, WORK_ID))
        assertEquals(listOf(PERSONAL_ID, HIDDEN_ID, WORK_ID), last.shownGroups(ALL_APPS_BOX_ID, hasWorkProfile = true).map { it.id })
    }

    @Test
    fun shownGroupsShowWorkFirstWhenTheBoxPutsItFirst() {
        val s = LauncherSettings().setBoxGroups(ALL_APPS_BOX_ID, listOf(WORK_ID, PERSONAL_ID))
        assertEquals(listOf(WORK_ID, PERSONAL_ID), s.shownGroups(ALL_APPS_BOX_ID, hasWorkProfile = true).map { it.id })
        assertEquals(listOf(PERSONAL_ID), s.shownGroups(ALL_APPS_BOX_ID, hasWorkProfile = false).map { it.id })
    }

    @Test
    fun ownGroupKeepsAToZNoMatterTheOrderAdded() {
        val s = LauncherSettings().addGroup("Games")
            .setInGroup("g1", key("Zombies"), true).setInGroup("g1", key("Chess"), true).setInGroup("g1", key("Ludo"), true)
        assertEquals(listOf(key("Zombies"), key("Chess"), key("Ludo")), s.groups.first { it.id == "g1" }.apps)
        assertEquals(listOf("Chess", "Ludo", "Zombies"), names(s.groups.appsOf("g1", entries)))
        assertEquals(emptyList<AppEntry>(), s.groups.appsOf("nope", entries))
    }

    @Test
    fun addGroupNumbersFromOneAndNeverReusesAnIdBelowTheHighest() {
        val s = LauncherSettings().addGroup("A").addGroup("B")
        assertEquals(listOf("personal", "work", "private", "recent", "new", "g1", "g2", HIDDEN_ID), s.groups.map { it.id })
        assertEquals("g2", s.removeGroup("g2").addGroup("C").groups[6].id)
        assertEquals("g3", s.removeGroup("g1").addGroup("D").groups[6].id)
        assertEquals(listOf("g1", "g2", "g3"), s.addGroup("E").groups.drop(5).dropLast(1).map { it.id })
    }

    @Test
    fun blankNamesAreIgnored() {
        val s = LauncherSettings()
        assertEquals(s, s.addGroup("  "))
        assertEquals(s, s.renameGroup(WORK_ID, ""))
    }

    @Test
    fun builtInsCanBeRenamedButNotRemoved() {
        val s = LauncherSettings().renameGroup(WORK_ID, "Office").renameGroup(PERSONAL_ID, "Me").renameGroup(PRIVATE_ID, "Vault")
        assertEquals(listOf("Me", "Office", "Vault", "Recent", "New", "Hidden"), s.groups.map { it.name })
        assertEquals(s, s.removeGroup(PERSONAL_ID).removeGroup(WORK_ID))
        assertEquals(s, s.removeGroup(PRIVATE_ID))
        assertEquals(listOf(HIDDEN_ID), LauncherSettings().addGroup("G").removeGroup("g1").groups.drop(5).map { it.id })
    }

    @Test
    fun setInGroupAddsOnceAndRemoves() {
        val k = key("Chess")
        val s = LauncherSettings().addGroup("G").setInGroup("g1", k, true).setInGroup("g1", k, true)
        assertEquals(listOf(k), s.groups.first { it.id == "g1" }.apps)
        assertEquals(emptyList<String>(), s.setInGroup("g1", k, false).groups.first { it.id == "g1" }.apps)
        assertEquals(s, s.setInGroup(PERSONAL_ID, k, true).setInGroup(WORK_ID, k, true).setInGroup(PRIVATE_ID, k, true))
    }

    private val bank = AppEntry("Bank", "bank", "Main", profile = 12L, privateSpace = true)
    private val withPrivate = visibleApps(
        entries + listOf(bank, AppEntry("Vpn", "vpn", "Main", profile = 12L, privateSpace = true)),
        selfPackage = "self",
        homeClass = "self.Main",
    ).filter { it.label != "Atlas" && it.label != "Bingo" && it.label != "Zombies" }

    @Test
    fun eachBuiltInGroupHoldsOnlyItsOwnProfilesApps() {
        val s = LauncherSettings()
        assertEquals(listOf("Chess", "Ludo", "Mail"), names(s.groups.appsOf(PERSONAL_ID, withPrivate)))
        assertEquals(listOf("Mail*"), names(s.groups.appsOf(WORK_ID, withPrivate)))
        assertEquals(listOf("Bank", "Vpn"), names(s.groups.appsOf(PRIVATE_ID, withPrivate)))
    }

    @Test
    fun aPrivateAppNeverJoinsAnOwnGroup() {
        val s = LauncherSettings().addGroup("G")
        assertEquals(s, s.setInGroup("g1", bank.key, true, privateApp = true))
        val held = s.setInGroup("g1", key("Chess"), true)
        assertEquals(held, held.setInGroup("g1", key("Chess"), false, privateApp = true))
    }

    @Test
    fun groupsHoldingListsOwnGroupsWithTheApp() {
        val k = key("Chess")
        val s = LauncherSettings().addGroup("A").addGroup("B").addGroup("C").setInGroup("g1", k, true).setInGroup("g3", k, true)
        assertEquals(listOf("g1", "g3"), s.groupsHolding(k))
        assertEquals(emptyList<String>(), s.groupsHolding(key("Ludo")))
    }

    private fun lists(s: LauncherSettings, vararg ids: String) = s.setBoxGroups(ALL_APPS_BOX_ID, ids.toList())

    @Test
    fun shownGroupsFollowTheOrderOfTheListNotOfGroups() {
        val s = lists(LauncherSettings().addGroup("Games"), "g1", "personal")
        assertEquals(listOf("g1", "personal"), s.shownGroups(ALL_APPS_BOX_ID, hasWorkProfile = true).map { it.id })
    }

    @Test
    fun shownGroupsDropWorkWithoutAWorkProfile() {
        val s = lists(LauncherSettings(), "personal", "work")
        assertEquals(listOf("personal", "work"), s.shownGroups(ALL_APPS_BOX_ID, true).map { it.id })
        assertEquals(listOf("personal"), s.shownGroups(ALL_APPS_BOX_ID, false).map { it.id })
    }

    @Test
    fun aWorkOnlyListShowsPersonalWithoutAWorkProfile() {
        val s = lists(LauncherSettings(), "work")
        assertEquals(listOf("work"), s.shownGroups(ALL_APPS_BOX_ID, true).map { it.id })
        assertEquals(listOf("personal"), s.shownGroups(ALL_APPS_BOX_ID, false).map { it.id })
    }

    @Test
    fun shownGroupsShowPrivateSpaceOnlyWhenItExistsAndIsNotHiddenWhileLocked() {
        val s = LauncherSettings()
        fun shown(settings: LauncherSettings, exists: Boolean, locked: Boolean) =
            settings.shownGroups(ALL_APPS_BOX_ID, hasWorkProfile = true, privateSpace = PrivateSpaceState(exists, locked)).map { it.id }
        assertEquals(listOf("personal", "work"), shown(s, exists = false, locked = false))
        assertEquals(listOf("personal", "work"), s.shownGroups(ALL_APPS_BOX_ID, hasWorkProfile = true).map { it.id })
        assertEquals(listOf("personal", "work", "private"), shown(s, exists = true, locked = false))
        assertEquals(listOf("personal", "work", "private"), shown(s, exists = true, locked = true))
        val hiding = s.setHidePrivateSpaceWhenLocked(true)
        assertEquals(listOf("personal", "work"), shown(hiding, exists = true, locked = true))
        assertEquals(listOf("personal", "work", "private"), shown(hiding, exists = true, locked = false))
    }

    @Test
    fun recentAndNewAreBuiltInDynamicGroupsAfterPrivateSpace() {
        val groups = LauncherSettings().groups
        assertEquals(listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID, RECENT_ID, NEW_ID, HIDDEN_ID), groups.map { it.id })
        assertEquals(DynamicRule(AppOrder.RecentlyUsed, AppOrder.RecentlyUsed, 8, DEFAULT_DYNAMIC_SOURCES), groups[3].dynamic)
        assertEquals(DynamicRule(AppOrder.NewestInstalled, AppOrder.NewestInstalled, 8, DEFAULT_DYNAMIC_SOURCES), groups[4].dynamic)
        assertEquals(listOf("Recent", "New"), groups.drop(3).take(2).map { it.name })
        assertEquals(listOf(false, false, false, true, true, false), groups.map { it.isDynamic })
        assertEquals(emptyList<String>(), groups[3].apps)
    }

    @Test
    fun recentAndNewCanBeRenamedButNotRemoved() {
        val s = LauncherSettings().renameGroup(RECENT_ID, "Lately").renameGroup(NEW_ID, "Fresh")
        assertEquals(listOf("Lately", "Fresh"), s.groups.filter { it.isDynamic }.map { it.name })
        assertEquals(s, s.removeGroup(RECENT_ID).removeGroup(NEW_ID))
        assertEquals(DEFAULT_GROUPS[3].dynamic, s.groups.first { it.id == RECENT_ID }.dynamic)
    }

    @Test
    fun addDynamicGroupGoesBeforeHiddenWithTheDefaultRuleAndNumbersLikeAddGroup() {
        val s = LauncherSettings().addGroup("Games").addDynamicGroup("Often")
        assertEquals(listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID, RECENT_ID, NEW_ID, "g1", "g2", HIDDEN_ID), s.groups.map { it.id })
        assertEquals(AppGroup("g2", "Often", dynamic = DynamicRule(AppOrder.RecentlyUsed, AppOrder.RecentlyUsed, 8, DEFAULT_DYNAMIC_SOURCES)), s.groups[6])
        assertEquals(s, s.addDynamicGroup("  "))
    }

    @Test
    fun setDynamicRuleClampsMaxAndCleansSources() {
        val s = LauncherSettings().addGroup("Games").addDynamicGroup("Often").addDynamicGroup("Other")
        fun rule(set: LauncherSettings, id: String = "g2") = set.groups.first { it.id == id }.dynamic!!
        val wide = s.setDynamicRule("g2", DynamicRule(AppOrder.MostUsed, AppOrder.NameZA, 99))
        assertEquals(DynamicRule(AppOrder.MostUsed, AppOrder.NameZA, 30, DEFAULT_DYNAMIC_SOURCES), rule(wide))
        assertEquals(1, rule(s.setDynamicRule("g2", DynamicRule(AppOrder.MostUsed, AppOrder.MostUsed, -4))).max)
        // Unknown and dynamic sources go, the rest come in groups order.
        val cleaned = s.setDynamicRule("g2", DynamicRule(AppOrder.NameAZ, AppOrder.NameAZ, 5, listOf("g1", "nope", "g3", RECENT_ID, WORK_ID, "g2")))
        assertEquals(listOf(WORK_ID, "g1"), rule(cleaned).sources)
        // Nothing left gives the default sources.
        assertEquals(DEFAULT_DYNAMIC_SOURCES, rule(s.setDynamicRule("g2", DynamicRule(AppOrder.NameAZ, AppOrder.NameAZ, 5, listOf("nope", RECENT_ID)))).sources)
        assertEquals(DEFAULT_DYNAMIC_SOURCES, rule(s.setDynamicRule("g2", DynamicRule(AppOrder.NameAZ, AppOrder.NameAZ, 5, emptyList()))).sources)
        // Built-in dynamic groups take a rule too; the other group is untouched.
        assertEquals(AppOrder.NameAZ, rule(wide.setDynamicRule(RECENT_ID, DynamicRule(AppOrder.NameAZ, AppOrder.NameAZ)), RECENT_ID).pickBy)
        assertEquals(rule(s, "g3"), rule(wide, "g3"))
    }

    @Test
    fun setDynamicRuleDoesNothingOnAManualOrUnknownGroup() {
        val s = LauncherSettings().addGroup("Games")
        val rule = DynamicRule(AppOrder.NameAZ, AppOrder.NameAZ, 5)
        assertEquals(s, s.setDynamicRule("g1", rule))
        assertEquals(s, s.setDynamicRule(PERSONAL_ID, rule))
        assertEquals(s, s.setDynamicRule(HIDDEN_ID, rule))
        assertEquals(s, s.setDynamicRule("nope", rule))
    }

    @Test
    fun appsOfADynamicGroupFollowsItsRuleAndHistory() {
        val s = LauncherSettings()
        val history = AppHistory(lastUsed = mapOf(key("Ludo") to 20L, key("Atlas") to 30L))
        assertEquals(listOf("Atlas", "Ludo"), names(s.groups.appsOf(RECENT_ID, entries, history)))
        assertEquals(emptyList<String>(), names(s.groups.appsOf(RECENT_ID, entries)))
        // Not-dynamic groups ignore the history.
        assertEquals(names(s.groups.appsOf(PERSONAL_ID, entries)), names(s.groups.appsOf(PERSONAL_ID, entries, history)))
    }

    @Test
    fun setInGroupIgnoresADynamicGroupAndGroupsHoldingNeverNamesOne() {
        val s = LauncherSettings().addDynamicGroup("Often")
        assertEquals(s, s.setInGroup(RECENT_ID, key("Chess"), true))
        assertEquals(s, s.setInGroup("g1", key("Chess"), true))
        val hand = s.copy(groups = s.groups.map { if (it.id == "g1") it.copy(apps = listOf(key("Chess"))) else it })
        assertEquals(emptyList<String>(), hand.groupsHolding(key("Chess")))
    }

    @Test
    fun menuGroupsAreYourOwnManualGroupsThenHidden() {
        val s = LauncherSettings().addGroup("Games").addDynamicGroup("Often").addGroup("Reading")
        assertEquals(listOf("g1", "g3", HIDDEN_ID), s.menuGroups().map { it.id })
        assertEquals(listOf(HIDDEN_ID), LauncherSettings().menuGroups().map { it.id })
    }

    @Test
    fun removingAManualGroupDropsItFromEveryRulesSources() {
        val s = LauncherSettings().addGroup("Games").addGroup("Reading").addDynamicGroup("Often")
            .setDynamicRule("g3", DynamicRule(AppOrder.NameAZ, AppOrder.NameAZ, 5, listOf("g1", "g2", WORK_ID)))
            .setDynamicRule(RECENT_ID, DynamicRule(AppOrder.RecentlyUsed, AppOrder.RecentlyUsed, 8, listOf("g1")))
        val removed = s.removeGroup("g1")
        assertEquals(listOf(WORK_ID, "g2"), removed.groups.first { it.id == "g3" }.dynamic!!.sources)
        assertEquals(DEFAULT_DYNAMIC_SOURCES, removed.groups.first { it.id == RECENT_ID }.dynamic!!.sources)
        assertEquals(DEFAULT_GROUPS[4].dynamic, removed.groups.first { it.id == NEW_ID }.dynamic)
    }

    @Test
    fun removingADynamicGroupDropsItFromListBoxesLikeAnyGroup() {
        val s = LauncherSettings().addDynamicGroup("Often").setBoxGroups(ALL_APPS_BOX_ID, listOf("g1", PERSONAL_ID))
        val removed = s.removeGroup("g1")
        assertEquals(listOf("g1", PERSONAL_ID), (s.appBoxes[0].kind as AppBoxKind.List).groups)
        assertEquals(listOf(PERSONAL_ID), (removed.appBoxes[0].kind as AppBoxKind.List).groups)
        assertEquals(listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID, RECENT_ID, NEW_ID, HIDDEN_ID), removed.groups.map { it.id })
    }

    @Test
    fun aListBoxShowsDynamicGroupsAndHiddenInItsOwnOrder() {
        val s = lists(LauncherSettings().addGroup("Games").addDynamicGroup("Often"), HIDDEN_ID, "g1", PERSONAL_ID, "g2", NEW_ID, RECENT_ID)
        assertEquals(
            listOf(HIDDEN_ID, "g1", PERSONAL_ID, "g2", NEW_ID, RECENT_ID),
            s.shownGroups(ALL_APPS_BOX_ID, hasWorkProfile = true).map { it.id },
        )
        val after = lists(LauncherSettings(), PERSONAL_ID, RECENT_ID)
        assertEquals(listOf(PERSONAL_ID, RECENT_ID), after.shownGroups(ALL_APPS_BOX_ID, hasWorkProfile = true).map { it.id })
    }

    @Test
    fun idleGroupsFilterLikeShownGroupsInTheirOwnOrderWithNoPersonalFallback() {
        val s = LauncherSettings().addGroup("Mine").setBoxGroups(ALL_APPS_BOX_ID, listOf(PERSONAL_ID, "g1"))
        fun idle(settings: LauncherSettings, work: Boolean = true, exists: Boolean = true, locked: Boolean = false) =
            settings.idleGroups(ALL_APPS_BOX_ID, work, PrivateSpaceState(exists, locked)).map { it.id }
        assertEquals(emptyList<String>(), idle(s))
        val on = s.setBoxIdleGroups(ALL_APPS_BOX_ID, listOf(HIDDEN_ID, "g1", PRIVATE_ID, WORK_ID, RECENT_ID))
        assertEquals(listOf(HIDDEN_ID, "g1", PRIVATE_ID, WORK_ID, RECENT_ID), idle(on))
        assertEquals(listOf(HIDDEN_ID, "g1", PRIVATE_ID, RECENT_ID), idle(on, work = false))
        assertEquals(listOf(HIDDEN_ID, "g1", WORK_ID, RECENT_ID), idle(on, exists = false))
        val hiding = on.setHidePrivateSpaceWhenLocked(true)
        assertEquals(listOf(HIDDEN_ID, "g1", WORK_ID, RECENT_ID), idle(hiding, locked = true))
        assertEquals(listOf(HIDDEN_ID, "g1", PRIVATE_ID, WORK_ID, RECENT_ID), idle(hiding, locked = false))
        val onlyWork = s.setBoxIdleGroups(ALL_APPS_BOX_ID, listOf(WORK_ID))
        assertEquals(emptyList<String>(), idle(onlyWork, work = false))
        assertEquals(emptyList<String>(), onlyWork.idleGroups("zzz", true).map { it.id })
    }

    private val site = Section.Shortcut("web", "site/1", "Site")
    private val mom = Section.Shortcut("contacts", "mom", "Mom", profile = 10L)

    private fun withMixedGroup(): LauncherSettings = LauncherSettings().addGroup("Games")
        .setInGroup("g1", key("Chess"), true).setShortcutInGroup("g1", site, true).setInGroup("g1", key("Ludo"), true)

    @Test
    fun shortcutInGroupJoinsOnceLeavesAndIsRefusedByEveryOtherGroup() {
        val s = LauncherSettings().addGroup("Games").setShortcutInGroup("g1", site, true).setShortcutInGroup("g1", site.copy(label = "Again"), true)
        assertEquals(listOf(site), s.groups.first { it.id == "g1" }.shortcuts)
        assertEquals(listOf(shortcutMemberKey(site.key)), s.groups.first { it.id == "g1" }.apps)
        val gone = s.setShortcutInGroup("g1", site, false)
        assertEquals(AppGroup("g1", "Games"), gone.groups.first { it.id == "g1" })
        val dyn = LauncherSettings().addDynamicGroup("Dyn")
        listOf(PERSONAL_ID, WORK_ID, PRIVATE_ID, HIDDEN_ID, RECENT_ID, NEW_ID, "g1").forEach { id ->
            assertEquals(id, dyn.groups, dyn.setShortcutInGroup(id, site, true).groups)
        }
        assertEquals(s, s.setShortcutInGroup("g1", mom, true, privateShortcut = true))
    }

    @Test
    fun moveGroupMemberMovesAShortcutBeforeAnAppAndAnAppLastAndIgnoresBadMoves() {
        val s = withMixedGroup()
        val member = shortcutMemberKey(site.key)
        fun order(x: LauncherSettings) = x.groups.first { it.id == "g1" }.apps
        assertEquals(listOf(member, key("Chess"), key("Ludo")), order(s.moveGroupMember("g1", member, key("Chess"))))
        assertEquals(listOf(key("Chess"), key("Ludo"), member), order(s.moveGroupMember("g1", member, null)))
        assertEquals(listOf(member, key("Ludo"), key("Chess")), order(s.moveGroupMember("g1", key("Chess"), null)))
        assertEquals(s, s.moveGroupMember("zzz", member, null))
        assertEquals(s, s.moveGroupMember("g1", "nope", null))
        assertEquals(s, s.moveGroupMember("g1", member, member))
        assertEquals(s, s.moveGroupMember("g1", member, "nope"))
    }

    @Test
    fun itemsOfGivesAppsAndShortcutsInGroupOrderForAnOwnGroupAndOnlyAppsElsewhere() {
        val s = withMixedGroup()
        val items = s.groups.itemsOf("g1", entries)
        assertEquals(listOf(key("Chess"), "shortcut", key("Ludo")), items.map { (it as? GroupItem.App)?.entry?.key ?: "shortcut" })
        assertEquals(site, (items[1] as GroupItem.Shortcut).shortcut)
        assertEquals(s.groups.appsOf(PERSONAL_ID, entries).map { GroupItem.App(it) }, s.groups.itemsOf(PERSONAL_ID, entries))
        val hidden = s.setInGroup(HIDDEN_ID, key("Chess"), true).groups.itemsOf("g1", entries)
        assertEquals(listOf("shortcut", key("Ludo")), hidden.map { (it as? GroupItem.App)?.entry?.key ?: "shortcut" })
    }

    @Test
    fun shortcutMemberKeysRoundTripAndNeverLookLikeAppKeys() {
        val tricky = ShortcutKey("com.x", "a/b@c:d", null)
        val work = ShortcutKey("com.x", "a/b@c:d", 10L)
        assertEquals(tricky, parseShortcutMember(shortcutMemberKey(tricky)))
        assertEquals(work, parseShortcutMember(shortcutMemberKey(work)))
        assertNull(parseShortcutMember(key("Chess")))
        assertNull(parseShortcutMember(key("Mail", work = true)))
        assertTrue(entries.none { it.key == shortcutMemberKey(tricky) || it.key == shortcutMemberKey(work) })
    }
}
