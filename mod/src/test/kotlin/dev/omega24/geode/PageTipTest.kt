package dev.omega24.geode

import dev.omega24.geode.ui.components.PageTip
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Vector2i
import kotlin.test.Test
import kotlin.test.assertEquals

class PageTipTest {
    private fun place(top: Int, x: Int) = PageTip.place(ScreenRectangle(50, top, 380, 150), x, 480, 200, 10)

    @Test
    fun `words stand above the page`() = assertEquals(Vector2i(100, 44), place(60, 200))

    @Test
    fun `they stand below it where there is no room above`() = assertEquals(Vector2i(100, 166), place(10, 200))

    @Test
    fun `they stay in the window`() = assertEquals(listOf(274, 6), listOf(470, 10).map { place(60, it).x })
}
