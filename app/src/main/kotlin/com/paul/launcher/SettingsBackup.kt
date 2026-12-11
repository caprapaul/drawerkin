package com.paul.launcher

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The settings as the file to back them up in: exactly [toJson], plus each widget item's `provider`, the flattened
 * ComponentName [providerOf] gives for its id (left out when null). Later versions migrate it like the store's own.
 */
fun exportSettings(settings: LauncherSettings, providerOf: (appWidgetId: Int) -> String?): String {
    val root = JSONObject(settings.toJson())
    val drawers = root.getJSONArray("drawers")
    for (d in 0 until drawers.length()) {
        val drawer = drawers.getJSONObject(d)
        for (key in listOf("items", "keyboard")) {
            val items = drawer.optJSONArray(key) ?: continue
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                if (item.optString("type") != "widget") continue
                providerOf(item.getInt("appWidgetId"))?.let { item.put("provider", it) }
            }
        }
    }
    return root.toString()
}

sealed interface ImportResult {
    /** [settings] ready to save; [unavailableWidgets] widget items came back as placeholders with negative ids. */
    data class Ok(val settings: LauncherSettings, val unavailableWidgets: Int) : ImportResult
    data object NewerVersion : ImportResult
    data object NotSettings : ImportResult
}

/**
 * Reads a backup [json], migrating older versions as the store does for [screen]. A widget keeps its id only while
 * [liveProviderOf] gives the provider the file saved for it; every other widget keeps its cell and size under a fresh
 * negative id. With a [workSerial], work app keys (in groups and free-grid boxes too) and work shortcuts are moved to
 * that profile.
 */
fun importSettings(json: String, screen: ScreenDp, liveProviderOf: (appWidgetId: Int) -> String?, workSerial: Long?): ImportResult {
    val version = settingsVersion(json)
    if (version == null || version < 1) return ImportResult.NotSettings
    val saved = try {
        JSONObject(json).optJSONArray("drawers") ?: return ImportResult.NotSettings
    } catch (_: JSONException) {
        return ImportResult.NotSettings
    }
    if (version > SETTINGS_VERSION) return ImportResult.NewerVersion
    val parsed = parseSettingsOrNull(json, emptyList(), screen) ?: return ImportResult.NotSettings

    val providers = savedProviders(saved)
    var nextId = -1
    var unavailable = 0
    val moves = mutableMapOf<Int, Int>()
    val drawers = parsed.drawers.map { d ->
        val entries = d.keyboardMatches()
        val keyboard = mutableListOf<GridItem>()
        val items = d.items.mapIndexed { i, item ->
            val widget = item.section as? Section.Widget
            val live = widget?.let { liveProviderOf(it.appWidgetId) }
            val moved = if (widget == null || (live != null && live == providers[widget.appWidgetId])) {
                item
            } else {
                unavailable++
                item.copy(section = Section.Widget(nextId--)).also { moves.putIfAbsent(widget.appWidgetId, (it.section as Section.Widget).appWidgetId) }
            }
            entries[i]?.let { keyboard += it.copy(section = moved.section) }
            moved
        }
        keyboard += d.searchOnlyItems()
        d.copy(
            items = if (workSerial == null) items else items.withWorkSerial(workSerial),
            keyboard = if (d.keyboard == null) null else if (workSerial == null) keyboard else keyboard.withWorkSerial(workSerial),
        )
    }
    val groups = if (workSerial == null) parsed.groups else parsed.groups.map { it.withWorkSerial(workSerial) }
    val boxes = if (workSerial == null) parsed.appBoxes else parsed.appBoxes.map { it.withWorkSerial(workSerial) }
    return ImportResult.Ok(parsed.copy(drawers = drawers, groups = groups, appBoxes = boxes, widgetLooks = parsed.widgetLooks.mapKeys { (id, _) -> moves[id] ?: id }), unavailable)
}

/** The `provider` each widget id of the file's [drawers] was saved with. */
private fun savedProviders(drawers: JSONArray): Map<Int, String> {
    val result = mutableMapOf<Int, String>()
    for (d in 0 until drawers.length()) {
        val items = drawers.optJSONObject(d)?.optJSONArray("items") ?: continue
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            if (o.optString("type") != "widget" || !o.has("appWidgetId") || !o.has("provider")) continue
            result.putIfAbsent(o.optInt("appWidgetId"), o.optString("provider"))
        }
    }
    return result
}

private val WORK_SUFFIX = Regex("@\\d+$")

private fun String.withWorkSerial(serial: Long): String = replace(WORK_SUFFIX, "@$serial")

/** This group with work app keys and work shortcut members (key and profile) moved to work profile [serial]. */
private fun AppGroup.withWorkSerial(serial: Long): AppGroup {
    val moved = shortcuts.map { if (it.profile != null) it.copy(profile = serial) else it }
    val byOld = shortcuts.zip(moved).associate { (old, new) -> shortcutMemberKey(old.key) to shortcutMemberKey(new.key) }
    return copy(
        apps = apps.map { k -> byOld[k] ?: k.withWorkSerial(serial) }.distinct(),
        shortcuts = moved.distinctBy { shortcutMemberKey(it.key) },
    )
}

/** A free-grid box's cells with work app keys moved to work profile [serial]; of keys that then repeat, the first keeps its cell. */
private fun AppBox.withWorkSerial(serial: Long): AppBox {
    val kind = kind as? AppBoxKind.FreeGrid ?: return this
    val cells = LinkedHashMap<String, Cell>()
    kind.cells.forEach { (key, cell) -> cells.putIfAbsent(key.withWorkSerial(serial), cell) }
    return copy(kind = kind.copy(cells = cells))
}

/** These items with app keys and work shortcuts moved to work profile [serial]; one that then repeats is dropped. */
private fun List<GridItem>.withWorkSerial(serial: Long): List<GridItem> {
    val seen = mutableSetOf<Any>()
    return mapNotNull { item ->
        val section = item.section
        when {
            section is Section.App -> {
                val moved = Section.App(section.key.withWorkSerial(serial))
                if (seen.add(moved)) item.copy(section = moved) else null
            }
            section is Section.Shortcut && section.profile != null -> {
                val moved = section.copy(profile = serial)
                if (seen.add(moved.key)) item.copy(section = moved) else null
            }
            else -> item
        }
    }
}
