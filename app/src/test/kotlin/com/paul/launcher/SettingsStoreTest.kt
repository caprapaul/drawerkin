package com.paul.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsStoreTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("settings-test", Context.MODE_PRIVATE)

    private val custom = LauncherSettings(
        themeMode = ThemeMode.Light,
        drawers = listOf(
            DEFAULT_HOME.copy(grid = DrawerGrid(IconSize.Small, showLabels = false)),
            DEFAULT_DRAWER.copy(background = DrawerBackground.Solid(0x123456), grid = DrawerGrid(IconSize.Large)),
        ),
    ).pinApp(HOME_ID, "a/A")!!

    /** A v1 file: the Apps drawer on SwipeUp holding a 160 dp widget, plus a drawer on SwipeLeft. */
    private val v1 = JSONObject()
        .put("v", 1)
        .put("columns", "Six")
        .put("iconSize", "Medium")
        .put("showLabels", true)
        .put(
            "drawers",
            JSONArray()
                .put(
                    JSONObject().put("id", "apps").put("name", "Apps").put("gesture", "SwipeUp")
                        .put("background", JSONObject().put("type", "theme"))
                        .put(
                            "sections",
                            JSONArray().put(JSONObject().put("type", "search"))
                                .put(JSONObject().put("type", "widget").put("appWidgetId", 7).put("heightDp", 160)),
                        ),
                )
                .put(JSONObject().put("id", "d1").put("name", "Tools").put("gesture", "SwipeLeft")),
        )
        .toString()

    /** A v2 file: one grid at the top (Six, Small, no labels) and the Apps drawer holding a 2 × 3 widget. */
    private val v2 = JSONObject()
        .put("v", 2)
        .put("columns", "Six")
        .put("iconSize", "Small")
        .put("showLabels", false)
        .put("themeMode", "Dark")
        .put(
            "drawers",
            JSONArray()
                .put(JSONObject().put("id", HOME_ID).put("name", "Home").put("gestures", JSONObject().put("SwipeUp", "apps")))
                .put(
                    JSONObject().put("id", "apps").put("name", "Apps").put("gestures", JSONObject().put("SwipeDown", HOME_ID))
                        .put(
                            "sections",
                            JSONArray().put(JSONObject().put("type", "widget").put("appWidgetId", 7).put("rows", 2).put("cols", 3)),
                        ),
                ),
        )
        .toString()

    /** A v3 file: Apps with Search and All apps on an Auto grid, Home empty. */
    private val v3 = JSONObject()
        .put("v", 3)
        .put(
            "drawers",
            JSONArray()
                .put(JSONObject().put("id", HOME_ID).put("name", "Home").put("gestures", JSONObject().put("SwipeUp", "apps")))
                .put(
                    JSONObject().put("id", "apps").put("name", "Apps").put("gestures", JSONObject().put("SwipeDown", HOME_ID))
                        .put("grid", JSONObject().put("columns", "Auto").put("iconSize", "Medium").put("showLabels", true))
                        .put("sections", JSONArray().put(JSONObject().put("type", "search")).put(JSONObject().put("type", "allApps"))),
                ),
        )
        .toString()

    private fun LauncherSettings.sections(index: Int) = drawers[index].items.inReadingOrder().map { it.section }

    @Before
    fun clear() {
        prefs.edit().clear().commit()
    }

    @Test
    fun noFileOnAPhoneScreenGivesAppsWithAllAppsReachingTheLastRow() {
        for (screen in listOf(ScreenDp(411, 860), ScreenDp(360, 640))) {
            val rows = autoGridSize(screen).second
            val allApps = SettingsStore(prefs).load(screen).drawers[1].items.first { it.section == ALL_APPS_ITEM }
            assertEquals(rows, allApps.row + allApps.height)
            // The fallback for settings that can't be read is sized the same way.
            prefs.edit().putString("settings", "not json").commit()
            val fallback = SettingsStore(prefs).load(screen).drawers[1].items.first { it.section == ALL_APPS_ITEM }
            assertEquals(rows, fallback.row + fallback.height)
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun defaultsWhenNothingSaved() {
        assertEquals(LauncherSettings(), SettingsStore(prefs).load())
        // Nothing to migrate, so nothing is written.
        assertFalse(prefs.contains("settings"))
    }

    @Test
    fun saveThenLoad() {
        val store = SettingsStore(prefs)
        store.save(custom)
        assertEquals(custom, store.load())
    }

    @Test
    fun survivesNewInstance() {
        SettingsStore(prefs).save(custom)
        assertEquals(custom, SettingsStore(prefs).load())
    }

    @Test
    fun v1AndPinsMigrateOnce() {
        prefs.edit().putString("settings", v1).putString("pinned", "b/B\na/A\nc/C").commit()

        val loaded = SettingsStore(prefs).load()

        val home = loaded.drawers[0]
        assertEquals(HOME_ID, home.id)
        // Packed in the file's six columns, then in units: a/A, at unit 4, overlaps b/B, and the first place it fits is
        // after c/C at unit 8.
        assertEquals(listOf(Section.App("b/B"), Section.App("c/C"), Section.App("a/A")), loaded.sections(0))
        assertEquals(mapOf(Gesture.SwipeUp to "apps", Gesture.SwipeLeft to "d1"), home.gestures)
        // Search one row of 84.4 dp (5 units), the 160 dp widget two (unit 5 to 16), across the 24 units.
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 5), GridItem(Section.Widget(7), 0, 5, 24, 11)), loaded.drawers[1].items)
        assertEquals(mapOf(Gesture.SwipeRight to HOME_ID), loaded.drawers[2].gestures)
        val grid = DrawerGrid(IconSize.Medium, showLabels = true)
        assertEquals(listOf(grid, grid, grid), loaded.drawers.map { it.grid })
        // Saved as the current version and the old pins are gone.
        assertNull(prefs.getString("pinned", null))
        assertEquals(SETTINGS_VERSION, settingsVersion(prefs.getString("settings", null)))
        assertEquals(loaded, parseSettings(prefs.getString("settings", null)))
        assertEquals(loaded, SettingsStore(prefs).load())
    }

    @Test
    fun v1WithoutPinsMigrates() {
        prefs.edit().putString("settings", v1).commit()

        val loaded = SettingsStore(prefs).load()

        assertEquals(emptyList<GridItem>(), loaded.drawers[0].items)
        assertEquals(SETTINGS_VERSION, settingsVersion(prefs.getString("settings", null)))
    }

    @Test
    fun unreadableV2IsNotOverwritten() {
        val broken = """{"v":2,"drawers":"nope"}"""
        prefs.edit().putString("settings", broken).commit()

        val loaded = SettingsStore(prefs).load()

        assertEquals(LauncherSettings(), loaded)
        assertEquals(broken, prefs.getString("settings", null))
    }

    @Test
    fun v2WithStalePinsKeepsHomeAndDropsTheKey() {
        val v2 = LauncherSettings().toJson().replace("\"v\":$SETTINGS_VERSION", "\"v\":2")
        prefs.edit().putString("settings", v2).putString("pinned", "z/Z").commit()

        val loaded = SettingsStore(prefs).load()

        assertEquals(2, settingsVersion(v2))
        assertEquals(LauncherSettings().drawers[0].items, loaded.drawers[0].items)
        assertNull(prefs.getString("pinned", null))
    }

    @Test
    fun pinsWithoutSettings() {
        prefs.edit().putString("pinned", "b/B\na/A").commit()

        val loaded = SettingsStore(prefs).load()

        assertEquals(LauncherSettings().pinApp(HOME_ID, "b/B")!!.pinApp(HOME_ID, "a/A")!!, loaded)
        assertNull(prefs.getString("pinned", null))
        assertEquals(loaded, SettingsStore(prefs).load())
    }

    @Test
    fun v2MigratesOnce() {
        prefs.edit().putString("settings", v2).commit()

        val loaded = SettingsStore(prefs).load()

        val grid = DrawerGrid(IconSize.Small, showLabels = false)
        assertEquals(listOf(grid, grid), loaded.drawers.map { it.grid })
        // 3 of 6 columns and 2 of 15 rows of 56.3 dp: 12 by 7 units.
        assertEquals(listOf(GridItem(Section.Widget(7), 0, 0, 12, 7)), loaded.drawers[1].items)
        assertEquals(ThemeMode.Dark, loaded.themeMode)
        // Saved back as the current version, the grid on the drawers only.
        val saved = JSONObject(prefs.getString("settings", null)!!)
        assertEquals(SETTINGS_VERSION, saved.getInt("v"))
        assertFalse(saved.has("columns"))
        assertFalse(saved.has("iconSize"))
        assertFalse(saved.has("showLabels"))
        assertEquals(loaded, parseSettings(saved.toString()))
        assertEquals(loaded, SettingsStore(prefs).load())
    }

    @Test
    fun v3MigratesForTheScreenOnce() {
        prefs.edit().putString("settings", v3).commit()

        // 600 × 500 dp: 6 columns and 5 rows of 96.8 dp, then 36 by 30 units.
        val loaded = SettingsStore(prefs).load(ScreenDp(600, 500))

        assertEquals(listOf(GridItem(Section.Search, 0, 0, 36, 6), GridItem(ALL_APPS_ITEM, 0, 6, 36, 24)), loaded.drawers[1].items)
        assertEquals(SETTINGS_VERSION, settingsVersion(prefs.getString("settings", null)))
        val saved = prefs.getString("settings", null)
        assertEquals(loaded, parseSettings(saved))
        // Saved once: another screen loads the cells as they were saved.
        assertEquals(loaded, SettingsStore(prefs).load(ScreenDp(411, 860)))
        assertEquals(saved, prefs.getString("settings", null))
    }

    @Test
    fun v5LoadsWithItsSearchOnEveryDrawerAndSavesBackAsTheCurrentVersion() {
        val json = v5SettingsJson(custom) { put("searchEngine", "Bing").put("customSearchUrl", "https://kagi.com/search?q=%s") }
        prefs.edit().putString("settings", json).commit()

        val loaded = SettingsStore(prefs).load()
        val search = SearchConfig(SearchEngine.Bing, "https://kagi.com/search?q=%s")
        assertEquals(listOf(search, search), loaded.drawers.map { it.search })
        // Home's one app keeps its cell and size: a Small app without labels on the old grid is 5 × 4 units on the new.
        assertEquals(custom.drawers[0].copy(search = search), loaded.drawers[0])
        assertEquals(custom.drawers.map { it.id to it.grid }, loaded.drawers.map { it.id to it.grid })
        SettingsStore(prefs).save(loaded)
        val saved = JSONObject(prefs.getString("settings", null)!!)
        assertEquals(7, saved.getInt("v"))
        assertFalse(saved.has("searchEngine"))
        assertEquals(loaded, SettingsStore(prefs).load())
    }

    @Test
    fun currentVersionIgnoresLeftoverPins() {
        SettingsStore(prefs).save(custom)
        prefs.edit().putString("pinned", "z/Z").commit()

        assertEquals(custom, SettingsStore(prefs).load())
    }

    @Test
    fun unreadableOrNewerSettingsAreKeptWithPins() {
        for (saved in listOf("not json", JSONObject().put("v", SETTINGS_VERSION + 1).toString(), JSONObject(v3).put("v", SETTINGS_VERSION + 1).toString())) {
            prefs.edit().clear().putString("settings", saved).putString("pinned", "z/Z").commit()

            assertEquals(LauncherSettings(), SettingsStore(prefs).load())
            assertEquals(saved, prefs.getString("settings", null))
            assertEquals("z/Z", prefs.getString("pinned", null))
        }
    }

    @Test
    fun savedReadableFollowsTheFileTheStoreSaves() {
        val shared = RuntimeEnvironment.getApplication().getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
        shared.edit().clear().commit()
        val store = SettingsStore(shared)
        assertTrue(store.savedReadable())
        store.save(custom)
        assertTrue(store.savedReadable())
        val key = shared.all.keys.single()
        shared.edit().putString(key, "{not json").commit()
        assertFalse(store.savedReadable())
        shared.edit().putString(key, JSONObject().put("v", SETTINGS_VERSION + 1).put("drawers", JSONArray()).toString()).commit()
        assertFalse(store.savedReadable())
    }
}
