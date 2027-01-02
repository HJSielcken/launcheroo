package nl.sielcken.launcheroo.nova

import nl.sielcken.launcheroo.apps.AppEdit
import nl.sielcken.launcheroo.home.AppItem
import nl.sielcken.launcheroo.home.CellArea
import nl.sielcken.launcheroo.home.DOCK
import nl.sielcken.launcheroo.home.FolderItem
import nl.sielcken.launcheroo.home.WidgetItem
import nl.sielcken.launcheroo.settings.Settings
import nl.sielcken.launcheroo.settings.Swipe
import nl.sielcken.launcheroo.settings.SwipeAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Everything in this backup is made up. */
class NovaImportTest {
    private val installed = listOf("com.mail/com.mail.Inbox#0", "com.maps/com.maps.Map#0", "com.chat/com.chat.New#0")
    private val action = "#Intent;component=com.teslacoilsw.launcher/.Handler;S.LAUNCHER_ACTION="

    private fun item(
        id: Long, container: Long, x: Float = 0f, y: Float = 0f, screen: Int = 0, app: String? = null,
        type: Int = NovaItem.APP, width: Float = 1f, height: Float = 1f, widget: String? = null,
        swipeUp: String? = null, title: String = "", rank: Int = 0,
    ) = NovaItem(
        id, title, app?.let { "#Intent;action=android.intent.action.MAIN;component=$it;end" },
        container, screen, x, y, width, height, type, widget, swipeUp, profile = -1, rank,
    )

    private fun import(
        vararg items: NovaItem,
        settings: Map<String, String> = emptyMap(),
        folders: List<NovaDrawerFolder> = emptyList(),
        hidden: List<NovaApp> = emptyList(),
        edits: List<NovaEdit> = emptyList(),
    ) = importNova(NovaBackup(settings, items.toList(), folders, hidden, edits), installed, mainUser = 0, Settings())

    @Test
    fun `settings are taken over and unknown ones stay as they are`() {
        val result = import(
            settings = mapOf(
                "desktop_grid_cols" to "5", "desktop_grid_rows" to "6", "dock_grid_cols" to "4",
                "drawer_app_grid_cols" to "6", "workspace_screen_count" to "2",
                "desktop_cellspecs" to "1.1:false:13.0:1:true:sans-serif:true:false",
                "theme_icon_pack" to "Round:GO:com.example.round:false",
                "gesture_swipe_up" to "Notifications$${action}EXPAND_STATUS_BAR;end",
                "gesture_swipe_down" to "Lock$${action}SCREEN_LOCK;end",
            ),
        )
        val expected = Settings(
            columns = 5, rows = 6, dockIcons = 4, drawerColumns = 6, iconPack = "com.example.round",
            iconPercent = 110, homeLabels = false, swipeUp = Swipe(SwipeAction.NOTIFICATIONS),
        )
        assertEquals(expected, result.settings)
        assertEquals(2, result.layout.pages)
    }

    @Test
    fun `apps and half cell widgets keep their places`() {
        val result = import(
            item(1, NovaItem.DESKTOP, x = 2f, y = 5f, app = "com.mail/.Inbox"),
            item(2, NovaItem.DOCK_CONTAINER, x = 3f, app = "com.maps/.Map"),
            item(
                3, NovaItem.DESKTOP, x = 0.5f, y = 1f, width = 3f, height = 1.5f,
                type = NovaItem.WIDGET, widget = "com.clock/.Face",
            ),
        )
        val places = result.layout.items.associate { it.item to (it.page to it.area) }
        assertEquals(0 to CellArea(4, 10), places[AppItem("com.mail/com.mail.Inbox#0")])
        assertEquals(DOCK to CellArea(6, 0), places[AppItem("com.maps/com.maps.Map#0")])
        assertEquals(0 to CellArea(1, 2, 6, 3), places[WidgetItem("com.clock/com.clock.Face")])
    }

    @Test
    fun `a folder keeps its order, and opens its first app if Nova did`() {
        val result = import(
            item(1, NovaItem.DESKTOP, type = NovaItem.FOLDER, title = "Talk", swipeUp = "${action}FIRST_ITEM_IN_FOLDER;end"),
            item(2, 1, x = 1f, app = "com.mail/.Inbox"),
            item(3, 1, x = 0f, app = "com.maps/.Map"),
        )
        val folder = FolderItem("Talk", listOf("com.maps/com.maps.Map#0", "com.mail/com.mail.Inbox#0"), tapOpensFirst = true)
        assertEquals(folder, result.layout.items.single().item)
    }

    @Test
    fun `drawer folders follow their rank`() {
        val result = import(
            item(1, -203, app = "com.mail/.Inbox", rank = 2),
            item(2, -203, app = "com.maps/.Map", rank = 1),
            folders = listOf(NovaDrawerFolder(3, "Work"), NovaDrawerFolder(4, "Empty")),
        )
        val folder = result.layout.drawerFolders.single().item as FolderItem
        assertEquals("Work", folder.name)
        assertEquals(listOf("com.maps/com.maps.Map#0", "com.mail/com.mail.Inbox#0"), folder.appIds)
    }

    @Test
    fun `a renamed start screen is found, missing apps and shortcuts are reported`() {
        val result = import(
            item(1, NovaItem.DESKTOP, app = "com.chat/.Old"),
            item(2, NovaItem.DESKTOP, x = 1f, app = "com.gone/.Main", title = "Gone"),
            item(3, NovaItem.DESKTOP, x = 2f, type = 6),
        )
        assertEquals(AppItem("com.chat/com.chat.New#0"), result.layout.items.single().item)
        assertEquals(listOf("Gone"), result.missingApps)
        assertEquals(1, result.skippedShortcuts)
    }

    @Test
    fun `hidden apps, names and icons are taken over`() {
        val image = byteArrayOf(1, 2, 3)
        val mail = NovaApp("com.mail/com.mail.Inbox", -1)
        val result = import(
            hidden = listOf(mail, NovaApp("com.maps/com.maps.Other", -1)),
            edits = listOf(NovaEdit(mail, "Post", null), NovaEdit(NovaApp("com.maps/com.maps.Map", -1), null, image)),
        )
        assertEquals(AppEdit(name = "Post", hidden = true), result.settings.apps["com.mail/com.mail.Inbox#0"])
        val (file, bytes) = result.iconFiles.entries.single()
        assertEquals(AppEdit(icon = "file:$file"), result.settings.apps["com.maps/com.maps.Map#0"])
        assertEquals(image, bytes)
    }

    @Test
    fun `components are decoded`() {
        assertEquals("com.a/com.a.Main\$Alias", componentOf("#Intent;component=com.a/.Main%24Alias;end"))
        assertNull(componentOf("#Intent;action=x;end"))
    }
}
