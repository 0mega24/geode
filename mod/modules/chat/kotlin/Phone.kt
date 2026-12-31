package dev.omega24.geode.module.chat

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName

/** Whether Queen Mismyla, who lets you claim from afar, is on your Abiphone. */
class Phone {
    private val file = ProfileFile("contacts.json")

    /** Null until you had the list open. */
    val hasQueen get() = file.json[QUEEN]?.asBoolean

    fun read(menu: FilledMenu) {
        if (!TITLE.matches(menu.title)) return
        val people = menu.slots.filter { it.lore.any(CALLABLE::matches) }.map { it.plainName }
        val all = menu.slots.firstNotNullOfOrNull { it.lore.firstNotNullOfOrNull(COUNT::find) }
        val has = has(people, all?.groupValues?.get(1)?.toInt()) ?: return
        if (has != hasQueen) file.change { addProperty(QUEEN, has) }
    }

    companion object {
        private const val QUEEN = "Queen Mismyla"
        private val TITLE by HypixelValues.pattern("menus.phone")
        private val COUNT by HypixelValues.pattern("menus.contacts")
        private val CALLABLE by HypixelValues.pattern("menus.callable")

        /** A search, a second page or a list that is still filled does not say that someone is missing. */
        fun has(people: List<String>, all: Int?) = when {
            QUEEN in people -> true
            people.size == all -> false
            else -> null
        }

        /** What a click on `claim` runs, after CallMismyla of Skyblocker (LGPL-3.0); null for nothing. */
        fun claim(how: String, hasQueen: Boolean?) = when {
            how == "nothing" -> null
            how == "call" && hasQueen != false -> "/call mismyla"
            else -> "/geode emissary"
        }

        val HOW = listOf("path", "call", "nothing")
    }
}
