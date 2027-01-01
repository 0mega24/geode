package dev.omega24.geode

import dev.omega24.geode.module.chatlines.Words
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class WordsTest {
    @TestFactory
    fun `marks become a look and go`() = table(
        "**all** of it" gives "§lall§r of it",
        "so *very* good, ~~bad~~" gives "so §overy§r good, §mbad§r",
        "***both***" gives "§l§oboth§r",
        "**one *in* the other**" gives "§lone §oin§r§l the other§r",
        "§fin **its** color" gives "§fin §lits§r§f color",
        "§f**first** word" gives "§f§lfirst§r§f word",
        "2*3*4 and 2 * 3 * 4" gives "2*3*4 and 2 * 3 * 4",
        "a * alone, ** too, ~~" gives "a * alone, ** too, ~~",
        "**no end" gives "**no end",
        "my_name_is _this_" gives "my_name_is _this_",
    ) { Words.markdown(it) }

    @TestFactory
    fun `what Hypixel knows as an emote is its sign`() = table(
        "i <3 it" gives "i §c❤§r it",
        "<30 left" gives "<30 left",
        "§fo/ all" gives "§f§d( ﾟ◡ﾟ)/§r§f all",
        "w/o a pet, and/or" gives "w/o a pet, and/or",
        ":star::star:" gives "§6✮§r§6✮§r",
        "at 12:30:45, :what:" gives "at 12:30:45, :what:",
    ) { Words.emotes(it) }

    @Test
    fun `only the words change, and a piece keeps its color`() {
        val line = Component.literal("*A*: ").append(Component.literal("*b*").withStyle(ChatFormatting.RED))
        val now = Words.change(line, 5, Words::markdown)
        assertEquals("*A*: §ob§r", now.string)
        assertEquals(line.siblings.last().style, now.siblings.last().style)
    }
}
