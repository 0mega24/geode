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

/** [letters] as one text. It is made once, and when its colors move [STEPS] times a second while somebody looks. */
class DrawnName(private val letters: List<NameLetter>) {
    private val moving = letters.filter { it.isMoving && it.color != null }
    private val colors = moving.mapNotNull { it.color }
    private val isStill = colors.distinct().size < 2
    private var step = -1L
    private var made: Component = Component.empty()

    fun now(): Component {
        val now = if (isStill) 0 else Util.getMillis() * STEPS / SECOND
        if (now != step) made = at(now)
        step = now
        return made
    }

    private fun at(step: Long): Component {
        var place = -step * SPEED / STEPS
        return letters.fold(Component.empty()) { all, letter ->
            val isMoved = !isStill && letter.isMoving && letter.color != null
            all.append(if (isMoved) letter.component(colors.colorAt(place++)) else letter.component())
        }
    }

    private companion object {
        const val SECOND = 1000
        const val STEPS = 20

        /** In letters a second. */
        const val SPEED = 6.0
    }
}
