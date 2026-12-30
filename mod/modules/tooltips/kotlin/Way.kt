package dev.omega24.geode.module.tooltips

/**
 * What you can place and turn off on a card, in the order that fits most items as Hypixel
 * writes them. Each stands for one or more [sections].
 */
enum class Area(val title: String, val sections: Set<Section>, val start: When = When.ALWAYS) {
    NOTE("That you can reclaim it", setOf(Section.NOTE)),
    LOOK("Name of the skin or dye", setOf(Section.LOOK)),
    TIER("Kind and tier", setOf(Section.TIER), When.ALT),
    STATS("Stats", setOf(Section.STATS)),
    BOOSTERS("Boosters", setOf(Section.BOOSTERS)),
    GEMS("Gem slots", setOf(Section.GEMS)),
    ENCHANTS("Enchants", setOf(Section.ENCHANTS)),
    LIMIT("Rules of the game", setOf(Section.LIMIT), When.ALT),
    ABILITIES("Abilities", setOf(Section.ABILITY)),
    PARTS("Installed parts", setOf(Section.PART)),
    HELP("Help for parts", setOf(Section.HELP), When.ALT),
    BONUSES("Bonuses", setOf(Section.BONUS)),
    TEXT("Descriptions", setOf(Section.BUILT_IN, Section.TEXT, Section.OTHER)),
    COUNTERS("Counters and levels", setOf(Section.METER)),
    CLICKS("What a click does", setOf(Section.ACTION)),

    /** It has a key of its own, and a switch for each thing that it can say. */
    ADVICE("What you can do", setOf(Section.YOURS, Section.ADVICE)),
    REFORGE("That you can reforge it", setOf(Section.REFORGE), When.ALT),
    NEEDS("What you still need", setOf(Section.NEEDS)),
    SOULBOUND("Soulbound", setOf(Section.SOULBOUND), When.ALT),
    FOOT("Rarity and type", setOf(Section.RARITY)),
    COST("What a shop wants", setOf(Section.VALUE)),
    DATE("The day you got it", setOf(Section.DATE), When.ALT),
    ;

    val id = name.lowercase()

    companion object {
        /** The head stays on top, and the help goes with the parts. */
        val ORDER = entries - setOf(NOTE, LOOK, HELP)

        /** Null for the name, which is always there. */
        fun of(section: Section) = entries.find { section in it.sections }
    }
}

enum class When(val title: String) {
    ALWAYS("always"),
    ALT("with Alt"),
    NEVER("never"),
    ;

    companion object {
        val TITLES = entries.map { it.title }

        fun of(title: String) = entries.first { it.title == title }
    }
}

/** What the options say about one of the two views of a card. With Alt it [isWhole]: all that Hypixel wrote. */
class Way(val options: Options, val isWhole: Boolean) {
    /** Only another one than the usual order changes a thing: else all stands as Hypixel wrote it. */
    val order = (if (isWhole) options.altOrder else options.order).map { id -> Area.entries.first { it.id == id } }
    private val away = options.whens.filterValues { !shows(it.value) }.keys

    /** One of [Options.STATS]. */
    val stats = if (isWhole) options.altStats else options.statStyle

    /** What the stats are made of. They need the names beside them. */
    val hasBrackets = stats == Options.LIST && shows(options.brackets)

    /** Large slots with the gems and boosters as items. */
    val hasItems = isWhole || options.hasItems

    /** What each booster gives, and no slots. */
    val hasNumbers = !isWhole && options.boosters == Options.NUMBERS

    /** What each enchant does, and not only its name. */
    val hasEnchantTexts = if (isWhole) options.hasAltEnchantTexts else options.hasEnchantTexts
    val hasClicks = shows(options.click)

    /** Installed parts as the game writes them, and not in one line for each. */
    val hasParts = isWhole || options.hasPartTexts

    /** The rarity is small and the last of all. */
    val isCalm = !isWhole && options.isCalm

    fun isAway(area: Area?) = area in away

    /** [chosen] is the title of a [When], or one for always. */
    private fun shows(chosen: String) = chosen != When.NEVER.title && (isWhole || chosen != When.ALT.title)
}

/** A block, where it stood and what it belongs to, which can be more than its section says. */
private class Placed(val at: Int, val area: Area?, val block: Block)

/** Where each block of an item goes. */
object Places {
    /**
     * Without what is away, in the order of [way]. The cost of an ability goes with it, wherever Hypixel wrote it, and
     * so does a small line right below a counter: it says what the counter is about.
     */
    fun of(blocks: List<Block>, way: Way): List<Block> {
        val all = mutableListOf<Placed>()
        for (block in blocks.flatMap(::split)) {
            val before = all.lastOrNull()
            val area = when {
                isCost(block.lines[0]) && all.any { it.area == Area.ABILITIES } -> Area.ABILITIES
                !block.isApart && isBelow(before, block) -> before?.area
                else -> Area.of(block.section)
            }
            all += Placed(all.size, area, block)
        }
        val shown = all.filterNot { way.isAway(it.area) }
        if (way.order == Area.ORDER) return shown.map { it.block }
        val sorted = shown.sortedBy { way.order.indexOf(if (it.area == Area.HELP) Area.PARTS else it.area) }
        return sorted.mapIndexed { i, placed -> apart(sorted.getOrNull(i - 1), placed) }
    }

    /** Two texts that came together only now are still two. */
    private fun apart(above: Placed?, placed: Placed): Block {
        val isNew = above != null && above.at != placed.at - 1
        val isOne = above?.area == placed.area || isBelow(above, placed.block)
        return if (isNew && isOne) placed.block.copy(isApart = true) else placed.block
    }

    private fun isBelow(above: Placed?, block: Block) =
        above?.block?.section == Section.METER && block.section in setOf(Section.TEXT, Section.OTHER)

    /** Lines about the cost and others can stand together. */
    private fun split(block: Block): List<Block> {
        if (block.section != Section.METER) return listOf(block)
        return block.lines
            .runs { above, line -> isCost(above) != isCost(line) }
            .mapIndexed { i, lines -> Block(block.section, lines, block.isApart && i == 0) }
    }
}
