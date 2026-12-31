package dev.omega24.geode.ui.components

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import org.joml.Vector2i

/** Says more about a thing at the mouse, which is at [x] and [y]. */
fun interface Tip {
    fun show(graphics: GuiGraphicsExtractor, x: Int, y: Int)

    /** The same for one that wants to know where the [page] is. */
    fun show(graphics: GuiGraphicsExtractor, x: Int, y: Int, page: ScreenRectangle) = show(graphics, x, y)
}

/** Says [words] above the page, or below it where that has no room, so they cover nothing of what they are about. */
class PageTip(private val words: String) : Tip {
    override fun show(graphics: GuiGraphicsExtractor, x: Int, y: Int) = wordTip(words).show(graphics, x, y)

    override fun show(graphics: GuiGraphicsExtractor, x: Int, y: Int, page: ScreenRectangle) {
        val font = Minecraft.getInstance().font
        val lines = font.split(Component.literal(words), graphics.guiWidth() - 2 * AROUND)
        val beside = ClientTooltipPositioner { wide, _, _, _, width, height ->
            place(page, x, wide, width, height)
        }
        graphics.setTooltipForNextFrame(font, lines, beside, x, y, false)
    }

    companion object {
        /** From the page, and from the edge of the window; the frame of the words is in it. */
        private const val AROUND = 6

        /** Where words of [width] and [height] stand in a [window] so wide, with their middle at [x] if they can. */
        fun place(page: ScreenRectangle, x: Int, window: Int, width: Int, height: Int): Vector2i {
            val above = page.top() - AROUND - height
            val left = (x - width / 2).coerceIn(AROUND, maxOf(AROUND, window - width - AROUND))
            return Vector2i(left, if (above >= AROUND) above else page.bottom() + AROUND)
        }
    }
}

/** As the game says it of an item. */
fun itemTip(stack: ItemStack) = Tip { graphics, x, y ->
    graphics.setTooltipForNextFrame(Minecraft.getInstance().font, stack, x, y)
}

/**
 * What the mouse can do with a piece: it reads the [tip] and all of it takes the [click]. One that stands for a [slot]
 * of the open menu leaves both to the game.
 */
class Press(val tip: Tip? = null, val slot: Int? = null, val click: (() -> Unit)? = null)

/** A piece with a [press]. All of it is lit under the mouse. */
abstract class Touch(val press: Press) : Drawing {
    val isAlive get() = press.tip != null || press.click != null || press.slot != null

    /** Only the page knows where the mouse is, and says so before it draws. */
    var isLit = false

    /** Whether the page goes to it when it is laid out. */
    var isWanted = false
}
