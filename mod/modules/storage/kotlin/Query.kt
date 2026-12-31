package dev.omega24.geode.module.storage

import dev.omega24.geode.game.roman
import net.minecraft.nbt.CompoundTag

/** What you look for: all the words, in any order, in the name of an item, and with [readsLore] in each of its lines. */
class Query(text: String, private val readsLore: Boolean) {
    private val words = text.lowercase().split(' ').filter { it.isNotEmpty() }
    val isEmpty get() = words.isEmpty()

    fun finds(text: String): Boolean {
        val low = text.lowercase()
        return words.all { it in low }
    }

    fun finds(name: String, data: CompoundTag, lore: List<String>) =
        finds(name) || inside(data, lore).any { finds("$name $it") } || (readsLore && lore.any(::finds))

    companion object {
        /** All books have one name, and that of a shard says the mob and not what it gives. */
        private val INSIDE = mapOf("ENCHANTED_BOOK" to "enchantments", "ATTRIBUTE_SHARD" to "attributes")
        private val LEVEL = Regex("""^.+ ([IVXLC]+|\d+)$""")

        /**
         * `Looting VI 6` for each enchant of a book. The data has other names than the game, such as `looting_new` and
         * `syphon` for Drain, so it only tells the levels, and the lines of the item with such a level have the names.
         */
        private fun inside(data: CompoundTag, lore: List<String>): List<String> {
            val held = data.getCompoundOrEmpty(INSIDE[data.getStringOr("id", "")] ?: return emptyList())
            val levels = held.keySet().map { held.getIntOr(it, 0) }
            return lore.flatMap { it.split(", ") }.mapNotNull { name ->
                val level = LEVEL.find(name)?.let { roman(it.groupValues[1]) }
                if (level in levels) "$name $level" else null
            }
        }
    }
}
