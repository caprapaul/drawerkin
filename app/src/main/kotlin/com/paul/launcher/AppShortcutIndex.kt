package com.paul.launcher

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.ShortcutQuery
import android.content.pm.ShortcutInfo
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * One enabled dynamic or manifest shortcut of an app, as search matches it: [label] is its short label (else the long
 * one), [profile] the serial of its work profile or private space (null in the launcher's own), [activity] the class
 * name of the activity it belongs to, when it names one.
 */
internal data class IndexedShortcut(val packageName: String, val id: String, val label: String, val profile: Long?, val activity: String?)

/** Where the index reads shortcuts from; empty without the shortcut permission. */
internal interface ShortcutIndexSource {
    /** The shortcuts of every app of every profile. */
    fun all(): List<IndexedShortcut>

    /** The shortcuts of [packageName] in [user]'s profile. */
    fun ofPackage(packageName: String, user: UserHandle): List<IndexedShortcut>

    /** Whether the source may read shortcuts at all; false while this launcher isn't the default one. */
    fun hasPermission(): Boolean = true
}

/** The real [ShortcutIndexSource], through [LauncherApps]; only the default launcher may read shortcuts. */
internal class LauncherShortcutIndexSource(private val context: Context) : ShortcutIndexSource {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)

    override fun hasPermission(): Boolean = try {
        launcherApps.hasShortcutHostPermission()
    } catch (e: RuntimeException) {
        Log.w(TAG, "reading the shortcut permission failed", e)
        false
    }

    override fun all(): List<IndexedShortcut> =
        if (!hasPermission()) emptyList() else launcherApps.profiles.flatMap { read(it, null) }

    override fun ofPackage(packageName: String, user: UserHandle): List<IndexedShortcut> =
        if (!hasPermission()) emptyList() else read(user, packageName)

    /** [user]'s shortcuts, of [packageName] if given; nothing for a profile in quiet mode or one that throws. */
    private fun read(user: UserHandle, packageName: String?): List<IndexedShortcut> = try {
        if (users.isQuietModeEnabled(user)) {
            emptyList()
        } else {
            val profile = profileSerial(context, user)
            val query = ShortcutQuery().setQueryFlags(ShortcutQuery.FLAG_MATCH_DYNAMIC or ShortcutQuery.FLAG_MATCH_MANIFEST)
            if (packageName != null) query.setPackage(packageName)
            launcherApps.getShortcuts(query, user).orEmpty().mapNotNull { indexed(it, profile) }
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "reading the shortcuts of $user failed", e)
        emptyList()
    }

    private companion object {
        const val TAG = "AppShortcutIndex"
    }
}

/** The serial of [user]'s profile as [AppEntry.profile] has it: null for the launcher's own. */
internal fun profileSerial(context: Context, user: UserHandle): Long? =
    if (user == Process.myUserHandle()) null else context.getSystemService(UserManager::class.java).getSerialNumberForUser(user)

/** [info] as an index entry of [profile]; null when it isn't enabled, is only pinned, or has no label. */
private fun indexed(info: ShortcutInfo, profile: Long?): IndexedShortcut? {
    if (!info.isEnabled || !(info.isDynamic || info.isDeclaredInManifest)) return null
    val label = listOfNotNull(info.shortLabel, info.longLabel).map { it.toString() }.firstOrNull { it.isNotBlank() } ?: return null
    return IndexedShortcut(info.`package`, info.id, label, profile, info.activity?.className)
}

/** [this] with the entries of [packageName] in [profile] replaced by [fresh]; other packages and profiles stay. */
internal fun List<IndexedShortcut>.withPackage(packageName: String, profile: Long?, fresh: List<IndexedShortcut>): List<IndexedShortcut> =
    filterNot { it.packageName == packageName && it.profile == profile } + fresh

/** Builds the source [rememberLoadedApps] reads shortcuts from; tests swap it. */
internal var shortcutIndexSource: (Context) -> ShortcutIndexSource = ::LauncherShortcutIndexSource

/**
 * Keeps the shortcut index: every [rebuild] and [update] runs on [lane] (one thread at a time) in the order it was
 * asked, each on the index the one before left, so an update is never lost under a build that started earlier.
 */
internal class ShortcutIndex(
    private val scope: CoroutineScope,
    private val lane: CoroutineDispatcher,
    private val source: ShortcutIndexSource,
    private val serialOf: (UserHandle) -> Long?,
) {
    /** The index; empty until the first build returns. */
    var shortcuts: List<IndexedShortcut> by mutableStateOf(emptyList())
        private set

    // Written and read on the lane only.
    private var denied = false

    /** Builds the whole index again. */
    fun rebuild() {
        scope.launch(lane) {
            denied = !source.hasPermission()
            shortcuts = if (denied) emptyList() else source.all()
        }
    }

    /** Builds again if the last build had no shortcut permission. */
    fun rebuildIfDenied() {
        scope.launch(lane) {
            if (!denied) return@launch
            denied = !source.hasPermission()
            shortcuts = if (denied) emptyList() else source.all()
        }
    }

    /** Reads [packageName]'s shortcuts in [user]'s profile again. */
    fun update(packageName: String, user: UserHandle) {
        scope.launch(lane) {
            shortcuts = shortcuts.withPackage(packageName, serialOf(user), source.ofPackage(packageName, user))
        }
    }
}
