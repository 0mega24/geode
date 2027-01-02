package dev.omega24.geode.hud

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.ARGB
import java.util.Optional

/**
 * How much a line of the chat matters. Never its size says so. Which kind has which voice stands in [About]. What is said
 * beside it is in italics, see [aside].
 */
enum class Voice {
    /** Rare, and worth a look: a bold title, what you got below it, and room around both. */
    LOUD,

    /** You want to know it or do something: the name of it is bold. */
    NORMAL,

    /** It comes all the time: nothing is bold, and its colours are soft. */
    QUIET,
    ;

    /** The name of what happened. */
    fun head(color: Char, words: String) = if (this == QUIET) "§$color$words" else "§$color§l$words"

    fun paint(coded: String): Component = if (this == QUIET) soft(Theme.paint(coded)) else Theme.paint(coded)

    private fun soft(text: Component): Component {
        val out = Component.empty()
        text.visit(
            { style, words ->
                val color = ARGB.opaque(style.color?.value ?: Theme.text)
                val half = ARGB.transparent(ARGB.average(color, ARGB.opaque(Theme.quiet)))
                out.append(Component.literal(words).setStyle(style.withColor(half)))
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        return out
    }

    companion object {
        /** A note that is gray says something about the rest. One in a colour is a fact or a button and stays upright. */
        fun aside(note: String) = if (note.startsWith("§7")) "§7§o" + note.drop(2) else note
    }
}
