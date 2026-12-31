package dev.omega24.geode.module.tooltips

import com.google.gson.Gson
import dev.omega24.geode.core.plain
import net.minecraft.nbt.CompoundTag

/**
 * What makes foraging gear better, two tiers of each. Hypixel shows only a sign for each one, in the colour of its
 * tier. How much it gives stands in green brackets behind its stat, but not for all of them and never on the booster
 * itself: for these there is a list, with the numbers of the SkyBlock wiki from November 2026.
 */
object Boosters {
    private class Data(val kinds: Map<String, List<String>>, val boosters: Map<String, Booster>)

    private class Booster(
        val sign: String,
        val name: String,
        /** Whose sign stands for it. */
        val stat: String,
        val unit: String,
        /** Its item for each tier. */
        val items: List<String>,
        /** For each kind of gear what each tier gives. */
        val gives: Map<String, List<String>>,
    ) {
        fun give(kind: String?, tier: Int) =
            gives[kind]?.getOrNull(tier - 1)?.let { "${COLORS[tier - 1]}+$it$unit" }
    }

    private val data: Data =
        Boosters::class.java.getResourceAsStream("/boosters.json")!!.reader().use {
            Gson().fromJson(it, Data::class.java)
        }

    /** Common and Uncommon. */
    private val COLORS = listOf("§f", "§a")
    private val SIGN = Regex("""(§.)([^§/\s])""")
    private val GIVEN = Regex("""§2\((\+[\d,.]+%?)\)""")

    /** [type] is what stands behind the rarity, such as `AXE`. */
    private fun kind(type: String?) = data.kinds.entries
        .find { type in it.value }
        ?.key

    private fun signs(line: String) = SIGN.findAll(line.substringAfter(": ")).map {
        it.groupValues[1] to it.groupValues[2]
    }

    /** `Boosters: ⎋/ꕮ` as a stat for each of them. [lines] are all of the item. */
    fun numbers(line: String, lines: List<String>, type: String?): List<String> = signs(line)
        .map { (color, sign) ->
            val booster = data.boosters.values.find { it.sign == sign } ?: return@map "$sign: $color$sign"
            val own = lines
                .find { it.plain.startsWith("${booster.stat}: ") }
                ?.let { GIVEN.find(it)?.groupValues?.get(1) }
            val give = own?.let { color + it } ?: booster.give(kind(type), COLORS.indexOf(color) + 1)
            "${booster.stat}: ${give ?: color}"
        }.toList()

    /** The same line as slots, as those of gems. */
    fun slots(line: String) = signs(line).map { (color, sign) -> "$color[$color$sign$color]" }.toList()

    /** The item in a slot of [slots]; null for any other. */
    fun item(slot: String): String? {
        val (color, sign) = SLOT.matchEntire(slot)?.destructured ?: return null
        return data.boosters.values
            .find { it.sign == sign }
            ?.items
            ?.getOrNull(COLORS.indexOf(color))
    }

    /** What the booster [id] gives on each kind of gear, as stats; empty for any other item. */
    fun gives(id: String): List<String> {
        val booster = data.boosters.values.find { id in it.items } ?: return emptyList()
        val tier = booster.items.indexOf(id) + 1
        return booster.gives.keys.map { "§7On $it: ${booster.give(it, tier)}" }
    }

    /**
     * Those that are not on the item yet, and what the next tier would give. An item from before there were tiers has
     * only a list of names. Not all armor is for foraging, and only one that has a booster says so; all axes are.
     */
    fun advice(item: CompoundTag, type: String?): List<List<String>> {
        val kind = kind(type) ?: return emptyList()
        val old = item.getListOrEmpty("boosters").mapNotNull { it.asString().orElse(null) }.associateWith { 1 }
        val on = item.getCompoundOrEmpty("booster_tiers").let { all ->
            old + all.keySet().associateWith { all.getIntOr(it, 0) }
        }
        if (on.isEmpty() && kind != "axes") return emptyList()
        val (missing, others) = data.boosters.entries.partition { it.key !in on }
        val better = others.filter { (id, booster) -> booster.give(kind, on.getValue(id) + 1) != null }

        fun list(title: String, all: List<Map.Entry<String, Booster>>) =
            if (all.isEmpty()) {
                emptyList()
            } else {
                listOf(
                    "$title: " + all.joinToString("§7, ") { (id, booster) ->
                        val tier = on[id] ?: 0
                        val now = booster.give(kind, tier)?.let { "$it §8→ " }.orEmpty()
                        "§7${booster.sign} ${booster.name} $now${booster.give(kind, tier + 1)}"
                    },
                )
            }
        return listOf(list("§cMissing", missing), list("§aNext tier", better))
    }

    private val SLOT = Regex("""(§.)\[§.(.)§.]""")
}
