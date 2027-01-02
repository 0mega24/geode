package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Beside
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.item.ItemStack

/** Says more about a thing, [beside] it. */
fun interface Tip {
    fun show(graphics: GuiGraphicsExtractor, beside: Beside)
}

fun wordTip(words: String) = Tip { graphics, beside -> beside.show(graphics, words) }

/** As the game says it of an item. */
fun itemTip(stack: ItemStack) = Tip { graphics, beside -> beside.show(graphics, stack) }

/**
 * What the mouse can do with a piece: it reads the [tip] and all of it takes the [click]. One that stands for a [slot]
 * of the open menu leaves both to the game. What is said about one [isAtFoot] stands above it.
 */
class Press(
    val tip: Tip? = null,
    val slot: Int? = null,
    val isAtFoot: Boolean = false,
    val click: (() -> Unit)? = null,
)

/** A piece with a [press]. All of it is lit under the mouse. */
abstract class Touch(val press: Press) : Drawing {
    val isAlive get() = press.tip != null || press.click != null || press.slot != null

    /** Only the page knows where the mouse is, and says so before it draws. */
    var isLit = false

    /** Whether the page goes to it when it is laid out. */
    var isWanted = false
}
