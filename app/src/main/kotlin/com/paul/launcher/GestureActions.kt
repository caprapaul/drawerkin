package com.paul.launcher

import android.annotation.SuppressLint
import android.content.Context

/**
 * Opens the notification shade, or fully expanded on the quick settings when [quickSettings]. False when Android
 * doesn't let it: there is no status bar service or the hidden call failed.
 */
fun openShade(context: Context, quickSettings: Boolean): Boolean =
    expandShade(context.getSystemService("statusbar"), quickSettings)

/**
 * Calls the hidden `android.app.StatusBarManager` method `expandNotificationsPanel()`, or `expandSettingsPanel()`
 * when [quickSettings], on [statusBar]. False when [statusBar] is null, has no such method or the call throws.
 */
// The shade has no public API; launchers call these hidden methods (EXPAND_STATUS_BAR allows them), and a failure
// only returns false, so the caller can say so.
@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
internal fun expandShade(statusBar: Any?, quickSettings: Boolean): Boolean {
    if (statusBar == null) return false
    return try {
        statusBar.javaClass.getMethod(if (quickSettings) "expandSettingsPanel" else "expandNotificationsPanel").invoke(statusBar)
        true
    } catch (_: Exception) {
        false
    }
}
