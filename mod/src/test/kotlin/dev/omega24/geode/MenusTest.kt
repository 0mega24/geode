package dev.omega24.geode

import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Location
import dev.omega24.geode.game.Menus
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.SimpleContainer
import net.minecraft.world.inventory.Slot
import sun.misc.Unsafe
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

class MenusTest {
    private val place = Boards::class.java.getDeclaredField("place").apply { isAccessible = true }
    private val before = Boards.place

    /** It is never drawn with, and a real one needs a window. */
    private val graphics = Unsafe::class.java.getDeclaredField("theUnsafe").run {
        isAccessible = true
        (get(null) as Unsafe).allocateInstance(GuiGraphicsExtractor::class.java) as GuiGraphicsExtractor
    }

    @BeforeTest
    fun enter() = place.set(null, Location("Hub"))

    @AfterTest
    fun leave() = place.set(null, before)

    /** Without a game there is no screen to ask for a title, so any work for the slot throws. */
    @Test
    fun `a slot costs nothing while nobody listens`() {
        val slot = Slot(SimpleContainer(1), 0, 0, 0)
        Menus.drawBehind(graphics, slot)
        Menus.drawOver(graphics, slot)
    }
}
