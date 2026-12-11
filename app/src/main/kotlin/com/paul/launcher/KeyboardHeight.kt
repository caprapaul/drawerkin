package com.paul.launcher

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.edit
import kotlin.math.roundToInt

/**
 * The keyboard's full height in px, as it last finished coming up, per orientation ([Configuration.orientation]), in a
 * SharedPreferences file of its own: never the settings' "launcher" file, which reloads the settings on every write and
 * goes into a settings export.
 */
class KeyboardHeight(private val prefs: SharedPreferences) {
    /** The saved height for [orientation], or 40% of a window [windowHeight] px tall before the first save. */
    fun heightFor(orientation: Int, windowHeight: Int): Int =
        prefs.getInt(keyOf(orientation), 0).takeIf { it > 0 } ?: (0.4 * windowHeight).roundToInt()

    /** Saves [height] px for [orientation], writing only when it changed. */
    fun save(orientation: Int, height: Int) {
        val key = keyOf(orientation)
        if (prefs.getInt(key, 0) != height) prefs.edit { putInt(key, height) }
    }

    private fun keyOf(orientation: Int) = if (orientation == Configuration.ORIENTATION_LANDSCAPE) LANDSCAPE else PORTRAIT

    companion object {
        const val PREFS_NAME = "keyboard"

        private const val PORTRAIT = "portrait"
        private const val LANDSCAPE = "landscape"

        fun from(context: Context) = KeyboardHeight(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))
    }
}

/**
 * The keyboard height to save when the keyboard's bottom inset is [imeBottom] px on its way to [targetBottom] px: the
 * inset once it is up and settled at its target, else null (still rising or falling, or closed).
 */
internal fun settledKeyboardHeight(imeBottom: Int, targetBottom: Int): Int? = imeBottom.takeIf { it > 0 && it == targetBottom }

/** The keyboard's saved height in px for this orientation, in a window [windowHeight] px tall ([KeyboardHeight.heightFor]). */
@Composable
internal fun keyboardHeightPx(windowHeight: Int): Int {
    val context = LocalContext.current
    val store = remember(context) { KeyboardHeight.from(context) }
    return store.heightFor(LocalConfiguration.current.orientation, windowHeight)
}

/**
 * Saves the keyboard's height ([KeyboardHeight]) each time it finishes coming up: its bottom inset, counted from the
 * window's bottom (the navigation bar included), once it has settled at its animation's target ([settledKeyboardHeight]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecordKeyboardHeight() {
    val context = LocalContext.current
    val store = remember(context) { KeyboardHeight.from(context) }
    val orientation = LocalConfiguration.current.orientation
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    LaunchedEffect(store, orientation, ime, target, density) {
        snapshotFlow { settledKeyboardHeight(ime.getBottom(density), target.getBottom(density)) }
            .collect { height -> if (height != null) store.save(orientation, height) }
    }
}
