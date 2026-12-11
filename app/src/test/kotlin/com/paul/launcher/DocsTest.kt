package com.paul.launcher

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class DocsTest {
    private val root = File("..").canonicalFile
    private val guidePages = File(root, "docs/guide").listFiles { f -> f.extension == "md" }.orEmpty().map { it.name }.sorted()
    private val docs = listOf("README.md", "docs/USER_GUIDE.md", "docs/ARCHITECTURE.md") + guidePages.map { "docs/guide/$it" }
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
    fun anchorsMatchHeadings() {
        val slugs = docs.associate { doc ->
            File(root, doc).canonicalFile to text(doc).lines()
                .filter { it.startsWith("#") }
                .map { slug(it.trimStart('#')) }
                .toSet()
        }
        val bad = mutableListOf<String>()
        for (doc in docs) {
            val dir = File(root, doc).parentFile
            for (t in targets(text(doc))) {
                if (t.startsWith("http:") || t.startsWith("https:") || t.startsWith("mailto:")) continue
                val path = t.substringBefore('#')
                val anchor = t.substringAfter('#', "")
                if (anchor.isEmpty()) continue
                val target = (if (path.isEmpty()) File(root, doc) else File(dir, path)).canonicalFile
                val headings = slugs[target] ?: continue
                if (anchor !in headings) bad += "$doc -> $t"
            }
        }
        assertTrue("anchors without a heading: $bad", bad.isEmpty())
    }

    @Test
    fun everyScreenshotIsEmbedded() {
        val shots = File(root, "docs/screenshots").listFiles { f -> f.extension == "png" }.orEmpty()
        assertTrue("no screenshots found", shots.isNotEmpty())
        val embedded = docs.flatMap { doc ->
            val dir = File(root, doc).parentFile
            targets(text(doc)).filter { !isExternal(it) }.map { File(dir, it.substringBefore('#')).canonicalFile }
        }.toSet()
        val orphans = shots.filter { it.canonicalFile !in embedded }.map { it.name }
        assertTrue("screenshots not embedded: $orphans", orphans.isEmpty())
    }

    @Test
    fun userGuideIsAnIndexOfPages() {
        assertTrue("docs/guide has no pages", guidePages.isNotEmpty())
        val index = text("docs/USER_GUIDE.md")
        val linked = mdLink.findAll(index).map { it.groupValues[1] }
            .filter { it.startsWith("guide/") }.map { it.removePrefix("guide/").substringBefore('#') }.toList()
        val unlinked = guidePages.filter { it !in linked }
        assertTrue("pages not linked from the index: $unlinked", unlinked.isEmpty())
        assertTrue("the index has ### headings", index.lines().none { it.startsWith("###") })
        assertTrue("the index embeds images", !index.contains("<img"))
        val order = linked.distinct().filter { it in guidePages }
        for ((i, page) in order.withIndex()) {
            val links = targets(text("docs/guide/$page"))
            assertTrue("$page does not link ../USER_GUIDE.md", "../USER_GUIDE.md" in links)
            if (i < order.lastIndex) {
                assertTrue("$page does not link ${order[i + 1]}", order[i + 1] in links)
            }
        }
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
