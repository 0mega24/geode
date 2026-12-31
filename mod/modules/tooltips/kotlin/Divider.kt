package dev.omega24.geode.module.tooltips

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.MovingShape
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.ui.components.Drawing
import net.minecraft.util.ARGB
import kotlin.math.abs

/** Between the head and the rest, in one [style] of [Options.LINE]. Its dots move with the [shine] of the card. */
class Divider(
    private val style: String,
    private val width: Int,
    private val thick: Int,
    private val color: Int,
    private val shine: () -> Shine?,
) : Drawing {
    private val count = (width - thick) / (2 * thick) + 1
    private val still by lazy { if (style == "dots") Shape(width, thick, count).dots { color } else line() }
    private val moving by lazy { MovingShape(width, thick, count) }

    override fun draw(canvas: Canvas) {
        val shine = if (style == "dots") shine() else null
        val shape = if (shine == null) still else moving.next().dots { shine.wave(it, Shine.now()) }
        shape.draw(canvas.graphics)
    }

    /** Each row away from the middle of a tapered one is shorter, so both ends are a point. */
    private fun line() = Shape(width, thick, thick).apply {
        for (row in 0 until thick) {
            val cut = if (style == "bar") 0 else width * abs(row - thick / 2) / (thick + 1)
            fill(cut, row, width - 2 * cut, 1, color)
        }
    }

    /** From the middle to both ends they fade out. [color] gets how far a dot is from the middle, from 0 to 1. */
    private inline fun Shape.dots(color: (Float) -> Int) = apply {
        val step = 2 * thick
        val start = (width - (count - 1) * step - thick) / 2
        for (i in 0 until count) {
            val far = abs(2 * i - (count - 1)) / count.toFloat()
            val alpha = ((1 - far * far) * 255).toInt()
            fill(start + i * step, 0, thick, thick, ARGB.color(alpha, color(far)))
        }
    }

    companion object {
        /** An odd number for one that is tapered, so that it has a middle. */
        fun thick(style: String, unit: Int, small: Int) = when (style) {
            "tapered" -> unit / 2 * 2 + 1
            "bar" -> (unit + 1) / 2
            else -> small
        }
    }
}
