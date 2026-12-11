package com.paul.launcher

import androidx.compose.ui.test.getBoundsInRoot
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.paul.launcher.ui.theme.LauncherTheme
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.util.ReflectionHelpers

/** A widget of package [pkg] named [label]; sizes in px. */
internal fun widgetInfo(
    pkg: String,
    label: String,
    minWidth: Int = 250,
    minHeight: Int = 110,
    configure: ComponentName? = null,
) = AppWidgetProviderInfo().apply {
    provider = ComponentName(pkg, "$pkg.${label.filter(Char::isLetterOrDigit)}Widget")
    // Hidden field: loadLabel reads the label from it.
    ReflectionHelpers.setField(
        this,
        "providerInfo",
        ActivityInfo().apply {
            packageName = pkg
            name = provider.className
            nonLocalizedLabel = label
            applicationInfo = ApplicationInfo().apply { packageName = pkg }
        },
    )
    this.minWidth = minWidth
    this.minHeight = minHeight
    this.configure = configure
}

/** Installs app [pkg] labelled [label], so the picker can name its group. */
internal fun installApp(context: Context, pkg: String, label: String) {
    shadowOf(context.packageManager).installPackage(
        PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply {
                packageName = pkg
                nonLocalizedLabel = label
            }
        },
    )
}

/** Previews and icons the tests choose per provider class, noting which thread loaded them. */
@Implements(AppWidgetProviderInfo::class)
class FakeWidgetImages {
    @RealObject
    private lateinit var real: AppWidgetProviderInfo

    @Implementation
    fun loadPreviewImage(context: Context, density: Int): Drawable? {
        if (Looper.myLooper() == Looper.getMainLooper()) loadedOnMain = true
        return previews[real.provider.className]?.invoke()
    }

    @Implementation
    fun loadIcon(context: Context, density: Int): Drawable? {
        if (Looper.myLooper() == Looper.getMainLooper()) loadedOnMain = true
        return icons[real.provider.className]?.invoke()
    }

    companion object {
        val previews = mutableMapOf<String, () -> Drawable>()
        val icons = mutableMapOf<String, () -> Drawable>()
        var loadedOnMain = false
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-xhdpi", shadows = [FakeWidgetImages::class])
class WidgetPickerTest {
    // Effects resume on the test thread, as they do on the main thread in the app; the default unconfined
    // dispatcher would set a loaded preview from the loading thread, racing the list's composition.
    @OptIn(ExperimentalTestApi::class)
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(effectContext = StandardTestDispatcher())

    private val picked = mutableListOf<AppWidgetProviderInfo>()
    private var backs = 0

    @Before
    fun reset() {
        FakeWidgetImages.previews.clear()
        FakeWidgetImages.icons.clear()
        FakeWidgetImages.loadedOnMain = false
    }

    private fun show(providers: List<AppWidgetProviderInfo>, sizeOf: (AppWidgetProviderInfo) -> Pair<Int, Int?> = { 2 to 3 }) {
        compose.setContent {
            LauncherTheme { WidgetPicker(providers, sizeOf, onPick = { picked += it }, onBack = { backs++ }) }
        }
    }

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun groupsByAppSorted() {
        installApp(compose.activity, "com.zeta", "Zeta")
        installApp(compose.activity, "com.alpha", "alpha")
        installApp(compose.activity, "com.beta", "Beta")
        show(
            listOf(
                widgetInfo("com.zeta", "Zeta weather"),
                widgetInfo("com.alpha", "Alpha notes"),
                widgetInfo("com.beta", "Beta big"),
                widgetInfo("com.alpha", "Alpha clock"),
            ),
        )

        compose.onAllNodes(hasText("alpha")).assertCountEquals(1)
        val order = listOf("alpha", "Alpha clock", "Alpha notes", "Beta", "Beta big", "Zeta", "Zeta weather").map(::top)
        assertEquals(order.sorted(), order)
    }

    @Test
    fun rowShowsLabelAndGridSizeNeverDp() {
        show(listOf(widgetInfo("com.example", "Clock", minWidth = 500, minHeight = 220)), sizeOf = { 1 to 2 })

        compose.onNodeWithText("Clock").assertIsDisplayed()
        compose.onNodeWithText("1 row · 2 columns").assertIsDisplayed()
        compose.onAllNodes(hasText("dp", substring = true)).assertCountEquals(0)
    }

    @Test
    fun rowShowsFullWidthWhenColumnsAreNull() {
        show(listOf(widgetInfo("com.example", "Clock")), sizeOf = { 2 to null })

        compose.onNodeWithText("2 rows · Full width").assertIsDisplayed()
    }

    @Test
    fun emptyShowsNoWidgets() {
        show(emptyList())

        compose.onNodeWithText("No widgets available").assertIsDisplayed()
    }

    @Test
    fun pickCallsOnPick() {
        val clock = widgetInfo("com.example", "Clock")
        show(listOf(widgetInfo("com.example", "Calendar"), clock))
        compose.onNodeWithText("Clock").performClick()

        assertEquals(listOf(clock), picked)
    }

    @Test
    fun backButtonCallsOnBack() {
        show(emptyList())
        compose.onNodeWithContentDescription("Back").performClick()

        assertEquals(1, backs)
    }

    @Test
    fun appHeadingsLineUpWithTheColumnEdgeAndSit24dpUnderThePreviousGroup() {
        installApp(compose.activity, "com.alpha", "Alpha")
        installApp(compose.activity, "com.beta", "Beta")
        show(listOf(widgetInfo("com.alpha", "Alpha clock"), widgetInfo("com.alpha", "Alpha notes"), widgetInfo("com.beta", "Beta big")))

        val root = compose.onRoot().getBoundsInRoot()
        val alpha = compose.onNodeWithText("Alpha").getBoundsInRoot()
        val beta = compose.onNodeWithText("Beta").getBoundsInRoot()
        val firstRow = compose.onNodeWithText("Alpha clock").getBoundsInRoot()
        val lastRow = compose.onNodeWithText("Alpha notes").getBoundsInRoot()
        assertEquals(16f, (alpha.left - root.left).value, 1f)
        assertEquals(16f, (beta.left - root.left).value, 1f)
        assertEquals(24f, (beta.top - lastRow.bottom).value, 1f)
        assertEquals(8f, (firstRow.top - alpha.bottom).value, 1f)
    }

    @Test
    fun previewShownElseIconLoadedOffMainThread() {
        val withPreview = widgetInfo("com.example", "Clock")
        val iconOnly = widgetInfo("com.example", "Notes")
        // Told apart by size: a wide preview is scaled to the 96 dp box width, a 48 px icon stays 24 dp at xhdpi.
        FakeWidgetImages.previews[withPreview.provider.className] = { sized(400, 200) }
        FakeWidgetImages.icons[withPreview.provider.className] = { sized(48, 48) }
        FakeWidgetImages.icons[iconOnly.provider.className] = { sized(48, 48) }
        show(listOf(withPreview, iconOnly))

        compose.waitUntil(5_000) { previews().fetchSemanticsNodes().size == 2 }
        previews()[0].assertWidthIsEqualTo(96.dp).assertHeightIsEqualTo(48.dp)
        previews()[1].assertWidthIsEqualTo(24.dp).assertHeightIsEqualTo(24.dp)
        assertFalse(FakeWidgetImages.loadedOnMain)
    }

    // The row is the clickable ancestor of its label: its bounds are the row's.
    private fun rowBounds(label: String) =
        generateSequence(compose.onNodeWithText(label).fetchSemanticsNode()) { it.parent }
            .first { it.config.contains(SemanticsActions.OnClick) }
            .boundsInRoot

    @Test
    fun widgetRowsAreOneGroupTwoDpApartPerApp() {
        installApp(compose.activity, "com.a", "A")
        installApp(compose.activity, "com.b", "B")
        show(listOf(widgetInfo("com.a", "One"), widgetInfo("com.a", "Three"), widgetInfo("com.a", "Two"), widgetInfo("com.b", "Solo")))

        val twoDp = 2f * compose.density.density
        assertEquals(twoDp, rowBounds("Two").top - rowBounds("Three").bottom, 0.5f)
        assertEquals(twoDp, rowBounds("Three").top - rowBounds("One").bottom, 0.5f)
        // The next app's group is set apart by more than the in-group gap.
        assertTrue(rowBounds("Solo").top - rowBounds("Two").bottom > twoDp + 0.5f)
    }

    @Test
    fun widgetRowsAreAtLeast72dpTall() {
        show(listOf(widgetInfo("com.a", "One")))

        assertTrue(rowBounds("One").height >= 72f * compose.density.density)
    }

    private val sections = mutableListOf<Section>()
    private val games = AppBox("games", "Games", AppBoxKind.FreeGrid(null, emptyMap()))
    private val bar = AppBox("bar", "Bar", AppBoxKind.List(listOf(PERSONAL_ID), false))

    private val settingsOf = mutableListOf<AppBox>()

    private fun showLauncher(providers: List<AppWidgetProviderInfo>, launcher: LauncherItems) {
        compose.setContent {
            LauncherTheme {
                WidgetPicker(providers, { 2 to 3 }, onPick = { picked += it }, onBack = { backs++ }, launcher = launcher, onPickSection = { sections += it })
            }
        }
    }

    private fun twoApps() {
        installApp(compose.activity, "com.alpha", "Alpha")
        installApp(compose.activity, "com.beta", "Beta")
    }

    private val twoAppWidgets get() = listOf(widgetInfo("com.alpha", "Alpha clock"), widgetInfo("com.alpha", "Alpha notes"), widgetInfo("com.beta", "Beta big"))

    private fun type(text: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.waitForIdle()
        // The field applies an edit on the effect dispatcher, which waitForIdle doesn't advance.
        compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction() and hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun launcherSectionLeadsWithSearchAndTheBoxes() {
        twoApps()
        showLauncher(twoAppWidgets, LauncherItems(true, listOf(games)))

        assertTrue(top("Drawerkin") < top("Alpha"))
        compose.onNodeWithText("Search").assertIsDisplayed()
        compose.onNodeWithText("1 row · Full width").assertIsDisplayed()
        compose.onNodeWithText("Games").assertIsDisplayed()
        compose.onNodeWithText("Free grid · Full width").assertIsDisplayed()
        assertTrue(top("Games") < top("Alpha"))
    }

    @Test
    fun boxRowsHaveNoSettingsButtonWithoutACallback() {
        showLauncher(emptyList(), LauncherItems(false, listOf(games)))
        compose.onNodeWithContentDescription("Settings of Games").assertDoesNotExist()
    }

    @Test
    fun boxSettingsButtonCallsBackWithTheBox() {
        showLauncher(emptyList(), LauncherItems(false, listOf(games, bar), onBoxSettings = { settingsOf += it }))
        compose.onNodeWithContentDescription("Settings of Bar").performClick()

        assertEquals(listOf(bar), settingsOf)
        assertTrue(sections.isEmpty())
    }

    @Test
    fun launcherSectionOmitsSearchWhenTheDrawerHoldsIt() {
        showLauncher(emptyList(), LauncherItems(false, listOf(bar)))

        compose.onNodeWithText("Bar").assertIsDisplayed()
        compose.onNodeWithText("List · Full width").assertIsDisplayed()
        compose.onNodeWithText("1 row · Full width").assertDoesNotExist()
    }

    @Test
    fun placeableBoxesLeaveOutDockedAndHeldBoxes() {
        val s = LauncherSettings().addAppBox("Games", AppBoxKind.FreeGrid(null, emptyMap()))
            .addAppBox("Bar", AppBoxKind.List(listOf(PERSONAL_ID), false))
            .let { it.setDock(it.appBoxes.last().id, DockEdge.Bottom) }
            .addAppBox("Held", AppBoxKind.List(listOf(PERSONAL_ID), false))
        val held = s.appBoxes.last().id
        val s2 = s.copy(drawers = s.drawers.map { if (it.id == "apps") it.copy(items = it.items + GridItem(Section.AppBox(held), 0, 0, 4, 1)) else it })
        showLauncher(emptyList(), LauncherItems(true, placeableBoxes(s2, "apps")))

        compose.onNodeWithText("Games").assertIsDisplayed()
        compose.onNodeWithText("Bar").assertDoesNotExist()
        compose.onNodeWithText("Held").assertDoesNotExist()
    }

    @Test
    fun nothingToOfferShowsTheEverythingLine() {
        showLauncher(emptyList(), LauncherItems(false, emptyList()))

        compose.onNodeWithText("Drawerkin").assertIsDisplayed()
        compose.onNodeWithText("Everything from the launcher is on this drawer. Make a new app box in Settings > App boxes.").assertIsDisplayed()
    }

    @Test
    fun typingAnAppNameKeepsItsGroupAndHidesTheOthers() {
        twoApps()
        showLauncher(twoAppWidgets, LauncherItems(true, listOf(games)))
        type("alpha")

        compose.onNodeWithText("Alpha").assertIsDisplayed()
        compose.onNodeWithText("Alpha clock").assertIsDisplayed()
        compose.onNodeWithText("Alpha notes").assertIsDisplayed()
        compose.onNodeWithText("Beta").assertDoesNotExist()
        compose.onNodeWithText("Beta big").assertDoesNotExist()
        compose.onNodeWithText("Drawerkin").assertDoesNotExist()
    }

    @Test
    fun typingAWidgetLabelKeepsOnlyThatWidgetUnderItsApp() {
        twoApps()
        showLauncher(twoAppWidgets, LauncherItems(true, listOf(games)))
        type("NOTES")

        compose.onNodeWithText("Alpha").assertIsDisplayed()
        compose.onNodeWithText("Alpha notes").assertIsDisplayed()
        compose.onNodeWithText("Alpha clock").assertDoesNotExist()
        compose.onNodeWithText("Beta").assertDoesNotExist()
    }

    @Test
    fun typingABoxNameKeepsOnlyThatBoxRow() {
        twoApps()
        showLauncher(twoAppWidgets, LauncherItems(true, listOf(games, bar)))
        type("gam")

        compose.onNodeWithText("Drawerkin").assertIsDisplayed()
        compose.onNodeWithText("Games").assertIsDisplayed()
        compose.onNodeWithText("Bar").assertDoesNotExist()
        compose.onNodeWithText("Search").assertDoesNotExist()
        compose.onNodeWithText("Alpha").assertDoesNotExist()
    }

    @Test
    fun typingTheAppNameKeepsEveryLauncherRow() {
        showLauncher(emptyList(), LauncherItems(true, listOf(games, bar)))
        type("drawerkin")

        compose.onNodeWithText("Search").assertIsDisplayed()
        compose.onNodeWithText("Games").assertIsDisplayed()
        compose.onNodeWithText("Bar").assertIsDisplayed()
    }

    /** Search with and an app Clock, as rows the caller describes. */
    private val extraRows = listOf(
        LauncherRowItem(Section.SearchWith, "Search with", "1 row · Full width") {},
        LauncherRowItem(Section.App("clock"), "Clock", "On the normal layout") {},
    )

    /** The picker without widgets, given [providers] anyway, listing [extraRows] and the box Games. */
    private fun showLauncherOnly(providers: List<AppWidgetProviderInfo>) {
        compose.setContent {
            LauncherTheme {
                WidgetPicker(
                    providers,
                    { 2 to 3 },
                    onPick = { picked += it },
                    onBack = { backs++ },
                    launcher = LauncherItems(false, listOf(games), rows = extraRows),
                    onPickSection = { sections += it },
                    widgets = false,
                )
            }
        }
    }

    @Test
    fun withoutWidgetsOnlyTheLauncherRowsShowTheExtraOnesFirst() {
        twoApps()
        showLauncherOnly(twoAppWidgets)

        compose.onNodeWithText("Drawerkin").assertIsDisplayed()
        compose.onNodeWithText("Search with").assertIsDisplayed()
        compose.onNodeWithText("1 row · Full width").assertIsDisplayed()
        compose.onNodeWithText("Clock").assertIsDisplayed()
        compose.onNodeWithText("On the normal layout").assertIsDisplayed()
        assertTrue(top("Search with") < top("Clock"))
        assertTrue(top("Clock") < top("Games"))
        compose.onNodeWithText("Alpha").assertDoesNotExist()
        compose.onNodeWithText("Alpha clock").assertDoesNotExist()
        compose.onNodeWithText("No widgets available").assertDoesNotExist()

        compose.onNodeWithText("Clock").performClick()
        compose.onNodeWithText("Search with").performClick()
        assertEquals(listOf(Section.App("clock"), Section.SearchWith), sections)
        assertTrue(picked.isEmpty())
    }

    @Test
    fun withoutWidgetsTheQueryFiltersTheExtraRowsAndANoMatchSaysSo() {
        twoApps()
        showLauncherOnly(twoAppWidgets)
        type("clo")

        compose.onNodeWithText("Clock").assertIsDisplayed()
        compose.onNodeWithText("Search with").assertDoesNotExist()
        compose.onNodeWithText("Alpha clock").assertDoesNotExist()

        type("zzz")
        compose.onNodeWithText("No widgets match “zzz”").assertIsDisplayed()
        compose.onNodeWithText("Clock").assertDoesNotExist()
    }

    @Test
    fun aQueryMatchingNothingSaysSo() {
        twoApps()
        showLauncher(twoAppWidgets, LauncherItems(true, listOf(games)))
        type("zzz")

        compose.onNodeWithText("No widgets match “zzz”").assertIsDisplayed()
        compose.onNodeWithText("Drawerkin").assertDoesNotExist()
    }

    @Test
    fun clearEmptiesTheFieldAndBringsEverythingBack() {
        twoApps()
        showLauncher(twoAppWidgets, LauncherItems(true, listOf(games)))
        type("zzz")
        compose.onNodeWithContentDescription("Clear search").performClick()

        compose.onNodeWithText("Search widgets").assertIsDisplayed()
        compose.onNodeWithText("Drawerkin").assertIsDisplayed()
        compose.onNodeWithText("Alpha").assertIsDisplayed()
        compose.onNodeWithText("Beta big").assertIsDisplayed()
    }

    @Test
    fun pickingLauncherRowsCallsOnPickSection() {
        showLauncher(emptyList(), LauncherItems(true, listOf(games)))
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Games").performClick()

        assertEquals(listOf(Section.Search, Section.AppBox("games")), sections)
    }

    private fun previews() = compose.onAllNodesWithTag(WidgetPreviewTag, useUnmergedTree = true)

    private fun sized(width: Int, height: Int) = GradientDrawable().apply {
        setColor(Color.GRAY)
        setSize(width, height)
    }

    @Test
    fun widgetPickerScreenshot() {
        val providers = listOf(
            widgetInfo("com.android.deskclock", "Analog clock", minWidth = 292, minHeight = 292),
            widgetInfo("com.android.deskclock", "Digital clock", minWidth = 500, minHeight = 220),
            widgetInfo("com.android.calendar", "Month", minWidth = 500, minHeight = 500),
            widgetInfo("com.example.notes", "Note", minWidth = 220, minHeight = 220),
        )
        installApp(compose.activity, "com.android.deskclock", "Clock")
        installApp(compose.activity, "com.android.calendar", "Calendar")
        installApp(compose.activity, "com.example.notes", "notes")
        val colors = listOf(0xFF1E88E5, 0xFF43A047, 0xFFE53935, 0xFF8E24AA).map { it.toInt() }
        providers.zip(colors).forEach { (info, color) ->
            FakeWidgetImages.previews[info.provider.className] = {
                GradientDrawable().apply {
                    setColor(color)
                    cornerRadius = 24f
                    setSize(info.minWidth, info.minHeight)
                }
            }
        }
        show(providers)
        compose.waitUntil(5_000) { previews().fetchSemanticsNodes().size == 4 }

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/WidgetPicker.png")
    }
}
