package dev.omega24.geode.ui.components

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.ui.Clickable
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil
import kotlin.math.floor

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

/** A piece with buttons of its own. [show] draws it and notes its clicks, both in its own pixels. */
class Controls(val show: Canvas.(clicks: Clickable) -> Unit) : Drawing {
    override fun draw(canvas: Canvas) = Unit
}

/** The [page] as [Controls] at [x] and [y] see it, which are [scale] as large. Only what is in [seen] takes a click. */
class ScaledClicks(
    private val page: Clickable,
    private val seen: ScreenRectangle,
    private val x: Float,
    private val y: Float,
    private val scale: Float,
    private val show: (top: Int, bottom: Int) -> Unit,
) : Clickable {
    override val mouseX get() = floor((page.mouseX - x) / scale).toInt()
    override val mouseY get() = floor((page.mouseY - y) / scale).toInt()

    override fun over(x: Int, y: Int, width: Int, height: Int) =
        seen.containsPoint(page.mouseX, page.mouseY) && super.over(x, y, width, height)

    override fun place(x: Int, y: Int, width: Int, height: Int): ScreenRectangle {
        val left = floor(this.x + x * scale).toInt()
        val top = floor(this.y + y * scale).toInt()
        val right = ceil(this.x + (x + width) * scale).toInt()
        val bottom = ceil(this.y + (y + height) * scale).toInt()
        return ScreenRectangle(left, top, right - left, bottom - top)
    }

    override fun spot(x: Int, y: Int, width: Int, height: Int, click: () -> Unit) {
        val at = place(x, y, width, height).intersection(seen) ?: return
        page.spot(at.left(), at.top(), at.width(), at.height(), click)
    }

    override fun reveal(y: Int, height: Int) =
        show(floor(this.y + y * scale).toInt(), ceil(this.y + (y + height) * scale).toInt())
}

/** The text field [box] here, in the pixels of the canvas, so it is as large as what stands beside it. */
fun Canvas.field(box: EditBox, x: Int, y: Int, width: Int, clicks: Clickable) {
    box.x = x
    box.y = y
    box.width = width
    box.extractRenderState(graphics, clicks.mouseX, clicks.mouseY, 0f)
    clicks.spot(x, y, width, box.height) {
        Minecraft
            .getInstance()
            .gui
            .screen()
            ?.focused = box
        val press = MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)
        box.onClick(MouseButtonEvent(clicks.mouseX.toDouble(), clicks.mouseY.toDouble(), press), false)
    }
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
