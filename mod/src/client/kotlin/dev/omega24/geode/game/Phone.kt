package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues

/** Whether Queen Mismyla, who lets you claim from afar, is on your Abiphone. */
object Phone {
    private const val QUEEN = "Queen Mismyla"
    private val TITLE by HypixelValues.pattern("menus.phone")
    private val COUNT by HypixelValues.pattern("menus.contacts")
    private val CALLABLE by HypixelValues.pattern("menus.callable")
    private val file = ProfileFile("contacts.json")

    /** What the player wants from a click on a commission that is done. */
    val HOW = listOf("call", "path", "nothing")
    var how = HOW[0]

    /** Null until you had the list open. */
    private val hasQueen get() = file.json[QUEEN]?.asBoolean

    internal fun start(scope: Scope) = with(scope) { Menus.filled.listen(::read) }

    private fun read(menu: FilledMenu) {
        if (!TITLE.matches(menu.title)) return
        val people = menu.slots.filter { it.lore.any(CALLABLE::matches) }.map { it.plainName }
        val all = menu.slots.firstNotNullOfOrNull { it.lore.firstNotNullOfOrNull(COUNT::find) }
        val has = has(people, all?.groupValues?.get(1)?.toInt()) ?: return
        if (has != hasQueen) file.change { addProperty(QUEEN, has) }
    }

    /** A search, a second page or a list that is still filled does not say that someone is missing. */
    fun has(people: List<String>, all: Int?) = when {
        QUEEN in people -> true
        people.size == all -> false
        else -> null
    }

    /**
     * What a click on a commission that is done runs, after CallMismyla of Skyblocker (LGPL-3.0); null for nothing. It
     * calls only when we saw her in the list: a call to someone you do not have does nothing but say so.
     */
    fun claim(how: String = this.how, hasQueen: Boolean? = this.hasQueen) = when {
        how == "nothing" -> null
        how == "call" && hasQueen == true -> "/call mismyla"
        else -> "/geode emissary"
    }
}
