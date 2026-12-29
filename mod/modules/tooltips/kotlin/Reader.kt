package dev.omega24.geode.module.tooltips

import dev.omega24.geode.data.Values
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.Stat

/**
 * What a part of a tooltip is about, in the order of all tooltips. A feature gives lines to one of them and never
 * draws. [word] hides it until you ask for the whole item.
 */
enum class Section(val word: String = "") {
    NAME,

    /** What you should know before all else. */
    NOTE,
    TIER("tier"),

    /** The name of its skin or its dye. */
    LOOK,
    STATS,
    BOOSTERS,
    GEMS,
    ENCHANTS,

    /** What this kind of item does by itself. */
    BUILT_IN,

    /** Sentences about the item. */
    TEXT,

    /** What is installed: drill parts, parts of a rod, the item of a pet. */
    PART,
    HELP("help"),

    /** Numbers that count up or down, such as fuel. */
    METER,
    ABILITY,

    /** Of the whole set, and of the reforge. */
    BONUS,

    /** What you still need before you can use it. */
    NEEDS,

    /** What Hypixel says about clicks in this menu, and what you should do with the item. */
    ACTION,

    /** A rule of the game that you know after the first time. */
    LIMIT("limit"),

    /** What nobody knows; it stays as it is. */
    OTHER,

    /** What it is worth: what a shop wants for it. No other price has a source yet. */
    VALUE,

    /** Where you have more, the museum, what your goals need. */
    YOURS,

    /** What you could do with it. */
    ADVICE,
    REFORGE("reforge"),
    SOULBOUND("soulbound"),
    RARITY("rarity"),
    DATE("date"),
}

/** [lines] are those of Hypixel, with their colours. [isApart] when an empty line stood before them. */
class Block(val section: Section, val lines: List<String>, val isApart: Boolean = true)

/** Splits an item into its sections. Every line is in one of them, in its order. */
object Reader {
    private val CODE = Regex("§.")
    private val SKIN by Values.pattern("tooltips.skin")
    private val DYE by Values.pattern("tooltips.dye")
    private val SOULBOUND by Values.pattern("tooltips.soulbound")
    private val REFORGE by Values.pattern("tooltips.reforge")
    private val ACTION by Values.pattern("tooltips.action")
    private val PART by Values.pattern("tooltips.part")
    private val HELP by Values.pattern("tooltips.part_help")
    private val HELD by Values.pattern("tooltips.held_item")
    private val ABILITY by Values.pattern("tooltips.ability")
    private val SET by Values.pattern("tooltips.set_bonus")
    private val REFORGE_BONUS by Values.pattern("tooltips.reforge_bonus")
    private val LEVEL by Values.pattern("tooltips.level")
    private val METER by Values.pattern("tooltips.meter")
    private val BUILT_IN by Values.pattern("tooltips.built_in")
    private val GEMS by Values.pattern("tooltips.gems")
    private val BOOSTERS by Values.pattern("tooltips.boosters")
    private val GEAR_SCORE by Values.pattern("tooltips.gear_score")
    private val NEEDS by Values.pattern("tooltips.needs")
    private val NOTICE by Values.pattern("tooltips.notice")
    private val RECLAIM by Values.pattern("tooltips.reclaim")
    private val ONE_ULTIMATE by Values.pattern("tooltips.one_ultimate")
    private val PRICE by Values.pattern("tooltips.price")
    private val GOES_ON by Values.pattern("tooltips.goes_on")
    private val EFFECT by Values.pattern("tooltips.effect")

    /** The game gives lore a colour of its own, which stands before that of Hypixel and colours nothing. */
    private val UNUSED = Regex("§[0-9a-fr](?=(?:§.)*§[0-9a-fr])")

    fun plain(coded: String) = coded.replace(CODE, "")

    fun clean(coded: String) = coded.replace(UNUSED, "")

    /** Without the first line for each of [twice]: the game writes its own enchantments above the lore. */
    fun once(lines: List<String>, twice: Set<String>): List<String> {
        val left = twice.toMutableSet()
        return lines.filterNot { left.remove(plain(it)) }
    }

    /** The first of [lines] is the name; [own] are those of the game for its enchantments. A button is no item. */
    fun read(lines: List<String>, enchants: Enchants, own: Set<String>, isItem: Boolean, isPet: Boolean): List<Block> {
        if (lines.isEmpty()) return emptyList()
        val out = mutableListOf(Block(Section.NAME, lines.take(1)))
        val games = lines.drop(1).takeWhile { plain(it) in own }
        if (games.isNotEmpty()) out += Block(Section.ENCHANTS, games, isApart = false)
        // Below its rarity an item has only what the menu says.
        var isOver = !isItem
        for ((number, all) in paragraphs(lines.drop(1 + games.size)).withIndex()) {
            var left = all
            var before: Section? = null
            while (left.isNotEmpty()) {
                val (section, count) = if (!isItem) {
                    Section.OTHER to left.size
                } else if (isOver) {
                    below(left)
                } else {
                    first(left, number == 0 && before == null, before, enchants, isPet)
                }
                val isApart = before == null && (number > 0 || isBlank(lines[1 + games.size]))
                if (section == before && section in RUNS) {
                    val last = out.removeLast()
                    out += Block(section, last.lines + left.take(count), last.isApart)
                } else {
                    out += Block(section, left.take(count), isApart)
                }
                if (section == Section.RARITY) isOver = true
                before = section
                left = left.drop(count)
            }
        }
        return out
    }

    private fun isBlank(line: String) = plain(line).isBlank()

    private fun paragraphs(lines: List<String>): List<List<String>> {
        val out = mutableListOf(mutableListOf<String>())
        for (line in lines) if (isBlank(line)) out += mutableListOf<String>() else out.last() += line
        return out.filter { it.isNotEmpty() }
    }

    /** What the first of [left] is, and how many lines belong to it. */
    private fun first(
        left: List<String>,
        isTop: Boolean,
        before: Section?,
        enchants: Enchants,
        isPet: Boolean,
    ): Pair<Section, Int> {
        val head = left[0]
        val text = plain(head)

        fun rest() = 1 + left.drop(1).takeWhile { bottom(plain(it)) == null && !ABILITY.matches(plain(it)) }.size
        bottom(text)?.let { return it to 1 }

        fun isSkin(line: String) = line.startsWith("§8") && SKIN.matches(plain(line))
        val tiers = if (isTop) left.takeWhile { it.startsWith("§8") && !isSkin(it) } else emptyList()
        return when {
            DYE.matches(text) || (isTop && isSkin(head)) -> {
                Section.LOOK to 1
            }

            tiers.isNotEmpty() && tiers.none { plain(it).last() in ENDS } -> {
                Section.TIER to tiers.size
            }

            isStat(head) || GEAR_SCORE.containsMatchIn(text) -> {
                Section.STATS to 1
            }

            GEMS.containsMatchIn(text) -> {
                Section.GEMS to 1
            }

            BOOSTERS.containsMatchIn(text) -> {
                Section.BOOSTERS to 1
            }

            before == Section.STATS && METER.matches(text) -> {
                Section.STATS to 1
            }

            enchants.names(head, isFirst = true) != null -> {
                Section.ENCHANTS to rest()
            }

            PART.matches(text) -> {
                Section.PART to
                    minOf(rest(), 1 + left.drop(1).takeWhile { !PART.matches(plain(it)) }.size)
            }

            HELD.containsMatchIn(text) -> {
                Section.PART to rest()
            }

            HELP.matches(text) -> {
                Section.HELP to rest()
            }

            ABILITY.matches(text) || (isPet && head.startsWith("§6")) -> {
                Section.ABILITY to rest()
            }

            SET.containsMatchIn(text) || REFORGE_BONUS.matches(text) -> {
                Section.BONUS to rest()
            }

            LEVEL.containsMatchIn(text) -> {
                Section.METER to rest()
            }

            RECLAIM.containsMatchIn(text) -> {
                Section.NOTE to sentence(left)
            }

            ONE_ULTIMATE.containsMatchIn(text) -> {
                Section.LIMIT to sentence(left)
            }

            NEEDS.containsMatchIn(text) -> {
                Section.NEEDS to sentence(left)
            }

            ACTION.containsMatchIn(text) || NOTICE.containsMatchIn(text) -> {
                Section.ACTION to sentence(left)
            }

            GOES_ON.containsMatchIn(text) -> {
                Section.METER to rest()
            }

            METER.matches(text) -> {
                Section.METER to 1
            }

            BUILT_IN.containsMatchIn(text) || EFFECT.containsMatchIn(text) -> {
                Section.BUILT_IN to rest()
            }

            else -> {
                text(left)
            }
        }
    }

    /** Below its rarity an item has only what the menu says. */
    private fun below(left: List<String>): Pair<Section, Int> {
        val text = plain(left[0])
        return when {
            PRICE.matches(text) -> Section.VALUE to left.size
            ACTION.containsMatchIn(text) -> Section.ACTION to sentence(left)
            METER.matches(text) -> Section.METER to 1
            else -> Section.OTHER to 1
        }
    }

    /** Sentences are text, up to the end of the last one; anything else nobody knows. */
    private fun text(left: List<String>): Pair<Section, Int> {
        val lines = left.takeWhile { line ->
            val text = plain(line)
            bottom(text) == null &&
                !isStat(line) &&
                listOf(ABILITY, METER, ACTION, LEVEL, NEEDS, NOTICE, RECLAIM, ONE_ULTIMATE, PART).none {
                    it.containsMatchIn(text)
                }
        }
        val last = lines.indexOfLast { plain(it).trim().last() in STOPS }
        return if (last < 0) Section.OTHER to 1 else Section.TEXT to last + 1
    }

    /** How many lines the first sentence takes. */
    private fun sentence(
        left: List<String>,
    ) = left.indexOfFirst { plain(it).trim().last() in STOPS }.let { if (it < 0) 1 else it + 1 }

    private fun isStat(line: String) = Stat.isStat(plain(line).trimEnd())

    /** Lines that stand alone, wherever they are. */
    private fun bottom(text: String) = when {
        SOULBOUND.matches(text) -> Section.SOULBOUND
        REFORGE.matches(text) -> Section.REFORGE
        Rarity.read(text) != null && text.removeSurrounding("a ", " a").none(Char::isLowerCase) -> Section.RARITY
        else -> null
    }

    private val RUNS = setOf(Section.STATS, Section.METER, Section.OTHER, Section.ACTION, Section.TEXT)
    private const val ENDS = ".!:"
    private const val STOPS = ".!?)"
}
