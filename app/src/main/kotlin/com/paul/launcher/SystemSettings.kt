package com.paul.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.annotation.SuppressLint
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes

/**
 * One standard Settings screen any app may open. [words] are extra English search words, not translated; the label
 * comes from the Settings app in the device language, with [fallbackLabel] when it gives none.
 */
internal class SettingsScreen(
    val id: String,
    val action: String,
    val minSdk: Int,
    @StringRes val fallbackLabel: Int,
    val words: List<String>,
)

/** The screens settings search can offer, in display order. The two string actions are hidden constants. */
// data_usage carries minSdk 28 in its entry, which the picker checks before offering it.
@SuppressLint("InlinedApi")
internal val SETTINGS_SCREENS: List<SettingsScreen> = listOf(
    SettingsScreen("wifi", Settings.ACTION_WIFI_SETTINGS, 0, R.string.settings_screen_wifi, listOf("wifi", "wlan", "internet")),
    SettingsScreen("bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, 0, R.string.settings_screen_bluetooth, listOf("bt")),
    SettingsScreen("mobile_network", Settings.ACTION_DATA_ROAMING_SETTINGS, 0, R.string.settings_screen_mobile_network, listOf("mobile data", "cellular", "sim", "roaming")),
    SettingsScreen("data_usage", Settings.ACTION_DATA_USAGE_SETTINGS, 28, R.string.settings_screen_data_usage, listOf("data")),
    SettingsScreen("airplane", Settings.ACTION_AIRPLANE_MODE_SETTINGS, 0, R.string.settings_screen_airplane, listOf("airplane", "flight mode")),
    SettingsScreen("nfc", Settings.ACTION_NFC_SETTINGS, 0, R.string.settings_screen_nfc, listOf("contactless", "tap to pay")),
    SettingsScreen("vpn", Settings.ACTION_VPN_SETTINGS, 0, R.string.settings_screen_vpn, listOf()),
    SettingsScreen("cast", Settings.ACTION_CAST_SETTINGS, 0, R.string.settings_screen_cast, listOf("screen mirroring")),
    SettingsScreen("location", Settings.ACTION_LOCATION_SOURCE_SETTINGS, 0, R.string.settings_screen_location, listOf("gps")),
    SettingsScreen("battery", Intent.ACTION_POWER_USAGE_SUMMARY, 0, R.string.settings_screen_battery, listOf("power")),
    SettingsScreen("battery_saver", Settings.ACTION_BATTERY_SAVER_SETTINGS, 0, R.string.settings_screen_battery_saver, listOf("power saving")),
    SettingsScreen("display", Settings.ACTION_DISPLAY_SETTINGS, 0, R.string.settings_screen_display, listOf("brightness", "screen", "dark theme", "font size")),
    SettingsScreen("night_light", Settings.ACTION_NIGHT_DISPLAY_SETTINGS, 0, R.string.settings_screen_night_light, listOf("blue light")),
    SettingsScreen("sound", Settings.ACTION_SOUND_SETTINGS, 0, R.string.settings_screen_sound, listOf("volume", "ringtone", "vibration")),
    SettingsScreen("dnd", "android.settings.ZEN_MODE_SETTINGS", 0, R.string.settings_screen_dnd, listOf("dnd", "silent")),
    SettingsScreen("notifications", "android.settings.NOTIFICATION_SETTINGS", 0, R.string.settings_screen_notifications, listOf()),
    SettingsScreen("apps", Settings.ACTION_APPLICATION_SETTINGS, 0, R.string.settings_screen_apps, listOf("applications")),
    SettingsScreen("default_apps", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, 0, R.string.settings_screen_default_apps, listOf("browser", "home app", "launcher")),
    SettingsScreen("storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, 0, R.string.settings_screen_storage, listOf("space")),
    SettingsScreen("security", Settings.ACTION_SECURITY_SETTINGS, 0, R.string.settings_screen_security, listOf("lock screen", "fingerprint", "password")),
    SettingsScreen("privacy", Settings.ACTION_PRIVACY_SETTINGS, 0, R.string.settings_screen_privacy, listOf("permissions")),
    SettingsScreen("accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS, 0, R.string.settings_screen_accessibility, listOf("talkback")),
    SettingsScreen("accounts", Settings.ACTION_SYNC_SETTINGS, 0, R.string.settings_screen_accounts, listOf("sync")),
    SettingsScreen("languages", Settings.ACTION_LOCALE_SETTINGS, 0, R.string.settings_screen_languages, listOf("language")),
    SettingsScreen("keyboard", Settings.ACTION_INPUT_METHOD_SETTINGS, 0, R.string.settings_screen_keyboard, listOf("input")),
    SettingsScreen("date_time", Settings.ACTION_DATE_SETTINGS, 0, R.string.settings_screen_date_time, listOf("clock", "time zone")),
    SettingsScreen("developer", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, 0, R.string.settings_screen_developer, listOf("usb debugging")),
    SettingsScreen("about", Settings.ACTION_DEVICE_INFO_SETTINGS, 0, R.string.settings_screen_about, listOf("android version", "build number")),
)

/** A catalog screen this phone can open, with its [label] in the device language. */
internal class AvailableSettingsScreen(val screen: SettingsScreen, val label: String)

/** The catalog screens this phone can open, in catalog order. Calls the package manager: run it off the main thread. */
internal fun availableSettingsScreens(context: Context): List<AvailableSettingsScreen> {
    val pm = context.packageManager
    return SETTINGS_SCREENS.mapNotNull { screen ->
        if (Build.VERSION.SDK_INT < screen.minSdk) return@mapNotNull null
        val info = pm.resolveActivity(Intent(screen.action), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            ?: return@mapNotNull null
        if (screen.id == "developer" && !developmentSettingsEnabled(context)) return@mapNotNull null
        val own = info.loadLabel(pm).toString()
        val app = info.applicationInfo?.loadLabel(pm)?.toString()
        val label = if (own.isBlank() || own == app) context.getString(screen.fallbackLabel) else own
        AvailableSettingsScreen(screen, label)
    }
}

private fun developmentSettingsEnabled(context: Context): Boolean =
    Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

/** What settings search lists; swapped in tests. */
internal var settingsScreensSource: (Context) -> List<AvailableSettingsScreen> = ::availableSettingsScreens

/** The package of the Settings app, or null when nothing answers [Settings.ACTION_SETTINGS]. */
internal fun settingsAppPackage(pm: PackageManager): String? =
    pm.resolveActivity(Intent(Settings.ACTION_SETTINGS), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

/** Opens [screen] in a new task; false when the phone refuses or has no handler. */
internal fun openSettingsScreen(context: Context, screen: SettingsScreen): Boolean = try {
    context.startActivity(Intent(screen.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
