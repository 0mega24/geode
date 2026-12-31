package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues

private val COUNTER by HypixelValues.pattern("tooltips.counter")
private val CURRENT by HypixelValues.pattern("tooltips.current_bonus")
private val LEVEL by HypixelValues.pattern("tooltips.level")
private val PROGRESS by HypixelValues.pattern("tooltips.progress")
private val GOES_ON by HypixelValues.pattern("tooltips.goes_on")
private val APPLY_COST by HypixelValues.pattern("tooltips.apply_cost")

/** What a counter has brought so far, which an ability elsewhere on the item can tell. Null without a counter. */
fun current(blocks: List<Block>): String? {
    val (meters, others) = blocks.partition { it.section == Section.METER }
    if (meters.none { COUNTER.matches(it.lines.last().plain) }) return null
    return others.flatMap { it.lines }.find { CURRENT.matches(it.plain) }
}

/** Counters and levels: numbers that go up or down. */
class Counters(private val way: Way) {
    private val hasGives = way.options.hasGives

    /** A counter and what it gives are one line: `Yogs Killed: 577` and `Mining Speed: 115` below it. */
    fun lines(block: Block, current: String?): List<Line> {
        if (way.isWhole) return commas(block.lines).map(::meter)
        val out = mutableListOf<Line>()
        for (line in commas(block.lines)) {
            val above = out.lastOrNull() as? Line.Count
            val new = short(line, above, isFirst = out.isEmpty())
            if (above != null && new is Line.Count && new.text == above.text) out.removeLast()
            out += new
        }
        val last = out.last()
        if (current != null && hasGives && last is Line.Count) out[out.lastIndex] = last.with(brought(current))
        return out
    }

    /** The counter [above] again when [line] is what it gives. */
    private fun short(line: String, above: Line.Count?, isFirst: Boolean): Line {
        val text = line.plain
        val name = text.substringBefore(": ")
        val stat = Signs.stat(name.removePrefix("Bonus "))
        val gives = stat?.let { Cell(it, "${lastColor(line)}+${text.substringAfter(": ")}") }
        return when {
            APPLY_COST.containsMatchIn(text) -> Line.Words(line.substringAfter(": "), Size.STATS)
            isFirst && gives != null && stat != name -> Line.Count(BONUS, listOf(gives))
            !COUNTER.matches(text) -> meter(line)
            above == null || gives == null -> Line.Count(line, emptyList())
            hasGives || above.text == BONUS -> above.with(gives)
            else -> above
        }
    }

    private fun Line.Count.with(cell: Cell) = Line.Count(text, gives + cell)

    private fun brought(current: String): Cell {
        val (number, what) = CURRENT.find(current.plain)!!.destructured
        return Cell(Signs.stat(what.trim()) ?: what.trim(), lastColor(current.substringBefore(number)) + number)
    }

    /** What a level is at stands at the right edge. */
    private fun meter(line: String): Line {
        val text = line.plain
        val isProgress = PROGRESS.containsMatchIn(text)
        val parts = when {
            isProgress -> line.split(": ", limit = 2)
            LEVEL.containsMatchIn(text) -> line.split(APART, 2)
            else -> listOf(line)
        }
        val left = if (isProgress && way.isWhole) "${parts[0]}:" else parts[0]
        return when {
            parts.size == 2 -> Line.Words(left, Size.STATS, parts[1])
            way.isWhole && isCost(line) -> Line.Words(line, Size.TEXT)
            else -> Line.Words(line, Size.STATS, wraps = GOES_ON.containsMatchIn(text))
        }
    }

    private companion object {
        /** For what counts nothing and only gives. */
        const val BONUS = "§7Bonus"
        val APART = Regex(""" {2,}(?=(?:§.)*\()""")
    }
}
