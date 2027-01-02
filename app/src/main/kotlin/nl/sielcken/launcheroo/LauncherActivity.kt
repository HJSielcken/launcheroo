package nl.sielcken.launcheroo

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.WallpaperColors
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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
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
import nl.sielcken.launcheroo.apps.AppEditor
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.apps.IconStyle
import nl.sielcken.launcheroo.apps.renderFolderIcon
import nl.sielcken.launcheroo.apps.shortcutsOf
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
import nl.sielcken.launcheroo.home.FEED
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
import nl.sielcken.launcheroo.overview.Overview
import nl.sielcken.launcheroo.search.SearchOverlay
import nl.sielcken.launcheroo.settings.Settings
import nl.sielcken.launcheroo.settings.SettingsImport
import nl.sielcken.launcheroo.settings.SettingsOverlay
import nl.sielcken.launcheroo.settings.SettingsPages
import nl.sielcken.launcheroo.settings.Swipe
import nl.sielcken.launcheroo.settings.SwipeAction
import nl.sielcken.launcheroo.ui.MenuItem
import nl.sielcken.launcheroo.ui.PopupMenuView
import nl.sielcken.launcheroo.ui.Scrim
import nl.sielcken.launcheroo.ui.UndoBar
import nl.sielcken.launcheroo.widget.Edge
import nl.sielcken.launcheroo.widget.ResizeFrame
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

    /** Can still be put back. */
    private var removed: PlacedItem? = null
    private lateinit var content: DragLayer
    private lateinit var home: HomeView
    private lateinit var icons: IconStore
    private lateinit var scrim: Scrim

    /** Installed apps by id. */
    private var apps: Map<String, App> = emptyMap()

    // These are created after home is on screen, so they do not slow down the first frame.
    private val drawer by lazy {
        DrawerSheet(
            this, launcherApp.shownApps, launcherApp.history, icons, launcherApp.settings,
            launcherApp.layout,
            ::fadeHome, ::launchApp, ::pickUpApp, ::openDrawerFolder, ::openSearch, ::openSettings,
        ).also(content::addView)
    }
    private val search by lazy {
        SearchOverlay(
            this, launcherApp.shownApps, launcherApp.history, launcherApp.layout, icons,
            ::launchApp, launcherApp::recordPick, ::pickUpApp, if (hasStore()) ::searchStore else null,
            onDim = { scrim.dim("search", it * PANEL_DIM) },
        ).also(content::addView)
    }
    private val folder by lazy {
        FolderOverlay(
            this, icons, ::launchApp, ::pickUpFromFolder,
            onEdited = { id, item -> launcherApp.updateLayout { it.replace(id, item) } },
            onDim = { scrim.dim("folder", it * PANEL_DIM) },
        ).also(content::addView)
    }

    private val editor by lazy {
        AppEditor(this, icons) { id, name, icon ->
            launcherApp.updateSettings { now -> now.edit(id) { it.copy(name = name, icon = icon) } }
        }.also(content::addView)
    }

    private val menu by lazy { PopupMenuView(this).also(content::addView) }

    private val undoBar by lazy {
        UndoBar(this).also { bar ->
            val margin = home.dock.height + home.paddingBottom + (16 * resources.displayMetrics.density).toInt()
            val place = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            content.addView(bar, place.apply { bottomMargin = margin })
        }
    }

    private val overview: Overview by lazy {
        Overview(
            this, home, { widgets.cellsOf(it, home.grids, cellWidth, cellHeight) },
            onProgress = { updateBars(overWallpaper = it < 0.5f) },
            ::addWidget, ::openWallpapers, ::openSettings,
        ).also(content::addView)
    }
    private val settingsOverlay: SettingsOverlay by lazy {
        val pages = SettingsPages(
            layout = launcherApp.layout.filterNotNull(),
            onAdd = { launcherApp.updateLayout { it.withPages(it.pages + 1) } },
            onRemove = { launcherApp.updateLayout { it.removePage() } },
        )
        val novaImport = SettingsImport(
            canUndo = launcherApp.beforeImport.map { it.layout != null },
            onImport = { novaFile.launch(arrayOf("*/*")) },
            onUndo = {
                settingsOverlay.close()
                launcherApp.undoImport()
            },
        )
        SettingsOverlay(
            this, home, launcherApp.settings, launcherApp.shownApps, pages, novaImport,
            launcherApp::updateSettings,
            onClosed = { launcherApp.updateLayout { it.fit(home.grids) } },
        ).also(content::addView)
    }
    private val cellWidth get() = home.pager.width.toFloat() / home.grids.page.columns
    private val cellHeight get() = home.pager.height.toFloat() / home.grids.page.rows

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        home = HomeView(this, Settings(), homeListener).apply { id = R.id.home }
        icons = IconStore(applicationContext, IconStyle(home.iconSizePx, pack = null))
        scrim = Scrim(this, blocksTouch = { drawer.isOpen })
        content = DragLayer(this).apply {
            addView(home)
            addView(scrim)
        }
        setContentView(content)

        // Home has nothing behind it, so Back only closes what is open or returns to the first page.
        onBackPressedDispatcher.addCallback(this) { if (!closeOverlays()) home.pager.goToPage(0) }

        lifecycleScope.launch {
            combine(
                launcherApp.shownApps.filterNotNull(),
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
        // Edited apps do not change the grid.
        val look = settings.copy(apps = emptyMap())
        if (look != home.settings) {
            home.change(look)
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
        val looks = withContext(Dispatchers.Default) { looksOf(layout) }
        if (!feedShown) {
            // The feed is not on screen at the start, so the first frame does not wait for its widgets.
            home.show(layout.pages, looks.filter { it.placed.page != FEED })
            awaitFrame()
            feedShown = true
        }
        home.show(layout.pages, looks)
        pageToReveal?.takeIf { it < layout.pages }?.let {
            pageToReveal = null
            home.pager.goToPage(it)
        }
        // An undo brings these back.
        val before = launcherApp.beforeImport.value.layout?.items.orEmpty() + listOfNotNull(removed)
        widgets.deleteUnused((layout.items + before).mapNotNullTo(HashSet()) { (it.item as? WidgetItem)?.widgetId })
        WallpaperManager.getInstance(this)
            .setWallpaperOffsetSteps(1f / (layout.pages - 1).coerceAtLeast(1), 1f)
        // One per frame, so the first touches are answered in between.
        if (!panelsReady) {
            listOf({ drawer }, { search }, { folder }, { settingsOverlay }, { overview }, { menu }).forEach {
                awaitFrame()
                it()
            }
            panelsReady = true
        }
        if (!watchesWallpaper) {
            watchesWallpaper = true
            val wallpaper = WallpaperManager.getInstance(this)
            wallpaper.addOnColorsChangedListener(wallpaperColors, home.handler)
            useWallpaperColors(withContext(Dispatchers.IO) { wallpaper.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) })
        }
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
            else folderIcons.getOrPut(inside.take(4).map { it.id to it.iconVersion }) {
                renderFolderIcon(home.iconSizePx, inside.take(4).map { icons.get(it) })
            }
            icon?.let { ItemLook(placed, it, item.name) }
        }
        is WidgetItem -> ItemLook(placed, icon = null, label = "")
    }

    /** Folder previews by what they show, so an unchanged folder keeps its picture. */
    private val folderIcons = ConcurrentHashMap<List<Pair<String, Any>>, Bitmap>()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_APPLICATION_PREFERENCES) {
            openSettings()
        } else if (!intent.hasCategory(Intent.CATEGORY_HOME)) {
            askToBecomeHome(intent)
        } else {
            var wasOpen = false
            while (closeOverlays()) wasOpen = true
            // Coming back from an app shows the page it was opened from.
            if (!wasOpen && !comingBack) home.pager.goToPage(0)
        }
    }

    /** From when another app covers home until home can be used again. */
    private var comingBack = false

    override fun onResume() {
        super.onResume()
        comingBack = false
    }

    override fun onStart() {
        super.onStart()
        widgets.start()
    }

    @Deprecated("Widget setup screens can only answer this way.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!widgets.onActivityResult(requestCode, resultCode)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onDestroy() {
        super.onDestroy()
        WallpaperManager.getInstance(this).removeOnColorsChangedListener(wallpaperColors)
    }

    override fun onStop() {
        super.onStop()
        comingBack = true
        widgets.stop()
        search.close(animate = false)
        folder.close(animate = false)
        overview.close(animate = false)
        drawer.close(animate = false)
        settingsOverlay.close(animate = false)
        closeMenu()
        editor.close()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && home.width > 0) moveWallpaper(home.pager.scrollX.toFloat() / home.width)
    }

    /** Closes the topmost panel. Returns false if nothing was open. */
    private fun closeOverlays(): Boolean = when {
        menu.isOpen -> true.also { menu.close() }
        editor.isOpen -> true.also { editor.close() }
        resizeFrame != null -> true.also { endResize() }
        settingsOverlay.isOpen -> true.also { settingsOverlay.back() }
        overview.isOpen -> true.also { overview.back() }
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

        override fun onItemLongClick(item: PlacedItem, view: View) {
            val icon = view as? AppIconView
            val place = content.placeOf(view, icon?.iconBounds ?: Rect(0, 0, view.width, view.height))
            content.startSession(
                HomeDrag(content, home, DragSource.OnHome(item.id), icon?.icon ?: pictureOf(view), place, view, dragActions),
            )
        }

        override fun onEmptyLongClick() = content.startSession(object : DragLayer.Session {
            override val image = null
            override val from = null
            override fun onHold() = showHomeMenu()
            override fun onDragStart() = Unit
            override fun onDragMove(x: Float, y: Float) = Unit
            override fun onDrop(x: Float, y: Float) = null
            override fun onLanded(done: () -> Unit) = done()
            override fun onCancel() = Unit
        })

        override fun onAddWidget() = openWidgetPicker()

        override fun createWidgetView(item: PlacedItem, widget: WidgetItem): View =
            widgets.createView(this@LauncherActivity, widget) { setUpWidget(item.id, widget) }

        override fun onSwipeStart(item: PlacedItem?, view: View?, up: Boolean, onDock: Boolean): Boolean {
            if (overview.isOpen) return true // The sheet follows the finger.
            if (up && (item?.item as? FolderItem)?.swipeOpens == true) {
                openFolder(item.id)
                return false
            }
            val settings = home.settings
            val swipe = if (!up) settings.swipeDown else if (onDock) settings.dockSwipeUp else settings.swipeUp
            return perform(swipe)
        }

        override fun onSwipeMove(dy: Float) = if (overview.isOpen) overview.dragBy(dy) else drawer.dragBy(dy)
        override fun onSwipeEnd(velocityY: Float) =
            if (overview.isOpen) overview.endDrag(velocityY) else drawer.endDrag(velocityY)

        override fun onPinch(scale: Float) {
            if (!overview.isOpen) overview.bringToFront()
            overview.pinch(scale)
        }

        override fun onPinchEnd() = overview.endPinch()
        override fun onOverviewTap() = overview.close()
        override fun onAddPage() = addPage()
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
            closeMenu()
            folder.close()
            search.close()
            drawer.close()
        }

        override fun onDropped(source: DragSource, target: DropTarget): Boolean {
            val name = getString(R.string.new_folder)
            val changed = layout.drop(source, target, name) != layout
            if (changed) launcherApp.updateLayout { it.drop(source, target, name) }
            return changed
        }

        override fun onMenu(source: DragSource, place: RectF?) = showMenu(source, place)

        override fun onPageNeeded(): Boolean {
            fun HomeLayout.lastIsUsed() = items.any { it.page == pages - 1 }
            launcherApp.updateLayout { if (it.lastIsUsed()) it.copy(pages = it.pages + 1) else it }
            // The new page can be saved already, but not on screen yet.
            return layout.lastIsUsed() || layout.pages > home.pager.pageCount
        }
    }

    /** A copy of what a view looks like. Widgets may use images that only the GPU can draw. */
    private fun pictureOf(view: View): Bitmap {
        val picture = Picture()
        view.draw(picture.beginRecording(view.width, view.height))
        picture.endRecording()
        return Bitmap.createBitmap(picture)
    }

    private fun showHomeMenu() = showPopup(aroundFinger()) { homeMenu() }

    private fun MenuBuilder.homeMenu() {
        item(R.string.action_drawer) { drawer.open() }
        item(R.string.widgets, ::openWidgetPicker)
        item(R.string.add_page, ::addPage)
        item(R.string.settings, ::openSettings)
        item(R.string.wallpaper, ::openWallpapers)
    }

    private fun openWidgetPicker() = openOverview(withWidgets = true)

    private fun openOverview(withWidgets: Boolean = false) {
        overview.bringToFront()
        overview.open(up = withWidgets)
    }

    private fun openWallpapers() {
        overview.close()
        startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
    }

    private fun addToHome(appId: String) {
        val startPage = home.pager.currentPage.coerceAtLeast(0)
        folder.close()
        search.close()
        drawer.close()
        addAndReveal { it.addWhereFree(AppItem(appId), UNITS_PER_CELL, UNITS_PER_CELL, startPage, home.grids) }
    }

    private fun addPage() = launcherApp.updateLayout { layout ->
        pageToReveal = layout.pages
        layout.copy(pages = layout.pages + 1)
    }

    /** Adds one item to home and goes to the page where it landed. */
    private fun addAndReveal(add: (HomeLayout) -> HomeLayout) = launcherApp.updateLayout { layout ->
        add(layout).also { if (it != layout) pageToReveal = it.items.last().page }
    }

    /** Waits until the page exists. Written while the layout is saved, on another thread. */
    @Volatile
    private var pageToReveal: Int? = null

    private fun addWidget(info: AppWidgetProviderInfo) {
        overview.close()
        val (columns, rows) = widgets.cellsOf(info, home.grids, cellWidth, cellHeight)
        val width = columns * UNITS_PER_CELL
        val height = rows * UNITS_PER_CELL
        if (home.pager.showsFeed) {
            return widgets.setUp(info) { widget ->
                home.revealInFeed = true
                launcherApp.updateLayout { it.addToFeed(widget, width, height, home.grids) }
            }
        }
        val startPage = home.pager.currentPage
        widgets.setUp(info) { widget ->
            addAndReveal { it.addWhereFree(widget, width, height, startPage, home.grids) }
        }
    }

    /** Sets up a widget that has a place on home but is not connected to its app yet. */
    private fun setUpWidget(id: Long, widget: WidgetItem) {
        val info = widgets.find(widget.provider)
            ?: return Toast.makeText(this, R.string.not_installed, Toast.LENGTH_SHORT).show()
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
            AlertDialog.Builder(this@LauncherActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.import_nova)
                .setMessage(describe(import))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.import_action) { _, _ ->
                    settingsOverlay.close()
                    launcherApp.applyImport(import.settings, import.layout, import.iconFiles)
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
            settings.apps.values.takeIf { it.isNotEmpty() }?.let { edits ->
                getString(
                    R.string.import_edits,
                    edits.count { it.hidden },
                    edits.count { it.name != null || it.icon != null },
                )
            },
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
        val inFeed = placed.page == FEED
        if (inFeed) {
            home.viewOf(placed.id)?.let(home.feed::startResize)
            home.feed.setOnScrollChangeListener { _, _, _, _, _ -> resizeFrame?.invalidate() }
        }
        resizeFrame = ResizeFrame(
            this,
            placed.area,
            unitWidth = cellWidth / UNITS_PER_CELL,
            unitHeight = cellHeight / UNITS_PER_CELL,
            boundsOf = { area -> RectF(home.boundsOf(placed.page, area)) },
            // In the feed a widget always rests on the one above it.
            edges = if (inFeed) Edge.entries - Edge.TOP else Edge.entries,
            bottomLimit = if (inFeed) home.dock.top.toFloat() else Float.MAX_VALUE,
            resultOf = { area ->
                val layout = launcherApp.layout.value
                if (inFeed) {
                    layout?.takeIf { area.x >= 0 && area.x + area.width <= home.grids.page.unitsX }
                        ?.place(placed.id, FEED, area)?.get(placed.id)?.area
                } else {
                    area.takeIf { layout?.isFree(placed.page, it, home.grids, placed.id) == true }
                }
            },
            onResize = { area -> launcherApp.updateLayout { it.place(placed.id, placed.page, area) } },
            onDone = ::endResize,
        ).also(content::addView)
    }

    private fun endResize() {
        resizeFrame?.let(content::removeView)
        resizeFrame = null
        home.feed.setOnScrollChangeListener(null)
        home.feed.endResize()
    }

    private fun pickUp(source: DragSource, app: App, view: View, icon: Rect): HomeDrag? {
        val image = icons.cached(app) ?: return null
        return HomeDrag(content, home, source, image, content.placeOf(view, icon), origin = null, dragActions)
    }

    private fun pickUpApp(app: App, view: View, icon: Rect) {
        content.startSession(pickUp(DragSource.NewApp(app.id), app, view, icon) ?: return)
    }

    private fun pickUpFromFolder(folderId: Long, app: App, view: View, icon: Rect) {
        // Apps leave a home folder when dragged out, but always stay in the drawer.
        val inDrawer = launcherApp.layout.value?.get(folderId)?.page == DRAWER
        val source = if (inDrawer) DragSource.NewApp(app.id) else DragSource.InFolder(folderId, app.id)
        val outside = pickUp(source, app, view, icon) ?: return
        content.startSession(FolderDrag(folder, app, outside, ::closeMenu))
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

    private var wallpaperIsLight = false
    private val wallpaperColors = WallpaperManager.OnColorsChangedListener { colors, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) useWallpaperColors(colors)
    }

    private fun useWallpaperColors(colors: WallpaperColors?) {
        wallpaperIsLight = (colors?.colorHints ?: 0) and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        updateBars(overWallpaper = !drawer.isOpen && !overview.isOpen)
    }

    /** Dark status icons on a light wallpaper, light ones everywhere else. */
    private fun updateBars(overWallpaper: Boolean) {
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        val wanted = if (overWallpaper && wallpaperIsLight) mask else 0
        if (wanted == shownBars) return
        shownBars = wanted
        window.insetsController?.setSystemBarsAppearance(wanted, mask)
    }

    private var shownBars = 0
    private var watchesWallpaper = false
    private var feedShown = false
    private var panelsReady = false

    /** Home moves up a little and disappears while the drawer comes up. */
    private fun fadeHome(progress: Float) {
        home.alpha = (1 - progress / 0.45f).coerceAtLeast(0f)
        scrim.dim("drawer", progress * DRAWER_DIM)
        home.translationY = -progress * home.height * 0.1f
        updateBars(overWallpaper = progress < 0.5f)
    }

    private fun openDrawerFolder(id: Long, icon: Rect) {
        val item = launcherApp.layout.value?.get(id)?.item as? FolderItem ?: return
        folder.bringToFront()
        folder.open(id, item, item.appIds.mapNotNull { apps[it] }, icon, home.boundsOf(home.pager), overDrawer = true)
    }

    private var menuLoading: Job? = null

    private fun closeMenu() {
        menuLoading?.cancel()
        menu.close()
    }

    /** The menu of a long press. Dragging closes it. */
    private fun showMenu(source: DragSource, place: RectF?) {
        val placed = (source as? DragSource.OnHome)?.let { launcherApp.layout.value?.get(it.id) }
        val app = when (source) {
            is DragSource.OnHome -> (placed?.item as? AppItem)?.let { apps[it.appId] }
            is DragSource.NewApp -> apps[source.appId]
            is DragSource.InFolder -> apps[source.appId]
        }
        // A widget can fill the whole page, which leaves no room for a menu next to it.
        val area = place?.takeIf { placed?.item !is WidgetItem }?.let { Rect().apply(it::roundOut) } ?: aroundFinger()
        menuLoading?.cancel()
        menuLoading = lifecycleScope.launch {
            val shortcuts = app?.let { withContext(Dispatchers.IO) { shortcutItems(it) } }.orEmpty()
            showPopup(area) { itemMenu(source, placed, app, shortcuts) }
        }
    }

    private fun MenuBuilder.itemMenu(source: DragSource, placed: PlacedItem?, app: App?, shortcuts: List<MenuItem>) {
        add(shortcuts)
        startGroup()
        if (placed?.item is WidgetItem) item(R.string.resize) { startResize(placed) }
        if (placed?.item is FolderItem) {
            item(R.string.edit_folder) {
                openFolder(placed.id)
                folder.edit()
            }
        }
        if (app != null) {
            item(R.string.edit_folder) {
                folder.close()
                editor.open(app)
            }
        }
        when (source) {
            is DragSource.OnHome -> item(R.string.remove) { placed?.let(::removeWithUndo) }
            is DragSource.InFolder -> item(R.string.remove) {
                folder.close()
                launcherApp.updateLayout { it.removeFromFolder(source.folderId, source.appId) }
            }
            is DragSource.NewApp -> {
                item(R.string.add_to_home) { addToHome(source.appId) }
                if (app?.edit?.hidden == true) {
                    item(R.string.show_app) { setHidden(source.appId, false) }
                } else {
                    drawerFolderMenu(source.appId)
                    item(R.string.hide_app) { hideWithUndo(source.appId) }
                }
            }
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
        // A full page has no empty spot to press for this menu.
        if (placed != null) {
            startGroup()
            submenu(R.string.home_menu) { homeMenu() }
        }
    }

    private fun setHidden(appId: String, hidden: Boolean) =
        launcherApp.updateSettings { now -> now.edit(appId) { it.copy(hidden = hidden) } }

    /** Also takes the app out of its drawer folder, because a folder shows everything in it. */
    private fun hideWithUndo(appId: String) {
        val inFolder = launcherApp.layout.value?.drawerFolders?.find { appId in (it.item as FolderItem).appIds }
        folder.close()
        undoBar.show(
            getString(R.string.spoken_hidden, apps[appId]?.label.orEmpty()),
            onUndo = {
                setHidden(appId, false)
                if (inFolder != null) launcherApp.updateLayout { now ->
                    if (now[inFolder.id] == null) now.restore(inFolder, home.grids) else now.replace(inFolder.id, inFolder.item)
                }
            },
            onExpired = {},
        )
        launcherApp.updateLayout { it.moveInDrawer(appId, null) }
        setHidden(appId, true)
    }

    private fun removeWithUndo(item: PlacedItem) {
        val name = when (val content = item.item) {
            is AppItem -> apps[content.appId]?.label
            is FolderItem -> content.name
            is WidgetItem -> widgets.find(content.provider)?.loadLabel(packageManager)
        }
        val feed = launcherApp.layout.value?.feed.orEmpty()
        undoBar.show(
            getString(R.string.spoken_removed, name.orEmpty()),
            onUndo = { launcherApp.updateLayout { it.restore(item, home.grids, if (item.page == FEED) feed else emptyList()) } },
            onExpired = { removed = null },
        )
        removed = item
        launcherApp.updateLayout { it.remove(item.id) }
    }

    private fun shortcutItems(app: App): List<MenuItem> {
        val launcherApps = getSystemService(LauncherApps::class.java)
        val iconSize = (24 * resources.displayMetrics.density).toInt()
        return shortcutsOf(app, launcherApps).mapNotNull { shortcut ->
            val icon = launcherApps.getShortcutIconDrawable(shortcut, resources.displayMetrics.densityDpi)
            val name = (shortcut.shortLabel ?: shortcut.longLabel ?: return@mapNotNull null).toString()
            MenuItem(name, icon?.toBitmap(iconSize, iconSize)?.toDrawable(resources), startsGroup = false) {
                try {
                    launcherApps.startShortcut(shortcut, null, null)
                    launcherApp.recordLaunch(app)
                } catch (e: ActivityNotFoundException) {
                    Log.w(TAG, "The shortcut no longer exists", e)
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

    private inner class MenuBuilder(private val area: Rect) {
        val items = ArrayList<MenuItem>()
        private var startsGroup = false

        /** Draws a line before the next item. */
        fun startGroup() {
            startsGroup = true
        }

        fun add(ready: List<MenuItem>) {
            items += ready
        }

        /** Takes the place of this menu. */
        fun submenu(title: Int, build: MenuBuilder.() -> Unit) = item(title) { showPopup(area, build) }

        fun item(title: Int, action: () -> Unit) = item(getString(title), action)

        fun item(title: String, action: () -> Unit) {
            items += MenuItem(title, icon = null, startsGroup, action)
            startsGroup = false
        }
    }

    /** As high as an icon, so a menu below it does not cover what was pressed. */
    private fun aroundFinger(): Rect {
        val x = content.touchX.toInt()
        val y = content.touchY.toInt()
        return Rect(x, y - home.iconSizePx / 2, x + 1, y + home.iconSizePx / 2)
    }

    /** Shows a menu below [area], or above it when there is no room. */
    private fun showPopup(area: Rect, build: MenuBuilder.() -> Unit) =
        menu.open(area, MenuBuilder(area).apply(build).items)

    private fun openSettings() {
        drawer.close()
        overview.close(animate = false)
        settingsOverlay.bringToFront()
        settingsOverlay.open()
    }

    private fun openSearch() {
        search.bringToFront()
        search.open(covering = drawer.isOpen)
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

    private fun storeIntent(query: String): Intent {
        val uri = Uri.Builder().scheme("market").authority("search").appendQueryParameter("q", query).build()
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Other stores can answer too. Going straight to the Play Store avoids a question.
        val play = Intent(intent).setPackage(PLAY_STORE)
        return if (play.resolveActivity(packageManager) != null) play else intent
    }

    private fun hasStore() = storeIntent("").resolveActivity(packageManager) != null

    private fun searchStore(query: String) {
        // Without a text, open the store itself instead of an empty search.
        val front = if (query.isBlank()) packageManager.getLaunchIntentForPackage(PLAY_STORE) else null
        try {
            startActivity(front ?: storeIntent(query))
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
            .setWallpaperOffsets(token, (page / (home.pager.pageCount - 1).coerceAtLeast(1)).coerceIn(0f, 1f), 0.5f)
    }

    private companion object {
        const val TAG = "Launcheroo"
        const val DRAWER_DIM = 0.5f
        const val PANEL_DIM = 0.3f
        const val PLAY_STORE = "com.android.vending"
    }
}
