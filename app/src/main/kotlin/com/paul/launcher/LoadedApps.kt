package com.paul.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

internal fun Context.launcherApps() = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

/** The apps of the launcher's own profile, the work profile and the private space, as [visibleApps] shows them, and their states. */
private fun loadApps(context: Context): ProfileApps =
    loadProfiles(SystemProfiles(context)).let { it.copy(apps = visibleApps(it.apps, context.packageName, MainActivity::class.java.name)) }

/**
 * What [rememberLoadedApps] keeps current: [profiles], null until the first load returns, [shortcutChanges], which
 * counts the changes of pinned shortcuts, [privateSettings], which opens the system's settings for the private space,
 * null while there is none, and [privateInstall], which opens the app store inside the private space, null while there
 * is none or it is locked, [privateStore], the app store's tile for the private space, null where there is none,
 * [privateInstallApp], which opens an app's page in the store inside the private space, null while there is no store
 * there or the space is locked or missing, and [privateUserId], the private space's user id, null while it is missing,
 * and [shortcuts], the index of every app's dynamic and manifest shortcuts, empty until the first build returns.
 */
internal class LoadedApps(
    val profiles: ProfileApps?,
    val shortcutChanges: Int,
    val privateSettings: (() -> Unit)?,
    val privateInstall: (() -> Unit)?,
    val privateStore: PrivateStore?,
    val privateInstallApp: ((packageName: String) -> Unit)?,
    val privateUserId: Int?,
    val shortcuts: List<IndexedShortcut>,
)

/**
 * The apps and profiles of the device, reloaded on a background thread on every package change and on every change of
 * the work profile or the private space.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Composable
internal fun rememberLoadedApps(): LoadedApps {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shortcutIndex = remember(context) {
        ShortcutIndex(scope, Dispatchers.IO.limitedParallelism(1), shortcutIndexSource(context)) { user -> profileSerial(context, user) }
    }
    // Bumped by LauncherApps callbacks, as are the named packages' [AppIconVersions]; the list reloads on a background
    // thread each time.
    var packageChanges by remember { mutableIntStateOf(0) }
    var shortcutChanges by remember { mutableIntStateOf(0) }
    DisposableEffect(context, shortcutIndex) {
        val apps = context.launcherApps()
        val callback = object : LauncherApps.Callback() {
            private fun changed(packageNames: List<String>) {
                AppIconVersions.bump(packageNames)
                packageChanges++
            }
            override fun onPackageRemoved(packageName: String, user: UserHandle) = changed(listOf(packageName))
            override fun onPackageAdded(packageName: String, user: UserHandle) = changed(listOf(packageName))
            override fun onPackageChanged(packageName: String, user: UserHandle) = changed(listOf(packageName))
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed(packageNames.asList())
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed(packageNames.asList())

            // Only pinned shortcuts reload for this: apps publish shortcuts often, and their icons stay as they are.
            // The index takes in just this package's.
            override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) {
                shortcutIndex.update(packageName, user)
                shortcutChanges++
            }
        }
        apps.registerCallback(callback)
        onDispose { apps.unregisterCallback(callback) }
    }
    // Bumped when the work profile is paused, unpaused, added, removed or unlocked, or (API 35+) a profile such as the
    // private space is locked, unlocked, added or removed; not an icon change.
    var profileChanges by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                profileChanges++
            }
        }
        val filter = IntentFilter().apply { (WorkProfileActions + privateSpaceActions()).forEach(::addAction) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    // Built again with the apps, and on each return to the launcher while the last build had no permission (this may just have become the default launcher).
    LaunchedEffect(shortcutIndex, packageChanges, profileChanges) { shortcutIndex.rebuild() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { shortcutIndex.rebuildIfDenied() }
    // Null until the first load returns; a reload keeps the previous list meanwhile.
    val profiles by produceState<ProfileApps?>(null, packageChanges, profileChanges) {
        value = withContext(Dispatchers.IO) { loadApps(context) }
    }
    // Read again with the private space's state, as the system may not offer the screen while it changes.
    val privateSettings = remember(profiles?.privateSpace) {
        if (profiles?.privateSpace?.exists == true) privateSpaceSettingsAction(context) else null
    }
    // A locked space's store can't start, and the system may have no sender while the space changes state.
    val privateInstall = remember(profiles?.privateSpace) {
        whenPrivateSpaceOpen(profiles?.privateSpace) { privateSpaceInstallAction(context) }
    }
    // Read off the main thread, as the list is; the candidates are matched against the loaded private apps, the user id is the space's.
    // Null until the first read returns, so the tile doesn't show under a guessed label meanwhile.
    val storeRead by produceState<StoreRead?>(null, profiles?.privateSpace, packageChanges) {
        value = if (profiles?.privateSpace?.exists == true) {
            withContext(Dispatchers.IO) { StoreRead(privateStoreCandidates(context), privateSpaceUserId(context)) }
        } else {
            StoreRead(emptyList(), null)
        }
    }
    val fallbackLabel = stringResource(R.string.private_store_fallback)
    val missingLabel = stringResource(R.string.private_store_missing)
    val privateStore = remember(profiles?.privateSpace, privateInstall, profiles?.apps, storeRead, fallbackLabel, missingLabel) {
        storeRead?.let {
            val match = privateStoreMatch(it.candidates, profiles?.apps.orEmpty())
            privateStore(
                privateInstall, match?.packageName, match?.label, profiles?.apps.orEmpty().filter { app -> app.privateSpace },
                fallbackLabel, missingLabel,
            )
        }
    }
    // Apart from the tile, which the system hides exactly when a store is in the space.
    val privateInstallApp = remember(profiles?.privateSpace, privateInstall, profiles?.apps, storeRead, fallbackLabel, missingLabel) {
        whenPrivateSpaceOpen(profiles?.privateSpace) {
            val match = storeRead?.let { privateStoreMatch(it.candidates, profiles?.apps.orEmpty()) }
            privateSpaceInstallAppAction(context, present = match != null, storeLabel = match?.label ?: fallbackLabel)
        }
    }
    return LoadedApps(profiles, shortcutChanges, privateSettings, privateInstall, privateStore, privateInstallApp, storeRead?.userId, shortcutIndex.shortcuts)
}

/** What [privateStoreCandidates] and [privateSpaceUserId] read: the packages that may be the space's store (empty without a space), and the space's user id (null when none). */
private data class StoreRead(val candidates: List<String>, val userId: Int?)

/**
 * The settings of [store], which the caller changes and saves. A save made elsewhere (an app's pin confirmed over it,
 * the other activity) is taken as it is, else the next change here would write over it. Its own saves come back too,
 * equal to what it holds.
 */
@Composable
internal fun rememberSavedSettings(store: SettingsStore): MutableState<LauncherSettings> {
    val context = LocalContext.current
    val screen = currentScreenDp()
    val state = remember(store) { mutableStateOf(store.load(screen)) }
    val currentScreen by rememberUpdatedState(screen)
    DisposableEffect(store) {
        val prefs = context.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            val saved = store.load(currentScreen)
            if (saved.toJson() != state.value.toJson()) state.value = saved
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}
