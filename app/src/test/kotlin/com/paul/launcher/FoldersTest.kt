package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FoldersTest {
    private fun app(key: String) = Section.App(key)

    private val docs = Section.Shortcut("com.example.docs", "doc-1", "Docs")

    /** [section] at cell ([column], [row]) of a grid of default apps, 6 by 6 units each. */
    private fun at(section: Section, column: Int, row: Int) = GridItem(section, column * 6, row * 6, 6, 6)

    /** The top-left unit of cell ([column], [row]) of a grid of default apps. */
    private fun cell(column: Int, row: Int) = Cell(column * 6, row * 6)

    /** Home holding [home] and drawer "b" holding [b]. */
    private fun settings(home: List<GridItem>, b: List<GridItem> = emptyList()) = LauncherSettings(
        drawers = listOf(
            DEFAULT_HOME.copy(items = home),
            DrawerConfig("b", "B", emptyMap(), DrawerBackground.Theme, b),
        ),
    )

    private fun LauncherSettings.itemsOf(id: String) = drawers.first { it.id == id }.items

    private fun LauncherSettings.group(id: String) = groups.first { it.id == id }

    private fun LauncherSettings.folder(id: String) = appBoxes.first { it.id == id }.kind as AppBoxKind.Folder

    private fun LauncherSettings.folders() = appBoxes.filter { it.kind is AppBoxKind.Folder }

    /** [this] with your own group Games (g1) holding [members] (app keys or shortcuts) and folder b1 owning it. */
    private fun LauncherSettings.withGamesFolder(vararg members: Any): LauncherSettings = members.fold(addFolder("Games", null)) { s, m ->
        if (m is Section.Shortcut) s.setShortcutInGroup("g1", m, true) else s.setInGroup("g1", m as String, true)
    }

    @Test
    fun dropOntoAPinnedAppMakesAFolderOwningAGroupOfTargetThenDraggedAtTheTargetsCell() {
        val s = settings(listOf(at(app("a"), 1, 2), at(app("b"), 3, 0), at(app("c"), 0, 0)))

        val dropped = s.dropOnto(HOME_ID, app("b"), HOME_ID, 0, "Folder")!!

        val folder = dropped.folders().single()
        assertEquals("Folder", folder.name)
        val kind = folder.kind as AppBoxKind.Folder
        assertEquals(true, kind.ownsGroup)
        val group = dropped.group(kind.groupId!!)
        assertEquals("Folder", group.name)
        assertEquals(listOf("a", "b"), group.apps)
        assertEquals(listOf(GridItem(Section.AppBox(folder.id), 6, 12, 6, 6), at(app("c"), 0, 0)), dropped.itemsOf(HOME_ID))
    }

    @Test
    fun dropOntoAPinnedShortcutTakesTheDraggedAppOffTheOtherDrawer() {
        val s = settings(listOf(at(docs, 0, 0)), b = listOf(at(app("b"), 2, 2), at(app("x"), 0, 0)))

        val dropped = s.dropOnto("b", app("b"), HOME_ID, 0, "Folder")!!

        val folder = dropped.folders().single()
        val group = dropped.group((folder.kind as AppBoxKind.Folder).groupId!!)
        assertEquals(listOf(shortcutMemberKey(docs.key), "b"), group.apps)
        assertEquals(listOf(docs), group.shortcuts)
        assertEquals(listOf(GridItem(Section.AppBox(folder.id), 0, 0, 6, 6)), dropped.itemsOf(HOME_ID))
        assertEquals(listOf(at(app("x"), 0, 0)), dropped.itemsOf("b"))
    }

    @Test
    fun dropOntoFromAListLeavesTheDrawersOtherwiseUnchanged() {
        val s = settings(listOf(at(app("a"), 0, 0), at(app("c"), 1, 0)), b = listOf(at(app("c"), 0, 0)))

        val dropped = s.dropOnto(null, app("c"), HOME_ID, 0, "Folder")!!

        val folder = dropped.folders().single()
        assertEquals(listOf(GridItem(Section.AppBox(folder.id), 0, 0, 6, 6), at(app("c"), 1, 0)), dropped.itemsOf(HOME_ID))
        assertEquals(s.itemsOf("b"), dropped.itemsOf("b"))
        assertEquals(listOf("a", "c"), dropped.group((folder.kind as AppBoxKind.Folder).groupId!!).apps)
    }

    @Test
    fun dropOntoItselfOrWithAPrivateAppIsRefused() {
        val s = settings(listOf(at(app("a"), 0, 0), at(app("b"), 1, 0)))
        assertNull(s.dropOnto(HOME_ID, app("a"), HOME_ID, 0, "Folder"))
        assertNull(s.dropOnto(HOME_ID, app("b"), HOME_ID, 0, "Folder", privateApp = true))
        assertNotNull(s.dropOnto(HOME_ID, app("b"), HOME_ID, 0, "Folder"))
    }

    @Test
    fun dropOntoAFolderDropsIntoIt() {
        val s = settings(listOf(at(app("a"), 0, 0))).withGamesFolder("x").let { it.copy(drawers = it.drawers.map { d -> if (d.id == HOME_ID) d.copy(items = d.items + at(Section.AppBox("b1"), 1, 0)) else d }) }

        val dropped = s.dropOnto(HOME_ID, app("a"), HOME_ID, 1, "Folder")!!

        assertEquals(1, dropped.folders().size)
        assertEquals(listOf("x", "a"), dropped.group("g1").apps)
        assertEquals(listOf(at(Section.AppBox("b1"), 1, 0)), dropped.itemsOf(HOME_ID))
    }

    @Test
    fun dropIntoFolderAddsAnAppAndAShortcutLastAndTakesThemOffTheirDrawer() {
        val s = settings(listOf(at(app("a"), 0, 0), at(docs, 1, 0), at(app("c"), 2, 0))).withGamesFolder("x")

        val withApp = s.dropIntoFolder(HOME_ID, app("a"), "b1")!!
        assertEquals(listOf("x", "a"), withApp.group("g1").apps)
        assertEquals(listOf(at(docs, 1, 0), at(app("c"), 2, 0)), withApp.itemsOf(HOME_ID))

        val withShortcut = withApp.dropIntoFolder(HOME_ID, docs, "b1")!!
        assertEquals(listOf("x", "a", shortcutMemberKey(docs.key)), withShortcut.group("g1").apps)
        assertEquals(listOf(docs), withShortcut.group("g1").shortcuts)
        assertEquals(listOf(at(app("c"), 2, 0)), withShortcut.itemsOf(HOME_ID))

        // Already a member: only taken off the drawer.
        val again = withShortcut.dropIntoFolder(HOME_ID, app("c"), "b1")!!.dropIntoFolder(null, app("x"), "b1")!!
        assertEquals(listOf("x", "a", shortcutMemberKey(docs.key), "c"), again.group("g1").apps)
    }

    @Test
    fun dropIntoFolderRefusesPersonalRecentNoGroupAndAShortcutIntoHidden() {
        val s = settings(listOf(at(app("a"), 0, 0), at(docs, 1, 0)))
            .addFolder("Mine", PERSONAL_ID).addFolder("Latest", RECENT_ID).addFolder("None", "nope").addFolder("Secret", HIDDEN_ID)
        assertEquals(listOf("b1", "b2", "b3", "b4"), s.folders().map { it.id })
        assertNull(s.folder("b3").groupId)

        assertNull(s.dropIntoFolder(HOME_ID, app("a"), "b1"))
        assertNull(s.dropIntoFolder(HOME_ID, app("a"), "b2"))
        assertNull(s.dropIntoFolder(HOME_ID, app("a"), "b3"))
        assertNull(s.dropIntoFolder(HOME_ID, docs, "b4"))
        assertNull(s.dropIntoFolder(HOME_ID, app("a"), "b4", privateApp = true))
        assertEquals(listOf("a"), s.dropIntoFolder(HOME_ID, app("a"), "b4")!!.group(HIDDEN_ID).apps)
    }

    @Test
    fun dropOutOfAnOwnGroupFolderPinsTheAppAndTakesItOutOfTheGroup() {
        val s = settings(listOf(at(app("c"), 0, 0))).withGamesFolder("a", "b")

        val out = s.dropOutOfFolder("b1", "a", HOME_ID, cell(2, 2), 24, 30, null)!!

        assertEquals(listOf(at(app("c"), 0, 0), at(app("a"), 2, 2)), out.itemsOf(HOME_ID))
        assertEquals(listOf("b"), out.group("g1").apps)
    }

    @Test
    fun dropOutOfAPersonalFolderOnlyPinsTheApp() {
        val s = settings(emptyList()).addFolder("Mine", PERSONAL_ID)

        val out = s.dropOutOfFolder("b1", "a", HOME_ID, cell(1, 1), 24, 30, null)!!

        assertEquals(listOf(at(app("a"), 1, 1)), out.itemsOf(HOME_ID))
        assertEquals(s.groups, out.groups)
    }

    @Test
    fun aShortcutDraggedOutOfAFolderLandsOnTheDrawer() {
        val s = settings(emptyList()).withGamesFolder(docs, "b")

        val out = s.dropOutOfFolder("b1", shortcutMemberKey(docs.key), HOME_ID, cell(0, 1), 24, 30, null)!!

        assertEquals(listOf(at(docs, 0, 1)), out.itemsOf(HOME_ID))
        assertEquals(listOf("b"), out.group("g1").apps)
        assertEquals(emptyList<Section.Shortcut>(), out.group("g1").shortcuts)
        // From a list, a shortcut still has nowhere to come from.
        assertNull(s.dropItem(null, docs, HOME_ID, cell(0, 1), 24, 30, null))
    }

    @Test
    fun dropOutOfFolderRefusesANonMemberOfAnOwnGroup() {
        val s = settings(emptyList()).withGamesFolder("b")
        assertNull(s.dropOutOfFolder("b1", "a", HOME_ID, cell(0, 0), 24, 30, null))
    }

    @Test
    fun renamingAnOwningFolderOrItsGroupRenamesBoth() {
        val s = LauncherSettings().addFolder("Games", null)
        assertEquals("g1", s.folder("b1").groupId)
        assertEquals("Games", s.group("g1").name)

        val boxRenamed = s.renameAppBox("b1", "Play")
        assertEquals("Play", boxRenamed.appBoxes.first { it.id == "b1" }.name)
        assertEquals("Play", boxRenamed.group("g1").name)

        val groupRenamed = s.renameGroup("g1", "Fun")
        assertEquals("Fun", groupRenamed.appBoxes.first { it.id == "b1" }.name)
        assertEquals("Fun", groupRenamed.group("g1").name)

        // A folder on a group it doesn't own keeps its own name.
        val shown = s.addFolder("Other", "g1")
        assertEquals("Other", shown.renameGroup("g1", "Fun").appBoxes.first { it.id == "b2" }.name)
    }

    @Test
    fun removingAnOwningFolderRemovesItsGroupUnlessAnotherBoxShowsIt() {
        val s = LauncherSettings().addFolder("Games", null)
        assertEquals(false, s.removeAppBox("b1").groups.any { it.id == "g1" })

        val listed = s.addAppBox("List", AppBoxKind.List(listOf("g1"), false))
        val removed = listed.removeAppBox("b1")
        assertEquals(true, removed.groups.any { it.id == "g1" })
        assertNull(removed.appBox("b1"))
    }

    @Test
    fun setFolderGroupClearsOwnsGroupAndKeepsTheOldGroup() {
        val s = LauncherSettings().addFolder("Games", null).addGroup("Tools")

        val switched = s.setFolderGroup("b1", "g2")

        assertEquals(AppBoxKind.Folder("g2", ownsGroup = false), switched.folder("b1"))
        assertEquals(true, switched.groups.any { it.id == "g1" })
        assertEquals(switched, switched.removeAppBox("b1").copy(appBoxes = switched.appBoxes))
        assertEquals(s, s.setFolderGroup("b1", "nope"))
    }

    @Test
    fun removingAFoldersGroupLeavesItWithNone() {
        val s = LauncherSettings().addFolder("Games", null).setFolderIcon("b1", FolderIcon.Stacked)
        assertEquals(AppBoxKind.Folder(null, FolderIcon.Stacked, ownsGroup = false), s.removeGroup("g1").folder("b1"))
    }

    @Test
    fun folderIconIsTheItemWhileItIsAMemberElseGrid() {
        val s = LauncherSettings().withGamesFolder("a").setFolderIcon("b1", FolderIcon.Item("a"))
        val box = { t: LauncherSettings -> t.appBoxes.first { it.id == "b1" } }
        assertEquals(FolderIcon.Item("a"), folderIcon(box(s), s))
        val left = s.setInGroup("g1", "a", false)
        assertEquals(FolderIcon.Grid, folderIcon(box(left), left))
        val stacked = s.setFolderIcon("b1", FolderIcon.Stacked)
        assertEquals(FolderIcon.Stacked, folderIcon(box(stacked), stacked))
    }

    @Test
    fun folderItemsAreItsGroupsItemsAndNoneWithoutAGroup() {
        val entries = listOf(AppEntry("A", "pa", "A"), AppEntry("B", "pb", "B"))
        val s = LauncherSettings().withGamesFolder("pb/B", "pa/A").addFolder("None", "nope")
        val items = s.folderItems(s.appBoxes.first { it.id == "b1" }, entries)
        assertEquals(listOf("pb/B", "pa/A"), items.map { it.key })
        assertEquals(emptyList<GroupItem>(), s.folderItems(s.appBoxes.first { it.id == "b2" }, entries))
    }

    @Test
    fun setGridResizesAFolderAsAnApp() {
        val s = settings(listOf(at(app("a"), 0, 0))).withGamesFolder().let { it.placeAppBox(HOME_ID, "b1")!! }
        val small = DrawerGrid(IconSize.Small, showLabels = false)
        val (w, h) = appUnits(small)
        val folder = s.setGrid(HOME_ID, small).itemsOf(HOME_ID).first { it.section == Section.AppBox("b1") }
        assertEquals(w to h, folder.width to folder.height)
    }
}
