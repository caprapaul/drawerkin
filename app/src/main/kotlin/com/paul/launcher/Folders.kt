package com.paul.launcher

/** How a folder's cell draws it. */
sealed interface FolderIcon {
    /** A 2x2 preview of its first items. */
    data object Grid : FolderIcon

    /** Its first items stacked. */
    data object Stacked : FolderIcon

    /** The icon of its member [key] (an app's key or a [shortcutMemberKey]). */
    data class Item(val key: String) : FolderIcon
}

/**
 * The icon folder [box] draws: its [AppBoxKind.Folder.icon], but [FolderIcon.Grid] for an item that is no longer a member
 * of the group it stores (your own or Hidden), for one in a folder with no group, and for a box that is no folder. A
 * group that fills itself or picks its apps stores no members, so there the cell checks what it shows.
 */
fun folderIcon(box: AppBox, settings: LauncherSettings): FolderIcon {
    val kind = box.kind as? AppBoxKind.Folder ?: return FolderIcon.Grid
    val icon = kind.icon as? FolderIcon.Item ?: return kind.icon
    val group = settings.groups.firstOrNull { it.id == kind.groupId } ?: return FolderIcon.Grid
    return if (!group.storesMembers || icon.key in group.apps) icon else FolderIcon.Grid
}

/** What folder [box] shows: its group's items ([itemsOf]), none with no group or for a box that is no folder. */
fun LauncherSettings.folderItems(box: AppBox, entries: List<AppEntry>, history: AppHistory = AppHistory.EMPTY): List<GroupItem> {
    val groupId = (box.kind as? AppBoxKind.Folder)?.groupId ?: return emptyList()
    return groups.itemsOf(groupId, entries, history)
}

/** Whether the group stores its members: your own manual groups and Hidden, the ones a drop into a folder changes. */
internal val AppGroup.storesMembers: Boolean get() = !isSelfFillingGroup(id) && !isDynamic

/** Whether [section] is the placement of a folder. */
internal fun LauncherSettings.isFolder(section: Section): Boolean =
    section is Section.AppBox && appBox(section.boxId)?.kind is AppBoxKind.Folder

/** The group folder [boxId] owns ([AppBoxKind.Folder.ownsGroup]), or null. */
internal fun LauncherSettings.ownedGroup(boxId: String): String? =
    (appBox(boxId)?.kind as? AppBoxKind.Folder)?.takeIf { it.ownsGroup }?.groupId

/**
 * Adds a folder called [name] on group [groupId] like [addAppBox] (the next `b<n>` id, last, on no drawer; a blank name
 * is ignored). With no [groupId] it first adds your own group called [name] ([addGroup]), which the folder owns; an
 * unknown [groupId] gives a folder with no group.
 */
fun LauncherSettings.addFolder(name: String, groupId: String?): LauncherSettings {
    if (name.isBlank()) return this
    if (groupId != null) return addAppBox(name, AppBoxKind.Folder(groupId))
    val added = addGroup(name)
    val id = added.groups.first { g -> groups.none { it.id == g.id } }.id
    return added.addAppBox(name, AppBoxKind.Folder(id, ownsGroup = true))
}

/**
 * Makes folder [boxId] show group [groupId] (none when null), which it doesn't own: the group it showed stays on the
 * Groups page. Unchanged for an unknown group, its own group or a box that is no folder.
 */
fun LauncherSettings.setFolderGroup(boxId: String, groupId: String?): LauncherSettings {
    if (groupId != null && groups.none { it.id == groupId }) return this
    return updateBox(boxId) { box ->
        val kind = box.kind as? AppBoxKind.Folder
        if (kind == null || kind.groupId == groupId) box else box.copy(kind = kind.copy(groupId = groupId, ownsGroup = false))
    }
}

/** Makes folder [boxId] draw as [icon]; unchanged for a box that is no folder. */
fun LauncherSettings.setFolderIcon(boxId: String, icon: FolderIcon): LauncherSettings =
    updateBox(boxId) { box -> (box.kind as? AppBoxKind.Folder)?.let { box.copy(kind = it.copy(icon = icon)) } ?: box }

/** [this] with app or shortcut [section] put last in group [groupId] ([setInGroup], [setShortcutInGroup]). */
private fun LauncherSettings.withMember(groupId: String, section: Section): LauncherSettings = when (section) {
    is Section.App -> setInGroup(groupId, section.key, true)
    is Section.Shortcut -> setShortcutInGroup(groupId, section, true)
    else -> this
}

/** [this] with app or shortcut [section] taken off drawer [drawerId], if it is on one. */
private fun LauncherSettings.withoutPin(drawerId: String?, section: Section): LauncherSettings = when {
    drawerId == null -> this
    section is Section.App -> unpinApp(drawerId, section.key)
    section is Section.Shortcut -> removeShortcut(drawerId, section.key)
    else -> this
}

/**
 * [this] with [dragged] (a [Section.App] or [Section.Shortcut], pinned on drawer [fromDrawerId], or from an All apps list
 * when null) dropped onto item [targetIndex] of drawer [toDrawerId]. Onto a pinned app or shortcut: a new folder called
 * [folderName], owning a new group of that name that holds the target then [dragged], takes the target's place (cell and
 * size, and its Searching layout entry), and [dragged] leaves the drawer it came from. Onto a folder: [dropIntoFolder].
 * Null when the target is [dragged] itself or neither, either drawer is unknown, the name is blank, or for a [privateApp].
 */
fun LauncherSettings.dropOnto(
    fromDrawerId: String?,
    dragged: Section,
    toDrawerId: String,
    targetIndex: Int,
    folderName: String,
    privateApp: Boolean = false,
): LauncherSettings? {
    if (privateApp || (dragged !is Section.App && dragged !is Section.Shortcut)) return null
    if (fromDrawerId != null && drawers.none { it.id == fromDrawerId }) return null
    val drawer = drawers.firstOrNull { it.id == toDrawerId } ?: return null
    val target = drawer.items.getOrNull(targetIndex) ?: return null
    val section = target.section
    if (section is Section.AppBox && isFolder(section)) return dropIntoFolder(fromDrawerId, dragged, section.boxId, privateApp)
    if ((section !is Section.App && section !is Section.Shortcut) || section.sameAs(dragged) || folderName.isBlank()) return null
    val made = addFolder(folderName, null)
    val folder = made.appBoxes.last()
    val groupId = (folder.kind as AppBoxKind.Folder).groupId!!
    val filled = made.withMember(groupId, section).withMember(groupId, dragged)
    val placed = Section.AppBox(folder.id)
    val swapped = filled.copy(
        drawers = filled.drawers.map { d ->
            if (d.id != toDrawerId) return@map d
            d.copy(
                items = d.items.mapIndexed { i, item -> if (i == targetIndex) item.copy(section = placed) else item },
                keyboard = d.keyboard?.map { if (it.section.sameAs(section)) it.copy(section = placed) else it },
            )
        },
    )
    return swapped.withoutPin(fromDrawerId, dragged)
}

/**
 * [this] with [dragged] (a [Section.App] or [Section.Shortcut], pinned on drawer [fromDrawerId], or from an All apps list
 * when null) put last in folder [boxId]'s group and taken off the drawer it came from; already a member, only taken off.
 * Null (refused) for a box that is no folder, a folder with no group or on Personal, Work, Private space or a dynamic
 * group, a shortcut into Hidden, an unknown [fromDrawerId], and a [privateApp].
 */
fun LauncherSettings.dropIntoFolder(fromDrawerId: String?, dragged: Section, boxId: String, privateApp: Boolean = false): LauncherSettings? {
    if (privateApp || (dragged !is Section.App && dragged !is Section.Shortcut)) return null
    if (fromDrawerId != null && drawers.none { it.id == fromDrawerId }) return null
    val groupId = (appBox(boxId)?.kind as? AppBoxKind.Folder)?.groupId ?: return null
    val group = groups.firstOrNull { it.id == groupId }?.takeIf { it.storesMembers } ?: return null
    if (dragged is Section.Shortcut && group.id == HIDDEN_ID) return null
    return withMember(groupId, dragged).withoutPin(fromDrawerId, dragged)
}

/**
 * [this] with member [key] (an app's key or a [shortcutMemberKey]) of folder [boxId] dragged out onto [cell] of drawer
 * [toDrawerId], placed as [dropItem] places one from a list (its grid [columns] by [rows], showing the apps of
 * [installed], null for all), and taken out of the folder's group when that is your own or Hidden; from Personal, Work,
 * Private space or a dynamic group it is only placed. Null for a box that is no folder, a folder with no group, a key
 * your own or Hidden group doesn't hold or a shortcut it doesn't, and where [dropItem] refuses.
 */
fun LauncherSettings.dropOutOfFolder(
    boxId: String,
    key: String,
    toDrawerId: String,
    cell: Cell,
    columns: Int,
    rows: Int,
    installed: Set<String>?,
): LauncherSettings? {
    val groupId = (appBox(boxId)?.kind as? AppBoxKind.Folder)?.groupId ?: return null
    val group = groups.firstOrNull { it.id == groupId } ?: return null
    if (group.storesMembers && key !in group.apps) return null
    val shortcut = parseShortcutMember(key)
    val section = if (shortcut == null) Section.App(key) else group.shortcuts.firstOrNull { it.key == shortcut } ?: return null
    val placed = dropItem(null, section, toDrawerId, cell, columns, rows, installed, fromFolder = true) ?: return null
    if (!group.storesMembers) return placed
    return if (section is Section.Shortcut) placed.setShortcutInGroup(groupId, section, false) else placed.setInGroup(groupId, key, false)
}
