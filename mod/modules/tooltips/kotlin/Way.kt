package dev.omega24.geode.module.tooltips

/**
 * What you can place and turn off on a card, in the order that fits most items as Hypixel
 * writes them. Each stands for one or more [sections].
 */
enum class Area(val title: String, val sections: Set<Section>, val start: When = When.ALWAYS) {
    NOTE("Note that you can reclaim it", setOf(Section.NOTE)),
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

/** How one view of a card is written. With the start values it is the one without a key. */
data class Way(
    /** Only another one than the usual order changes a thing: else all stands as Hypixel wrote it. */
    val order: List<Area> = Area.ORDER,
    val away: Set<Area> = away { it == When.ALWAYS },
    /** One of [Look.STATS]. */
    val stats: String = "icons",
    /** What the stats are made of. They need the names beside them. */
    val hasBrackets: Boolean = false,
    val hasStars: Boolean = true,
    /** Large slots with the gems and boosters as items. */
    val hasItems: Boolean = false,
    val hasLocked: Boolean = true,
    /** Slots with room for a gem do not look like locked ones. */
    val hasOpen: Boolean = true,
    /** What each booster gives, and no slots. */
    val hasNumbers: Boolean = true,
    /** What each enchant does, and not only its name. */
    val hasTexts: Boolean = false,
    /** What an ability does, and not only its name. */
    val hasAbilities: Boolean = true,
    val hasBonuses: Boolean = true,
    /** The cost of an ability stands beside its name, or below its text. */
    val isCostRight: Boolean = true,
    val hasClicks: Boolean = false,
    /** Installed parts as the game writes them, and not in one line for each. */
    val hasParts: Boolean = false,
    val hasGives: Boolean = true,
    /** The rarity is small and the last of all. */
    val isCalm: Boolean = true,
    val hasSigns: Boolean = true,
) {
    companion object {
        fun away(shows: (When) -> Boolean) = Area.entries.filterNot { shows(it.start) }.toSet()

        /** With Alt: all that Hypixel wrote. */
        val ALT = Way(
            away = emptySet(),
            stats = "list",
            hasBrackets = true,
            hasItems = true,
            hasNumbers = false,
            hasTexts = true,
            hasClicks = true,
            hasParts = true,
            isCalm = false,
        )
    }
}

/** A block and what it belongs to, which can be more than its section says. */
class Placed(val area: Area?, val block: Block)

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
            val isCost = View.isCost(block.lines[0]) && all.any { it.area == Area.ABILITIES }
            val isBelow = before?.block?.section == Section.METER && !block.isApart && block.section in BELOW
            all += Placed(
                when {
                    isCost -> Area.ABILITIES
                    isBelow -> before.area
                    else -> Area.of(block.section)
                },
                block,
            )
        }
        val shown = all.filter { it.area == null || it.area !in way.away }
        if (way.order == Area.ORDER) return shown.map { it.block }
        val sorted = shown.sortedBy { way.order.indexOf(if (it.area == Area.HELP) Area.PARTS else it.area) }
        return sorted.mapIndexed { i, (area, block) ->
            val above = sorted.getOrNull(i - 1)
            val isNew = above != null && all.indexOf(above) != all.indexOf(sorted[i]) - 1
            // Two texts that came together only now are still two.
            val isSame = above != null && above.area == area
            val isUnder = above?.block?.section == Section.METER && block.section in BELOW
            if (isNew && (isSame || isUnder)) Block(block.section, block.lines) else block
        }
    }

    private operator fun Placed.component1() = area

    private operator fun Placed.component2() = block

    /** Lines about the cost and others can stand together. */
    private fun split(block: Block): List<Block> {
        if (block.section != Section.METER) return listOf(block)
        val out = mutableListOf<MutableList<String>>()
        for (line in block.lines) {
            if (out.isEmpty() || View.isCost(out.last().last()) != View.isCost(line)) out += mutableListOf<String>()
            out.last() += line
        }
        return out.mapIndexed { i, lines -> Block(block.section, lines, block.isApart && i == 0) }
    }

    private val BELOW = setOf(Section.TEXT, Section.OTHER)
}
