package nl.sielcken.launcheroo.apps

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IconPackTest {
    @Test
    fun `components are read in their long and short form`() {
        assertEquals("com.a/com.a.Main", parseComponent("ComponentInfo{com.a/com.a.Main}"))
        assertEquals("com.a/com.a.Main", parseComponent("ComponentInfo{com.a/.Main}"))
    }

    @Test
    fun `other texts are ignored`() {
        assertNull(parseComponent(":BROWSER"))
        assertNull(parseComponent("ComponentInfo{com.a}"))
        assertNull(parseComponent("ComponentInfo{/}"))
    }
}
