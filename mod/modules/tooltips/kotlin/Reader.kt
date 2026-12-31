package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.Stat

/**
 * What a part of a tooltip is about, in the order of all tooltips. A feature gives lines to one of them and never
 * draws. See [Area] for what you can do with them.
 */
enum class Section {
    NAME,

    /** What you should know before all else. */
    NOTE,
    TIER,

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
    HELP,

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
    LIMIT,

    /** What nobody knows; it stays as it is. */
    OTHER,

    /** What it is worth: what a shop wants for it. No other price has a source yet. */
    VALUE,

    /** Where you have more, the museum, what your goals need. */
    YOURS,

    /** What you could do with it. */
    ADVICE,
    REFORGE,
    SOULBOUND,
    RARITY,
    DATE,
}

/** [lines] are those of Hypixel, with their colours. [isApart] when an empty line stood before them. */
data class Block(val section: Section, val lines: List<String>, val isApart: Boolean = true)

/** What is not read yet of a paragraph; [isTop] at the start of the lore, [before] is what stands above it there. */
private class Left(
    val lines: List<String>,
    val isTop: Boolean = false,
    val before: Section? = null,
    val isPet: Boolean = false,
) {
    val head = lines[0]
    val text = head.plain
}

/** A line that [fits] is of this [section], and so are those below it, as many as it [takes]. */
private class Kind(val section: Section, val takes: (Left) -> Int, val fits: (Left) -> Boolean)

/** Splits an item into its sections. Every line is in one of them, in its order: the first [Kind] that fits takes it. */
class Reader(private val enchants: Enchants) {
    private val one = { _: Left -> 1 }
    private val all = { left: Left -> left.lines.size }
    private val rest = until(BOTTOM + Section.ABILITY)
    private val part = until(BOTTOM + Section.ABILITY + Section.PART)
    private val sentence = { left: Left -> maxOf(1, 1 + left.lines.indexOfFirst(::isEnd)) }
    private val sentences = { left: Left -> 1 + left.lines.take(until(NO_TEXT)(left)).indexOfLast(::isEnd) }
    private val tiers = { left: Left -> left.lines.takeWhile { it.startsWith("§8") && !isSkin(it) }.size }

    private val kinds: List<Kind> = listOf(
        kind(Section.SOULBOUND, one, "soulbound"),
        kind(Section.REFORGE, one, "reforge"),
        Kind(Section.RARITY, one) { isRarity(it.text) },
        kind(Section.LOOK, one, "dye"),
        Kind(Section.LOOK, one) { it.isTop && isSkin(it.head) },
        Kind(Section.TIER, tiers) { it.isTop && isTier(it.lines.take(tiers(it))) },
        Kind(Section.STATS, one) { Stat.isStat(it.text.trimEnd()) },
        kind(Section.STATS, one, "gear_score"),
        kind(Section.GEMS, one, "gems"),
        kind(Section.BOOSTERS, one, "boosters"),
        Kind(Section.STATS, one) { it.before == Section.STATS && METER.matches(it.text) },
        Kind(Section.ENCHANTS, rest) { enchants.names(it.head, isFirst = true) != null },
        kind(Section.PART, part, "part"),
        kind(Section.PART, rest, "held_item"),
        kind(Section.HELP, rest, "part_help"),
        kind(Section.ABILITY, rest, "ability"),
        Kind(Section.ABILITY, rest) { it.isPet && it.head.startsWith("§6") },
        kind(Section.BONUS, rest, "set_bonus", "reforge_bonus"),
        kind(Section.METER, rest, "level"),
        kind(Section.NOTE, sentence, "reclaim"),
        kind(Section.LIMIT, sentence, "one_ultimate"),
        kind(Section.NEEDS, sentence, "needs"),
        kind(Section.ACTION, sentence, "action", "notice"),
        kind(Section.METER, rest, "goes_on"),
        kind(Section.METER, one, "meter"),
        kind(Section.BUILT_IN, rest, "built_in", "effect"),
        Kind(Section.TEXT, sentences) { sentences(it) > 0 },
        Kind(Section.OTHER, one) { true },
    )

    /** Below its rarity an item has only what the menu says. */
    private val belowRarity = listOf(
        kind(Section.VALUE, all, "price"),
        kind(Section.ACTION, sentence, "action"),
        kind(Section.METER, one, "meter"),
        Kind(Section.OTHER, one) { true },
    )
    private val button = listOf(Kind(Section.OTHER, all) { true })

    /**
     * The first of [lines] is the name; [own] are those of the game for its enchantments, which stand above the lore. A
     * button is no item.
     */
    fun read(lines: List<String>, own: Set<String>, isItem: Boolean, isPet: Boolean): List<Block> {
        if (lines.isEmpty()) return emptyList()
        val out = mutableListOf(Block(Section.NAME, lines.take(1)))
        val games = lines.drop(1).takeWhile { it.plain in own }
        if (games.isNotEmpty()) out += Block(Section.ENCHANTS, games, isApart = false)
        var table = if (isItem) kinds else button
        var before: Section? = null
        var isApart = false
        var isTop = true
        var left = lines.drop(1 + games.size)
        while (left.isNotEmpty()) {
            val paragraph = left.takeWhile { it.plain.isNotBlank() }
            if (paragraph.isEmpty()) {
                left = left.drop(1)
                before = null
                isApart = true
                continue
            }
            val now = Left(paragraph, isTop, before, isPet)
            val kind = table.first { it.fits(now) }
            val new = Block(kind.section, paragraph.take(kind.takes(now)), isApart)
            if (kind.section == before && before in RUNS) out += joined(out.removeLast(), new) else out += new
            if (kind.section == Section.RARITY) table = belowRarity
            before = kind.section
            isApart = false
            isTop = false
            left = left.drop(new.lines.size)
        }
        return out
    }

    private fun joined(one: Block, next: Block) = one.copy(lines = one.lines + next.lines)

    /** One that has any of these patterns, by their names in the values. */
    private fun kind(section: Section, takes: (Left) -> Int, vararg names: String): Kind {
        val patterns = names.map { HypixelValues.pattern("tooltips.$it") }
        return Kind(section, takes) { left -> patterns.any { it.now.containsMatchIn(left.text) } }
    }

    /** The first line and all below it up to one of these [sections]. */
    private fun until(sections: Set<Section>): (Left) -> Int = { left ->
        1 + left.lines
            .drop(1)
            .takeWhile { !isAny(it, sections) }
            .size
    }

    private fun isAny(line: String, sections: Set<Section>) =
        Left(listOf(line)).let { left -> kinds.any { it.section in sections && it.fits(left) } }

    private fun isEnd(line: String) = line.plain.trim().last() in ".!?)"

    private fun isSkin(line: String) = line.startsWith("§8") && SKIN.matches(line.plain)

    private fun isTier(lines: List<String>) = lines.isNotEmpty() && lines.none { it.plain.last() in ".!:" }

    private fun isRarity(text: String) =
        Rarity.read(text) != null && text.removeSurrounding("a ", " a").none(Char::isLowerCase)

    private companion object {
        val SKIN by HypixelValues.pattern("tooltips.skin")
        val METER by HypixelValues.pattern("tooltips.meter")

        /** Lines that stand alone, wherever they are. */
        val BOTTOM = setOf(Section.SOULBOUND, Section.REFORGE, Section.RARITY)

        /** What ends a text. */
        val NO_TEXT = BOTTOM + setOf(
            Section.STATS,
            Section.PART,
            Section.ABILITY,
            Section.METER,
            Section.NOTE,
            Section.LIMIT,
            Section.NEEDS,
            Section.ACTION,
        )

        /** What stands together is one block. */
        val RUNS = setOf(Section.STATS, Section.METER, Section.OTHER, Section.ACTION, Section.TEXT)
    }
}
