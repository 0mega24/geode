package dev.omega24.geode.module.rules

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.game.ChatSource

/** The list in the settings: a part of a message, or `*` for all, and where it comes from. */
class Hidden {
    private var from = ""
    private var rules = emptyList<Rule>()

    /** Whether one of the rows in [text] hides this message of the server. */
    fun has(text: String, plain: String): Boolean {
        if (text != from) {
            from = text
            rules = rows(text).map { (find, source) -> Rule(find, Action.HIDE, from = source) }
        }
        return rules.any { it.read(plain, "", "") != null }
    }

    companion object {
        private const val ANY = "any"
        val ROWS =
            ListSetting("Add a text, * for all", Kind.Choice(listOf(ANY) + ChatSource.entries.map { it.word }), ANY)

        /** `*` without a source is not finished yet: nobody wants all of the chat gone. */
        private fun rows(text: String) = ROWS
            .split(text)
            .map(ROWS::read)
            .map { it.first to ChatSource.named(it.second) }
            .filter { (find, source) -> find != Rule.ALL || source != null }

        /** What is hidden of the lines that other mods and we write. The server knows nothing of them. */
        fun ofMods(text: String) =
            rows(text).filter { (_, source) -> source == null || source == ChatSource.MODS }.map { it.first }
    }
}
