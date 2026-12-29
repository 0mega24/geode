package dev.omega24.geode

import dev.omega24.geode.game.Shelf.Kind
import dev.omega24.geode.module.storage.Tab
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which tab shows after you open a page. */
class StorageTabTest {
    @Test
    fun `the page is always on the tab`() {
        val own = Tab(layout = "Mining")
        assertEquals(Tab(Kind.ENDER), Tab(Kind.ENDER).after(Kind.ENDER, false))
        assertEquals(Tab(Kind.BACKPACK), Tab(Kind.ENDER).after(Kind.BACKPACK, false))
        assertEquals(own, own.after(Kind.BACKPACK, true))
        assertEquals(Tab(Kind.BACKPACK), own.after(Kind.BACKPACK, false))
        assertEquals(Tab(), Tab().after(Kind.ENDER, false))
    }
}
