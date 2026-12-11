package com.paul.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Process
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.paul.launcher.ui.theme.groupShape
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Test tag of a widget's preview image in the picker. */
internal const val WidgetPreviewTag = "widgetPreview"

private const val PreviewWidthDp = 96
private const val PreviewHeightDp = 72

/** One app's widgets, sorted by label. */
private class WidgetGroup(val appLabel: String, val widgets: List<WidgetChoice>)

private class WidgetChoice(val info: AppWidgetProviderInfo, val label: String)

/** A launcher row its caller describes: [section] named [name] over its [supporting] line, [icon] in the preview slot. */
internal class LauncherRowItem(val section: Section, val name: String, val supporting: String, val icon: @Composable () -> Unit)

/** What the launcher itself offers: the [rows] its caller describes, then Search (when [search]) and the app [boxes] to place. */
internal class LauncherItems(
    val search: Boolean,
    val boxes: List<AppBox>,
    val onBoxSettings: ((AppBox) -> Unit)? = null,
    val rows: List<LauncherRowItem> = emptyList(),
)

/**
 * Full-screen list under a search field: first the launcher's own [launcher] items (none when null) under the app's
 * name, then [providers] grouped by app, apps sorted by label ignoring case; each widget row shows the (rows,
 * columns or null for full width) [sizeOf] gives; tapping a widget calls [onPick], a launcher row [onPickSection].
 * The query keeps what matches it, ignoring case: an app with all its widgets when its label matches, else only the
 * widgets that do; the launcher's rows likewise. Without [widgets] only the launcher's items show: no app groups and
 * no line saying there are no widgets.
 */
@Composable
internal fun WidgetPicker(
    providers: List<AppWidgetProviderInfo>,
    sizeOf: (AppWidgetProviderInfo) -> Pair<Int, Int?>,
    onPick: (AppWidgetProviderInfo) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    launcher: LauncherItems? = null,
    onPickSection: (Section) -> Unit = {},
    widgets: Boolean = true,
) {
    val context = LocalContext.current
    val groups = remember(providers) { groupByApp(providers, context.packageManager) }
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    val appName = stringResource(R.string.app_name)
    val searchName = stringResource(R.string.section_search)
    val launcherAll = launcher != null && (q.isEmpty() || appName.contains(q, ignoreCase = true))
    val showSearch = launcher != null && launcher.search && (launcherAll || searchName.contains(q, ignoreCase = true))
    val boxes = launcher?.boxes.orEmpty().filter { launcherAll || it.name.contains(q, ignoreCase = true) }
    val rows = launcher?.rows.orEmpty().filter { launcherAll || it.name.contains(q, ignoreCase = true) }
    val shownGroups = if (q.isEmpty()) groups else groups.mapNotNull { group ->
        if (group.appLabel.contains(q, ignoreCase = true)) group
        else group.widgets.filter { it.label.contains(q, ignoreCase = true) }.takeIf { it.isNotEmpty() }?.let { WidgetGroup(group.appLabel, it) }
    }
    val showLauncher = rows.isNotEmpty() || showSearch || boxes.isNotEmpty() || launcherAll
    SettingsPage(title = stringResource(R.string.widget_picker_title), onBack = onBack, modifier = modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.widget_picker_search)) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.clear_search)) }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (showLauncher) {
            Box(Modifier.semantics { heading() }) { SectionTitle(appName) }
            if (rows.isEmpty() && !showSearch && boxes.isEmpty()) {
                Text(stringResource(R.string.widget_picker_launcher_none))
            } else {
                SettingsGroup {
                    val count = rows.size + (if (showSearch) 1 else 0) + boxes.size
                    var i = 0
                    rows.forEach { row ->
                        LauncherRow(row.name, row.supporting, row.icon, groupShape(i++, count)) { onPickSection(row.section) }
                    }
                    if (showSearch) {
                        LauncherRow(
                            searchName,
                            stringResource(R.string.widget_size_summary, pluralStringResource(R.plurals.widget_rows, 1, 1), stringResource(R.string.widget_full_width)),
                            { Icon(Icons.Filled.Search, null) },
                            groupShape(i++, count),
                        ) { onPickSection(Section.Search) }
                    }
                    val onBoxSettings = launcher?.onBoxSettings
                    boxes.forEach { box ->
                        LauncherRow(
                            box.name,
                            stringResource(
                                R.string.widget_size_summary,
                                stringResource(if (box.kind is AppBoxKind.List) R.string.app_box_kind_list else R.string.app_box_kind_free_grid),
                                stringResource(R.string.widget_full_width),
                            ),
                            { Icon(painterResource(R.drawable.ic_app_box), null) },
                            groupShape(i++, count),
                            trailing = onBoxSettings?.let { { BoxSettingsButton(box, it) } },
                        ) { onPickSection(Section.AppBox(box.id)) }
                    }
                }
            }
        }
        if ((!widgets || shownGroups.isEmpty()) && q.isNotEmpty() && !showLauncher) {
            Text(stringResource(R.string.widget_picker_no_match, q))
        } else if (widgets && groups.isEmpty()) {
            Text(stringResource(R.string.widget_picker_empty))
        } else if (widgets) {
            shownGroups.forEach { group ->
                Box(Modifier.semantics { heading() }) { SectionTitle(group.appLabel) }
                SettingsGroup {
                    group.widgets.forEachIndexed { i, widget ->
                        WidgetRow(widget, sizeOf(widget.info), groupShape(i, group.widgets.size), onClick = { onPick(widget.info) })
                    }
                }
            }
        }
    }
}

/** The gear at a box row's end: calls [onSettings] with [box]. */
@Composable
private fun BoxSettingsButton(box: AppBox, onSettings: (AppBox) -> Unit) {
    val description = stringResource(R.string.app_box_pick_settings, box.name)
    IconButton(onClick = { onSettings(box) }, modifier = Modifier.size(40.dp).semantics { contentDescription = description }) {
        Icon(Icons.Filled.Settings, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A launcher item: an icon in the preview slot, its [name] and [supporting] text. */
@Composable
private fun LauncherRow(
    name: String,
    supporting: String,
    icon: @Composable () -> Unit,
    shape: Shape,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    SettingsRow(
        headline = name,
        supporting = supporting,
        leading = { Box(Modifier.size(PreviewWidthDp.dp, PreviewHeightDp.dp), contentAlignment = Alignment.Center) { icon() } },
        trailing = trailing,
        shape = shape,
        onClick = onClick,
    )
}

/**
 * [WidgetPicker] over the installed providers for drawer [drawerId] of [settings]. Picking one calls [onDone] and
 * starts adding it through [LocalWidgetAdder], as many rows and cells of the drawer's grid as its minimum size
 * needs; the grid is as wide as this picker inside the safe drawing area, less its 8 dp inset each side. Back calls
 * [onDone] too. The launcher's own items lead the list (Search unless the drawer holds it, and [placeableBoxes]);
 * picking one calls [onDone] and then [onPickSection].
 */
@Composable
internal fun AddWidgetPicker(
    drawerId: String,
    settings: LauncherSettings,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onPickSection: (Section) -> Unit = {},
    onBoxSettings: ((AppBox) -> Unit)? = null,
) {
    BackHandler { onDone() }
    val context = LocalContext.current
    val adder = LocalWidgetAdder.current
    val providers = remember { AppWidgetManager.getInstance(context).getInstalledProvidersForProfile(Process.myUserHandle()) }
    val insets = WindowInsets.safeDrawing
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val drawerPx = constraints.maxWidth - insets.getLeft(density, direction) - insets.getRight(density, direction)
        // The drawer's unit columns, inside its 8 dp inset each side.
        val columns = autoGridSize((drawerPx / density.density).toInt(), 0).first
        WidgetPicker(
            providers,
            sizeOf = { info ->
                defaultWidgetRows(info.minHeight, density.density, GRID_UNIT_DP) to
                    defaultWidgetCols(info.minWidth, density.density, GRID_UNIT_DP.toFloat(), columns)
            },
            onPick = { info ->
                onDone()
                adder?.add(
                    drawerId,
                    info,
                    defaultWidgetRows(info.minHeight, density.density, GRID_UNIT_DP),
                    defaultWidgetCols(info.minWidth, density.density, GRID_UNIT_DP.toFloat(), columns),
                )
            },
            onBack = onDone,
            launcher = LauncherItems(
                search = settings.drawers.firstOrNull { it.id == drawerId }?.items.orEmpty().none { it.section == Section.Search },
                boxes = placeableBoxes(settings, drawerId),
                onBoxSettings = onBoxSettings,
            ),
            onPickSection = {
                onDone()
                onPickSection(it)
            },
        )
    }
}

private fun groupByApp(providers: List<AppWidgetProviderInfo>, pm: PackageManager): List<WidgetGroup> =
    providers.groupBy { it.provider.packageName }
        .map { (packageName, infos) ->
            val appLabel = appLabel(pm, packageName)
            val widgets = infos.map { WidgetChoice(it, it.loadLabel(pm) ?: it.provider.shortClassName) }
            WidgetGroup(appLabel, widgets.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label }))
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.appLabel })

// The flags overload of getApplicationInfo is API 33+.
@Suppress("DEPRECATION")
private fun appLabel(pm: PackageManager, packageName: String): String = try {
    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
} catch (_: PackageManager.NameNotFoundException) {
    packageName
}

/** A widget: its preview (or icon), label and size in the drawer's grid. */
@Composable
private fun WidgetRow(choice: WidgetChoice, size: Pair<Int, Int?>, shape: Shape, onClick: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val boxPx = with(density) { PreviewWidthDp.dp.roundToPx() to PreviewHeightDp.dp.roundToPx() }
    val preview by produceState<Bitmap?>(null, choice.info, boxPx) {
        value = withContext(Dispatchers.IO) { loadPreview(context, choice.info, boxPx.first, boxPx.second) }
    }
    val (rows, cols) = size
    SettingsRow(
        headline = choice.label,
        supporting = stringResource(
            R.string.widget_size_summary,
            pluralStringResource(R.plurals.widget_rows, rows, rows),
            if (cols == null) stringResource(R.string.widget_full_width) else pluralStringResource(R.plurals.widget_columns, cols, cols),
        ),
        leading = {
            Box(Modifier.size(PreviewWidthDp.dp, PreviewHeightDp.dp), contentAlignment = Alignment.Center) {
                preview?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.testTag(WidgetPreviewTag)) }
            }
        },
        shape = shape,
        onClick = onClick,
    )
}

/** [info]'s preview image, else its icon, scaled to fit [maxWidth] × [maxHeight] px; null if neither loads. */
private fun loadPreview(context: Context, info: AppWidgetProviderInfo, maxWidth: Int, maxHeight: Int): Bitmap? = try {
    (info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0))?.let { d ->
        val w = d.intrinsicWidth.takeIf { it > 0 } ?: maxWidth
        val h = d.intrinsicHeight.takeIf { it > 0 } ?: maxHeight
        val scale = minOf(maxWidth.toFloat() / w, maxHeight.toFloat() / h, 1f)
        val bw = (w * scale).roundToInt().coerceAtLeast(1)
        val bh = (h * scale).roundToInt().coerceAtLeast(1)
        createBitmap(bw, bh).also {
            d.setBounds(0, 0, bw, bh)
            d.draw(Canvas(it))
        }
    }
} catch (_: RuntimeException) {
    // A provider's resources can be gone or broken; the row then shows no picture.
    null
}
