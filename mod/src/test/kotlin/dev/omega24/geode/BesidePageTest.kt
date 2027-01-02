package dev.omega24.geode

import dev.omega24.geode.game.BesidePage
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Vector2i
import org.junit.jupiter.api.TestFactory

/** A window of 480x200 with a page in it, and a tooltip of 60x20 for a thing of 20x20. */
class BesidePageTest {
    private fun thing(x: Int, y: Int) = ScreenRectangle(x, y, 20, 20)

    private val middle = ScreenRectangle(100, 40, 280, 120)
    private val wide = ScreenRectangle(10, 40, 460, 120)
    private val full = ScreenRectangle(10, 10, 460, 180)

    @TestFactory
    fun `a tooltip stands beside its page, level with the thing`() = table(
        Case("near the left side", thing(120, 80) to middle, Vector2i(36, 80)),
        Case("near the right side", thing(340, 80) to middle, Vector2i(384, 80)),
        Case("no room at the near side", thing(60, 80) to ScreenRectangle(50, 40, 280, 120), Vector2i(334, 80)),
        Case("no room at both sides: above", thing(120, 80) to wide, Vector2i(120, 16)),
        Case("no room above: below", thing(120, 40) to ScreenRectangle(10, 10, 460, 120), Vector2i(120, 134)),
        Case("no room around it: below the thing", thing(120, 80) to full, Vector2i(120, 104)),
        Case("nor below the thing: above it", thing(120, 170) to full, Vector2i(120, 146)),
        Case("it stays in the window", thing(450, 80) to full, Vector2i(418, 104)),
    ) { (at, page) -> BesidePage(at, page).place(480, 200, 60, 20) }

    @TestFactory
    fun `a button at the left of a page never has its tooltip on the far side`() = table(
        Case("with room", 80, Vector2i(16, 80)),
        Case("without", 30, Vector2i(30, 104)),
    ) { x -> BesidePage.ofRail(thing(x, 80)).place(480, 200, 60, 20) }
}
