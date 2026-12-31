package dev.omega24.geode.module.souls

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName

/** What the two guide menus of Hypixel say about the souls that you have. The texts are from SkyHanni (LGPL-2.1). */
object Guide {
    private val FAIRY_MENU by HypixelValues.pattern("souls.fairy_menu")
    private val FAIRY_COUNT by HypixelValues.pattern("souls.fairy_count")
    private val ENIGMA_MENU by HypixelValues.pattern("souls.enigma_menu")
    private val ENIGMA by HypixelValues.pattern("souls.enigma")
    private val ENIGMA_MISSING by HypixelValues.pattern("souls.enigma_missing")

    class Entry(val name: String, val lore: List<String>)

    fun entries(menu: FilledMenu) = menu.slots.filter { !it.isEmpty }.map { Entry(it.plainName, it.lore) }

    /** The islands on which you have all fairy souls; which ones you have on the others is not in the menu. */
    fun complete(title: String, entries: List<Entry>): List<String> {
        if (!FAIRY_MENU.containsMatchIn(title)) return emptyList()
        return entries
            .filter { entry ->
                val count = entry.lore.firstNotNullOfOrNull { FAIRY_COUNT.find(it.plain) }
                count != null && count.groupValues[1] == count.groupValues[2]
            }.map { it.name.trim() }
    }

    /** The enigma souls of this page by name, and whether you have each. */
    fun enigmas(title: String, entries: List<Entry>): Map<String, Boolean> {
        if (!ENIGMA_MENU.containsMatchIn(title)) return emptyMap()
        return entries
            .mapNotNull { entry ->
                val (mark, name) = ENIGMA.find(entry.name)?.destructured ?: return@mapNotNull null
                val isMissing = entry.lore.any { ENIGMA_MISSING.containsMatchIn(it.plain) }
                if (mark.isEmpty() && !isMissing) null else name to !isMissing
            }.toMap()
    }
}
