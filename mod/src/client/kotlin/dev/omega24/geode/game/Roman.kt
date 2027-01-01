package dev.omega24.geode.game

import dev.omega24.geode.data.HypixelValues
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import java.util.Optional

/** `XIV` or `14` as a number; null for anything else. */
fun roman(text: String): Int? {
    text.toIntOrNull()?.let { return it }
    val values = text.map { ROMAN[it] ?: return null }
    if (values.isEmpty()) return null
    return values.zip(values.drop(1) + 0).sumOf { (now, next) -> if (now < next) -now else now }
}

private val ROMAN = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)

/** Levels that Hypixel writes with Roman numerals, in texts with `§` colours or without. */
object RomanLevels {
    /** Whether the player wants to read them as numbers. */
    var isNumber = false
    private val LEVEL by HypixelValues.pattern("items.roman_level")

    /** `Mining LX` as `Mining 60`, wherever a level stands in [text]; all else stays, also the name of an Abiphone XII. */
    fun inNumbers(text: String) = if (!isNumber) {
        text
    } else {
        LEVEL.replace(text) { found ->
            val (name, colors, level) = found.destructured
            "$name $colors${roman(level) ?: level}"
        }
    }

    /** The same for a line of the game. One with letters that flicker or are crossed out stays. */
    fun inNumbers(line: Component): Component {
        if (!isNumber || isSpecial(line) || !LEVEL.containsMatchIn(line.string)) return line
        return Component.literal(inNumbers(line.styled))
    }

    private fun isSpecial(line: Component) = line
        .visit(
            { style, _ -> if (style.isObfuscated || style.isStrikethrough) Optional.of(true) else Optional.empty() },
            Style.EMPTY,
        ).isPresent
}
