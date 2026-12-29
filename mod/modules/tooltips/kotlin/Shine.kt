package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.MovingShape
import net.minecraft.util.ARGB
import net.minecraft.util.Mth
import java.awt.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * What a card of the highest rarities has besides its border: two lights that run round it, a glow inside of it and
 * small sparks. All of it stays in the free room at the edge, so nothing is ever below a text. [wide], [high] and all
 * places are in pixels of the border, [room] is how many of them are free, and [cut] is how much its corners lack.
 */
class Shine(color: Int, wide: Int, high: Int, room: Int, cut: Int) {
    /** A pixel of the border, and the way from there into the card. */
    class Spot(val x: Int, val y: Int, val inX: Int, val inY: Int)

    /** Once round, from the top left corner. */
    val path = buildList {
        for (x in cut until wide - cut) add(Spot(x, 0, 0, 1))
        for (i in 1 until cut) add(Spot(wide - 1 - cut + i, i, 0, 0))
        for (y in cut until high - cut) add(Spot(wide - 1, y, -1, 0))
        for (i in 1 until cut) add(Spot(wide - 1 - i, high - 1 - cut + i, 0, 0))
        for (x in wide - cut - 1 downTo cut) add(Spot(x, high - 1, 0, -1))
        for (i in 1 until cut) add(Spot(cut - i, high - 1 - i, 0, 0))
        for (y in high - cut - 1 downTo cut) add(Spot(0, y, 1, 0))
        for (i in 1 until cut) add(Spot(i, cut - i, 0, 0))
    }

    /** The middles of the sparks, far from the corners and from each other. */
    val sparks = List(SPARKS) { path[((it + 0.5f + 0.3f * sin(7f * it)) / SPARKS * path.size).toInt()] }
        .filter { it.inX != 0 || it.inY != 0 }
        .map { Spot(it.x + it.inX * room / 3, it.y + it.inY * room / 3, it.inX, it.inY) }

    private val colors = colors(color)
    private val shapes = MovingShape(wide, high, path.size * (1 + DEEP) + sparks.size * 3)

    /** The whole of it at [now], from 0 to 1; it ends as it starts. */
    fun shape(now: Float) = shapes.next().apply {
        for ((i, spot) in path.withIndex()) {
            val at = i.toFloat() / path.size
            val light = light(at, now)
            val color = color(at, now, light)
            fill(spot.x, spot.y, 1, 1, color)
            if (spot.inX == 0 && spot.inY == 0) continue
            for (deep in 1..DEEP) {
                val left = 1 - deep / (DEEP + 1f)
                val alpha = ((GLOW + BRIGHT * light) * left * left * 255).toInt()
                fill(spot.x + deep * spot.inX, spot.y + deep * spot.inY, 1, 1, ARGB.color(alpha, color))
            }
        }
        for ((i, spot) in sparks.withIndex()) {
            val power = sin(2 * PI.toFloat() * Mth.frac(now + i * GOLDEN)).coerceAtLeast(0f)
            val color = ARGB.srgbLerp(WHITE, colors[i % colors.size], -1)
            fill(spot.x, spot.y, 1, 1, ARGB.color((power * 255).toInt(), color))
            // It opens into a star, and closes again.
            val arms = ARGB.color(((power - 0.5f).coerceAtLeast(0f) * 300).toInt(), color)
            fill(spot.x - 1, spot.y, 3, 1, arms)
            fill(spot.x, spot.y - 1, 1, 3, arms)
        }
    }

    /** For something that stands in the card, [at] from 0 in its middle to 1 at both ends. */
    fun wave(at: Float, now: Float): Int {
        val light = (1 - abs(Mth.frac(now * 2) * 1.6f - 0.3f - at) / 0.3f).coerceAtLeast(0f)
        return color(at / 2, now, light)
    }

    /** How near the place is to one of the two lights: short before it, long behind it. */
    private fun light(at: Float, now: Float): Float {
        val behind = Mth.frac((now - at) * 2)
        return maxOf(1 - behind / TAIL, 1 - (1 - behind) / FRONT, 0f).let { it * it }
    }

    private fun color(at: Float, now: Float, light: Float): Int {
        val place = Mth.frac(at * 2 - now) * colors.size
        val one = place.toInt() % colors.size
        val mixed = ARGB.srgbLerp(place - place.toInt(), colors[one], colors[(one + 1) % colors.size])
        return ARGB.srgbLerp(light * WHITE, mixed, -1)
    }

    companion object {
        /** How long it takes, as long as the colours of an enchant. */
        const val MILLIS = 3968L
        private const val SPARKS = 9
        private const val DEEP = 4
        private const val GLOW = 0.16f
        private const val BRIGHT = 0.45f

        /** How much of the way between the two lights has light. */
        private const val TAIL = 0.45f
        private const val FRONT = 0.08f
        private const val WHITE = 0.8f
        private const val GOLDEN = 0.618f

        fun now() = (TallTooltip.millis() % MILLIS) / MILLIS.toFloat()

        /** The colour of the rarity, and its neighbours on both sides. */
        private fun colors(color: Int): List<Int> {
            val (hue, full, bright) =
                Color.RGBtoHSB(ARGB.red(color), ARGB.green(color), ARGB.blue(color), null).toList()
            return listOf(0f, 0.08f, 0f, -0.08f).map { ARGB.opaque(Color.HSBtoRGB(hue + it, full, bright)) }
        }
    }
}
