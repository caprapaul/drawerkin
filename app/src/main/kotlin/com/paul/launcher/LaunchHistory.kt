package com.paul.launcher

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** How far back [AppHistory.opens] counts, in milliseconds. */
const val HISTORY_WINDOW_MS = 30L * 24 * 60 * 60 * 1000

/** The most open times kept for one app. */
const val MAX_OPENS_KEPT = 200

/**
 * The launches the launcher made, by [AppEntry.key], in a SharedPreferences file of their own: never the settings'
 * "launcher" file, so a settings export doesn't carry them. Per app, `last:<key>` is the time of its last launch and
 * `opens:<key>` its launch times in the last 30 days, at most [MAX_OPENS_KEPT], as comma-separated epoch milliseconds.
 */
class LaunchHistory(private val prefs: SharedPreferences) {
    /** Notes that the app with [key] was launched at [now] (epoch milliseconds). */
    fun record(key: String, now: Long) {
        val kept = opensOf(prefs.getString(OPENS + key, null)).filter { it >= now - HISTORY_WINDOW_MS } + now
        prefs.edit {
            putLong(LAST + key, maxOf(now, prefs.getLong(LAST + key, 0L)))
            putString(OPENS + key, kept.takeLast(MAX_OPENS_KEPT).joinToString(","))
        }
    }

    /** The last launch of each app, however long ago, and its launches in the 30 days up to [now]. */
    fun read(now: Long): AppHistory {
        val lastUsed = HashMap<String, Long>()
        val opens = HashMap<String, Int>()
        for ((name, value) in prefs.all) {
            when {
                name.startsWith(LAST) && value is Long -> lastUsed[name.removePrefix(LAST)] = value
                name.startsWith(OPENS) && value is String -> {
                    val count = opensOf(value).count { it >= now - HISTORY_WINDOW_MS }
                    if (count > 0) opens[name.removePrefix(OPENS)] = count
                }
            }
        }
        return AppHistory(lastUsed, opens)
    }

    /** Forgets every app whose key is not in [keys], the installed ones. */
    fun prune(keys: Set<String>) {
        val gone = prefs.all.keys.filter { name ->
            val key = when {
                name.startsWith(LAST) -> name.removePrefix(LAST)
                name.startsWith(OPENS) -> name.removePrefix(OPENS)
                else -> return@filter false
            }
            key !in keys
        }
        if (gone.isNotEmpty()) prefs.edit { gone.forEach { remove(it) } }
    }

    private fun opensOf(saved: String?): List<Long> = saved.orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    companion object {
        const val PREFS_NAME = "launch_history"

        private const val LAST = "last:"
        private const val OPENS = "opens:"

        fun from(context: Context) = LaunchHistory(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))
    }
}
