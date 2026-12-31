package dev.omega24.geode.hud

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.replace
import dev.omega24.geode.game.without
import net.minecraft.network.chat.Component

/**
 * Hypixel puts spaces before a text in the middle, and letters in a divider, for the full width of the chat and the font
 * of the game. This makes them right for the [room] that a line has here, with the [width] of the letters of now.
 * A letter without any width stays as often as it is there, since no number of them fills the room.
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
        val free = when {
            row.isCentered(run) -> (room - wide(from + letters, end)) / 2
            row.isDivider(run) -> room
            else -> null
        }
        val now = if (free == null) 0 else wide(from, from + letters)
        if (free != null && now > 0) {
            val fitting = (free * letters / now).coerceAtLeast(0)
            if (fitting != letters) parts[from until from + letters] = row.substring(run).take(1).repeat(fitting)
        }
        start = end + 1
    }
    return if (parts.isEmpty()) text else text.replace(parts)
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

private fun String.isDivider(run: IntRange) =
    !run.isEmpty() && DIVIDER in substring(run) && substring(run.last + 1).isOnlyCodes()

private fun String.isOnlyCodes() = chunked(2).all { it[0] == '§' }

/** Fewer spaces are only a step to the right. */
private const val CENTERED = 5
private val DIVIDER by HypixelValues.pattern("chat.divider")
