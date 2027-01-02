package dev.omega24.geode.hud

import dev.omega24.geode.game.replace
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence

/**
 * The rows of [message], for the width that the chat has now. The message itself stays as it is, so what you copy or look
 * for has nothing of this in it.
 */
internal fun wholeRows(
    message: GuiMessage,
    split: (GuiMessage) -> List<FormattedCharSequence>,
): List<FormattedCharSequence> {
    if (!ChatBox.isOurs) return split(message)
    val font = Minecraft.getInstance().font
    return split(
        message.with(
            inWholes(message.content) { text ->
                font.splitter.splitLines(text, ChatBox.wide, Style.EMPTY).map { it.string }
            },
        ),
    )
}

/**
 * What belongs together does not break between two rows but begins the next one: a gain such as `+50,000 Farming XP`, and
 * a count such as `x3` with the word before it. [rows] breaks a text as the game does, and [newRow] is how one of ours
 * begins. What is too long for a row stays as it is.
 */
fun inWholes(text: Component, newRow: String = "\n ", rows: (Component) -> List<String>): Component {
    var now = text
    while (true) {
        val whole = now.string
        val parts = WHOLE.findAll(whole).map { it.range }.toList()
        if (parts.isEmpty()) return now
        var end = 0
        val starts = rows(now).map { row -> whole.indexOf(row, end).also { end = it + row.length } }
        val broken = starts.zipWithNext().firstNotNullOfOrNull { (row, next) ->
            parts.find { it.first in row + 1 until next && next in it && whole.substring(row, it.first).isNotBlank() }
        } ?: return now
        now = now.replace(mapOf((broken.first - 1 until broken.first) to newRow))
    }
}

/** Also with the code of its colour before it. */
internal val COUNT = Regex("""(?:§.)*x\d[\d,.]*[kM]?(?!\w)""")
private val WHOLE = Regex("""(?<=, )\+\d(?:[^,\n]|,\d){1,40}?(?=, | - |\n|$)|\S+ ${COUNT.pattern}""")
