package com.paul.launcher

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.ShortcutQuery
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toDrawable

/** How a pinned shortcut draws: its [icon] (null: none), whether it can run, and why not when the app says so. */
internal data class ShortcutLook(val icon: ImageBitmap?, val enabled: Boolean, val disabledMessage: String?)

/** The Android side of pinned shortcuts; tests use a fake. Every call may block, so none runs while composing. */
internal interface ShortcutSystem {
    /** [shortcut]'s look, its icon [iconPx] square and themed when [themed] and it has a monochrome layer. */
    fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean): ShortcutLook

    /** Runs [shortcut]; false when it couldn't. */
    fun start(shortcut: Section.Shortcut): Boolean

    /** Pins exactly the shortcuts in [held] for this launcher in each profile, unpinning the rest. */
    fun syncPins(held: Set<ShortcutKey>)
}

/** The system behind pinned shortcuts; null (tests, previews) means no icon, enabled, and a tap does nothing. */
internal val LocalShortcutSystem = staticCompositionLocalOf<ShortcutSystem?> { null }

/** Bumped when an app's shortcuts change, so pinned shortcuts load their look again; app icons don't reload for it. */
internal val LocalShortcutVersion = compositionLocalOf { 0 }

/**
 * The `pinShortcuts` calls that make one profile's [pinned] shortcuts (package to ids, as the system has them pinned
 * for this launcher) the [held] ones (package to ids, as the drawers hold them): for each package whose two id sets
 * differ, its held ids, sorted; an empty list unpins all of them.
 */
internal fun pinChanges(pinned: Map<String, Set<String>>, held: Map<String, Set<String>>): Map<String, List<String>> =
    (pinned.keys + held.keys)
        .filter { pinned[it].orEmpty() != held[it].orEmpty() }
        .associateWith { held[it].orEmpty().sorted() }

/**
 * Syncs [system]'s pins with the held shortcuts, each sync handed to [run] (a background thread), but only when the
 * held set differs from the one last synced.
 */
internal class PinSync(private val system: ShortcutSystem, private val run: (() -> Unit) -> Unit) {
    private var synced: Set<ShortcutKey>? = null

    fun sync(held: Set<ShortcutKey>) {
        if (held == synced) return
        synced = held
        run { system.syncPins(held) }
    }
}

/**
 * The real [ShortcutSystem], through [LauncherApps]; only the default launcher may use its shortcuts. Themed icons are
 * drawn in [container] and [glyph]; a legacy icon sits on [legacyBackground] inside the system mask.
 */
internal class LauncherShortcutSystem(
    private val context: Context,
    private val container: Int = 0,
    private val glyph: Int = 0,
    private val legacyBackground: Int? = null,
) : ShortcutSystem {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)

    override fun load(shortcut: Section.Shortcut, iconPx: Int, themed: Boolean): ShortcutLook {
        val user = try {
            userOf(context, shortcut.profile)
        } catch (_: RuntimeException) {
            null
        } ?: return ShortcutLook(null, false, null)
        val info = try {
            if (launcherApps.hasShortcutHostPermission()) {
                val query = ShortcutQuery()
                    .setPackage(shortcut.packageName)
                    .setShortcutIds(listOf(shortcut.shortcutId))
                    .setQueryFlags(ShortcutQuery.FLAG_MATCH_PINNED or ShortcutQuery.FLAG_MATCH_DYNAMIC or ShortcutQuery.FLAG_MATCH_MANIFEST)
                launcherApps.getShortcuts(query, user)?.firstOrNull { it.id == shortcut.shortcutId }
            } else {
                null
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "reading shortcut ${shortcut.shortcutId} of ${shortcut.packageName} failed", e)
            null
        }
        val enabled = info?.isEnabled == true
        val icon = info?.let { shortcutIcon(it, user, shortcut.profile, iconPx, themed) } ?: appIcon(shortcut, user, iconPx, themed)
        val message = if (info != null && !enabled) info.disabledMessage?.toString() else null
        return ShortcutLook(icon?.asImageBitmap(), enabled, message)
    }

    /** [info]'s own icon, badged for a work profile; null when it has none or it can't be read. */
    private fun shortcutIcon(info: ShortcutInfo, user: UserHandle, profile: Long?, iconPx: Int, themed: Boolean): Bitmap? = try {
        launcherApps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)?.let { drawable ->
            val icon = renderAppIcon(drawable, iconPx, themed, container, glyph, legacyBackground)
            if (profile == null) icon else badged(icon, user)
        }
    } catch (_: RuntimeException) {
        null
    }

    /** The launcher icon of [shortcut]'s app in its profile, or null when it has none. */
    private fun appIcon(shortcut: Section.Shortcut, user: UserHandle, iconPx: Int, themed: Boolean): Bitmap? = try {
        launcherApps.getActivityList(shortcut.packageName, user).firstOrNull()?.let {
            loadAppIcon(context, shortcut.packageName, it.componentName.className, shortcut.profile, iconPx, themed, container, glyph, legacyBackground)
        }
    } catch (_: RuntimeException) {
        null
    }

    /** [icon] with the system's badge for [user] drawn over it, the same size. */
    private fun badged(icon: Bitmap, user: UserHandle): Bitmap {
        val plain = icon.toDrawable(context.resources)
        val badged = context.packageManager.getUserBadgedIcon(plain, user)
        return if (badged === plain) icon else renderAppIcon(badged, icon.width, themed = false, containerColor = 0, glyphColor = 0)
    }

    override fun start(shortcut: Section.Shortcut): Boolean = try {
        val user = userOf(context, shortcut.profile)
        if (user == null) {
            false
        } else {
            launcherApps.startShortcut(shortcut.packageName, shortcut.shortcutId, null, null, user)
            true
        }
    } catch (e: RuntimeException) {
        // ActivityNotFoundException, SecurityException (not the default launcher), IllegalStateException (user locked).
        Log.w(TAG, "starting shortcut ${shortcut.shortcutId} of ${shortcut.packageName} failed", e)
        false
    }

    override fun syncPins(held: Set<ShortcutKey>) {
        try {
            if (!launcherApps.hasShortcutHostPermission()) return
            val users = context.getSystemService(UserManager::class.java)
            for (user in launcherApps.profiles) {
                // A paused or locked profile throws; its pins stay as they are until the next sync.
                try {
                    val profile = if (user == Process.myUserHandle()) null else users.getSerialNumberForUser(user)
                    val query = ShortcutQuery().setQueryFlags(ShortcutQuery.FLAG_MATCH_PINNED)
                    val pinned = launcherApps.getShortcuts(query, user).orEmpty().groupBy({ it.`package` }, { it.id }).mapValues { it.value.toSet() }
                    val heldHere = held.filter { it.profile == profile }.groupBy({ it.packageName }, { it.shortcutId }).mapValues { it.value.toSet() }
                    for ((packageName, ids) in pinChanges(pinned, heldHere)) {
                        try {
                            launcherApps.pinShortcuts(packageName, ids, user)
                        } catch (e: RuntimeException) {
                            Log.w(TAG, "pinning shortcuts of $packageName failed", e)
                        }
                    }
                } catch (e: RuntimeException) {
                    Log.w(TAG, "syncing pinned shortcuts of $user failed", e)
                }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "syncing pinned shortcuts failed", e)
        }
    }

    private companion object {
        const val TAG = "PinnedShortcuts"
    }
}
