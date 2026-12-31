package dev.omega24.geode.game

import dev.omega24.geode.data.HypixelValues
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import java.util.Optional

enum class Channel { ALL, PARTY, GUILD, OFFICER, COOP, PRIVATE }

/** Where a line comes from, for filters. [MODS] are on this PC, so the server never sends such a line. */
enum class ChatSource(val word: String) {
    PARTY("party"),
    GUILD("guild"),
    COOP("co-op"),
    PRIVATE("private"),
    PUBLIC("public"),
    NPC("npc"),
    SERVER("server"),
    MODS("mods"),
    ;

    companion object {
        private val CHANNEL by HypixelValues.pattern("chat.channel_line")
        private val NPCS by HypixelValues.pattern("chat.npc")
        private val CHANNELS = mapOf(
            "Party" to PARTY,
            "P" to PARTY,
            "Guild" to GUILD,
            "G" to GUILD,
            "Officer" to GUILD,
            "O" to GUILD,
            "Co-op" to COOP,
            "From" to PRIVATE,
            "To" to PRIVATE,
        )

        fun named(word: String) = entries.firstOrNull { it.word == word }

        /** `Guild > Somebody joined.` is from the guild too, although no person wrote it. */
        fun of(plain: String) = when {
            CHANNEL in plain -> CHANNELS[plain.substringBefore(' ')] ?: SERVER
            PlayerChat.read(plain) != null -> PUBLIC
            NPCS in plain -> NPC
            else -> SERVER
        }
    }
}

/** A line that a person wrote. [PlayerChat.read] is null for everything that Hypixel says. */
class PlayerChat(val channel: Channel, val name: String, val text: String) {
    companion object {
        private val SAID by HypixelValues.pattern("chat.said")

        fun read(plain: String): PlayerChat? {
            val (channel, level, rank, name, text) = SAID.find(plain)?.destructured ?: return null
            // Without a channel, "Purse: 12" has the same shape as a name and its words.
            if (channel.isEmpty() && level.isEmpty() && rank.isEmpty()) return null
            return PlayerChat(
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

/** The text without the letters in [parts], as in [replace]. */
fun Component.without(parts: List<IntRange>) = replace(parts.associateWith { "" })

/**
 * The text with other words for [parts], counted as in `string`. Clicks and hovers stay, and so does the colour that a
 * part leaves behind.
 */
fun Component.replace(parts: Map<IntRange, String>): Component {
    if (parts.isEmpty()) return this
    val whole = string
    val out = Component.empty()
    var at = 0
    visit(
        { style, text ->
            val piece = StringBuilder()
            for ((i, letter) in text.withIndex()) {
                val part = parts.keys.firstOrNull { at + i in it }
                if (part == null) {
                    piece.append(letter)
                } else if (at + i == part.last) {
                    CODES.findAll(whole.substring(part)).lastOrNull()?.let { piece.append(it.value) }
                    piece.append(parts[part])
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
