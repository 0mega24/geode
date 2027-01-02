package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import java.util.concurrent.ConcurrentHashMap

/** Other words on the screen than the game has. Only what is drawn changes, so all that reads the text still sees it. */
object TextReplacements {
    private var find: ((String) -> String?)? = null
    private val known = HashMap<String, String>()

    /** The game keeps a finished text as long as it stays the same, so each is worked out once and not in each frame. */
    private val drawn = ConcurrentHashMap<FormattedCharSequence, FormattedCharSequence>()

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

    fun forget() {
        known.clear()
        drawn.clear()
    }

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

    /** Here levels become numbers too. A [String] has no style: somebody types it, or it is ours. */
    fun change(text: FormattedCharSequence): FormattedCharSequence {
        if (!isOn) return text
        drawn[text]?.let { return it }
        if (drawn.size >= MOST) drawn.clear()
        return changed(text).also { drawn[text] = it }
    }

    private fun changed(text: FormattedCharSequence): FormattedCharSequence {
        val find = find
        val hasLevel = RomanLevels.isNumber && text !is AsWritten && NumeralSearch().isIn(text)
        if (find == null && !hasLevel) return text
        val letters = Letters(text)
        val new = mutableListOf<NewWords>()
        if (hasLevel) new += RomanLevels.find("${letters.all}").filterNot { letters.isSpecial(it.from) }
        if (find != null) {
            words(letters.all) { from, until ->
                find(letters.all.substring(from, until))?.let { new += NewWords(from, until, it) }
            }
        }
        return if (new.isEmpty()) text else letters.with(new.sortedBy { it.from })
    }

    /** The letters of a text, each with its style. */
    private class Letters(text: FormattedCharSequence) {
        val all = StringBuilder()
        private val styles = ArrayList<Style>()

        init {
            text.accept { _, style, code ->
                all.appendCodePoint(code)
                repeat(Character.charCount(code)) { styles += style }
                true
            }
        }

        /** One that flickers or is crossed out. */
        fun isSpecial(at: Int) = styles[at].isObfuscated || styles[at].isStrikethrough

        fun with(new: List<NewWords>): FormattedCharSequence {
            val parts = ArrayList<FormattedCharSequence>()
            var done = 0
            for (part in new) {
                if (part.from < done) continue
                copy(parts, done, part.from)
                parts += FormattedCharSequence.forward(part.words, styles[part.from])
                done = part.until
            }
            copy(parts, done, all.length)
            return FormattedCharSequence.composite(parts)
        }

        private fun copy(to: MutableList<FormattedCharSequence>, from: Int, until: Int) {
            var start = from
            while (start < until) {
                var end = start + 1
                while (end < until && styles[end] == styles[start]) end++
                to += FormattedCharSequence.forward(all.substring(start, end), styles[start])
                start = end
            }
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
