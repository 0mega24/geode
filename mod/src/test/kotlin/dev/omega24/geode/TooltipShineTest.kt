package dev.omega24.geode

import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.module.tooltips.Chroma
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.SHINES
import dev.omega24.geode.module.tooltips.Shine
import dev.omega24.geode.module.tooltips.SignedInk
import dev.omega24.geode.module.tooltips.ink
import org.junit.jupiter.api.TestFactory
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TooltipShineTest {
    private val sizes = listOf(80 to 24, 178 to 241, 101 to 57, 200 to 180)

    private fun shine(size: Pair<Int, Int>) = Shine(0xFF82F0, size.first, size.second, ROOM, 3)

    @TestFactory
    fun `the lights go round once without a jump`() = each(sizes) { size ->
        val path = shine(size).path
        val jump = (path + path[0] zip path.drop(1) + path[0] + path[1])
            .find { (one, next) -> abs(one.x - next.x) > 1 || abs(one.y - next.y) > 1 }
        jump?.let { (one) -> "a jump at ${one.x} ${one.y}" }
            ?: "twice at the same place".takeIf { path.distinctBy { it.x to it.y }.size != path.size }
    }

    @TestFactory
    fun `there are sparks, and none gets to the texts`() = each(sizes) { size ->
        val (wide, high) = size
        val sparks = shine(size).sparks
        val wrong = sparks.find { minOf(it.x, it.y, wide - 1 - it.x, high - 1 - it.y) !in 2..ROOM - 2 }
        wrong?.let { "one at ${it.x} ${it.y}" } ?: "only ${sparks.size}".takeIf { sparks.size < 6 }
    }

    /** Fractions are rounded, so a part of a colour can be one off. */
    @TestFactory
    fun `it ends as it starts`() = each(0..10) { at ->
        val (first, last) = listOf(0f, 1f).map { shine(sizes[0]).wave(at / 10f, it) }
        val isSame = (0..16 step 8).all { part -> abs((first shr part and 0xFF) - (last shr part and 0xFF)) <= 1 }
        "%X and %X".format(first, last).takeIf { !isSame }
    }

    /** What the file says, and the rarities that shine with it. */
    @TestFactory
    fun `it shines from the chosen rarity up, and an old switch keeps what it did`() = table(
        "true" gives listOf(Rarity.MYTHIC, Rarity.DIVINE, Rarity.SPECIAL, Rarity.ULTIMATE),
        "false" gives emptyList(),
        "off" gives emptyList(),
        "divine" gives listOf(Rarity.DIVINE, Rarity.SPECIAL, Rarity.ULTIMATE),
        "common" gives Rarity.entries.toList(),
        "nonsense" gives null,
    ) { written ->
        SHINES.parse(written)?.let { from -> Rarity.entries.filter(Options().apply { shinesFrom = from }::shines) }
    }

    /** What is one pixel inside of the border at the top, from left to right, by how much of it you see. */
    private fun glow(shape: Shape): List<Int> {
        val numbers = Shape::class.java
            .getDeclaredField("numbers")
            .apply { isAccessible = true }
            .get(shape) as IntArray
        val row = numbers.toList().chunked(5).filter { it[1] == 1 && it[3] == 2 && it[2] == it[0] + 1 }
        return row
            .sortedBy { it[0] }
            .map { it[4] ushr 24 }
            .drop(1)
            .dropLast(1)
    }

    /** A tenth of the time is a tenth of the way round. */
    @Test
    fun `a light runs along the border`() {
        val shine = shine(sizes[1])
        val (before, after) = listOf(0.05f, 0.15f).map { glow(shine.shape(it)) }
        for (all in listOf(before, after)) assertTrue(all.max() > 2 * all.min(), "$all")
        val way = after.indexOf(after.max()) - before.indexOf(before.max())
        assertTrue(abs(way - shine.path.size / 10) <= 3, "$way of ${shine.path.size}")
    }

    /** The one before may still wait to be drawn. */
    @Test
    fun `the border needs no new shape in each frame`() {
        val shine = shine(sizes[0])
        val (one, two, three) = List(3) { shine.shape(it / 3f) }
        assertNotSame(one, two)
        assertSame(one, three)
    }

    /** What [read] gives after so many milliseconds. */
    private fun <T> after(vararg times: Long, read: () -> T): List<T> {
        val clock = TallTooltip.millis
        try {
            return times.map { now ->
                TallTooltip.millis = { now }
                read()
            }
        } finally {
            TallTooltip.millis = clock
        }
    }

    @TestFactory
    fun `the rainbow moves, and one colour stands still`() = table(
        Case("a rainbow", Chroma.ALL, listOf(0, 1, 2)),
        Case("one colour", Chroma(listOf(0xFF0000)), listOf(0, 0, 0)),
        rule = { chroma -> after(0, 70, 140) { chroma.step() } },
    )

    @Test
    fun `a text in the rainbow moves`() {
        val ink = ink("§zSharpness VII") as SignedInk
        val (first, next) = after(0, 70) { ink.now() }
        assertNotEquals(first, next)
    }

    private companion object {
        const val ROOM = 6
    }
}
