package dev.omega24.geode.hud

import dev.omega24.geode.game.Menus
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import org.joml.Vector2i

/**
 * Where the tooltip of a button stands: beside its [page] and level with the thing [at] the mouse, on the nearer side
 * that has room. Without room at both sides it is above or below the page, and at last below the thing itself. All in
 * pixels of the game.
 */
class BesidePage(private val at: ScreenRectangle, private val page: ScreenRectangle) : ClientTooltipPositioner {
    fun show(graphics: GuiGraphicsExtractor, words: String) = show(graphics, Menus.said(words))

    fun show(graphics: GuiGraphicsExtractor, stack: ItemStack) =
        show(graphics, Screen.getTooltipFromItem(Minecraft.getInstance(), stack))

    private fun show(graphics: GuiGraphicsExtractor, lines: List<Component>) {
        val font = Minecraft.getInstance().font
        val room = graphics.guiWidth() - 2 * (Space.NEAR + FRAME)
        val texts = lines.flatMap { if (font.width(it) <= room) listOf(it.visualOrderText) else font.split(it, room) }
        graphics.setTooltipForNextFrame(font, texts, this, at.left(), at.top(), false)
    }

    /** For a tooltip that the game draws: its frame is around what it asks for. */
    override fun positionTooltip(wide: Int, high: Int, x: Int, y: Int, width: Int, height: Int): Vector2i =
        place(wide, TallTooltip.room(high), width + 2 * FRAME, height + 2 * FRAME).add(FRAME, FRAME)

    /** The left top of one with this [width] and [height] in a window that is so [wide] and [high]. */
    fun place(wide: Int, high: Int, width: Int, height: Int): Vector2i {
        val level = inside(at.top() + (at.height() - height) / 2, height, high)
        val sides = around(page.left(), page.right(), width)
        val isLeft = at.left() - page.left() < page.right() - at.right()
        (if (isLeft) sides else sides.reversed()).fitting(width, wide)?.let { return Vector2i(it, level) }
        val rows = around(page.top(), page.bottom(), height) + around(at.top(), at.bottom(), height).reversed()
        return Vector2i(inside(at.left(), width, wide), rows.fitting(height, high) ?: level)
    }

    /** Where one of this [size] begins before [from], and after [to]. */
    private fun around(from: Int, to: Int, size: Int) = listOf(from - Space.APART - size, to + Space.APART)

    private fun inside(from: Int, size: Int, room: Int) =
        from.coerceIn(Space.NEAR, maxOf(Space.NEAR, room - Space.NEAR - size))

    private fun List<Int>.fitting(size: Int, room: Int) = firstOrNull { inside(it, size, room) == it }

    companion object {
        /** What the game draws around the words. */
        private const val FRAME = 4
        private const val FAR = 10_000

        /** For a button at the left of a page: all of the page is at its right. */
        fun ofRail(at: ScreenRectangle) = BesidePage(at, ScreenRectangle(at.left(), 0, FAR, FAR))

        /** For a button in a line that goes over the whole window. */
        fun ofLine(at: ScreenRectangle) = BesidePage(at, ScreenRectangle(0, at.top(), FAR, at.height()))

        /** Words that go with the mouse, such as what you drag. */
        fun atMouse(graphics: GuiGraphicsExtractor, words: String, x: Int, y: Int) =
            graphics.setComponentTooltipForNextFrame(Minecraft.getInstance().font, Menus.said(words), x, y)
    }
}
