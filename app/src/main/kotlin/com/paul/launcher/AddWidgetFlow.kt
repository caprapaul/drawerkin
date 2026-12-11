package com.paul.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.ceil

/**
 * Adds a widget to a drawer: allocate an id, bind it to the provider (asking the owner when the launcher may not),
 * let the widget configure itself when it wants to, then hand the new widget and its size to [Ops.onAdded]. A cancel,
 * or a step that throws, frees the id and adds nothing.
 *
 * The bind dialog and the configure screen are other activities, so between steps the flow waits in [pending]; the
 * activity forwards their answers ([onBindResult], [onConfigureResult]) and keeps [pending] across a recreation
 * ([saveState], [restoreState]). [P] describes a provider: `AppWidgetProviderInfo` in the app.
 */
class AddWidgetFlow<P>(private val ops: Ops<P>) {
    interface Ops<P> {
        fun allocateId(): Int
        fun bindIfAllowed(id: Int, provider: P): Boolean

        /** Shows the system dialog asking to allow the bind; the answer comes back through [onBindResult]. */
        fun requestBindPermission(id: Int, provider: P)
        fun needsConfigure(id: Int): Boolean

        /** Shows the widget's configure screen; the answer comes back through [onConfigureResult]. */
        fun startConfigure(id: Int)
        fun deleteId(id: Int)
        /** [widget] is bound and configured, to go into drawer [drawerId] [rows] tall and [cols] wide (null: full width). */
        fun onAdded(drawerId: String, widget: Section.Widget, rows: Int, cols: Int?)

        /** A step threw [e]; the widget is already given up. */
        fun onFailed(e: RuntimeException) {}
    }

    /** The system screen a pending widget waits for. */
    enum class Step { Bind, Configure }

    /** The widget being added: its drawer, id, height in rows, the screen it waits for and its width in columns (null: full width). */
    data class Pending(val drawerId: String, val appWidgetId: Int, val rows: Int, val step: Step, val cols: Int? = null)

    var pending: Pending? = null
        private set

    /**
     * Starts adding [provider]'s widget, [rows] tall and [cols] wide (null: full width), to drawer [drawerId]; an
     * unfinished earlier one is dropped.
     */
    fun start(drawerId: String, provider: P, rows: Int, cols: Int? = null) {
        cancel()
        step {
            val id = ops.allocateId()
            pending = Pending(drawerId, id, rows, Step.Bind, cols)
            if (ops.bindIfAllowed(id, provider)) afterBind() else ops.requestBindPermission(id, provider)
        }
    }

    fun onBindResult(allowed: Boolean) {
        if (pending?.step != Step.Bind) return
        if (allowed) step { afterBind() } else cancel()
    }

    fun onConfigureResult(ok: Boolean) {
        val p = pending?.takeIf { it.step == Step.Configure } ?: return
        if (ok) finish(p) else cancel()
    }

    /** [pending] as strings for the activity's saved state; empty when nothing is pending. */
    fun saveState(): Map<String, String> {
        val p = pending ?: return emptyMap()
        return mapOf(
            KEY_DRAWER to p.drawerId,
            KEY_ID to p.appWidgetId.toString(),
            KEY_ROWS to p.rows.toString(),
            KEY_STEP to p.step.name,
        ) + listOfNotNull(p.cols?.let { KEY_COLS to it.toString() })
    }

    /** Puts back what [saveState] saved; an incomplete state leaves nothing pending, and no width is the full width. */
    fun restoreState(state: Map<String, String>) {
        val drawerId = state[KEY_DRAWER]
        val id = state[KEY_ID]?.toIntOrNull()
        val rows = state[KEY_ROWS]?.toIntOrNull()
        val step = Step.entries.firstOrNull { it.name == state[KEY_STEP] }
        pending = if (drawerId != null && id != null && rows != null && step != null) {
            Pending(drawerId, id, rows, step, state[KEY_COLS]?.toIntOrNull())
        } else {
            null
        }
    }

    private fun afterBind() {
        val p = pending ?: return
        if (ops.needsConfigure(p.appWidgetId)) {
            pending = p.copy(step = Step.Configure)
            ops.startConfigure(p.appWidgetId)
        } else {
            finish(p)
        }
    }

    private fun finish(p: Pending) {
        pending = null
        ops.onAdded(p.drawerId, Section.Widget(p.appWidgetId), p.rows, p.cols)
    }

    /** Drops the pending widget and frees its id. */
    private fun cancel() {
        val p = pending ?: return
        pending = null
        try {
            ops.deleteId(p.appWidgetId)
        } catch (e: RuntimeException) {
            ops.onFailed(e)
        }
    }

    /** Runs [block]; if it throws, gives up on the pending widget. */
    private inline fun step(block: () -> Unit) {
        try {
            block()
        } catch (e: RuntimeException) {
            ops.onFailed(e)
            cancel()
        }
    }

    private companion object {
        const val KEY_DRAWER = "drawer"
        const val KEY_ID = "id"
        const val KEY_ROWS = "rows"
        const val KEY_STEP = "step"
        const val KEY_COLS = "cols"
    }
}

/** A new widget's height in rows of [rowDp]: enough for its minimum height ([minHeightPx] at [density]), at least 1. */
fun defaultWidgetRows(minHeightPx: Int, density: Float, rowDp: Int): Int =
    maxOf(1, ceil(minHeightPx / density / rowDp).toInt())

/**
 * A new widget's width in a grid of [columns] cells [cellDp] wide: enough cells for its minimum width ([minWidthPx]
 * at [density]), at least 1; null (the full width) when that is the whole grid or more.
 */
fun defaultWidgetCols(minWidthPx: Int, density: Float, cellDp: Float, columns: Int): Int? =
    maxOf(1, ceil(minWidthPx / density / cellDp).toInt()).takeIf { it < columns }

/** The system dialog asking the owner to let this launcher bind [id] to [info]'s provider. */
fun bindWidgetIntent(id: Int, info: AppWidgetProviderInfo): Intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)

/** Whether the widget's configure screen must run before it is placed: it has one and doesn't mark it optional. */
fun AppWidgetProviderInfo.needsConfigure(): Boolean {
    if (configure == null) return false
    // Android 12+ providers can say their configure screen is optional; then the widget is placed as it is.
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        (widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) == 0
}

/**
 * A widget the flow finished adding, waiting to be put into drawer [drawerId] [rows] tall and [cols] wide (null: the
 * full width, the drawer's columns).
 */
data class AddedWidget(val drawerId: String, val widget: Section.Widget, val rows: Int, val cols: Int?)

/** The add-widget flow as the drawer editor sees it; MainActivity provides it through [LocalWidgetAdder]. */
interface WidgetAdder {
    /**
     * Starts adding [provider]'s widget, [rows] tall and [cols] wide (null: full width), to drawer [drawerId]; once
     * bound and configured it shows up in [added].
     */
    fun add(drawerId: String, provider: AppWidgetProviderInfo, rows: Int, cols: Int?)

    /** Widgets the flow finished, not yet in the settings; snapshot state, so readers recompose. */
    val added: List<AddedWidget>

    /** [widget] is in the settings now. */
    fun placed(widget: AddedWidget)
}

/** The add-widget flow; null where none runs (tests, previews), so picking a widget does nothing. */
val LocalWidgetAdder = staticCompositionLocalOf<WidgetAdder?> { null }
