package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class DynamicGroupsTest {
    private val now = 1_000_000L

    /** Labels with their install time; ids are lowercase package names. */
    private val entries = listOf(
        AppEntry("Chess", "chess", "Main", installedAt = 300),
        AppEntry("bingo", "bingo", "Main", installedAt = 100),
        AppEntry("Atlas", "atlas", "Main", installedAt = 500),
        AppEntry("Darts", "darts", "Main", installedAt = 400),
        AppEntry("Echo", "echo", "Main", installedAt = 200),
    )

    private fun key(label: String) = entries.first { it.label == label }.key

    private val history = AppHistory(
        lastUsed = mapOf(key("Chess") to now - 10, key("bingo") to now - 50, key("Atlas") to now - 30),
        opens = mapOf(key("Chess") to 2, key("bingo") to 9, key("Atlas") to 2),
    )

    private fun dynamic(pick: AppOrder, show: AppOrder = pick, max: Int = 8, sources: List<String> = DEFAULT_DYNAMIC_SOURCES) =
        AppGroup("d", "D", dynamic = DynamicRule(pick, show, max, sources))

    private fun shown(group: AppGroup, groups: List<AppGroup> = DEFAULT_GROUPS + group, apps: List<AppEntry> = entries, h: AppHistory = history) =
        groups.dynamicApps(group, apps, h).map { it.label }

    @Test
    fun recentlyUsedIsNewestFirstAndLeavesOutAppsNeverOpened() {
        assertEquals(listOf("Chess", "Atlas", "bingo"), shown(dynamic(AppOrder.RecentlyUsed)))
    }

    @Test
    fun mostUsedIsHighestFirstTiesByLabelAndLeavesOutAppsNeverOpened() {
        assertEquals(listOf("bingo", "Atlas", "Chess"), shown(dynamic(AppOrder.MostUsed)))
    }

    @Test
    fun leastRecentlyUsedPutsNeverOpenedAppsFirstThenTheOldest() {
        assertEquals(listOf("Darts", "Echo", "bingo", "Atlas", "Chess"), shown(dynamic(AppOrder.LeastRecentlyUsed)))
    }

    @Test
    fun leastUsedPutsNeverOpenedAppsFirstThenTheFewest() {
        assertEquals(listOf("Darts", "Echo", "Atlas", "Chess", "bingo"), shown(dynamic(AppOrder.LeastUsed)))
    }

    @Test
    fun newestAndOldestInstalledGoByInstallTime() {
        assertEquals(listOf("Atlas", "Darts", "Chess", "Echo", "bingo"), shown(dynamic(AppOrder.NewestInstalled)))
        assertEquals(listOf("bingo", "Echo", "Chess", "Darts", "Atlas"), shown(dynamic(AppOrder.OldestInstalled)))
    }

    @Test
    fun nameOrdersIgnoreCase() {
        assertEquals(listOf("Atlas", "bingo", "Chess", "Darts", "Echo"), shown(dynamic(AppOrder.NameAZ)))
        assertEquals(listOf("Echo", "Darts", "Chess", "bingo", "Atlas"), shown(dynamic(AppOrder.NameZA)))
    }

    @Test
    fun tiesGoByLabelThenKey() {
        val twins = listOf(
            AppEntry("Mail", "m2", "Main", installedAt = 5),
            AppEntry("Mail", "m1", "Main", installedAt = 5),
            AppEntry("Calc", "c", "Main", installedAt = 5),
        )
        val got = DEFAULT_GROUPS.plus(dynamic(AppOrder.NewestInstalled)).dynamicApps(dynamic(AppOrder.NewestInstalled), twins, AppHistory.EMPTY)
        assertEquals(listOf("c", "m1", "m2"), got.map { it.packageName })
        val same = AppHistory(opens = mapOf(twins[0].key to 3, twins[1].key to 3))
        val used = DEFAULT_GROUPS.plus(dynamic(AppOrder.MostUsed)).dynamicApps(dynamic(AppOrder.MostUsed), twins, same)
        assertEquals(listOf("m1", "m2"), used.map { it.packageName })
    }

    @Test
    fun maxKeepsTheFirstByPickByThenShowByReordersThem() {
        val group = dynamic(AppOrder.RecentlyUsed, AppOrder.NameAZ, max = 2)
        assertEquals(listOf("Atlas", "Chess"), shown(group))
        assertEquals(listOf("Chess", "Atlas"), shown(dynamic(AppOrder.RecentlyUsed, AppOrder.RecentlyUsed, max = 2)))
    }

    @Test
    fun maxIsHeldToTheAllowedRange() {
        assertEquals(1, shown(dynamic(AppOrder.NameAZ, max = 0)).size)
        assertEquals(5, shown(dynamic(AppOrder.NameAZ, max = 99)).size)
    }

    private val games = AppGroup("g1", "Games", listOf("chess/Main", "echo/Main"))

    @Test
    fun sourcesAreUnitedWithoutRepeats() {
        val pool = AppEntry("Mail", "mail", "Main", profile = 10L, installedAt = 50)
        val all = entries + pool
        val group = dynamic(AppOrder.NameAZ, sources = listOf(PERSONAL_ID, "g1", WORK_ID))
        val groups = DEFAULT_GROUPS.dropLast(1) + games + group + DEFAULT_GROUPS.last()
        assertEquals(listOf("Atlas", "bingo", "Chess", "Darts", "Echo", "Mail"), shown(group, groups, all))
        val onlyGames = dynamic(AppOrder.NameAZ, sources = listOf("g1"))
        assertEquals(listOf("Chess", "Echo"), shown(onlyGames, DEFAULT_GROUPS.dropLast(1) + games + onlyGames + DEFAULT_GROUPS.last(), all))
    }

    @Test
    fun aHiddenAppAppearsOnlyWithHiddenAsASource() {
        val hidden = AppGroup(HIDDEN_ID, "Hidden", listOf("echo/Main"))
        val plain = dynamic(AppOrder.NameAZ)
        val withHidden = dynamic(AppOrder.NameAZ, sources = DEFAULT_DYNAMIC_SOURCES + HIDDEN_ID)
        val groups = DEFAULT_GROUPS.dropLast(1) + hidden
        assertEquals(listOf("Atlas", "bingo", "Chess", "Darts"), shown(plain, groups + plain))
        assertEquals(listOf("Echo"), shown(dynamic(AppOrder.NameAZ, sources = listOf(HIDDEN_ID)), groups + plain))
        assertEquals(listOf("Atlas", "bingo", "Chess", "Darts", "Echo"), shown(withHidden, groups + withHidden))
    }

    @Test
    fun aSourceThatNoLongerExistsOrIsDynamicAddsNothing() {
        val group = dynamic(AppOrder.NameAZ, sources = listOf("gone", RECENT_ID, "g1"))
        assertEquals(listOf("Chess", "Echo"), shown(group, DEFAULT_GROUPS.dropLast(1) + games + group))
        val self = dynamic(AppOrder.NameAZ, sources = listOf("d"))
        assertEquals(emptyList<String>(), shown(self))
    }

    @Test
    fun aManualGroupGivesNoDynamicApps() {
        assertEquals(emptyList<String>(), shown(games, DEFAULT_GROUPS + games))
    }

    @Test
    fun noHistoryLeavesRecentlyAndMostUsedEmptyButNotTheRest() {
        assertEquals(emptyList<String>(), shown(dynamic(AppOrder.RecentlyUsed), h = AppHistory.EMPTY))
        assertEquals(emptyList<String>(), shown(dynamic(AppOrder.MostUsed), h = AppHistory.EMPTY))
        assertEquals(5, shown(dynamic(AppOrder.LeastUsed), h = AppHistory.EMPTY).size)
    }

    @Test
    fun mergeTakesTheLargerValuePerKey() {
        val a = AppHistory(mapOf("x" to 5L, "y" to 9L), mapOf("x" to 1, "y" to 7))
        val b = AppHistory(mapOf("x" to 8L, "z" to 2L), mapOf("x" to 3, "z" to 4))
        assertEquals(AppHistory(mapOf("x" to 8L, "y" to 9L, "z" to 2L), mapOf("x" to 3, "y" to 7, "z" to 4)), a.merge(b))
        assertEquals(a.merge(b), b.merge(a))
        assertEquals(a, a.merge(AppHistory.EMPTY))
    }

    @Test
    fun aDynamicGroupSourcingAnOwnGroupHoldingAShortcutPicksOnlyItsApps() {
        val own = LauncherSettings().addGroup("Games").setInGroup("g1", key("Chess"), true)
            .setShortcutInGroup("g1", Section.Shortcut("web", "site", "Site"), true).groups
        val group = dynamic(AppOrder.NameAZ, sources = listOf("g1"))
        assertEquals(listOf("Chess"), shown(group, groups = own + group))
    }
}
