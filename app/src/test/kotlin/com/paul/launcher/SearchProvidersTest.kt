package com.paul.launcher

import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import androidx.compose.ui.layout.positionInRoot
import com.paul.launcher.ui.theme.LauncherTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchProvidersTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun tearDown() {
        searchProviderLoader = ::loadSearchProviderIcon
        AppIconCache.clear()
        AppIconVersions.clear()
    }

    private val pm get() = compose.activity.packageManager

    @Suppress("DEPRECATION")
    private fun resolveTo(url: String, packageName: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply { this.packageName = packageName; name = "$packageName.Main" } }
        shadowOf(pm).addResolveInfoForIntent(intent, info)
    }

    private fun defaultBrowser(packageName: String) = resolveTo("https://", packageName)

    private val template = "https://video.example/search?q=%s"
    private val filled = "https://video.example/search?q=a"

    @Test
    fun theClaimingPackageIsTheProvider() {
        defaultBrowser("org.browser")
        resolveTo(filled, "org.video")
        assertEquals("org.video", targetProviderPackage(pm, template))
    }

    @Test
    fun theDefaultBrowserIsNoProvider() {
        defaultBrowser("org.browser")
        resolveTo(filled, "org.browser")
        assertNull(targetProviderPackage(pm, template))
    }

    @Test
    fun theChooserIsNoProvider() {
        defaultBrowser("org.browser")
        resolveTo(filled, "android")
        assertNull(targetProviderPackage(pm, template))
    }

    @Test
    fun nothingClaimingIsNoProvider() {
        defaultBrowser("org.browser")
        assertNull(targetProviderPackage(pm, template))
    }

    @Test
    fun theResolverIsAskedWithTheSampleTermNotTheQuery() {
        resolveTo(filled, "org.video")
        resolveTo("https://video.example/search?q=cats", "org.other")
        assertEquals("org.video", targetProviderPackage(pm, template))
    }

    private val engine = SearchResult.WebSearch("Google", "https://www.google.com/search?q=cats")
    private fun target(name: String, url: String? = "https://$name.example/?q=cats", keyword: Boolean = false) =
        SearchResult.Target(name, "cats", url, keyword)
    private val targets = listOf("A", "B", "C").map { SearchTarget(it.lowercase(), it, "https://${it.lowercase()}.example/?q=%s") }
    private val three = listOf(target("A"), target("B"), target("C"))

    private fun setBar(
        results: () -> List<SearchResult>,
        onWebSearch: (String) -> Unit = {},
        onOpenTarget: (String) -> Unit = {},
    ) = compose.setContent {
        LauncherTheme { SearchWithBar(results(), targets, onTheme = false, onWebSearch = onWebSearch, onOpenTarget = onOpenTarget) }
    }

    @Test
    fun theBarShowsTheLabelAndEachProviderInOrder() {
        setBar({ listOf(engine) + three })
        compose.onNodeWithText("Search with").assertExists()
        val names = listOf("Google", "A", "B", "C")
        for (n in names) compose.onAllNodesWithContentDescription("Search $n").assertCountEquals(1)
        val xs = names.map { compose.onNodeWithContentDescription("Search $it").fetchSemanticsNode().positionInRoot.x }
        assertEquals(xs.sorted(), xs)
    }

    @Test
    fun aKeywordPickedTargetIsTheOnlyIcon() {
        setBar({ listOf(target("A", keyword = true)) })
        compose.onNodeWithText("Search with").assertExists()
        compose.onAllNodesWithContentDescription("Search ", substring = true).assertCountEquals(1)
        compose.onNodeWithContentDescription("Search A").assertExists()
    }

    @Test
    fun tappingCallsTheMatchingCallback() {
        val web = mutableListOf<String>()
        val opened = mutableListOf<String>()
        setBar({ listOf(engine) + three + target("D", url = null) }, { web += it }, { opened += it })
        compose.onNodeWithContentDescription("Search Google").performClick()
        compose.onNodeWithContentDescription("Search B").performClick()
        compose.onNodeWithContentDescription("Search D").performClick()
        assertEquals(listOf("https://www.google.com/search?q=cats"), web)
        assertEquals(listOf("https://B.example/?q=cats"), opened)
    }

    @Test
    fun aKeywordTargetWithABlankTermStillGetsItsIcon() {
        defaultBrowser("org.browser")
        resolveTo("https://a.example/?q=a", "org.a")
        val asked = mutableListOf<String>()
        searchProviderLoader = { _, packageName, size, _, _, _, _ ->
            synchronized(asked) { asked += packageName }
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        }
        setBar({ listOf(target("A", url = null, keyword = true)) })
        awaitCount(1) { synchronized(asked) { asked.size } }
        assertEquals(listOf("org.a"), synchronized(asked) { asked.toList() })
    }

    @Test
    fun iconsAreNotReloadedWhenTheQueryChanges() {
        defaultBrowser("org.browser")
        for (t in listOf("a", "b", "c")) resolveTo("https://$t.example/?q=a", "org.$t")
        val asked = mutableListOf<String>()
        searchProviderLoader = { _, packageName, size, _, _, _, _ ->
            synchronized(asked) { asked += packageName }
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        }
        var query by mutableStateOf("cats")
        compose.setContent {
            LauncherTheme {
                SearchWithBar(
                    listOf(SearchResult.Target("A", query, "https://a.example/?q=$query", false), SearchResult.Target("B", query, "https://b.example/?q=$query", false), SearchResult.Target("C", query, "https://c.example/?q=$query", false)),
                    targets, false, {}, {},
                )
            }
        }
        awaitCount(3) { synchronized(asked) { asked.size } }
        for (q in listOf("dogs", "birds", "fish")) {
            compose.runOnIdle { query = q }
            compose.waitForIdle()
            Thread.sleep(50)
            compose.waitForIdle()
        }
        assertEquals(listOf("org.a", "org.b", "org.c"), synchronized(asked) { asked.sorted() })
    }

    private fun setList(
        results: List<SearchResult>,
        onWebSearch: (String) -> Unit = {},
        onOpenTarget: (String) -> Unit = {},
        term: String = "cats",
    ) = compose.setContent {
        LauncherTheme { SearchWithList(results, targets, term, onTheme = false, onWebSearch = onWebSearch, onOpenTarget = onOpenTarget) }
    }

    @Test
    fun theListShowsOneLinePerProviderInOrder() {
        setList(listOf(engine) + three)
        compose.onAllNodesWithTag(SearchWithLineTag).assertCountEquals(4)
        compose.onNodeWithTag(SearchWithListTag).assertExists()
        val names = listOf("Google", "A", "B", "C")
        val ys = names.map { compose.onNodeWithContentDescription("Search $it for \u201ccats\u201d").fetchSemanticsNode().positionInRoot.y }
        assertEquals(ys.sorted(), ys)
        compose.onNodeWithText("Search Google for \u201ccats\u201d").assertExists()
    }

    @Test
    fun aKeywordPickedTargetIsTheOnlyLine() {
        setList(listOf(target("A", keyword = true)))
        compose.onAllNodesWithTag(SearchWithLineTag).assertCountEquals(1)
        compose.onNodeWithContentDescription("Search A for \u201ccats\u201d").assertExists()
    }

    @Test
    fun tappingAListLineCallsTheMatchingCallback() {
        val web = mutableListOf<String>()
        val opened = mutableListOf<String>()
        setList(listOf(engine) + three + target("D", url = null), { web += it }, { opened += it })
        compose.onNodeWithContentDescription("Search Google for \u201ccats\u201d").performClick()
        compose.onNodeWithContentDescription("Search B for \u201ccats\u201d").performClick()
        compose.onNodeWithContentDescription("Search D for \u201ccats\u201d").performClick()
        assertEquals(listOf("https://www.google.com/search?q=cats"), web)
        assertEquals(listOf("https://B.example/?q=cats"), opened)
    }

    @Test
    fun listIconsAreNotReloadedWhenTheTermChanges() {
        defaultBrowser("org.browser")
        for (t in listOf("a", "b", "c")) resolveTo("https://$t.example/?q=a", "org.$t")
        val asked = mutableListOf<String>()
        searchProviderLoader = { _, packageName, size, _, _, _, _ ->
            synchronized(asked) { asked += packageName }
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        }
        var query by mutableStateOf("cats")
        compose.setContent {
            LauncherTheme {
                SearchWithList(
                    listOf("A", "B", "C").map { SearchResult.Target(it, query, "https://$it.example/?q=$query", false) },
                    targets, query, false, {}, {},
                )
            }
        }
        awaitCount(3) { synchronized(asked) { asked.size } }
        for (q in listOf("dogs", "birds", "fish")) {
            compose.runOnIdle { query = q }
            compose.waitForIdle()
            Thread.sleep(50)
            compose.waitForIdle()
        }
        assertEquals(listOf("org.a", "org.b", "org.c"), synchronized(asked) { asked.sorted() })
    }

    private val many = listOf(engine) + ('A'..'G').map { target(it.toString()) }

    @Test
    fun aHorizontalListPutsItsSecondLineRightOfTheFirstAtTheSameTop() {
        compose.setContent {
            LauncherTheme { SearchWithList(listOf(engine) + three, targets, "cats", false, {}, {}, scroll = BoxScroll.Horizontal) }
        }
        // Each line is as wide as the list, so the second shows once the list is dragged a little.
        compose.onNodeWithTag(SearchWithListTag).performTouchInput { swipe(Offset(width - 20f, 20f), Offset(width - 120f, 20f), durationMillis = 1000) }
        compose.waitForIdle()
        val first = compose.onNodeWithContentDescription("Search Google for \u201ccats\u201d").fetchSemanticsNode().positionInRoot
        val second = compose.onNodeWithContentDescription("Search A for \u201ccats\u201d").fetchSemanticsNode().positionInRoot
        assertTrue(second.x > first.x)
        assertEquals(first.y, second.y, 0.5f)
    }

    @Test
    fun aVerticalBarPutsItsSecondIconBelowTheFirst() {
        compose.setContent {
            LauncherTheme { Box(Modifier.height(300.dp)) { SearchWithBar(listOf(engine) + three, targets, false, {}, {}, scroll = BoxScroll.Vertical) } }
        }
        val first = compose.onNodeWithContentDescription("Search Google").fetchSemanticsNode().positionInRoot
        val second = compose.onNodeWithContentDescription("Search A").fetchSemanticsNode().positionInRoot
        assertTrue(second.y > first.y)
        assertEquals(first.x, second.x, 0.5f)
    }

    @Test
    fun anAutoBarStaysASidewaysRow() {
        compose.setContent { LauncherTheme { SearchWithBar(listOf(engine) + three, targets, false, {}, {}) } }
        val first = compose.onNodeWithContentDescription("Search Google").fetchSemanticsNode().positionInRoot
        val second = compose.onNodeWithContentDescription("Search A").fetchSemanticsNode().positionInRoot
        assertTrue(second.x > first.x)
        assertEquals(first.y, second.y, 0.5f)
    }

    /** Swipes the two-line list up by one and a half lines, slowly, and returns how far each line's top is from the list's. */
    private fun slowSwipeOffsets(snap: ScrollSnap): List<Float> {
        compose.setContent {
            LauncherTheme { Box(Modifier.height(96.dp).fillMaxWidth()) { SearchWithList(many, targets, "cats", false, {}, {}, snap = snap) } }
        }
        val line = compose.onAllNodesWithTag(SearchWithLineTag)[0].fetchSemanticsNode().size.height
        compose.onNodeWithTag(SearchWithListTag).performTouchInput {
            swipe(Offset(10f, height - 5f), Offset(10f, height - 5f - line * 1.5f), durationMillis = 3000)
        }
        compose.waitForIdle()
        val top = compose.onNodeWithTag(SearchWithListTag).fetchSemanticsNode().positionInRoot.y
        return compose.onAllNodesWithTag(SearchWithLineTag).fetchSemanticsNodes().map { it.positionInRoot.y - top }
    }

    @Test
    fun withSnapItemASlowSwipeSettlesWithALineEdgeAtTheStart() {
        assertTrue(slowSwipeOffsets(ScrollSnap.Item).any { kotlin.math.abs(it) < 1f })
    }

    @Test
    fun withSnapFreeTheSameSwipeLeavesALineCut() {
        assertTrue(slowSwipeOffsets(ScrollSnap.Free).none { kotlin.math.abs(it) < 1f })
    }

    @Test
    fun theCalculatorLineShowsTheAnswerAndCopiesIt() {
        compose.setContent { LauncherTheme { CalculatorLine("42", onTheme = false) } }
        compose.onNodeWithText("= 42").assertExists()
        compose.onNodeWithTag(CalculatorLineTag).performClick()
        val clip = compose.activity.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("42", clip.getItemAt(0).text.toString())
    }

    private fun awaitCount(n: Int, count: () -> Int) {
        repeat(100) {
            if (count() >= n) return
            Thread.sleep(20)
            compose.waitForIdle()
        }
    }
}
