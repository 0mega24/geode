package dev.omega24.geode.game

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.ARGB
import net.minecraft.util.StringDecomposer
import net.minecraft.util.Util
import kotlin.math.abs

/** One letter of a name of yours. Without a [color] it has that of the text it stands in. */
data class NameLetter(
    val text: String = "",
    val color: Int? = null,
    val formats: Set<ChatFormatting> = emptySet(),
    val isMoving: Boolean = false,
) {
    fun component(color: Int? = this.color): Component {
        val plain = if (color == null) Style.EMPTY else Style.EMPTY.withColor(color)
        return Component.literal(text).withStyle(formats.fold(plain, Style::applyFormat))
    }
}

/** What the game would draw, letter for letter, also when its looks are written as `§` codes. */
val Component.letters: List<NameLetter> get() {
    val out = mutableListOf<NameLetter>()
    StringDecomposer.iterateFormatted(this, Style.EMPTY) { _, style, letter ->
        out.add(NameLetter(Character.toString(letter), style.color?.value, style.formats()))
    }
    return out
}

private fun Style.formats() = setOfNotNull(
    ChatFormatting.BOLD.takeIf { isBold },
    ChatFormatting.ITALIC.takeIf { isItalic },
    ChatFormatting.UNDERLINE.takeIf { isUnderlined },
    ChatFormatting.STRIKETHROUGH.takeIf { isStrikethrough },
    ChatFormatting.OBFUSCATED.takeIf { isObfuscated },
)

/** The color at [place] of a gradient with a whole number at each of these; beyond the last one it goes back. */
fun List<Int>.colorAt(place: Double): Int {
    val last = lastIndex
    if (last == 0) return first()
    val there = last - abs(place.mod(2.0 * last) - last)
    val from = there.toInt().coerceAtMost(last - 1)
    return ARGB.srgbLerp((there - from).toFloat(), this[from], this[from + 1])
}

/**
 * [letters] as one text. It is made once, and when its colors move [STEPS] times a second while somebody looks. Moving
 * letters that have one color between them show a rainbow, or nothing would be seen of it; their own color stays theirs.
 */
class DrawnName(private val letters: List<NameLetter>) {
    private val isStill = letters.none { it.isMoving }
    private val colors = letters.filter { it.isMoving }.mapNotNull { it.color }.takeIf { it.distinct().size > 1 }
        ?: List(RAINBOW) { i -> rainbow.colorAt(i * rainbow.lastIndex / (RAINBOW - 1.0)) }
    private var step = -1L
    private var made: Component = Component.empty()

    fun now(): Component {
        val now = if (isStill || !ItemLooks.hasMoves) 0 else Util.getMillis() * STEPS / SECOND
        if (now != step) made = at(now)
        step = now
        return made
    }

    private fun at(step: Long): Component {
        var place = -step * SPEED / STEPS
        return letters.fold(Component.empty()) { all, letter ->
            all.append(if (letter.isMoving) letter.component(colors.colorAt(place++)) else letter.component())
        }
    }

    private companion object {
        const val SECOND = 1000
        const val STEPS = 20

        /** In letters a second. */
        const val SPEED = 6.0

        /** So many letters have all of its colors. */
        const val RAINBOW = 20
        val rainbow get() = dev.omega24.geode.hud.Theme.gradients.values
            .first()
    }
}
