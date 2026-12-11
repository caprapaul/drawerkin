package com.paul.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** One of an app's own shortcuts, as its long-press menu lists it; [icon] is null when it has none. */
internal data class AppShortcut(val id: String, val label: String, val icon: ImageBitmap?)

/** What an app's long-press menu adds from the system: its [shortcuts] and whether Uninstall is offered. */
internal data class AppMenuExtras(val shortcuts: List<AppShortcut>, val canUninstall: Boolean)

/** The Android side of an app's long-press menu; tests use a fake. Every call may block, so none runs on the main thread. */
internal interface AppSystem {
    fun menuExtras(app: AppEntry): AppMenuExtras
    fun startShortcut(app: AppEntry, shortcut: AppShortcut)
    fun openAppInfo(app: AppEntry)
    fun uninstall(app: AppEntry)
}

/** The system behind the app menus; null (tests, previews) means no shortcuts, no App info and no Uninstall. */
internal val LocalAppSystem = staticCompositionLocalOf<AppSystem?> { null }

/** What [menuShortcuts] needs of a `ShortcutInfo`. */
internal data class ShortcutDescriptor(val id: String, val label: String, val fromManifest: Boolean, val rank: Int, val enabled: Boolean)

/** The line between an app's shortcuts and the other menu entries. */
internal const val MenuDividerTag = "menuDivider"

private const val MAX_SHORTCUTS = 4

/** The shortcuts the menu shows: enabled ones only, those of the manifest before the dynamic ones, each by rank, at most 4. */
internal fun menuShortcuts(all: List<ShortcutDescriptor>): List<ShortcutDescriptor> =
    all.filter { it.enabled }.sortedWith(compareBy({ !it.fromManifest }, { it.rank })).take(MAX_SHORTCUTS)

/** Whether the menu may offer Uninstall for [app]: never for the launcher's own package, whose removal would take the launcher away. */
internal fun mayUninstall(app: AppEntry, selfPackage: String): Boolean = app.packageName != selfPackage

private const val ICON_DP = 24

/** The real [AppSystem]: [LauncherApps] for shortcuts and App info, an `ACTION_DELETE` intent for Uninstall. */
internal class LauncherAppSystem(private val context: Context) : AppSystem {
    private val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

    override fun menuExtras(app: AppEntry): AppMenuExtras {
        val user = userOf(context, app.profile) ?: return AppMenuExtras(emptyList(), false)
        return AppMenuExtras(shortcutsOf(app, user), canUninstall(app, user))
    }

    private fun shortcutsOf(app: AppEntry, user: android.os.UserHandle): List<AppShortcut> = try {
        if (!launcherApps.hasShortcutHostPermission()) {
            emptyList()
        } else {
            val query = LauncherApps.ShortcutQuery()
                .setPackage(app.packageName)
                .setActivity(ComponentName(app.packageName, app.className))
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
            val infos = launcherApps.getShortcuts(query, user).orEmpty().associateBy { it.id }
            menuShortcuts(infos.values.map { ShortcutDescriptor(it.id, it.shortLabel?.toString() ?: "", it.isDeclaredInManifest, it.rank, it.isEnabled) })
                .map { d -> AppShortcut(d.id, d.label, infos.getValue(d.id).let { iconOf(it) }) }
        }
    } catch (_: RuntimeException) {
        emptyList()
    }

    private fun iconOf(info: android.content.pm.ShortcutInfo): ImageBitmap? = try {
        val density = context.resources.displayMetrics
        val drawable = launcherApps.getShortcutIconDrawable(info, density.densityDpi)
        drawable?.let { toBitmap(it, (ICON_DP * density.density).toInt().coerceAtLeast(1)).asImageBitmap() }
    } catch (_: RuntimeException) {
        null
    }

    private fun toBitmap(drawable: Drawable, px: Int): Bitmap {
        val bitmap = createBitmap(px, px, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, px, px)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private fun canUninstall(app: AppEntry, user: android.os.UserHandle): Boolean = mayUninstall(app, context.packageName) && try {
        val info = launcherApps.getApplicationInfo(app.packageName, 0, user)
        info.flags and ApplicationInfo.FLAG_SYSTEM == 0
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: RuntimeException) {
        false
    }

    override fun startShortcut(app: AppEntry, shortcut: AppShortcut) {
        val user = userOf(context, app.profile) ?: return
        try {
            launcherApps.startShortcut(app.packageName, shortcut.id, null, null, user)
        } catch (_: RuntimeException) {
        }
    }

    override fun openAppInfo(app: AppEntry) {
        val user = userOf(context, app.profile) ?: return
        try {
            launcherApps.startAppDetailsActivity(ComponentName(app.packageName, app.className), user, null, null)
        } catch (_: RuntimeException) {
        }
    }

    override fun uninstall(app: AppEntry) {
        val user = userOf(context, app.profile) ?: return
        val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null))
            .putExtra(Intent.EXTRA_USER, user)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        } catch (_: RuntimeException) {
        }
    }
}
