package com.paul.launcher

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paul.launcher.ui.theme.groupShape

/** Test tag of the 40 dp icon box in a group page's checklist rows. */
internal const val AppRowIconTag = "appRowIcon"
internal const val ShortcutsHeadingTag = "groupShortcutsHeading"
internal const val ShortcutRemoveTag = "groupShortcutRemove"
internal const val UnrestrictedBatteryTag = "unrestrictedBattery"

/**
 * Settings > Groups: a row per group (Work only when [hasWorkProfile], Private space only when [privateSpace] exists) that
 * opens its page, and "New group". A page has Rename, Delete for your own groups, Lock or Unlock, a settings button
 * ([onPrivateSpaceSettings]) and "Hide when locked" for Private space, and a checklist of apps for your own groups and
 * Hidden. Every change goes out through [onSettingsChange].
 */
@Composable
internal fun GroupsPage(
    settings: LauncherSettings,
    hasWorkProfile: Boolean,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
    onPrivateSpaceLocked: (Boolean) -> Unit = {},
    onPrivateSpaceSettings: (() -> Unit)? = null,
    batteryUnrestricted: () -> Boolean = { false },
    onRequestUnrestrictedBattery: () -> Unit = {},
    apps: List<AppEntry> = emptyList(),
    openGroup: String? = null,
    onOpenGroup: (String?) -> Unit = {},
) {
    // The id being renamed, or NEW for the new-group dialog; the id being deleted.
    var naming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val open = settings.groups.firstOrNull { it.id == openGroup }
    // A page whose group is gone (deleted meanwhile) drops its stale route, so Back isn't a no-op.
    if (openGroup != null && open == null) LaunchedEffect(openGroup) { onOpenGroup(null) }
    SettingsPage(
        open?.name ?: stringResource(R.string.category_groups),
        if (open != null) ({ onOpenGroup(null) }) else onBack,
        modifier,
        floatingAction = if (open != null) null else ({
            val addDescription = stringResource(R.string.groups_new)
            ExtendedFloatingActionButton(
                onClick = { naming = NEW_GROUP },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(addDescription) },
                modifier = Modifier.semantics { contentDescription = addDescription },
            )
        }),
    ) {
        if (open != null) {
            GroupPageContent(
                open, settings, apps, onSettingsChange,
                onRename = { naming = open.id },
                onDelete = { deleting = open.id },
                privateSpace = privateSpace,
                hasWorkProfile = hasWorkProfile,
                onPrivateSpaceLocked = onPrivateSpaceLocked,
                onPrivateSpaceSettings = onPrivateSpaceSettings,
                batteryUnrestricted = batteryUnrestricted,
                onRequestUnrestrictedBattery = onRequestUnrestrictedBattery,
            )
        } else {
            Text(stringResource(R.string.groups_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val shown = settings.groups.filter { (it.id != WORK_ID || hasWorkProfile) && (it.id != PRIVATE_ID || privateSpace.exists) }
            SettingsGroup {
                shown.forEachIndexed { i, group ->
                    val description = stringResource(R.string.groups_open, group.name)
                    SettingsRow(
                        headline = group.name,
                        modifier = Modifier.semantics { contentDescription = description },
                        supporting = when (group.id) {
                            PERSONAL_ID -> stringResource(R.string.groups_personal_subtitle)
                            WORK_ID -> stringResource(R.string.groups_work_subtitle)
                            PRIVATE_ID -> stringResource(if (privateSpace.locked) R.string.groups_private_locked else R.string.groups_private_unlocked)
                            else -> if (group.dynamic != null) {
                                stringResource(R.string.groups_dynamic_summary, stringResource(group.dynamic.pickBy.labelRes()), group.dynamic.max)
                            } else if (group.shortcuts.isNotEmpty()) {
                                pluralStringResource(R.plurals.groups_items_count, group.apps.size, group.apps.size)
                            } else {
                                pluralStringResource(R.plurals.groups_apps_count, group.apps.size, group.apps.size)
                            }
                        },
                        shape = groupShape(i, shown.size),
                        onClick = { onOpenGroup(group.id) },
                    )
                }
            }
        }
    }
    naming?.let { id ->
        val current = settings.groups.firstOrNull { it.id == id }
        if (id == NEW_GROUP || current != null) {
            GroupNameDialog(
                title = stringResource(if (id == NEW_GROUP) R.string.groups_new_title else R.string.groups_rename_title),
                initial = current?.name.orEmpty(),
                withKind = id == NEW_GROUP,
                onSave = { name, dynamic ->
                    onSettingsChange(
                        when {
                            id != NEW_GROUP -> settings.renameGroup(id, name)
                            dynamic -> settings.addDynamicGroup(name)
                            else -> settings.addGroup(name)
                        },
                    )
                },
                onDismiss = { naming = null },
            )
        }
    }
    deleting?.let { id ->
        val group = settings.groups.firstOrNull { it.id == id }
        if (group != null) {
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text(stringResource(R.string.groups_delete_title, group.name)) },
                confirmButton = {
                    TextButton(onClick = { onSettingsChange(settings.removeGroup(id)); deleting = null }) {
                        Text(stringResource(R.string.groups_delete_confirm))
                    }
                },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.groups_cancel)) } },
            )
        }
    }
}

private const val NEW_GROUP = "\u0000new"

/** A group's page: a row of action buttons (Rename; Delete for your own groups; Lock, settings and "Hide when locked" for Private space) and, for your own groups and Hidden, a search field over a checkbox row per app of [apps]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.GroupPageContent(
    group: AppGroup,
    settings: LauncherSettings,
    apps: List<AppEntry>,
    onSettingsChange: (LauncherSettings) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    privateSpace: PrivateSpaceState,
    hasWorkProfile: Boolean,
    onPrivateSpaceLocked: (Boolean) -> Unit,
    onPrivateSpaceSettings: (() -> Unit)?,
    batteryUnrestricted: () -> Boolean,
    onRequestUnrestrictedBattery: () -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onRename) { Text(stringResource(R.string.groups_rename)) }
        if (!isBuiltInGroup(group.id)) {
            val deleteText = stringResource(R.string.groups_delete, group.name)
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
        if (group.id == PRIVATE_ID) {
            OutlinedButton(onClick = { onPrivateSpaceLocked(!privateSpace.locked) }) {
                Text(stringResource(if (privateSpace.locked) R.string.private_unlock else R.string.private_lock))
            }
            if (onPrivateSpaceSettings != null) {
                val settingsText = stringResource(R.string.private_space_settings)
                OutlinedButton(onClick = onPrivateSpaceSettings, modifier = Modifier.semantics { contentDescription = settingsText }) {
                    Icon(Icons.Filled.Settings, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(settingsText)
                }
            }
        }
    }
    if (group.id == PRIVATE_ID) {
        SettingsSwitchRow(
            headline = stringResource(R.string.groups_private_hide),
            checked = settings.hidePrivateSpaceWhenLocked,
            onCheckedChange = { onSettingsChange(settings.setHidePrivateSpaceWhenLocked(it)) },
        )
    }
    if (group.id == WORK_ID) {
        SettingsSwitchRow(
            headline = stringResource(R.string.groups_work_pause),
            supporting = stringResource(R.string.groups_work_pause_hint),
            checked = settings.pauseWorkOnLock,
            onCheckedChange = { onSettingsChange(settings.setPauseWorkOnLock(it)) },
        )
        if (settings.pauseWorkOnLock) {
            // Read again on every resume, so the row updates after the system dialog.
            var unrestricted by remember { mutableStateOf(batteryUnrestricted()) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { unrestricted = batteryUnrestricted() }
            SettingsRow(
                headline = stringResource(if (unrestricted) R.string.groups_battery_unrestricted else R.string.groups_battery_optimised),
                modifier = Modifier.testTag(UnrestrictedBatteryTag),
                supporting = if (unrestricted) null else stringResource(R.string.groups_battery_optimised_hint),
                trailing = if (unrestricted) null else ({
                    OutlinedButton(onClick = onRequestUnrestrictedBattery) { Text(stringResource(R.string.groups_battery_allow)) }
                }),
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            SettingsSwitchRow(
                headline = stringResource(R.string.groups_work_biometrics),
                supporting = stringResource(R.string.groups_work_biometrics_hint),
                checked = settings.askBiometricsForWork,
                onCheckedChange = { onSettingsChange(settings.setAskBiometricsForWork(it)) },
            )
        }
    }
    if (group.dynamic != null) {
        DynamicRuleSettings(group, group.dynamic, settings, onSettingsChange, privateSpace.exists, hasWorkProfile)
        return
    }
    if (isSelfFillingGroup(group.id)) return
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val rows = remember(apps, query) { filterApps(visibleApps(apps.filter { !it.privateSpace }, context.packageName, MainActivity::class.java.name), query) }
    val sizePx = with(LocalDensity.current) { 40.dp.roundToPx() }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text(stringResource(R.string.app_chooser_search)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Column {
        rows.forEach { app ->
            val checked = app.key in group.apps
            val icon = rememberAppIcon(app.packageName, app.className, sizePx, settings.themedIcons, app.profile)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, role = Role.Checkbox) { onSettingsChange(settings.setInGroup(group.id, app.key, it)) }.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.testTag(AppRowIconTag).size(40.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
                    if (icon != null) Image(icon.asImageBitmap(), null, Modifier.matchParentSize())
                }
                Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Checkbox(checked, onCheckedChange = null)
            }
        }
    }
    if (group.shortcuts.isNotEmpty()) {
        Text(
            stringResource(R.string.groups_shortcuts),
            Modifier.testTag(ShortcutsHeadingTag),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column {
            group.shortcuts.forEach { shortcut -> GroupShortcutRow(shortcut, settings.themedIcons, sizePx) { onSettingsChange(settings.setShortcutInGroup(group.id, shortcut, false)) } }
        }
    }
}

/** A pinned shortcut of a group: its icon (loaded by [LocalShortcutSystem]), its label and a button calling [onRemove]. */
@Composable
private fun GroupShortcutRow(shortcut: Section.Shortcut, themed: Boolean, iconPx: Int, onRemove: () -> Unit) {
    val system = LocalShortcutSystem.current
    val look by produceState<ShortcutLook?>(null, system, shortcut.key, iconPx, themed) {
        value = system?.let { withContext(Dispatchers.IO) { it.load(shortcut, iconPx, themed) } }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
            look?.icon?.let { Image(it, null, Modifier.matchParentSize()) }
        }
        Text(shortcut.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val description = stringResource(R.string.groups_shortcut_remove, shortcut.label)
        IconButton(onRemove, Modifier.testTag(ShortcutRemoveTag).semantics { contentDescription = description }) { Icon(Icons.Filled.Clear, null) }
    }
}

/** A dialog with a text field starting at [initial]; Save calls [onSave] with the text and closes, Cancel just closes. */
@Composable
internal fun GroupNameDialog(title: String, initial: String, withKind: Boolean, onSave: (String, Boolean) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    var dynamic by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        // Fixed to the dialog's text slot width: a fill-width field inside a dialog never goes idle under Robolectric.
        text = {
            Column(Modifier.width(232.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.groups_name_label)) }, singleLine = true, modifier = Modifier.width(232.dp))
                if (withKind) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(!dynamic, { dynamic = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.groups_kind_manual)) }
                        SegmentedButton(dynamic, { dynamic = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.groups_kind_dynamic)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim(), dynamic); onDismiss() }) { Text(stringResource(R.string.groups_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.groups_cancel)) } },
    )
}

/** The label of the [AppOrder]. */
internal fun AppOrder.labelRes(): Int = when (this) {
    AppOrder.RecentlyUsed -> R.string.order_recently_used
    AppOrder.LeastRecentlyUsed -> R.string.order_least_recently_used
    AppOrder.NewestInstalled -> R.string.order_newest_installed
    AppOrder.OldestInstalled -> R.string.order_oldest_installed
    AppOrder.MostUsed -> R.string.order_most_used
    AppOrder.LeastUsed -> R.string.order_least_used
    AppOrder.NameAZ -> R.string.order_name_az
    AppOrder.NameZA -> R.string.order_name_za
}

private val usageOrders = setOf(AppOrder.RecentlyUsed, AppOrder.LeastRecentlyUsed, AppOrder.MostUsed, AppOrder.LeastUsed)

/** A dynamic group's rule: Up to, Pick, Show, From, and the usage line when an order goes by usage. Every change calls [LauncherSettings.setDynamicRule]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.DynamicRuleSettings(
    group: AppGroup,
    rule: DynamicRule,
    settings: LauncherSettings,
    onSettingsChange: (LauncherSettings) -> Unit,
    hasPrivateSpace: Boolean,
    hasWorkProfile: Boolean,
) {
    fun change(next: DynamicRule) = onSettingsChange(settings.setDynamicRule(group.id, next))
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.groups_up_to), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        val fewer = stringResource(R.string.groups_up_to_fewer)
        val more = stringResource(R.string.groups_up_to_more)
        OutlinedIconButton(
            onClick = { change(rule.copy(max = rule.max - 1)) },
            enabled = rule.max > DYNAMIC_MAX_RANGE.first,
            modifier = Modifier.semantics { contentDescription = fewer },
        ) { Text("\u2212") }
        Text(rule.max.toString(), Modifier.width(48.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        OutlinedIconButton(
            onClick = { change(rule.copy(max = rule.max + 1)) },
            enabled = rule.max < DYNAMIC_MAX_RANGE.last,
            modifier = Modifier.semantics { contentDescription = more },
        ) { Icon(Icons.Filled.Add, null) }
    }
    SettingsGroup {
        OrderDropdown(stringResource(R.string.groups_pick), stringResource(R.string.groups_pick_hint), rule.pickBy, groupShape(0, 2)) { change(rule.copy(pickBy = it)) }
        OrderDropdown(stringResource(R.string.groups_show), stringResource(R.string.groups_show_hint), rule.showBy, groupShape(1, 2)) { change(rule.copy(showBy = it)) }
    }
    Text(stringResource(R.string.groups_from), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val offered = settings.groups.filter {
        !it.isDynamic && (it.id != WORK_ID || hasWorkProfile) && (it.id != PRIVATE_ID || hasPrivateSpace)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        offered.forEach { g ->
            val selected = g.id in rule.sources
            FilterChip(
                selected = selected,
                onClick = {
                    val next = if (selected) rule.sources - g.id else rule.sources + g.id
                    // The last chip stays: a group drawing from nothing shows nothing.
                    if (next.any { id -> offered.any { it.id == id } }) change(rule.copy(sources = next))
                },
                label = { Text(g.name) },
            )
        }
    }
    if (rule.pickBy in usageOrders || rule.showBy in usageOrders) {
        val context = LocalContext.current
        var granted by remember { mutableStateOf(usageAccessGranted(context)) }
        // Back from Android's usage access screen the answer may have changed.
        LifecycleResumeEffect(Unit) {
            granted = usageAccessGranted(context)
            onPauseOrDispose {}
        }
        Text(
            stringResource(if (granted) R.string.groups_usage_granted else R.string.groups_usage_denied),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!granted) {
            OutlinedButton(onClick = { context.startActivity(usageAccessIntent(context)) }) { Text(stringResource(R.string.groups_usage_grant)) }
        }
    }
}

/** A row with [headline] and [supporting] that shows [value]'s label and opens a menu of the eight orders. */
@Composable
private fun OrderDropdown(headline: String, supporting: String, value: AppOrder, shape: Shape, onPick: (AppOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SettingsRow(
            headline = headline,
            supporting = supporting,
            shape = shape,
            onClick = { open = true },
            trailing = {
                Text(stringResource(value.labelRes()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.Filled.ArrowDropDown, null)
            },
        )
        LauncherMenu(open, { open = false }) {
            AppOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text(stringResource(order.labelRes())) },
                    trailingIcon = { if (order == value) Icon(Icons.Filled.Check, null) },
                    onClick = { open = false; onPick(order) },
                )
            }
        }
    }
}
