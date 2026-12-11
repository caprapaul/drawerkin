package com.paul.launcher

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class LauncherIconTest {
    private val iconPath = "../fastlane/metadata/android/en-US/images/icon.png"

    private fun icon(id: Int = R.mipmap.ic_launcher): AdaptiveIconDrawable {
        val context = ApplicationProvider.getApplicationContext<Application>()
        return context.getDrawable(id) as AdaptiveIconDrawable
    }

    /** Draws [layers] on the 108dp canvas, showing [from] to [from]+[span] dp, at [size] px square. */
    private fun render(size: Int, from: Float, span: Float, opaque: Boolean, vararg layers: Drawable): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(size / span, size / span)
        canvas.translate(-from, -from)
        for (layer in layers) {
            layer.setBounds(0, 0, 108, 108)
            layer.draw(canvas)
        }
        check(!opaque || bitmap.getPixel(0, 0) ushr 24 == 255)
        return bitmap
    }

    private fun visibleSquare(size: Int, id: Int = R.mipmap.ic_launcher): Bitmap {
        val icon = icon(id)
        return render(size, 18f, 72f, true, icon.background, icon.foreground)
    }

    private fun layerAt4px(layer: Drawable): Bitmap = render(432, 0f, 108f, false, layer)

    private fun alphaAt(bitmap: Bitmap, x: Float, y: Float): Int =
        bitmap.getPixel((x * 4).toInt(), (y * 4).toInt()) ushr 24

    private fun assertRgb(expected: Int, actual: Int, what: String) {
        for (shift in listOf(16, 8, 0)) {
            val e = (expected shr shift) and 0xFF
            val a = (actual shr shift) and 0xFF
            assertTrue("$what: expected #%06X, got #%06X".format(expected, actual and 0xFFFFFF), abs(e - a) <= 3)
        }
    }

    @Test
    fun iconPngShowsTheWoodenDrawer() {
        visibleSquare(512).captureRoboImage(iconPath)
        visibleSquare(48).captureRoboImage("build/outputs/roborazzi/ic_launcher_48.png")

        val png = ImageIO.read(File(iconPath))
        assertEquals(512, png.width)
        assertEquals(512, png.height)
        fun at(x: Double, y: Double) = png.getRGB(((x - 18) * 512 / 72).toInt(), ((y - 18) * 512 / 72).toInt())
        assertRgb(0x1E1915, at(18.2, 18.2), "corner")
        assertRgb(0x552C14, at(54.0, 68.5), "handle")
        assertRgb(0xF5F0E6, at(45.5, 55.0), "front tile")
        assertRgb(0xD98A3D, at(40.0, 68.0), "drawer front")
    }

    private fun assertInsideSafeCircle(layer: Drawable) {
        val bitmap = layerAt4px(layer)
        var opaque = 0
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            if (bitmap.getPixel(x, y) ushr 24 == 0) continue
            opaque++
            val d = hypot(x + 0.5 - 216.0, y + 0.5 - 216.0)
            assertTrue("pixel ($x,$y) is ${d / 4}dp from the centre", d <= 33 * 4 + 1)
        }
        assertTrue("layer is empty", opaque > 0)
    }

    @Test
    fun foregroundStaysInsideTheSafeCircle() = assertInsideSafeCircle(icon().foreground)

    @Test
    fun monochromeStaysInsideTheSafeCircle() = assertInsideSafeCircle(icon().monochrome!!)

    @Test
    fun monochromeCutsOutHandleAndTileGaps() {
        val mono = layerAt4px(icon().monochrome!!)
        assertEquals("handle", 0, alphaAt(mono, 54f, 68.5f))
        assertEquals("gap between front tiles", 0, alphaAt(mono, 54f, 55f))
        assertEquals("front tile", 255, alphaAt(mono, 46f, 54f))
        assertEquals("drawer front", 255, alphaAt(mono, 40f, 68f))
    }

    private fun settingsIcon() = icon(R.mipmap.ic_launcher_settings)

    @Test
    fun settingsForegroundStaysInsideTheSafeCircle() = assertInsideSafeCircle(settingsIcon().foreground)

    @Test
    fun settingsMonochromeStaysInsideTheSafeCircle() = assertInsideSafeCircle(settingsIcon().monochrome!!)

    @Test
    fun settingsIconShowsACogInTheDrawer() {
        visibleSquare(512, R.mipmap.ic_launcher_settings).captureRoboImage("build/outputs/roborazzi/ic_launcher_settings.png")
        visibleSquare(48, R.mipmap.ic_launcher_settings).captureRoboImage("build/outputs/roborazzi/ic_launcher_settings_48.png")

        val png = visibleSquare(512, R.mipmap.ic_launcher_settings)
        fun at(x: Double, y: Double) = png.getPixel(((x - 18) * 512 / 72).toInt(), ((y - 18) * 512 / 72).toInt())
        assertRgb(0xF5F0E6, at(54.0, 45.5), "cog tooth")
        assertRgb(0xA35A20, at(54.0, 52.0), "hub")
        assertRgb(0x552C14, at(54.0, 68.5), "handle")

        val mono = layerAt4px(settingsIcon().monochrome!!)
        assertEquals("hub", 0, alphaAt(mono, 54f, 52f))
        assertEquals("handle", 0, alphaAt(mono, 54f, 68.5f))
        assertEquals("cog tooth", 255, alphaAt(mono, 54f, 45.5f))
        assertEquals("gap above the cog", 0, alphaAt(mono, 54f, 43f))
        assertEquals("gap below the cog", 0, alphaAt(mono, 54f, 58f))
    }
}
