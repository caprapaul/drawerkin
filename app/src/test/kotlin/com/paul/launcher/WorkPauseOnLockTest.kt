package com.paul.launcher

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkPauseOnLockTest {
    private val running = WorkProfileState(exists = true, paused = false)
    private val paused = WorkProfileState(exists = true, paused = true)
    private val none = WorkProfileState(exists = false, paused = false)

    /** What the lambdas saw: starts, pauses, and the flag (null while untouched). */
    private var starts = 0
    private var pauses = 0
    private var flag: Boolean? = null

    private fun screenOff(pauseOnLock: Boolean = true, work: WorkProfileState = running, sdk: Int = 34, start: () -> Unit = { starts++ }) =
        onScreenOff(pauseOnLock, { work }, sdk, start, setPending = { flag = true })

    private fun resume(pending: Boolean = true, pauseOnLock: Boolean = true, work: WorkProfileState = running) =
        onResumeAfterLock(pending, pauseOnLock, { work }, clearPending = { flag = false }, pause = { pauses++ })

    @Test
    fun screenOffOnApi34StartsTheServiceAndLeavesTheFlag() {
        screenOff()

        assertEquals(1, starts)
        assertNull(flag)
    }

    @Test
    fun aRefusedStartSetsTheFlag() {
        screenOff(start = { throw IllegalStateException("not allowed") })
        assertEquals(true, flag)

        flag = null
        screenOff(start = { throw ForegroundServiceStartNotAllowedException("not allowed") })
        assertEquals(true, flag)

        flag = null
        screenOff(start = { throw SecurityException("no") })
        assertEquals(true, flag)
    }

    @Test
    fun screenOffBelowApi34OnlySetsTheFlag() {
        screenOff(sdk = 33)

        assertEquals(0, starts)
        assertEquals(true, flag)
    }

    @Test
    fun screenOffDoesNothingWhenOffWithoutWorkOrAlreadyPaused() {
        screenOff(pauseOnLock = false)
        screenOff(work = none)
        screenOff(work = paused)
        screenOff(pauseOnLock = false, sdk = 33)
        screenOff(work = none, sdk = 33)
        screenOff(work = paused, sdk = 33)

        assertEquals(0, starts)
        assertNull(flag)
    }

    @Test
    fun resumeWithTheFlagPausesRunningWorkAndClearsIt() {
        resume()

        assertEquals(1, pauses)
        assertEquals(false, flag)
    }

    @Test
    fun resumeWithTheSettingOffOrWorkPausedOnlyClearsTheFlag() {
        resume(pauseOnLock = false)
        assertEquals(false, flag)

        flag = null
        resume(work = paused)
        assertEquals(false, flag)

        flag = null
        resume(work = none)
        assertEquals(false, flag)

        assertEquals(0, pauses)
    }

    @Test
    fun resumeWithoutTheFlagDoesNothing() {
        onResumeAfterLock(false, true, { error("read") }, clearPending = { flag = false }, pause = { pauses++ })

        assertEquals(0, pauses)
        assertNull(flag)
    }

    @Test
    fun retriesStopAtTheFirstPauseThatGoesThrough() {
        val answers = mutableListOf(false, false, true)
        var result: Boolean? = null
        pauseWithRetries(5, pause = { answers.removeAt(0) }, later = { it() }, done = { result = it })

        assertEquals(true, result)
        assertTrue(answers.isEmpty())
    }

    @Test
    fun retriesGiveUpAfterTheLastTryAndCountAThrowAsRefused() {
        var tries = 0
        var result: Boolean? = null
        pauseWithRetries(5, pause = { tries++; throw IllegalArgumentException("gone") }, later = { it() }, done = { result = it })

        assertEquals(5, tries)
        assertEquals(false, result)
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val users = shadowOf(context.getSystemService(UserManager::class.java))
    private val work: UserHandle = UserHandle.getUserHandleForUid(10 * 100000)

    @Before
    fun setUp() {
        addWorkProfile(context)
    }

    private fun service(): ServiceController<WorkPauseService> =
        Robolectric.buildService(WorkPauseService::class.java, Intent(context, WorkPauseService::class.java)).create().startCommand(0, 1)

    @Test
    fun theServicePausesWorkClearsTheFlagAndStops() {
        PausePending(context).value = true
        val controller = service()
        val shadow = shadowOf(controller.get())

        assertTrue(context.getSystemService(UserManager::class.java).isQuietModeEnabled(work))
        assertFalse(PausePending(context).value)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE, controller.get().foregroundServiceType)
        assertTrue(shadow.isForegroundStopped)
        assertTrue(shadow.isStoppedBySelf)
    }

    @Test
    fun theServiceRetriesARefusedPauseThenSetsTheFlagAndStops() {
        users.enforcePermissionChecks(true)
        val controller = service()
        val shadow = shadowOf(controller.get())
        assertFalse(shadow.isStoppedBySelf)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertFalse(context.getSystemService(UserManager::class.java).isQuietModeEnabled(work))
        assertTrue(PausePending(context).value)
        assertTrue(shadow.isForegroundStopped)
        assertTrue(shadow.isStoppedBySelf)
    }

    @Test
    fun theServiceSucceedsOnALaterTry() {
        users.enforcePermissionChecks(true)
        val controller = service()
        users.enforcePermissionChecks(false)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(WorkPauseService.RETRY_DELAY_MS))

        assertTrue(context.getSystemService(UserManager::class.java).isQuietModeEnabled(work))
        assertFalse(PausePending(context).value)
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
    }

    @Test
    fun aTimeoutSetsTheFlagAndStops() {
        users.enforcePermissionChecks(true)
        val controller = service()
        val shadow = shadowOf(controller.get())

        controller.get().onTimeout(1)

        assertTrue(PausePending(context).value)
        assertTrue(shadow.isForegroundStopped)
        assertTrue(shadow.isStoppedBySelf)
        // No retry runs after the timeout.
        users.enforcePermissionChecks(false)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertFalse(context.getSystemService(UserManager::class.java).isQuietModeEnabled(work))
    }
}
