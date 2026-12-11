package com.paul.launcher

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** One entry of an app's long-press menu. */
internal class AppMenuAction(val label: String, val icon: ImageVector? = null, val onClick: () -> Unit)

/**
 * The "Add to…" list for [app]: a row per drawer of [drawers] (Home first), checked for the ids in [holding].
 * Tapping a row calls [onToggle] with its drawer id and whether it was checked, so the caller adds or removes
 * the app there. [onDismiss] closes it.
 */
@Composable
internal fun AddToDialog(
    app: AppEntry,
    drawers: List<DrawerConfig>,
    holding: List<String>,
    onToggle: (drawerId: String, holds: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_title, app.label)) },
        text = {
            Column {
                Text(stringResource(R.string.add_to_hint, app.label), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
                for (drawer in drawers) {
                    val holds = drawer.id in holding
                    Row(
                        Modifier.fillMaxWidth().toggleable(holds, role = Role.Checkbox) { onToggle(drawer.id, holds) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (drawer.id == HOME_ID) Icon(Icons.Filled.Home, null) else Icon(painterResource(R.drawable.ic_drawer), null)
                        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                            Text(drawer.name, style = MaterialTheme.typography.bodyLarge)
                        }
                        Checkbox(holds, onCheckedChange = null)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.edit_done)) } },
    )
}

/**
 * The "Groups…" list for an app or shortcut called [label]: a checkbox row per group of [groups] (your own, then Hidden with an eye-off icon; never Personal or Work), checked for
 * the ids in [holding]; tapping one calls [onToggle] with its id and whether it was checked. Without groups of your own it
 * points to Settings above the rest: a button that dismisses the dialog and calls [onOpenGroups] when given. [onDismiss] closes it.
 */
@Composable
internal fun GroupsDialog(
    label: String,
    groups: List<AppGroup>,
    holding: List<String>,
    onToggle: (groupId: String, holds: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onOpenGroups: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.groups_for_title, label)) },
        text = {
            Column {
                if (groups.all { it.id == HIDDEN_ID }) {
                    val hint = stringResource(R.string.groups_none_hint)
                    if (onOpenGroups == null) {
                        Text(hint, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        TextButton({ onDismiss(); onOpenGroups() }) { Text(hint, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                for (group in groups) {
                    val holds = group.id in holding
                    Row(
                        Modifier.fillMaxWidth().toggleable(holds, role = Role.Checkbox) { onToggle(group.id, holds) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (group.id == HIDDEN_ID) Icon(painterResource(R.drawable.ic_visibility_off), null, Modifier.padding(end = 16.dp))
                        Text(group.name, Modifier.weight(1f).padding(end = 16.dp), style = MaterialTheme.typography.bodyLarge)
                        Checkbox(holds, onCheckedChange = null)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.edit_done)) } },
    )
}
