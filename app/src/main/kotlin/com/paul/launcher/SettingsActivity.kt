package com.paul.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.paul.launcher.ui.theme.LauncherTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * A [SettingsScreen] route ([boxPage], [drawerPage], ...) the launcher asks [SettingsActivity] to show, over the page the
 * owner left open (or the category list); Back on it returns to the launcher.
 */
internal const val EXTRA_SETTINGS_PAGE = "com.paul.launcher.extra.SETTINGS_PAGE"

/**
 * The launcher's settings as an app of its own (own icon, own card in Recents). Runs in the launcher's process, so
 * [SettingsStore] and the private space lock are the launcher's, and a change shows in the launcher at once.
 */
class SettingsActivity : ComponentActivity() {
    // Only for Backup, which asks it which widget ids are live; it never listens.
    private val widgetHost by lazy { LauncherWidgetHost(this) }

    // The pages later intents ask for, each pushed over the page open then (the first intent's page seeds the screen).
    private val pageRequests = Channel<String>(Channel.UNLIMITED)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val openPage = intent.getStringExtra(EXTRA_SETTINGS_PAGE)
        setContent {
            val store = remember { SettingsStore.from(this) }
            var settings by rememberSavedSettings(store)
            BarStyle(settings.themeMode)
            val loadedApps = rememberLoadedApps()
            val profiles = loadedApps.profiles
            val entries = profiles?.apps ?: emptyList()
            val work = profiles?.work ?: WorkProfileState(false, false)
            val privateSpace = profiles?.privateSpace ?: PrivateSpaceState(false, false)
            LauncherTheme(settings.themeMode, settings.wallpaperColors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    CompositionLocalProvider(LocalWidgetHost provides widgetHost) {
                        SettingsScreen(
                            settings,
                            onSettingsChange = {
                                settings = it
                                store.save(it)
                            },
                            // Back on the category list: the screen's own handler only covers its other pages.
                            onBack = { finish() },
                            // Back on a page the launcher asked for: the task goes behind the launcher, keeping its stack for next time.
                            onReturnToLauncher = { moveTaskToBack(true) },
                            openPage = openPage,
                            pageRequests = remember { pageRequests.receiveAsFlow() },
                            onEditLayout = { id ->
                                startActivity(
                                    Intent(this, MainActivity::class.java)
                                        .setAction(ACTION_EDIT_LAYOUT)
                                        .putExtra(EXTRA_DRAWER_ID, id),
                                )
                            },
                            hasWorkProfile = work.exists,
                            installed = remember(entries, work, privateSpace) { entries.shownWith(work, privateSpace).mapTo(HashSet()) { it.key } },
                            // Private apps can't be chosen for anything in Settings.
                            apps = remember(entries) { entries.filterNot { it.privateSpace } },
                            shortcuts = loadedApps.shortcuts,
                            privateSpace = privateSpace,
                            onPrivateSpaceLocked = { setPrivateSpaceLocked(this@SettingsActivity, it) },
                            onPrivateSpaceSettings = loadedApps.privateSettings,
                        )
                    }
                }
            }
        }
    }

    // singleTask: a start while Settings is open lands here. One asking for a page shows it; any other keeps where the owner was.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pageRequests.trySend(intent.getStringExtra(EXTRA_SETTINGS_PAGE) ?: return)
    }
}
