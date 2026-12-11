package com.paul.launcher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.net.toUri

/** Whether the user granted the launcher "Usage access" in Android settings. */
fun usageAccessGranted(context: Context): Boolean {
    val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    return mode == AppOpsManager.MODE_ALLOWED
}

/** Opens the launcher's own Usage access screen, or the list of apps when the system has no screen for one app. */
fun usageAccessIntent(context: Context): Intent {
    val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, "package:${context.packageName}".toUri())
    return if (own.resolveActivity(context.packageManager) != null) own else Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
}

/** One foreground event of [packageName] from the system's usage history. */
data class UsageEvent(val packageName: String, val time: Long)

/**
 * The system's [events] as history for [entries]: per package, the last event time and the number of events in the 30
 * days up to [now], given to each personal-profile entry of that package. Work and private apps are not in the
 * personal profile's usage history and get none; the launcher's own [selfPackage] is skipped.
 */
fun foldUsageEvents(events: List<UsageEvent>, entries: List<AppEntry>, selfPackage: String, now: Long): AppHistory {
    val recent = events.filter { it.packageName != selfPackage && it.time in (now - HISTORY_WINDOW_MS)..now }
    val last = recent.groupBy { it.packageName }.mapValues { (_, list) -> list.maxOf { it.time } }
    val counts = recent.groupingBy { it.packageName }.eachCount()
    val lastUsed = HashMap<String, Long>()
    val opens = HashMap<String, Int>()
    for (entry in entries) {
        if (entry.profile != null) continue
        last[entry.packageName]?.let { lastUsed[entry.key] = it }
        counts[entry.packageName]?.let { opens[entry.key] = it }
    }
    return AppHistory(lastUsed, opens)
}

/** The system's usage history of [entries] for the 30 days up to [now]; empty without usage access. */
fun systemHistory(context: Context, entries: List<AppEntry>, now: Long): AppHistory {
    val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return AppHistory.EMPTY
    @Suppress("DEPRECATION") // MOVE_TO_FOREGROUND is only used below Q
    val foreground = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) UsageEvents.Event.ACTIVITY_RESUMED else UsageEvents.Event.MOVE_TO_FOREGROUND
    val events = ArrayList<UsageEvent>()
    try {
        val stream = manager.queryEvents(now - HISTORY_WINDOW_MS, now)
        val event = UsageEvents.Event()
        while (stream.hasNextEvent()) {
            stream.getNextEvent(event)
            if (event.eventType == foreground) events += UsageEvent(event.packageName, event.timeStamp)
        }
    } catch (_: SecurityException) {
        return AppHistory.EMPTY
    }
    return foldUsageEvents(events, entries, context.packageName, now)
}
