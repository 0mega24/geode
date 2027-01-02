package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.frame
import dev.omega24.geode.ui.toggle

private const val SWITCH = 20

/**
 * The head of a group that opens in place, with a line of what is in it while it is closed, if that says more than the
 * [title]. [isOn] is its switch; null for a group without one.
 */
fun StyledComponents.fold(
    title: String,
    inside: List<String>,
    isOn: Boolean?,
    turn: () -> Unit = {},
    click: () -> Unit,
): Box {
    val name = row(if (isOn == false) "§7$title" else title)
    val words = if (inside.isEmpty() || inside == listOf(title)) name else rows(name, names(inside))
    return plate(if (isOn == null) words else atEdge(words, switch(isOn, turn)), press = Press(click = click))
}

/** As many of the [names] as there is room for, and how many more there are. A name is never cut. */
private fun StyledComponents.names(names: List<String>): Box {
    fun words(count: Int): Box {
        val rest = names.size - count
        val end = if (rest > 0) " and $rest more" else ""
        return row("§7${names.take(count).joinToString()}$end", isSmall = true)
    }
    return Box(words(names.size).need) { room ->
        val count = (names.size downTo 1).firstOrNull { words(it).need <= room } ?: 1
        words(count).lay(room)
    }
}

private fun StyledComponents.atEdge(words: Box, end: Box) = Box(words.need + end.need) { room ->
    val left = words.lay(room - end.need)
    val right = end.lay(room)
    val low = maxOf(left.low, right.low)
    val atRight = right.moved(room - end.need, (low - right.low) / 2)
    FinishedLayout(left.moved(0, (low - left.low) / 2).marks + atRight.marks, room, low)
}

private fun StyledComponents.switch(isOn: Boolean, turn: () -> Unit): Box {
    val (wide, high) = (SWITCH + Space.APART) * unit to LayoutBuilder.LETTER * unit
    val frame = Frame(wide, high, Press(click = turn)) { width, _, _ -> toggle(width - SWITCH, 0, isOn) }
    return Box(wide) { FinishedLayout(listOf(frame.mark), wide, high) }
}

/** The page goes to this one, which has a click. */
fun Box.wanted() = Box(need, least) { room ->
    lay(room).also { (it.marks.first().what as Touch).isWanted = true }
}
