package dev.omega24.geode.module.tooltips

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import dev.omega24.geode.data.SkyItem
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
        val steps: List<Int>? = null,
    )

    private val byName = data.enchants.values.associateByTo(HashMap()) { it.name.lowercase() }

    /** Those that are newer than our list, from the books in the item data, and levels that are new. */
    fun learn(items: Collection<SkyItem>) {
        val books = items.filter { it.vanilla == "minecraft:enchanted_book" }.mapNotNull { book ->
            book.lore.firstNotNullOfOrNull { ENCHANT.find(it.replace(CODE, "")) }?.let { found ->
                val (name, level) = found.destructured
                roman(level)?.let { name to it }
            }
        }
        for ((name, levels) in books.groupBy({ it.first }, { it.second })) {
            val old = byName[name.lowercase()]
            val max = levels.max()
            if (old == null) {
                byName[name.lowercase()] = Enchant(name, max, max, emptyList())
            } else if (max > old.max) {
                byName[name.lowercase()] = Enchant(old.name, old.good, max, old.items, old.kind, old.counter, old.steps)
            }
        }
    }

    /**
     * Null when [coded] is no list of enchants, or nobody knows any of them. It has `§` colours; [top] is the one for
     * the highest level. An enchant that is not known yet keeps the colour it has.
     */
    fun color(coded: String, top: String? = null): String? {
        val tail = COUNTER.find(coded)?.value ?: END.find(coded)?.value.orEmpty()
        val names = names(coded, isFirst = false) ?: return null
        val out = names.map { name -> paint(name, top) }
        if (names.all { find(it) == null }) return null
        return out.joinToString("§7, ") + if (tail.endsWith(",")) "§7," else tail
    }

    /** One enchant as [names] gives it, in the colour of its level. */
    fun paint(name: String, top: String? = null): String {
        val (enchant, level) = find(name) ?: return name
        return color(enchant, level, top) + name.replace(CODE, "")
    }

    private fun find(name: String): Pair<Enchant, Int>? {
        val (word, level) = ENCHANT.find(name.replace(CODE, ""))?.destructured ?: return null
        return (byName[word.lowercase()] ?: return null) to (roman(level) ?: return null)
    }

    private fun color(enchant: Enchant, level: Int, top: String?) = when {
        level >= enchant.max && top != null -> top
        level >= enchant.max -> if (enchant.kind == "ultimate") "§d§l" else "§6"
        enchant.kind == "ultimate" -> "§d"
        level > enchant.good -> "§5"
        level == enchant.good -> "§9"
        else -> "§7"
    }

    /**
     * The enchants of a line, each with its colour and without the number that Hypixel counts behind it; null when it is
     * no list of them. With [isFirst] one of them has to be known, below it a new one is seen by its form.
     */
    fun names(coded: String, isFirst: Boolean): List<String>? {
        var code = ""
        val names = coded.replace(COUNTER, "").split(", ").map { part ->
            val name = part.trim().replace(END, "")
            if (find(name) == null && !NEW.matches(name.replace(CODE, ""))) return null
            (if (name.startsWith('§')) name else code + name).also {
                code = CODES.findAll(part).lastOrNull()?.value ?: code
            }
        }
        return names.takeIf { !isFirst || names.any { find(it) != null } }
    }

    /** Which lines of the game, each with the id of its enchantment, name an enchant that [lore] names as well. */
    fun twice(game: Map<String, String>, lore: List<String>): Set<String> {
        val named = lore
            .flatMap { names(it, isFirst = true).orEmpty() }
            .mapTo(HashSet()) { it.replace(CODE, "").substringBeforeLast(' ').lowercase() }
        return game
            .filter { (line, id) ->
                (data.enchants[id]?.name ?: line.substringBeforeLast(' ')).lowercase() in named
            }.keys
    }

    /** What fits on [type], such as `SWORD`, is not on it and does not exclude something that is. */
    fun missing(type: String, has: Set<String>, lore: List<String> = emptyList()) = open(type, has, lore, false)

    /** An item has one ultimate: all that it could have, or none when it has one. */
    fun ultimates(type: String, has: Set<String>, lore: List<String> = emptyList()): List<String> {
        val names = data.enchants.filterValues { it.kind == "ultimate" }
        val isOn = names.any { (id, enchant) -> id in has || lore.any { "${enchant.name} " in it } }
        return if (isOn) emptyList() else open(type, has, lore, true)
    }

    private fun open(type: String, has: Set<String>, lore: List<String>, isUltimate: Boolean): List<String> {
        val excluded = data.pools
            .filter { pool -> pool.any(has::contains) }
            .flatten()
            .toSet()
        return data.enchants
            .filter { (id, enchant) ->
                type in enchant.items && id !in has && id !in excluded && isUltimate == (enchant.kind == "ultimate")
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
        private val CODES = Regex("(?:§.)+")
        private val END = Regex("(?:§.|,)+$")

        /** Such as the ores that Compact counts. */
        private val COUNTER = Regex("""(?<=[IVXLC]) (?:§.)*[\d,]*\d$""")
        private val NEW = Regex("""^[A-Z][\w'-]*(?: (?:of|the|[A-Z][\w'-]*))* [IVXLC]+$""")
        private val ENCHANT = Regex("""^(.+) ([IVXLC]+|\d+)$""")

        fun load() = Enchants(
            Enchants::class.java
                .getResourceAsStream("/enchants.json")!!
                .reader()
                .use { Gson().fromJson(it, Data::class.java) },
        )
    }
}
