package dev.omega24.geode.module.bars

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.lighter
import kotlin.math.roundToInt

/** How the bars look. All of it can be changed while you see them. */
class BarLook(
    val style: () -> String,
    val height: () -> Int,
    val width: () -> Int,
    /** `above`, `inside` or `off`. */
    val number: () -> String,
) {
    val isInside get() = number() == "inside"

    /** Letters need this much inside of a bar. */
    val thick get() = if (isInside) maxOf(height(), LETTERS) else height()

    /** A part of a bar from its left end; later parts lie on top. */
    class Part(val share: Float, val color: Int)

    /** [parts] in the order they are drawn. Sizes are whole pixels of the screen, so every edge is sharp. */
    fun draw(canvas: Canvas, x: Int, y: Int, width: Int, parts: List<Part>) = with(canvas) {
        at(x.toFloat(), y.toFloat(), 1f / guiScale) {
            val wide = width * guiScale
            val high = thick * guiScale
            when (style()) {
                "blocks" -> cells(wide, high, BLOCKS, guiScale, parts)
                "pips" -> cells(wide, high, (wide / (high + guiScale)).coerceIn(5, 30), guiScale, parts)
                "frame" -> frame(wide, high, parts)
                "slant" -> slant(wide, high, parts)
                "glass" -> glass(wide, high, parts)
                else -> line(wide, high, parts)
            }
        }
    }

    private fun Canvas.line(wide: Int, high: Int, parts: List<Part>) {
        spot(0, 0, wide, high, Theme.meter)
        for (part in parts) (wide * part.share).toInt().let { if (it > 2) spot(0, 0, it, high, part.color) }
    }

    /** Separate pieces; the last one fills up from its left. */
    private fun Canvas.cells(wide: Int, high: Int, count: Int, gap: Int, parts: List<Part>) {
        for (i in 0 until count) {
            val from = i * (wide + gap) / count
            val room = (i + 1) * (wide + gap) / count - gap - from
            fill(from, 0, room, high, Theme.meter)
            for (part in parts) {
                val filled = (room * (part.share * count - i).coerceIn(0f, 1f)).roundToInt()
                if (filled > 0) fill(from, 0, filled, high, part.color)
            }
        }
    }

    /** A dark box with an edge, and the bar inside of it. */
    private fun Canvas.frame(wide: Int, high: Int, parts: List<Part>) {
        val edge = maxOf(1, guiScale / 3)
        fill(0, 0, wide, high, Theme.meter)
        for (part in parts) {
            fill(
                edge * 2,
                edge * 2,
                ((wide - 4 * edge) * part.share).toInt(),
                high - 4 * edge,
                part.color,
            )
        }
        fill(0, 0, wide, edge, Theme.quiet)
        fill(0, high - edge, wide, edge, Theme.quiet)
        fill(0, edge, edge, high - 2 * edge, Theme.quiet)
        fill(wide - edge, edge, edge, high - 2 * edge, Theme.quiet)
    }

    /** Both ends lean to the right. */
    private fun Canvas.slant(wide: Int, high: Int, parts: List<Part>) {
        val steps = minOf(high, STEPS)
        for (i in 0 until steps) {
            val top = high * i / steps
            val tall = high * (i + 1) / steps - top
            val lean = high * (steps - 1 - i) / steps
            fill(lean, top, wide - high, tall, Theme.meter)
            for (part in parts) fill(lean, top, ((wide - high) * part.share).toInt(), tall, part.color)
        }
    }

    /** With a light upper edge and a dark lower one, as if it were round. */
    private fun Canvas.glass(wide: Int, high: Int, parts: List<Part>) {
        spot(0, 0, wide, high, Theme.meter)
        for (part in parts) {
            val filled = (wide * part.share).toInt()
            if (filled <= 2) continue
            spot(0, 0, filled, high, part.color)
            fill(1, high / 6, filled - 2, maxOf(1, high / 4), lighter(part.color))
            fill(1, high - maxOf(1, high / 4), filled - 2, maxOf(1, high / 5), Theme.shade)
        }
    }

    companion object {
        val STYLES = listOf("line", "blocks", "pips", "frame", "slant", "glass")
        const val LETTERS = 11
        private const val BLOCKS = 10
        private const val STEPS = 12
    }
}
