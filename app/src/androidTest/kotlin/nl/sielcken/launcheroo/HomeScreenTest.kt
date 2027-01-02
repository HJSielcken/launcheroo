package nl.sielcken.launcheroo

import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import nl.sielcken.launcheroo.home.FeedView
import nl.sielcken.launcheroo.home.HomePager
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.home.WidgetItem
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

    @Before
    fun openHome() {
        device.wakeUp()
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setClass(instrumentation.targetContext, LauncherActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity = instrumentation.startActivitySync(intent) as LauncherActivity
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
        val icon = firstPage.getChildAt(0)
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
