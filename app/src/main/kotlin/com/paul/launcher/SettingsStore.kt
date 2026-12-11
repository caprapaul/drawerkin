package com.paul.launcher

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Launcher settings saved in SharedPreferences as one JSON string. Settings older than version 4 are migrated on
 * load, version 1 together with the home pins the launcher used to keep next to them, and saved back once.
 */
class SettingsStore(private val prefs: SharedPreferences) {
    /** The saved settings; a migration places each drawer's items for the grid it gets on [screen]. */
    fun load(screen: ScreenDp = DEFAULT_SCREEN): LauncherSettings {
        val json = prefs.getString(PREF_KEY, null)
        val version = settingsVersion(json)
        val pins = prefs.getString(PINS_KEY, null)
        // Only a missing, v1, v2 or v3 file migrates (a missing one only with pins to keep); unreadable or newer ones
        // fall back to defaults without being overwritten.
        val migrates = if (json.isNullOrBlank()) pins != null else version in 1..3
        if (!migrates) return parseSettings(json, screen = screen)
        // "\n"-joined app keys in pin order.
        val settings = parseSettingsOrNull(json, pins?.split("\n")?.filter { it.isNotEmpty() }.orEmpty(), screen)
            ?: return parseSettings(json, screen = screen) // valid version but unreadable: keep the file, don't save defaults over it
        prefs.edit {
            putString(PREF_KEY, settings.toJson())
            remove(PINS_KEY)
        }
        return settings
    }

    /** Whether the saved file is absent or one [load] can read; defaults loaded in place of any other hold nothing to sync. */
    fun savedReadable(): Boolean = savedSettingsReadable(prefs.getString(PREF_KEY, null))

    fun save(settings: LauncherSettings) {
        prefs.edit { putString(PREF_KEY, settings.toJson()) }
    }

    companion object {
        const val PREFS_NAME = "launcher"

        private const val PREF_KEY = "settings"

        /** Where versions before 2 kept the home pins. */
        private const val PINS_KEY = "pinned"

        fun from(context: Context) = SettingsStore(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))
    }
}
