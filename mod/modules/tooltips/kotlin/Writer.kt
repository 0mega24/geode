package dev.omega24.geode.module.tooltips

import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.PetLevels
import dev.omega24.geode.data.Values
import dev.omega24.geode.game.Rarity
import net.minecraft.nbt.CompoundTag

/** What of a tooltip you can change besides its look. */
class Choices(
    val look: Look,
    /** Without a key, and with Alt. */
    val short: Way = Way(),
    val whole: Way = Way.ALT,
    val colors: Boolean = true,
    val chroma: Boolean = true,
    val petLevel: Boolean = true,
    val gemStats: Boolean = true,
    val dyeColors: Boolean = true,
    val growing: Boolean = true,
    val missing: Boolean = true,
    val boosters: Boolean = true,
    val told: Boolean = true,
)

/** An item as Hypixel sends it. [lines] are its name and its lore. */
class Item(
    val lines: List<String>,
    val data: CompoundTag,
    /** The lines that the game writes for its own enchantments. [twice] are those that stand in the lore as well. */
    val games: Set<String> = emptySet(),
    val twice: Set<String> = emptySet(),
) {
    val id = data.getStringOr("id", "")

    /** Its lines, without those that stand there [twice]. */
    val once get() = twice.toMutableSet().let { left -> lines.filterNot { left.remove(plain(it)) } }
    val enchants: Map<String, Int> =
        data.getCompoundOrEmpty("enchantments").let { all -> all.keySet().associateWith { all.getIntOr(it, 0) } }
}

/** Turns an item into the lines of its card. All rules about what stands there are here and in [View]. */
class Writer(private val enchants: Enchants, private val catalog: () -> Catalog?) {
    private val reader = Reader(enchants)

    /** The lines without a key and with the one for the whole item. */
    class Written(val short: List<Line>, val whole: List<Line>, val rarity: Rarity?, val chroma: Chroma)

    /** [own] are lines of ours, each for its section; [isAdvice] when they say what you can do with the item. */
    fun write(item: Item, choices: Choices, own: List<Block> = emptyList(), isAdvice: Boolean = false): Written {
        val isPet = item.id == "PET"
        val blocks = reader.read(item.once, item.games - item.twice, item.id.isNotEmpty(), isPet)
        val written = item.lines.asReversed().firstNotNullOfOrNull { Rarity.read(plain(it)) }
        val rarity = written ?: if (isPet) petRarity(item) else null
        val past = if (choices.petLevel && isPet && rarity != null) past(item, rarity) else null
        val colors = dye(item).takeIf { choices.dyeColors }
        val gem = if (choices.gemStats) gem(item) else null
        val gives = if (choices.gemStats) Boosters.gives(item.id) else emptyList()
        val ours = own + listOfNotNull(
            gem?.let { Block(Section.METER, listOf(it)) },
            gives.ifEmpty { null }?.let { Block(Section.STATS, it) },
        )
        val type = type(item.lines.map(::plain))

        fun all(isWhole: Boolean) = place(blocks, ours).map { block ->
            when {
                past != null -> {
                    level(block, past, isWhole)
                }

                colors != null && block.section == Section.NAME -> {
                    dyed(block)
                }

                block.section == Section.BOOSTERS && !isWhole && !isAdvice && choices.short.hasNumbers -> {
                    boosters(
                        block,
                        item,
                        type,
                    )
                }

                else -> {
                    block
                }
            }
        }
        // A pet in the menu of the pets does not say what it is.
        val kind = if (isPet && written == null && rarity != null) {
            listOf(Block(Section.RARITY, listOf("${LETTERS[rarity]}$rarity PET")))
        } else {
            emptyList()
        }
        val paint = { name: String ->
            if (choices.colors) enchants.paint(name, Chroma.CODE.takeIf { choices.chroma }) else name
        }
        // A book is about what its enchant does.
        val short = if (item.id == "ENCHANTED_BOOK") choices.short.copy(hasTexts = true) else choices.short
        val told: (Line) -> Line = { if (choices.told) Told.mark(it) else it }
        return Written(
            View(short, enchants, paint).short(all(isWhole = false) + kind).map(told),
            View(choices.whole, enchants, paint).whole(all(isWhole = true)).map(told),
            rarity,
            colors ?: Chroma.ALL,
        )
    }

    private fun boosters(block: Block, item: Item, type: String?) =
        Block(block.section, block.lines + Boosters.numbers(block.lines[0], item.lines, type), block.isApart)

    /** What you could still put on it. */
    fun advice(item: Item, choices: Choices): List<Block> {
        val lore = item.lines.drop(1).map(::plain)
        val kind = type(lore)
        val type = kind?.takeIf { choices.missing && item.enchants.isNotEmpty() }
        val growing = if (choices.growing) {
            enchants.growing(item.enchants) { key -> item.data.getInt(key).orElse(null) }
        } else {
            emptyList()
        }

        fun list(title: String, names: List<String>) =
            if (names.isEmpty()) emptyList() else listOf("$title: §7" + names.joinToString(", "))
        return listOf(
            growing,
            type?.let { list("§cMissing", enchants.missing(it, item.enchants.keys, lore)) }.orEmpty(),
            type?.let { list("§dOne ultimate", enchants.ultimates(it, item.enchants.keys, lore)) }.orEmpty(),
        ).plus(
            Boosters.advice(
                item.data,
                kind.takeIf {
                    choices.boosters
                },
            ),
        ).filter { it.isNotEmpty() }
            .map { Block(Section.ADVICE, it) }
    }

    /** `LEGENDARY DUNGEON SWORD` is a sword; what comes behind the rarity is the kind. */
    private fun type(lore: List<String>) = lore.asReversed().firstNotNullOfOrNull { line ->
        TYPE
            .find(line.trim())
            ?.groupValues
            ?.get(1)
            ?.removePrefix("SLAYER ")
            ?.replace(' ', '_')
    }

    /** Ours stand before the last lines of the item, and the date after them. */
    private fun place(item: List<Block>, ours: List<Block>): List<Block> {
        val last = item.indexOfFirst { it.section in BOTTOM }.let { if (it < 0) item.size else it }
        val (dates, others) = ours.partition { it.section == Section.DATE }
        return item.take(last) + others.sortedBy { it.section } + item.drop(last) + dates
    }

    /** What it can do is of the rarity that you see, which an item on the pet may have made higher. */
    private fun petRarity(item: Item) =
        LETTERS.entries.find { it.value == CODE.findAll(item.lines[0]).lastOrNull()?.value }?.key
            ?: Installed(item.data).tier

    private fun past(item: Item, rarity: Rarity): PetLevels.Past? {
        val pet = Installed(item.data)
        return catalog()?.pets?.past(pet.pet("type"), rarity, pet.pet("exp").toDoubleOrNull() ?: return null)
    }

    private fun level(block: Block, past: PetLevels.Past, isWhole: Boolean): Block {
        val head = block.lines[0]
        val text = plain(head)
        val level = PET_LEVEL.find(text)?.groupValues?.get(1)
        return when {
            block.section == Section.NAME && level != null && level != "${past.level}" -> {
                val name = head.replaceFirst("[Lvl $level]", "[Lvl ${past.level}]")
                Block(block.section, listOf(name) + if (isWhole) listOf("§8$text") else emptyList())
            }

            block.section == Section.METER && MAX_LEVEL.matches(text) -> {
                val share = past.now.toDouble() / past.step
                val full = (share * BAR).toInt()
                val ours = listOf(
                    "§7Progress to Level ${past.level + 1}: §e%.1f%%".format(share * 100),
                    "§a§m${" ".repeat(full)}§f§m${" ".repeat(BAR - full)}§e%,d§6/§e%,d".format(past.now, past.step),
                )
                Block(block.section, if (isWhole) block.lines + ours else ours, block.isApart)
            }

            else -> {
                block
            }
        }
    }

    /** Such as `Health +5 / 7 / 10`, for each rarity of the item that it is put in. */
    private fun gem(item: Item): String? {
        val (quality, type) = GEM.find(item.id)?.destructured ?: return null
        val gem = catalog()?.gems?.get(type) ?: return null
        val gives = gem.gives[quality]?.takeIf { it.isNotEmpty() } ?: return null
        val sign = Signs.letter(gem.stat)?.let { "$it${Signs.BESIDE}" }.orEmpty()
        return "§7$sign${gem.stat} " + gives.entries
            .joinToString("§8 / ") { (rarity, number) ->
                Paint.code(rarity.color) + number
            }.replaceFirst(Regex("(?<=^§x(?:§.){6})"), "+")
    }

    private fun dye(item: Item) =
        catalog()?.dyes?.get(item.id)?.let { all -> Chroma(all.map(Paint::readable)) }

    private fun dyed(block: Block) =
        Block(block.section, listOf(Chroma.CODE + plain(block.lines[0])), block.isApart)

    companion object {
        private val PET_LEVEL by Values.pattern("tooltips.pet_level")
        private val MAX_LEVEL by Values.pattern("tooltips.max_level")
        private val GEM by Values.pattern("tooltips.gem")
        private val CODE = Regex("§[0-9a-f]")
        private const val BAR = 100
        private val BOTTOM = setOf(Section.REFORGE, Section.SOULBOUND, Section.RARITY)

        /** The colour that the game has for a rarity. */
        val LETTERS = mapOf(
            Rarity.COMMON to "§f",
            Rarity.UNCOMMON to "§a",
            Rarity.RARE to "§9",
            Rarity.EPIC to "§5",
            Rarity.LEGENDARY to "§6",
            Rarity.MYTHIC to "§d",
            Rarity.DIVINE to "§b",
            Rarity.SPECIAL to "§c",
        )
        private val TYPE = Regex(
            """^(?:a )?(?:SHINY )?(?:VERY )?(?:COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL) (?:DUNGEON )?([A-Z ]+?)(?: a)?$""",
        )
    }
}
