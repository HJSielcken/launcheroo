package nl.sielcken.launcheroo

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import nl.sielcken.launcheroo.home.CellArea
import nl.sielcken.launcheroo.home.FeedView
import nl.sielcken.launcheroo.home.HomePager
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.home.WidgetItem
import nl.sielcken.launcheroo.widget.WidgetView
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var activity: LauncherActivity

    private val pager get() = activity.findViewById<HomePager>(R.id.home_pager)
    private val dock get() = activity.findViewById<ViewGroup>(R.id.dock)
    private val firstPage get() = pager.pageAt(0) as ViewGroup

    private val homeIntent get() = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_HOME)
        .setClass(instrumentation.targetContext, LauncherActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    @Before
    fun openHome() {
        device.wakeUp()
        activity = instrumentation.startActivitySync(homeIntent) as LauncherActivity
        waitUntil("the dock is filled") { dock.childCount > 0 && dock.getChildAt(0).width > 0 }
    }

    @After
    fun closeHome() = instrumentation.runOnMainSync { activity.finish() }

    @Test
    fun dockHasFiveEqualCellsFromEdgeToEdge() {
        assertEquals(5, dock.childCount)
        assertEquals(0, dock.getChildAt(0).left)
        assertEquals(dock.width, dock.getChildAt(4).right)
        assertEquals(screenWidth(), dock.width)
    }

    @Test
    fun homeIconsUseASevenByFourGridWithoutPadding() {
        assertEquals(3, pager.pageCount)
        // Other tests can change the order of the icons.
        val icon = (0 until firstPage.childCount).map(firstPage::getChildAt).minBy { it.left }
        assertEquals(0, icon.left)
        assertEquals(firstPage.width / 4f, icon.width.toFloat(), 1f)
        assertEquals(firstPage.height / 7f, icon.height.toFloat(), 1f)
        assertEquals(screenWidth(), firstPage.width)
    }

    @Test
    fun swipingChangesPageAndBackReturnsToTheFirst() {
        val y = device.displayHeight / 3
        device.swipe(device.displayWidth * 4 / 5, y, device.displayWidth / 5, y, 10)
        waitUntil("page 2 is showing") { pager.currentPage == 1 && pager.scrollX == pager.width }
        val home = activity.findViewById<HomeView>(R.id.home)
        assertEquals(0.5f, onMain { home.pointAt(pager.width / 8f, home.height / 3f) }.x, 0.01f)
        device.pressBack()
        waitUntil("page 1 is showing") { pager.currentPage == 0 && pager.scrollX == 0 }
    }

    @Test
    fun homeKeepsThePageAnAppWasOpenedFrom() {
        val context = instrumentation.targetContext
        instrumentation.runOnMainSync { pager.goToPage(1) }
        waitUntil("page 2 is showing") { pager.scrollX == pager.width }
        activity.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
        waitUntil("another app is in front", onMain = false) { device.currentPackageName != context.packageName }
        waitUntil("home is stopped") { !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        context.startActivity(homeIntent)
        waitUntil("home is back") { activity.hasWindowFocus() }
        device.waitForIdle()
        assertEquals(1, pager.currentPage)
        context.startActivity(homeIntent)
        waitUntil("page 1 is showing") { pager.currentPage == 0 && pager.scrollX == 0 }
    }

    @Test
    fun theFeedIsLeftOfHomeAndScrolls() {
        val app = activity.application as LauncherApp
        val feed = activity.findViewById<FeedView>(R.id.feed)
        val grids = onMain { activity.findViewById<HomeView>(R.id.home).grids }
        // Widgets that are not installed show a button, which is enough to scroll.
        repeat(3) { i -> app.updateLayout { it.addToFeed(WidgetItem("test.feed/w$i"), 8, 8, grids) } }
        try {
            waitUntil("the widgets are in the feed") { feed.grid.childCount == 3 }
            val y = device.displayHeight / 3
            device.swipe(device.displayWidth / 5, y, device.displayWidth * 4 / 5, y, 10)
            waitUntil("the feed is showing") { pager.showsFeed && pager.scrollX == -pager.width }
            assertEquals(screenWidth(), feed.grid.getChildAt(0).width)
            assertEquals(feed.grid.getChildAt(0).bottom, feed.grid.getChildAt(1).top)

            swipeUp(fromY = device.displayHeight / 2)
            waitUntil("the feed has scrolled") { feed.scrollY > 0 }
            assertNull(device.findObject(By.res("search_field")), "Scrolling the feed opened search")

            device.pressBack()
            waitUntil("page 1 is showing") { pager.currentPage == 0 && pager.scrollX == 0 }
        } finally {
            app.updateLayout { now ->
                now.feed.filter { (it.item as WidgetItem).provider.startsWith("test.feed/") }
                    .fold(now) { layout, widget -> layout.remove(widget.id) }
            }
            waitUntil("the widgets are gone") { feed.grid.childCount == 0 }
        }
    }

    @Test
    fun tappingAnIconOpensTheApp() {
        val bounds = Rect().also { dock.getChildAt(0).getBoundsOnScreenCompat(it) }
        device.click(bounds.centerX(), bounds.centerY())
        val own = instrumentation.targetContext.packageName
        waitUntil("another app is in front", onMain = false) { device.currentPackageName != own }
        assertNotEquals(own, device.currentPackageName)
    }

    @Test
    fun swipingUpOnHomeOpensSearchReadyToType() {
        swipeUp(fromY = device.displayHeight / 2)
        val field = device.wait(Until.findObject(By.res("search_field")), 5_000)
        assertNotNull(field, "The search field did not appear")
        waitUntil("the keyboard is showing") {
            activity.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.ime())
        }
        assertTrue(device.findObject(By.res("search_field")).isFocused)
        device.pressBack() // Hides the keyboard.
        device.pressBack()
        assertTrue(device.wait(Until.gone(By.res("search_field")), 5_000), "Back did not close search")
    }

    @Test
    fun searchShowsATabOfAppsUntilSomethingIsTyped() {
        swipeUp(fromY = device.displayHeight / 2)
        val field = device.wait(Until.findObject(By.res("search_field")), 5_000)
        for (tab in listOf("RECENT", "NEW/UPDATED", "FREQUENT")) {
            device.wait(Until.findObject(By.text(tab)), 5_000).click()
            assertNotNull(device.wait(Until.findObject(By.res("search_results").hasChild(By.clickable(true))), 5_000), "$tab is empty")
        }
        field.text = "se"
        assertTrue(device.wait(Until.gone(By.text("FREQUENT")), 5_000), "The tabs did not make room for the results")
    }

    @Test
    fun swipingAnywhereInSearchChangesTheTab() {
        swipeUp(fromY = device.displayHeight / 2)
        assertNotNull(device.wait(Until.findObject(By.res("search_field")), 5_000), "Search did not open")
        val left = device.displayWidth / 5
        val right = device.displayWidth * 4 / 5
        val onApps = device.wait(Until.findObject(By.res("search_results")), 5_000).visibleCenter.y
        val belowPanel = device.displayHeight / 2
        assertTab("FREQUENT")
        device.swipe(right, onApps, left, onApps, 10)
        assertTab("RECENT")
        device.swipe(right, belowPanel, left, belowPanel, 10)
        assertTab("NEW/UPDATED")
        device.swipe(left, belowPanel, right, belowPanel, 10)
        assertTab("RECENT")
        device.findObject(By.res("search_field")).text = "se"
        assertTrue(device.wait(Until.gone(By.text("RECENT")), 5_000), "The tabs are still there")
        device.swipe(right, belowPanel, left, belowPanel, 10)
        device.waitForIdle()
        assertNotNull(device.findObject(By.res("search_field")), "A swipe closed search")
        device.click(device.displayWidth / 2, belowPanel)
        assertTrue(device.wait(Until.gone(By.res("search_field")), 5_000), "A tap next to the panel did not close search")
    }

    private fun assertTab(name: String) {
        val tab = By.selected(true).hasDescendant(By.text(name))
        assertTrue(device.wait(Until.hasObject(tab), 5_000), "$name is not the selected tab")
    }

    @Test
    fun swipingUpOnTheDockOpensTheDrawer() {
        swipeUp(fromY = dockCenterY())
        assertNotNull(device.wait(Until.findObject(By.res("drawer_apps")), 5_000), "The drawer did not open")
        device.pressBack()
        assertTrue(device.wait(Until.gone(By.res("drawer_apps")), 5_000), "Back did not close the drawer")
    }

    @Test
    fun swipingDownOpensNotifications() {
        val x = device.displayWidth / 2
        device.swipe(x, device.displayHeight / 4, x, device.displayHeight * 3 / 4, 10)
        val shade = By.res("com.android.systemui", "notification_stack_scroller")
        val opened = device.wait(Until.hasObject(shade), 5_000)
        device.pressBack()
        assertTrue(opened, "The notification panel did not open")
    }

    @Test
    fun aRemovedAppCanBePutBack() {
        val before = onMain { firstPage.childCount }
        longPress(Rect().also { firstPage.getChildAt(0).getBoundsOnScreenCompat(it) })
        device.wait(Until.findObject(By.text("Remove")), 5_000).click()
        waitUntil("the app is gone") { firstPage.childCount == before - 1 }
        device.wait(Until.findObject(By.text("Undo")), 5_000).click()
        waitUntil("the app is back") { firstPage.childCount == before }
    }

    @Test
    fun theMenuOpensWhileTheFingerIsStillDownAndDraggingClosesIt() {
        val from = Rect().also { firstPage.getChildAt(0).getBoundsOnScreenCompat(it) }
        val before = onMain { activity.launcherLayout() }
        hold(from.exactCenterX(), from.exactCenterY()) { moveTo ->
            assertNotNull(device.wait(Until.findObject(By.text("Remove")), 5_000), "The menu waits for the finger")
            // To the first cell of the page, which is free in the starter layout.
            val page = Rect().also { firstPage.getBoundsOnScreenCompat(it) }
            moveTo(page.left + page.width() / 8f, page.top + page.height() / 14f)
            assertTrue(device.wait(Until.gone(By.text("Remove")), 5_000), "The menu stays while dragging")
        }
        try {
            waitUntil("the icon is in the first cell") {
                activity.launcherLayout().items.any { it.page == 0 && it.area.x == 0 && it.area.y == 0 } &&
                    (0 until firstPage.childCount).all { firstPage.getChildAt(it).run { alpha == 1f && visibility == View.VISIBLE } }
            }
        } finally {
            (activity.application as LauncherApp).updateLayout { before }
        }
    }

    private fun LauncherActivity.launcherLayout() = (application as LauncherApp).layout.value!!

    /** Touches a place, and lifts the finger after [then], which gets a way to move it. */
    private fun hold(x: Float, y: Float, then: ((Float, Float) -> Unit) -> Unit) {
        val start = SystemClock.uptimeMillis()
        var lastX = x
        var lastY = y
        fun send(action: Int) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, lastX, lastY, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN)
        try {
            then { toX, toY ->
                val fromX = lastX
                val fromY = lastY
                for (step in 1..20) {
                    lastX = fromX + (toX - fromX) * step / 20
                    lastY = fromY + (toY - fromY) * step / 20
                    send(MotionEvent.ACTION_MOVE)
                    SystemClock.sleep(16)
                }
            }
        } finally {
            send(MotionEvent.ACTION_UP)
        }
    }

    @Test
    fun aSettingIsFoundDespiteATypo() {
        longPress(Rect(device.displayWidth / 2, device.displayHeight / 4, device.displayWidth / 2, device.displayHeight / 4))
        device.wait(Until.findObject(By.text("Settings")), 5_000).click()
        val field = device.wait(Until.findObject(By.res("settings_search")), 5_000)
        field.click()
        waitUntil("the keyboard is showing") {
            activity.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.ime())
        }
        field.text = "gestre"
        assertNotNull(device.wait(Until.findObject(By.text("Swipe down")), 5_000), "The setting was not found")
        assertTrue(device.wait(Until.gone(By.text("Icon pack")), 5_000), "Other settings are still listed")
        device.pressBack() // Hides the keyboard.
        device.pressBack()
        assertNotNull(device.wait(Until.findObject(By.text("Icon pack")), 5_000), "Back did not clear the search")
    }

    @Test
    fun anAppCanBeRenamedAndReset() {
        val original = onMain { firstPage.getChildAt(0).contentDescription.toString() }
        edit { device.wait(Until.findObject(By.res("edit_name")), 5_000).text = "Renamed" }
        waitUntil("the new name shows") { names().contains("Renamed") }
        edit { device.wait(Until.findObject(By.text("Reset")), 5_000).click() }
        waitUntil("the old name is back") { "Renamed" !in names() && original in names() }
    }

    @Test
    fun settingsAndNewPagesAreReachableFromAPageFilledByAWidget() = withFullPages(pages = 1) {
        val middle = Rect().also { pager.getBoundsOnScreenCompat(it) }
        openHomeMenu(middle)
        device.wait(Until.findObject(By.text("Add page")), 5_000).click()
        waitUntil("the new page is showing") { pager.pageCount == 2 && pager.currentPage == 1 }
        device.pressBack()
        waitUntil("page 1 is showing") { pager.currentPage == 0 && pager.scrollX == 0 }
        openHomeMenu(middle)
        device.wait(Until.findObject(By.text("Settings")), 5_000).click()
        assertNotNull(device.wait(Until.findObject(By.res("settings_search")), 5_000), "Settings did not open")
        device.pressBack()
    }

    @Test
    fun addingAnAppToAFullHomeMakesAPage() = withFullPages(pages = 2) {
        swipeUp(fromY = dockCenterY())
        val app = device.wait(Until.findObject(By.res("drawer_apps")), 5_000).children.first { it.isLongClickable }
        longPress(app.visibleBounds)
        device.wait(Until.findObject(By.text("Add to home")), 5_000).click()
        waitUntil("the app is on a new page") {
            pager.pageCount == 3 && pager.currentPage == 2 && (pager.pageAt(2) as ViewGroup).childCount == 1
        }
    }

    @Test
    fun pinchingAPageFilledByAWidgetShowsTheOverview() = withFullPages(pages = 1) {
        pinch()
        assertNotNull(device.wait(Until.findObject(By.text("Wallpaper")), 5_000), "The overview did not open")
        // The plus is right of the last page.
        device.click(device.displayWidth * 19 / 20, device.displayHeight / 3)
        waitUntil("the new page is showing") { pager.pageCount == 2 && pager.currentPage == 1 && pager.scrollX == pager.width }
        device.findObject(By.text("Settings")).click()
        assertNotNull(device.wait(Until.findObject(By.res("settings_search")), 5_000), "Settings did not open")
        device.pressBack()
        waitUntil("home is back to normal") { pager.scaleX == 1f && dock.alpha == 1f }
    }

    @Test
    fun theOverviewHasAListOfWidgets() {
        pinch()
        device.wait(Until.findObject(By.text("Wallpaper")), 5_000)
        device.waitForIdle()
        swipeUp(fromY = device.displayHeight / 2)
        val app = device.wait(Until.findObject(By.res("widget_list").hasDescendant(By.clickable(true))), 5_000)
        assertNotNull(app, "There are no widgets")
        waitUntil("the sheet is up", onMain = false) { app.visibleBounds.top < device.displayHeight / 4 }
        device.pressBack()
        waitUntil("the sheet is down", onMain = false) {
            device.findObject(By.res("widget_search"))?.let { it.visibleBounds.top > device.displayHeight / 2 } == true
        }
        device.pressBack()
        waitUntil("home is back to normal") { pager.scaleX == 1f && dock.alpha == 1f }
    }

    private fun pinch() =
        device.findObject(By.res(instrumentation.targetContext.packageName, "home_pager")).pinchClose(0.6f)

    private fun openHomeMenu(place: Rect) {
        longPress(place)
        device.wait(Until.findObject(By.text("Home screen…")), 5_000).click()
    }

    /** Runs [test] with a real widget covering every home page, then puts the old layout back. */
    private fun withFullPages(pages: Int, test: () -> Unit) {
        val context = instrumentation.targetContext
        val app = context.applicationContext as LauncherApp
        val before = app.layout.value!!
        device.executeShellCommand("appwidget grantbind --package ${context.packageName} --user 0")
        val manager = AppWidgetManager.getInstance(context)
        val provider = manager.installedProviders.first { it.configure == null }.provider
        val host = AppWidgetHost(context, 1)
        val dock = before.copy(items = before.items.filter { it.page < 0 }, pages = pages)
        val full = (0 until pages).fold(dock) { layout, page ->
            val id = host.allocateAppWidgetId()
            assertTrue(manager.bindAppWidgetIdIfAllowed(id, provider), "Could not bind the widget")
            layout.add(WidgetItem(provider.flattenToString(), id), page, CellArea(0, 0, 8, 14))
        }
        app.updateLayout { full }
        try {
            waitUntil("the widgets fill the pages") {
                pager.pageCount == pages && firstPage.childCount == 1 && firstPage.getChildAt(0).run {
                    this is WidgetView && width == pager.width && height == pager.height
                }
            }
            test()
        } finally {
            app.updateLayout { before }
            waitUntil("the old layout is back") { pager.pageCount == before.pages }
        }
    }

    private fun names() = (0 until firstPage.childCount).map { firstPage.getChildAt(it).contentDescription?.toString() }

    /** Changes the app that is first, or was renamed. */
    private fun edit(change: () -> Unit) {
        val index = onMain { names().indexOf("Renamed").coerceAtLeast(0) }
        longPress(Rect().also { firstPage.getChildAt(index).getBoundsOnScreenCompat(it) })
        device.wait(Until.findObject(By.text("Edit")), 5_000).click()
        change()
        device.wait(Until.findObject(By.text("Done")), 5_000).click()
    }

    private fun longPress(place: Rect) {
        device.swipe(place.centerX(), place.centerY(), place.centerX(), place.centerY(), 200)
    }

    private fun <T : Any> onMain(read: () -> T): T {
        lateinit var value: T
        instrumentation.runOnMainSync { value = read() }
        return value
    }

    private fun swipeUp(fromY: Int) {
        val x = device.displayWidth / 2
        device.swipe(x, fromY, x, device.displayHeight / 6, 10)
    }

    private fun dockCenterY() = Rect().also { dock.getBoundsOnScreenCompat(it) }.centerY()

    private fun View.getBoundsOnScreenCompat(out: Rect) {
        val position = IntArray(2).also(::getLocationOnScreen)
        out.set(position[0], position[1], position[0] + width, position[1] + height)
    }

    private fun screenWidth() = activity.windowManager.currentWindowMetrics.bounds.width()

    private fun waitUntil(what: String, onMain: Boolean = true, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        var met = false
        while (!met && System.currentTimeMillis() < deadline) {
            if (onMain) instrumentation.runOnMainSync { met = condition() } else met = condition()
            if (!met) Thread.sleep(50)
        }
        assertTrue(met, "Timed out waiting until $what")
    }
}
