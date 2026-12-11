package com.paul.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

/** This launcher's id with the system's widget service; allocated widget ids belong to it. */
const val WIDGET_HOST_ID = 0x4C41

/** The launcher's widget host: one place for later code to hook into how widget views are made. */
class LauncherWidgetHost(context: Context) : AppWidgetHost(context.applicationContext, WIDGET_HOST_ID)

/** The host widget sections create their views with; null where none is running (tests, previews). */
val LocalWidgetHost = staticCompositionLocalOf<AppWidgetHost?> { null }

/**
 * Whether a widget can be reconfigured from the launcher, the rule Launcher3 uses: Android 12+ ([sdk]), a [configure]
 * component and [AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE] among its [features].
 */
// The widget feature flag is only read when sdk >= S.
@SuppressLint("InlinedApi")
fun isReconfigurable(configure: ComponentName?, features: Int, sdk: Int): Boolean =
    sdk >= Build.VERSION_CODES.S && configure != null && features and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0

/** [isReconfigurable] for this provider on this device. */
val AppWidgetProviderInfo.reconfigurable: Boolean
    get() = isReconfigurable(configure, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) widgetFeatures else 0, Build.VERSION.SDK_INT)

/** Reopens a placed widget's own configure screen; MainActivity provides it through [LocalWidgetConfigurer]. */
interface WidgetConfigurer {
    /** Whether widget [appWidgetId]'s provider allows it. */
    fun canReconfigure(appWidgetId: Int): Boolean

    /** Starts widget [appWidgetId]'s configure screen; its result is ignored, the widget updates itself. */
    fun reconfigure(appWidgetId: Int)
}

/** Where none runs (tests, previews, SettingsActivity), a widget's menus have no Widget settings entry. */
val LocalWidgetConfigurer = staticCompositionLocalOf<WidgetConfigurer?> { null }

internal const val WidgetMenuTag = "widgetMenu"

/**
 * What a long press on a widget offers where it opens the widget's menu (a drawer outside edit mode): [remove] takes
 * the widget off its drawer, [resize] edits the drawer with it selected, [appearance] opens its Appearance page. Null where a long press on a widget does
 * nothing.
 */
internal class WidgetActions(
    val remove: (appWidgetId: Int) -> Unit,
    val resize: (appWidgetId: Int) -> Unit,
    val appearance: (appWidgetId: Int) -> Unit,
) {
    /** Whether a press that began on a widget is still down; the drawer's own long-press menu leaves such a press alone. */
    var pressing = false
}

internal val LocalWidgetActions = compositionLocalOf<WidgetActions?> { null }

/** The ids in [allocated] that no drawer keeps, which can be freed. */
fun orphanWidgetIds(allocated: IntArray, keep: Set<Int>): List<Int> = allocated.filter { it !in keep }

/** The lowest and highest height a drawer gives a widget, whatever its provider allows, in dp. */
const val WIDGET_HEIGHT_FLOOR_DP = 48
const val WIDGET_HEIGHT_CAP_DP = 640

/**
 * The heights in dp a widget may take in a drawer: from its minimum resize height ([minDp] when that is 0), at least
 * 48, up to 640 and, on API 31+ ([sdkInt]), its non-zero maximum resize height. A widget that can't be resized
 * vertically gets only its lowest height.
 */
fun widgetHeightRange(minResizeDp: Int, minDp: Int, maxResizeDp: Int, resizeVertical: Boolean, sdkInt: Int): IntRange {
    val low = maxOf(WIDGET_HEIGHT_FLOOR_DP, if (minResizeDp > 0) minResizeDp else minDp)
    if (!resizeVertical) return low..low
    val cap = if (sdkInt >= Build.VERSION_CODES.S && maxResizeDp > 0) {
        minOf(WIDGET_HEIGHT_CAP_DP, maxResizeDp)
    } else {
        WIDGET_HEIGHT_CAP_DP
    }
    return low..maxOf(low, cap)
}

/**
 * The heights in rows of [rowDp] that fit [heightRangeDp]: from the fewest rows as tall as its lowest height, at
 * least 1, up to the most rows no taller than its highest; just the lowest when no more fit.
 */
fun widgetRowRange(heightRangeDp: IntRange, rowDp: Int): IntRange {
    val low = maxOf(1, (heightRangeDp.first + rowDp - 1) / rowDp)
    return low..maxOf(low, heightRangeDp.last / rowDp)
}

/** Whether the owner may change this widget's height. */
val AppWidgetProviderInfo.resizesVertically: Boolean
    get() = resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0

/** [widgetHeightRange] for this provider, whose sizes are px at [density]. */
fun AppWidgetProviderInfo.heightRangeDp(density: Float): IntRange {
    fun dp(px: Int) = (px / density).roundToInt()
    val maxResize = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) maxResizeHeight else 0
    return widgetHeightRange(dp(minResizeHeight), dp(minHeight), dp(maxResize), resizesVertically, Build.VERSION.SDK_INT)
}

/**
 * The least [width, height] in [GRID_UNIT_DP] units a widget may be placed at: as wide as its minimum resize width
 * ([minWidthDp] when that is 0) takes, at least 1, but [defaultWidth] when it can't resize horizontally; as tall as
 * [widgetRowRange] of [heightRangeDp] allows at least. Neither exceeds [defaultWidth] or [defaultRows].
 */
fun leastWidgetSize(
    minResizeWidthDp: Int,
    minWidthDp: Int,
    resizeHorizontal: Boolean,
    heightRangeDp: IntRange,
    defaultWidth: Int,
    defaultRows: Int,
): Pair<Int, Int> {
    val dp = if (minResizeWidthDp > 0) minResizeWidthDp else minWidthDp
    val width = if (resizeHorizontal) maxOf(1, (dp + GRID_UNIT_DP - 1) / GRID_UNIT_DP) else defaultWidth
    val rows = widgetRowRange(heightRangeDp, GRID_UNIT_DP).first
    return minOf(width, defaultWidth) to minOf(rows, defaultRows)
}

/** [leastWidgetSize] for this provider, whose sizes are px at [density], for a default of [defaultWidth] × [defaultRows] units. */
fun AppWidgetProviderInfo.leastSize(density: Float, defaultWidth: Int, defaultRows: Int): Pair<Int, Int> {
    fun dp(px: Int) = (px / density).roundToInt()
    return leastWidgetSize(
        dp(minResizeWidth), dp(minWidth), resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0,
        heightRangeDp(density), defaultWidth, defaultRows,
    )
}

/** Tells the widget it is [widthDp] × [heightDp], so its provider can pick a layout for that size. */
fun AppWidgetHostView.reportSize(widthDp: Float, heightDp: Float) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp)))
    } else {
        reportSizeBelow31(widthDp, heightDp)
    }
}

/** [reportSize] before API 31: the same size as both minimum and maximum. */
@Suppress("DEPRECATION")
internal fun AppWidgetHostView.reportSizeBelow31(widthDp: Float, heightDp: Float) {
    val w = widthDp.roundToInt()
    val h = heightDp.roundToInt()
    updateAppWidgetSize(null, w, h, w, h)
}

/**
 * The widget [appWidgetId] in the frame of [look] (see [ItemFrame]; its title the provider's label), as wide as it may be (the full width, or the columns a drawer packs it into) and
 * [heightDp] tall, told the size it was laid out at. When its provider is gone (or it is an imported placeholder), a
 * "Widget (unavailable)" box of that size; without a host, an empty one. Where there are [LocalWidgetActions], a long press on it opens its menu, Widget settings (when it can be reconfigured), Appearance, Remove and Resize, where the
 * press was; taps and swipes still go where they did.
 */
@Composable
fun WidgetSection(appWidgetId: Int, heightDp: Int, modifier: Modifier = Modifier, look: ItemLook = ItemLook(), onTheme: Boolean = false) {
    val host = LocalWidgetHost.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val info = remember(appWidgetId) { AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val actions = LocalWidgetActions.current
    val configurer = LocalWidgetConfigurer.current
    var pressedAt by remember { mutableStateOf(Offset.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .then(if (actions != null) Modifier.pointerInput(actions) { detectWidgetLongPress(actions) { pressedAt = it; menuOpen = true } } else Modifier)
            .testTag("widget:$appWidgetId"),
    ) {
        val label = (if (look.showTitle) remember(appWidgetId) { info?.loadLabel(context.packageManager) } else null) ?: stringResource(R.string.item_title_widget)
        ItemFrame(look, label, onTheme, Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().onSizeChanged { size = it }) {
                if (host != null && info != null) {
                    // A new view for an id takes the host's updates from any older one, so reopening the drawer works.
                    key(appWidgetId) {
                        val view = remember { host.createView(context, appWidgetId, info) }
                        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
                        // Keyed on the size, so recompositions that don't change it don't tell the widget again.
                        if (size != IntSize.Zero) {
                            LaunchedEffect(view, size, density) {
                                with(density) { view.reportSize(size.width.toDp().value, size.height.toDp().value) }
                            }
                        }
                    }
                }
                if (info == null) {
                    Box(
                        Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.section_widget_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        val reconfigurable = remember(appWidgetId, configurer) { configurer?.canReconfigure(appWidgetId) == true }
        // A point at the press for the menu to hang from; it stays there while the menu fades out.
        Box(Modifier.offset { IntOffset(pressedAt.x.roundToInt(), pressedAt.y.roundToInt()) }) {
            LauncherMenu(
                expanded = menuOpen && actions != null,
                onDismissRequest = { menuOpen = false },
                modifier = Modifier.testTag(WidgetMenuTag),
            ) {
                if (reconfigurable && configurer != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.widget_settings)) },
                        leadingIcon = { Icon(Icons.Filled.Settings, null) },
                        onClick = {
                            menuOpen = false
                            configurer.reconfigure(appWidgetId)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.widget_appearance)) },
                    leadingIcon = { Icon(Icons.Filled.Star, null) },
                    onClick = {
                        menuOpen = false
                        actions?.appearance(appWidgetId)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.widget_remove)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, null) },
                    onClick = {
                        menuOpen = false
                        actions?.remove(appWidgetId)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.widget_resize)) },
                    leadingIcon = { Icon(Icons.Filled.Edit, null) },
                    onClick = {
                        menuOpen = false
                        actions?.resize(appWidgetId)
                    },
                )
            }
        }
    }
}

/**
 * Calls [onLongPress] with where a press was held still past the long-press timeout, then takes the rest of that press
 * so the widget under it gets a cancel instead of a tap. Watches before the widget's view (which takes every press of
 * a clickable widget) and takes nothing until then, so taps still reach the widget and swipes the drawer's gestures.
 * Gives up when a second pointer goes down or a change arrives consumed. Marks [actions] [WidgetActions.pressing] while a
 * press is down.
 */
private suspend fun PointerInputScope.detectWidgetLongPress(actions: WidgetActions, onLongPress: (Offset) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    actions.pressing = true
    try {
        val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                // A second finger or a change someone else already took ends the watch without a long press.
                if (event.changes.count { it.pressed } > 1 || event.changes.any { it.isConsumed }) return@withTimeoutOrNull
            } while (change != null && change.pressed && (change.position - down.position).getDistance() <= viewConfiguration.touchSlop)
        }
        if (ended == null) {
            onLongPress(down.position)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    } finally {
        actions.pressing = false
    }
}
