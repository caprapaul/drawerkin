package com.paul.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.paul.launcher.ui.theme.LauncherTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What another app asks to pin, as the confirm dialog needs it: the system's [LauncherApps.PinItemRequest] in the
 * app, a fake in tests. Either a [Shortcut] or a [Widget].
 */
internal interface PinRequest {
    /** Tells the system the item is placed ([extras]: the widget id for a widget); false when it refuses. */
    fun accept(extras: Bundle?): Boolean

    /** A shortcut: its app, id, short label and user, and its icon [sizePx] square (null when it has none). */
    interface Shortcut : PinRequest {
        val packageName: String
        val shortcutId: String
        val label: String
        val user: UserHandle

        fun icon(sizePx: Int): Bitmap?
    }

    /** A widget of [info]'s provider: its label, preview or icon, and minimum size. */
    interface Widget : PinRequest {
        val info: AppWidgetProviderInfo
    }
}

/** The request [intent] carries, or null when it carries none or one no longer valid (a forged or stale intent). */
internal fun systemPinRequest(context: Context, intent: Intent): PinRequest? {
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val request = try {
        launcherApps.getPinItemRequest(intent)?.takeIf { it.isValid }
    } catch (_: RuntimeException) {
        null
    } ?: return null
    return when (request.requestType) {
        LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT -> request.shortcutInfo?.let { SystemShortcutPin(context, launcherApps, request, it) }
        LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET -> request.getAppWidgetProviderInfo(context)?.let { SystemWidgetPin(request, it) }
        else -> null
    }
}

/** [request]'s accept; a request the system has dropped meanwhile throws, which counts as refused. */
private fun acceptRequest(request: LauncherApps.PinItemRequest, extras: Bundle?): Boolean = try {
    if (extras == null) request.accept() else request.accept(extras)
} catch (e: RuntimeException) {
    Log.w(PIN_TAG, "accepting a pin request failed", e)
    false
}

private class SystemShortcutPin(
    private val context: Context,
    private val launcherApps: LauncherApps,
    private val request: LauncherApps.PinItemRequest,
    private val info: ShortcutInfo,
) : PinRequest.Shortcut {
    override val packageName: String get() = info.`package`
    override val shortcutId: String get() = info.id
    override val label: String get() = info.shortLabel?.toString().orEmpty()
    override val user: UserHandle get() = info.userHandle

    override fun icon(sizePx: Int): Bitmap? = try {
        val drawable = launcherApps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)
            ?: context.packageManager.getApplicationIcon(info.`package`)
        renderAppIcon(drawable, sizePx, themed = false, containerColor = 0, glyphColor = 0)
    } catch (_: Exception) {
        // The app's resources can be gone (NameNotFoundException) or broken; the dialog then shows no icon.
        null
    }

    override fun accept(extras: Bundle?) = acceptRequest(request, extras)
}

private class SystemWidgetPin(private val request: LauncherApps.PinItemRequest, override val info: AppWidgetProviderInfo) : PinRequest.Widget {
    override fun accept(extras: Bundle?) = acceptRequest(request, extras)
}

/**
 * How a widget pinned to a drawer on [screen] is sized: as the widget picker sizes it, rows and columns in units
 * (null: full width).
 */
internal fun pinnedWidgetSize(minWidthPx: Int, minHeightPx: Int, density: Float, screen: ScreenDp): Pair<Int, Int?> {
    val columns = autoGridSize(screen).first
    return defaultWidgetRows(minHeightPx, density, GRID_UNIT_DP) to defaultWidgetCols(minWidthPx, density, GRID_UNIT_DP.toFloat(), columns)
}

/**
 * [settings] with [widget] added to drawer [drawerId] [rows] tall and [cols] wide (null: full width), or as small as
 * [info]'s least size; null when there is no room.
 */
private fun LauncherSettings.withWidget(
    drawerId: String, widget: Section.Widget, rows: Int, cols: Int?, screen: ScreenDp, info: AppWidgetProviderInfo, density: Float,
): LauncherSettings? {
    val width = cols ?: gridSizeOf(drawerId, screen).first
    val (minWidth, minHeight) = info.leastSize(density, width, rows)
    return addSection(drawerId, widget, width, rows, screen, minWidth = minWidth, minHeight = minHeight)
}

/**
 * Confirms another app's request to pin a shortcut (Chrome's "Add to Home screen", a contact) or a widget: a dialog
 * over that app with the item and a choice of drawer, Home first. Add places it in that drawer's first free cell
 * and accepts the request; Cancel, Back or a tap outside finish without accepting, so the system drops it. A widget is
 * bound through [AddWidgetFlow] first (asking the owner when the launcher may not bind it); its configure screen
 * doesn't run, the pinning app has set it up. Only the default launcher is sent these intents; one without a valid
 * request finishes at once.
 */
class PinItemActivity : ComponentActivity() {
    private lateinit var request: PinRequest
    private val store by lazy { SettingsStore.from(this) }
    private val widgetHost by lazy { LauncherWidgetHost(this) }
    private val appWidgetManager by lazy { AppWidgetManager.getInstance(this) }

    private val bindRequest: ActivityResultLauncher<Intent> = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        widgetFlow.onBindResult(allowed = it.resultCode == RESULT_OK)
    }
    private val widgetFlow: AddWidgetFlow<AppWidgetProviderInfo> = AddWidgetFlow(object : AddWidgetFlow.Ops<AppWidgetProviderInfo> {
        override fun allocateId() = widgetHost.allocateAppWidgetId()

        override fun bindIfAllowed(id: Int, provider: AppWidgetProviderInfo) =
            appWidgetManager.bindAppWidgetIdIfAllowed(id, provider.profile, provider.provider, null)

        override fun requestBindPermission(id: Int, provider: AppWidgetProviderInfo) =
            bindRequest.launch(bindWidgetIntent(id, provider))

        // The pinning app has set its widget up already, as Pixel launchers assume.
        override fun needsConfigure(id: Int) = false

        override fun startConfigure(id: Int) {
            error("a pinned widget is not configured")
        }

        override fun deleteId(id: Int) = widgetHost.deleteAppWidgetId(id)

        override fun onAdded(drawerId: String, widget: Section.Widget, rows: Int, cols: Int?) = placeWidget(drawerId, widget, rows, cols)

        override fun onFailed(e: RuntimeException) {
            Log.w(PIN_TAG, "pinning a widget failed", e)
            toast(getString(R.string.pin_failed))
        }
    })

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        request = requestOf(this, intent) ?: run {
            finish()
            return
        }
        savedInstanceState?.getBundle(STATE_ADD_WIDGET)?.let { state ->
            widgetFlow.restoreState(state.keySet().associateWith { state.getString(it).orEmpty() })
        }
        val settings = store.load(screenDp())
        setContent {
            LauncherTheme(settings.themeMode, settings.wallpaperColors) {
                PinItemDialog(request, settings.drawers, onAdd = ::add, onCancel = ::finish)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val state = Bundle()
        for ((key, value) in widgetFlow.saveState()) state.putString(key, value)
        outState.putBundle(STATE_ADD_WIDGET, state)
    }

    /** Adds the item to drawer [drawerId]; without room there, says so and leaves the dialog open for another choice. */
    private fun add(drawerId: String) {
        // A widget waiting for its bind answer is added once that comes.
        if (widgetFlow.pending != null) return
        when (val r = request) {
            is PinRequest.Shortcut -> addShortcut(r, drawerId)
            is PinRequest.Widget -> addWidget(r, drawerId)
            else -> error("unknown pin request $r")
        }
    }

    // Accepted and saved in one go, so the launcher's pin sync never sees an accepted shortcut no drawer holds.
    private fun addShortcut(r: PinRequest.Shortcut, drawerId: String) {
        val screen = screenDp()
        val settings = store.load(screen)
        val shortcut = Section.Shortcut(r.packageName, r.shortcutId, r.label, profileOf(r.user))
        val next = settings.addShortcut(drawerId, shortcut, screen) ?: return showNoRoom(this, settings.nameOf(drawerId))
        if (!r.accept(null)) return toast(getString(R.string.pin_failed))
        // A drawer holding it already is left as it is.
        if (next != settings) store.save(next)
        added(settings.nameOf(drawerId))
    }

    private fun addWidget(r: PinRequest.Widget, drawerId: String) {
        val screen = screenDp()
        val settings = store.load(screen)
        val (rows, cols) = pinnedWidgetSize(r.info.minWidth, r.info.minHeight, resources.displayMetrics.density, screen)
        // Checked before an id is allocated, so a full drawer doesn't cost a bind.
        if (settings.withWidget(drawerId, Section.Widget(AppWidgetManager.INVALID_APPWIDGET_ID), rows, cols, screen, r.info, resources.displayMetrics.density) == null) {
            return showNoRoom(this, settings.nameOf(drawerId))
        }
        widgetFlow.start(drawerId, r.info, rows, cols)
    }

    /** The bound [widget] goes into drawer [drawerId] once the request is accepted with its id; else its id is freed. */
    private fun placeWidget(drawerId: String, widget: Section.Widget, rows: Int, cols: Int?) {
        val screen = screenDp()
        val settings = store.load(screen)
        val info = (request as PinRequest.Widget).info
        val next = settings.withWidget(drawerId, widget, rows, cols, screen, info, resources.displayMetrics.density)
        val extras = Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, widget.appWidgetId) }
        when {
            next == null -> {
                freeId(widget.appWidgetId)
                showNoRoom(this, settings.nameOf(drawerId))
            }
            !request.accept(extras) -> {
                freeId(widget.appWidgetId)
                toast(getString(R.string.pin_failed))
            }
            else -> {
                store.save(next)
                added(settings.nameOf(drawerId))
            }
        }
    }

    private fun freeId(id: Int) {
        try {
            widgetHost.deleteAppWidgetId(id)
        } catch (e: RuntimeException) {
            Log.w(PIN_TAG, "freeing widget $id failed", e)
        }
    }

    private fun added(drawerName: String) {
        toast(getString(R.string.pin_added_to, drawerName))
        finish()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun LauncherSettings.nameOf(drawerId: String) = drawers.firstOrNull { it.id == drawerId }?.name.orEmpty()

    /** [user] as settings store it: null for the launcher's own profile, else its serial. */
    private fun profileOf(user: UserHandle): Long? =
        if (user == Process.myUserHandle()) null else getSystemService(UserManager::class.java).getSerialNumberForUser(user)

    /** The screen settings resolve Auto columns and rows for. */
    private fun screenDp() = resources.configuration.let { ScreenDp(it.screenWidthDp, it.screenHeightDp) }

    internal companion object {
        /** Where the activity gets its request from; tests swap in a fake. */
        var requestOf: (Context, Intent) -> PinRequest? = ::systemPinRequest

        private const val STATE_ADD_WIDGET = "addWidget"
    }
}

private const val PIN_TAG = "PinItemActivity"

internal const val PinDrawerTag = "pinDrawer"

/** The tallest a widget's preview is drawn in the dialog. */
private const val PreviewMaxDp = 160

/** The widest a widget's preview is drawn: the dialog's content width. */
private const val PreviewMaxWidthDp = 232

private const val ShortcutIconDp = 56

/**
 * The confirm dialog for [request]: its icon (a shortcut) or preview, at most 160 dp tall (a widget; its provider's
 * icon when it has no preview), its label, and "Add to" with a radio row per drawer of [drawers], Home selected.
 * Add calls [onAdd] with the chosen drawer's id; Cancel, Back and a tap outside call [onCancel].
 */
@Composable
internal fun PinItemDialog(request: PinRequest, drawers: List<DrawerConfig>, onAdd: (String) -> Unit, onCancel: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(HOME_ID) }
    val context = LocalContext.current
    val density = LocalDensity.current
    val label = when (request) {
        is PinRequest.Shortcut -> request.label
        is PinRequest.Widget -> remember(request) { widgetLabel(context, request.info) }
        else -> ""
    }
    val image by produceState<Bitmap?>(null, request) {
        value = withContext(Dispatchers.IO) {
            when (request) {
                is PinRequest.Shortcut -> request.icon(with(density) { ShortcutIconDp.dp.roundToPx() })
                is PinRequest.Widget -> widgetPreview(
                    context,
                    request.info,
                    with(density) { PreviewMaxWidthDp.dp.roundToPx() },
                    with(density) { PreviewMaxDp.dp.roundToPx() },
                )
                else -> null
            }
        }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        icon = image?.let { bitmap ->
            {
                val size = if (request is PinRequest.Shortcut) Modifier.size(ShortcutIconDp.dp) else Modifier.heightIn(max = PreviewMaxDp.dp)
                Image(bitmap.asImageBitmap(), contentDescription = null, modifier = size, contentScale = ContentScale.Fit)
            }
        },
        title = { Text(label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.pin_add_to), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.size(4.dp))
                Column(Modifier.selectableGroup()) {
                    for (drawer in drawers) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(drawer.id == chosen, role = Role.RadioButton) { chosen = drawer.id }
                                .padding(vertical = 4.dp)
                                .testTag("$PinDrawerTag:${drawer.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(selected = drawer.id == chosen, onClick = null)
                            Text(drawer.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(chosen) }) { Text(stringResource(R.string.pin_add)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.pin_cancel)) } },
    )
}

/** [info]'s label, or its class name when it has none or it can't be read. */
private fun widgetLabel(context: Context, info: AppWidgetProviderInfo): String = try {
    info.loadLabel(context.packageManager)
} catch (_: RuntimeException) {
    null
} ?: info.provider.shortClassName

/** [info]'s preview image, else its icon, scaled to fit [maxWidth] × [maxHeight] px; null if neither loads. */
private fun widgetPreview(context: Context, info: AppWidgetProviderInfo, maxWidth: Int, maxHeight: Int): Bitmap? = try {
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
    // A provider's resources can be gone or broken; the dialog then shows no picture.
    null
}
