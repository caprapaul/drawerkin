package com.paul.launcher

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.RequiresApi

/** Whether there is a private space (Android 15+), and whether it is locked (quiet mode on). */
data class PrivateSpaceState(val exists: Boolean, val locked: Boolean)

/**
 * What "Install in private space" does for [space], or null while the line isn't offered (no space, or locked): opens
 * the app's page through [viaStore] when the space has a store, else [copy] shows how to copy it in.
 */
internal fun installInPrivateAction(
    space: PrivateSpaceState,
    viaStore: ((String) -> Unit)?,
    copy: (AppEntry) -> Unit,
): ((AppEntry) -> Unit)? = when {
    !space.exists || space.locked -> null
    viaStore != null -> { app -> viaStore(app.packageName) }
    else -> copy
}

/** The broadcasts after which the private space's state and apps are read again: none below API 35. */
internal fun privateSpaceActions(): List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        listOf(
            Intent.ACTION_PROFILE_AVAILABLE,
            Intent.ACTION_PROFILE_UNAVAILABLE,
            Intent.ACTION_PROFILE_ADDED,
            Intent.ACTION_PROFILE_REMOVED,
        )
    } else {
        emptyList()
    }

/**
 * Locks the private space, or asks to unlock it, which makes the system ask for the space's own PIN or fingerprint
 * (the launcher must be the default one). Nothing happens below API 35 or without a private space.
 */
internal fun setPrivateSpaceLocked(context: Context, locked: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    val user = SystemProfiles(context).pickProfiles().privateSpace ?: return
    try {
        context.getSystemService(UserManager::class.java).requestQuietModeEnabled(locked, user)
    } catch (_: SecurityException) {
    }
}

/**
 * The button action that opens the system's private space settings: null below API 36 (without calling [fetch]) or when
 * [fetch] has no sender; else a lambda that fetches a fresh sender and passes it to [start], doing nothing if it is gone.
 */
internal fun privateSpaceSettingsAction(sdkInt: Int, fetch: () -> IntentSender?, start: (IntentSender) -> Unit): (() -> Unit)? {
    if (sdkInt < 36 || fetch() == null) return null
    return { fetch()?.let(start) }
}

/** [privateSpaceSettingsAction] for the real system; the sender is the default launcher's to get (ACCESS_HIDDEN_PROFILES). */
internal fun privateSpaceSettingsAction(context: Context): (() -> Unit)? = privateSpaceSettingsAction(
    Build.VERSION.SDK_INT,
    fetch = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) privateSpaceSettingsSender(context) else null },
    start = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) startPrivateSpaceSettings(context, it) },
)

/** Starts [sender] with [privateSpaceSettingsStartMode]: true when it went through, false when it is refused or gone. */
@RequiresApi(Build.VERSION_CODES.BAKLAVA)
internal fun startPrivateSpaceSettings(context: Context, sender: IntentSender): Boolean =
    startSystemSender(context, sender, privateSpaceSettingsStartMode)

/** The pending-intent background start mode [startPrivateSpaceSettings] lends: the launcher's right only while visible. */
@RequiresApi(Build.VERSION_CODES.BAKLAVA)
internal const val privateSpaceSettingsStartMode = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE

@RequiresApi(Build.VERSION_CODES.BAKLAVA)
private fun privateSpaceSettingsSender(context: Context): IntentSender? =
    try {
        context.getSystemService(LauncherApps::class.java).privateSpaceSettingsIntent
    } catch (_: SecurityException) {
        null
    }

/**
 * The button action that opens the app store inside the private space, so what is installed there lands in the space:
 * null below API 35 (without calling [fetch]) or when [fetch] has no sender; else a lambda that fetches a fresh sender
 * and passes it to [start], doing nothing if it is gone.
 */
internal fun privateSpaceInstallAction(sdkInt: Int, fetch: () -> IntentSender?, start: (IntentSender) -> Unit): (() -> Unit)? {
    if (sdkInt < Build.VERSION_CODES.VANILLA_ICE_CREAM || fetch() == null) return null
    return { fetch()?.let(start) }
}

/**
 * [privateSpaceInstallAction] for the real system. As Launcher3 does, the sender opens the store that installed the
 * launcher, or else the space's default app market; it is the default launcher's to get (ACCESS_HIDDEN_PROFILES).
 */
internal fun privateSpaceInstallAction(context: Context): (() -> Unit)? = privateSpaceInstallAction(
    Build.VERSION.SDK_INT,
    fetch = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) privateSpaceMarketSender(context) else null },
    start = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) startPrivateSpaceInstall(context, it) },
)

/**
 * The app store as a tile among the private space's apps: its [label], its [packageName] (null if unknown), whether a
 * store is [present] in the space, and [open], which opens it inside the space.
 */
internal class PrivateStore(val label: String, val packageName: String?, val present: Boolean = packageName != null, val open: () -> Unit)

/**
 * The app store's tile for the private space: null when there is no [install] action (the space is locked or missing,
 * below API 35, not the default launcher), or when [privateApps] already holds an app of [storePackage] (the system
 * shows the store there itself). Without a [storePackage] there is no store in the space: not present, under
 * [missingLabel]. Else present, under its [storeLabel], or [fallbackLabel] when that couldn't be read.
 */
internal fun privateStore(
    install: (() -> Unit)?,
    storePackage: String?,
    storeLabel: String?,
    privateApps: List<AppEntry>,
    fallbackLabel: String,
    missingLabel: String,
): PrivateStore? {
    if (install == null) return null
    if (storePackage != null && privateApps.any { it.packageName == storePackage }) return null
    val present = storePackage != null
    return PrivateStore(if (present) storeLabel ?: fallbackLabel else missingLabel, storePackage, present, install)
}

/**
 * Whether the store opens on its home screen instead of an app's page, as the system decides it: the personal copy's
 * [installer] is unknown, or isn't [inSpace], so the page can't be opened and the package name has to be pasted.
 */
internal fun needsPackageCopy(installer: String?, inSpace: (String) -> Boolean): Boolean =
    installer == null || !inSpace(installer)

/**
 * The action that opens one app's page in the store inside the private space, so a copy of it lands there while the
 * app stays in the personal space: null below API 35 or when no store is [present] (without calling [fetch]); else a
 * lambda that fetches a fresh sender for the tapped package and, if there is one, calls [copy] with the package when
 * [needsCopy] says the store won't open the app's page, then passes the sender to [start].
 */
internal fun privateSpaceInstallAppAction(
    sdkInt: Int,
    present: Boolean,
    fetch: (String) -> IntentSender?,
    needsCopy: (String) -> Boolean,
    copy: (String) -> Unit,
    start: (IntentSender) -> Boolean,
): ((String) -> Unit)? {
    if (sdkInt < Build.VERSION_CODES.VANILLA_ICE_CREAM || !present) return null
    return { packageName ->
        fetch(packageName)?.let {
            if (needsCopy(packageName)) copy(packageName)
            start(it)
        }
    }
}

/**
 * [privateSpaceInstallAppAction] for the real system. The sender opens the app's page in the store that installed it,
 * when that store is in the space too, else the space's default app market, where the package name is put on the
 * clipboard ([copyPackageForStore], under [storeLabel]) to paste into its search; it is the default launcher's to get.
 */
internal fun privateSpaceInstallAppAction(context: Context, present: Boolean, storeLabel: String): ((String) -> Unit)? =
    privateSpaceInstallAppAction(
        Build.VERSION.SDK_INT,
        present,
        fetch = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) privateSpaceMarketSender(context, it) else null },
        needsCopy = { Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && privateSpaceNeedsPackageCopy(context, it) },
        copy = { copyPackageForStore(context, it, storeLabel) },
        start = { Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && startPrivateSpaceInstall(context, it) },
    )

/** [needsPackageCopy] for the personal copy of [packageName], its installer looked up in the real private space. */
@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
private fun privateSpaceNeedsPackageCopy(context: Context, packageName: String): Boolean {
    val user = SystemProfiles(context).pickProfiles().privateSpace ?: return false
    val installer = try {
        context.packageManager.getInstallSourceInfo(packageName).installingPackageName
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    return needsPackageCopy(installer) {
        try {
            launcherApps.getApplicationInfo(it, 0, user)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}

/** Puts [packageName] on the clipboard and says in a toast, always, to paste it into the search of the store [storeLabel]. */
internal fun copyPackageForStore(context: Context, packageName: String, storeLabel: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(packageName, packageName))
    Toast.makeText(context, context.getString(R.string.private_install_copied, packageName, storeLabel), Toast.LENGTH_LONG).show()
}

/**
 * The adb command that puts a second copy of the installed [packageName] into the private space of user [userId]
 * (`<id>` when unknown), with no store needed; the personal copy stays.
 */
internal fun privateCopyCommand(userId: Int?, packageName: String): String =
    "adb shell pm install-existing --user ${userId ?: "<id>"} $packageName"

/** The private space's user id, or null without a space. AOSP's UserHandle.hashCode() returns the user id. */
internal fun privateSpaceUserId(context: Context): Int? = SystemProfiles(context).pickProfiles().privateSpace?.hashCode()

/** Known app stores, in the order they are tried after the personal profile's market apps: Play Store, Aurora, F-Droid, F-Droid Basic, Droid-ify, Neo Store. */
internal val KnownStorePackages = listOf(
    "com.android.vending", "com.aurora.store", "org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiav3lli.fdroid",
)

/**
 * The packages that may be the private space's app store, read in the personal profile (a launcher can't resolve an
 * intent inside another profile), each once, in order: the default app market, the other apps that answer to the
 * market intent, then [KnownStorePackages].
 */
internal fun privateStoreCandidates(context: Context): List<String> {
    val pm = context.packageManager
    val market = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MARKET)
    val default = pm.resolveActivity(market, 0)?.activityInfo?.packageName
    val others = pm.queryIntentActivities(market, 0).map { it.activityInfo.packageName }
    return (listOfNotNull(default) + others + KnownStorePackages).distinct()
}

/**
 * The private space's own copy of its app store: the first of [candidates], in candidate order, that has an app in
 * [apps] from the private space, or null when none has (a copy in another profile doesn't count).
 */
internal fun privateStoreMatch(candidates: List<String>, apps: List<AppEntry>): AppEntry? {
    val private = apps.filter { it.privateSpace }
    return candidates.firstNotNullOfOrNull { candidate -> private.firstOrNull { it.packageName == candidate } }
}

/** What [action] gives while [space] exists and is unlocked, without calling it otherwise; else null. */
internal fun <T : Any> whenPrivateSpaceOpen(space: PrivateSpaceState?, action: () -> T?): T? =
    if (space?.exists == true && !space.locked) action() else null

/**
 * A list box as it is on screen: placed on drawer [drawerId], or docked ([drawerId] null), which stays on screen
 * through a move between two drawers it docks on.
 */
internal data class ShownBox(val drawerId: String?, val boxId: String)

/**
 * The list boxes drawer [drawerId] shows with only group [groupId] ([showsOnlyGroup]): its placed list boxes on their
 * first tab, as every move leaves them, idle when it has a search (a move clears it), and the boxes docked on it on
 * their tab in [dockTabs].
 */
internal fun LauncherSettings.groupAppBoxesOn(
    groupId: String,
    drawerId: String,
    hasWorkProfile: Boolean,
    privateSpace: PrivateSpaceState,
    dockTabs: Map<String, Int>,
): Set<ShownBox> {
    val drawer = drawers.firstOrNull { it.id == drawerId } ?: DEFAULT_HOME.takeIf { drawerId == HOME_ID }
    val items = drawer?.items.orEmpty()
    val idle = items.any { it.section == Section.Search }
    val placed = items.mapNotNull { (it.section as? Section.AppBox)?.boxId }
        .filter { id -> appBox(id)?.let { showsOnlyGroup(groupId, it, hasWorkProfile, privateSpace, 0, idle) } == true }
        .map { ShownBox(drawerId, it) }
    val docked = appBoxes.filter { it.dock != null && drawerId in it.dockOn && showsOnlyGroup(groupId, it, hasWorkProfile, privateSpace, dockTabs[it.id] ?: 0) }
        .map { ShownBox(null, it.id) }
    return (placed + docked).toSet()
}

/** The private app boxes drawer [drawerId] shows: [groupAppBoxesOn] of Private space. */
internal fun LauncherSettings.privateAppBoxesOn(
    drawerId: String,
    hasWorkProfile: Boolean,
    privateSpace: PrivateSpaceState,
    dockTabs: Map<String, Int>,
): Set<ShownBox> = groupAppBoxesOn(PRIVATE_ID, drawerId, hasWorkProfile, privateSpace, dockTabs)

/** Whether drawer [to] shows a list box with only group [groupId] that [from] didn't ([groupAppBoxesOn]). */
private fun LauncherSettings.newGroupAppBox(
    groupId: String,
    from: String,
    to: String,
    hasWorkProfile: Boolean,
    privateSpace: PrivateSpaceState,
    dockTabs: Map<String, Int>,
): Boolean = (groupAppBoxesOn(groupId, to, hasWorkProfile, privateSpace, dockTabs) -
    groupAppBoxesOn(groupId, from, hasWorkProfile, privateSpace, dockTabs)).isNotEmpty()

/**
 * Whether a move from drawer [from] to [to] asks to unlock [privateSpace]: while it exists and is locked, when [to]
 * shows a private app box [from] didn't ([privateAppBoxesOn]); a box docked on both stays on screen.
 */
internal fun LauncherSettings.asksToUnlockOnMove(
    from: String,
    to: String,
    hasWorkProfile: Boolean,
    privateSpace: PrivateSpaceState,
    dockTabs: Map<String, Int>,
): Boolean = privateSpace.exists && privateSpace.locked && newGroupAppBox(PRIVATE_ID, from, to, hasWorkProfile, privateSpace, dockTabs)

/**
 * Whether a move from drawer [from] to [to] asks to turn on [workProfile]: while it exists and is paused, when [to]
 * shows a work app box (a list box with only Work) [from] didn't ([groupAppBoxesOn]), unless the move asks to unlock
 * [privateSpace] ([asksToUnlockOnMove]), so two prompts never stack; a box docked on both stays on screen.
 */
internal fun LauncherSettings.asksToTurnOnWorkOnMove(
    from: String,
    to: String,
    workProfile: WorkProfileState,
    privateSpace: PrivateSpaceState,
    dockTabs: Map<String, Int>,
): Boolean = workProfile.exists && workProfile.paused && newGroupAppBox(WORK_ID, from, to, workProfile.exists, privateSpace, dockTabs) &&
    !asksToUnlockOnMove(from, to, workProfile.exists, privateSpace, dockTabs)

/** Whether selecting tab [tab] of list box [view] selects group [groupId]'s tab, which wasn't the selected one. */
private fun selectsNewGroupTab(view: ListBoxView?, tab: Int, groupId: String): Boolean =
    view != null && view.tabbed && tab != view.selectedTab && view.groups.getOrNull(tab)?.id == groupId

/**
 * Whether selecting tab [tab] of list box [view] asks to unlock [privateSpace]: while it exists and is locked, when
 * the tab is Private space's and wasn't the selected one.
 */
internal fun asksToUnlockOnTab(view: ListBoxView?, tab: Int, privateSpace: PrivateSpaceState): Boolean =
    privateSpace.exists && privateSpace.locked && selectsNewGroupTab(view, tab, PRIVATE_ID)

/**
 * Whether selecting tab [tab] of list box [view] asks to turn on [workProfile]: while it exists and is paused, when
 * the tab is Work's and wasn't the selected one.
 */
internal fun asksToTurnOnWorkOnTab(view: ListBoxView?, tab: Int, workProfile: WorkProfileState): Boolean =
    workProfile.exists && workProfile.paused && selectsNewGroupTab(view, tab, WORK_ID)

/** Starts [sender] with the [pendingIntentStartMode] of this device: true when it went through, false when it is refused or gone. */
@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
internal fun startPrivateSpaceInstall(context: Context, sender: IntentSender): Boolean =
    startSystemSender(context, sender, pendingIntentStartMode(Build.VERSION.SDK_INT))

/** The space's market sender for the page of [packageName], by default the launcher's own. */
@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
private fun privateSpaceMarketSender(context: Context, packageName: String = context.packageName): IntentSender? {
    val user = SystemProfiles(context).pickProfiles().privateSpace ?: return null
    return try {
        context.getSystemService(LauncherApps::class.java).getAppMarketActivityIntent(packageName, user)
    } catch (_: SecurityException) {
        null
    }
}

/**
 * The pending-intent background start mode a system sender is started with on [sdkInt]: the launcher's right only while
 * visible, which API 36 adds; before it, the launcher's right outright.
 */
@Suppress("DEPRECATION") // MODE_BACKGROUND_ACTIVITY_START_ALLOWED is the only lending mode on API 34 and 35.
@SuppressLint("InlinedApi") // Plain ints, only passed to the API 34+ setter in pendingIntentStartOptions.
internal fun pendingIntentStartMode(sdkInt: Int): Int =
    if (sdkInt >= Build.VERSION_CODES.BAKLAVA) {
        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
    } else {
        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
    }

/**
 * The options a system sender is started with: the system creates it, so it may only start its screen with the
 * launcher's own right to (as it is visible), which an app targeting API 34+ has to lend explicitly, as [mode].
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal fun pendingIntentStartOptions(mode: Int): Bundle = ActivityOptions.makeBasic()
    .setPendingIntentBackgroundActivityStartMode(mode)
    .toBundle()

/**
 * Starts [sender] with [pendingIntentStartOptions] of [mode]: true when it went through, false when it is gone or its
 * intent resolves to nothing (the plain market sender of a space without a store throws ActivityNotFoundException).
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun startSystemSender(context: Context, sender: IntentSender, mode: Int): Boolean =
    try {
        context.startIntentSender(sender, null, 0, 0, 0, pendingIntentStartOptions(mode))
        true
    } catch (_: IntentSender.SendIntentException) {
        false
    } catch (_: RuntimeException) {
        false
    }

/** One app's copy into the private space for the guide sheet: its [appLabel] and the adb [command] that does it. */
internal data class PrivateCopy(val appLabel: String, val command: String)

/** Opens the system's Security settings, where Android 15 keeps the private space: false when nothing resolves it. */
internal fun openSecuritySettings(context: Context): Boolean =
    try {
        context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
