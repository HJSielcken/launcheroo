package nl.sielcken.launcheroo

import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import nl.sielcken.launcheroo.home.HomePager
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var activity: LauncherActivity

    private val pager get() = activity.findViewById<HomePager>(R.id.home_pager)
    private val dock get() = activity.findViewById<ViewGroup>(R.id.dock)
    private val firstPage get() = pager.getChildAt(0) as ViewGroup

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
        assertEquals(3, pager.childCount)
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
        device.pressBack()
        waitUntil("page 1 is showing") { pager.currentPage == 0 && pager.scrollX == 0 }
    }

    @Test
    fun tappingAnIconOpensTheApp() {
        val bounds = Rect().also { dock.getChildAt(0).getBoundsOnScreenCompat(it) }
        device.click(bounds.centerX(), bounds.centerY())
        val own = instrumentation.targetContext.packageName
        waitUntil("another app is in front", onMain = false) { device.currentPackageName != own }
        assertNotEquals(own, device.currentPackageName)
    }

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
