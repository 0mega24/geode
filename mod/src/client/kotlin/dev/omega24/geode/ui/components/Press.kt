package dev.omega24.geode.ui.components

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.item.ItemStack

/** Says more about a thing at the mouse, which is at [x] and [y]. */
fun interface Tip {
    fun show(graphics: GuiGraphicsExtractor, x: Int, y: Int)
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
