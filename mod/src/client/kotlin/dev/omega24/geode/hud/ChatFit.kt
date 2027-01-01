package dev.omega24.geode.hud

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.replace
import dev.omega24.geode.game.without
import net.minecraft.network.chat.Component

/**
 * Hypixel puts spaces before a text in the middle, and letters in a divider, for the full width of the chat and the font
 * of the game. This makes them right for the [room] that a line has here, with the [width] of the letters of now.
 * A letter without any width stays as often as it is there, since no number of them fills the room. A text in the middle
 * that is too long goes on in the middle of the next line, and one that is a step to the right goes on below itself.
 */
fun fit(text: Component, room: Int, width: (Component) -> Int): Component {
    val whole = text.string
    val parts = HashMap<IntRange, String>()

    fun wide(from: Int, to: Int) = width(text.without(listOf(0 until from, to until whole.length)))
    var start = 0
    for (row in whole.split('\n')) {
        val end = start + row.length
        val run = run(row)
        val letters = run.count()
        val from = start + run.first
        val isCentered = row.isCentered(run)
        val isStep = !isCentered && row.isStep(run)
        val now = if (isCentered || isStep || row.isDivider(run)) wide(from, from + letters) else 0
        if (now > 0) {
            fun fitting(free: Int) = row.substring(run).take(1).repeat((free * letters / now).coerceAtLeast(0))
            val words = from + letters
            val free = if (isStep) room - now else room
            val isText = isCentered || isStep
            val pieces = if (isText) pieces(whole, words until end, free) { wide(words, it) } else emptyList()

            fun before(piece: Piece) = if (isStep) row.substring(run) else fitting((room - piece.width) / 2)
            for (piece in pieces.drop(1)) parts[piece.start - 1 until piece.start] = "\n" + before(piece)
            val first = pieces.firstOrNull()?.let(::before) ?: fitting(room)
            if (first.length != letters) parts[from until words] = first
        }
        start = end + 1
    }
    return if (parts.isEmpty()) text else text.replace(parts)
}

private class Piece(val start: Int, val width: Int)

/** [text] of the [whole], broken at spaces so that each piece fits the [room]; [wide] is its width up to a letter. */
private fun pieces(whole: String, text: IntRange, room: Int, wide: (Int) -> Int): List<Piece> {
    val ends = text.filter { whole[it] == ' ' } + (text.last + 1)
    val pieces = ArrayList<Piece>()
    var start = text.first
    var before = 0
    ends.forEachIndexed { i, end ->
        val next = ends.getOrNull(i + 1)
        if (next != null && wide(next) - before <= room) return@forEachIndexed
        pieces += Piece(start, wide(end) - before)
        start = end + 1
        before = if (next == null) 0 else wide(start)
    }
    return pieces
}

/** The same letter again and again, from the first one that is not a code. */
private fun run(row: String): IntRange {
    var from = 0
    while (row.getOrNull(from) == '§') from += 2
    var to = from
    while (to < row.length && row[to] == row[from]) to++
    return from until to
}

private fun String.isCentered(run: IntRange) =
    run.count() >= CENTERED && this[run.first] == ' ' && !substring(run.last + 1).isOnlyCodes()

private fun String.isStep(run: IntRange) =
    run.count() in 2 until CENTERED && this[run.first] == ' ' && !substring(run.last + 1).isOnlyCodes()

private fun String.isDivider(run: IntRange) =
    !run.isEmpty() && DIVIDER in substring(run) && substring(run.last + 1).isOnlyCodes()

private fun String.isOnlyCodes() = chunked(2).all { it[0] == '§' }

/** Fewer spaces are only a step to the right; what a perk of a skill does has five. */
private const val CENTERED = 6
private val DIVIDER by HypixelValues.pattern("chat.divider")
