package com.paul.launcher

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ManifestTest {
    private val ns = "http://schemas.android.com/apk/res/android"

    private fun mainActivity(): Element {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val activities = doc.getElementsByTagName("activity")
        return (0 until activities.length).map { activities.item(it) as Element }
            .single { it.getAttributeNS(ns, "name") == ".MainActivity" }
    }

    @Test
    fun mainActivityIsSingleTask() {
        assertEquals("singleTask", mainActivity().getAttributeNS(ns, "launchMode"))
    }

    @Test
    fun mainActivityResizesForTheKeyboard() {
        assertEquals("adjustResize", mainActivity().getAttributeNS(ns, "windowSoftInputMode"))
    }

    @Test
    fun mainActivityCanBeChosenAsHome() {
        val categories = mainActivity().getElementsByTagName("category")
        val names = (0 until categories.length)
            .map { (categories.item(it) as Element).getAttributeNS(ns, "name") }
        for (c in listOf("HOME", "DEFAULT", "LAUNCHER")) {
            assertTrue(c, "android.intent.category.$c" in names)
        }
    }

    @Test
    fun pinItemActivityIsExportedForBothConfirmPinActions() {
        val activities = manifest().getElementsByTagName("activity")
        val pin = (0 until activities.length).map { activities.item(it) as Element }
            .single { it.getAttributeNS(ns, "name") == ".PinItemActivity" }
        assertEquals("true", pin.getAttributeNS(ns, "exported"))
        assertEquals("true", pin.getAttributeNS(ns, "excludeFromRecents"))
        assertEquals("", pin.getAttributeNS(ns, "taskAffinity"))
        assertTrue(pin.hasAttributeNS(ns, "taskAffinity"))
        val actions = pin.getElementsByTagName("action")
        val names = (0 until actions.length).map { (actions.item(it) as Element).getAttributeNS(ns, "name") }
        assertEquals(
            setOf("android.content.pm.action.CONFIRM_PIN_SHORTCUT", "android.content.pm.action.CONFIRM_PIN_APPWIDGET"),
            names.toSet(),
        )
    }

    @Test
    fun applicationIconIsTheAdaptiveMipmap() {
        val application = manifest().getElementsByTagName("application").item(0) as Element
        assertEquals("@mipmap/ic_launcher", application.getAttributeNS(ns, "icon"))
        val icon = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/mipmap-anydpi/ic_launcher.xml")).documentElement
        assertEquals("adaptive-icon", icon.tagName)
        val children = (0 until icon.childNodes.length).map { icon.childNodes.item(it) }
            .filterIsInstance<Element>().map { it.tagName }
        for (layer in listOf("background", "foreground", "monochrome")) assertTrue(layer, layer in children)
    }

    private fun activity(name: String): Element {
        val activities = manifest().getElementsByTagName("activity")
        return (0 until activities.length).map { activities.item(it) as Element }
            .single { it.getAttributeNS(ns, "name") == name }
    }

    private fun Element.filterValues(tag: String): List<Set<String>> {
        val filters = getElementsByTagName("intent-filter")
        return (0 until filters.length).map { f ->
            val list = (filters.item(f) as Element).getElementsByTagName(tag)
            (0 until list.length).map { (list.item(it) as Element).getAttributeNS(ns, "name") }.toSet()
        }
    }

    @Test
    fun settingsActivityOptsIntoPredictiveBackButMainDoesNot() {
        assertEquals("true", activity(".SettingsActivity").getAttributeNS(ns, "enableOnBackInvokedCallback"))
        assertFalse(activity(".MainActivity").hasAttributeNS(ns, "enableOnBackInvokedCallback"))
    }

    @Test
    fun settingsActivityIsAnExportedLauncherEntryOfItsOwn() {
        val settings = activity(".SettingsActivity")
        assertEquals("true", settings.getAttributeNS(ns, "exported"))
        assertEquals("@string/launcher_settings", settings.getAttributeNS(ns, "label"))
        assertEquals("@mipmap/ic_launcher_settings", settings.getAttributeNS(ns, "icon"))
        assertEquals("singleTask", settings.getAttributeNS(ns, "launchMode"))
        assertEquals(listOf(setOf("android.intent.action.MAIN")), settings.filterValues("action"))
        assertEquals(listOf(setOf("android.intent.category.LAUNCHER")), settings.filterValues("category"))
        // Its own task, so it gets its own card in Recents.
        val affinity = settings.getAttributeNS(ns, "taskAffinity")
        assertTrue(affinity.isNotEmpty())
        assertTrue(affinity != "io.github.caprapaul.drawerkin")
        assertTrue(affinity != activity(".MainActivity").getAttributeNS(ns, "taskAffinity").ifEmpty { "io.github.caprapaul.drawerkin" })
        assertFalse(settings.hasAttributeNS(ns, "excludeFromRecents"))
    }

    @Test
    fun settingsIconIsAnAdaptiveIconWithMonochrome() {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(File("src/main/res/mipmap-anydpi/ic_launcher_settings.xml"))
        assertEquals("adaptive-icon", doc.documentElement.tagName)
        val children = (0 until doc.documentElement.childNodes.length)
            .mapNotNull { doc.documentElement.childNodes.item(it) as? Element }.map { it.tagName }
        assertEquals(listOf("background", "foreground", "monochrome"), children)
    }

    @Test
    fun mainActivityKeepsItsFilter() {
        val main = activity(".MainActivity")
        assertEquals(listOf(setOf("android.intent.action.MAIN")), main.filterValues("action"))
        assertEquals(
            listOf(setOf("android.intent.category.HOME", "android.intent.category.DEFAULT", "android.intent.category.LAUNCHER")),
            main.filterValues("category"),
        )
    }

    private fun manifest() = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))

    @Test
    fun everySettingsScreenActionIsQueried() {
        val intents = manifest().getElementsByTagName("queries").item(0).let { (it as Element).getElementsByTagName("intent") }
        val queried = (0 until intents.length).flatMap { i ->
            val actions = (intents.item(i) as Element).getElementsByTagName("action")
            (0 until actions.length).map { (actions.item(it) as Element).getAttributeNS(ns, "name") }
        }.toSet()
        for (screen in SETTINGS_SCREENS) assertTrue(screen.action, screen.action in queried)
    }

    @Test
    fun usageStatsPermissionIsDeclared() {
        val perms = manifest().getElementsByTagName("uses-permission")
        val names = (0 until perms.length).map { (perms.item(it) as Element).getAttributeNS(ns, "name") }
        assertTrue("android.permission.PACKAGE_USAGE_STATS" in names)
    }

    @Test
    fun queriesDeclareLauncherIntent() {
        val intent = manifest().getElementsByTagName("queries").item(0) as Element
        val actions = intent.getElementsByTagName("action")
        val cats = intent.getElementsByTagName("category")
        assertEquals("android.intent.action.MAIN", (actions.item(0) as Element).getAttributeNS(ns, "name"))
        assertEquals("android.intent.category.LAUNCHER", (cats.item(0) as Element).getAttributeNS(ns, "name"))
    }

    @Test
    fun queriesDeclareTheAppMarketIntent() {
        val queries = manifest().getElementsByTagName("queries").item(0) as Element
        val intents = queries.getElementsByTagName("intent")
        val found = (0 until intents.length).map { intents.item(it) as Element }.any { intent ->
            fun names(tag: String) = intent.getElementsByTagName(tag).let { l -> (0 until l.length).map { (l.item(it) as Element).getAttributeNS(ns, "name") } }
            names("action") == listOf("android.intent.action.MAIN") && names("category") == listOf("android.intent.category.APP_MARKET")
        }
        assertTrue(found)
        doesNotRequestQueryAllPackages()
    }

    @Test
    fun queriesWidgetProviders() {
        val queries = manifest().getElementsByTagName("queries").item(0) as Element
        val intents = queries.getElementsByTagName("intent")
        val actions = (0 until intents.length).map { i ->
            val intent = intents.item(i) as Element
            val a = intent.getElementsByTagName("action")
            (0 until a.length).map { (a.item(it) as Element).getAttributeNS(ns, "name") }
        }
        assertTrue(actions.toString(), listOf("android.appwidget.action.APPWIDGET_UPDATE") in actions)
    }

    @Test
    fun queriesBrowsersForTheDefaultOne() {
        val queries = manifest().getElementsByTagName("queries").item(0) as Element
        val intents = queries.getElementsByTagName("intent")
        val found = (0 until intents.length).map { intents.item(it) as Element }.any { intent ->
            fun values(tag: String, attr: String) = intent.getElementsByTagName(tag).let { l -> (0 until l.length).map { (l.item(it) as Element).getAttributeNS(ns, attr) } }
            values("action", "name") == listOf("android.intent.action.VIEW") &&
                values("category", "name") == listOf("android.intent.category.BROWSABLE") &&
                values("data", "scheme") == listOf("https")
        }
        assertTrue(found)
        doesNotRequestQueryAllPackages()
    }

    @Test
    fun doesNotRequestQueryAllPackages() {
        val perms = manifest().getElementsByTagName("uses-permission")
        for (i in 0 until perms.length) {
            assertTrue((perms.item(i) as Element).getAttributeNS(ns, "name") != "android.permission.QUERY_ALL_PACKAGES")
        }
    }

    @Test
    fun requestsDeletePackages() {
        val perms = manifest().getElementsByTagName("uses-permission")
        val names = (0 until perms.length).map { (perms.item(it) as Element).getAttributeNS(ns, "name") }
        assertTrue(names.toString(), "android.permission.REQUEST_DELETE_PACKAGES" in names)
    }

    @Test
    fun requestsAccessHiddenProfiles() {
        val perms = manifest().getElementsByTagName("uses-permission")
        val names = (0 until perms.length).map { (perms.item(it) as Element).getAttributeNS(ns, "name") }
        assertTrue(names.toString(), "android.permission.ACCESS_HIDDEN_PROFILES" in names)
        assertTrue(names.toString(), "android.permission.QUERY_ALL_PACKAGES" !in names)
    }

    @Test
    fun requestsIgnoreBatteryOptimizations() {
        val perms = manifest().getElementsByTagName("uses-permission")
        val names = (0 until perms.length).map { (perms.item(it) as Element).getAttributeNS(ns, "name") }
        assertTrue(names.toString(), "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" in names)
    }

    @Test
    fun requestsUseBiometric() {
        val perms = manifest().getElementsByTagName("uses-permission")
        val names = (0 until perms.length).map { (perms.item(it) as Element).getAttributeNS(ns, "name") }
        assertTrue(names.toString(), "android.permission.USE_BIOMETRIC" in names)
    }

    @Test
    fun requestsExpandStatusBar() {
        val perms = manifest().getElementsByTagName("uses-permission")
        val names = (0 until perms.length).map { (perms.item(it) as Element).getAttributeNS(ns, "name") }
        assertTrue(names.toString(), "android.permission.EXPAND_STATUS_BAR" in names)
    }

    @Test
    fun applicationHasAnIconAndDataExtractionRules() {
        val app = manifest().getElementsByTagName("application").item(0) as Element
        assertTrue(app.hasAttributeNS(ns, "icon"))
        assertTrue(app.hasAttributeNS(ns, "dataExtractionRules"))
        assertEquals("false", app.getAttributeNS(ns, "allowBackup"))
    }

    @Test
    fun workPauseServiceIsAShortServiceNotExported() {
        val services = manifest().getElementsByTagName("service")
        val service = (0 until services.length).map { services.item(it) as Element }
            .single { it.getAttributeNS(ns, "name") == ".WorkPauseService" }
        assertEquals("false", service.getAttributeNS(ns, "exported"))
        assertEquals("shortService", service.getAttributeNS(ns, "foregroundServiceType"))
    }

    @Test
    fun requestsTheForegroundServicePermission() {
        val perms = manifest().getElementsByTagName("uses-permission")
        val names = (0 until perms.length).map { (perms.item(it) as Element).getAttributeNS(ns, "name") }
        assertTrue(names.toString(), "android.permission.FOREGROUND_SERVICE" in names)
        // A short service has no type permission (there is no FOREGROUND_SERVICE_SHORT_SERVICE) and shows no notification.
        assertTrue(names.toString(), "android.permission.POST_NOTIFICATIONS" !in names)
    }
}
