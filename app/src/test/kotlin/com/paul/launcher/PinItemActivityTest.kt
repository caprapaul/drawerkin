package com.paul.launcher

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** A pin request that records what it was accepted with and answers [accepts]. */
private abstract class FakePin(private val accepts: Boolean) : PinRequest {
    val accepted = mutableListOf<Bundle?>()

    override fun accept(extras: Bundle?): Boolean {
        accepted += extras
        return accepts
    }
}

private class FakeShortcutPin(
    override val label: String,
    accepts: Boolean = true,
    override val packageName: String = "com.example.browser",
    override val shortcutId: String = "site-${label.lowercase()}",
    override val user: UserHandle = Process.myUserHandle(),
) : FakePin(accepts), PinRequest.Shortcut {
    override fun icon(sizePx: Int): Bitmap? = null
}

private class FakeWidgetPin(override val info: AppWidgetProviderInfo, accepts: Boolean = true) : FakePin(accepts), PinRequest.Widget

/** The confirm dialog for another app's pin: drawer choice, room, accept, the widget bind, and requests that aren't. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xhdpi", shadows = [AddFlowHostShadow::class, AddFlowManagerShadow::class])
class PinItemActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Context = ApplicationProvider.getApplicationContext()
    private val store = SettingsStore.from(app)
    private val screen get() = app.resources.configuration.let { ScreenDp(it.screenWidthDp, it.screenHeightDp) }
    private val clock = widgetInfo("com.example", "Clock", minHeight = 360)

    @Before
    fun setUp() {
        AddFlowService.reset()
        AddFlowService.installed += clock
        // Apps without All apps, which would fill it: Search across its first row and room below.
        store.save(defaultSettings(screen).removeSection("apps", 1))
    }

    @After
    fun tearDown() {
        PinItemActivity.requestOf = ::systemPinRequest
    }

    private fun items(drawerId: String) = store.load(screen).drawers.first { it.id == drawerId }.items

    /** Opens the dialog for [request]; returns the scenario and the activity it shows. */
    private fun open(request: PinRequest): Pair<ActivityScenario<PinItemActivity>, PinItemActivity> {
        PinItemActivity.requestOf = { _, _ -> request }
        val scenario = ActivityScenario.launch<PinItemActivity>(Intent(app, PinItemActivity::class.java))
        lateinit var activity: PinItemActivity
        scenario.onActivity { activity = it }
        compose.waitForIdle()
        return scenario to activity
    }

    private fun shortcut(label: String) = Section.Shortcut("com.example.browser", "site-${label.lowercase()}", label)

    @Test
    fun shortcutAddedToHomeByDefault() {
        val docs = FakeShortcutPin("Docs")
        val (scenario, activity) = open(docs)
        scenario.use {
            compose.onNodeWithText("Docs").assertIsDisplayed()
            compose.onNodeWithText("Add to").assertIsDisplayed()
            compose.onNodeWithTag("$PinDrawerTag:$HOME_ID").assertIsSelected()
            compose.onNodeWithTag("$PinDrawerTag:apps").assertIsNotSelected()
            compose.onNodeWithText("Home").assertIsDisplayed()
            compose.onNodeWithText("Apps").assertIsDisplayed()

            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals(listOf<Bundle?>(null), docs.accepted)
            assertEquals(listOf(GridItem(shortcut("Docs"), 0, 0, 6, 6)), items(HOME_ID))
            assertEquals("Added to Home", ShadowToast.getTextOfLatestToast())
            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun shortcutAddedToChosenDrawer() {
        val docs = FakeShortcutPin("Docs")
        val (scenario, activity) = open(docs)
        scenario.use {
            compose.onNodeWithText("Apps").performClick()
            compose.onNodeWithTag("$PinDrawerTag:apps").assertIsSelected()
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals(1, docs.accepted.size)
            // Below Search, which takes Apps' first 4 unit rows.
            assertEquals(GridItem(shortcut("Docs"), 0, 4, 6, 6), items("apps").last())
            assertEquals(emptyList<GridItem>(), items(HOME_ID))
            assertEquals("Added to Apps", ShadowToast.getTextOfLatestToast())
            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun cancelAcceptsNothing() {
        val docs = FakeShortcutPin("Docs")
        val before = store.load(screen)
        val (scenario, activity) = open(docs)
        scenario.use {
            compose.onNodeWithText("Cancel").performClick()
            compose.waitForIdle()

            assertEquals(emptyList<Bundle?>(), docs.accepted)
            assertEquals(before, store.load(screen))
            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun fullHomeSaysNoRoomAndStaysOpen() {
        var full = store.load(screen)
        var n = 0
        while (true) full = full.pinApp(HOME_ID, "com.example.app${n++}/.Main", screen) ?: break
        store.save(full)
        val docs = FakeShortcutPin("Docs")
        val (scenario, activity) = open(docs)
        scenario.use {
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals("No room on Home", ShadowToast.getTextOfLatestToast())
            assertEquals(emptyList<Bundle?>(), docs.accepted)
            assertEquals(full, store.load(screen))
            assertFalse(activity.isFinishing)
            compose.onNodeWithText("Docs").assertIsDisplayed()
        }
    }

    @Test
    fun refusedAcceptSavesNothing() {
        val docs = FakeShortcutPin("Docs", accepts = false)
        val before = store.load(screen)
        val (scenario, activity) = open(docs)
        scenario.use {
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals(1, docs.accepted.size)
            assertEquals("Couldn't add it", ShadowToast.getTextOfLatestToast())
            assertEquals(before, store.load(screen))
            assertFalse(activity.isFinishing)
        }
    }

    @Test
    fun shortcutAlreadyThereIsAcceptedAndNotAddedTwice() {
        val docs = FakeShortcutPin("Docs")
        val with = store.load(screen).addShortcut(HOME_ID, shortcut("Docs"), screen)!!
        store.save(with)
        val (scenario, activity) = open(docs)
        scenario.use {
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals(1, docs.accepted.size)
            assertEquals(with, store.load(screen))
            assertEquals("Added to Home", ShadowToast.getTextOfLatestToast())
            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun widgetAllowedToBindIsAcceptedWithItsId() {
        AddFlowService.allowBind = true
        val pin = FakeWidgetPin(clock)
        val (scenario, activity) = open(pin)
        scenario.use {
            compose.onNodeWithText("Clock").assertIsDisplayed()
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals(listOf(21), AddFlowService.allocated)
            assertEquals(21, pin.accepted.single()!!.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID))
            // The picker's size: 250 x 360 px at xhdpi, 125 x 180 dp, is 8 by 12 units of 16 dp.
            assertEquals(listOf(GridItem(Section.Widget(21), 0, 0, 8, 12)), items(HOME_ID))
            assertEquals(emptyList<Int>(), AddFlowService.deleted)
            assertEquals(emptyList<Pair<Int, Int>>(), AddFlowService.configureRequests)
            assertEquals("Added to Home", ShadowToast.getTextOfLatestToast())
            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun widgetBindRefusedFreesIdAndSavesNothing() {
        val pin = FakeWidgetPin(clock)
        val before = store.load(screen)
        val (scenario, activity) = open(pin)
        scenario.use {
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()
            val bind = shadowOf(activity).nextStartedActivityForResult.intent
            assertEquals(AppWidgetManager.ACTION_APPWIDGET_BIND, bind.action)
            assertEquals(21, bind.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))

            shadowOf(activity).receiveResult(bind, Activity.RESULT_CANCELED, null)
            compose.waitForIdle()

            assertEquals(listOf(21), AddFlowService.deleted)
            assertEquals(emptyList<Bundle?>(), pin.accepted)
            assertEquals(before, store.load(screen))
        }
    }

    @Test
    fun widgetBindAllowedAcrossRecreateIsAdded() {
        val pin = FakeWidgetPin(clock)
        val (scenario, activity) = open(pin)
        scenario.use {
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()
            val bind = shadowOf(activity).nextStartedActivityForResult.intent

            // The bind dialog outlives the dialog's activity.
            scenario.recreate()
            AddFlowService.bound[21] = clock
            lateinit var recreated: PinItemActivity
            scenario.onActivity { recreated = it }
            shadowOf(recreated).receiveResult(bind, Activity.RESULT_OK, Intent())
            compose.waitForIdle()

            assertEquals(21, pin.accepted.single()!!.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID))
            assertEquals(listOf(GridItem(Section.Widget(21), 0, 0, 8, 12)), items(HOME_ID))
            assertTrue(recreated.isFinishing)
        }
    }

    @Test
    fun widgetRefusedByAppFreesId() {
        AddFlowService.allowBind = true
        val pin = FakeWidgetPin(clock, accepts = false)
        val before = store.load(screen)
        val (scenario, _) = open(pin)
        scenario.use {
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals(1, pin.accepted.size)
            assertEquals(listOf(21), AddFlowService.deleted)
            assertEquals("Couldn't add it", ShadowToast.getTextOfLatestToast())
            assertEquals(before, store.load(screen))
        }
    }

    @Test
    fun widgetWithoutRoomAllocatesNothing() {
        AddFlowService.allowBind = true
        // Home's grid all taken by one widget.
        val (columns, rows) = autoGridSize(screen)
        store.save(store.load(screen).addSection(HOME_ID, Section.Widget(5), columns, rows, screen)!!)
        val pin = FakeWidgetPin(clock)
        val (scenario, activity) = open(pin)
        scenario.use {
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals("No room on Home", ShadowToast.getTextOfLatestToast())
            // No id was taken, not even one freed again.
            assertEquals(21, AddFlowService.nextId)
            assertEquals(emptyList<Int>(), AddFlowService.deleted)
            assertEquals(emptyList<Bundle?>(), pin.accepted)
            assertFalse(activity.isFinishing)
        }
    }

    /** Home's grid with its first [rows] - [free] rows taken by a full-width widget, so [free] rows are left. */
    private fun fillHomeLeaving(free: Int) {
        val (columns, rows) = autoGridSize(screen)
        store.save(store.load(screen).addSection(HOME_ID, Section.Widget(5), columns, rows - free, screen)!!)
    }

    private fun shrinkable() = widgetInfo("com.example", "Clock", minWidth = 64, minHeight = 360).apply {
        resizeMode = AppWidgetProviderInfo.RESIZE_HORIZONTAL or AppWidgetProviderInfo.RESIZE_VERTICAL
        minResizeHeight = 80
    }

    @Test
    fun widgetThatOnlyFitsSmallerIsBoundAndSavedAtItsLeastSize() {
        AddFlowService.allowBind = true
        val info = shrinkable()
        AddFlowService.installed.clear()
        AddFlowService.installed += info
        // The default is 12 rows (360 px at 2x is 180 dp); 3 are left, which is the least (40 dp, the 48 dp floor).
        fillHomeLeaving(3)
        val pin = FakeWidgetPin(info)
        val (scenario, activity) = open(pin)
        scenario.use {
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals(21, pin.accepted.single()!!.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID))
            val placed = items(HOME_ID).single { it.section == Section.Widget(21) }
            assertEquals(3, placed.height)
            assertEquals(emptyList<Int>(), AddFlowService.deleted)
            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun widgetWithNoRoomEvenAtItsLeastSizeAllocatesNothing() {
        AddFlowService.allowBind = true
        val info = shrinkable()
        AddFlowService.installed.clear()
        AddFlowService.installed += info
        fillHomeLeaving(2)
        val pin = FakeWidgetPin(info)
        val (scenario, activity) = open(pin)
        scenario.use {
            compose.onNodeWithText("Add").performClick()
            compose.waitForIdle()

            assertEquals("No room on Home", ShadowToast.getTextOfLatestToast())
            assertEquals(21, AddFlowService.nextId)
            assertEquals(emptyList<Bundle?>(), pin.accepted)
            assertFalse(activity.isFinishing)
        }
    }

    @Test
    fun intentWithoutRequestFinishesAtOnce() {
        val activity = Robolectric.buildActivity(PinItemActivity::class.java, Intent(app, PinItemActivity::class.java)).create().get()
        assertTrue(activity.isFinishing)
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun pinnedWidgetSizeIsThePickers() {
        // 250 x 360 px at density 2: 125 dp and 180 dp over 16 dp units, rounded up.
        assertEquals(12 to 8, pinnedWidgetSize(250, 360, 2f, ScreenDp(400, 1600)))
        // As wide as the grid's 24 units (400 dp less the 16 dp inset) or more: the full width.
        assertEquals(4 to null, pinnedWidgetSize(800, 100, 2f, ScreenDp(400, 1600)))
        assertEquals(1 to 23, pinnedWidgetSize(736, 2, 2f, ScreenDp(400, 1600)))
    }
}
