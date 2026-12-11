package com.paul.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paul.launcher.ui.theme.groupShape

/**
 * The page of drawer [drawerId]'s Search with item: how it shows the search engine and targets (a row of icons or a
 * list) and its look. Saves into the drawer's [SearchConfig]; goes back when the drawer is gone.
 */
@Composable
internal fun SearchWithPage(
    settings: LauncherSettings,
    drawerId: String,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drawer = settings.drawers.firstOrNull { it.id == drawerId }
    if (drawer == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val search = drawer.search
    val onSearchChange = { change: (SearchConfig) -> SearchConfig -> onSettingsChange(settings.updateSearch(drawerId, change)) }
    SettingsPage(stringResource(R.string.search_with_page_title, drawer.name), onBack, modifier) {
        Text(
            stringResource(R.string.search_with_style_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val styles = listOf(SearchWithStyle.Icons to R.string.search_with_icons, SearchWithStyle.List to R.string.search_with_list)
        SettingsGroup {
            styles.forEachIndexed { i, (option, label) ->
                val selected = option == search.withStyle
                // Not a SettingsRow, for the same reason as the engine rows.
                Surface(Modifier.fillMaxWidth(), shape = groupShape(i, styles.size), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .selectable(selected, role = Role.RadioButton) { onSearchChange { it.copy(withStyle = option) } }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        RadioButton(selected = selected, onClick = null)
                    }
                }
            }
        }
        ItemLookRows(search.withLook, list = true) { change -> onSearchChange { it.copy(withLook = change) } }
    }
}

/**
 * The page of drawer [drawerId]'s Quick results item: which quick results search shows besides apps (calculator,
 * app shortcuts, settings screens) and its look. Saves into the drawer's [SearchConfig]; goes back when the drawer is gone.
 */
@Composable
internal fun QuickResultsPage(
    settings: LauncherSettings,
    drawerId: String,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPage: (String) -> Unit = {},
) {
    val drawer = settings.drawers.firstOrNull { it.id == drawerId }
    if (drawer == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val quick = drawer.search.quick
    val onSearchChange = { change: (SearchConfig) -> SearchConfig -> onSettingsChange(settings.updateSearch(drawerId, change)) }
    SettingsPage(stringResource(R.string.quick_results_page_title, drawer.name), onBack, modifier) {
        Text(
            stringResource(R.string.search_quick_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SettingsGroup {
            SettingsSwitchRow(
                headline = stringResource(R.string.search_quick_calculator),
                checked = quick.calculator,
                onCheckedChange = { on -> onSearchChange { it.copy(quick = it.quick.copy(calculator = on)) } },
                shape = groupShape(0, 3),
            )
            SettingsSwitchRow(
                headline = stringResource(R.string.search_quick_shortcuts),
                checked = quick.shortcuts,
                onCheckedChange = { on -> onSearchChange { it.copy(quick = it.quick.copy(shortcuts = on)) } },
                shape = groupShape(1, 3),
            )
            SettingsSwitchRow(
                headline = stringResource(R.string.search_quick_settings),
                checked = quick.settings,
                onCheckedChange = { on -> onSearchChange { it.copy(quick = it.quick.copy(settings = on)) } },
                shape = groupShape(2, 3),
            )
        }
        SettingsGroup {
            SettingsRow(
                headline = stringResource(R.string.quick_results_apps),
                supporting = if (quick.shortcutsOff.isEmpty()) stringResource(R.string.quick_results_apps_all)
                else pluralStringResource(R.plurals.quick_results_apps_off, quick.shortcutsOff.size, quick.shortcutsOff.size),
                modifier = if (quick.shortcuts) Modifier else Modifier.alpha(0.38f),
                onClick = if (quick.shortcuts) ({ onOpenPage(quickResultsAppsPage(drawerId)) }) else null,
            )
        }
        ItemLookRows(drawer.search.quickLook, list = true) { change -> onSearchChange { it.copy(quickLook = change) } }
    }
}

/**
 * The page of drawer [drawerId]'s Shortcut apps: which of the [apps] that own an indexed shortcut in [shortcuts] the
 * Quick results item shows shortcuts of. Saves `shortcutsOff` into the drawer's [SearchConfig]; goes back when the drawer is gone.
 */
@Composable
internal fun QuickResultsAppsPage(
    settings: LauncherSettings,
    drawerId: String,
    apps: List<AppEntry>,
    shortcuts: List<IndexedShortcut>,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drawer = settings.drawers.firstOrNull { it.id == drawerId }
    if (drawer == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val off = drawer.search.quick.shortcutsOff
    val setOff = { next: Set<String> -> onSettingsChange(settings.updateSearch(drawerId) { it.copy(quick = it.quick.copy(shortcutsOff = next)) }) }
    val listed = remember(shortcuts, apps) { shortcutApps(shortcuts, apps) }
    var query by rememberSaveable { mutableStateOf("") }
    val rows = remember(listed, query) { filterApps(listed, query) }
    val sizePx = with(LocalDensity.current) { 40.dp.roundToPx() }
    SettingsPage(stringResource(R.string.quick_results_apps_page_title, drawer.name), onBack, modifier) {
        if (listed.isEmpty()) {
            Text(
                stringResource(R.string.quick_results_apps_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SettingsPage
        }
        val keys = listed.mapTo(HashSet()) { it.key }
        SettingsSwitchRow(
            headline = stringResource(R.string.quick_results_apps_all),
            checked = keys.none { it in off },
            onCheckedChange = { on -> setOff(if (on) off - keys else off + keys) },
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.app_chooser_search)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Column {
            rows.forEach { app ->
                val checked = app.key !in off
                val icon = rememberAppIcon(app.packageName, app.className, sizePx, settings.themedIcons, app.profile)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .toggleable(checked, role = Role.Checkbox) { on -> setOff(if (on) off - app.key else off + app.key) }
                        .padding(vertical = 8.dp),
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
    }
}
