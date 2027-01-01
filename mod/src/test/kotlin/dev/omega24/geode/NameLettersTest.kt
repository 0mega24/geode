package dev.omega24.geode

import dev.omega24.geode.game.DrawnName
import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.NameLetter
import dev.omega24.geode.game.colorAt
import dev.omega24.geode.game.letters
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.module.itemlook.changed
import dev.omega24.geode.module.itemlook.colored
import dev.omega24.geode.module.itemlook.gradient
import dev.omega24.geode.module.itemlook.toggled
import dev.omega24.geode.module.itemlook.written
import net.minecraft.ChatFormatting
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class NameLettersTest {
    /** Each letter with the number that is its color here. */
    private fun letters(text: String, vararg colors: Int) =
        text.mapIndexed { i, letter -> NameLetter("$letter", colors[i]) }

    private fun List<NameLetter>.shown() = joinToString(" ") { it.text + it.color }

    @Test
    fun `a look that was saved with codes looks as before, and is the same once it is saved anew`() {
        val old = """{"one": {"name": "§bA§lb §6c", "dye": -65536, "trim": "bolt amethyst", "glint": false}}"""
        val read = ItemLooks.parse(old)
        val look = read.getValue("one")
        assertEquals(Theme.paint("§bA§lb §6c").letters, look.name)
        assertEquals("Ab c", look.name().string())
        assertEquals(setOf(ChatFormatting.BOLD), look.name.orEmpty()[1].formats)
        assertEquals(ItemLook(look.name, -65_536, "bolt amethyst", false), look)
        assertEquals<Map<String, ItemLook>>(read, ItemLooks.parse(ItemLooks.write(read)))
    }

    private fun net.minecraft.network.chat.Component?.string() = this?.string

    private class Writing(val before: List<NameLetter>, val text: String, val after: Int)

    /** The letter of the same kind beside it must not take its color, so the cursor tells which one it was. */
    @TestFactory
    fun `letters keep their color while you write`() = table(
        Case("at the end", Writing(letters("ab", 1, 2), "abc", 0), "a1 b2 c2"),
        Case("at the start", Writing(letters("ab", 1, 2), "cab", 2), "c1 a1 b2"),
        Case("between", Writing(letters("ab", 1, 2), "acb", 1), "a1 c1 b2"),
        Case("the first of two is gone", Writing(letters("aab", 1, 2, 3), "ab", 2), "a2 b3"),
        Case("the second of two is gone", Writing(letters("aab", 1, 2, 3), "ab", 1), "a1 b3"),
        Case("over marked ones", Writing(letters("abcd", 1, 2, 3, 4), "axyd", 1), "a1 x2 y2 d4"),
        Case("all gone", Writing(letters("ab", 1, 2), "", 0), ""),
        Case("a letter of two places", Writing(letters("ab", 1, 2), "a\uD83D\uDE00b", 1), "a1 \uD83D\uDE001 b2"),
    ) { it.before.written(it.text, it.after).shown() }

    @Test
    fun `one letter changes alone in a gradient`() {
        val name = letters("abcde", 0, 0, 0, 0, 0).gradient(0..4, listOf(0x000000, 0x000064))
        assertEquals(listOf(0, 25, 50, 75, 100), name.map { it.color })
        val one = name.colored(2..2, 0xFF0000).toggled(2..2, ChatFormatting.BOLD)
        assertEquals(listOf(0, 25, 0xFF0000, 75, 100), one.map { it.color })
        assertEquals(listOf(2), one.indices.filter { ChatFormatting.BOLD in one[it].formats })
        assertEquals(listOf(0, 0, 100, 0), letters("abcd", 0, 0, 0, 0).gradient(1..2, listOf(0, 100)).map { it.color })
    }

    @TestFactory
    fun `a moving gradient goes there and back without a jump`() = table(
        0.0 gives 0,
        0.5 gives 50,
        2.0 gives 200,
        2.5 gives 150,
        3.0 gives 100,
        4.0 gives 0,
        -1.0 gives 100,
    ) { listOf(0, 100, 200).colorAt(it) }

    private fun drawn(letters: List<NameLetter>) = DrawnName(letters).now().letters.map { it.color }

    @Test
    fun `letters of one color show a rainbow while they move, and the others stand still`() {
        val name = letters("abc", 7, 7, 7)
        assertEquals(listOf<Int?>(7, 7, 7), drawn(name))
        val moving = drawn(name.changed(0..1) { copy(isMoving = true) })
        assertEquals(7, moving[2])
        assertEquals(3, moving.distinct().size)
    }

    @Test
    fun `a button is off only when all marked letters have it`() {
        val some = letters("ab", 1, 2).toggled(0..0, ChatFormatting.BOLD)
        val all = some.toggled(0..1, ChatFormatting.BOLD)
        assertEquals(listOf(true, true), all.map { ChatFormatting.BOLD in it.formats })
        assertEquals(
            listOf(false, false),
            all.toggled(0..1, ChatFormatting.BOLD).map { ChatFormatting.BOLD in it.formats },
        )
    }
}
