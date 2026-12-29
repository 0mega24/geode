package dev.omega24.geode.module.tooltips

import com.google.gson.JsonParser
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Rarity
import net.minecraft.nbt.CompoundTag

/** The ids of what is in an item. The lore shows a sign or a name, the hidden data says which thing it is. */
class Installed(private val data: CompoundTag) {
    /** One for each slot such as `§9[§a…§9]`; null for an empty one. */
    fun gems(slots: List<String>): List<String?> {
        val gems = data.getCompoundOrEmpty("gems")
        val left = gems
            .keySet()
            .filter { KEY.matches(it) }
            .sorted()
            .toMutableList()
        return slots.map { slot ->
            // Only what is in it gives the frame a colour.
            if (slot.startsWith("§8")) return@map null
            Boosters.item(slot)?.let { return@map it }
            val type = Reader.plain(slot).getOrNull(1)?.let(Signs::gem)
            val key = left.find { it.substringBefore('_') == type } ?: left.find { gems.contains("${it}_gem") }
            left.remove(key ?: return@map null)
            val quality = gems.getString(key).orElse(null) ?: gems.getCompoundOrEmpty(key).getStringOr("quality", "")
            "${quality}_${gems.getStringOr("${key}_gem", key.substringBefore('_'))}_GEM"
        }
    }

    /** [kind] is the word that the lore has for it, such as `Engine`. */
    fun part(kind: String): String? = when (kind) {
        "Tank" -> data.getStringOr("drill_part_fuel_tank", "")
        "Engine" -> data.getStringOr("drill_part_engine", "")
        "Module" -> data.getStringOr("drill_part_upgrade_module", "")
        "Hook", "Line", "Sinker" -> data.getCompoundOrEmpty(kind.lowercase()).getStringOr("part", "")
        "Held" -> held()
        else -> ""
    }.uppercase().ifEmpty { null }

    /** A pet does not write its rarity in every menu. */
    val tier get() = Rarity.entries.find { it.name == pet("tier") }

    private fun held() = pet("heldItem")

    fun pet(key: String) = try {
        val pet = JsonParser.parseString(data.getStringOr("petInfo", "{}")).asJsonObject
        pet[key]?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    } catch (e: RuntimeException) {
        log.warn("The pet does not say what it is: {}", e.message)
        ""
    }

    private companion object {
        val KEY = Regex("""[A-Z]+_\d+""")
    }
}
