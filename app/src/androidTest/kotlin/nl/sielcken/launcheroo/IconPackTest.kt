package nl.sielcken.launcheroo

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import nl.sielcken.launcheroo.apps.IconPack
import nl.sielcken.launcheroo.apps.installedIconPacks
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Uses the small icon pack inside the test app. */
@RunWith(AndroidJUnit4::class)
class IconPackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val packages = instrumentation.targetContext.packageManager
    private val packName = instrumentation.context.packageName
    private val pack = assertNotNull(IconPack.load(packages, packName))

    @Test
    fun installedPacksAreListed() {
        assertTrue(installedIconPacks(packages).any { it.first == packName })
        assertNull(IconPack.load(packages, "com.example.not.installed"))
    }

    @Test
    fun appsGetTheirIconFromThePack() {
        assertNotNull(pack.iconFor("com.example/com.example.Main", 420))
        assertNull(pack.iconFor("com.example/com.example.Broken", 420))
        assertNull(pack.iconFor("com.example/com.example.Other", 420))
    }

    @Test
    fun otherAppsAreDrawnSmallerOnTheBackgroundOfThePack() {
        assertTrue(pack.restylesOthers)
        val blue = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val icon = pack.restyle("com.example/com.example.Other", blue, 420)
        assertEquals(Color.BLUE, icon.getPixel(50, 50))
        assertEquals(Color.RED, icon.getPixel(5, 5))
    }
}
