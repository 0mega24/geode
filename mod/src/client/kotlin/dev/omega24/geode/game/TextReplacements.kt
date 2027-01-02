package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence

/** Other words on the screen than the game has. Only what is drawn changes, so all that reads the text still sees it. */
object TextReplacements {
    private var find: ((String) -> String?)? = null
    private val known = HashMap<String, String>()

    val isOn get() = find != null || RomanLevels.isNumber

    /** [find] gives what stands for a whole word, or null to leave it. After a change of its mind call [forget]. */
    fun replace(scope: Scope, find: (String) -> String?) {
        this.find = find
        forget()
        scope.onStop {
            this.find = null
            forget()
        }
    }

    fun forget() = known.clear()

    fun change(text: String): String {
        val find = find ?: return text
        known[text]?.let { return it }
        var out: StringBuilder? = null
        var done = 0
        words(text) { start, end ->
            val new = find(text.substring(start, end)) ?: return@words
            out = (out ?: StringBuilder()).append(text, done, start).append(new)
            done = end
        }
        val new = out?.append(text, done, text.length)?.toString() ?: text
        if (known.size >= MOST) known.clear()
        known[text] = new
        return new
    }

    /** Levels are numbers here too. What has no style, a [String], is what somebody types, or ours. */
    fun change(text: FormattedCharSequence): FormattedCharSequence {
        val find = find
        val hasLevel = RomanLevels.isNumber && text !is AsWritten && NumeralSearch().isIn(text)
        if (find == null && !hasLevel) return text
        val chars = StringBuilder()
        val styles = ArrayList<Style>()
        text.accept { _, style, code ->
            chars.appendCodePoint(code)
            repeat(Character.charCount(code)) { styles += style }
            true
        }
        val new = mutableListOf<LevelAt>()
        if (hasLevel) new += RomanLevels.find(chars.toString()).filterNot { styles[it.from].isSpecial() }
        if (find != null) {
            words(chars) { start, end -> find(chars.substring(start, end))?.let { new += NewWords(start, end, it) } }
        }
        if (new.isEmpty()) return text
        val parts = ArrayList<FormattedCharSequence>()
        var done = 0
        for (part in new.sortedBy { it.from }) {
            if (part.from < done) continue
            copy(chars, styles, parts, done until part.from)
            parts += FormattedCharSequence.forward(part.words, styles[part.from])
            done = part.until
        }
        copy(chars, styles, parts, done until chars.length)
        return FormattedCharSequence.composite(parts)
    }

    private fun Style.isSpecial() = isObfuscated || isStrikethrough

    private fun copy(chars: CharSequence, styles: List<Style>, to: MutableList<FormattedCharSequence>, range: IntRange) {
        var start = range.first
        while (start <= range.last) {
            var end = start + 1
            while (end <= range.last && styles[end] == styles[start]) end++
            to += FormattedCharSequence.forward(chars.substring(start, end), styles[start])
            start = end
        }
    }

    /** A letter behind `§` is a colour and not the start of a word. */
    private inline fun words(text: CharSequence, each: (Int, Int) -> Unit) {
        var i = 0
        while (i < text.length) {
            if (text[i] == '§') {
                i += 2
            } else if (!text[i].isWord()) {
                i++
            } else {
                val start = i
                while (i < text.length && text[i].isWord()) i++
                if (i - start in 2..16) each(start, i)
            }
        }
    }

    private fun Char.isWord() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_'

    private const val MOST = 4096
}
