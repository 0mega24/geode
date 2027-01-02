package dev.omega24.geode

import dev.omega24.geode.game.coded
import dev.omega24.geode.hud.fit
import dev.omega24.geode.hud.inWholes
import net.minecraft.network.chat.Component
import org.junit.jupiter.api.TestFactory

/** Text in the middle and dividers of Hypixel, for a chat that is as wide as it is. */
class ChatFitTest {
    /** Each letter is one wide, and a bold one two; codes and `=` have no width. */
    private fun width(text: Component): Int {
        val bold = Regex("§l").find(text.string)?.range?.first ?: Int.MAX_VALUE
        return text.string.indices.sumOf { i ->
            val isCode = text.string[i] == '§' || text.string.getOrNull(i - 1) == '§' || text.string[i] == '='
            if (isCode) {
                0
            } else if (i > bold) {
                2
            } else {
                1
            }
        }
    }

    @TestFactory
    fun `centered text and dividers fit the room`() = table(
        Case("wider", "          middle" to 46, " ".repeat(20) + "middle"),
        Case("less wide", "          middle" to 16, "     middle"),
        Case("no room at all", "          middle" to 4, "middle"),
        Case("two lines", "        all of it is too long" to 15, " all of it is\n   too long"),
        Case("one too wide", "        all of it is too" to 15, " all of it is\n" + " ".repeat(6) + "too"),
        Case("two lines in bold", "        §laa bb cc" to 12, " §laa bb\n    cc"),
        Case("too long at the left", "all of it is too long" to 16, "all of it is too long"),
        Case("behind a code", "§f          §6middle" to 46, "§f" + " ".repeat(20) + "§6middle"),
        Case("only a step to the right", "  - a thing" to 46, "  - a thing"),
        Case("a step to the right that is too long", "  aa bb cc dd" to 8, "  aa bb\n  cc dd"),
        Case("what a perk does", "     aa bb cc" to 11, "     aa bb\n     cc"),
        Case("a count keeps the last word", "     aa bb x3" to 12, "     aa\n     bb x3"),
        Case("only spaces", "          " to 46, "          "),
        Case("a longer divider", "§a" + "-".repeat(20) to 46, "§a" + "-".repeat(46)),
        Case("a shorter divider", "▬".repeat(64) to 46, "▬".repeat(46)),
        Case("a bold divider", "§5§l" + "▬".repeat(64) to 46, "§5§l" + "▬".repeat(23)),
        Case("a few dashes", "-----" to 46, "-----"),
        Case("a divider without any width", "=".repeat(20) to 46, "=".repeat(20)),
        Case("words between dashes", "-".repeat(20) + " x" to 46, "-".repeat(20) + " x"),
        Case(
            "all in one message",
            "-".repeat(30) + "\n          middle\nleft\n" + "-".repeat(30) to 26,
            "-".repeat(26) + "\n" + " ".repeat(10) + "middle\nleft\n" + "-".repeat(26),
        ),
    ) { (text, room) -> fit(Component.literal(text), room, ::width).string }

    /** The rows of the game: full of words, each letter is one wide. */
    private fun rows(text: Component, room: Int) = text.string.split('\n').flatMap { line ->
        val rows = ArrayList<String>()
        for (word in line.split(' ')) {
            val longer = rows.lastOrNull()?.let { "$it $word" }
            if (longer != null && longer.length <= room) rows[rows.lastIndex] = longer else rows += word
        }
        rows
    }

    @TestFactory
    fun `what belongs together stays in one row`() = table(
        Case("it fits", "my island x3" to 12, "my island x3"),
        Case("it takes the last word", "visit my island x3" to 16, "visit my\n island x3"),
        Case("a large one", "visit my island x1,234" to 16, "visit my\n island x1,234"),
        Case("in its colour", "visit my island §8x3" to 18, "visit my\n island §8x3"),
        Case("with more behind it", "Chest: Oil Barrel x3, Coal" to 19, "Chest: Oil\n Barrel x3, Coal"),
        Case("a gain", "+1 Garden XP, +50,000 Farming XP, +1 XP" to 31, "+1 Garden XP,\n +50,000 Farming XP, +1 XP"),
        Case("a gain with its count", "+1 Garden XP, +5 Farming XP x2" to 27, "+1 Garden XP,\n +5 Farming XP x2"),
        Case("a gain that is too long", "+1 XP, +50,000 Farming XP" to 12, "+1 XP, +50,000 Farming XP"),
        Case("no room for both", "a longword x3" to 9, "a longword x3"),
        Case("one word alone", "longword x3" to 9, "longword x3"),
        Case("a word with an x", "visit my island xylophone" to 16, "visit my island xylophone"),
    ) { (text, room) -> inWholes(Component.literal(text)) { rows(it, room) }.string }

    /** What a part of the line does, and its colour, are still there. */
    @TestFactory
    fun `parts keep their style`() = table(
        Case("a sibling each", 40, "§a${"-".repeat(40)}\n§b${" ".repeat(17)}middle"),
    ) { room ->
        val text = Component
            .empty()
            .append(Component.literal("-".repeat(20)).withColor(0x55FF55))
            .append("\n")
            .append(Component.literal("          middle").withColor(0x55FFFF))
        fit(text, room, ::width).coded
    }
}
