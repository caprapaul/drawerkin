package com.paul.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.paul.launcher.ui.theme.groupShape

/** The bar's engine name, or "Custom" while a custom URL has no valid host. */
@Composable
internal fun SearchConfig.engineLabel(): String = searchEngineName() ?: stringResource(R.string.search_engine_custom)

/** The Search category row's summary: the search bar drawers' names, or none. */
@Composable
internal fun searchBarsSummary(settings: LauncherSettings): String {
    val bars = settings.searchBars()
    return if (bars.isEmpty()) stringResource(R.string.search_bars_none_short)
    else stringResource(R.string.search_bars_summary, bars.joinToString(", ") { it.name })
}

/** Settings > Search: one row per search bar, each opening that bar's page. */
@Composable
internal fun SearchBarsPage(
    settings: LauncherSettings,
    onOpenPage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bars = settings.searchBars()
    SettingsPage(stringResource(R.string.category_search), onBack, modifier) {
        Text(stringResource(R.string.search_bars_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (bars.isEmpty()) {
            Text(stringResource(R.string.search_bars_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            SettingsGroup {
                bars.forEachIndexed { i, drawer ->
                    val description = stringResource(R.string.drawer_open, drawer.name)
                    val redirect = drawer.searchTap?.let { id -> settings.drawers.firstOrNull { it.id == id } }
                    SettingsRow(
                        headline = drawer.name,
                        supporting = if (redirect != null) stringResource(R.string.search_bar_opens, redirect.name) else drawer.search.summary(),
                        modifier = Modifier.semantics { contentDescription = description },
                        leading = { Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        trailing = if (drawer.id == HOME_ID) ({ HomeIcon() }) else null,
                        shape = groupShape(i, bars.size),
                        onClick = { onOpenPage(searchPage(drawer.id)) },
                    )
                }
            }
        }
    }
}

/** The engine's name, then the enabled targets' names after the separator; just the engine when none is enabled. */
@Composable
private fun SearchConfig.summary(): String {
    val names = targets.filter { it.enabled }.joinToString(", ") { it.name }
    return if (names.isEmpty()) engineLabel() else engineLabel() + stringResource(R.string.summary_separator) + names
}

/**
 * The page of drawer [drawerId]'s search bar: a note when its search tap opens another drawer's search, the bar's
 * look (fill radio rows, icon and hint switches), the web
 * search engine as radio rows (with a URL field under them while Custom is chosen), the bar's search targets, and
 * links to the drawer's Search with and Quick results pages, to its page and to copying another bar's settings. Goes back when the drawer is gone.
 */
@Composable
internal fun SearchPage(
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
    val search = drawer.search
    val onSearchChange = { change: (SearchConfig) -> SearchConfig -> onSettingsChange(settings.updateSearch(drawerId, change)) }
    val redirect = drawer.searchTap?.let { id -> settings.drawers.firstOrNull { it.id == id } }
    val others = settings.searchBars().filter { it.id != drawerId }
    var copying by remember { mutableStateOf(false) }
    SettingsPage(stringResource(R.string.search_bar_title, drawer.name), onBack, modifier) {
        if (redirect != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.search_bar_redirect_hint, redirect.name),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AssistChip(
                onClick = { onOpenPage(searchPage(redirect.id)) },
                label = { Text(stringResource(R.string.search_bar_title, redirect.name)) },
            )
        }
        LookSection(search.look, search.barLook, drawer.background, onSearchChange)
        WebSearchSection(search, onSearchChange)
        SearchTargetsSection(search, onSearchChange)
        val count = if (others.isEmpty()) 3 else 4
        SettingsGroup {
            SettingsRow(
                headline = stringResource(R.string.search_with_style_group),
                shape = groupShape(0, count),
                onClick = { onOpenPage(searchWithPage(drawerId)) },
            )
            SettingsRow(
                headline = stringResource(R.string.search_quick_group),
                shape = groupShape(1, count),
                onClick = { onOpenPage(quickResultsPage(drawerId)) },
            )
            SettingsRow(
                headline = stringResource(R.string.search_bar_drawer_row),
                supporting = drawer.name,
                shape = groupShape(2, count),
                onClick = { onOpenPage(drawerPage(drawerId)) },
            )
            if (others.isNotEmpty()) {
                SettingsRow(
                    headline = stringResource(R.string.search_bar_copy),
                    shape = groupShape(3, count),
                    onClick = { copying = true },
                )
            }
        }
    }
    if (copying) {
        AlertDialog(
            onDismissRequest = { copying = false },
            text = {
                Column(Modifier.width(232.dp)) {
                    others.forEachIndexed { i, from ->
                        SettingsRow(
                            headline = from.name,
                            supporting = from.search.engineLabel(),
                            shape = groupShape(i, others.size),
                            onClick = { copying = false; onSettingsChange(settings.copySearch(from.id, drawerId)) },
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { copying = false }) { Text(stringResource(R.string.search_target_cancel)) } },
        )
    }
}

@Composable
private fun LookSection(look: SearchLook, barLook: ItemLook, background: DrawerBackground, onSearchChange: ((SearchConfig) -> SearchConfig) -> Unit) {
    SectionTitle(stringResource(R.string.search_look_group))
    val opaque = look.opaqueOn(background)
    val fills = listOf(SearchFill.Opaque to R.string.search_fill_opaque, SearchFill.Translucent to R.string.search_fill_translucent)
    SettingsGroup {
        fills.forEachIndexed { i, (fill, label) ->
            val selected = (fill == SearchFill.Opaque) == opaque
            // Not a SettingsRow, for the same reason as the engine rows.
            Surface(Modifier.fillMaxWidth(), shape = groupShape(i, fills.size), color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .selectable(selected, role = Role.RadioButton) { onSearchChange { it.copy(look = it.look.copy(fill = fill)) } }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    RadioButton(selected = selected, onClick = null)
                }
            }
        }
    }
    SettingsGroup {
        SettingsSwitchRow(
            headline = stringResource(R.string.search_show_icon),
            checked = look.showIcon,
            onCheckedChange = { on -> onSearchChange { it.copy(look = it.look.copy(showIcon = on)) } },
            shape = groupShape(0, 2),
        )
        SettingsSwitchRow(
            headline = stringResource(R.string.search_show_hint),
            supporting = stringResource(R.string.search_show_hint_supporting),
            checked = look.showHint,
            onCheckedChange = { on -> onSearchChange { it.copy(look = it.look.copy(showHint = on)) } },
            shape = groupShape(1, 2),
        )
    }
    ItemLookRows(barLook) { change -> onSearchChange { it.copy(barLook = change) } }
}

@Composable
private fun WebSearchSection(search: SearchConfig, onSearchChange: ((SearchConfig) -> SearchConfig) -> Unit) {
    SectionTitle(stringResource(R.string.search_web_group))
    SettingsGroup {
        val engines = SearchEngine.entries
        engines.forEachIndexed { i, engine ->
            val selected = engine == search.engine
            // Not a SettingsRow: its list item would merge the texts away from the selectable node.
            Surface(Modifier.fillMaxWidth(), shape = groupShape(i, engines.size), color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .selectable(selected, role = Role.RadioButton) { onSearchChange { it.copy(engine = engine) } }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(engine.label ?: stringResource(R.string.search_engine_custom), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    RadioButton(selected = selected, onClick = null)
                }
            }
        }
    }
    if (search.engine == SearchEngine.Custom) {
        var url by remember { mutableStateOf(search.customUrl) }
        OutlinedTextField(
            value = url,
            onValueChange = { new -> url = new; onSearchChange { it.copy(customUrl = new) } },
            label = { Text(stringResource(R.string.search_url_label)) },
            placeholder = { Text(stringResource(R.string.search_url_placeholder)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            isError = url.isNotEmpty() && !isValidSearchUrl(url),
            supportingText = if (url.isNotEmpty() && !isValidSearchUrl(url)) ({ Text(stringResource(R.string.search_url_error)) }) else null,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The edit dialog's subject: an existing target, or null for a new one. */
private data class TargetEdit(val target: SearchTarget?)

@Composable
private fun SearchTargetsSection(search: SearchConfig, onSearchChange: ((SearchConfig) -> SearchConfig) -> Unit) {
    var edit by remember { mutableStateOf<TargetEdit?>(null) }
    val targets = search.targets
    SectionTitle(stringResource(R.string.search_targets_group))
    SettingsGroup {
        targets.forEachIndexed { i, target ->
            SettingsRow(
                headline = target.name,
                supporting = target.keyword.ifEmpty { stringResource(R.string.search_target_no_keyword) },
                shape = groupShape(i, targets.size + 1),
                onClick = { edit = TargetEdit(target) },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (i > 0) {
                            IconButton({ onSearchChange { it.moveSearchTarget(target.id, -1) } }) {
                                Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.search_target_move_up))
                            }
                        }
                        if (i < targets.lastIndex) {
                            IconButton({ onSearchChange { it.moveSearchTarget(target.id, 1) } }) {
                                Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.search_target_move_down))
                            }
                        }
                        Switch(checked = target.enabled, onCheckedChange = { on -> onSearchChange { it.setSearchTargetEnabled(target.id, on) } })
                    }
                },
            )
        }
        SettingsRow(
            headline = stringResource(R.string.search_target_add),
            shape = groupShape(targets.size, targets.size + 1),
            onClick = { edit = TargetEdit(null) },
        )
    }
    edit?.let { e ->
        SearchTargetDialog(
            target = e.target,
            others = targets.filter { it.id != e.target?.id },
            onDismiss = { edit = null },
            onSave = { name, url, keyword ->
                onSearchChange { if (e.target == null) it.addSearchTarget(name, url, keyword) else it.updateSearchTarget(e.target.id, name, url, keyword) }
                edit = null
            },
            onDelete = { id -> onSearchChange { it.removeSearchTarget(id) }; edit = null },
        )
    }
}

@Composable
private fun SearchTargetDialog(
    target: SearchTarget?,
    others: List<SearchTarget>,
    onDismiss: () -> Unit,
    onSave: (name: String, url: String, keyword: String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var name by remember { mutableStateOf(target?.name ?: "") }
    var url by remember { mutableStateOf(target?.url ?: "") }
    var keyword by remember { mutableStateOf(target?.keyword ?: "") }
    val urlBad = url.isNotEmpty() && !isValidSearchUrl(url)
    val keywordBad = !isValidKeyword(keyword)
    val taken = if (keywordBad || keyword.isEmpty()) null else others.firstOrNull { it.keyword.equals(keyword, ignoreCase = true) }
    val valid = name.isNotBlank() && isValidSearchUrl(url) && !keywordBad && taken == null
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.search_target_name)) },
                    singleLine = true,
                    modifier = Modifier.width(232.dp),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.search_url_label)) },
                    placeholder = { Text(stringResource(R.string.search_url_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = urlBad,
                    supportingText = if (urlBad) ({ Text(stringResource(R.string.search_url_error)) }) else null,
                    modifier = Modifier.width(232.dp),
                )
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    label = { Text(stringResource(R.string.search_target_keyword)) },
                    singleLine = true,
                    isError = keywordBad || taken != null,
                    supportingText = when {
                        keywordBad -> ({ Text(stringResource(R.string.search_target_keyword_error)) })
                        taken != null -> ({ Text(stringResource(R.string.search_target_keyword_taken, taken.name)) })
                        else -> null
                    },
                    modifier = Modifier.width(232.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, url, keyword) }, enabled = valid) { Text(stringResource(R.string.search_target_save)) }
        },
        dismissButton = {
            Row {
                if (target != null && !target.builtIn) {
                    TextButton(onClick = { onDelete(target.id) }) { Text(stringResource(R.string.search_target_delete)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.search_target_cancel)) }
            }
        },
    )
}
