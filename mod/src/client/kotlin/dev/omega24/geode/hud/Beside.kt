package dev.omega24.geode.hud

import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import org.joml.Vector2i

/**
 * Where a tooltip stands: right of the thing [at] the mouse, else left of it, below or above. A side on which it is
 * beside the [page] too comes first, and it lies on the title of the page only when no other side has room. With
 * [isAbove] it stands in the middle above the thing, where there is room. All in pixels of the game.
 */
class Beside(val at: ScreenRectangle, private val page: ScreenRectangle = at, private val isAbove: Boolean = false) :
    ClientTooltipPositioner {
    fun show(graphics: GuiGraphicsExtractor, words: String) = say(graphics, listOf(Component.literal(words)))

    fun say(graphics: GuiGraphicsExtractor, lines: List<Component>) = show(graphics, Menus.said(lines))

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

    /** The name of the page, which a tooltip leaves free. */
    val title get() = ScreenRectangle(page.left(), page.top(), page.width(), TITLE)

    /** The left top of one with this [width] and [height] in a window that is so [wide] and [high]. */
    fun place(wide: Int, high: Int, width: Int, height: Int): Vector2i {
        fun inside(from: Int, size: Int, room: Int) =
            from.coerceIn(Space.NEAR, maxOf(Space.NEAR, room - Space.NEAR - size))

        fun spot(x: Int, y: Int) = ScreenRectangle(x, y, width, height)
        val top = at.top() - Space.APART - height
        if (isAbove && top >= Space.NEAR) {
            return Vector2i(inside(at.left() + (at.width() - width) / 2, width, wide), top)
        }
        val level = inside(at.top() + (at.height() - height) / 2, height, high)
        val along = inside(at.left(), width, wide)
        val sides = listOf(at.right() + Space.APART, at.left() - Space.APART - width).map { spot(it, level) }
        val below = (at.bottom() + Space.APART).let { if (at.overlaps(title)) maxOf(it, title.bottom()) else it }
        val rows = listOf(below, top).map { spot(along, it) }
        val good = (sides + rows).filter {
            inside(it.left(), width, wide) == it.left() && inside(it.top(), height, high) == it.top()
        }
        val best = good.firstOrNull { it in sides && !it.overlaps(page) }
            ?: good.firstOrNull { !it.overlaps(title) } ?: good.firstOrNull()
        return best?.let { Vector2i(it.left(), it.top()) } ?: Vector2i(inside(sides[0].left(), width, wide), level)
    }

    companion object {
        /** What the game draws around the words. */
        private const val FRAME = 4
        private const val TITLE = 20

        /** As large as an item on the mouse. */
        private const val SIDE = 16

        /** For words that go with the mouse, such as what you drag. */
        fun mouse(x: Int, y: Int) = Beside(ScreenRectangle(x - SIDE / 2, y - SIDE / 2, SIDE, SIDE))

        /** Beside the slot under the mouse, in every menu; null without one. */
        internal fun slot(): Beside? {
            val screen = Minecraft.getInstance().gui.screen() ?: return null
            val (slot, page) = (Menus.pointed ?: return null) to (page(screen) ?: return null)
            val menu = screen as MenuSizeAccessor
            val at = (screen as? StandsFor)?.pointedAt
                ?: ScreenRectangle(menu.`geode$left`() + slot.x, menu.`geode$top`() + slot.y, SIDE, SIDE)
            return Beside(at, page, isAbove = (screen as? StandsFor)?.isAtFoot == true)
        }

        /** Where the card of this [screen] is; null when it has none. */
        internal fun page(screen: Screen): ScreenRectangle? = (screen as? StandsFor)?.card
            ?: (screen as? MenuSizeAccessor)?.run {
                ScreenRectangle(`geode$left`(), `geode$top`(), `geode$width`(), `geode$height`())
            }
    }
}
