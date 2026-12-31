package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Shape
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/** What a [Mark] shows. It draws from its own corner, in its own pixels. */
fun interface Drawing {
    fun draw(canvas: Canvas)
}

/** A text. One that moves or has signs in it draws more than that, and so do its rows. */
open class Ink(val text: Component) : Drawing {
    override fun draw(canvas: Canvas) = canvas.text(text, 0, 0)

    /** A part of it that stands in a row of its own. */
    open fun row(text: Component) = Ink(text)

    companion object {
        /** A space at which no row ends. */
        const val BOUND = '\uF7FF'
    }
}

class IconDrawing(val icon: Icon, val color: Int) : Drawing {
    override fun draw(canvas: Canvas) = icon.draw(canvas, 0, 0, color)
}

/** An item; it is asked for only when it is drawn. */
class Picture(private val stack: () -> ItemStack?) : Drawing {
    private val picture = ItemPicture()

    override fun draw(canvas: Canvas) {
        stack()?.let { picture.draw(canvas.graphics, it, 0, 0) }
    }

    companion object {
        const val SIDE = 16
    }
}

/**
 * A hole in the card, through which you see the world. [show] puts into it what lives there; it gets its place in pixels
 * of the game, and where the mouse is.
 */
class Window(
    val show: (graphics: GuiGraphicsExtractor, at: ScreenRectangle, mouseX: Int, mouseY: Int) -> Unit,
) : Drawing {
    override fun draw(canvas: Canvas) = Unit
}

/** So many dots in a row, each a pixel. */
class Dots(val count: Int, color: Int) : Drawing {
    val width = (count - 1) * STEP + 1
    private val shape by lazy { Shape(width, 1, count).apply { repeat(count) { fill(it * STEP, 0, 1, 1, color) } } }

    override fun draw(canvas: Canvas) = shape.draw(canvas.graphics)

    companion object {
        /** From one to the next. */
        const val STEP = 3
    }
}

/** A line that is [full] pixels of [width] full. */
class Bar(val width: Int, val height: Int, val full: Int, private val track: Int, private val color: Int) : Drawing {
    override fun draw(canvas: Canvas) {
        canvas.fill(0, 0, width, height, track)
        canvas.fill(0, 0, full, height, color)
    }
}
