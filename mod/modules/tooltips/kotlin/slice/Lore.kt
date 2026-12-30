package dev.omega24.geode.module.tooltips.slice

import dev.omega24.geode.data.Values
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.Stat
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Section

/** Splits an item into its sections with one table: the first kind that fits takes its lines. */
class Lore(private val enchants: Enchants) {
    /** What is not read yet of a paragraph. [isTop] when it is the start of the lore. */
    private class Left(
        val lines: List<String>,
        val isTop: Boolean = false,
        val before: Section? = null,
        val isPet: Boolean = false,
    ) {
        val head = lines[0]
        val text = Reader.plain(head)
        val isSkin = head.startsWith("§8") && SKIN.containsMatchIn(text)
    }

    private class Kind(val section: Section, val takes: (Left) -> Int, val fits: (Left) -> Boolean)

    /** Any of these values, which are patterns. */
    private fun kind(section: Section, takes: (Left) -> Int, vararg names: String): Kind {
        val patterns = names.map { Values.pattern("tooltips.$it") }
        return Kind(section, takes) { left -> patterns.any { it.now.containsMatchIn(left.text) } }
    }

    private val one = { _: Left -> 1 }
    private val all = { left: Left -> left.lines.size }
    private val rest = until(BOTTOM + Section.ABILITY)
    private val sentence = { left: Left -> maxOf(1, 1 + left.lines.indexOfFirst(::isEnd)) }
    private val tiers = { left: Left -> left.lines.takeWhile { it.startsWith("§8") && !Left(listOf(it)).isSkin }.size }
    private val sentences = { left: Left -> 1 + left.lines.take(until(NO_TEXT)(left)).indexOfLast(::isEnd) }

    private val kinds: List<Kind> = listOf(
        kind(Section.SOULBOUND, one, "soulbound"),
        kind(Section.REFORGE, one, "reforge"),
        Kind(Section.RARITY, one) {
            Rarity.read(it.text) != null && it.text.removeSurrounding("a ", " a").none(Char::isLowerCase)
        },
        kind(Section.LOOK, one, "dye"),
        Kind(Section.LOOK, one) { it.isTop && it.isSkin },
        Kind(Section.TIER, tiers) { left ->
            left.isTop && tiers(left) > 0 && left.lines.take(tiers(left)).none { Reader.plain(it).last() in ".!:" }
        },
        Kind(Section.STATS, one) { Stat.isStat(it.text.trimEnd()) },
        kind(Section.STATS, one, "gear_score"),
        kind(Section.GEMS, one, "gems"),
        kind(Section.BOOSTERS, one, "boosters"),
        Kind(Section.STATS, one) { it.before == Section.STATS && METER.containsMatchIn(it.text) },
        Kind(Section.ENCHANTS, rest) { enchants.names(it.head, isFirst = true) != null },
        kind(Section.PART, until(BOTTOM + Section.ABILITY + Section.PART), "part"),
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
    private val below = listOf(
        kind(Section.VALUE, all, "price"),
        kind(Section.ACTION, sentence, "action"),
        kind(Section.METER, one, "meter"),
        Kind(Section.OTHER, one) { true },
    )
    private val button = listOf(Kind(Section.OTHER, all) { true })

    private fun until(ends: Set<Section>): (Left) -> Int = { left: Left ->
        val next = left.lines.drop(1).indexOfFirst { line -> isAny(line, ends) }
        if (next < 0) left.lines.size else next + 1
    }

    private fun isAny(line: String, sections: Set<Section>) =
        Left(listOf(line)).let { left -> kinds.any { it.section in sections && it.fits(left) } }

    private fun isEnd(line: String) = Reader.plain(line).trim().last() in ".!?)"

    /** As [Reader.read]. */
    fun read(lines: List<String>, own: Set<String>, isItem: Boolean, isPet: Boolean): List<Block> {
        val out = mutableListOf(Block(Section.NAME, lines.take(1)))
        val games = lines.drop(1).takeWhile { Reader.plain(it) in own }
        if (games.isNotEmpty()) out += Block(Section.ENCHANTS, games, isApart = false)
        var table = if (isItem) kinds else button
        var before: Section? = null
        var isApart = false
        var isTop = true
        var left = lines.drop(1 + games.size)
        while (left.isNotEmpty()) {
            if (Reader.plain(left[0]).isBlank()) {
                left = left.drop(1)
                before = null
                isApart = true
                continue
            }
            val now = Left(left.takeWhile { Reader.plain(it).isNotBlank() }, isTop, before, isPet)
            val kind = table.first { it.fits(now) }
            val taken = left.take(kind.takes(now))
            if (kind.section == before && before in RUNS) {
                out += out.removeLast().let { Block(it.section, it.lines + taken, it.isApart) }
            } else {
                out += Block(kind.section, taken, isApart)
            }
            if (kind.section == Section.RARITY) table = below
            before = kind.section
            isApart = false
            isTop = false
            left = left.drop(taken.size)
        }
        return out
    }

    private companion object {
        val SKIN by Values.pattern("tooltips.skin")
        val METER by Values.pattern("tooltips.meter")

        /** They stand alone, wherever they are. */
        val BOTTOM = setOf(Section.SOULBOUND, Section.REFORGE, Section.RARITY)

        /** What ends a text. */
        val NO_TEXT = BOTTOM + setOf(
            Section.STATS,
            Section.ABILITY,
            Section.METER,
            Section.ACTION,
            Section.NEEDS,
            Section.NOTE,
            Section.LIMIT,
            Section.PART,
        )
        val RUNS = setOf(Section.STATS, Section.METER, Section.OTHER, Section.ACTION, Section.TEXT)
    }
}
