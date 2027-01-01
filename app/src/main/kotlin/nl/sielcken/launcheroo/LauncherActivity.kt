package nl.sielcken.launcheroo

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.widget.FrameLayout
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconRenderer
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.drawer.DrawerSheet
import nl.sielcken.launcheroo.home.HomeApp
import nl.sielcken.launcheroo.home.HomeSettings
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.home.StarterLayout
import nl.sielcken.launcheroo.home.SwipeAction
import nl.sielcken.launcheroo.home.starterLayout
import nl.sielcken.launcheroo.search.SearchOverlay

class LauncherActivity : ComponentActivity() {
    private val settings = HomeSettings()
    private val launcherApp get() = application as LauncherApp
    private val roleRequest = registerForActivityResult(StartActivityForResult()) {}
    private lateinit var content: FrameLayout
    private lateinit var home: HomeView
    private lateinit var icons: IconStore

    // Both are created after home is on screen, so they do not slow down the first frame.
    private val iconSize by lazy { (home.iconSizePx / resources.displayMetrics.density).dp }
    private val drawer by lazy {
        DrawerSheet(this, launcherApp.apps.apps, launcherApp.history, icons, iconSize, ::launchApp, ::openSearch)
            .also(content::addView)
    }
    private val search by lazy {
        SearchOverlay(this, launcherApp.apps.apps, launcherApp.history, icons, iconSize, ::launchApp, ::searchStore)
            .also(content::addView)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        home = HomeView(this, settings, ::moveWallpaper, ::launchApp, swipeHandler)
        icons = IconStore(IconRenderer(home.iconSizePx, resources.displayMetrics.densityDpi))
        content = FrameLayout(this).apply { addView(home) }
        setContentView(content)
        WallpaperManager.getInstance(this)
            .setWallpaperOffsetSteps(1f / (settings.pages - 1).coerceAtLeast(1), 1f)

        // Home has nothing behind it, so Back only closes what is open or returns to the first page.
        onBackPressedDispatcher.addCallback(this) { if (!closeOverlays()) home.pager.goToPage(0) }

        lifecycleScope.launch {
            launcherApp.apps.apps.filterNotNull().collectLatest { apps ->
                home.show(withContext(Dispatchers.Default) { buildLayout(apps) })
                drawer
                search
                icons.prepare(apps)
            }
        }
        if (savedInstanceState == null) askToBecomeHome(intent)
    }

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
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && home.width > 0) moveWallpaper(home.pager.scrollX.toFloat() / home.width)
    }

    /** Closes the topmost panel. Returns false if nothing was open. */
    private fun closeOverlays(): Boolean = when {
        search.isOpen -> true.also { search.close() }
        drawer.isOpen -> true.also { drawer.close() }
        else -> false
    }

    private val swipeHandler = object : HomeView.SwipeHandler {
        override fun onSwipeStart(action: SwipeAction): Boolean {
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

    private suspend fun buildLayout(apps: List<App>): StarterLayout<HomeApp> = coroutineScope {
        val layout = starterLayout(
            apps = apps,
            packageOf = App::packageName,
            dockPackages = everydayPackages(),
            dockSize = settings.dockIcons,
            grid = home.grid,
        )
        val dock = layout.dock.map { async { HomeApp(it, icons.get(it)) } }
        val items = layout.home.map { (app, area) -> async { HomeApp(app, icons.get(app)) to area } }
        StarterLayout(dock.awaitAll(), items.awaitAll())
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
            .setWallpaperOffsets(token, page / (settings.pages - 1).coerceAtLeast(1), 0.5f)
    }

    private companion object {
        const val TAG = "Launcheroo"
    }
}
