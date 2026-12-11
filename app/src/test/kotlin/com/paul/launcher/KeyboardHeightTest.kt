package com.paul.launcher

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KeyboardHeightTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = KeyboardHeight.from(context)
    private val portrait = Configuration.ORIENTATION_PORTRAIT
    private val landscape = Configuration.ORIENTATION_LANDSCAPE

    @Test
    fun beforeAnySaveItIsFortyPercentOfTheWindow() {
        assertEquals(800, store.heightFor(portrait, 2000))
        assertEquals(433, store.heightFor(landscape, 1083))
    }

    @Test
    fun itKeepsTheLastSavedHeightPerOrientation() {
        store.save(portrait, 900)
        store.save(landscape, 600)
        store.save(portrait, 950)

        assertEquals(950, store.heightFor(portrait, 2000))
        assertEquals(600, store.heightFor(landscape, 1000))
        assertEquals("a new store reads what was saved", 950, KeyboardHeight.from(context).heightFor(portrait, 2000))
    }

    @Test
    fun itLivesOutsideTheSettingsFile() {
        val settings = context.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
        var writes = 0
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> writes++ }
        settings.registerOnSharedPreferenceChangeListener(listener)

        store.save(portrait, 900)

        settings.unregisterOnSharedPreferenceChangeListener(listener)
        assertEquals(0, writes)
        assertEquals(emptyMap<String, Any?>(), settings.all)
        assertEquals(mapOf("portrait" to 900), context.getSharedPreferences(KeyboardHeight.PREFS_NAME, Context.MODE_PRIVATE).all)
    }

    @Test
    fun anUnchangedHeightIsNotWrittenAgain() {
        // The keyboard's own file, counting the edits made to it.
        val file = context.getSharedPreferences(KeyboardHeight.PREFS_NAME, Context.MODE_PRIVATE)
        var edits = 0
        val counted = Proxy.newProxyInstance(SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
            if (method.name == "edit") edits++
            method.invoke(file, *(args ?: emptyArray()))
        } as SharedPreferences
        val store = KeyboardHeight(counted)

        store.save(portrait, 900)
        store.save(portrait, 900)
        store.save(portrait, 910)

        assertEquals(2, edits)
        assertEquals(910, store.heightFor(portrait, 2000))
    }

    @Test
    fun aRisingKeyboardIsNotSaved() {
        assertNull(settledKeyboardHeight(imeBottom = 400, targetBottom = 900))
    }

    @Test
    fun aSettledKeyboardIsSaved() {
        assertEquals(900, settledKeyboardHeight(imeBottom = 900, targetBottom = 900))
    }

    @Test
    fun aClosedKeyboardIsNotSaved() {
        assertNull(settledKeyboardHeight(imeBottom = 0, targetBottom = 0))
        assertNull("a falling keyboard isn't either", settledKeyboardHeight(imeBottom = 400, targetBottom = 0))
    }
}
