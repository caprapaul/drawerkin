package com.paul.launcher

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi

/*
 * The check before Turn on for work apps. With "Use one lock" the system asks nothing on unpause, so with the setting
 * on the phone's own biometric prompt (or its screen lock) comes first. It is a curtain, not a lock: the quick settings
 * Work tile can still unpause.
 */

/**
 * Decides what a Turn on does and keeps at most one prompt showing. Lives as long as the screen ([remember]ed), so a
 * Turn on while the prompt is up is ignored.
 */
internal class WorkUnlockGate {
    private var prompting = false

    /**
     * [turnOn] right away unless [ask] is set on API 30+ ([sdk]) and [canAuthenticate] (a screen lock is set); then
     * [prompt] shows the prompt and [turnOn] runs only from its `onSuccess`. `onEnd` (cancel, error, too many failures)
     * does nothing, leaving the paused line as the retry. Ignored while a prompt is showing.
     */
    fun request(
        ask: Boolean,
        sdk: Int,
        canAuthenticate: () -> Boolean,
        prompt: (onSuccess: () -> Unit, onEnd: () -> Unit) -> Unit,
        turnOn: () -> Unit,
    ) {
        if (prompting) return
        if (!ask || sdk < Build.VERSION_CODES.R || !canAuthenticate()) {
            turnOn()
            return
        }
        prompting = true
        var ended = false
        fun end(): Boolean {
            if (ended) return false
            ended = true
            prompting = false
            return true
        }
        try {
            prompt({ if (end()) turnOn() }, { end() })
        } catch (e: RuntimeException) {
            end()
            throw e
        }
    }
}

/** Turn on for the work apps: through [gate] with the phone's biometric prompt when [ask] is set, else [turnOnWork]. */
internal fun requestTurnOnWork(context: Context, gate: WorkUnlockGate, ask: Boolean) {
    gate.request(
        ask = ask,
        sdk = Build.VERSION.SDK_INT,
        canAuthenticate = { canAuthenticateWithLock(context) },
        prompt = { onSuccess, onEnd -> showWorkUnlockPrompt(context, onSuccess, onEnd) },
        turnOn = { turnOnWork(context) },
    )
}

/** Whether a biometric or the screen lock can be asked for (API 30+); false below that or with no lock set. */
private fun canAuthenticateWithLock(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    val manager = context.getSystemService(BiometricManager::class.java) ?: return false
    return manager.canAuthenticate(WorkUnlockAuthenticators) == BiometricManager.BIOMETRIC_SUCCESS
}

@RequiresApi(Build.VERSION_CODES.R)
private const val WorkUnlockAuthenticators =
    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

/**
 * Shows the framework prompt (API 30+) on the main executor: [onSuccess] when it passes, [onEnd] when it is cancelled
 * or errors out. No negative button: with the screen lock allowed the system shows its own cancel and "Use PIN".
 */
private fun showWorkUnlockPrompt(context: Context, onSuccess: () -> Unit, onEnd: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        onEnd()
        return
    }
    val prompt = BiometricPrompt.Builder(context)
        .setTitle(context.getString(R.string.work_turn_on_prompt))
        .setAllowedAuthenticators(WorkUnlockAuthenticators)
        .build()
    prompt.authenticate(
        CancellationSignal(),
        context.mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onSuccess()

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = onEnd()
        },
    )
}
