package dev.omega24.geode.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.log
import dev.omega24.geode.core.plain
import dev.omega24.geode.core.withoutSign
import dev.omega24.geode.game.Rarity
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.math.abs

/** What a SkyBlock item is. [nbt] is in the old format of the data and is only read when a stack is made. */
class SkyItem(
    val id: String,
    val name: String,
    val lore: List<String>,
    val vanilla: String,
    val damage: Int,
    val nbt: String,
) {
    /** Mobs and people stand in the data as items too. */
    val isBeing = BEINGS.any(id::endsWith)

    /** One enchantment on one level. */
    val isBook get() = vanilla == BOOK && ';' in id
    val isPet get() = name.contains("[Lvl")
    val rarity get() = lore.asReversed().firstNotNullOfOrNull { Rarity.read(it.plain) }

    companion object {
        const val BOOK = "minecraft:enchanted_book"
        private val BEINGS = listOf("_NPC", "_MONSTER", "_BOSS", "_MINIBOSS", "_ANIMAL", "_SC", "_CREATURE")
    }
}

/** What a gem gives: by its quality, such as `FINE`, a number for each rarity of the item that it is in. */
class Gem(val stat: String, val gives: Map<String, Map<Rarity, String>>)

/** All items and recipes of the NotEnoughUpdates data, which its community keeps up to date (MIT licence). */
class Catalog(
    val items: Map<String, SkyItem>,
    val groups: Map<String, List<String>>,
    recipes: List<Recipe>,
    /** The ids of all that the museum takes, each piece of a set on its own. */
    val museum: Set<String> = emptySet(),
    /** By the type of the gem, such as `RUBY`. */
    val gems: Map<String, Gem> = emptyMap(),
    /** The colours of each dye by its id, as `0xRRGGBB`: one, or all that it runs through. */
    val dyes: Map<String, List<Int>> = emptyMap(),
    val pets: PetLevels? = null,
) {
    private val made = HashMap<String, MutableList<Recipe>>()
    private val used = HashMap<String, MutableList<Recipe>>()
    private val shards = items.values
        .filter { it.id.startsWith("ATTRIBUTE_SHARD_") }
        .associate { it.name.plain to it.id }

    init {
        for (recipe in recipes) {
            recipe.outputs
                .map { it.id }
                .distinct()
                .forEach { made.getOrPut(it, ::mutableListOf).add(recipe) }
            (recipe.inputs.mapNotNull { it?.id } + listOfNotNull(recipe.by)).distinct().forEach {
                used.getOrPut(it, ::mutableListOf).add(recipe)
            }
        }
    }

    fun recipesFor(id: String): List<Recipe> = made[id].orEmpty()

    fun usesOf(id: String): List<Recipe> = used[id].orEmpty()

    /** What it is pressed from, all the way down, and how many of that are in one: 160 diamonds. */
    fun raw(id: String): Amount {
        var at = Amount(id)
        // Deeper would be a circle in the data.
        repeat(DEEPEST) { at = part(at.id)?.let { Amount(it.id, it.count * at.count) } ?: return at }
        return at
    }

    /** The form that [id] is pressed into, and how many go into it. Sugar cane is sugar rather than paper. */
    fun pressed(id: String): Amount? = usesOf(id)
        .flatMap { it.outputs }
        .mapNotNull { out -> part(out.id)?.takeIf { it.id == id }?.let { Amount(out.id, it.count) } }
        .minByOrNull { abs(it.count - USUAL) }

    /** The names of all that is crafted from only [name], as a compactor does it. */
    fun compacted(name: String): List<String> {
        val id = idOf(name) ?: return emptyList()
        return usesOf(id)
            .filter { it.kind == Recipe.RecipeKind.CRAFTING && it.inputs.all { part -> part == null || part.id == id } }
            .flatMap { it.outputs }
            .mapNotNull { items[it.id]?.name?.plain?.withoutSign }
    }

    /** The names of all that [name] is crafted from. */
    fun parts(name: String): Set<String> = idOf(name)
        ?.let(::recipesFor)
        .orEmpty()
        .filter { it.kind == Recipe.RecipeKind.CRAFTING }
        .flatMap { it.inputs.filterNotNull() }
        .mapNotNull { items[it.id]?.name?.plain?.withoutSign }
        .toSet()

    /** Enchanted items and gems are made of many of one thing; a pickaxe or a block is not. */
    private fun part(id: String): Amount? = recipesFor(id).firstNotNullOfOrNull { recipe ->
        val parts = recipe.inputs.filterNotNull().filter { it.id != COINS }
        val each = parts.sumOf { it.count } / (recipe.outputs.firstOrNull()?.count ?: 1)
        val isPressed =
            recipe.kind == Recipe.RecipeKind.CRAFTING && each >= MANY && parts.distinctBy { it.id }.size == 1
        if (isPressed && isStuff(id)) Amount(parts[0].id, each) else null
    }

    private fun isStuff(id: String) = id.startsWith("ENCHANTED_") || id.endsWith("_GEM")

    private val names by lazy {
        items.values.filter { !it.isBeing }.associate { nameOf(it) to it.id }
    }

    /** The name that [idOf] knows it by. */
    fun nameOf(item: SkyItem) =
        item.name.plain.withoutSign
            .replace(LEVEL, "") + if (item.isPet) " Pet" else ""

    /** Null for a name that no item has. */
    fun idOf(name: String) = names[name.plain.trim().withoutSign]

    private val smallNames by lazy { names.mapKeys { it.key.lowercase() } }

    /** The same for a name in small or big letters. */
    fun idOfWritten(name: String) = smallNames[
        name.plain
            .trim()
            .withoutSign
            .lowercase(),
    ]

    private val closest = HashMap<String, String?>()

    /**
     * The item with this name, or the first that [find] has for it. It stays known, also that there is none: a search
     * goes through all items. Only for the game thread.
     */
    fun closest(name: String): String? {
        if (name !in closest) closest[name] = idOf(name) ?: find(name, 1).firstOrNull()?.id
        return closest[name]
    }

    private val people by lazy {
        items.values.filter { it.id.endsWith("_NPC") }.associate {
            it.name.plain.removeSuffix(" (NPC)") to it.id
        }
    }

    /** The head of someone who stands around on an island. */
    fun npc(name: String) = people[name]

    /** Items with [part] in their name; those that start with it come first. */
    fun find(part: String, most: Int): List<SkyItem> = items.values
        .asSequence()
        .filter { !it.isBeing }
        .map { it.name.plain.replace(LEVEL, "") to it }
        .filter { (name, _) -> name.contains(part, ignoreCase = true) }
        .distinctBy { (name, _) -> name }
        .sortedWith(compareBy({ (name, _) -> !name.startsWith(part, ignoreCase = true) }, { (name, _) -> name.length }))
        .take(most)
        .map { it.second }
        .toList()

    /** Shards in a menu do not say which one they are, only their name does. */
    fun shard(name: String) = shards[name.plain.trim()]

    companion object {
        const val COINS = "SKYBLOCK_COIN"
        private const val MANY = 32
        private const val USUAL = 160
        private const val DEEPEST = 4
        private val LEVEL = Regex("""^\[Lvl [^]]+] """)
        private val GRID = listOf("A1", "A2", "A3", "B1", "B2", "B3", "C1", "C2", "C3")
        private const val COLOR = 2
        private val ENCHANTMENT = Regex("""^[A-Z].* (?:[IVXLC]+|\d+)$""")
        private val PLACEHOLDER = Regex("""\{(\w+)}""")
        private val PET_TIERS = listOf("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC")

        /** Reads the zip as it comes from GitHub. Nothing is unpacked to the disk. */
        fun read(file: Path): Catalog =
            ZipFile(file.toFile()).use { zip ->
                val items = LinkedHashMap<String, SkyItem>()
                val recipes = mutableListOf<Recipe>()
                val files = zip.entries().asSequence().associateBy { it.name.substringAfter('/') }

                fun json(path: String) =
                    files[path]?.let {
                        zip
                            .getInputStream(it)
                            .bufferedReader()
                            .use(JsonParser::parseReader)
                            .asJsonObject
                    }
                val pets = json("constants/petnums.json") ?: JsonObject()
                for (path in files.keys) {
                    if (!path.startsWith("items/") || !path.endsWith(".json")) continue
                    tried(path) {
                        val item = json(path)!!
                        val read = item(item, pets)
                        items[read.id] = read
                        recipes += recipes(item, read)
                    }
                }

                fun <T> constants(name: String, read: (JsonObject) -> T) =
                    "constants/$name.json".let { path -> tried(path) { json(path)?.let(read) } }
                val stars = constants("essencecosts") { all -> each(all) { StarCosts.read(it.asJsonObject) } }.orEmpty()
                Catalog(
                    items,
                    constants("parents", ::groups).orEmpty(),
                    recipes + stars.filterKeys(items::contains).flatMap { (id, costs) -> costs.recipes(id) },
                    constants("museum", ::museum).orEmpty(),
                    constants("gemstones", ::gems).orEmpty(),
                    constants("dyes", ::dyes).orEmpty(),
                    constants("pets", ::PetLevels),
                )
            }

        /** One thing in a form that we do not know must not cost all the others. */
        private fun <T> tried(what: String, read: () -> T): T? = try {
            read()
        } catch (e: RuntimeException) {
            log.warn("{} could not be read: {}", what, e.toString())
            null
        }

        private fun <T : Any> each(json: JsonObject?, read: (JsonElement) -> T): Map<String, T> =
            json
                ?.entrySet()
                .orEmpty()
                .mapNotNull { (id, value) -> tried(id) { id to read(value) } }
                .toMap()

        private fun groups(json: JsonObject) = each(json) { all -> all.asJsonArray.map { it.asString } }

        private fun gems(json: JsonObject) =
            each(json.getAsJsonObject("gemstoneTypes")) { gem ->
                val gives = gem.asJsonObject.getAsJsonObject("stats")
                Gem(
                    gem.asJsonObject.text("statName"),
                    gives.entrySet().associate { (quality, numbers) ->
                        val all = numbers.asJsonObject
                        quality to
                            Rarity.entries
                                .filter { all.has(it.name) }
                                .associateWith { all[it.name].asBigDecimal.stripTrailingZeros().toPlainString() }
                    },
                )
            }

        private fun dyes(json: JsonObject): Map<String, List<Int>> {
            fun colors(value: JsonElement) = (if (value.isJsonArray) value.asJsonArray.toList() else listOf(value))
                .map { it.asString.removePrefix("#").toInt(16) }
            return each(json.getAsJsonObject("static"), ::colors) + each(json.getAsJsonObject("animated"), ::colors)
        }

        private fun museum(json: JsonObject): Set<String> {
            val sets = json.getAsJsonObject("sets_to_items") ?: return emptySet()
            val all = json
                .getAsJsonObject("items")
                .entrySet()
                .flatMap { it.value.asJsonArray }
                .map { it.asString }
            return all.flatMapTo(HashSet()) { sets.getAsJsonArray(it)?.map(JsonElement::getAsString) ?: listOf(it) }
        }

        private fun JsonObject.text(key: String) = get(key)?.takeIf(JsonElement::isJsonPrimitive)?.asString.orEmpty()

        private fun JsonObject.list(key: String) = getAsJsonArray(key)?.toList().orEmpty()

        private fun JsonObject.number(key: String) = get(key)?.takeIf(JsonElement::isJsonPrimitive)?.asLong ?: 0

        private fun item(json: JsonObject, pets: JsonObject): SkyItem {
            val id = json.text("internalname")
            val numbers = petNumbers(id, pets)

            fun fill(line: String) =
                if ('{' in line) line.replace(PLACEHOLDER) { numbers[it.groupValues[1]] ?: it.value } else line
            val name = fill(json.text("displayname"))
            val lore = json.list("lore").map { fill(it.asString) }
            val vanilla = json.text("itemid")
            return SkyItem(
                id,
                if (vanilla == SkyItem.BOOK) book(name, lore) else name,
                lore,
                vanilla,
                json.number("damage").toInt(),
                json.text("nbttag"),
            )
        }

        /** The data calls each one "Enchanted Book"; the enchantment stands in its text, above what it does. */
        private fun book(name: String, lore: List<String>) =
            lore.map { it.plain }.firstOrNull(ENCHANTMENT::matches)?.let { name.take(COLOR) + it } ?: name

        /** The data keeps the numbers of a pet apart from its text; the best level is what you want to see. */
        private fun petNumbers(id: String, pets: JsonObject): Map<String, String> {
            val tier = PET_TIERS.getOrNull(id.substringAfter(';', "").toIntOrNull() ?: -1) ?: return emptyMap()
            val levels = pets.getAsJsonObject(id.substringBefore(';'))?.getAsJsonObject(tier) ?: return emptyMap()
            val best = levels.keySet().mapNotNull(String::toIntOrNull).maxOrNull() ?: return emptyMap()
            val numbers = levels.getAsJsonObject("$best") ?: return emptyMap()

            fun show(value: JsonElement) = value.asBigDecimal.stripTrailingZeros().toPlainString()
            return numbers
                .getAsJsonObject("statNums")
                ?.entrySet()
                .orEmpty()
                .associate { it.key to show(it.value) } +
                numbers.list("otherNums").mapIndexed { i, value -> "$i" to show(value) } + ("LVL" to "$best")
        }

        private fun recipes(json: JsonObject, item: SkyItem): List<Recipe> {
            val all = json.list("recipes").map { it.asJsonObject } + listOfNotNull(json.getAsJsonObject("recipe"))
            return all.mapNotNull { recipe(it, item, json.text("crafttext")) }
        }

        private fun recipe(json: JsonObject, item: SkyItem, needs: String): Recipe? {
            val made = Amount(
                json.text("overrideOutputId").ifEmpty { item.id },
                json.number("count").coerceAtLeast(1),
            )
            return when (json.text("type")) {
                "", "crafting" -> {
                    val grid = GRID.map { amount(json.text(it)) }
                    if (grid.all { it == null }) {
                        null
                    } else {
                        Recipe(
                            Recipe.RecipeKind.CRAFTING,
                            grid,
                            listOf(made),
                            note = needs,
                        )
                    }
                }

                "forge" -> {
                    val inputs = json.list("inputs").map { amount(it.asString) }
                    val note =
                        listOf(time(json.number("duration")), needs).filter(String::isNotEmpty).joinToString("  ")
                    Recipe(Recipe.RecipeKind.FORGE, inputs, listOf(made), note = note)
                }

                "npc_shop" -> {
                    val result = amount(json.text("result")) ?: return null
                    val cost = json.list("cost").map { amount(it.asString) }
                    Recipe(Recipe.RecipeKind.SHOP, cost, listOf(result), item.name, coins(cost), item.id)
                }

                "trade" -> {
                    val result = amount(json.text("result")) ?: return null
                    val cost = listOf(amount(json.text("cost")))
                    Recipe(Recipe.RecipeKind.SHOP, cost, listOf(result), item.name, coins(cost), item.id)
                }

                "katgrade" -> {
                    val output = amount(json.text("output")) ?: return null
                    val coins = Amount(COINS, json.number("coins"))
                    val inputs = listOf(amount(json.text("input"))) + json.list("items").map { amount(it.asString) }
                    val note = listOf(time(json.number("time")), coins(listOf(coins))).filter(String::isNotEmpty)
                    Recipe(Recipe.RecipeKind.KAT, inputs + coins, listOf(output), note = note.joinToString("  "))
                }

                "drops" -> {
                    val drops = json.list("drops").mapNotNull { drop ->
                        if (drop.isJsonPrimitive) return@mapNotNull amount(drop.asString)
                        val it = drop.asJsonObject
                        val chance = it.text("chance").let { c -> if (c.isEmpty()) c else "§7Chance: §a$c" }
                        val notes = listOf(chance) + it.list("extra").map(JsonElement::getAsString)
                        amount(it.text("id"))?.copy(note = notes.filter(String::isNotEmpty).joinToString("\n"))
                    }
                    Recipe(Recipe.RecipeKind.DROPS, listOf(Amount(item.id)), drops, json.text("name"), gains(json))
                }

                else -> {
                    null
                }
            }
        }

        /** A slot has no room for a price, so it stands below in words. */
        fun coins(cost: List<Amount?>): String {
            val sum = cost.filterNotNull().filter { it.id == COINS }.sumOf { it.count }
            return if (sum > 0) "${grouped(sum)} coins" else ""
        }

        private fun gains(json: JsonObject) =
            listOf("level" to "level", "coins" to "coins", "combat_xp" to "Combat XP", "fishing_xp" to "Fishing XP")
                .filter { json.number(it.first) > 0 }
                .joinToString("  ") { (key, name) ->
                    val number = grouped(json.number(key))
                    if (key == "level") "$name $number" else "$number $name"
                }

        /** Such as `VINESAP:2`; the number may have a fraction, and may be missing. */
        fun amount(text: String): Amount? {
            if (text.isEmpty()) return null
            val count = text.substringAfterLast(':', "").toDoubleOrNull() ?: return Amount(text)
            return Amount(text.substringBeforeLast(':'), count.toLong().coerceAtLeast(1))
        }

        fun time(seconds: Long): String {
            if (seconds <= 0) return ""
            val parts = listOf("d" to seconds / 86_400, "h" to seconds / 3600 % 24, "m" to seconds / 60 % 60) +
                ("s" to seconds % 60)
            return parts.filter { it.second > 0 }.joinToString(" ") { "${it.second}${it.first}" }
        }
    }
}
