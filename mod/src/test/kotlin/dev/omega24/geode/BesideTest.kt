package dev.omega24.geode

import dev.omega24.geode.hud.Beside
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Vector2i
import org.junit.jupiter.api.TestFactory

/** A window of 480x200 with a page in it, and a tooltip of 60x20 for a thing of 20x20. */
class BesideTest {
    private fun thing(x: Int, y: Int) = ScreenRectangle(x, y, 20, 20)

    private val page = ScreenRectangle(100, 40, 280, 120)
    private val row = ScreenRectangle(105, 80, 270, 20)

    @TestFactory
    fun `a tooltip stands beside the thing, level with it`() = table(
        Case("right of it", thing(200, 80) to page, Vector2i(224, 80)),
        Case("left when the right is full", thing(440, 80) to page, Vector2i(376, 80)),
        Case("beside a row of a list", row to page, Vector2i(379, 80)),
        Case("a button left of the page: not on the page", thing(76, 80) to page, Vector2i(12, 80)),
        Case("the same without room: on the page", thing(50, 80) to page, Vector2i(74, 80)),
        Case("there never on the title", thing(50, 40) to page, Vector2i(50, 64)),
        Case("a number in the title: below the title", ScreenRectangle(200, 45, 30, 9) to page, Vector2i(200, 60)),
        Case("as wide as the window: below", ScreenRectangle(10, 80, 460, 20) to page, Vector2i(10, 104)),
        Case("nor below: above", ScreenRectangle(10, 170, 460, 20) to page, Vector2i(10, 146)),
        Case("it stays in the window", thing(200, 190) to page, Vector2i(224, 178)),
    ) { (at, page) -> Beside(at, page).place(480, 200, 60, 20) }

    @TestFactory
    fun `what a button in the foot says stands above it, in the middle`() = table(
        Case("above it", thing(200, 130), Vector2i(180, 106)),
        Case("at the edge of the window", thing(4, 130), Vector2i(2, 106)),
        Case("without room above", thing(200, 20), Vector2i(224, 20)),
    ) { Beside(it, page, isAbove = true).place(480, 200, 60, 20) }
}
