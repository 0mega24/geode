package dev.omega24.geode.hud

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.AsWritten
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.game.replace
import dev.omega24.geode.game.without
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence

/**
 * Hypixel puts spaces before a text in the middle, and letters in a divider, for the full width of the chat and the font
 * of the game. This makes them right for the [room] that a line has here, with the [width] of the letters of now.
 * A letter without any width stays as often as it is there, since no number of them fills the room. A text in the middle
 * that is too long goes on in the middle of the next line, and one that is a step to the right goes on below itself.
 */
fun fit(text: Component, room: Int, width: (Component) -> Int): Component {
    val whole = text.string
    val parts = HashMap<IntRange, String>()
    var start = 0
    for (row in whole.split('\n')) {
        parts += FittedRow(whole, start, row, room) { from, to ->
            width(text.without(listOf(0 until from, to until whole.length)))
        }.parts()
        start += row.length + 1
    }
    return if (parts.isEmpty()) text else text.replace(parts)
}

/**
 * The rows of [message] as [split] makes them. A level of the server is a number before that, or its name could end one
 * row and the numeral begin the next. What a player wrote stays. [above] is the row that they come below.
 */
internal fun rowsOf(
    message: GuiMessage,
    above: GuiMessage.Line? = null,
    split: (GuiMessage) -> List<FormattedCharSequence>,
): List<FormattedCharSequence> {
    if (ChatBox.source(message) == ChatBox.Source.PLAYERS) {
        return ChatSplit.rows(message, above, split).map(::AsWritten)
    }
    return ChatSplit.rows(message.with(RomanLevels.inNumbers(message.content)), above, split)
}

internal fun GuiMessage.with(text: Component) = GuiMessage(addedTime, text, signature, source, tag)

/** One [row] of the [whole], from its letter [start] on; [wide] is the width between two letters of the whole. */
private class FittedRow(
    private val whole: String,
    private val start: Int,
    private val row: String,
    private val room: Int,
    private val wide: (Int, Int) -> Int,
) {
    private class Piece(val start: Int, val width: Int)

    private val run = run(row)
    private val first = row.substring(run)
    private val from = start + run.first
    private val words = from + first.length

    /** What stands in the place of which letters. */
    fun parts(): Map<IntRange, String> {
        val isText = first.startsWith(' ') && !row.substring(run.last + 1).isOnlyCodes()
        return when {
            isText && first.length >= CENTERED -> lead(room) { fitting((room - it.width) / 2) }
            isText && first.length > 1 -> lead(room - wide(from, words)) { first }
            row.isDivider(run) -> first(fitting(room))
            else -> emptyMap()
        }
    }

    /** As many of the same letter as [free] has room for. */
    private fun fitting(free: Int): String {
        val now = wide(from, words)
        return if (now > 0) first.take(1).repeat((free * first.length / now).coerceAtLeast(0)) else first
    }

    private fun first(new: String) = if (new.length == first.length) emptyMap() else mapOf((from until words) to new)

    /** The text in pieces of at most [free], with what [before] gives in front of each. */
    private fun lead(free: Int, before: (Piece) -> String): Map<IntRange, String> {
        val pieces = pieces(free)
        return first(before(pieces.first())) +
            pieces.drop(1).associate { (it.start - 1 until it.start) to "\n" + before(it) }
    }

    /** The text, broken at spaces so that each piece fits. */
    private fun pieces(free: Int): List<Piece> {
        val text = words until start + row.length
        val ends = text.filter { whole[it] == ' ' && !COUNT.matchesAt(whole, it + 1) } + (text.last + 1)
        val pieces = ArrayList<Piece>()
        var start = text.first
        var before = 0
        ends.forEachIndexed { i, end ->
            val next = ends.getOrNull(i + 1)
            if (next != null && wide(words, next) - before <= free) return@forEachIndexed
            pieces += Piece(start, wide(words, end) - before)
            start = end + 1
            before = if (next == null) 0 else wide(words, start)
        }
        return pieces
    }
}

/** The same letter again and again, from the first one that is not a code. */
private fun run(row: String): IntRange {
    var from = 0
    while (row.getOrNull(from) == '§') from += 2
    var to = from
    while (to < row.length && row[to] == row[from]) to++
    return from until to
}

private fun String.isDivider(run: IntRange) =
    !run.isEmpty() && DIVIDER in substring(run) && substring(run.last + 1).isOnlyCodes()

private fun String.isOnlyCodes() = chunked(2).all { it[0] == '§' }

/** Fewer spaces are only a step to the right; what a perk of a skill does has five. */
private const val CENTERED = 6
private val DIVIDER by HypixelValues.pattern("chat.divider")
