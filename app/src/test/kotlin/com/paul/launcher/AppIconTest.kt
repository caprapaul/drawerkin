package com.paul.launcher

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.paul.launcher.ui.theme.LauncherTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppIconTest {
    private val mono = ColorDrawable(Color.BLACK)
    private fun adaptive(monochrome: Drawable?) =
        AdaptiveIconDrawable(ColorDrawable(Color.RED), ColorDrawable(Color.GREEN), monochrome)

    // The three-argument constructor needs API 33; below it only the layers exist, never a monochrome one.
    private fun adaptiveLegacy() = AdaptiveIconDrawable(ColorDrawable(Color.RED), ColorDrawable(Color.GREEN))

    @Test
    @Config(sdk = [33])
    fun themedWithMonochromeLayerUsesIt() {
        assertSame(mono, themedGlyph(adaptive(mono), themed = true))
    }

    @Test
    @Config(sdk = [33])
    fun themedWithoutMonochromeKeepsFullColour() {
        assertNull(themedGlyph(adaptive(null), themed = true))
    }

    @Test
    @Config(sdk = [33])
    fun themedPlainDrawableKeepsFullColour() {
        assertNull(themedGlyph(ColorDrawable(Color.RED), themed = true))
    }

    @Test
    @Config(sdk = [33])
    fun offKeepsFullColour() {
        assertNull(themedGlyph(adaptive(mono), themed = false))
    }

    @Test
    @Config(sdk = [32])
    fun belowAndroid13KeepsFullColour() {
        assertNull(themedGlyph(adaptiveLegacy(), themed = true))
    }

    @Test
    @Config(sdk = [33])
    fun themedBitmapIsGlyphOnContainerCircle() {
        val bmp = renderAppIcon(adaptive(mono), 100, themed = true, containerColor = Color.BLUE, glyphColor = Color.WHITE)
        assertEquals(100, bmp.width)
        assertEquals(Color.WHITE, bmp.getPixel(50, 50))
        assertEquals(Color.TRANSPARENT, bmp.getPixel(1, 1))
    }

    @Test
    @Config(sdk = [33])
    fun fullColourBitmapIgnoresThemeColours() {
        val bmp = renderAppIcon(adaptive(mono), 100, themed = false, containerColor = Color.BLUE, glyphColor = Color.WHITE)
        assertNotNull(bmp)
        assertEquals(Color.GREEN, bmp.getPixel(50, 50))
    }

    @Test
    fun legacyIconSitsOnTheBackgroundInsideTheMask() {
        val bmp = renderAppIcon(ColorDrawable(Color.GREEN), 96, themed = false, containerColor = Color.BLUE, glyphColor = Color.WHITE, legacyBackground = Color.MAGENTA)
        assertEquals(Color.GREEN, bmp.getPixel(48, 48))
        // Inside the mask, outside the inset icon.
        assertEquals(Color.MAGENTA, bmp.getPixel(8, 48))
        // Outside the mask.
        assertEquals(Color.TRANSPARENT, bmp.getPixel(0, 0))
    }

    @Test
    fun adaptiveIconIsDrawnAsItIs() {
        val bmp = renderAppIcon(adaptiveLegacy(), 96, themed = false, containerColor = Color.BLUE, glyphColor = Color.WHITE, legacyBackground = Color.MAGENTA)
        assertEquals(Color.GREEN, bmp.getPixel(48, 48))
        for (x in 0 until bmp.width) for (y in 0 until bmp.height) assertTrue("($x, $y)", bmp.getPixel(x, y) != Color.MAGENTA)
    }

    private val key = AppIconKey("pkg", "pkg.Main", 1, 48, false, Color.BLUE, Color.WHITE, Color.GRAY)

    @Test
    fun legacyBackgroundIsPartOfTheKey() {
        assertTrue(key != key.copy(legacy = Color.DKGRAY))
    }

    @Test
    fun workCopyHasItsOwnKey() {
        AppIconCache.clear()
        AppIconCache[key] = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        assertNull(AppIconCache[key.copy(profile = 10)])
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun tearDown() {
        appIconLoader = ::loadAppIcon
        privateStoreIconLoader = ::loadPrivateStoreIcon
        appIconPrefetcher = ::appIconRenderer
        AppIconVersions.clear()
        AppIconCache.clear()
    }

    /** Waits up to 2 s for [count] to reach [n]: the loads run on the IO dispatcher and come back through the main looper. */
    private fun awaitCount(n: Int, count: () -> Int) {
        repeat(100) {
            if (count() >= n) return
            Thread.sleep(20)
            compose.waitForIdle()
        }
    }

    @Test
    fun bumpReloadsOnlyThatPackagesIcon() {
        val asked = mutableListOf<String>()
        appIconLoader = { _, packageName, _, _, size, _, _, _, _ ->
            synchronized(asked) { asked += packageName }
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        }
        compose.setContent {
            LauncherTheme {
                rememberAppIcon("a", "a.Main", 48, false)
                rememberAppIcon("b", "b.Main", 48, false)
            }
        }
        awaitCount(2) { synchronized(asked) { asked.size } }
        compose.runOnIdle { AppIconVersions.bump(listOf("a")) }
        awaitCount(3) { synchronized(asked) { asked.size } }
        // Time for a wrong reload of b to show up too.
        Thread.sleep(100)
        compose.waitForIdle()
        assertEquals(listOf("a", "a", "b"), synchronized(asked) { asked.sorted() })
    }

    @Test
    fun prefetchStoresEachSizeOnceAndSkipsCached() {
        val rendered = mutableListOf<AppIconKey>()
        val listed = mutableListOf<Long?>()
        appIconPrefetcher = { _, profile ->
            synchronized(listed) { listed += profile }
            val render: (AppIconKey) -> Bitmap? = { key ->
                synchronized(rendered) { rendered += key }
                Bitmap.createBitmap(key.sizePx, key.sizePx, Bitmap.Config.ARGB_8888)
            }
            render
        }
        val entries = listOf(AppEntry("A", "a", "a.Main"), AppEntry("B", "b", "b.Main"), AppEntry("Work", "w", "w.Main", profile = 10))
        AppIconVersions.bump(listOf("a"))
        fun keyOf(app: AppEntry, size: Int) =
            AppIconKey(app.packageName, app.className, if (app.packageName == "a") 1 else 0, size, false, Color.BLUE, Color.WHITE, Color.GRAY, app.profile)
        val cached = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        AppIconCache[keyOf(entries[1], 48)] = cached

        runBlocking { prefetchAppIcons(compose.activity, entries, setOf(48, 96), false, Color.BLUE, Color.WHITE, Color.GRAY) }

        val all = entries.flatMap { app -> listOf(48, 96).map { keyOf(app, it) } }
        for (key in all) assertEquals("$key", key.sizePx, AppIconCache[key]?.width)
        assertSame(cached, AppIconCache[keyOf(entries[1], 48)])
        assertEquals((all - keyOf(entries[1], 48)).sortedBy { it.toString() }, synchronized(rendered) { rendered.sortedBy { it.toString() } })
        // One activity list per profile.
        assertEquals(listOf(null, 10L), synchronized(listed) { listed.sortedBy { it ?: -1 } })
    }

    @Test
    fun loaderReceivesTheProfile() {
        AppIconCache.clear()
        val asked = mutableListOf<Pair<String, Long?>>()
        val backgrounds = mutableSetOf<Int>()
        appIconLoader = { _, packageName, _, profile, size, _, _, _, legacy ->
            synchronized(asked) { asked += packageName to profile; backgrounds += legacy }
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        }
        // The loads run on the IO dispatcher.
        fun awaitLoads(n: Int) = repeat(100) {
            if (synchronized(asked) { asked.size } >= n) return@repeat
            Thread.sleep(20)
            compose.waitForIdle()
        }
        try {
            var work by mutableStateOf(false)
            var surface = 0
            compose.setContent {
                LauncherTheme {
                    surface = MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
                    AppCell(AppEntry("Chrome", "chrome", "chrome.Main", profile = if (work) 10 else null), { emptyList() }, 48, true, false) {}
                }
            }
            awaitLoads(1)
            // The personal copy's icon is cached now; the work copy must not get it.
            compose.runOnIdle { work = true }
            awaitLoads(2)
            assertEquals(listOf("chrome" to null, "chrome" to 10L), synchronized(asked) { asked.toList() })
            assertEquals(setOf(surface), synchronized(asked) { backgrounds.toSet() })
        } finally {
            appIconLoader = ::loadAppIcon
        }
    }

    @Test
    fun privateStoreIconShowsWhatTheLoaderReturns() {
        val loaded = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val asked = mutableListOf<String?>()
        privateStoreIconLoader = { _, packageName, _, _, _, _, _ -> synchronized(asked) { asked += packageName }; loaded }
        var shown: Bitmap? = null
        compose.setContent { LauncherTheme { shown = rememberPrivateStoreIcon("store", 48, false) } }
        awaitCount(1) { synchronized(asked) { asked.size } }
        compose.waitForIdle()
        assertSame(loaded, shown)
        assertEquals(listOf<String?>("store"), synchronized(asked) { asked.toList() })
    }

    @Test
    fun privateStoreIconIsNullForANullPackageWithoutCallingTheLoader() {
        var calls = 0
        privateStoreIconLoader = { _, _, _, _, _, _, _ -> calls++; Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888) }
        var shown: Bitmap? = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        compose.setContent { LauncherTheme { shown = rememberPrivateStoreIcon(null, 48, false) } }
        compose.waitForIdle()
        Thread.sleep(100)
        compose.waitForIdle()
        assertNull(shown)
        assertEquals(0, calls)
    }

    @Test
    fun cacheReturnsStoredBitmapForSameKey() {
        AppIconCache.clear()
        val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        AppIconCache[key] = bmp
        assertSame(bmp, AppIconCache[key.copy()])
    }

    @Test
    fun cacheMissesWhenAnyKeyPartDiffers() {
        AppIconCache.clear()
        AppIconCache[key] = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val others = listOf(
            key.copy(packageName = "other"),
            key.copy(className = "pkg.Other"),
            key.copy(version = 2),
            key.copy(sizePx = 96),
            key.copy(themed = true),
            key.copy(container = Color.RED),
            key.copy(glyph = Color.BLACK),
            key.copy(legacy = Color.DKGRAY),
            key.copy(profile = 10),
        )
        for (other in others) assertNull("$other", AppIconCache[other])
        assertTrue(AppIconCache[key] != null)
    }
}
