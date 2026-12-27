package dev.omega24.geode.game

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import java.util.Optional

enum class Channel { ALL, PARTY, GUILD, OFFICER, COOP, PRIVATE }

/** A line that a person wrote. [Talk.read] is null for everything that Hypixel says. */
class Talk(val channel: Channel, val name: String, val text: String) {
    companion object {
        private const val RANKS = "VIP|MVP|YOUTUBE|YT|ADMIN|GM|MOD|HELPER|OWNER|MOJANG|EVENTS|MCP|PIG|INNIT"
        private val SAID =
            Regex(
                """^(?:(Party|P|Guild|G|Officer|O|Co-op|From|To) (?:> )?)?(\[\d{1,3}] )?(?:[^\w\s\[] )?""" +
                    """(\[(?:$RANKS)\+*] )?(\w{3,16})(?: \[[^]]{1,8}]| [^\w\s])?: (.+)$""",
            )

        fun read(plain: String): Talk? {
            val (channel, level, rank, name, text) = SAID.find(plain)?.destructured ?: return null
            // Without a channel, "Purse: 12" has the same shape as a name and its words.
            if (channel.isEmpty() && level.isEmpty() && rank.isEmpty()) return null
            return Talk(
                when (channel) {
                    "Party", "P" -> Channel.PARTY
                    "Guild", "G" -> Channel.GUILD
                    "Officer", "O" -> Channel.OFFICER
                    "Co-op" -> Channel.COOP
                    "From", "To" -> Channel.PRIVATE
                    else -> Channel.ALL
                },
                name,
                text,
            )
        }
    }
}

/**
 * The text without the letters in [parts], counted as in `string`. Clicks and hovers stay, and so does the colour
 * that a part leaves behind.
 */
fun Component.without(parts: List<IntRange>): Component {
    if (parts.isEmpty()) return this
    val whole = string
    val out = Component.empty()
    var at = 0
    visit(
        { style, text ->
            val piece = StringBuilder()
            for ((i, letter) in text.withIndex()) {
                val part = parts.firstOrNull { at + i in it }
                if (part == null) {
                    piece.append(letter)
                } else if (at + i == part.last) {
                    CODES.findAll(whole.substring(part)).lastOrNull()?.let { piece.append(it.value) }
                }
            }
            at += text.length
            if (piece.isNotEmpty()) out.append(Component.literal(piece.toString()).setStyle(style))
            Optional.empty<Unit>()
        },
        Style.EMPTY,
    )
    return out
}

private val CODES = Regex("(?:§.)+")
