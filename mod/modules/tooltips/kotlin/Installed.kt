package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.plain
import dev.omega24.geode.game.PetInfo
import net.minecraft.nbt.CompoundTag

/** The ids of what is in an item. The lore shows a sign or a name, the hidden data says which thing it is. */
class Installed(private val data: CompoundTag) {
    /** One for each slot such as `§9[§a…§9]`; null for an empty one, which has a dark frame. */
    fun gems(slots: List<String>): List<String?> {
        val gems = data.getCompoundOrEmpty("gems")
        val left = gems
            .keySet()
            .filter { KEY.matches(it) }
            .sorted()
            .toMutableList()
        return slots.map { slot ->
            if (slot.startsWith("§8")) return@map null
            Boosters.item(slot)?.let { return@map it }
            val type = slot.plain.getOrNull(1)?.let(Signs::gem)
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

    private fun held() = PetInfo(data).text("heldItem")

    private companion object {
        val KEY = Regex("""[A-Z]+_\d+""")
    }
}
