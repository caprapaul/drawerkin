package com.paul.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.paul.launcher.ui.theme.groupShape
import kotlin.math.roundToInt

/** The name and kind choice of the "New app box" dialog. */
private const val NEW_BOX = "\u0000new"

/**
 * Settings > App boxes: a row per box (the built-in All apps first) that opens its page, and "New app box". A box's page
 * sets its name, its apps (a list's groups and tabs, a free grid's group), its look and its docking, and deletes it
 * (not the built-in one). Every change goes out through [onSettingsChange].
 */
@Composable
internal fun AppBoxesPage(
    settings: LauncherSettings,
    hasWorkProfile: Boolean,
    hasPrivateSpace: Boolean,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    openBox: String? = null,
    onOpenBox: (String?) -> Unit = {},
    installed: Set<String>? = null,
    apps: List<AppEntry> = emptyList(),
    onOpenPage: (String) -> Unit = {},
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val open = openBox?.let { settings.appBox(it) }
    // A page whose box is gone (deleted meanwhile) drops its stale route, so Back isn't a no-op.
    if (openBox != null && open == null) LaunchedEffect(openBox) { onOpenBox(null) }
    SettingsPage(
        open?.name ?: stringResource(R.string.category_app_boxes),
        if (open != null) ({ onOpenBox(null) }) else onBack,
        modifier,
        floatingAction = if (open != null) null else ({
            val addDescription = stringResource(R.string.app_boxes_new)
            ExtendedFloatingActionButton(
                onClick = { naming = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(addDescription) },
                modifier = Modifier.semantics { contentDescription = addDescription },
            )
        }),
    ) {
        if (open != null) {
            BoxPageContent(open, settings, hasWorkProfile, hasPrivateSpace, onSettingsChange, installed, apps, onOpenPage, onDelete = { deleting = open.id })
        } else {
            Text(stringResource(R.string.app_boxes_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingsGroup {
                settings.appBoxes.forEachIndexed { i, box ->
                    val description = stringResource(R.string.app_boxes_open, box.name)
                    SettingsRow(
                        headline = box.name,
                        modifier = Modifier.semantics { contentDescription = description },
                        supporting = boxSupporting(box, settings),
                        shape = groupShape(i, settings.appBoxes.size),
                        onClick = { onOpenBox(box.id) },
                    )
                }
            }
        }
    }
    if (naming) {
        NewBoxDialog(
            groups = settings.folderGroups(hasWorkProfile, hasPrivateSpace),
            onCreate = { name, kind ->
                val next = settings.addBoxOfKind(name, kind)
                if (next != settings) {
                    onSettingsChange(next)
                    onOpenBox(next.appBoxes.last().id)
                }
            },
            onDismiss = { naming = false },
        )
    }
    deleting?.let { id ->
        val box = settings.appBox(id)
        if (box != null) {
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text(stringResource(R.string.app_box_delete_title, box.name)) },
                text = settings.ownedGroup(id)
                    ?.takeIf { owned -> settings.appBoxes.none { it.id != id && it.shows(owned) } }
                    ?.let { owned ->
                        { Text(stringResource(R.string.app_box_delete_group, settings.groupNames(listOf(owned)).first())) }
                    },
                confirmButton = {
                    TextButton(onClick = { onSettingsChange(settings.removeAppBox(id)); deleting = null }) {
                        Text(stringResource(R.string.app_box_delete_confirm))
                    }
                },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.groups_cancel)) } },
            )
        }
    }
}

/** The drawers box [box] is placed on: where it is docked, or where a drawer holds it in its items or on its search screen. */
private fun LauncherSettings.drawersHolding(box: AppBox): List<DrawerConfig> =
    drawers.filter { d -> if (box.dock != null) d.id in box.dockOn else d.holdsBox(box.id) }

/** The names of the drawers holding [box]; a drawer that holds it only on its search screen is named "<drawer> search screen". */
@Composable
private fun LauncherSettings.drawersOf(box: AppBox): List<String> {
    val section = Section.AppBox(box.id)
    return drawersHolding(box).map { d ->
        if (box.dock == null && d.items.none { it.section == section }) stringResource(R.string.app_box_on_search_screen, d.name) else d.name
    }
}

private fun LauncherSettings.groupNames(ids: List<String>): List<String> = ids.mapNotNull { id -> groups.firstOrNull { it.id == id }?.name }

/** "List", its groups and where it sits, as the list's supporting line. */
@Composable
private fun boxSupporting(box: AppBox, settings: LauncherSettings): String {
    val kind = when (val k = box.kind) {
        is AppBoxKind.List -> stringResource(R.string.app_box_kind_list) to settings.groupNames(k.groups).joinToString(", ")
        is AppBoxKind.FreeGrid -> stringResource(R.string.app_box_kind_free_grid) to
            (settings.groupNames(listOfNotNull(k.groupId)).firstOrNull() ?: stringResource(R.string.app_box_no_group))
        is AppBoxKind.Folder -> stringResource(R.string.app_box_kind_folder) to
            (settings.groupNames(listOfNotNull(k.groupId)).firstOrNull() ?: stringResource(R.string.app_box_no_group))
    }
    val drawers = settings.drawersOf(box).joinToString(", ")
    val where = when {
        box.dock == DockEdge.Top -> stringResource(R.string.app_box_docked_top)
        box.dock == DockEdge.Bottom -> stringResource(R.string.app_box_docked_bottom)
        drawers.isEmpty() -> stringResource(R.string.app_box_not_on_drawer)
        else -> drawers
    }
    return listOf(kind.first, kind.second, where).joinToString(stringResource(R.string.summary_separator))
}

/** The category row's summary: every box's name, "(docked)" after a docked one. */
@Composable
internal fun appBoxesSummary(settings: LauncherSettings): String {
    val docked = stringResource(R.string.summary_box_docked, "%s")
    return settings.appBoxes.joinToString(", ") { if (it.dock != null) docked.format(it.name) else it.name }
}

/** The groups a folder can show, in [LauncherSettings.groups] order: all but Work and Private space where there is none. */
internal fun LauncherSettings.folderGroups(hasWorkProfile: Boolean, hasPrivateSpace: Boolean): List<AppGroup> =
    groups.filter { (hasWorkProfile || it.id != WORK_ID) && (hasPrivateSpace || it.id != PRIVATE_ID) }

/** [this] with box [name] of [kind] added: a folder through [addFolder] (so its own group is made), else [addAppBox]. */
internal fun LauncherSettings.addBoxOfKind(name: String, kind: AppBoxKind): LauncherSettings =
    if (kind is AppBoxKind.Folder) addFolder(name, kind.groupId) else addAppBox(name, kind)

private enum class NewKind { List, FreeGrid, Folder }

/**
 * A dialog asking for a name and a kind (List, Free grid or Folder, which also asks for its group: its own or one of
 * [groups]); Create calls [onCreate] (a folder with a null group id for its own group) and closes, Cancel just closes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewBoxDialog(groups: List<AppGroup>, onCreate: (String, AppBoxKind) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(NewKind.List) }
    var groupId by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_boxes_new_title)) },
        text = {
            Column(Modifier.width(232.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // Fixed to the dialog's text slot width: a fill-width field inside a dialog never goes idle under Robolectric.
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.groups_name_label)) }, singleLine = true, modifier = Modifier.width(232.dp))
                val labels = listOf(R.string.app_box_kind_list, R.string.app_box_kind_free_grid, R.string.app_box_kind_folder)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    NewKind.entries.forEachIndexed { i, k ->
                        SegmentedButton(kind == k, { kind = k }, SegmentedButtonDefaults.itemShape(i, NewKind.entries.size), icon = {}) {
                            Text(stringResource(labels[i]), maxLines = 1)
                        }
                    }
                }
                if (kind == NewKind.Folder) {
                    Text(stringResource(R.string.app_box_group), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = groupId == null, onClick = { groupId = null }, label = { Text(stringResource(R.string.app_box_group_own)) })
                        groups.forEach { g ->
                            FilterChip(selected = groupId == g.id, onClick = { groupId = g.id }, label = { Text(g.name) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onCreate(
                    name.trim(),
                    when (kind) {
                        NewKind.List -> AppBoxKind.List(listOf(PERSONAL_ID), false)
                        NewKind.FreeGrid -> AppBoxKind.FreeGrid(null, emptyMap())
                        NewKind.Folder -> AppBoxKind.Folder(groupId)
                    },
                )
                onDismiss()
            }) { Text(stringResource(R.string.app_boxes_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.groups_cancel)) } },
    )
}

/** The "New group…" chip that ends the group chips. */
@Composable
private fun NewGroupChip(onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(stringResource(R.string.app_box_new_group)) },
        leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) },
    )
}

internal const val TabOrderTag = "tabOrder"
internal const val IdleOrderTag = "idleOrder"

/** Tag of the row of group [id] in the reorder list tagged [list]. */
internal fun orderRowTag(list: String, id: String) = "$list:$id"

private val OrderRowHeight = 56.dp
private val OrderRowGap = 2.dp

/**
 * A reorder list titled [title]: the groups of [ids] that [shown] includes, in the order of [ids], each with a handle to
 * drag it by and "Move up" / "Move down" actions; it needs at least two rows. A move calls [onMove] with the group and the
 * group it now sits before (null when last).
 */
@Composable
private fun ColumnScope.GroupOrderList(title: String, ids: List<String>, shown: List<AppGroup>, tag: String, onMove: (id: String, before: String?) -> Unit) {
    val rows = ids.mapNotNull { id -> shown.firstOrNull { it.id == id } }
    if (rows.size < 2) return
    val currentRows by rememberUpdatedState(rows)
    val currentOnMove by rememberUpdatedState(onMove)
    val step = with(LocalDensity.current) { (OrderRowHeight + OrderRowGap).toPx() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragged by remember { mutableStateOf(0f) }
    val from = rows.indexOfFirst { it.id == dragging }
    val to = if (from < 0) -1 else (from + dragged / step).roundToInt().coerceIn(0, rows.size - 1)
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(OrderRowGap)) {
        rows.forEachIndexed { i, g ->
            val up = stringResource(R.string.app_box_move_up)
            val down = stringResource(R.string.app_box_move_down)
            val shift = when {
                g.id == dragging -> dragged.roundToInt()
                from < 0 -> 0
                i in (from + 1)..to -> -step.roundToInt()
                i in to until from -> step.roundToInt()
                else -> 0
            }
            Surface(
                shape = groupShape(i, rows.size),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shadowElevation = if (g.id == dragging) 4.dp else 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(OrderRowHeight)
                    .zIndex(if (g.id == dragging) 1f else 0f)
                    .offset { IntOffset(0, shift) }
                    .testTag(orderRowTag(tag, g.id))
                    .semantics {
                        customActions = buildList {
                            if (i > 0) add(CustomAccessibilityAction(up) { onMove(g.id, rows[i - 1].id); true })
                            if (i < rows.size - 1) add(CustomAccessibilityAction(down) { onMove(g.id, rows.getOrNull(i + 2)?.id); true })
                        }
                    },
            ) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(g.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Icon(
                        painterResource(R.drawable.ic_drag_handle),
                        stringResource(R.string.app_box_drag_to_reorder, g.name),
                        Modifier
                            .size(48.dp)
                            .padding(12.dp)
                            .pointerInput(g.id) {
                                detectDragGestures(
                                    onDragStart = { dragging = g.id; dragged = 0f },
                                    onDragEnd = {
                                        val list = currentRows
                                        val start = list.indexOfFirst { it.id == g.id }
                                        val target = (start + dragged / step).roundToInt().coerceIn(0, list.size - 1)
                                        if (start >= 0 && target != start) currentOnMove(g.id, list.filter { it.id != g.id }.getOrNull(target)?.id)
                                        dragging = null; dragged = 0f
                                    },
                                    onDragCancel = { dragging = null; dragged = 0f },
                                ) { change, amount ->
                                    change.consume()
                                    dragged += amount.y
                                }
                            },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * A box's page: Name, Apps, Look, Docking and Delete. A change to its tabs, style, title, icon size, columns or
 * labels grows its drawer placements to fit ([growBox]); one a drawer has no room for isn't saved, and a toast names
 * that drawer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.BoxPageContent(
    box: AppBox,
    settings: LauncherSettings,
    hasWorkProfile: Boolean,
    hasPrivateSpace: Boolean,
    onSettingsChange: (LauncherSettings) -> Unit,
    installed: Set<String>?,
    apps: List<AppEntry>,
    onOpenPage: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember(box.id) { mutableStateOf(box.name) }
    var newGroup by rememberSaveable { mutableStateOf(false) }
    var addingToDrawer by rememberSaveable { mutableStateOf(false) }
    val screen = currentScreenDp()
    val context = LocalContext.current
    // A change to what the box needs at least grows its placements, or isn't saved where a drawer has no room for it.
    val grow = { next: LauncherSettings -> next.growBox(box.id, screen) { showNoRoom(context, it.name) }?.let(onSettingsChange) ?: Unit }
    OutlinedTextField(
        value = name,
        onValueChange = { name = it; onSettingsChange(settings.renameAppBox(box.id, it.trim())) },
        label = { Text(stringResource(R.string.groups_name_label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )

    val shown = settings.folderGroups(hasWorkProfile, hasPrivateSpace)
    val folder = box.kind as? AppBoxKind.Folder
    SectionTitle(stringResource(R.string.app_box_apps))
    when (val kind = box.kind) {
        is AppBoxKind.List -> {
            Text(stringResource(R.string.app_box_shows), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.forEach { g ->
                    val selected = g.id in kind.groups
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val next = if (selected) kind.groups - g.id else kind.groups + g.id
                            // The last chip stays: a list with no group shows nothing.
                            if (next.any { id -> shown.any { it.id == id } }) onSettingsChange(settings.setBoxGroups(box.id, next))
                        },
                        label = { Text(g.name) },
                    )
                }
                NewGroupChip { newGroup = true }
            }
            SettingsSwitchRow(
                headline = stringResource(R.string.app_box_tabs),
                checked = kind.showAsTabs,
                onCheckedChange = { grow(settings.setBoxTabs(box.id, it)) },
                supporting = stringResource(R.string.app_box_tabs_hint),
            )
            if (kind.showAsTabs) {
                GroupOrderList(stringResource(R.string.app_box_tab_order), kind.groups, shown, TabOrderTag) { id, before ->
                    onSettingsChange(settings.moveBoxGroup(box.id, id, before))
                }
            }
            Text(stringResource(R.string.app_box_idle), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = kind.idleGroups.isEmpty(),
                    onClick = { onSettingsChange(settings.setBoxIdleGroups(box.id, emptyList())) },
                    label = { Text(stringResource(R.string.app_box_idle_same)) },
                )
                shown.forEach { g ->
                    val selected = g.id in kind.idleGroups
                    FilterChip(
                        selected = selected,
                        onClick = { onSettingsChange(settings.setBoxIdleGroups(box.id, if (selected) kind.idleGroups - g.id else kind.idleGroups + g.id)) },
                        label = { Text(g.name) },
                    )
                }
            }
            Text(stringResource(R.string.app_box_idle_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            GroupOrderList(stringResource(R.string.app_box_idle_order), kind.idleGroups, shown, IdleOrderTag) { id, before ->
                onSettingsChange(settings.moveBoxGroup(box.id, id, before, idle = true))
            }
        }
        is AppBoxKind.FreeGrid -> {
            Text(stringResource(R.string.app_box_group), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (kind.groupId == null) {
                    FilterChip(selected = true, onClick = {}, label = { Text(stringResource(R.string.app_box_group_none)) })
                }
                shown.filter { it.id != HIDDEN_ID && it.id != PRIVATE_ID && !it.isDynamic }.forEach { g ->
                    FilterChip(
                        selected = g.id == kind.groupId,
                        onClick = { onSettingsChange(settings.setBoxGroup(box.id, g.id)) },
                        label = { Text(g.name) },
                    )
                }
                NewGroupChip { newGroup = true }
            }
        }
        is AppBoxKind.Folder -> FolderGroupRow(box, kind, shown, settings, onSettingsChange) { newGroup = true }
    }

    SectionTitle(stringResource(R.string.app_box_look))
    if (folder != null) {
        FolderLookSettings(box, settings, apps, onSettingsChange)
        // The popup's items take the box's size and labels; the cell follows the drawer.
        IconSizeChoice(box.look.iconSize) { grow(settings.setBoxLook(box.id, box.look.copy(iconSize = it))) }
        SettingsSwitchRow(
            headline = stringResource(R.string.settings_show_labels),
            checked = box.look.showLabels,
            onCheckedChange = { grow(settings.setBoxLook(box.id, box.look.copy(showLabels = it))) },
            supporting = stringResource(R.string.settings_show_labels_hint),
        )
    } else {
        LookTiles(frameLookOf(box.look.style, box.look.opaque), box.look.showTitle) {
            grow(settings.setBoxLook(box.id, box.look.copy(style = it.style, opaque = it.opaque)))
        }
        SettingsSwitchRow(
            headline = stringResource(R.string.app_box_show_title),
            checked = box.look.showTitle,
            onCheckedChange = { grow(settings.setBoxLook(box.id, box.look.copy(showTitle = it))) },
            supporting = stringResource(R.string.app_box_show_title_hint),
        )
        if (box.look.showTitle) {
            var title by remember(box.id) { mutableStateOf(box.title) }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it; onSettingsChange(settings.setBoxTitle(box.id, it.trim())) },
                label = { Text(stringResource(R.string.app_box_title_label)) },
                placeholder = { Text(box.name) },
                supportingText = { Text(stringResource(R.string.app_box_title_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        IconSizeChoice(box.look.iconSize) { grow(settings.setBoxLook(box.id, box.look.copy(iconSize = it))) }
        BoxColumnsChoice(box.look.columns) { grow(settings.setBoxLook(box.id, box.look.copy(columns = it))) }
        BoxScrollChoice(box.look.scroll) { onSettingsChange(settings.setBoxLook(box.id, box.look.copy(scroll = it))) }
        // A free grid's dragging and edge page-turning work per page, so it always pages.
        if (box.kind is AppBoxKind.List) BoxSnapChoice(box.look.snap) { onSettingsChange(settings.setBoxLook(box.id, box.look.copy(snap = it))) }
        SettingsSwitchRow(
            headline = stringResource(R.string.settings_show_labels),
            checked = box.look.showLabels,
            onCheckedChange = { grow(settings.setBoxLook(box.id, box.look.copy(showLabels = it))) },
            supporting = stringResource(R.string.settings_show_labels_hint),
        )
    }

    if (folder == null) {
        SectionTitle(stringResource(R.string.app_box_docking))
        val edges = listOf<DockEdge?>(null, DockEdge.Top, DockEdge.Bottom)
        val edgeLabels = listOf(R.string.app_box_dock_off, R.string.app_box_dock_top, R.string.app_box_dock_bottom)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            edges.forEachIndexed { i, edge ->
                SegmentedButton(
                    selected = box.dock == edge,
                    onClick = { onSettingsChange(settings.setDock(box.id, edge)) },
                    shape = SegmentedButtonDefaults.itemShape(i, edges.size),
                ) { Text(stringResource(edgeLabels[i])) }
            }
        }
    }
    if (box.dock != null) {
        val drawers = settings.drawers.sortedBy { it.id != HOME_ID }
        SettingsGroup {
            drawers.forEachIndexed { i, d ->
                SettingsSwitchRow(
                    headline = stringResource(R.string.app_box_show_on, d.name),
                    checked = d.id in box.dockOn,
                    onCheckedChange = { onSettingsChange(settings.setDockOn(box.id, d.id, it)) },
                    shape = groupShape(i, drawers.size),
                )
            }
        }
    } else {
        val on = settings.drawersHolding(box)
        val others = settings.drawers.filter { d -> d.items.none { it.section == Section.AppBox(box.id) } }.sortedBy { it.id != HOME_ID }
        Text(
            stringResource(if (on.isEmpty()) R.string.app_box_on_no_drawer else R.string.app_box_on_drawers),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            on.forEach { d ->
                val label = if (d.items.none { it.section == Section.AppBox(box.id) }) {
                    stringResource(R.string.app_box_on_search_screen, d.name)
                } else d.name
                AssistChip(onClick = { onOpenPage(drawerPage(d.id)) }, label = { Text(label) })
            }
            if (others.isNotEmpty()) {
                AssistChip(
                    onClick = { addingToDrawer = true },
                    label = { Text(stringResource(R.string.app_box_add_to_drawer)) },
                    leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) },
                )
            }
        }
        if (addingToDrawer) {
            AlertDialog(
                onDismissRequest = { addingToDrawer = false },
                title = { Text(stringResource(R.string.app_box_add_to_drawer_title)) },
                text = {
                    Column(Modifier.width(232.dp).verticalScroll(rememberScrollState())) {
                        others.forEachIndexed { i, d ->
                            SettingsRow(
                                headline = d.name,
                                shape = MaterialTheme.shapes.medium,
                                onClick = {
                                    addingToDrawer = false
                                    val next = settings.placeAppBox(d.id, box.id, screen, installed, apps)
                                    if (next != null) onSettingsChange(next) else showNoRoom(context, d.name)
                                },
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { addingToDrawer = false }) { Text(stringResource(R.string.groups_cancel)) } },
            )
        }
    }
    if (newGroup) {
        GroupNameDialog(
            title = stringResource(R.string.groups_new_title),
            initial = "",
            withKind = false,
            onSave = { groupName, _ ->
                val added = settings.addGroup(groupName)
                if (added != settings) {
                    val id = added.groups.first { g -> settings.groups.none { it.id == g.id } }.id
                    onSettingsChange(
                        when (val kind = box.kind) {
                            is AppBoxKind.List -> added.setBoxGroups(box.id, kind.groups + id)
                            is AppBoxKind.FreeGrid -> added.setBoxGroup(box.id, id)
                            is AppBoxKind.Folder -> added.setFolderGroup(box.id, id)
                        },
                    )
                }
            },
            onDismiss = { newGroup = false },
        )
    }

    Spacer(Modifier.size(8.dp))
    if (box.id == ALL_APPS_BOX_ID) {
        Text(stringResource(R.string.app_box_builtin), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        val deleteText = stringResource(R.string.app_box_delete, box.name)
        OutlinedButton(
            onClick = onDelete,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.semantics { contentDescription = deleteText },
        ) {
            Icon(Icons.Filled.Delete, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(deleteText)
        }
    }
}

/** A one-line row [headline] over [supporting] with a drop-down arrow, opening [menu] under it: the folder page's Group and Icon of rows. */
@Composable
private fun DropdownRow(
    headline: String,
    supporting: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    menu: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        SettingsRow(
            headline = headline,
            supporting = supporting,
            leading = leading,
            trailing = { Icon(Icons.Filled.ArrowDropDown, null) },
            onClick = { open = true },
        )
        LauncherMenu(expanded = open, onDismissRequest = { open = false }) { menu { open = false } }
    }
}

/** A folder's Group row: the group it shows ("Own group" for the one it owns, "No group" with none) and a menu of the [shown] groups and "New group…". */
@Composable
private fun FolderGroupRow(
    box: AppBox,
    kind: AppBoxKind.Folder,
    shown: List<AppGroup>,
    settings: LauncherSettings,
    onSettingsChange: (LauncherSettings) -> Unit,
    onNewGroup: () -> Unit,
) {
    val own = stringResource(R.string.app_box_group_own)
    fun label(g: AppGroup) = if (kind.ownsGroup && g.id == kind.groupId) own else g.name
    val current = shown.firstOrNull { it.id == kind.groupId }?.let(::label) ?: stringResource(R.string.app_box_no_group)
    DropdownRow(stringResource(R.string.app_box_group), current) { close ->
        shown.forEach { g ->
            DropdownMenuItem(text = { Text(label(g)) }, onClick = { close(); onSettingsChange(settings.setFolderGroup(box.id, g.id)) })
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.app_box_new_group)) },
            leadingIcon = { Icon(Icons.Filled.Add, null) },
            onClick = { close(); onNewGroup() },
        )
    }
}

/** The folder's three look tiles, drawn with its own items, and while App icon is chosen the "Icon of" row. */
@Composable
private fun FolderLookSettings(box: AppBox, settings: LauncherSettings, apps: List<AppEntry>, onSettingsChange: (LauncherSettings) -> Unit) {
    val items = remember(settings, box, apps) { settings.folderItems(box, apps).installedIn(apps) }
    val themed = settings.themedIcons
    val icon = folderIcon(box, settings)
    val chosen = when {
        icon is FolderIcon.Item && items.any { it.key == icon.key } -> FolderLook.Item
        icon == FolderIcon.Stacked -> FolderLook.Stacked
        else -> FolderLook.Grid
    }
    val tiles = listOf(
        Triple(FolderLook.Grid, R.string.app_box_folder_look_grid, FolderIcon.Grid),
        Triple(FolderLook.Stacked, R.string.app_box_folder_look_stacked, FolderIcon.Stacked),
        Triple(FolderLook.Item, R.string.app_box_folder_look_item, items.firstOrNull()?.let { FolderIcon.Item(it.key) }),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { (look, label, pick) ->
            val selected = chosen == look
            val enabled = pick != null
            Column(
                Modifier
                    .weight(1f)
                    .alpha(if (enabled) 1f else 0.38f)
                    .testTag(folderTileTag(look))
                    .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) { if (!selected && pick != null) onSettingsChange(settings.setFolderIcon(box.id, pick)) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1.1f).background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.large)) {
                    Box(Modifier.align(Alignment.Center).size(FolderTileIcon)) {
                        val shownLook = if (items.isEmpty()) FolderLook.Empty else look
                        FolderIconArea(shownLook, items, if (selected) (icon as? FolderIcon.Item)?.key ?: (pick as? FolderIcon.Item)?.key else (pick as? FolderIcon.Item)?.key, FolderTileIcon, themed, onWallpaper = false)
                    }
                    if (selected) {
                        Box(Modifier.matchParentSize().border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large))
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (chosen == FolderLook.Item) {
        val current = items.first { it.key == (icon as FolderIcon.Item).key }
        DropdownRow(
            stringResource(R.string.app_box_folder_icon_of),
            itemLabel(current),
            leading = { MemberIcon(current, 40.dp, themed) },
        ) { close ->
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(itemLabel(item)) },
                    leadingIcon = { MemberIcon(item, 32.dp, themed) },
                    onClick = { close(); onSettingsChange(settings.setFolderIcon(box.id, FolderIcon.Item(item.key))) },
                )
            }
        }
    }
}

/** The icon of a folder look tile, the mockup's 48 dp. */
private val FolderTileIcon = 48.dp

/** Tag of the look tile drawing [look] on a folder's page. */
internal fun folderTileTag(look: FolderLook) = "folderTile" + look.name

private fun itemLabel(item: GroupItem): String = when (item) {
    is GroupItem.App -> item.entry.label
    is GroupItem.Shortcut -> item.shortcut.label
}

internal const val BoxColumnsTag = "boxColumns"

/** The box's Columns as Auto and 3 to 7 segments, as the drawer's grid settings show its own. */
@Composable
private fun BoxColumnsChoice(columns: BoxColumns, onPick: (BoxColumns) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_grid_columns), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag(BoxColumnsTag)) {
            BoxColumns.entries.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = option == columns,
                    onClick = { onPick(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, BoxColumns.entries.size),
                ) { Text(option.count?.toString() ?: stringResource(R.string.settings_columns_auto)) }
            }
        }
    }
}

internal const val BoxScrollTag = "boxScroll"

/** The box's Scroll direction as Auto, Vertical and Horizontal segments, with a [hint] under the label. */
@Composable
internal fun BoxScrollChoice(scroll: BoxScroll, hint: Int = R.string.app_box_scroll_hint, onPick: (BoxScroll) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(stringResource(R.string.app_box_scroll), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val labels = mapOf(
            BoxScroll.Auto to stringResource(R.string.settings_columns_auto),
            BoxScroll.Vertical to stringResource(R.string.app_box_scroll_vertical),
            BoxScroll.Horizontal to stringResource(R.string.app_box_scroll_horizontal),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag(BoxScrollTag)) {
            BoxScroll.entries.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = option == scroll,
                    onClick = { onPick(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, BoxScroll.entries.size),
                ) { Text(labels.getValue(option)) }
            }
        }
    }
}

internal const val BoxSnapTag = "boxSnap"

/** How a list box stops when scrolled as Pages, Rows and Free segments, with a hint under the label. */
@Composable
private fun BoxSnapChoice(snap: ScrollSnap, onPick: (ScrollSnap) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(stringResource(R.string.app_box_snap), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.app_box_snap_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val labels = mapOf(
            ScrollSnap.Page to stringResource(R.string.app_box_snap_page),
            ScrollSnap.Item to stringResource(R.string.app_box_snap_item),
            ScrollSnap.Free to stringResource(R.string.app_box_snap_free),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag(BoxSnapTag)) {
            ScrollSnap.entries.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = option == snap,
                    onClick = { onPick(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, ScrollSnap.entries.size),
                ) { Text(labels.getValue(option)) }
            }
        }
    }
}

/** Icon size as three segments, each with a dot of its size, as the drawer's grid settings show it. */
@Composable
private fun IconSizeChoice(size: IconSize, onPick: (IconSize) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_icon_size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val labels = mapOf(
            IconSize.Small to stringResource(R.string.settings_icon_small),
            IconSize.Medium to stringResource(R.string.settings_icon_medium),
            IconSize.Large to stringResource(R.string.settings_icon_large),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            IconSize.entries.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = option == size,
                    onClick = { onPick(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, IconSize.entries.size),
                    icon = {},
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size((option.dp / 3).dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f), CircleShape))
                        }
                        Text(labels.getValue(option))
                    }
                }
            }
        }
    }
}
