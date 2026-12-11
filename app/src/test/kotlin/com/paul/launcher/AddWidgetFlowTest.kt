package com.paul.launcher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import org.robolectric.shadows.ShadowAppWidgetHost
import org.robolectric.shadows.ShadowAppWidgetManager

/** Records what the flow asks of the system; [allowBind], [configure] and [throwOn] steer its answers. */
private class FakeOps(
    var allowBind: Boolean = true,
    var configure: Boolean = false,
    var throwOn: String? = null,
) : AddWidgetFlow.Ops<String> {
    val calls = mutableListOf<String>()
    val added = mutableListOf<AddedWidget>()
    val deleted = mutableListOf<Int>()
    val failures = mutableListOf<RuntimeException>()
    var nextId = 42

    private fun call(name: String) {
        if (throwOn == name) throw IllegalStateException(name)
        calls += name
    }

    override fun allocateId(): Int {
        call("allocate")
        return nextId++
    }

    override fun bindIfAllowed(id: Int, provider: String): Boolean {
        call("bind $id $provider")
        return allowBind
    }

    override fun requestBindPermission(id: Int, provider: String) = call("permission $id $provider")

    override fun needsConfigure(id: Int): Boolean {
        call("needsConfigure $id")
        return configure
    }

    override fun startConfigure(id: Int) = call("configure $id")

    override fun deleteId(id: Int) {
        deleted += id
    }

    override fun onAdded(drawerId: String, widget: Section.Widget, rows: Int, cols: Int?) {
        added += AddedWidget(drawerId, widget, rows, cols)
    }

    override fun onFailed(e: RuntimeException) {
        failures += e
    }
}

class AddWidgetFlowTest {
    private val clockIn = AddedWidget("apps", Section.Widget(42), 2, null)

    @Test
    fun bindAllowedNoConfigureAddsSection() {
        val ops = FakeOps()
        val flow = AddWidgetFlow(ops)
        flow.start("apps", "clock", 2)

        assertEquals(listOf(clockIn), ops.added)
        assertEquals(listOf("allocate", "bind 42 clock", "needsConfigure 42"), ops.calls)
        assertEquals(emptyList<Int>(), ops.deleted)
        assertNull(flow.pending)
    }

    @Test
    fun bindAllowedWithConfigureAddsAfterConfigureOk() {
        val ops = FakeOps(configure = true)
        val flow = AddWidgetFlow(ops)
        flow.start("apps", "clock", 2)

        assertEquals("configure 42", ops.calls.last())
        assertEquals(emptyList<AddedWidget>(), ops.added)
        assertEquals(AddWidgetFlow.Step.Configure, flow.pending?.step)

        flow.onConfigureResult(ok = true)
        assertEquals(listOf(clockIn), ops.added)
        assertEquals(emptyList<Int>(), ops.deleted)
        assertNull(flow.pending)
    }

    @Test
    fun bindDeniedRequestsPermissionThenAdds() {
        val ops = FakeOps(allowBind = false)
        val flow = AddWidgetFlow(ops)
        flow.start("apps", "clock", 2)

        assertEquals("permission 42 clock", ops.calls.last())
        assertEquals(AddWidgetFlow.Step.Bind, flow.pending?.step)
        assertEquals(emptyList<AddedWidget>(), ops.added)

        flow.onBindResult(allowed = true)
        assertEquals(listOf(clockIn), ops.added)
        assertEquals(emptyList<Int>(), ops.deleted)
    }

    @Test
    fun permissionCancelledDeletesId() {
        val ops = FakeOps(allowBind = false)
        val flow = AddWidgetFlow(ops)
        flow.start("apps", "clock", 2)
        flow.onBindResult(allowed = false)

        assertEquals(listOf(42), ops.deleted)
        assertEquals(emptyList<AddedWidget>(), ops.added)
        assertNull(flow.pending)
    }

    @Test
    fun configureCancelledDeletesId() {
        val ops = FakeOps(allowBind = false, configure = true)
        val flow = AddWidgetFlow(ops)
        flow.start("apps", "clock", 2)
        flow.onBindResult(allowed = true)
        assertEquals("configure 42", ops.calls.last())
        flow.onConfigureResult(ok = false)

        assertEquals(listOf(42), ops.deleted)
        assertEquals(emptyList<AddedWidget>(), ops.added)
        assertNull(flow.pending)
    }

    @Test
    fun startFailureDeletesId() {
        val cases = listOf("bind 42 clock" to true, "permission 42 clock" to false, "needsConfigure 42" to true, "configure 42" to true)
        for ((failing, allowBind) in cases) {
            val ops = FakeOps(allowBind = allowBind, configure = true, throwOn = failing)
            val flow = AddWidgetFlow(ops)
            flow.start("apps", "clock", 2)

            assertEquals(failing, listOf(42), ops.deleted)
            assertEquals(failing, emptyList<AddedWidget>(), ops.added)
            assertEquals(failing, 1, ops.failures.size)
            assertNull(failing, flow.pending)
        }
    }

    @Test
    fun allocateFailureAddsNothing() {
        val ops = FakeOps(throwOn = "allocate")
        val flow = AddWidgetFlow(ops)
        flow.start("apps", "clock", 2)

        assertEquals(emptyList<Int>(), ops.deleted)
        assertEquals(emptyList<AddedWidget>(), ops.added)
        assertNull(flow.pending)
    }

    @Test
    fun configureAfterBindDialogFailureDeletesId() {
        val ops = FakeOps(allowBind = false, configure = true, throwOn = "configure 42")
        val flow = AddWidgetFlow(ops)
        flow.start("apps", "clock", 2)
        flow.onBindResult(allowed = true)

        assertEquals(listOf(42), ops.deleted)
        assertNull(flow.pending)
    }

    @Test
    fun pendingStateRoundTrips() {
        val first = AddWidgetFlow(FakeOps(allowBind = false, configure = true))
        first.start("apps", "clock", 2)
        val bundle = HashMap(first.saveState())

        val secondOps = FakeOps(configure = true)
        val second = AddWidgetFlow(secondOps)
        second.restoreState(bundle)
        assertEquals(first.pending, second.pending)
        second.onBindResult(allowed = true)
        assertEquals("configure 42", secondOps.calls.last())

        val thirdOps = FakeOps()
        val third = AddWidgetFlow(thirdOps)
        third.restoreState(HashMap(second.saveState()))
        third.onConfigureResult(ok = true)
        assertEquals(listOf(clockIn), thirdOps.added)
        assertEquals(emptyMap<String, String>(), third.saveState())
    }

    @Test
    fun incompleteStateRestoresNothing() {
        val flow = AddWidgetFlow(FakeOps(allowBind = false))
        flow.start("apps", "clock", 2)
        val state = flow.saveState()

        for (key in state.keys) {
            val restored = AddWidgetFlow(FakeOps())
            restored.restoreState(state - key)
            assertNull(key, restored.pending)
        }
    }

    @Test
    fun resultsForAnotherStepAreIgnored() {
        val ops = FakeOps(allowBind = false, configure = true)
        val flow = AddWidgetFlow(ops)
        flow.onBindResult(allowed = true)
        flow.onConfigureResult(ok = true)
        assertEquals(emptyList<String>(), ops.calls)

        flow.start("apps", "clock", 2)
        flow.onConfigureResult(ok = false)
        assertEquals(AddWidgetFlow.Step.Bind, flow.pending?.step)

        flow.onBindResult(allowed = true)
        flow.onBindResult(allowed = false)
        assertEquals(AddWidgetFlow.Step.Configure, flow.pending?.step)
        assertEquals(emptyList<Int>(), ops.deleted)
    }

    @Test
    fun startDropsUnfinishedEarlierWidget() {
        val ops = FakeOps(allowBind = false)
        val flow = AddWidgetFlow(ops)
        flow.start("apps", "clock", 2)
        flow.start("apps", "calendar", 3)

        assertEquals(listOf(42), ops.deleted)
        assertEquals(AddWidgetFlow.Pending("apps", 43, 3, AddWidgetFlow.Step.Bind), flow.pending)
    }

    @Test
    fun widgetForTheEditedDrawerKeepsDrawerAndSizeAcrossRestore() {
        for (drawerId in listOf(HOME_ID, "apps")) {
            val first = AddWidgetFlow(FakeOps(allowBind = false, configure = true))
            first.start(drawerId, "clock", 2, 3)

            val second = AddWidgetFlow(FakeOps(configure = true))
            second.restoreState(HashMap(first.saveState()))
            second.onBindResult(allowed = true)

            val thirdOps = FakeOps()
            val third = AddWidgetFlow(thirdOps)
            third.restoreState(HashMap(second.saveState()))
            third.onConfigureResult(ok = true)
            assertEquals(drawerId, listOf(AddedWidget(drawerId, Section.Widget(42), 2, 3)), thirdOps.added)
        }
    }

    @Test
    fun stateWithoutWidthRestoresFullWidth() {
        val flow = AddWidgetFlow(FakeOps(allowBind = false))
        flow.start("apps", "clock", 2)
        assertEquals(null, flow.saveState()["cols"])

        val ops = FakeOps()
        val restored = AddWidgetFlow(ops)
        restored.restoreState(flow.saveState())
        restored.onBindResult(allowed = true)
        assertEquals(listOf(clockIn), ops.added)
    }

    @Test
    fun defaultColsFitMinWidthInFourColumns() {
        // A 400 dp drawer, inset 8 dp each side: four 96 dp columns.
        val cell = (400 - 16) / 4f
        assertEquals(1, defaultWidgetCols(minWidthPx = 0, density = 2f, cellDp = cell, columns = 4))
        assertEquals(1, defaultWidgetCols(minWidthPx = 192, density = 2f, cellDp = cell, columns = 4))
        assertEquals(2, defaultWidgetCols(minWidthPx = 194, density = 2f, cellDp = cell, columns = 4))
        assertEquals(3, defaultWidgetCols(minWidthPx = 500, density = 2f, cellDp = cell, columns = 4))
        assertEquals(3, defaultWidgetCols(minWidthPx = 576, density = 2f, cellDp = cell, columns = 4))
        // Four columns is the full width.
        assertNull(defaultWidgetCols(minWidthPx = 578, density = 2f, cellDp = cell, columns = 4))
        assertNull(defaultWidgetCols(minWidthPx = 2000, density = 2f, cellDp = cell, columns = 4))
    }

    @Test
    fun defaultColsFitMinWidthInFiveColumns() {
        // A 416 dp drawer, inset 8 dp each side: five 80 dp columns.
        val cell = (416 - 16) / 5f
        assertEquals(1, defaultWidgetCols(minWidthPx = 160, density = 2f, cellDp = cell, columns = 5))
        assertEquals(2, defaultWidgetCols(minWidthPx = 162, density = 2f, cellDp = cell, columns = 5))
        // 250 dp, which takes three columns of four on a 400 dp drawer, takes four of five here.
        assertEquals(4, defaultWidgetCols(minWidthPx = 500, density = 2f, cellDp = cell, columns = 5))
        assertEquals(4, defaultWidgetCols(minWidthPx = 640, density = 2f, cellDp = cell, columns = 5))
        assertNull(defaultWidgetCols(minWidthPx = 642, density = 2f, cellDp = cell, columns = 5))
    }

    @Test
    fun defaultRowsFitMinHeightAndHaveFloor() {
        // 150 dp needs two 84 dp rows.
        assertEquals(2, defaultWidgetRows(minHeightPx = 300, density = 2f, rowDp = 84))
        assertEquals(2, defaultWidgetRows(minHeightPx = 336, density = 2f, rowDp = 84))
        assertEquals(3, defaultWidgetRows(minHeightPx = 338, density = 2f, rowDp = 84))
        assertEquals(3, defaultWidgetRows(minHeightPx = 300, density = 2f, rowDp = 64))
        assertEquals(1, defaultWidgetRows(minHeightPx = 100, density = 2f, rowDp = 84))
        assertEquals(1, defaultWidgetRows(minHeightPx = 0, density = 1f, rowDp = 84))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AddWidgetIntentsTest {
    @Test
    fun bindIntentCarriesIdProviderAndProfile() {
        val info = widgetInfo("com.example", "Clock")
        val intent = bindWidgetIntent(7, info)

        assertEquals(AppWidgetManager.ACTION_APPWIDGET_BIND, intent.action)
        assertEquals(7, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
        assertEquals(info.provider, intent.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, ComponentName::class.java))
        assertEquals(
            Process.myUserHandle(),
            intent.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, UserHandle::class.java),
        )
    }

    @Test
    fun configureOnlyWhenPresentAndNotOptional() {
        val configure = ComponentName("com.example", "com.example.Setup")
        assertFalse(widgetInfo("com.example", "Clock").needsConfigure())
        assertTrue(widgetInfo("com.example", "Clock", configure = configure).needsConfigure())

        val reconfigurable = widgetInfo("com.example", "Clock", configure = configure).apply {
            widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        }
        assertTrue(reconfigurable.needsConfigure())

        val optional = widgetInfo("com.example", "Clock", configure = configure).apply {
            widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE or
                AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL
        }
        assertFalse(optional.needsConfigure())
    }
}

/** The widget service as the add flow uses it: installed providers, binds, ids, configure launches. */
object AddFlowService {
    val installed = mutableListOf<AppWidgetProviderInfo>()
    val bound = mutableMapOf<Int, AppWidgetProviderInfo>()
    val allocated = mutableListOf<Int>()
    val deleted = mutableListOf<Int>()
    val configureRequests = mutableListOf<Pair<Int, Int>>()
    var allowBind = false
    var nextId = 21

    fun reset() {
        installed.clear()
        bound.clear()
        allocated.clear()
        deleted.clear()
        configureRequests.clear()
        allowBind = false
        nextId = 21
    }
}

@Implements(AppWidgetHost::class)
class AddFlowHostShadow : ShadowAppWidgetHost() {
    @Implementation
    fun getAppWidgetIds(): IntArray = AddFlowService.allocated.toIntArray()

    @Implementation
    override fun allocateAppWidgetId(): Int = AddFlowService.nextId++.also { AddFlowService.allocated += it }

    @Implementation
    fun deleteAppWidgetId(appWidgetId: Int) {
        AddFlowService.deleted += appWidgetId
        AddFlowService.allocated -= appWidgetId
        AddFlowService.bound -= appWidgetId
    }

    @Implementation
    fun startAppWidgetConfigureActivityForResult(
        activity: Activity,
        appWidgetId: Int,
        intentFlags: Int,
        requestCode: Int,
        options: Bundle?,
    ) {
        AddFlowService.configureRequests += appWidgetId to requestCode
    }
}

@Implements(AppWidgetManager::class)
class AddFlowManagerShadow : ShadowAppWidgetManager() {
    @Implementation
    fun bindAppWidgetIdIfAllowed(appWidgetId: Int, user: UserHandle, provider: ComponentName, options: Bundle?): Boolean {
        if (AddFlowService.allowBind) AddFlowService.bound[appWidgetId] = AddFlowService.installed.first { it.provider == provider }
        return AddFlowService.allowBind
    }

    @Implementation
    override fun getAppWidgetInfo(appWidgetId: Int): AppWidgetProviderInfo? = AddFlowService.bound[appWidgetId]

    @Implementation
    override fun getInstalledProvidersForProfile(profile: UserHandle?): List<AppWidgetProviderInfo> =
        AddFlowService.installed.toList()
}

/** The real activity runs the add flow: bind dialog, configure screen, recreation in between, and cancels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xhdpi", shadows = [AddFlowHostShadow::class, AddFlowManagerShadow::class])
class MainActivityAddWidgetTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Context = ApplicationProvider.getApplicationContext()
    private val setup = ComponentName("com.example", "com.example.ClockSetup")
    private val clock = widgetInfo("com.example", "Clock", minHeight = 360, configure = setup)

    @Before
    fun reset() {
        AddFlowService.reset()
        AddFlowService.installed += clock
        // Apps without All apps, which would fill it.
        SettingsStore.from(app).save(LauncherSettings().removeSection("apps", 1))
    }

    private fun appsItems() = SettingsStore.from(app).load().drawers.first { it.id == "apps" }.items

    private fun pickClock() {
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithTag(SearchFieldTag).assertIsDisplayed()
        compose.onRoot().performTouchInput { longClick(Offset(width / 2f, height * 0.9f)) }
        compose.onNodeWithText("Edit layout").performClick()
        compose.onNodeWithText("Add widget").performClick()
        compose.onNodeWithText("Clock").performClick()
        compose.waitForIdle()
    }

    /** The bind dialog the activity started for widget [id]. */
    private fun ActivityScenario<MainActivity>.bindDialog(id: Int): Intent {
        lateinit var intent: Intent
        onActivity { intent = shadowOf(it).nextStartedActivityForResult.intent }
        assertEquals(AppWidgetManager.ACTION_APPWIDGET_BIND, intent.action)
        assertEquals(id, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
        assertEquals(clock.provider, intent.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, ComponentName::class.java))
        return intent
    }

    /** The configure screen's answer; the host starts that screen itself, so there's no started activity to answer. */
    @Suppress("DEPRECATION")
    private fun ActivityScenario<MainActivity>.configureResult(requestCode: Int, resultCode: Int) =
        onActivity { shadowOf(it).callOnActivityResult(requestCode, resultCode, Intent()) }

    @Test
    fun bindDialogThenConfigureAcrossRecreateAddsWidget() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            pickClock()
            val bind = scenario.bindDialog(21)
            assertEquals(listOf(21), AddFlowService.allocated)

            // A launcher start in between must not free the id being added.
            scenario.onActivity { it.deleteOrphanWidgets() }
            assertEquals(emptyList<Int>(), AddFlowService.deleted)

            // The owner allows the bind; the system binds the widget, then its configure screen opens.
            AddFlowService.bound[21] = clock
            scenario.onActivity { shadowOf(it).receiveResult(bind, Activity.RESULT_OK, Intent()) }
            assertEquals(21, AddFlowService.configureRequests.single().first)
            val requestCode = AddFlowService.configureRequests.single().second

            // The configure screen outlives the launcher's activity.
            scenario.recreate()
            scenario.configureResult(requestCode, Activity.RESULT_OK)
            compose.waitForIdle()
            compose.onNodeWithText("Done").performClick()

            // 360 px at xhdpi is 180 dp, 12 units of 16 dp; 250 px is 125 dp, 8 units. The first free cell is below Search.
            assertEquals(DEFAULT_DRAWER.items.take(1) + GridItem(Section.Widget(21), 0, 4, 8, 12), appsItems())
            assertEquals(emptyList<Int>(), AddFlowService.deleted)
        }
    }

    private fun homeItems() = SettingsStore.from(app).load().drawers.first { it.id == HOME_ID }.items

    @Test
    fun widgetAddedInHomeEditModeLandsSelectedInHomeAcrossRecreate() {
        AddFlowService.allowBind = true
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onRoot().performTouchInput { longClick(Offset(width / 2f, height * 0.9f)) }
            compose.onNodeWithText("Edit layout").performClick()
            compose.onNodeWithText("Add widget").performClick()
            compose.onNodeWithText("Clock").performClick()
            compose.waitForIdle()
            val (id, requestCode) = AddFlowService.configureRequests.single()

            // The configure screen outlives the launcher's activity; the edit of Home comes back with it.
            scenario.recreate()
            compose.onNodeWithText("Editing layout").assertIsDisplayed()
            scenario.configureResult(requestCode, Activity.RESULT_OK)
            compose.waitForIdle()

            // Selected in the edit, not yet saved: 250 x 360 px at xhdpi is 8 by 12 units of 16 dp.
            compose.onNode(hasText("8 × 12") and hasAnyAncestor(hasTestTag(SizeCaptionTag))).assertIsDisplayed()
            assertEquals(emptyList<GridItem>(), homeItems())
            compose.onNodeWithText("Done").performClick()
            assertEquals(listOf(GridItem(Section.Widget(id), 0, 0, 8, 12)), homeItems())
            assertEquals(DEFAULT_DRAWER.items.take(1), appsItems())
            assertEquals(emptyList<Int>(), AddFlowService.deleted)
        }
    }

    @Test
    fun bindDialogCancelledFreesId() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            pickClock()
            val bind = scenario.bindDialog(21)
            // Bound or not, a cancelled dialog must end the flow rather than go on to the configure screen.
            AddFlowService.bound[21] = clock
            scenario.onActivity { shadowOf(it).receiveResult(bind, Activity.RESULT_CANCELED, null) }
            compose.waitForIdle()

            assertEquals(listOf(21), AddFlowService.deleted)
            assertEquals(emptyList<Pair<Int, Int>>(), AddFlowService.configureRequests)
            assertEquals(DEFAULT_DRAWER.items.take(1), appsItems())
        }
    }

    @Test
    fun configureCancelledFreesId() {
        AddFlowService.allowBind = true
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            pickClock()
            scenario.onActivity { assertNull(shadowOf(it).nextStartedActivityForResult) }
            val (id, requestCode) = AddFlowService.configureRequests.single()
            scenario.configureResult(requestCode, Activity.RESULT_CANCELED)
            compose.waitForIdle()

            assertEquals(listOf(id), AddFlowService.deleted)
            assertEquals(DEFAULT_DRAWER.items.take(1), appsItems())
        }
    }
}
