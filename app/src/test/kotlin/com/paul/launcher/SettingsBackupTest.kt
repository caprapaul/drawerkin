package com.paul.launcher

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsBackupTest {
    private val screen = ScreenDp(411, 860)
    private val clock = "com.example/.Clock"

    private fun withHome(vararg items: GridItem, groups: List<AppGroup> = DEFAULT_GROUPS) = LauncherSettings(
        drawers = listOf(DEFAULT_HOME.copy(items = items.toList()), defaultApps(screen)),
        groups = groups,
    )

    private fun widget(id: Int, col: Int = 0, row: Int = 0, w: Int = 2, h: Int = 2) = GridItem(Section.Widget(id), col, row, w, h)

    /** App [key] at ([col], [row]), as big as an app of the default grid. */
    private fun app(key: String, col: Int = 0, row: Int = 0) = GridItem(Section.App(key), col, row, 6, 6)

    private fun import(json: String, live: Map<Int, String> = emptyMap(), workSerial: Long? = null) =
        importSettings(json, screen, { live[it] }, workSerial)

    private fun ok(result: ImportResult) = result as ImportResult.Ok

    private fun homeItems(result: ImportResult) = ok(result).settings.drawers.first { it.id == HOME_ID }.items

    @Test
    fun exportAddsProviderToWidgetItems() {
        val json = JSONObject(exportSettings(withHome(widget(57)), { if (it == 57) clock else null }))
        assertEquals(SETTINGS_VERSION, json.getInt("v"))
        val item = json.getJSONArray("drawers").getJSONObject(0).getJSONArray("items").getJSONObject(0)
        assertEquals(clock, item.getString("provider"))
    }

    @Test
    fun exportLeavesProviderOutWhenNull() {
        val settings = withHome(widget(57))
        val json = exportSettings(settings, { null })
        assertEquals(settings.toJson(), json)
        assertFalse(json.contains("provider"))
    }

    private val kagi = SearchConfig(SearchEngine.Custom, "https://kagi.com/search?q=%s")

    /** DuckDuckGo with an own images target and YouTube off. */
    private val ddgImages = SearchConfig(SearchEngine.DuckDuckGo)
        .addSearchTarget("DDG", "https://duckduckgo.com/?q=%s&ia=images", "img").setSearchTargetEnabled("youtube", false)

    private fun rich() = LauncherSettings(
        themeMode = ThemeMode.Dark,
        wallpaperColors = false,
        themedIcons = true,
        drawers = listOf(
            DrawerConfig(
                HOME_ID, "Start", mapOf(Gesture.SwipeUp to "apps", Gesture.SwipeLeft to "d2"), DrawerBackground.Wallpaper,
                // Large apps without labels are 6 × 5 units.
                listOf(GridItem(Section.App("a/A"), 0, 0, 6, 5), widget(57, 6, 0, 18, 10), GridItem(Section.App("b/B"), 0, 5, 6, 5)),
                DrawerGrid(IconSize.Large, showLabels = false),
            ),
            DrawerConfig(
                "apps", "Apps", mapOf(Gesture.SwipeDown to HOME_ID), DrawerBackground.Solid(-0xff0100),
                listOf(GridItem(Section.Search, 0, 0, 24, 4), GridItem(ALL_APPS_ITEM, 0, 4, 24, 24), GridItem(Section.AppBox("b1"), 0, 28, 24, 12)),
                DrawerGrid(IconSize.Medium, showLabels = true),
                search = kagi,
            ),
            DrawerConfig("d2", "Wall", emptyMap(), DrawerBackground.DimmedWallpaper, emptyList(), search = ddgImages),
        ),
        groups = DEFAULT_GROUPS.dropLast(1) + AppGroup("g1", "Games", listOf("a/A", "b/B@10")) + DEFAULT_GROUPS.last(),
        appBoxes = listOf(
            ALL_APPS_BOX.copy(name = "Everything", kind = AppBoxKind.List(listOf("g1", "personal"), showAsTabs = true)),
            AppBox("b1", "Games", AppBoxKind.FreeGrid("g1", mapOf("a/A" to Cell(1, 0), "b/B@10" to Cell(0, 2))), AppBoxLook(AppBoxStyle.Card, IconSize.Small)),
            AppBox("b2", "Dock", AppBoxKind.List(listOf(WORK_ID), false), dock = DockEdge.Top, rows = 2, dockOn = listOf(HOME_ID, "d2")),
        ),
    )

    @Test
    fun roundTripKeepsEverythingAndWidgetsLive() {
        val s = rich()
        val result = import(exportSettings(s) { clock }, live = mapOf(57 to clock))
        assertEquals(ImportResult.Ok(s, 0), result)
    }

    @Test
    fun theSearchScreensSearchOnlyItemsSurviveExportAndImport() {
        val sw = GridItem(Section.SearchWith, 0, 1, 4, 2)
        val qr = GridItem(Section.QuickResults, 0, 5, 4, 1)
        val search = GridItem(Section.Search, 0, 0, 24, 4)
        val s = LauncherSettings(drawers = listOf(DEFAULT_HOME.copy(items = listOf(search), keyboard = listOf(search, sw, qr)), defaultApps(screen)))
        val back = ok(import(exportSettings(s) { clock })).settings
        assertEquals(listOf(sw, qr), back.drawers.first { it.id == HOME_ID }.searchOnlyItems())
    }

    @Test
    fun searchEngineAndCustomUrlSurviveExportAndImport() {
        val s = LauncherSettings().updateSearch("apps") { kagi }.updateSearch(HOME_ID) { SearchConfig(SearchEngine.Bing) }
        val back = ok(import(exportSettings(s) { clock })).settings
        assertEquals(kagi, back.searchOf("apps"))
        assertEquals(SearchConfig(SearchEngine.Bing), back.searchOf(HOME_ID))
    }

    @Test
    fun perDrawerSearchSurvivesExportAndImport() {
        val back = ok(import(exportSettings(rich()) { clock }, live = mapOf(57 to clock))).settings
        assertEquals(listOf(SearchConfig(), kagi, ddgImages), back.drawers.map { it.search })
    }

    @Test
    fun aV5BackupsSearchGoesOntoEveryDrawer() {
        val json = v5SettingsJson(rich()) {
            put("searchEngine", "DuckDuckGo")
            put("customSearchUrl", "")
            put("searchTargets", JSONArray(ddgImages.targets.map { it.json() }))
        }
        val back = ok(import(json, live = mapOf(57 to clock))).settings
        assertEquals(listOf(ddgImages, ddgImages, ddgImages), back.drawers.map { it.search })
        // The boxes come back; their rows follow the places a version 5 grid gave them.
        assertEquals(rich().appBoxes.map { it.id to it.kind }, back.appBoxes.map { it.id to it.kind })
    }

    @Test
    fun boxesAreExportedAndImported() {
        val json = JSONObject(exportSettings(rich()) { clock })
        assertEquals(3, json.getJSONArray("appBoxes").length())
        assertEquals("Everything", json.getJSONArray("appBoxes").getJSONObject(0).getString("name"))
        assertEquals(rich().appBoxes, ok(import(json.toString(), live = mapOf(57 to clock))).settings.appBoxes)
    }

    /** Drawer item [type] at ([col], [row]), [w] by [h], as a file saves it. */
    private fun itemJson(type: String, col: Int, row: Int, w: Int, h: Int) = JSONObject().put("type", type).put("col", col).put("row", row).put("w", w).put("h", h)

    @Test
    fun anOldBackupMigratesToTheBuiltInBox() {
        val old = JSONObject(exportSettings(rich()) { clock }).put("v", 4)
        old.remove("appBoxes")
        val apps = old.getJSONArray("drawers").getJSONObject(1)
        apps.put("listGroups", JSONArray(listOf("g1")))
        apps.put("grid", JSONObject().put("columns", "Five").put("rows", "Eight").put("iconSize", "Medium").put("showLabels", true))
        apps.put(
            "items",
            JSONArray().put(itemJson("search", 0, 0, 5, 1)).put(itemJson("allApps", 0, 1, 5, 4)).put(itemJson("tabs", 0, 5, 5, 2)),
        )
        val settings = ok(import(old.toString(), live = mapOf(57 to clock))).settings
        // 5 columns and 8 rows of 105.5 dp (6.6 units): All apps' 422 dp hold 5 rows of 84 dp; it keeps its 26 units.
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 7), GridItem(ALL_APPS_ITEM, 0, 7, 24, 26)), settings.drawers[1].items)
        assertEquals(listOf(ALL_APPS_BOX.copy(rows = 5)), settings.appBoxes)
        // The widget's provider is live, so it keeps its id.
        assertEquals(setOf(57), settings.widgetIds())
    }

    @Test
    fun aV6BackupImportsConverted() {
        // Home on the default 4 columns and 10 rows of this screen, Apps with Search and All apps, saved by version 6.
        val v6 = JSONObject(
            exportSettings(withHome(GridItem(Section.App("a/A"), 0, 0, 1, 1), widget(57, 1, 0, 2, 2), GridItem(Section.App("b/B"), 3, 1, 1, 1))) { clock },
        ).put("v", 6)
        v6.getJSONArray("drawers").getJSONObject(1).put(
            "items",
            JSONArray().put(itemJson("search", 0, 0, 4, 1)).put(itemJson("appBox", 0, 1, 4, 9).put("box", ALL_APPS_BOX_ID)),
        )
        val result = ok(import(v6.toString(), live = mapOf(57 to clock)))
        // Column lines 0 to 4 fall on units 0, 6, 12, 19, 25 and row lines 0 to 2 on 0, 5, 11: the widget keeps its place
        // and id, and b/B, past the 24 columns at unit 19, takes the first free place below a/A.
        assertEquals(listOf(app("a/A", 0, 0), widget(57, 6, 0, 13, 11), app("b/B", 0, 6)), homeItems(result))
        assertEquals(0, result.unavailableWidgets)
        assertEquals(listOf(GridItem(Section.Search, 0, 0, 24, 5), GridItem(ALL_APPS_ITEM, 0, 5, 24, 47)), result.settings.drawers[1].items)
        assertEquals(9, result.settings.appBoxes.single().rows)
        assertEquals(SETTINGS_VERSION, settingsVersion(result.settings.toJson()))
    }

    @Test
    fun aWidgetLookMovesWithItsWidgetToThePlaceholderId() {
        val look = ItemLook(showTitle = true, style = AppBoxStyle.Card)
        val result = import(exportSettings(withHome(widget(57)).setWidgetLook(57, look), { clock }))
        assertEquals(mapOf(-1 to look), ok(result).settings.widgetLooks)
    }

    @Test
    fun aLiveWidgetKeepsItsLookUnderItsId() {
        val look = ItemLook(opaque = true)
        val result = import(exportSettings(withHome(widget(57)).setWidgetLook(57, look), { clock }), live = mapOf(57 to clock))
        assertEquals(mapOf(57 to look), ok(result).settings.widgetLooks)
    }

    @Test
    fun widgetsWithNothingLiveBecomeNegativeIdsAtTheSameCell() {
        val result = import(exportSettings(withHome(widget(57, 1, 2, 3, 4)), { clock }))
        assertEquals(listOf(widget(-1, 1, 2, 3, 4)), homeItems(result))
        assertEquals(1, ok(result).unavailableWidgets)
    }

    @Test
    fun widgetIdsAreUniqueAcrossDrawers() {
        val s = withHome(widget(57), widget(58, 2, 0)).let { h ->
            h.copy(drawers = h.drawers.map { if (it.id == "apps") it.copy(items = it.items + widget(59, 0, 9)) else it })
        }
        val result = ok(import(exportSettings(s) { clock }))
        assertEquals(3, result.unavailableWidgets)
        assertEquals(listOf(-1, -2, -3), result.settings.drawers.flatMap { d -> d.items.mapNotNull { (it.section as? Section.Widget)?.appWidgetId } })
        assertEquals(setOf(-1, -2, -3), result.settings.widgetIds())
    }

    @Test
    fun widgetBoundToAnotherProviderIsUnavailable() {
        val result = import(exportSettings(withHome(widget(57)), { clock }), live = mapOf(57 to "com.other/.Thing"))
        assertEquals(listOf(widget(-1)), homeItems(result))
        assertEquals(1, ok(result).unavailableWidgets)
    }

    @Test
    fun liveWidgetKeepsItsIdWhileAnotherBecomesUnavailable() {
        val result = import(exportSettings(withHome(widget(57), widget(58, 2, 0)), { clock }), live = mapOf(58 to clock))
        assertEquals(listOf(widget(-1), widget(58, 2, 0)), homeItems(result))
        assertEquals(1, ok(result).unavailableWidgets)
    }

    @Test
    fun fileWithoutProvidersGivesOnlyUnavailableWidgets() {
        val result = import(withHome(widget(57)).toJson(), live = mapOf(57 to clock))
        assertEquals(listOf(widget(-1)), homeItems(result))
        assertEquals(1, ok(result).unavailableWidgets)
    }

    @Test
    fun negativeIdsSurviveTheJsonRoundTripAndHelpers() {
        val s = ok(import(exportSettings(withHome(widget(57), widget(58, 2, 0)), { clock }))).settings
        assertEquals(s, parseSettings(s.toJson()))
        val resized = s.setWidgetSize(HOME_ID, -2, 3, 1)
        assertEquals(listOf(widget(-1), widget(-2, 2, 0, 1, 3)), resized.drawers.first().items)
        assertEquals(setOf(-1, -2), s.widgetIds())
    }

    private fun v3(): String {
        val drawers = JSONArray()
            .put(JSONObject().put("id", HOME_ID).put("name", "Home").put("gestures", JSONObject()).put("sections", JSONArray().put(JSONObject().put("type", "app").put("key", "a/A"))))
            .put(
                JSONObject().put("id", "apps").put("name", "Apps").put("gestures", JSONObject())
                    .put("sections", JSONArray().put(JSONObject().put("type", "search")).put(JSONObject().put("type", "allApps"))),
            )
        drawers.getJSONObject(0).put("grid", JSONObject().put("columns", "Four").put("iconSize", "Medium").put("showLabels", true))
        drawers.getJSONObject(1).put("grid", JSONObject().put("columns", "Auto").put("iconSize", "Medium").put("showLabels", true))
        return JSONObject().put("v", 3).put("drawers", drawers).toString()
    }

    @Test
    fun v3AndV1FilesMigrateAsTheStoreDoes() {
        val v3 = v3()
        assertEquals(ImportResult.Ok(parseSettingsOrNull(v3, emptyList(), screen)!!, 0), import(v3))
        val v1 = v1(v1Drawer("d1", Gesture.SwipeLeft, JSONObject().put("type", "app").put("key", "a/A")))
        assertEquals(ImportResult.Ok(parseSettingsOrNull(v1, emptyList(), screen)!!, 0), import(v1))
    }

    @Test
    fun v1WidgetsAreUnavailable() {
        val v1 = v1(v1Drawer("d1", Gesture.SwipeLeft, JSONObject().put("type", "widget").put("appWidgetId", 4).put("heightDp", 100)))
        val result = import(v1, live = mapOf(4 to clock))
        assertEquals(1, ok(result).unavailableWidgets)
        assertEquals(setOf(-1), ok(result).settings.widgetIds())
    }

    private fun v1(vararg drawers: JSONObject) = JSONObject().put("v", 1).put("drawers", JSONArray(drawers.toList())).toString()

    private fun v1Drawer(id: String, gesture: Gesture, vararg sections: JSONObject) = JSONObject()
        .put("id", id).put("name", id).put("gesture", gesture.name).put("sections", JSONArray(sections.toList()))

    @Test
    fun newerVersionAndNonSettingsAreRefused() {
        assertEquals(ImportResult.NewerVersion, import("""{"v": 99, "drawers": []}"""))
        for (bad in listOf("hello", "[]", "{}", """{"v": 4}""", """{"v": 0, "drawers": []}""", "")) {
            assertEquals(bad, ImportResult.NotSettings, import(bad))
        }
    }

    @Test
    fun workKeysMoveToTheNewSerialInPinsAndGroups() {
        val s = withHome(app("a/b@10"), groups = DEFAULT_GROUPS + AppGroup("g1", "Games", listOf("a/b@10", "c/d")))
        val result = ok(import(s.toJson(), workSerial = 11))
        assertEquals(listOf(app("a/b@11")), homeItems(result))
        assertEquals(listOf("a/b@11", "c/d"), result.settings.groups.first { it.id == "g1" }.apps)
    }

    @Test
    fun freeGridWorkKeysMoveToTheNewSerialAndTheFirstOfARepeatKeepsItsCell() {
        val s = withHome().copy(
            appBoxes = listOf(ALL_APPS_BOX, AppBox("b1", "Grid", AppBoxKind.FreeGrid(PERSONAL_ID, mapOf("a/b@10" to Cell(0, 1), "c/d" to Cell(1, 1), "a/b@12" to Cell(2, 1))))),
        )
        val boxes = ok(import(s.toJson(), workSerial = 11)).settings.appBoxes
        assertEquals(mapOf("a/b@11" to Cell(0, 1), "c/d" to Cell(1, 1)), (boxes[1].kind as AppBoxKind.FreeGrid).cells)
        assertEquals(s.appBoxes, ok(import(s.toJson(), workSerial = null)).settings.appBoxes)
    }

    @Test
    fun hiddenWorkKeysMoveToTheNewSerial() {
        val s = withHome(app("a/b@10"), groups = DEFAULT_GROUPS.dropLast(1) + AppGroup(HIDDEN_ID, "Hidden", listOf("a/b@10", "c/d")))
        val result = ok(import(s.toJson(), workSerial = 11))
        assertEquals(listOf("a/b@11", "c/d"), result.settings.groups.first { it.id == HIDDEN_ID }.apps)
    }

    @Test
    fun withoutAWorkSerialKeysStayAsSaved() {
        val s = withHome(app("a/b@10"), groups = DEFAULT_GROUPS + AppGroup("g1", "Games", listOf("a/b@10")))
        val result = ok(import(s.toJson(), workSerial = null))
        assertEquals(listOf(app("a/b@10")), homeItems(result))
        assertEquals(listOf("a/b@10"), result.settings.groups.first { it.id == "g1" }.apps)
    }

    @Test
    fun personalKeyBesideWorkKeyStaysTwoItemsAndRepeatedWorkKeysCollapse() {
        val s = withHome(app("a/b"), app("a/b@10", 1, 0), app("a/b@12", 2, 0))
        val items = homeItems(import(s.toJson(), workSerial = 11))
        assertEquals(listOf(app("a/b"), app("a/b@11", 1, 0)), items)
        assertTrue(homeItems(import(s.toJson(), workSerial = null)).size == 3)
    }

    private fun shortcut(id: String, profile: Long?, col: Int = 0, label: String = "L") =
        GridItem(Section.Shortcut("a.b", id, label, profile), col, 0, 6, 6)

    @Test
    fun workShortcutMovesToTheNewSerial() {
        val s = withHome(shortcut("s1", 10))
        assertEquals(listOf(shortcut("s1", 11)), homeItems(import(s.toJson(), workSerial = 11)))
    }

    @Test
    fun workShortcutsThatBecomeEqualCollapseToOne() {
        val s = withHome(shortcut("s1", 10, 0, "first"), shortcut("s1", 12, 1, "second"), shortcut("s2", 12, 2))
        assertEquals(listOf(shortcut("s1", 11, 0, "first"), shortcut("s2", 11, 2)), homeItems(import(s.toJson(), workSerial = 11)))
    }

    @Test
    fun personalShortcutIsUnchanged() {
        val s = withHome(shortcut("s1", null), shortcut("s1", 10, 1))
        assertEquals(listOf(shortcut("s1", null), shortcut("s1", 11, 1)), homeItems(import(s.toJson(), workSerial = 11)))
    }

    @Test
    fun withoutAWorkSerialShortcutsStayAsSaved() {
        val s = withHome(shortcut("s1", 10), shortcut("s1", 12, 1))
        assertEquals(s.drawers.first { it.id == HOME_ID }.items, homeItems(import(s.toJson(), workSerial = null)))
    }

    @Test
    fun dynamicGroupsExportAndImportUnchanged() {
        val groups = DEFAULT_GROUPS.dropLast(1)
            .map { if (it.id == RECENT_ID) it.copy(name = "Lately", dynamic = DynamicRule(AppOrder.MostUsed, AppOrder.NameZA, 3, listOf(WORK_ID))) else it } +
            AppGroup("g1", "Often", dynamic = DynamicRule(AppOrder.LeastUsed, AppOrder.OldestInstalled, 30, listOf(PERSONAL_ID, "g2"))) +
            AppGroup("g2", "Games", listOf("a/A")) + DEFAULT_GROUPS.last()
        val s = withHome(app("a/A"), groups = groups)
        val json = exportSettings(s) { null }
        val saved = JSONObject(json).getJSONArray("groups")
        assertEquals(false, (0 until saved.length()).map { saved.getJSONObject(it) }.first { it.getString("id") == "g1" }.has("apps"))
        assertEquals(ImportResult.Ok(s, 0), import(json))
    }

    @Test
    fun roundTripKeepsSearchTap() {
        val s = rich().let { it.copy(drawers = it.drawers.map { d -> if (d.id == HOME_ID) d.copy(searchTap = "apps") else d }) }
        val result = ok(import(exportSettings(s) { clock }, live = mapOf(57 to clock)))
        assertEquals("apps", result.settings.drawers.first { it.id == HOME_ID }.searchTap)
    }

    @Test
    fun roundTripKeepsSearchTargets() {
        val s = LauncherSettings().updateSearch(HOME_ID) { ddgImages }.updateSearch("apps") { it.moveSearchTarget("wikipedia", -3) }
        val result = ok(import(exportSettings(s) { clock }, live = mapOf(57 to clock)))
        assertEquals(ddgImages.targets, result.settings.searchOf(HOME_ID).targets)
        assertEquals(listOf("wikipedia", "youtube", "maps", "play"), result.settings.searchOf("apps").targets.map { it.id })
    }

    @Test
    fun idleGroupsSurviveExportAndImport() {
        val s = rich().setBoxIdleGroups("b2", listOf(RECENT_ID, WORK_ID))
        val back = ok(import(exportSettings(s) { clock }, live = mapOf(57 to clock))).settings
        assertEquals(listOf(RECENT_ID, WORK_ID), (back.appBoxes.first { it.id == "b2" }.kind as AppBoxKind.List).idleGroups)
    }

    private fun withKeyboard(items: List<GridItem>, keyboard: List<GridItem>) = LauncherSettings(
        drawers = listOf(DEFAULT_HOME.copy(items = items, keyboard = keyboard), defaultApps(screen)),
    )

    private val kbSearch = GridItem(Section.Search, 0, 0, 4, 1)

    @Test
    fun exportAddsProviderToKeyboardWidgetEntries() {
        val settings = withKeyboard(listOf(kbSearch, widget(57)), listOf(kbSearch, widget(57, row = 1)))
        val home = JSONObject(exportSettings(settings, { if (it == 57) clock else null })).getJSONArray("drawers").getJSONObject(0)
        val entry = home.getJSONArray("keyboard").getJSONObject(1)
        assertEquals(clock, entry.getString("provider"))
        assertEquals(clock, home.getJSONArray("items").getJSONObject(1).getString("provider"))
    }

    @Test
    fun importRemapsAMissingWidgetToTheSameIdInItemsAndKeyboard() {
        val settings = withKeyboard(
            listOf(kbSearch, widget(57), widget(58, row = 2), widget(57, col = 2)),
            listOf(kbSearch, widget(57, row = 1), widget(58, row = 3), widget(57, col = 2, row = 1)),
        )
        val home = ok(import(exportSettings(settings, { clock }))).settings.drawers.first { it.id == HOME_ID }
        val ids = home.items.map { (it.section as? Section.Widget)?.appWidgetId }
        assertTrue(ids.filterNotNull().all { it < 0 })
        assertEquals(3, ids.filterNotNull().distinct().size)
        assertEquals(home.items.map { it.section }, home.keyboard.orEmpty().map { it.section })
        assertEquals(listOf(0, 1, 3, 1), home.keyboard.orEmpty().map { it.row })
    }

    @Test
    fun importMovesWorkKeysInTheKeyboardLayoutToo() {
        val settings = withKeyboard(
            listOf(kbSearch, app("a/A@10"), GridItem(Section.Shortcut("p", "s", "L", 10), 1, 0, 1, 1)),
            listOf(kbSearch, app("a/A@10", row = 3), GridItem(Section.Shortcut("p", "s", "L", 10), 1, 3, 1, 1)),
        )
        val home = ok(import(exportSettings(settings, { null }), workSerial = 99)).settings.drawers.first { it.id == HOME_ID }
        assertEquals(Section.App("a/A@99"), home.keyboard.orEmpty()[1].section)
        assertEquals(99L, (home.keyboard.orEmpty()[2].section as Section.Shortcut).profile)
        assertEquals(home.items.map { it.section }, home.keyboard.orEmpty().map { it.section })
    }

    @Test
    fun searchOnlyBoxEntriesSurviveAnImportWithAndWithoutAWorkSerial() {
        val search = GridItem(Section.Search, 0, 0, 24, 4)
        val entry = GridItem(Section.AppBox("b1"), 2, 5, 8, 4)
        val base = withKeyboard(listOf(search), listOf(search, entry)).addAppBox("Box", AppBoxKind.List(listOf(PERSONAL_ID), false))
        for (serial in listOf(null, 11L)) {
            val home = ok(import(exportSettings(base) { clock }, workSerial = serial)).settings.drawers.first { it.id == HOME_ID }
            assertEquals(listOf(search, entry), home.keyboard)
        }
    }

    @Test
    fun aBackupWithATappedLayoutImportsWithoutIt() {
        val base = withHome(kbSearch, widget(57)).addAppBox("Box", AppBoxKind.List(listOf(PERSONAL_ID), false))
        val root = JSONObject(exportSettings(base) { clock })
        val home = root.getJSONArray("drawers").getJSONObject(0)
        val tapped = JSONArray()
            .put(JSONObject().put("type", "search").put("col", 0).put("row", 0).put("w", 24).put("h", 4))
            .put(JSONObject().put("type", "widget").put("appWidgetId", 58).put("provider", clock).put("col", 0).put("row", 4).put("w", 2).put("h", 2))
            .put(JSONObject().put("type", "appBox").put("box", "b1").put("col", 0).put("row", 8).put("w", 8).put("h", 4))
        home.put("tapped", tapped)
        val imported = ok(import(root.toString(), live = mapOf(57 to clock, 58 to clock)))
        assertEquals(1, imported.settings.drawers.first { it.id == HOME_ID }.items.count { it.section is Section.Widget })
        assertEquals(0, imported.unavailableWidgets)
        val again = JSONObject(exportSettings(imported.settings) { clock })
        assertFalse(again.getJSONArray("drawers").getJSONObject(0).has("tapped"))
        assertFalse(imported.settings.drawers.any { it.holdsBox("b1") })
    }

    @Test
    fun keyboardRulesSurviveExportAndImport() {
        val search = GridItem(Section.Search, 0, 0, 24, 4, KeyboardRule.Stay)
        val box = GridItem(ALL_APPS_ITEM, 0, 4, 24, 20, KeyboardRule.Shrink, 2)
        val settings = withKeyboard(
            listOf(search, box, app("a/A@10", row = 24).copy(keyboardRule = KeyboardRule.Hide), widget(57, row = 30).copy(keyboardRule = KeyboardRule.MoveUp)),
            listOf(search.copy(keyboardRule = null), box.copy(keyboardRule = KeyboardRule.Hide, minRows = 3), app("a/A@10", row = 24), widget(57, row = 30).copy(keyboardRule = KeyboardRule.Stay)),
        )
        assertEquals(ImportResult.Ok(settings, 0), import(exportSettings(settings) { clock }, live = mapOf(57 to clock)))
        // A widget that comes back unavailable and an app moved to the new work profile keep theirs too.
        val home = ok(import(exportSettings(settings) { clock }, workSerial = 99)).settings.drawers.first { it.id == HOME_ID }
        val rules = { items: List<GridItem>? -> items.orEmpty().map { it.keyboardRule to it.minRows } }
        assertEquals(rules(settings.drawers[0].items), rules(home.items))
        assertEquals(rules(settings.drawers[0].keyboard), rules(home.keyboard))
        assertEquals(listOf(Section.App("a/A@99"), Section.Widget(-1)), home.items.drop(2).map { it.section })
    }

    @Test
    fun aWorkShortcutMemberOfAGroupMovesToTheNewWorkSerial() {
        val site = Section.Shortcut("web", "site", "Site", profile = 10L)
        val own = Section.Shortcut("web", "own", "Own")
        val s = LauncherSettings().addGroup("Games").setShortcutInGroup("g1", site, true).setShortcutInGroup("g1", own, true)
        val g = ok(import(s.toJson(), workSerial = 11)).settings.groups.first { it.id == "g1" }
        val moved = site.copy(profile = 11L)
        assertEquals(listOf(moved, own), g.shortcuts)
        assertEquals(listOf(shortcutMemberKey(moved.key), shortcutMemberKey(own.key)), g.apps)
    }
}
