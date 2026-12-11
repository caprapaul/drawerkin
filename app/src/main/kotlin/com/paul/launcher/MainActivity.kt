package com.paul.launcher

import android.annotation.SuppressLint
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import com.paul.launcher.ui.theme.LauncherTheme
import com.paul.launcher.ui.theme.systemBarsDark

/** Sent to [MainActivity] by Launcher settings: edit the layout of the drawer with the id in [EXTRA_DRAWER_ID]. */
internal const val ACTION_EDIT_LAYOUT = "com.paul.launcher.action.EDIT_LAYOUT"
internal const val EXTRA_DRAWER_ID = "com.paul.launcher.extra.DRAWER_ID"

/**
 * Edge-to-edge bars with transparent, scrimless styles, light or dark by [themeMode] and the system's dark setting.
 * Re-applied when either changes; the bar style is otherwise fixed at the first call.
 */
@Composable
internal fun ComponentActivity.BarStyle(themeMode: ThemeMode) = BarStyle(systemBarsDark(themeMode, isSystemInDarkTheme()))

/** Edge-to-edge bars with transparent, scrimless styles: dark (light icons) when [barsDark], else light. */
@Composable
internal fun ComponentActivity.BarStyle(barsDark: Boolean) {
    SideEffect {
        // Explicit styles: `auto` leaves the contrast scrim on, painting a grey strip under the navigation bar.
        val style = if (barsDark) SystemBarStyle.dark(Color.TRANSPARENT)
        else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            @Suppress("DEPRECATION") // deprecated in API 35, still needed on 29-34
            window.isStatusBarContrastEnforced = false
        }
    }
}

/**
 * Whether the wallpaper is light, from its [colorHints] on API 31 and up (light when they hold
 * [WallpaperColors.HINT_SUPPORTS_DARK_TEXT]) or its primary colour's [primaryLuminance] on API 27-30; false below
 * API 27 and without colours.
 */
@SuppressLint("InlinedApi") // the hint is only read on API 31 and up, by sdkInt
internal fun wallpaperLightFrom(colorHints: Int?, primaryLuminance: Float?, sdkInt: Int): Boolean = when {
    sdkInt >= Build.VERSION_CODES.S -> colorHints != null && (colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
    sdkInt >= Build.VERSION_CODES.O_MR1 -> primaryLuminance != null && primaryLuminance > 0.5f
    else -> false
}

/** Whether the system wallpaper is light ([wallpaperLightFrom]); false when its colours can't be read. */
internal fun wallpaperIsLight(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return false
    val colors = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) ?: return false
    val hints = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) colors.colorHints else null
    return wallpaperLightFrom(hints, colors.primaryColor.luminance(), Build.VERSION.SDK_INT)
}

/** The request code of a widget's reconfigure screen, whose result is ignored; distinct from the add flow's configure request. */
// Internal, unlike the add flow's code, so the tests can name it.
internal const val REQUEST_RECONFIGURE_WIDGET = 2

class MainActivity : ComponentActivity() {
    // singleTask: the Home button while the launcher is in front arrives here as a new intent.
    internal val homePresses = mutableIntStateOf(0)

    // The latest ACTION_EDIT_LAYOUT intent, from Launcher settings; it is not a Home press.
    internal val editRequest = mutableStateOf<EditRequest?>(null)
    private val widgetHost by lazy { LauncherWidgetHost(this) }
    private val appWidgetManager by lazy { AppWidgetManager.getInstance(this) }

    private val bindRequest: ActivityResultLauncher<Intent> = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        addWidgetFlow.onBindResult(allowed = it.resultCode == RESULT_OK)
    }
    private val addedWidgets = mutableStateListOf<AddedWidget>()
    internal val addWidgetFlow: AddWidgetFlow<AppWidgetProviderInfo> = AddWidgetFlow(object : AddWidgetFlow.Ops<AppWidgetProviderInfo> {
        override fun allocateId() = widgetHost.allocateAppWidgetId()

        override fun bindIfAllowed(id: Int, provider: AppWidgetProviderInfo) =
            appWidgetManager.bindAppWidgetIdIfAllowed(id, provider.profile, provider.provider, null)

        override fun requestBindPermission(id: Int, provider: AppWidgetProviderInfo) =
            bindRequest.launch(bindWidgetIntent(id, provider))

        override fun needsConfigure(id: Int) =
            (appWidgetManager.getAppWidgetInfo(id) ?: error("widget $id is not bound")).needsConfigure()

        // Only the host can start a configure activity (it may be unexported); the answer comes to onActivityResult.
        override fun startConfigure(id: Int) =
            widgetHost.startAppWidgetConfigureActivityForResult(this@MainActivity, id, 0, REQUEST_CONFIGURE_WIDGET, null)

        override fun deleteId(id: Int) = widgetHost.deleteAppWidgetId(id)

        override fun onAdded(drawerId: String, widget: Section.Widget, rows: Int, cols: Int?) {
            addedWidgets += AddedWidget(drawerId, widget, rows, cols)
        }

        override fun onFailed(e: RuntimeException) {
            Log.w(TAG, "adding a widget failed", e)
        }
    })
    /** What the content read from [LocalWidgetConfigurer], for tests to check it is provided. */
    internal var configurerInContent: WidgetConfigurer? = null
        private set
    private val widgetConfigurer = object : WidgetConfigurer {
        override fun canReconfigure(appWidgetId: Int) = appWidgetManager.getAppWidgetInfo(appWidgetId)?.reconfigurable == true

        // Only the host can start a configure activity; the result is ignored, the widget updates itself.
        override fun reconfigure(appWidgetId: Int) {
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this@MainActivity, appWidgetId, 0, REQUEST_RECONFIGURE_WIDGET, null)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "widget $appWidgetId can't be reconfigured", e)
                Toast.makeText(this@MainActivity, R.string.widget_settings_failed, Toast.LENGTH_SHORT).show()
            } catch (e: SecurityException) {
                Log.w(TAG, "widget $appWidgetId can't be reconfigured", e)
                Toast.makeText(this@MainActivity, R.string.widget_settings_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    private val widgetAdder = object : WidgetAdder {
        override fun add(drawerId: String, provider: AppWidgetProviderInfo, rows: Int, cols: Int?) =
            addWidgetFlow.start(drawerId, provider, rows, cols)

        override val added: List<AddedWidget> get() = addedWidgets

        override fun placed(widget: AddedWidget) {
            addedWidgets.remove(widget)
        }
    }

    private val pinSync by lazy { PinSync(LauncherShortcutSystem(this)) { pinSyncThread.execute(it) } }

    // HomeScreen saves every settings change; reloading on each save applies the theme at once, and unpins in the
    // system a shortcut no drawer holds any more.
    private val savedSettings = mutableStateOf(LauncherSettings())
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        savedSettings.value = SettingsStore.from(this).load(screenDp())
        pinSync.sync(savedSettings.value.heldShortcuts())
    }
    private val settingsPrefs by lazy { getSharedPreferences(SettingsStore.PREFS_NAME, MODE_PRIVATE) }

    // Whether the wallpaper is light, read again on each start (it may have been changed in another app) and, for a
    // live wallpaper, on each change of its colours.
    private val wallpaperLight = mutableStateOf(false)

    // The bars' style over the shown drawer, from HomeScreen; null until it reports one.
    private val barsDark = mutableStateOf<Boolean?>(null)
    private var wallpaperColorsListener: WallpaperManager.OnColorsChangedListener? = null

    // Pauses the work apps as the screen turns off, when the settings say so; system broadcasts reach it unexported.
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = pauseWorkOnScreenOff(context, savedSettings.value.pauseWorkOnLock)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedSettings.value = SettingsStore.from(this).load(screenDp())
        // A recreated activity gets the intent it was first started with again, which was handled then.
        if (savedInstanceState == null) takeEditRequest(intent)
        settingsPrefs.registerOnSharedPreferenceChangeListener(settingsListener)
        savedInstanceState?.getBundle(STATE_ADD_WIDGET)?.let { state ->
            addWidgetFlow.restoreState(state.keySet().associateWith { state.getString(it).orEmpty() })
        }
        if (savedInstanceState == null) {
            deleteOrphanWidgets()
            // Defaults loaded in place of an unreadable or newer file hold no shortcuts; syncing them would unpin all.
            if (SettingsStore.from(this).savedReadable()) pinSync.sync(savedSettings.value.heldShortcuts())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val listener = WallpaperManager.OnColorsChangedListener { _, which ->
                if ((which and WallpaperManager.FLAG_SYSTEM) != 0) wallpaperLight.value = wallpaperIsLight(this)
            }
            WallpaperManager.getInstance(this).addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
            wallpaperColorsListener = listener
        }
        ContextCompat.registerReceiver(this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        setContent {
            val settings = savedSettings.value
            BarStyle(barsDark.value ?: systemBarsDark(settings.themeMode, isSystemInDarkTheme()))
            LauncherTheme(settings.themeMode, settings.wallpaperColors) {
                CompositionLocalProvider(LocalWidgetHost provides widgetHost, LocalWidgetAdder provides widgetAdder, LocalWidgetConfigurer provides widgetConfigurer) {
                    val configurer = LocalWidgetConfigurer.current
                    SideEffect { configurerInContent = configurer }
                    HomeScreen(
                        homePresses = homePresses.intValue,
                        editRequest = editRequest.value,
                        wallpaperLight = wallpaperLight.value,
                        onBarsDarkChange = { barsDark.value = it },
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        settingsPrefs.unregisterOnSharedPreferenceChangeListener(settingsListener)
        unregisterReceiver(screenOffReceiver)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            wallpaperColorsListener?.let { WallpaperManager.getInstance(this).removeOnColorsChangedListener(it) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val state = Bundle()
        for ((key, value) in addWidgetFlow.saveState()) state.putString(key, value)
        outState.putBundle(STATE_ADD_WIDGET, state)
    }

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_CONFIGURE_WIDGET) {
            addWidgetFlow.onConfigureResult(ok = resultCode == RESULT_OK)
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onStart() {
        super.onStart()
        wallpaperLight.value = wallpaperIsLight(this)
        // Some devices throw here while a widget provider's process is starting or dying.
        try {
            widgetHost.startListening()
        } catch (e: RuntimeException) {
            Log.w(TAG, "widget host startListening failed", e)
        }
    }

    override fun onResume() {
        super.onResume()
        // A pause the screen-off receiver couldn't make happens now, with the launcher in front.
        pauseWorkOnResume(this, savedSettings.value.pauseWorkOnLock)
    }

    override fun onStop() {
        super.onStop()
        try {
            widgetHost.stopListening()
        } catch (e: RuntimeException) {
            Log.w(TAG, "widget host stopListening failed", e)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!takeEditRequest(intent)) homePresses.intValue++
    }

    /** Takes [intent] as a request to edit a drawer's layout if it is one, whether or not its drawer is known. */
    private fun takeEditRequest(intent: Intent): Boolean {
        if (intent.action != ACTION_EDIT_LAYOUT) return false
        intent.getStringExtra(EXTRA_DRAWER_ID)?.let {
            editRequest.value = EditRequest((editRequest.value?.serial ?: 0) + 1, it)
        }
        return true
    }

    /**
     * Frees the widget ids no drawer uses any more (their section or drawer was removed), keeping the one being
     * added. Internal for tests.
     */
    internal fun deleteOrphanWidgets() {
        val keep = SettingsStore.from(this).load(screenDp()).widgetIds() + listOfNotNull(addWidgetFlow.pending?.appWidgetId)
        orphanWidgetIds(widgetHost.appWidgetIds, keep).forEach(widgetHost::deleteAppWidgetId)
    }

    /** The screen settings resolve Auto columns and rows for. */
    private fun screenDp() = resources.configuration.let { ScreenDp(it.screenWidthDp, it.screenHeightDp) }

    private companion object {
        const val TAG = "MainActivity"

        // Below 0x10000, so it can't clash with the request codes of the Activity Result API.
        const val REQUEST_CONFIGURE_WIDGET = 1
        const val STATE_ADD_WIDGET = "addWidget"

        /** One thread for every activity's syncs, so they run in order and none is cut off by an activity ending. */
        val pinSyncThread = Executors.newSingleThreadExecutor()
    }
}
