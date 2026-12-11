package com.paul.launcher

import android.appwidget.AppWidgetManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.paul.launcher.ui.theme.groupShape

/**
 * The rows that edit [look]: the Look tiles (Card, Translucent card, Bare), then Show title; for a [list] also Snap to items
 * (on is [ScrollSnap.Item], off Free) and Scroll direction; each change goes to [onChange] as the whole look.
 */
@Composable
internal fun ItemLookRows(look: ItemLook, list: Boolean = false, onChange: (ItemLook) -> Unit) {
    val count = if (list) 2 else 1
    LookTiles(frameLookOf(look.style, look.opaque), look.showTitle) { onChange(look.copy(style = it.style, opaque = it.opaque)) }
    SettingsGroup {
        SettingsSwitchRow(
            headline = stringResource(R.string.item_look_show_title),
            supporting = stringResource(R.string.item_look_show_title_hint),
            checked = look.showTitle,
            onCheckedChange = { onChange(look.copy(showTitle = it)) },
            shape = groupShape(0, count),
        )
        if (list) {
            SettingsSwitchRow(
                headline = stringResource(R.string.item_look_snap),
                supporting = stringResource(R.string.item_look_snap_hint),
                checked = look.snap == ScrollSnap.Item,
                onCheckedChange = { onChange(look.copy(snap = if (it) ScrollSnap.Item else ScrollSnap.Free)) },
                shape = groupShape(1, count),
            )
        }
    }
    if (list) BoxScrollChoice(look.scroll, R.string.item_look_scroll_hint) { onChange(look.copy(scroll = it)) }
}

/**
 * The Appearance page of widget [appWidgetId], titled with its provider's label ("Widget" when the provider is gone):
 * [ItemLookRows] on its look, saved through [setWidgetLook]. For an id no drawer holds (or null) it only says the
 * widget is no longer placed.
 */
@Composable
internal fun WidgetAppearancePage(
    settings: LauncherSettings,
    appWidgetId: Int?,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val placed = appWidgetId != null && appWidgetId in settings.widgetIds()
    val label = remember(appWidgetId) {
        appWidgetId?.let { AppWidgetManager.getInstance(context).getAppWidgetInfo(it)?.loadLabel(context.packageManager) }
    }
    SettingsPage(label ?: stringResource(R.string.item_title_widget), onBack, modifier) {
        if (placed) {
            ItemLookRows(settings.widgetLook(appWidgetId)) { onSettingsChange(settings.setWidgetLook(appWidgetId, it)) }
        } else {
            Text(
                stringResource(R.string.widget_not_placed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
