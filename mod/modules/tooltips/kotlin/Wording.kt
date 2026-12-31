package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues

private val METER by HypixelValues.pattern("tooltips.meter")
private const val NUMBERS = "+-0123456789"

/** Whether it starts with a number, as the stats of a part do. */
fun isNumber(line: String) = line.plain.trim().first() in NUMBERS

/** In fewer lines: each goes on with the next one unless [isApart] says of both that they are two. */
private fun joined(lines: List<String>, isApart: (String, String) -> Boolean) =
    lines.fold(emptyList<String>()) { all, line ->
        if (all.isEmpty() || isApart(all.last(), line)) all + line else all.dropLast(1) + "${all.last()} $line"
    }

/** A list goes on in the next line. */
fun commas(lines: List<String>) = joined(lines) { above, _ -> !above.endsWith(',') }

/** Hypixel breaks its texts for its own width. A new sentence that came with a line of its own keeps it. */
fun sentences(lines: List<String>) = joined(lines) { above, line ->
    above.plain.trimEnd().last() in ".!?)" || listOf(above, line).any { METER.matches(it.plain) || isCost(it) }
}

/** Texts of Hypixel as we write them, with our signs of the stats when it [hasSigns]. */
class Wording(private val hasSigns: Boolean) {
    /** Without what is there twice: the sign before the name of a stat, and more than one space. */
    fun tidy(text: String) =
        own(text)
            .replace(SIGN, "$2")
            .replace(SPACES, ::one)
            .replace(START) { bare(it.value) }
            .trim()

    /** What an item does by itself, as short as it can be said. */
    fun builtIn(text: String): String {
        val short = tidy(text).replace(GRANTS, "$1").replace(AND, ",$1 ")
        return if (short.count { it == '.' } == 1) short.removeSuffix(".") else short
    }

    /** The signs that are still those of Hypixel's font, wherever they stand, become ours. */
    fun signed(line: Line): Line = when (line) {
        is Line.Head -> Line.Head(own(line.name), line.stars, line.notes.map(::own))
        is Line.Words -> line.copy(text = even(own(line.text)), right = own(line.right))
        is Line.Count -> Line.Count(own(line.text), line.gives.map(::named))
        is Line.Pair -> Line.Pair(own(line.name), own(line.text))
        is Line.Numbers -> Line.Numbers(line.cells.map { Cell(it.name, own(it.number), it.parts) }, line.style)
        is Line.Gems, is Line.Names, Line.Gap -> line
    }

    private fun named(cell: Cell) = if (Signs.of(cell.name) == null) Cell(own(cell.name), cell.number) else cell

    /**
     * Our sign stands right before the word of the stat, also where Hypixel has room or a colour between them. Hypixel
     * has one sign for all that is mined, we have one for gemstones.
     */
    private fun own(text: String): String {
        if (!hasSigns) return text
        val named = text.replace(SIGN) { found ->
            val (sign, gap, stat) = found.destructured
            val letter = Signs.letter(stat.plain) ?: Signs.inline(sign.single())
            if (letter == null) found.value else "$gap$letter${Signs.BESIDE}"
        }
        return named.replace(ALONE) { found -> "${Signs.inline(found.value.single()) ?: found.value}" }
    }

    /** One space between two words. Two or more before the first are a list under its title. */
    private fun even(text: String): String {
        val start = INDENT.find(text)?.value.orEmpty()
        val isList = start.count(Char::isWhitespace) > 1
        return (if (isList) start else bare(start)) + text.drop(start.length).replace(SPACES, ::one)
    }

    private fun one(spaces: MatchResult) = bare(spaces.value) + " "

    private fun bare(text: String) = text.filterNot(Char::isWhitespace)

    private companion object {
        /** A sign of Hypixel's font before the word that says the same, and one that stands for the word. */
        val SIGN =
            Regex("""([\uE000-\uF6FF\u1805☯❤✎⎋⸙ꕮ४])((?:§.|\s)*)(?=(?:§.)*([A-Z][a-z]*(?:(?: |§.)+[A-Z][a-z]+){0,4}))""")
        val ALONE = Regex("""[\uE000-\uF6FF☯❤✎⎋⸙ꕮ४]""")
        val START = Regex("""^(?:§.|\s)+""")
        val INDENT = Regex("""^(?:§.| )*""")
        val SPACES = Regex(""" (?:(?:§.)* )+""")
        val GRANTS = Regex("""^((?:§.)*)Grants (?=(?:§.)*\+)""")
        val AND = Regex(""", and((?:§.)*) (?=(?:§.)*\+)""")
    }
}
