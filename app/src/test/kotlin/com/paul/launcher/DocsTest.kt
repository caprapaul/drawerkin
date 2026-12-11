package com.paul.launcher

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class DocsTest {
    private val root = File("..").canonicalFile
    private val docs = listOf("README.md", "docs/USER_GUIDE.md", "docs/ARCHITECTURE.md")
    private val mdLink = Regex("""\]\(([^)\s]+)\)""")
    private val imgSrc = Regex("""<img\s[^>]*src="([^"]+)"""")

    private fun text(path: String): String {
        val f = File(root, path)
        assertTrue("$path is missing", f.isFile)
        return f.readText()
    }

    private fun targets(markdown: String): List<String> =
        (mdLink.findAll(markdown) + imgSrc.findAll(markdown)).map { it.groupValues[1] }.toList()

    private fun isExternal(t: String) =
        t.startsWith("http:") || t.startsWith("https:") || t.startsWith("mailto:") || t.startsWith("#")

    private fun slug(heading: String): String =
        heading.trim().lowercase().replace(' ', '-').filter { it.isLetterOrDigit() || it == '-' || it == '_' }

    @Test
    fun licenseIsApache2() {
        val license = text("LICENSE")
        for (s in listOf("Apache License", "Version 2.0, January 2004", "END OF TERMS AND CONDITIONS")) {
            assertTrue("LICENSE lacks '$s'", license.contains(s))
        }
    }

    @Test
    fun relativeLinksResolve() {
        val broken = mutableListOf<String>()
        for (doc in docs) {
            val dir = File(root, doc).parentFile
            for (t in targets(text(doc))) {
                if (isExternal(t)) continue
                val file = File(dir, t.substringBefore('#')).canonicalFile
                if (!file.path.startsWith(root.path + File.separator)) continue
                if (!file.exists()) broken += "$doc -> $t"
            }
        }
        assertTrue("broken links: $broken", broken.isEmpty())
    }

    @Test
    fun userGuideAnchorsMatchHeadings() {
        val guide = File(root, "docs/USER_GUIDE.md").canonicalFile
        val slugs = text("docs/USER_GUIDE.md").lines()
            .filter { it.startsWith("#") }
            .map { slug(it.trimStart('#')) }
            .toSet()
        val bad = mutableListOf<String>()
        for (doc in docs) {
            val dir = File(root, doc).parentFile
            for (t in targets(text(doc))) {
                if (t.startsWith("http:") || t.startsWith("https:") || t.startsWith("mailto:")) continue
                val path = t.substringBefore('#')
                val anchor = t.substringAfter('#', "")
                if (anchor.isEmpty()) continue
                val target = if (path.isEmpty()) File(root, doc) else File(dir, path)
                if (target.canonicalFile != guide) continue
                if (anchor !in slugs) bad += "$doc -> $t"
            }
        }
        assertTrue("anchors without a heading: $bad", bad.isEmpty())
    }

    @Test
    fun everyScreenshotIsEmbedded() {
        val shots = File(root, "docs/screenshots").listFiles { f -> f.extension == "png" }.orEmpty()
        assertTrue("no screenshots found", shots.isNotEmpty())
        val embedded = listOf("README.md", "docs/USER_GUIDE.md").flatMap { doc ->
            val dir = File(root, doc).parentFile
            targets(text(doc)).filter { !isExternal(it) }.map { File(dir, it.substringBefore('#')).canonicalFile }
        }.toSet()
        val orphans = shots.filter { it.canonicalFile !in embedded }.map { it.name }
        assertTrue("screenshots not embedded: $orphans", orphans.isEmpty())
    }

    @Test
    fun readmeShowsTheAppIcon() {
        val icon = "fastlane/metadata/android/en-US/images/icon.png"
        assertTrue("README does not embed $icon", icon in targets(text("README.md")))
        assertTrue("$icon is missing", File(root, icon).isFile)
    }

    @Test
    fun docsHaveNoHomePaths() {
        val homePath = "/" + "home" + "/"
        for (path in docs + "LICENSE") {
            assertTrue("$path contains a home path", !text(path).contains(homePath))
        }
    }
}
