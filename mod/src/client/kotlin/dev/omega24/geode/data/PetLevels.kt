package dev.omega24.geode.data

import com.google.gson.JsonObject
import dev.omega24.geode.game.Rarity

/**
 * How much experience the levels of a pet take, from `constants/pets.json` of the item data. A pet that is at its
 * highest level goes on in steps as large as its last one; the ladder is that of SkyHanni's PetUtils (LGPL-2.1).
 */
class PetLevels(private val json: JsonObject) {
    /** Where a pet is past its [highest] level: [now] of [step] to the next one. */
    class Past(val level: Int, val now: Long, val step: Long, val highest: Int)

    private val base = json.longs("pet_levels")

    /** Null for a pet that is not at its highest level yet, and for one that the data does not know. */
    fun past(type: String, rarity: Rarity, exp: Double): Past? {
        val own = json.getAsJsonObject("custom_pet_leveling")?.getAsJsonObject(type)
        val offset = (own?.getAsJsonObject("rarity_offset") ?: json.getAsJsonObject("pet_rarity_offset"))
            ?.get(rarity.name)
            ?.asInt ?: return null
        val highest = own?.get("max_level")?.asInt ?: 100
        val steps = (base + own?.longs("pet_levels").orEmpty()).drop(offset).take(highest - 1)
        if (steps.size < highest - 1) return null
        val reached = LevelSteps(steps).at(exp)
        val level = reached.level + 1
        return if (level < highest) null else Past(level, reached.now.toLong(), reached.step, highest)
    }
}
