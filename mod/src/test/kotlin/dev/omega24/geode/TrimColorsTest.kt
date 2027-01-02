package dev.omega24.geode

import dev.omega24.geode.game.TrimColors.shades
import dev.omega24.geode.game.TrimColors.spread
import net.minecraft.util.ARGB
import kotlin.test.Test
import kotlin.test.assertEquals

class TrimColorsTest {
    @Test
    fun `one color gives shades from light to dark with itself as the second`() {
        val all = shades(0x4080C0, 8)
        assertEquals(ARGB.opaque(0x4080C0), all[1])
        val light = all.map { ARGB.red(it) + ARGB.green(it) + ARGB.blue(it) }
        assertEquals(light.sortedDescending(), light)
        assertEquals(8, light.distinct().size)
    }

    @Test
    fun `a gradient goes from its first to its last color over the shades that a pattern has`() {
        val colors = listOf(0x000000, 0x000060)
        val there = listOf(false, true, true, false, true, true, false, false)
        val seen = spread(colors, there).filterIndexed { i, _ -> there[i] }
        assertEquals(listOf(0, 0x20, 0x40, 0x60).map(ARGB::opaque), seen)
        assertEquals(ARGB.opaque(0), spread(colors, listOf(false, true, false))[1])
    }

    @Test
    fun `colors that run are back where they began after one turn, and half of it has them the other way`() {
        val colors = listOf(0x000000, 0x000060)
        val there = List(4) { true }
        val still = spread(colors, there)
        assertEquals(still, spread(colors, there, 1.0))
        assertEquals(still.reversed(), spread(colors, there, 0.5))
    }
}
