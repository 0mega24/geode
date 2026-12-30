package dev.omega24.geode.module.tooltips.slice

import dev.omega24.geode.data.Values
import dev.omega24.geode.module.tooltips.Area
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Cell
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Part
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.Size
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Way

/** How abilities, parts and counters are written; [isWhole] with Alt, where each line stays as it is. */
class Words(private val way: Way, private val isWhole: Boolean, private val view: View) {
    fun write(given: List<Block>): List<Line> {
        if (isWhole) return given.flatMap { write(it, null) }
        val blocks = costs(given)
        // An ability can tell what a counter elsewhere on the item has brought so far.
        val (meters, others) = blocks.partition { it.section == Section.METER }
        val current = others
            .flatMap { it.lines }
            .find { CURRENT.matches(Reader.plain(it)) }
            ?.takeIf { meters.any { block -> COUNTER.matches(Reader.plain(block.lines.last())) } }
        return blocks
            .map { if (it in others) Block(it.section, it.lines - listOfNotNull(current).toSet()) else it }
            .filter { it.lines.isNotEmpty() }
            .flatMap { write(it, current) }
            .map(view::signed)
    }

    private fun write(block: Block, current: String?) = when (block.section) {
        Section.ABILITY -> ability(block.lines[0], block.lines.drop(1))
        Section.PART -> part(block.lines[0], block.lines.drop(1))
        Section.METER -> if (isWhole) commas(block.lines).map(::meter) else meters(block.lines, current)
        else -> emptyList()
    }

    /** What an ability costs is a part of it, also where Hypixel says more about it in between. */
    private fun costs(blocks: List<Block>) = blocks.fold(emptyList<Block>()) { all, block ->
        val at = all.indexOfLast { it.section == Section.ABILITY }
        val (costs, others) = block.lines.partition(View::isCost)
        if (at < 0 || block.section == Section.ABILITY || costs.isEmpty()) return@fold all + block
        val ability = Block(Section.ABILITY, all[at].lines + costs)
        all.take(at) + ability + all.drop(at + 1) + listOf(Block(block.section, others)).filter { others.isNotEmpty() }
    }

    private fun ability(head: String, lines: List<String>): List<Line> {
        val click = CLICK
            .find(Reader.plain(head))
            ?.groupValues
            ?.get(2)
            .orEmpty()
        val name = head.replace(Regex(""" *(?:§.)*${Regex.escape(click)}$"""), "")
        val title = when {
            way.hasClicks || click.isEmpty() -> head
            PLAIN_CLICK.matches(click) -> name
            else -> "$name §e${click.lowercase()}"
        }
        if (isWhole) return listOf(Line.Words(title, Size.STATS)) + texts(lines)
        val (costs, body) = lines.partition(View::isCost)
        val right = costs.joinToString(" ") { line ->
            val (what, number) = COST.find(Reader.plain(line))!!.destructured
            if (what.isEmpty()) "§a$number" else "§b$number ${what.lowercase()}"
        }
        return listOf(Line.Words(title, Size.STATS, if (way.isCostRight) right else "")) +
            texts(if (way.hasAbilities) body else emptyList()) + texts(if (way.isCostRight) emptyList() else costs)
    }

    private fun part(head: String, lines: List<String>): List<Line> {
        val text = Reader.plain(head)
        val isMissing = NO_PART.matches(text)
        val body = if (isMissing && Area.HELP in way.away) emptyList() else lines
        val kind = PART.find(text)?.groupValues?.get(1) ?: text.substringBefore(' ')
        if (way.hasParts) {
            val sign = text[0].takeIf { text[1] == ' ' } ?: ' '
            val name = if (isMissing) head.replace(NOTHING, "").replace("$sign ", "") + " §8not installed" else head
            // Its stats have a line each; a sentence goes on.
            val stats = body.takeWhile(::isNumber)
            val rest = (stats + join(body.drop(stats.size))).map { Line.Words(it, Size.TEXT) }
            return listOf(Line.Words(name, Size.TEXT, part = Part(kind, sign, isMissing))) + rest
        }
        if (isMissing) return listOf(Line.Words(head, Size.TEXT)) + texts(body)
        if (!PART.matches(text)) return listOf(Line.Words(head, Size.STATS)) + texts(body)
        val changes =
            body.map(view::tidy).reduceOrNull { all, line -> all + (if (isNumber(line)) "§7, " else " ") + line }
        // Numbers can be read at once; a sentence is a text as all others.
        return listOf(Line.Words("${color(head)}$kind ${changes.orEmpty()}", Size.TEXT, wraps = !body.all(::isNumber)))
    }

    /** A counter and what it gives are one line: `Yogs Killed: 577` and `Mining Speed: 115` below it. */
    private fun meters(lines: List<String>, current: String?): List<Line> {
        val out = mutableListOf<Line>()
        for (line in commas(lines)) {
            val text = Reader.plain(line)
            val name = text.substringBefore(": ")
            val stat = Signs.stat(name.removePrefix("Bonus "))
            val gives = stat?.let { Cell(it, "${color(line)}+${text.substringAfter(": ")}") }
            val last = out.lastOrNull() as? Line.Count
            val isCounter = COUNTER.matches(text)
            out += when {
                APPLY_COST.containsMatchIn(text) -> {
                    Line.Words(line.substringAfter(": "), Size.STATS)
                }

                // It counts nothing: it only gives.
                out.isEmpty() && gives != null && stat != name -> {
                    Line.Count(BONUS, listOf(gives))
                }

                isCounter && last != null && gives != null -> {
                    Line.Count(last.text, last.gives + gives).also {
                        out -= last
                    }
                }

                isCounter -> {
                    Line.Count(line, emptyList())
                }

                else -> {
                    meter(line)
                }
            }
        }
        val last = out.last()
        if (way.hasGives && current != null && last is Line.Count) {
            val (number, what) = CURRENT.find(Reader.plain(current))!!.destructured
            val cell = Cell(Signs.stat(what.trim()) ?: what.trim(), color(current.substringBefore(number)) + number)
            out[out.lastIndex] = Line.Count(last.text, last.gives + cell)
        }
        return out.map {
            if (it is Line.Count && !way.hasGives && it.text != BONUS) Line.Count(it.text, emptyList()) else it
        }
    }

    /** What a level is at stands at the right edge. */
    private fun meter(line: String): Line {
        val text = Reader.plain(line)
        val parts = when {
            PROGRESS.containsMatchIn(text) -> line.split(": ", limit = 2)
            LEVEL.containsMatchIn(text) -> line.split(APART, 2)
            else -> listOf(line)
        }
        val left = parts[0] + if (isWhole && PROGRESS.containsMatchIn(text)) ":" else ""
        return when {
            parts.size == 2 -> Line.Words(left, Size.STATS, parts[1])
            isWhole && View.isCost(line) -> Line.Words(line, Size.TEXT)
            else -> Line.Words(line, Size.STATS, wraps = GOES_ON.containsMatchIn(text))
        }
    }

    /** A list goes on in the next line. */
    private fun commas(lines: List<String>) = join(lines) { last, _ -> !last.endsWith(',') }

    private fun texts(lines: List<String>) =
        join(lines).map { Line.Words(if (isWhole) it else view.tidy(it), Size.TEXT) }

    /** Hypixel breaks its texts for its own width. A new sentence that came with a line of its own keeps it. */
    private fun join(
        lines: List<String>,
        isApart: (String, String) -> Boolean = { last, line ->
            Reader.plain(last).trimEnd().last() in ".!?)" ||
                listOf(last, line).any { METER.matches(Reader.plain(it)) || View.isCost(it) }
        },
    ) = lines.fold(emptyList<String>()) { all, line ->
        if (all.isEmpty() || isApart(all.last(), line)) all + line else all.dropLast(1) + "${all.last()} $line"
    }

    private fun isNumber(line: String) = Reader.plain(line).trim().first() in "+-0123456789"

    private fun color(coded: String) = CODES
        .findAll(coded)
        .lastOrNull()
        ?.value
        .orEmpty()

    private companion object {
        val CLICK by Values.pattern("tooltips.ability")
        val PLAIN_CLICK by Values.pattern("tooltips.plain_click")
        val COST by Values.pattern("tooltips.cost")
        val PART by Values.pattern("tooltips.part")
        val NO_PART by Values.pattern("tooltips.no_part")
        val METER by Values.pattern("tooltips.meter")
        val COUNTER by Values.pattern("tooltips.counter")
        val CURRENT by Values.pattern("tooltips.current_bonus")
        val LEVEL by Values.pattern("tooltips.level")
        val PROGRESS by Values.pattern("tooltips.progress")
        val GOES_ON by Values.pattern("tooltips.goes_on")
        val APPLY_COST by Values.pattern("tooltips.apply_cost")
        val NOTHING = Regex(""":? ?(?:§.)*(?:NONE|Not Installed)$""")
        val APART = Regex(""" {2,}(?=(?:§.)*\()""")
        val CODES = Regex("§x(?:§.){6}|§.")
        const val BONUS = "§7Bonus"
    }
}
