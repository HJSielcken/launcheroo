package nl.sielcken.launcheroo

import android.app.ActivityOptions
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.sielcken.launcheroo.apps.IconRenderer
import nl.sielcken.launcheroo.home.AppIconView
import nl.sielcken.launcheroo.home.HomeApp
import nl.sielcken.launcheroo.home.HomeSettings
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.home.StarterLayout
import nl.sielcken.launcheroo.home.starterLayout

class LauncherActivity : ComponentActivity() {
    private val settings = HomeSettings()
    private lateinit var home: HomeView
    private val roleRequest = registerForActivityResult(StartActivityForResult()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        home = HomeView(this, settings, ::moveWallpaper, ::launchApp)
        setContentView(home)
        WallpaperManager.getInstance(this)
            .setWallpaperOffsetSteps(1f / (settings.pages - 1).coerceAtLeast(1), 1f)

        // Home has nothing behind it, so Back only returns to the first page.
        onBackPressedDispatcher.addCallback(this) { home.pager.goToPage(0) }

        lifecycleScope.launch {
            (application as LauncherApp).apps.apps.filterNotNull().collectLatest { apps ->
                home.show(withContext(Dispatchers.Default) { buildLayout(apps) })
            }
        }
        if (savedInstanceState == null) askToBecomeHome(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) home.pager.goToPage(0) else askToBecomeHome(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && home.width > 0) moveWallpaper(home.pager.scrollX.toFloat() / home.width)
    }

    /** Opening Launcheroo from another launcher offers to make it the default. */
    private fun askToBecomeHome(intent: Intent) {
        if (!intent.hasCategory(Intent.CATEGORY_LAUNCHER)) return
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
            roleRequest.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
        }
    }

    private suspend fun buildLayout(apps: List<LauncherActivityInfo>): StarterLayout<HomeApp> = coroutineScope {
        val layout = starterLayout(
            apps = apps,
            packageOf = { it.componentName.packageName },
            dockPackages = everydayPackages(),
            dockSize = settings.dockIcons,
            grid = home.grid,
        )
        val renderer = IconRenderer(home.iconSizePx, resources.displayMetrics.densityDpi)
        val dock = layout.dock.map { async { HomeApp(it, renderer.render(it)) } }
        val items = layout.home.map { (app, area) -> async { HomeApp(app, renderer.render(app)) to area } }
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

    private fun launchApp(app: LauncherActivityInfo, view: AppIconView) {
        val icon = view.iconBounds
        val options = ActivityOptions.makeClipRevealAnimation(view, icon.left, icon.top, icon.width(), icon.height())
        val position = IntArray(2).also(view::getLocationOnScreen)
        val onScreen = Rect(icon).apply { offset(position[0], position[1]) }
        try {
            getSystemService(LauncherApps::class.java)
                .startMainActivity(app.componentName, app.user, onScreen, options.toBundle())
        } catch (_: ActivityNotFoundException) {
            // The app was removed a moment ago; the next app list update takes its icon away.
        }
    }

    private fun moveWallpaper(page: Float) {
        val token = home.windowToken ?: return
        WallpaperManager.getInstance(this)
            .setWallpaperOffsets(token, page / (settings.pages - 1).coerceAtLeast(1), 0.5f)
    }
}
