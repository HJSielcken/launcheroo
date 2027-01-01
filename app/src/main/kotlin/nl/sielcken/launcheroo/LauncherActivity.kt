package nl.sielcken.launcheroo

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.PopupMenu
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconRenderer
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.apps.renderFolderIcon
import nl.sielcken.launcheroo.drag.DragLayer
import nl.sielcken.launcheroo.drag.HomeDrag
import nl.sielcken.launcheroo.drawer.DrawerSheet
import nl.sielcken.launcheroo.folder.FolderDrag
import nl.sielcken.launcheroo.folder.FolderOverlay
import nl.sielcken.launcheroo.home.AppIconView
import nl.sielcken.launcheroo.home.AppItem
import nl.sielcken.launcheroo.home.DragSource
import nl.sielcken.launcheroo.home.DropTarget
import nl.sielcken.launcheroo.home.FolderItem
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.home.HomeSettings
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.home.ItemLook
import nl.sielcken.launcheroo.home.PlacedItem
import nl.sielcken.launcheroo.home.SwipeAction
import nl.sielcken.launcheroo.home.drop
import nl.sielcken.launcheroo.home.starterLayout
import nl.sielcken.launcheroo.search.SearchOverlay
import java.util.concurrent.ConcurrentHashMap

class LauncherActivity : ComponentActivity() {
    private val settings = HomeSettings()
    private val launcherApp get() = application as LauncherApp
    private val roleRequest = registerForActivityResult(StartActivityForResult()) {}
    private lateinit var content: DragLayer
    private lateinit var home: HomeView
    private lateinit var icons: IconStore
    private lateinit var menuAnchor: View

    /** Installed apps by id. */
    private var apps: Map<String, App> = emptyMap()

    // These are created after home is on screen, so they do not slow down the first frame.
    private val iconSize by lazy { (home.iconSizePx / resources.displayMetrics.density).dp }
    private val drawer by lazy {
        DrawerSheet(
            this, launcherApp.apps.apps, launcherApp.history, icons, iconSize, ::launchApp, ::pickUpApp, ::openSearch,
        ).also(content::addView)
    }
    private val search by lazy {
        SearchOverlay(
            this, launcherApp.apps.apps, launcherApp.history, icons, iconSize, ::launchApp, ::pickUpApp, ::searchStore,
        ).also(content::addView)
    }
    private val folder by lazy {
        FolderOverlay(
            this, icons, iconSize, ::launchApp, ::pickUpFromFolder,
            onEdited = { id, item -> launcherApp.updateLayout { it.replace(id, item) } },
        ).also(content::addView)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        home = HomeView(this, settings, homeListener)
        icons = IconStore(IconRenderer(home.iconSizePx, resources.displayMetrics.densityDpi))
        menuAnchor = View(this)
        content = DragLayer(this).apply {
            addView(home)
            addView(menuAnchor, FrameLayout.LayoutParams(1, 1))
        }
        setContentView(content)

        // Home has nothing behind it, so Back only closes what is open or returns to the first page.
        onBackPressedDispatcher.addCallback(this) { if (!closeOverlays()) home.pager.goToPage(0) }

        lifecycleScope.launch {
            combine(launcherApp.apps.apps.filterNotNull(), launcherApp.layout.filterNotNull(), ::Pair)
                .collectLatest { (installed, layout) -> showHome(installed, layout) }
        }
        if (savedInstanceState == null) askToBecomeHome(intent)
    }

    private suspend fun showHome(installed: List<App>, layout: HomeLayout) {
        apps = installed.associateBy { it.id }
        if (installed.isNotEmpty()) {
            if (!layout.ready) {
                val packages = installed.map { it.id to it.packageName }
                val starter = starterLayout(packages, everydayPackages(), home.grids, layout.pages)
                return launcherApp.updateLayout { if (it.ready) it else starter }
            }
            val cleaned = layout.keepOnly(apps.keys)
            if (cleaned != layout) return launcherApp.updateLayout { it.keepOnly(apps.keys) }
        }
        home.show(layout.pages, withContext(Dispatchers.Default) { looksOf(layout) })
        WallpaperManager.getInstance(this)
            .setWallpaperOffsetSteps(1f / (layout.pages - 1).coerceAtLeast(1), 1f)
        drawer
        search
        folder
        icons.prepare(installed)
    }

    private suspend fun looksOf(layout: HomeLayout): List<ItemLook> = coroutineScope {
        layout.items.map { placed -> async { lookOf(placed) } }.awaitAll().filterNotNull()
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
    }

    /** Folder previews by what they show, so an unchanged folder keeps its picture. */
    private val folderIcons = ConcurrentHashMap<List<Pair<String, Long>>, Bitmap>()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!intent.hasCategory(Intent.CATEGORY_HOME)) {
            askToBecomeHome(intent)
        } else if (!closeOverlays()) {
            home.pager.goToPage(0)
        }
    }

    override fun onStop() {
        super.onStop()
        search.close(animate = false)
        folder.close(animate = false)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && home.width > 0) moveWallpaper(home.pager.scrollX.toFloat() / home.width)
    }

    /** Closes the topmost panel. Returns false if nothing was open. */
    private fun closeOverlays(): Boolean = when {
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
            }
        }

        override fun onItemLongClick(item: PlacedItem, view: AppIconView) =
            startDrag(DragSource.OnHome(item.id), view.icon, view)

        override fun onSwipeStart(item: PlacedItem?, view: View?, up: Boolean, onDock: Boolean): Boolean {
            if (up && (item?.item as? FolderItem)?.swipeOpens == true) {
                openFolder(item.id)
                return false
            }
            val action = if (!up) settings.swipeDown else if (onDock) settings.dockSwipeUp else settings.swipeUp
            when (action) {
                SwipeAction.NONE -> Unit
                SwipeAction.SEARCH -> openSearch()
                SwipeAction.NOTIFICATIONS -> openNotifications()
                SwipeAction.DRAWER -> drawer.startDrag()
            }
            return action == SwipeAction.DRAWER
        }

        override fun onSwipeMove(dy: Float) = drawer.dragBy(dy)
        override fun onSwipeEnd(velocityY: Float) = drawer.endDrag(velocityY)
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

    private fun startDrag(source: DragSource, image: Bitmap, origin: View?) =
        content.startSession(HomeDrag(content, home, source, image, origin, dragActions))

    private fun pickUpApp(app: App) {
        startDrag(DragSource.NewApp(app.id), icons.cached(app) ?: return, origin = null)
    }

    private fun pickUpFromFolder(folderId: Long, app: App) {
        val source = DragSource.InFolder(folderId, app.id)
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

    /** The menu shown after a long press without dragging. */
    private fun showMenu(source: DragSource) {
        val placed = (source as? DragSource.OnHome)?.let { launcherApp.layout.value?.get(it.id) }
        val app = when (source) {
            is DragSource.OnHome -> (placed?.item as? AppItem)?.let { apps[it.appId] }
            is DragSource.NewApp -> apps[source.appId]
            is DragSource.InFolder -> apps[source.appId]
        }
        menuAnchor.x = content.touchX
        menuAnchor.y = content.touchY
        menuAnchor.bringToFront()
        PopupMenu(this, menuAnchor).run {
            fun item(title: Int, action: () -> Unit) =
                menu.add(title).setOnMenuItemClickListener { action(); true }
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
                is DragSource.NewApp -> Unit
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
            show()
        }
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
