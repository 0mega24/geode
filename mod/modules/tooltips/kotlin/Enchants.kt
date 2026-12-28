package dev.omega24.geode.module.tooltips

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import dev.omega24.geode.game.roman

/** The levels of all enchants, from SkyblockAddons (Fix3dll, LGPL-3.0). */
class Enchants private constructor(private val data: Data) {
    private class Data(val enchants: Map<String, Enchant>, val pools: List<Set<String>>)

    class Enchant(
        val name: String,
        /** The highest level of the enchanting table. */
        val good: Int,
        val max: Int,
        @SerializedName("on") val items: List<String>,
        val kind: String? = null,
        /** Where the item counts for an enchant that grows with use, and what each level needs. */
        val counter: String? = null,
        val steps: List<Int> = emptyList(),
    )

    private val byName = data.enchants.values.associateBy { it.name.lowercase() }

    /** Null when [coded] is no list of enchants. It has `§` colours; [top] is the one for the highest level. */
    fun color(coded: String, top: String? = null): String? {
        val parts = coded.replace(CODE, "").split(", ")
        val out = parts.map { part ->
            val (name, level) = ENCHANT.find(part.trim().removeSuffix(","))?.destructured ?: return null
            val enchant = byName[name.lowercase()] ?: return null
            color(enchant, roman(level) ?: return null, top) + "$name $level"
        }
        return out.joinToString("§7, ") + if (coded.trimEnd().endsWith(",")) "§7," else ""
    }

    private fun color(enchant: Enchant, level: Int, top: String?) = when {
        level >= enchant.max && top != null -> top
        level >= enchant.max -> if (enchant.kind == "ultimate") "§d§l" else "§6"
        enchant.kind == "ultimate" -> "§d"
        level > enchant.good -> "§5"
        level == enchant.good -> "§9"
        else -> "§7"
    }

    /** What fits on [type], such as `SWORD`, is not on it and does not exclude something that is. */
    fun missing(type: String, has: Set<String>, lore: List<String> = emptyList()): List<String> {
        val hasUltimate = has.any { data.enchants[it]?.kind == "ultimate" }
        val excluded = data.pools
            .filter { pool -> pool.any(has::contains) }
            .flatten()
            .toSet()
        return data.enchants
            .filter { (id, enchant) ->
                type in enchant.items && id !in has && id !in excluded && !(hasUltimate && enchant.kind == "ultimate")
            }.map { it.value.name }
            // The data does not have the right id for each enchant, but what you can read is on the item.
            .filter { name -> lore.none { it.contains("$name ", ignoreCase = true) } }
            .sorted()
    }

    /** Such as `Expertise 9: 5,500/10,000`, for those that are not at the top. */
    fun growing(levels: Map<String, Int>, count: (String) -> Int?) = levels.mapNotNull { (id, level) ->
        val enchant = data.enchants[id]
        val next = enchant?.steps?.getOrNull(level) ?: return@mapNotNull null
        val now = count(enchant.counter ?: return@mapNotNull null) ?: return@mapNotNull null
        "§7${enchant.name} ${level + 1}: §f${"%,d".format(now)}§7/${"%,d".format(next)}"
    }

    companion object {
        private val CODE = Regex("§.")
        private val ENCHANT = Regex("""^(.+) ([IVXLC]+|\d+)$""")

        fun load() = Enchants(
            Enchants::class.java
                .getResourceAsStream("/enchants.json")!!
                .reader()
                .use { Gson().fromJson(it, Data::class.java) },
        )
    }
}
