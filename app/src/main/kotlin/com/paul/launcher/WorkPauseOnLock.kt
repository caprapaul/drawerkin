package com.paul.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.content.edit
import java.util.concurrent.Executors

/*
 * Pausing the work profile when the phone locks. Android lets the launcher change quiet mode only while it is the
 * foreground default launcher; once the screen is off it is not, unless it runs a foreground service. So the screen-off
 * receiver starts [WorkPauseService], a short one that pauses the profile and stops within a second. Where Android
 * refuses (the service can't start from the background, or the pause is refused), a pending flag is set and the profile
 * pauses the next time the launcher resumes.
 */

/**
 * On screen off with [pauseOnLock], a work profile and it running ([work], read only then): on API 34+ ([sdk]) [start]s
 * the service, setting the pending flag through [setPending] when Android refuses; below that, where there is no short
 * service, only sets the flag.
 */
internal fun onScreenOff(pauseOnLock: Boolean, work: () -> WorkProfileState, sdk: Int, start: () -> Unit, setPending: () -> Unit) {
    if (!pauseOnLock) return
    val state = work()
    if (!state.exists || state.paused) return
    if (sdk < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return setPending()
    try {
        start()
    } catch (e: IllegalStateException) {
        // ForegroundServiceStartNotAllowedException is one: the launcher wasn't in front recently enough.
        Log.i(TAG, "pause service not started", e)
        setPending()
    } catch (e: SecurityException) {
        Log.i(TAG, "pause service not started", e)
        setPending()
    }
}

/**
 * On resume with the pending flag set ([pending]): clears it, and [pause]s the work profile if [pauseOnLock] is still on
 * and the profile ([work], read only then) exists and runs.
 */
internal fun onResumeAfterLock(pending: Boolean, pauseOnLock: Boolean, work: () -> WorkProfileState, clearPending: () -> Unit, pause: () -> Unit) {
    if (!pending) return
    clearPending()
    if (!pauseOnLock) return
    val state = work()
    if (state.exists && !state.paused) pause()
}

/**
 * Calls [pause] until it goes through, [tries] times at most, each retry through [later]; then [done] with whether it
 * did. A [pause] that throws counts as refused.
 */
internal fun pauseWithRetries(tries: Int, pause: () -> Boolean, later: (() -> Unit) -> Unit, done: (Boolean) -> Unit) {
    val paused = try {
        pause()
    } catch (e: RuntimeException) {
        Log.w(TAG, "pausing work apps failed", e)
        false
    }
    when {
        paused -> done(true)
        tries > 1 -> later { pauseWithRetries(tries - 1, pause, later, done) }
        else -> done(false)
    }
}

/**
 * Whether the work profile still waits to be paused, in a file of its own: not the settings' file, whose listeners
 * reload the settings on every change, and not backed up.
 */
internal class PausePending(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var value: Boolean
        get() = prefs.getBoolean(KEY, false)
        set(value) {
            prefs.edit { putBoolean(KEY, value) }
        }

    companion object {
        const val PREFS_NAME = "work_pause"
        private const val KEY = "pending"
    }
}

/** Runs the receiver's and the resume's profile reads in order, off the main thread. */
private val workPauseThread = Executors.newSingleThreadExecutor()

/** [onScreenOff] for the system's work profile, starting [WorkPauseService]. */
internal fun pauseWorkOnScreenOff(context: Context, pauseOnLock: Boolean) {
    if (!pauseOnLock) return
    val app = context.applicationContext
    workPauseThread.execute {
        val pending = PausePending(app)
        try {
            onScreenOff(
                pauseOnLock,
                work = { workState(app) },
                sdk = Build.VERSION.SDK_INT,
                start = { app.startForegroundService(Intent(app, WorkPauseService::class.java)) },
                setPending = { pending.value = true },
            )
        } catch (e: RuntimeException) {
            // The profiles couldn't be read; the resume reads them again.
            Log.w(TAG, "work profile not read on screen off", e)
            pending.value = true
        }
    }
}

/** [onResumeAfterLock] for the system's work profile; the launcher is in front, so the pause is allowed. */
internal fun pauseWorkOnResume(context: Context, pauseOnLock: Boolean) {
    val app = context.applicationContext
    workPauseThread.execute {
        val pending = PausePending(app)
        try {
            onResumeAfterLock(pending.value, pauseOnLock, work = { workState(app) }, clearPending = { pending.value = false }, pause = { pauseWork(app) })
        } catch (e: RuntimeException) {
            Log.w(TAG, "work apps not paused on resume", e)
        }
    }
}

/**
 * A short foreground service that pauses the work profile: running it puts the launcher above the line Android sets for
 * changing quiet mode. Started on API 34+ only.
 */
class WorkPauseService : Service() {
    private val handler = Handler(Looper.getMainLooper())

    // Whether a pause is under way; a start while one is joins it, and the service stops at the last start's id.
    private var pausing = false
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            finish(paused = false)
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        } catch (e: RuntimeException) {
            Log.w(TAG, "pause service not in the foreground", e)
            finish(paused = false)
            return START_NOT_STICKY
        }
        if (!pausing) {
            pausing = true
            // Android reads the launcher's process state through an observer that may lag the startForeground.
            pauseWithRetries(PAUSE_TRIES, pause = { pauseWork(this) }, later = { handler.postDelayed(it, RETRY_DELAY_MS) }, done = ::finish)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) = timedOut()

    override fun onTimeout(startId: Int, fgsType: Int) = timedOut()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun timedOut() {
        handler.removeCallbacksAndMessages(null)
        finish(paused = false)
    }

    /** Records whether the profile [paused] (else it pauses on the next resume) and stops. */
    private fun finish(paused: Boolean) {
        pausing = false
        PausePending(this).value = !paused
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(lastStartId)
    }

    /** A notification on its own channel; Android shows none for a service this short. */
    private fun notification(): Notification {
        val title = getString(R.string.work_pause_channel)
        val channel = NotificationChannel(CHANNEL_ID, title, NotificationManager.IMPORTANCE_MIN)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_visibility_off)
            .setContentTitle(title)
            .build()
    }

    internal companion object {
        const val CHANNEL_ID = "work_pause"
        const val NOTIFICATION_ID = 1

        // Five tries 200 ms apart: under a second in all.
        const val PAUSE_TRIES = 5
        const val RETRY_DELAY_MS = 200L
    }
}

private const val TAG = "WorkPauseOnLock"
