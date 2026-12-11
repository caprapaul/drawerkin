package com.paul.launcher

import org.json.JSONArray
import org.json.JSONObject

/** Personal's id: the apps of the launcher's own profile. */
const val PERSONAL_ID = "personal"

/** Work's id: the apps of the work profile. */
const val WORK_ID = "work"

/** Private space's id: the apps of the private space (Android 15+). */
const val PRIVATE_ID = "private"

/** Hidden's id: the built-in group that always comes last; an app in it appears only through it. */
const val HIDDEN_ID = "hidden"

/** Recent's id: the built-in dynamic group of the apps opened last. */
const val RECENT_ID = "recent"

/** New's id: the built-in dynamic group of the apps installed last. */
const val NEW_ID = "new"

/**
 * A named set of apps. Personal, Work and Private space fill themselves from the profiles and store no [apps]; your
 * own groups and Hidden hold [AppEntry.key]s in the order added; your own manual groups also hold pinned [shortcuts],
 * their [shortcutMemberKey]s sharing the [apps] order. A group with a [dynamic] rule (Recent, New, your own
 * dynamic groups) stores no apps either: it picks them from other groups.
 */
data class AppGroup(
    val id: String,
    val name: String,
    val apps: List<String> = emptyList(),
    val dynamic: DynamicRule? = null,
    val shortcuts: List<Section.Shortcut> = emptyList(),
)

private const val SHORTCUT_MEMBER_PREFIX = "!shortcut:"

/** The member key of pinned shortcut [key] in [AppGroup.apps]: never an [AppEntry.key] (those start with a package name). */
fun shortcutMemberKey(key: ShortcutKey): String =
    "$SHORTCUT_MEMBER_PREFIX${key.profile ?: ""}:${key.packageName}:${key.shortcutId}"

/** The shortcut a [shortcutMemberKey] names, or null for an app key or an unreadable one. */
fun parseShortcutMember(key: String): ShortcutKey? {
    if (!key.startsWith(SHORTCUT_MEMBER_PREFIX)) return null
    val rest = key.removePrefix(SHORTCUT_MEMBER_PREFIX)
    val profileText = rest.substringBefore(':')
    val profile = if (profileText.isEmpty()) null else profileText.toLongOrNull() ?: return null
    if (':' !in rest) return null
    val afterProfile = rest.substringAfter(':')
    val packageName = afterProfile.substringBefore(':').takeIf { it.isNotEmpty() } ?: return null
    val id = afterProfile.substringAfter(':', "").takeIf { it.isNotEmpty() } ?: return null
    return ShortcutKey(packageName, id, profile)
}

/** The members of [this] that are apps ([AppEntry.key]s), without shortcut member keys. */
val AppGroup.appKeys: List<String> get() = apps.filter { parseShortcutMember(it) == null }

/** Whether the group is one of your own manual groups: not built in and not dynamic; the only ones that hold shortcuts. */
private val AppGroup.takesShortcuts: Boolean get() = !isBuiltInGroup(id) && !isDynamic

/** A member of a group: an app or a pinned shortcut. */
sealed interface GroupItem {
    data class App(val entry: AppEntry) : GroupItem
    data class Shortcut(val shortcut: Section.Shortcut) : GroupItem
}

/** The key an item has in a group's [AppGroup.apps] and a free grid's cells: an app's [AppEntry.key], a shortcut's [shortcutMemberKey]. */
val GroupItem.key: String
    get() = when (this) {
        is GroupItem.App -> entry.key
        is GroupItem.Shortcut -> shortcutMemberKey(shortcut.key)
    }

/** [this] without the shortcuts whose app (package and profile) is in none of [entries]: an uninstalled app's shortcut is hidden as drawers hide it. */
fun List<GroupItem>.installedIn(entries: List<AppEntry>): List<GroupItem> {
    val packages = entries.mapTo(HashSet()) { it.packageName to it.profile }
    return filter { it !is GroupItem.Shortcut || (it.shortcut.packageName to it.shortcut.profile) in packages }
}

/** Whether the group picks its apps by a [AppGroup.dynamic] rule instead of storing them. */
val AppGroup.isDynamic: Boolean get() = dynamic != null

/** Personal, Work, Private space, Recent and New, then Hidden: always the first five groups and the last. */
val DEFAULT_GROUPS = listOf(
    AppGroup(PERSONAL_ID, "Personal"),
    AppGroup(WORK_ID, "Work"),
    AppGroup(PRIVATE_ID, "Private space"),
    AppGroup(RECENT_ID, "Recent", dynamic = DynamicRule(AppOrder.RecentlyUsed, AppOrder.RecentlyUsed)),
    AppGroup(NEW_ID, "New", dynamic = DynamicRule(AppOrder.NewestInstalled, AppOrder.NewestInstalled)),
    AppGroup(HIDDEN_ID, "Hidden"),
)

/** Whether group [id] fills itself from the profiles (Personal, Work, Private space): it stores no apps and its members can't be edited. */
internal fun isSelfFillingGroup(id: String): Boolean = id == PERSONAL_ID || id == WORK_ID || id == PRIVATE_ID

/** Whether group [id] is built in and so can be renamed but never deleted: Personal, Work, Private space, Recent, New and Hidden. */
internal fun isBuiltInGroup(id: String): Boolean = isSelfFillingGroup(id) || id == RECENT_ID || id == NEW_ID || id == HIDDEN_ID

/**
 * The [entries] in group [groupId], in [entries] order; an unknown id gives none. Apps in Hidden are left out of every
 * other group and only appear in Hidden. A dynamic group gives [dynamicApps] by [history], in its show order.
 */
fun List<AppGroup>.appsOf(groupId: String, entries: List<AppEntry>, history: AppHistory = AppHistory.EMPTY): List<AppEntry> {
    val group = firstOrNull { it.id == groupId } ?: return emptyList()
    if (group.isDynamic) return dynamicApps(group, entries, history)
    if (groupId == HIDDEN_ID) return entries.filter { it.key in group.apps }
    val hidden = firstOrNull { it.id == HIDDEN_ID }?.apps.orEmpty().toSet()
    val members = when (groupId) {
        PERSONAL_ID -> entries.filter { it.profile == null }
        WORK_ID -> entries.filter { it.work }
        PRIVATE_ID -> entries.filter { it.privateSpace }
        else -> entries.filter { it.key in group.apps }
    }
    return members.filter { it.key !in hidden }
}

/**
 * What group [groupId] shows: for your own manual groups, apps and shortcuts in group order (an app missing from
 * [entries] or in Hidden is left out, as [appsOf] does); for every other group, [appsOf]'s apps in its order.
 */
fun List<AppGroup>.itemsOf(groupId: String, entries: List<AppEntry>, history: AppHistory = AppHistory.EMPTY): List<GroupItem> {
    val group = firstOrNull { it.id == groupId }
    if (group == null || !group.takesShortcuts) return appsOf(groupId, entries, history).map { GroupItem.App(it) }
    val apps = appsOf(groupId, entries).associateBy { it.key }
    val shortcuts = group.shortcuts.associateBy { shortcutMemberKey(it.key) }
    return group.apps.mapNotNull { k -> apps[k]?.let { GroupItem.App(it) } ?: shortcuts[k]?.let { GroupItem.Shortcut(it) } }
}

/** Adds a group called [name] with the next free `g<n>` id before Hidden; a blank name is ignored. */
fun LauncherSettings.addGroup(name: String): LauncherSettings = addGroup(name, null)

/**
 * Adds a dynamic group called [name], like [addGroup]: it picks and shows by RecentlyUsed, at most 8 apps, from the
 * default sources.
 */
fun LauncherSettings.addDynamicGroup(name: String): LauncherSettings =
    addGroup(name, DynamicRule(AppOrder.RecentlyUsed, AppOrder.RecentlyUsed))

private fun LauncherSettings.addGroup(name: String, dynamic: DynamicRule?): LauncherSettings {
    if (name.isBlank()) return this
    val next = (groups.mapNotNull { Regex("g(\\d+)").matchEntire(it.id)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0) + 1
    val added = AppGroup("g$next", name, dynamic = dynamic)
    val at = groups.indexOfFirst { it.id == HIDDEN_ID }.takeIf { it >= 0 } ?: groups.size
    return copy(groups = groups.take(at) + added + groups.drop(at))
}

/** Renames group [id], the built-in ones too, and the folder that owns it ([AppBoxKind.Folder.ownsGroup]); a blank name is ignored. */
fun LauncherSettings.renameGroup(id: String, name: String): LauncherSettings {
    if (name.isBlank()) return this
    return copy(
        groups = groups.map { if (it.id == id) it.copy(name = name) else it },
        appBoxes = appBoxes.map { box -> if ((box.kind as? AppBoxKind.Folder)?.takeIf { it.ownsGroup }?.groupId == id) box.copy(name = name) else box },
    )
}

/**
 * Sets the rule of dynamic group [id] to [rule] with its max kept in [DYNAMIC_MAX_RANGE] and its sources cleaned (only
 * known, non-dynamic groups, in group order; none left gives the default sources); ignored for a group that isn't dynamic.
 */
fun LauncherSettings.setDynamicRule(id: String, rule: DynamicRule): LauncherSettings {
    if (groups.firstOrNull { it.id == id }?.isDynamic != true) return this
    val cleaned = rule.copy(max = rule.max.coerceIn(DYNAMIC_MAX_RANGE), sources = groups.cleanSources(rule.sources))
    return copy(groups = groups.map { if (it.id == id) it.copy(dynamic = cleaned) else it })
}

/**
 * Removes your own group [id], from every app box and every dynamic group's sources too (a free grid or folder on it
 * shows none, a list left without groups shows Personal, a dynamic group left without sources takes the default ones);
 * built-ins, Hidden too, stay.
 */
fun LauncherSettings.removeGroup(id: String): LauncherSettings =
    if (isBuiltInGroup(id)) {
        this
    } else {
        copy(
            groups = groups.filter { it.id != id }.map { g ->
                val rule = g.dynamic
                if (rule == null || id !in rule.sources) g else g.copy(dynamic = rule.copy(sources = (rule.sources - id).ifEmpty { DEFAULT_DYNAMIC_SOURCES }))
            },
            appBoxes = appBoxes.withoutGroup(id),
        )
    }

/** The groups the app's Groups… menu lists: your own manual groups, then Hidden. */
fun LauncherSettings.menuGroups(): List<AppGroup> =
    groups.filter { !isBuiltInGroup(it.id) && !it.isDynamic } + groups.filter { it.id == HIDDEN_ID }

/** The groups a pinned shortcut's Groups… menu lists: your own manual groups, never Hidden. */
fun LauncherSettings.shortcutMenuGroups(): List<AppGroup> = groups.filter { it.takesShortcuts }

/** Your own manual groups holding pinned shortcut [key]. */
fun LauncherSettings.groupsHoldingShortcut(key: ShortcutKey): List<AppGroup> {
    val member = shortcutMemberKey(key)
    return groups.filter { it.takesShortcuts && member in it.apps }
}

/**
 * The groups list box [boxId] shows: its groups in the box's own order ([AppBoxKind.List.groups]), without unknown
 * ones, without Work when there's no work profile, without Private space when [privateSpace] doesn't exist or is locked
 * while [LauncherSettings.hidePrivateSpaceWhenLocked] is on, or Personal when that leaves none (or it is no list box).
 */
fun LauncherSettings.shownGroups(
    boxId: String,
    hasWorkProfile: Boolean,
    privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
): List<AppGroup> {
    val chosen = (appBox(boxId)?.kind as? AppBoxKind.List)?.groups.orEmpty()
    val privateShown = privateSpace.exists && !(privateSpace.locked && hidePrivateSpaceWhenLocked)
    val shown = chosen.mapNotNull { id -> groups.firstOrNull { it.id == id } }
        .filter { (hasWorkProfile || it.id != WORK_ID) && (privateShown || it.id != PRIVATE_ID) }
    return shown.ifEmpty { groups.filter { it.id == PERSONAL_ID } }
}

/**
 * The groups list box [boxId] shows while the drawer's search is empty: its idle groups in the box's own order
 * ([AppBoxKind.List.idleGroups]), filtered as [shownGroups] does, but with no Personal fallback: empty when the setting
 * is off, nothing is left, or it is no list box.
 */
fun LauncherSettings.idleGroups(
    boxId: String,
    hasWorkProfile: Boolean,
    privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
): List<AppGroup> {
    val chosen = (appBox(boxId)?.kind as? AppBoxKind.List)?.idleGroups.orEmpty()
    val privateShown = privateSpace.exists && !(privateSpace.locked && hidePrivateSpaceWhenLocked)
    return chosen.mapNotNull { id -> groups.firstOrNull { it.id == id } }
        .filter { (hasWorkProfile || it.id != WORK_ID) && (privateShown || it.id != PRIVATE_ID) }
}

/**
 * Puts app [key] in your own group or Hidden [groupId] or takes it out, never twice; the self-filling and dynamic
 * groups are ignored, and so is a [privateApp] (one of the private space's), which never joins stored groups. In each free-grid
 * box on the group, an app that joins gets the first free cell saved, and one that leaves loses its cell.
 */
fun LauncherSettings.setInGroup(groupId: String, key: String, inGroup: Boolean, privateApp: Boolean = false): LauncherSettings {
    if (isSelfFillingGroup(groupId) || privateApp) return this
    if (groups.none { it.id == groupId && !it.isDynamic }) return this
    return copy(
        appBoxes = boxCellsAfterGroupChange(groupId, key, inGroup),
        groups = groups.map { g ->
            when {
                g.id != groupId -> g
                inGroup && key !in g.apps -> g.copy(apps = g.apps + key)
                !inGroup && key in g.apps -> g.copy(apps = g.apps - key)
                else -> g
            }
        },
    )
}

/**
 * Puts [shortcut] last in your own manual group [groupId] or takes it out, never twice (by [Section.Shortcut.key]);
 * every other group is unchanged, and so is a [privateShortcut] (one of the private space's), which never joins groups. In
 * each free-grid box on the group, a shortcut that joins gets the first free cell saved, and one that leaves loses its
 * cell, as an app does ([setInGroup]).
 */
fun LauncherSettings.setShortcutInGroup(
    groupId: String,
    shortcut: Section.Shortcut,
    inGroup: Boolean,
    privateShortcut: Boolean = false,
): LauncherSettings {
    if (privateShortcut) return this
    val member = shortcutMemberKey(shortcut.key)
    val held = groups.any { it.id == groupId && it.takesShortcuts && member in it.apps }
    return copy(
        appBoxes = if (held == inGroup) appBoxes else boxCellsAfterGroupChange(groupId, member, inGroup),
        groups = groups.map { g ->
            when {
                g.id != groupId || !g.takesShortcuts -> g
                inGroup && member !in g.apps -> g.copy(apps = g.apps + member, shortcuts = g.shortcuts + shortcut)
                !inGroup && member in g.apps -> g.copy(apps = g.apps - member, shortcuts = g.shortcuts.filter { it.key != shortcut.key })
                else -> g
            }
        },
    )
}

/**
 * Moves member [key] (an app key or a [shortcutMemberKey]) of your own or Hidden group [groupId] to right before
 * member [before], or last when [before] is null; unchanged for an unknown group or key, [before] == [key] or a [before]
 * that is no member.
 */
fun LauncherSettings.moveGroupMember(groupId: String, key: String, before: String?): LauncherSettings {
    val group = groups.firstOrNull { it.id == groupId } ?: return this
    if (isSelfFillingGroup(groupId) || group.isDynamic || key !in group.apps || before == key) return this
    if (before != null && before !in group.apps) return this
    val rest = group.apps - key
    val at = if (before == null) rest.size else rest.indexOf(before)
    return copy(groups = groups.map { if (it.id == groupId) it.copy(apps = rest.take(at) + key + rest.drop(at)) else it })
}

/** The ids of your own groups and Hidden holding app [key]. */
fun LauncherSettings.groupsHolding(key: String): List<String> = groups.filter { !it.isDynamic && key in it.apps }.map { it.id }

/**
 * Groups read from [array]: unique ids, non-blank names, no repeated keys; Personal, Work, Private space, Recent and New
 * put back first and Hidden last when missing. A group with a "dynamic" rule keeps no apps: an unknown order falls back
 * to the group's default (RecentlyUsed for your own), max is kept in [DYNAMIC_MAX_RANGE], sources are cleaned
 * ([cleanSources]). Recent and New are always dynamic.
 */
internal fun parseGroups(array: JSONArray?): List<AppGroup> {
    if (array == null) return DEFAULT_GROUPS
    val seen = mutableSetOf<String>()
    val parsed = mutableListOf<AppGroup>()
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        val id = o.optString("id").takeIf { it.isNotEmpty() } ?: continue
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: continue
        if (!seen.add(id)) continue
        val default = DEFAULT_GROUPS.firstOrNull { it.id == id }?.dynamic
        val rule = if (isSelfFillingGroup(id) || id == HIDDEN_ID) null else parseDynamicRule(o.optJSONObject("dynamic"), default)
        val apps = if (isSelfFillingGroup(id) || rule != null) {
            emptyList()
        } else {
            val keys = o.optJSONArray("apps")
            (0 until (keys?.length() ?: 0)).mapNotNull { keys?.optString(it)?.takeIf { k -> k.isNotEmpty() } }.distinct()
        }
        val base = AppGroup(id, name, apps, rule)
        val shortcuts = if (base.takesShortcuts) parseGroupShortcuts(o.optJSONArray("shortcuts"), apps) else emptyList()
        parsed += base.copy(
            apps = apps.filter { k -> parseShortcutMember(k) == null || shortcuts.any { shortcutMemberKey(it.key) == k } },
            shortcuts = shortcuts,
        )
    }
    fun builtIn(default: AppGroup) = parsed.firstOrNull { it.id == default.id } ?: default
    val first = DEFAULT_GROUPS.filter { isBuiltInGroup(it.id) && it.id != HIDDEN_ID }.map(::builtIn)
    val groups = first + parsed.filter { !isBuiltInGroup(it.id) } + builtIn(DEFAULT_GROUPS.first { it.id == HIDDEN_ID })
    return groups.map { g -> g.dynamic?.let { g.copy(dynamic = it.copy(sources = groups.cleanSources(it.sources))) } ?: g }
}

/** The shortcut entries in [array] whose member key is in [apps], each once, in [apps] order; entries without a key are dropped. */
private fun parseGroupShortcuts(array: JSONArray?, apps: List<String>): List<Section.Shortcut> {
    val byMember = LinkedHashMap<String, Section.Shortcut>()
    for (i in 0 until (array?.length() ?: 0)) {
        val shortcut = array?.optJSONObject(i)?.let(::parseShortcut) ?: continue
        byMember.putIfAbsent(shortcutMemberKey(shortcut.key), shortcut)
    }
    return apps.mapNotNull { byMember[it] }
}

/** The rule in [o], unreadable fields taken from [default] (RecentlyUsed / RecentlyUsed, 8 when null); without [o], [default]. Sources are cleaned by the caller. */
private fun parseDynamicRule(o: JSONObject?, default: DynamicRule?): DynamicRule? {
    if (o == null) return default
    val base = default ?: DynamicRule(AppOrder.RecentlyUsed, AppOrder.RecentlyUsed)
    val sources = o.optJSONArray("sources")
    return DynamicRule(
        pickBy = enumOrNull<AppOrder>(o.optString("pick")) ?: base.pickBy,
        showBy = enumOrNull<AppOrder>(o.optString("show")) ?: base.showBy,
        max = o.optInt("max", base.max).coerceIn(DYNAMIC_MAX_RANGE),
        sources = (0 until (sources?.length() ?: 0)).mapNotNull { sources?.optString(it)?.takeIf { s -> s.isNotEmpty() } },
    )
}
