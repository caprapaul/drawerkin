package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkUnlockGateTest {
    private val gate = WorkUnlockGate()

    /** What the lambdas saw: prompts shown, turn ons, and the callbacks of the last prompt. */
    private var prompts = 0
    private var turnOns = 0
    private var onSuccess: () -> Unit = {}
    private var onEnd: () -> Unit = {}

    private fun request(ask: Boolean = true, sdk: Int = 30, lock: Boolean = true) = gate.request(
        ask = ask,
        sdk = sdk,
        canAuthenticate = { lock },
        prompt = { success, end ->
            prompts++
            onSuccess = success
            onEnd = end
        },
        turnOn = { turnOns++ },
    )

    @Test
    fun turnsOnWithoutPromptWhenTheSettingIsOff() {
        request(ask = false)
        assertEquals(0, prompts)
        assertEquals(1, turnOns)
    }

    @Test
    fun turnsOnWithoutPromptBelowApi30() {
        request(sdk = 29)
        assertEquals(0, prompts)
        assertEquals(1, turnOns)
    }

    @Test
    fun turnsOnWithoutPromptWhenNoScreenLockIsSet() {
        request(lock = false)
        assertEquals(0, prompts)
        assertEquals(1, turnOns)
    }

    @Test
    fun doesNotAskTheLockWhenTheSettingIsOffOrBelowApi30() {
        var asked = 0
        gate.request(false, 30, { asked++; true }, { _, _ -> prompts++ }, { turnOns++ })
        gate.request(true, 29, { asked++; true }, { _, _ -> prompts++ }, { turnOns++ })
        assertEquals(0, asked)
        assertEquals(0, prompts)
    }

    @Test
    fun promptsWithoutTurningOnWhenAskedAndLocked() {
        request()
        assertEquals(1, prompts)
        assertEquals(0, turnOns)
    }

    @Test
    fun turnsOnOnceOnSuccess() {
        request()
        onSuccess()
        onSuccess()
        assertEquals(1, turnOns)
    }

    @Test
    fun cancelOrErrorTurnsNothingOn() {
        request()
        onEnd()
        assertEquals(0, turnOns)
        onSuccess()
        assertEquals("a late success after the end does nothing", 0, turnOns)
    }

    @Test
    fun ignoresARequestWhilePrompting() {
        request()
        request()
        assertEquals(1, prompts)
        assertEquals(0, turnOns)
    }

    @Test
    fun promptsAgainAfterACancel() {
        request()
        onEnd()
        request()
        assertEquals(2, prompts)
        assertEquals(0, turnOns)
    }

    @Test
    fun promptsAgainAfterASuccess() {
        request()
        onSuccess()
        request()
        assertEquals(2, prompts)
        assertEquals(1, turnOns)
    }

    @Test
    fun aPromptThatFailsToShowDoesNotBlockTheNextRequest() {
        try {
            gate.request(true, 30, { true }, { _, _ -> throw IllegalStateException() }, { turnOns++ })
        } catch (_: IllegalStateException) {
        }
        request()
        assertEquals(1, prompts)
    }
}
