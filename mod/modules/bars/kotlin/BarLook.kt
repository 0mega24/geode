package dev.omega24.geode.module.bars

import dev.omega24.geode.core.VANILLA
import dev.omega24.geode.hud.BarText
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.lighter
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import kotlin.math.roundToInt

/** How the bars look. All of it can be changed while you see them. */
class BarLook(
    val style: () -> String,
    val height: () -> Int,
    val width: () -> Int,
    /** `above`, `inside`, `off`, or `alone` without the bar. */
    val number: () -> String,
) {
    val isInside get() = number() == "inside"

    /** Letters need this much inside of a bar. */
    val thick get() = if (isInside) maxOf(height(), LETTERS) else height()

    /** A part of a bar from the end where it starts to fill; later parts lie on top. */
    class Part(val share: Float, val color: Int) {
        /** Where it begins, from the left. */
        val start get() = when (BarText.fill) {
            BarText.Fill.LEFT -> 0f
            BarText.Fill.RIGHT -> 1 - share
            BarText.Fill.MIDDLE -> (1 - share) / 2
        }

        fun size(room: Int) = (room * share).toInt()
    }

    /** [parts] in the order they are drawn. Sizes are whole pixels of the screen, so every edge is sharp. */
    fun draw(canvas: Canvas, x: Int, y: Int, width: Int, parts: List<Part>) = with(canvas) {
        if (number() == "alone") return@with
        at(x.toFloat(), y.toFloat(), 1f / guiScale) {
            val wide = width * guiScale
            val high = thick * guiScale
            when (style()) {
                "blocks" -> cells(wide, high, BLOCKS, guiScale, parts)
                "pips" -> cells(wide, high, (wide / (high + guiScale)).coerceIn(5, 30), guiScale, parts)
                "frame" -> frame(wide, high, parts)
                "slant" -> slant(wide, high, parts)
                "glass" -> glass(wide, high, parts)
                VANILLA -> game(wide, high, parts)
                else -> line(wide, high, parts)
            }
        }
    }

    private fun Canvas.line(wide: Int, high: Int, parts: List<Part>) {
        spot(0, 0, wide, high, Theme.meter)
        for (part in parts) part.size(wide).let { if (it > 2) spot(BarText.start(wide, it), 0, it, high, part.color) }
    }

    /** Separate pieces; the last one is only a part of itself. */
    private fun Canvas.cells(wide: Int, high: Int, count: Int, gap: Int, parts: List<Part>) {
        for (i in 0 until count) {
            val from = i * (wide + gap) / count
            val room = (i + 1) * (wide + gap) / count - gap - from
            fill(from, 0, room, high, Theme.meter)
            for (part in parts) {
                val start = part.start * count - i
                val left = (room * start.coerceIn(0f, 1f)).roundToInt()
                val right = (room * (start + part.share * count).coerceIn(0f, 1f)).roundToInt()
                if (right > left) fill(from + left, 0, right - left, high, part.color)
            }
        }
    }

    /** A dark box with an edge, and the bar inside of it. */
    private fun Canvas.frame(wide: Int, high: Int, parts: List<Part>) {
        val edge = maxOf(1, guiScale / 3)
        fill(0, 0, wide, high, Theme.meter)
        for (part in parts) {
            val room = wide - 4 * edge
            val size = part.size(room)
            fill(edge * 2 + BarText.start(room, size), edge * 2, size, high - 4 * edge, part.color)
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
            for (part in parts) {
                val size = part.size(wide - high)
                fill(lean + BarText.start(wide - high, size), top, size, tall, part.color)
            }
        }
    }

    /** With a light upper edge and a dark lower one, as if it were round. */
    private fun Canvas.glass(wide: Int, high: Int, parts: List<Part>) {
        spot(0, 0, wide, high, Theme.meter)
        for (part in parts) {
            val filled = part.size(wide)
            if (filled <= 2) continue
            val left = BarText.start(wide, filled)
            spot(left, 0, filled, high, part.color)
            fill(left + 1, high / 6, filled - 2, maxOf(1, high / 4), lighter(part.color))
            fill(left + 1, high - maxOf(1, high / 4), filled - 2, maxOf(1, high / 5), Theme.shade)
        }
    }

    /** The boss bar of the game, or of your resource pack, in our colours: a half from each side, so both ends are there. */
    private fun Canvas.game(wide: Int, high: Int, parts: List<Part>) {
        val whole = maxOf(wide, high * PICTURE_WIDTH / PICTURE_HEIGHT)

        fun piece(name: Identifier, from: Int, size: Int, color: Int) {
            val half = wide / 2
            for ((left, right, skip) in listOf(
                Triple(from, minOf(from + size, half), 0),
                Triple(maxOf(from, half), from + size, whole - wide),
            )) {
                val piece = right - left
                if (piece <= 0) continue
                graphics.blitSprite(
                    RenderPipelines.GUI_TEXTURED,
                    name,
                    whole,
                    high,
                    left + skip,
                    0,
                    left,
                    0,
                    piece,
                    high,
                    color,
                )
            }
        }
        piece(GROUND, 0, wide, Theme.text)
        for (part in parts) part.size(wide).let { piece(FILLED, BarText.start(wide, it), it, part.color) }
    }

    companion object {
        val STYLES = listOf("line", "blocks", "pips", "frame", "slant", "glass", VANILLA)
        const val LETTERS = 11
        private const val BLOCKS = 10
        private val GROUND = Identifier.withDefaultNamespace("boss_bar/white_background")
        private val FILLED = Identifier.withDefaultNamespace("boss_bar/white_progress")
        private const val PICTURE_WIDTH = 182
        private const val PICTURE_HEIGHT = 5
        private const val STEPS = 12
    }
}
