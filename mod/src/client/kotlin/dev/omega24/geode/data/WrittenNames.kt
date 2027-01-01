package dev.omega24.geode.data

import dev.omega24.geode.core.plain

/** Finds the item that a player wrote, each name once: a search goes through all items. Only for the game thread. */
class WrittenNames(private val catalog: Catalog) {
    private val small by lazy { catalog.names.mapKeys { it.key.lowercase() } }
    private val closest = HashMap<String, String?>()

    /** The id of the item with all of this [name], in small or big letters. */
    fun idOf(name: String) = small[name.plain.trim().lowercase()]

    /** The same, or else the first item that has [name] in its own. That there is none stays known too. */
    fun closest(name: String): String? {
        if (name !in closest) closest[name] = catalog.idOf(name) ?: catalog.find(name, 1).firstOrNull()?.id
        return closest[name]
    }
}
