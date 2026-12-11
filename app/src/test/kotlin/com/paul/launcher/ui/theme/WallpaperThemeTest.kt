package com.paul.launcher.ui.theme

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class WallpaperThemeTest {
    private fun item(name: String): String {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/themes.xml"))
        val items = doc.getElementsByTagName("item")
        return (0 until items.length).map { items.item(it) as Element }
            .single { it.getAttribute("name") == name }.textContent
    }

    @Test
    fun windowShowsWallpaper() = assertEquals("true", item("android:windowShowWallpaper"))

    @Test
    fun windowBackgroundIsTransparent() =
        assertEquals("@android:color/transparent", item("android:windowBackground"))
}
