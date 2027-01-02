package dev.omega24.geode.game

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.core.Settings
import dev.omega24.geode.data.HypixelValues
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.FormattedCharSink
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/** `XIV` or `14` as a number; null for anything else. */
fun roman(text: String): Int? {
    text.toIntOrNull()?.let { return it }
    val values = text.map { ROMAN[it] ?: return null }
    if (values.isEmpty()) return null
    return values.zip(values.drop(1) + 0).sumOf { (now, next) -> if (now < next) -now else now }
}

private val ROMAN = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)

/** What shows in place of the letters [from] until [until] of a text. */
class NewWords(val from: Int, val until: Int, val words: String)

/** Levels that Hypixel writes with Roman numerals, in texts with `§` colours or without. */
object RomanLevels {
    /** Whether the player wants to read them as numbers. */
    var isNumber = false
        private set
    private val LEVEL by HypixelValues.pattern("items.roman_level")
    private val known = ConcurrentHashMap<String, List<NewWords>>()
    private const val MOST = 4096

    /** One switch for all places, which works whatever modules are on. [changed] makes the finished texts anew. */
    internal fun start(scope: Scope, settings: Settings, changed: () -> Unit) {
        val numbers = settings.add(KEY, SettingPlaces.name(KEY), true, Kind.Switch) {
            use(it)
            changed()
        }
        use(numbers.value)
        scope.onStop {
            numbers.forget()
            isNumber = false
        }
    }

    internal fun use(asNumber: Boolean) {
        isNumber = asNumber
        known.clear()
    }

    /** Where a level stands in [text]; names such as Abiphone XII hold none. */
    fun find(text: String): List<NewWords> {
        if (!isNumber) return emptyList()
        known[text]?.let { return it }
        val all = LEVEL.findAll(text).mapNotNull { found ->
            roman(found.value)?.let { NewWords(found.range.first, found.range.last + 1, "$it") }
        }
        if (known.size >= MOST) known.clear()
        return all.toList().also { known[text] = it }
    }

    /** `Mining LX` as `Mining 60`, wherever a level stands in [text]; all else stays. */
    fun inNumbers(
        text: String,
    ) = find(text).foldRight(text) { at, all -> all.replaceRange(at.from, at.until, at.words) }

    /** The same for a line of the game. One with letters that flicker or are crossed out stays. */
    fun inNumbers(line: Component): Component {
        val all = find(line.string)
        return if (all.isEmpty() ||
            isSpecial(line)
        ) {
            line
        } else {
            line.replace(all.associate { (it.from until it.until) to it.words })
        }
    }

    private fun isSpecial(line: Component) = line
        .visit(
            { style, _ -> if (style.isObfuscated || style.isStrikethrough) Optional.of(true) else Optional.empty() },
            Style.EMPTY,
        ).isPresent

    private const val KEY = "theme.roman"
}

/** Text that shows as somebody wrote it, such as the words of a player. */
class AsWritten(private val text: FormattedCharSequence) : FormattedCharSequence by text

/** Looks whether a text may hold a numeral, which most do not: for that it makes no text. */
internal class NumeralSearch : FormattedCharSink {
    private var isIn = false
    private var isNumeral = false
    private var isFound = false

    fun isIn(text: FormattedCharSequence): Boolean {
        text.accept(this)
        return isFound || isNumeral
    }

    override fun accept(at: Int, style: Style, code: Int): Boolean {
        if (code.toChar().isLetterOrDigit()) {
            isNumeral = code.toChar() in LETTERS && (isNumeral || !isIn)
            isIn = true
        } else {
            isFound = isNumeral
            isIn = false
            isNumeral = false
        }
        return !isFound
    }

    private companion object {
        const val LETTERS = "IVXLC"
    }
}
