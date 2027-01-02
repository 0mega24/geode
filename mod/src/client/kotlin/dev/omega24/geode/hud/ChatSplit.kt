package dev.omega24.geode.hud

import dev.omega24.geode.game.replace
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence

/** Where a loud line stands: in the middle, between two bars or without them, or at the left. */
enum class LoudLook(val word: String) { BARS("bars"), CENTERED("centered"), LEFT("left") }

/**
 * The rows of a message, for the width that the chat has now. The message itself stays as it is, so what you copy or look
 * for has nothing of this in it.
 */
internal object ChatSplit {
    /** Stands before a loud line; it has no width in the font of the game. */
    const val LOUD = "\u200C"

    /** [split] is what the game does; [above] is the row that they come below. */
    fun rows(
        message: GuiMessage,
        above: GuiMessage.Line?,
        split: (GuiMessage) -> List<FormattedCharSequence>,
    ): List<FormattedCharSequence> {
        if (!ChatBox.isOurs) return split(message)
        val font = Minecraft.getInstance().font
        val isLoud = isLoud(message)
        val text = inWholes(message.content, if (isLoud) "\n" else "\n ") { text ->
            font.splitter.splitLines(text, ChatBox.wide, Style.EMPTY).map { it.string }
        }
        return if (isLoud) loud(font, text, above?.let { isLoud(it.parent()) } == true) else split(message.with(text))
    }

    /** A player can write that sign too. */
    private fun isLoud(message: GuiMessage) =
        LOUD in message.content.string && ChatBox.source(message) != ChatBox.Source.PLAYERS

    /** Two loud ones share what is between them. */
    private fun loud(font: Font, text: Component, isBelowOther: Boolean): List<FormattedCharSequence> {
        val width = ChatBox.wide
        val isCentered = ChatLines.loud != LoudLook.LEFT
        val rows = font.split(text, width).map { if (isCentered) centered(font, it, width + MARGIN) else it }
        val edge = if (ChatLines.loud == LoudLook.BARS) {
            spaces(width + MARGIN, Style.EMPTY.withColor(color(rows[0])).withStrikethrough(true))
        } else {
            FormattedCharSequence.EMPTY
        }
        return (if (isBelowOther) emptyList() else listOf(edge)) + rows + listOf(edge)
    }

    private fun centered(font: Font, row: FormattedCharSequence, width: Int) =
        FormattedCharSequence.composite(spaces((width - font.width(row)) / 2, Style.EMPTY), row)

    /** As wide as [width] to the pixel: a bold space is one wider than a plain one. */
    private fun spaces(width: Int, style: Style): FormattedCharSequence {
        val count = width / SPACE
        val bold = (width % SPACE).coerceAtMost(count)
        return FormattedCharSequence.composite(
            FormattedCharSequence.forward(" ".repeat(bold), style.withBold(true)),
            FormattedCharSequence.forward(" ".repeat(count - bold), style),
        )
    }

    /** That of its first letter. */
    private fun color(row: FormattedCharSequence): Int {
        var color = Theme.quiet
        row.accept { _, style, letter ->
            color = style.color?.value ?: color
            Character.isWhitespace(letter) || style.color == null
        }
        return ARGB.transparent(color)
    }

    private const val SPACE = 4

    /** The ground is so much wider at the right than at the left. */
    private const val MARGIN = 4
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
