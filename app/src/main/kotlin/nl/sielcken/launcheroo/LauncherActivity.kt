package nl.sielcken.launcheroo

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Picture
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.UserManager
import android.provider.MediaStore
import android.util.Log
import android.view.Menu
import android.view.View
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.apps.IconStyle
import nl.sielcken.launcheroo.apps.renderFolderIcon
import nl.sielcken.launcheroo.drag.DragLayer
import nl.sielcken.launcheroo.drag.HomeDrag
import nl.sielcken.launcheroo.drawer.DrawerSheet
import nl.sielcken.launcheroo.folder.FolderDrag
import nl.sielcken.launcheroo.folder.FolderOverlay
import nl.sielcken.launcheroo.home.AppIconView
import nl.sielcken.launcheroo.home.AppItem
import nl.sielcken.launcheroo.home.CellArea
import nl.sielcken.launcheroo.home.DRAWER
import nl.sielcken.launcheroo.home.DragSource
import nl.sielcken.launcheroo.home.DropTarget
import nl.sielcken.launcheroo.home.FolderItem
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.home.ItemLook
import nl.sielcken.launcheroo.home.PlacedItem
import nl.sielcken.launcheroo.home.UNITS_PER_CELL
import nl.sielcken.launcheroo.home.WidgetItem
import nl.sielcken.launcheroo.home.drop
import nl.sielcken.launcheroo.home.starterLayout
import nl.sielcken.launcheroo.nova.NovaImport
import nl.sielcken.launcheroo.nova.importNova
import nl.sielcken.launcheroo.nova.readNovaBackup
import nl.sielcken.launcheroo.search.SearchOverlay
import nl.sielcken.launcheroo.settings.Settings
import nl.sielcken.launcheroo.settings.SettingsImport
import nl.sielcken.launcheroo.settings.SettingsOverlay
import nl.sielcken.launcheroo.settings.SettingsPages
import nl.sielcken.launcheroo.settings.Swipe
import nl.sielcken.launcheroo.settings.SwipeAction
import nl.sielcken.launcheroo.widget.ResizeFrame
import nl.sielcken.launcheroo.widget.WidgetPicker
import nl.sielcken.launcheroo.widget.Widgets
import java.util.concurrent.ConcurrentHashMap

class LauncherActivity : ComponentActivity() {
    private val launcherApp get() = application as LauncherApp
    private val roleRequest = registerForActivityResult(StartActivityForResult()) {}
    private val widgetPermission = registerForActivityResult(StartActivityForResult()) {
        widgets.onBindResult(it.resultCode == RESULT_OK)
    }
    private val widgets: Widgets by lazy { Widgets(this, widgetPermission::launch) }
    private val novaFile = registerForActivityResult(OpenDocument()) { uri -> if (uri != null) importNovaFrom(uri) }
    private var resizeFrame: View? = null
    private var openMenu: PopupMenu? = null
    private lateinit var content: DragLayer
    private lateinit var home: HomeView
    private lateinit var icons: IconStore
    private lateinit var menuAnchor: View

    /** Installed apps by id. */
    private var apps: Map<String, App> = emptyMap()

    // These are created after home is on screen, so they do not slow down the first frame.
    private val drawer by lazy {
        DrawerSheet(
            this, launcherApp.apps.apps, launcherApp.history, icons, launcherApp.settings,
            launcherApp.layout,
            ::fadeHome, ::launchApp, ::pickUpApp, ::openDrawerFolder, ::openSearch, ::openSettings,
        ).also(content::addView)
    }
    private val search by lazy {
        SearchOverlay(
            this, launcherApp.apps.apps, launcherApp.history, icons, ::launchApp, ::pickUpApp, ::searchStore,
        ).also(content::addView)
    }
    private val folder by lazy {
        FolderOverlay(
            this, icons, ::launchApp, ::pickUpFromFolder,
            onEdited = { id, item -> launcherApp.updateLayout { it.replace(id, item) } },
        ).also(content::addView)
    }

    private val widgetPicker by lazy {
        WidgetPicker(this, { widgets.cellsOf(it, home.grids, cellWidth, cellHeight) }, ::addWidget)
            .also(content::addView)
    }
    private val settingsOverlay by lazy {
        val pages = SettingsPages(
            count = launcherApp.layout.filterNotNull().map { it.pages },
            onChange = { count -> launcherApp.updateLayout { it.withPages(count) } },
        )
        val novaImport = SettingsImport(
            canUndo = launcherApp.beforeImport.map { it.layout != null },
            onImport = { novaFile.launch(arrayOf("*/*")) },
            onUndo = launcherApp::undoImport,
        )
        SettingsOverlay(
            this, home, launcherApp.settings, launcherApp.apps.apps, pages, novaImport,
            launcherApp::updateSettings,
            onClosed = { launcherApp.updateLayout { it.fit(home.grids) } },
        ).also(content::addView)
    }
    private val cellWidth get() = home.pager.width.toFloat() / home.grids.page.columns
    private val cellHeight get() = home.pager.height.toFloat() / home.grids.page.rows

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        home = HomeView(this, Settings(), homeListener)
        icons = IconStore(applicationContext, IconStyle(home.iconSizePx, pack = null))
        menuAnchor = View(this)
        content = DragLayer(this).apply {
            addView(home)
            addView(menuAnchor, FrameLayout.LayoutParams(1, 1))
        }
        setContentView(content)

        // Home has nothing behind it, so Back only closes what is open or returns to the first page.
        onBackPressedDispatcher.addCallback(this) { if (!closeOverlays()) home.pager.goToPage(0) }

        lifecycleScope.launch {
            combine(
                launcherApp.apps.apps.filterNotNull(),
                launcherApp.layout.filterNotNull(),
                launcherApp.savedSettings.filterNotNull(),
                ::Triple,
            ).collectLatest { (installed, layout, settings) -> showHome(installed, layout, settings) }
        }
        if (savedInstanceState == null) {
            askToBecomeHome(intent)
            if (intent.action == Intent.ACTION_APPLICATION_PREFERENCES) content.post(::openSettings)
        }
    }

    private suspend fun showHome(installed: List<App>, saved: HomeLayout, settings: Settings) {
        apps = installed.associateBy { it.id }
        if (settings != home.settings) {
            home.change(settings)
            icons.style = IconStyle(home.iconSizePx, settings.iconPack)
            folderIcons.clear()
        }
        if (installed.isNotEmpty()) {
            if (!saved.ready) {
                val packages = installed.map { it.id to it.packageName }
                val starter = starterLayout(packages, everydayPackages(), home.grids, saved.pages)
                return launcherApp.updateLayout { if (it.ready) it else starter }
            }
            val cleaned = saved.keepOnly(apps.keys)
            if (cleaned != saved) return launcherApp.updateLayout { it.keepOnly(apps.keys) }
        }
        // While the grid is being changed, items that no longer fit only move in the preview.
        val layout = saved.fit(home.grids)
        home.show(layout.pages, withContext(Dispatchers.Default) { looksOf(layout) })
        val before = launcherApp.beforeImport.value.layout?.items.orEmpty() // An undo brings these back.
        widgets.deleteUnused((layout.items + before).mapNotNullTo(HashSet()) { (it.item as? WidgetItem)?.widgetId })
        WallpaperManager.getInstance(this)
            .setWallpaperOffsetSteps(1f / (layout.pages - 1).coerceAtLeast(1), 1f)
        drawer
        search
        folder
        settingsOverlay
        icons.prepare(installed)
    }

    private suspend fun looksOf(layout: HomeLayout): List<ItemLook> = coroutineScope {
        layout.items.filter { it.page != DRAWER }.map { placed -> async { lookOf(placed) } }.awaitAll().filterNotNull()
    }

    private suspend fun lookOf(placed: PlacedItem): ItemLook? = when (val item = placed.item) {
        is AppItem -> apps[item.appId]?.let { ItemLook(placed, icons.get(it), it.label) }
        is FolderItem -> {
            val inside = item.appIds.mapNotNull { apps[it] }
            val icon = if (item.tapOpensFirst) inside.firstOrNull()?.let { icons.get(it) }
            else folderIcons.getOrPut(inside.take(4).map { it.id to it.updatedAt }) {
                renderFolderIcon(home.iconSizePx, inside.take(4).map { icons.get(it) })
            }
            icon?.let { ItemLook(placed, it, item.name) }
        }
        is WidgetItem -> ItemLook(placed, icon = null, label = "")
    }

    /** Folder previews by what they show, so an unchanged folder keeps its picture. */
    private val folderIcons = ConcurrentHashMap<List<Pair<String, Long>>, Bitmap>()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_APPLICATION_PREFERENCES) {
            openSettings()
        } else if (!intent.hasCategory(Intent.CATEGORY_HOME)) {
            askToBecomeHome(intent)
        } else {
            var wasOpen = false
            while (closeOverlays()) wasOpen = true
            if (!wasOpen) home.pager.goToPage(0)
        }
    }

    override fun onStart() {
        super.onStart()
        widgets.start()
    }

    @Deprecated("Widget setup screens can only answer this way.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!widgets.onActivityResult(requestCode, resultCode)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onStop() {
        super.onStop()
        widgets.stop()
        search.close(animate = false)
        folder.close(animate = false)
        settingsOverlay.close()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && home.width > 0) moveWallpaper(home.pager.scrollX.toFloat() / home.width)
    }

    /** Closes the topmost panel. Returns false if nothing was open. */
    private fun closeOverlays(): Boolean = when {
        openMenu != null -> true.also {
            openMenu?.dismiss()
            openMenu = null
        }
        resizeFrame != null -> true.also { endResize() }
        settingsOverlay.isOpen -> true.also { settingsOverlay.back() }
        widgetPicker.isOpen -> true.also { widgetPicker.close() }
        folder.isOpen -> true.also { folder.close() }
        search.isOpen -> true.also { search.close() }
        drawer.isOpen -> true.also { drawer.close() }
        else -> false
    }

    private val homeListener = object : HomeView.Listener {
        override fun onPageScrolled(position: Float) = moveWallpaper(position)

        override fun onItemClick(item: PlacedItem, view: AppIconView) {
            when (val content = item.item) {
                is AppItem -> apps[content.appId]?.let { launchApp(it, view, view.iconBounds) }
                is FolderItem -> {
                    val first = content.appIds.firstNotNullOfOrNull { apps[it] }
                    if (content.tapOpensFirst && first != null) launchApp(first, view, view.iconBounds)
                    else openFolder(item.id)
                }
                is WidgetItem -> Unit
            }
        }

        override fun onItemLongClick(item: PlacedItem, view: View) =
            startDrag(DragSource.OnHome(item.id), (view as? AppIconView)?.icon ?: pictureOf(view), view)

        override fun onEmptyLongClick() = content.startSession(object : DragLayer.Session {
            override val image = null
            override fun onDragStart() = Unit
            override fun onDragMove(x: Float, y: Float) = Unit
            override fun onDrop(x: Float, y: Float) = Unit
            override fun onReleasedInPlace() = showHomeMenu()
            override fun onCancel() = Unit
        })

        override fun createWidgetView(item: PlacedItem, widget: WidgetItem): View =
            widgets.createView(this@LauncherActivity, widget) { setUpWidget(item.id, widget) }

        override fun onSwipeStart(item: PlacedItem?, view: View?, up: Boolean, onDock: Boolean): Boolean {
            if (up && (item?.item as? FolderItem)?.swipeOpens == true) {
                openFolder(item.id)
                return false
            }
            val settings = home.settings
            val swipe = if (!up) settings.swipeDown else if (onDock) settings.dockSwipeUp else settings.swipeUp
            return perform(swipe)
        }

        override fun onSwipeMove(dy: Float) = drawer.dragBy(dy)
        override fun onSwipeEnd(velocityY: Float) = drawer.endDrag(velocityY)
    }

    /** Returns true when the drawer now follows the finger. */
    private fun perform(swipe: Swipe): Boolean {
        when (swipe.action) {
            SwipeAction.NONE -> Unit
            SwipeAction.SEARCH -> openSearch()
            SwipeAction.NOTIFICATIONS -> openNotifications()
            SwipeAction.DRAWER -> drawer.startDrag()
            SwipeAction.APP -> apps[swipe.appId]?.let { launchApp(it, home, Rect(0, 0, home.width, home.height)) }
        }
        return swipe.action == SwipeAction.DRAWER
    }

    private val dragActions = object : HomeDrag.Actions {
        override val layout get() = launcherApp.layout.value ?: HomeLayout()

        override fun onDragStart(source: DragSource) {
            folder.close()
            search.close()
            drawer.close()
        }

        override fun onDropped(source: DragSource, target: DropTarget): Boolean {
            val name = getString(R.string.new_folder)
            val changed = layout.drop(source, target, name) != layout
            launcherApp.updateLayout { it.drop(source, target, name) }
            return changed
        }

        override fun onMenu(source: DragSource) = showMenu(source)

        override fun onPageNeeded() = launcherApp.updateLayout { current ->
            val lastIsUsed = current.items.any { it.page == current.pages - 1 }
            if (lastIsUsed) current.copy(pages = current.pages + 1) else current
        }
    }

    /** A copy of what a view looks like. Widgets may use images that only the GPU can draw. */
    private fun pictureOf(view: View): Bitmap {
        val picture = Picture()
        view.draw(picture.beginRecording(view.width, view.height))
        picture.endRecording()
        return Bitmap.createBitmap(picture)
    }

    private fun showHomeMenu() = showPopup {
        item(R.string.widgets) {
            widgetPicker.bringToFront()
            widgetPicker.open()
        }
        item(R.string.settings, ::openSettings)
        item(R.string.wallpaper) { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) }
    }

    private fun addWidget(info: AppWidgetProviderInfo) {
        widgetPicker.close()
        val (columns, rows) = widgets.cellsOf(info, home.grids, cellWidth, cellHeight)
        val width = columns * UNITS_PER_CELL
        val height = rows * UNITS_PER_CELL
        val startPage = home.pager.currentPage
        if (launcherApp.layout.value?.firstFree(width, height, startPage, home.grids) == null) {
            Toast.makeText(this, R.string.no_room, Toast.LENGTH_LONG).show()
            return
        }
        widgets.setUp(info) { widget ->
            launcherApp.updateLayout { layout ->
                val (page, area) = layout.firstFree(width, height, startPage, home.grids) ?: return@updateLayout layout
                layout.add(widget, page, area)
            }
        }
    }

    /** Sets up a widget that has a place on home but is not connected to its app yet. */
    private fun setUpWidget(id: Long, widget: WidgetItem) {
        val info = widgets.find(widget.provider) ?: return
        widgets.setUp(info) { ready -> launcherApp.updateLayout { it.replace(id, ready) } }
    }

    private fun importNovaFrom(file: Uri) {
        lifecycleScope.launch {
            val backup = withContext(Dispatchers.IO) { readNovaBackup(this@LauncherActivity, file) }
            if (backup == null) {
                Toast.makeText(this@LauncherActivity, R.string.not_a_backup, Toast.LENGTH_LONG).show()
                return@launch
            }
            val mainUser = getSystemService(UserManager::class.java).getSerialNumberForUser(Process.myUserHandle())
            val import = importNova(backup, apps.keys, mainUser, launcherApp.settings.value)
            AlertDialog.Builder(this@LauncherActivity)
                .setTitle(R.string.import_nova)
                .setMessage(describe(import))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.import_action) { _, _ ->
                    settingsOverlay.close()
                    launcherApp.applyImport(import.settings, import.layout)
                    setUpImportedWidgets(import.layout.items.filter { it.item is WidgetItem })
                }
                .show()
        }
    }

    private fun describe(import: NovaImport): String {
        val settings = import.settings
        val items = import.layout.items
        return listOfNotNull(
            getString(R.string.import_grid, settings.columns, settings.rows, import.layout.pages, settings.dockIcons),
            getString(
                R.string.import_items,
                items.count { it.item is AppItem },
                items.count { it.item is FolderItem && it.page != DRAWER },
                items.count { it.page == DRAWER },
            ),
            getString(R.string.import_widgets, items.count { it.item is WidgetItem }),
            import.missingApps.takeIf { it.isNotEmpty() }?.let { getString(R.string.import_missing, it.joinToString()) },
            import.skippedShortcuts.takeIf { it > 0 }?.let { getString(R.string.import_shortcuts, it) },
        ).joinToString("\n\n")
    }

    /** Android wants a yes for every widget, so they are set up one after the other. Cancelling stops this. */
    private fun setUpImportedWidgets(left: List<PlacedItem>) {
        val placed = left.firstOrNull() ?: return
        val info = widgets.find((placed.item as WidgetItem).provider) ?: return setUpImportedWidgets(left.drop(1))
        widgets.setUp(info) { ready ->
            launcherApp.updateLayout { it.replace(placed.id, ready) }
            home.post { setUpImportedWidgets(left.drop(1)) }
        }
    }

    private fun startResize(placed: PlacedItem) {
        val grid = home.gridOf(placed.page) ?: return
        val origin = home.boundsOf(home.pager)
        resizeFrame = ResizeFrame(
            this,
            placed.area,
            unitWidth = cellWidth / UNITS_PER_CELL,
            unitHeight = cellHeight / UNITS_PER_CELL,
            boundsOf = { area -> RectF(grid.boundsOf(area)).apply { offset(origin.left.toFloat(), origin.top.toFloat()) } },
            isAllowed = { launcherApp.layout.value?.isFree(placed.page, it, home.grids, placed.id) == true },
            onResize = { area -> launcherApp.updateLayout { it.place(placed.id, placed.page, area) } },
            onDone = ::endResize,
        ).also(content::addView)
    }

    private fun endResize() {
        resizeFrame?.let(content::removeView)
        resizeFrame = null
    }

    private fun startDrag(source: DragSource, image: Bitmap, origin: View?) =
        content.startSession(HomeDrag(content, home, source, image, origin, dragActions))

    private fun pickUpApp(app: App) {
        startDrag(DragSource.NewApp(app.id), icons.cached(app) ?: return, origin = null)
    }

    private fun pickUpFromFolder(folderId: Long, app: App) {
        // Apps leave a home folder when dragged out, but always stay in the drawer.
        val inDrawer = launcherApp.layout.value?.get(folderId)?.page == DRAWER
        val source = if (inDrawer) DragSource.NewApp(app.id) else DragSource.InFolder(folderId, app.id)
        val outside = HomeDrag(content, home, source, icons.cached(app) ?: return, origin = null, dragActions)
        content.startSession(FolderDrag(folder, app, outside))
    }

    private fun openFolder(id: Long) {
        val item = launcherApp.layout.value?.get(id)?.item as? FolderItem ?: return
        val view = home.viewOf(id) as? AppIconView ?: return
        val icon = Rect(view.iconBounds)
        val inHome = home.boundsOf(view)
        icon.offset(inHome.left, inHome.top)
        folder.bringToFront()
        folder.open(id, item, item.appIds.mapNotNull { apps[it] }, icon, home.boundsOf(home.pager))
    }

    /** Home moves up a little and disappears while the drawer comes up. */
    private fun fadeHome(progress: Float) {
        home.alpha = (1 - progress * 3).coerceAtLeast(0f)
        home.translationY = -progress * home.height * 0.1f
    }

    private fun openDrawerFolder(id: Long, icon: Rect) {
        val item = launcherApp.layout.value?.get(id)?.item as? FolderItem ?: return
        folder.bringToFront()
        folder.open(id, item, item.appIds.mapNotNull { apps[it] }, icon, home.boundsOf(home.pager))
    }

    /** The menu shown after a long press without dragging. */
    private fun showMenu(source: DragSource) {
        val placed = (source as? DragSource.OnHome)?.let { launcherApp.layout.value?.get(it.id) }
        val app = when (source) {
            is DragSource.OnHome -> (placed?.item as? AppItem)?.let { apps[it.appId] }
            is DragSource.NewApp -> apps[source.appId]
            is DragSource.InFolder -> apps[source.appId]
        }
        showPopup {
            if (placed?.item is WidgetItem) item(R.string.resize) { startResize(placed) }
            if (placed?.item is FolderItem) {
                item(R.string.edit_folder) {
                    openFolder(placed.id)
                    folder.edit()
                }
            }
            when (source) {
                is DragSource.OnHome -> item(R.string.remove) { launcherApp.updateLayout { it.remove(source.id) } }
                is DragSource.InFolder -> item(R.string.remove) {
                    folder.close()
                    launcherApp.updateLayout { it.removeFromFolder(source.folderId, source.appId) }
                }
                is DragSource.NewApp -> drawerFolderMenu(source.appId)
            }
            if (app != null) {
                item(R.string.app_info) {
                    getSystemService(LauncherApps::class.java)
                        .startAppDetailsActivity(app.info.componentName, app.info.user, null, null)
                }
                if (app.info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0) {
                    item(R.string.uninstall) {
                        startActivity(
                            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null))
                                .putExtra(Intent.EXTRA_USER, app.info.user),
                        )
                    }
                }
            }
        }
    }

    private fun MenuBuilder.drawerFolderMenu(appId: String) {
        val folders = launcherApp.layout.value?.drawerFolders.orEmpty()
        val current = folders.find { appId in (it.item as FolderItem).appIds }
        submenu(R.string.drawer_folder) {
            folders.filter { it != current }.forEach { placed ->
                item((placed.item as FolderItem).name) {
                    folder.close()
                    launcherApp.updateLayout { it.moveInDrawer(appId, placed.id) }
                }
            }
            item(R.string.new_drawer_folder) {
                folder.close()
                val name = getString(R.string.new_folder)
                launcherApp.updateLayout {
                    it.moveInDrawer(appId, null).add(FolderItem(name, listOf(appId)), DRAWER, CellArea(0, 0))
                }
            }
            if (current != null) {
                item(R.string.remove_from_folder) {
                    folder.close()
                    launcherApp.updateLayout { it.moveInDrawer(appId, null) }
                }
            }
        }
    }

    private inner class MenuBuilder(private val menu: Menu) {
        fun submenu(title: Int, build: MenuBuilder.() -> Unit) = MenuBuilder(menu.addSubMenu(title)).build()

        fun item(title: Int, action: () -> Unit) = item(getString(title), action)

        fun item(title: String, action: () -> Unit) {
            menu.add(title).setOnMenuItemClickListener {
                action()
                true
            }
        }
    }

    /** Shows a menu where the finger last touched the screen. */
    private fun showPopup(build: MenuBuilder.() -> Unit) {
        menuAnchor.x = content.touchX
        menuAnchor.y = content.touchY
        val popup = PopupMenu(this, menuAnchor)
        MenuBuilder(popup.menu).build()
        popup.setOnDismissListener { openMenu = null }
        openMenu = popup
        popup.show()
    }

    private fun openSettings() {
        drawer.close(animate = false)
        settingsOverlay.bringToFront()
        settingsOverlay.open()
    }

    private fun openSearch() {
        search.bringToFront()
        search.open()
    }

    /** Android has no public call for this; launchers use this one with the EXPAND_STATUS_BAR permission. */
    @SuppressLint("PrivateApi", "WrongConstant")
    private fun openNotifications() {
        try {
            Class.forName("android.app.StatusBarManager")
                .getMethod("expandNotificationsPanel")
                .invoke(getSystemService("statusbar"))
        } catch (e: ReflectiveOperationException) {
            Log.w(TAG, "This Android version does not let launchers open notifications", e)
        }
    }

    private fun searchStore(query: String) {
        val uri = Uri.Builder().scheme("market").authority("search").appendQueryParameter("q", query).build()
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No app store is installed", e)
        }
    }

    /** Opening Launcheroo from another launcher offers to make it the default. */
    private fun askToBecomeHome(intent: Intent) {
        if (!intent.hasCategory(Intent.CATEGORY_LAUNCHER)) return
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
            roleRequest.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
        }
    }

    /** The phone's own choices for calling, messaging, browsing and taking photos. */
    private fun everydayPackages(): List<String> = listOf(
        Intent(Intent.ACTION_DIAL),
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
        Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
    ).mapNotNull {
        packageManager.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }

    /** [icon] is the icon's place inside [view]; the app grows out of it. */
    private fun launchApp(app: App, view: View, icon: Rect) {
        val options = ActivityOptions.makeClipRevealAnimation(view, icon.left, icon.top, icon.width(), icon.height())
        val position = IntArray(2).also(view::getLocationOnScreen)
        val onScreen = Rect(icon).apply { offset(position[0], position[1]) }
        try {
            getSystemService(LauncherApps::class.java)
                .startMainActivity(app.info.componentName, app.info.user, onScreen, options.toBundle())
            launcherApp.recordLaunch(app)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "${app.id} was just removed", e)
        }
    }

    private fun moveWallpaper(page: Float) {
        val token = home.windowToken ?: return
        WallpaperManager.getInstance(this)
            .setWallpaperOffsets(token, page / (home.pager.childCount - 1).coerceAtLeast(1), 0.5f)
    }

    private companion object {
        const val TAG = "Launcheroo"
    }
}
