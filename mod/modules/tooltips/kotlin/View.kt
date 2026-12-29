package dev.omega24.geode.module.tooltips

import dev.omega24.geode.data.Values
import dev.omega24.geode.game.Stat

/** The kinds of text that can have a size of their own. */
enum class Size { NAME, STATS, ENCHANTS, TEXT }

/** What a card is made of. All texts have `§` colours. */
sealed interface Line {
    /** [right] stands at the right edge. [part] is the kind of the part that it is about, for its picture. */
    class Words(val text: String, val size: Size, val right: String = "", val part: String = "") : Line

    /** Each a name and its number. */
    class Numbers(val cells: List<Pair<String, String>>) : Line

    /** Slots such as `§9[§a…§9]`. */
    class Gems(val label: String, val slots: List<String>, val isWhole: Boolean) : Line

    /** As many in a row as there is room for. */
    class Names(val names: List<String>) : Line

    data object Gap : Line
}

/** Which lines of an item show, and how they are written. */
object View {
    private val ABILITY by Values.pattern("tooltips.ability")
    private val PLAIN_CLICK by Values.pattern("tooltips.plain_click")
    private val COST by Values.pattern("tooltips.cost")
    private val REFORGE_BONUS by Values.pattern("tooltips.reforge_bonus")
    private val PART by Values.pattern("tooltips.part")
    private val NO_PART by Values.pattern("tooltips.no_part")
    private val METER by Values.pattern("tooltips.meter")

    /** All that can wait for the key. The first few are no sections: they are parts of one. */
    val HIDDEN = setOf("brackets", "enchants", "click") + Section.entries.map { it.word }.filter { it.isNotEmpty() }

    /** A sign that only Hypixel's own font has, before the word that says the same. */
    private val SIGN = Regex("""[\uE000-\uF8FF\u1805]((?:§.|\s)*)(?=(?:§.)*[A-Z])""")
    private val SPACES = Regex(""" ((?:§.)*) +""")
    private val GRANTS = Regex("""^((?:§.)*)Grants (?=(?:§.)*\+)""")
    private val AND = Regex(""", and((?:§.)*) (?=(?:§.)*\+)""")
    private val SLOT = Regex("""§.\[(?:§.)*[^\]§]*(?:§.)*]""")
    private const val ENDS = ".!?)"

    fun short(blocks: List<Block>, hidden: Set<String>, enchants: Enchants, paint: (String) -> String = { it }) =
        lines(blocks.filter { it.section.word.isEmpty() || it.section.word !in hidden }) { block, size ->
            when (block.section) {
                Section.STATS -> listOf(numbers(block, "brackets" !in hidden))
                Section.GEMS -> listOf(gems(block, isWhole = false))
                Section.ENCHANTS -> if ("enchants" in hidden) names(block, enchants, paint) else same(block, size, paint)
                Section.BUILT_IN -> join(block.lines).map { Line.Words(builtIn(it), Size.TEXT) }
                Section.PART -> part(block, "help" !in hidden)
                Section.ABILITY -> ability(block, "click" !in hidden)
                Section.BONUS -> bonus(block)
                else -> same(block, size)
            }
        }

    /** Every line, as Hypixel wrote it. */
    fun whole(blocks: List<Block>, enchants: Enchants, paint: (String) -> String = { it }) = lines(blocks) { block, size ->
        when (block.section) {
            Section.STATS -> listOf(numbers(block, isWhole = true))
            Section.GEMS -> listOf(gems(block, isWhole = true))
            Section.ENCHANTS -> same(block, size) { if (enchants.names(it, isFirst = true) == null) it else paint(it) }
            Section.PART -> same(block, size, part = kind(block))
            else -> same(block, size)
        }
    }

    private fun lines(blocks: List<Block>, write: (Block, Size) -> List<Line>): List<Line> {
        val isButton = blocks.all { it.section == Section.NAME || it.section == Section.OTHER }
        val out = mutableListOf<Line>()
        var before: Section? = null
        for (block in blocks) {
            val size = when (block.section) {
                Section.NAME -> Size.NAME
                Section.STATS, Section.GEMS, Section.METER -> Size.STATS
                Section.ENCHANTS -> Size.ENCHANTS
                Section.OTHER -> if (isButton) Size.STATS else Size.TEXT
                else -> Size.TEXT
            }
            val new = write(block, size)
            // Parts are a list with one line for each.
            val isList = before == Section.PART && block.section == Section.PART && new.size == 1
            if (block.isApart && out.isNotEmpty() && !isList) out += Line.Gap
            out += new
            before = block.section
        }
        return out
    }

    private fun same(block: Block, size: Size, part: String = "", paint: (String) -> String = { it }) =
        block.lines.mapIndexed { i, line -> Line.Words(paint(line), size, part = if (i == 0) part else "") }

    private fun same(block: Block, size: Size, paint: (String) -> String) = same(block, size, "", paint)

    private fun numbers(block: Block, isWhole: Boolean) = Line.Numbers(
        block.lines.map { line ->
            val shown = if (isWhole) line else Stat.short(line)
            Reader.plain(shown).substringBefore(": ") to shown.substringAfter(": ").trim()
        },
    )

    private fun gems(block: Block, isWhole: Boolean) = block.lines.single().let { line ->
        Line.Gems(line.substringBefore(" §"), SLOT.findAll(line).map { it.value }.toList(), isWhole)
    }

    /** What stands between the names is their text. */
    private fun names(block: Block, enchants: Enchants, paint: (String) -> String): List<Line> {
        val names = mutableListOf<String>()
        for (line in block.lines) names += enchants.names(line, isFirst = names.isEmpty()).orEmpty()
        return listOf(Line.Names(names.map(paint)))
    }

    private fun builtIn(text: String) = text.replace(GRANTS, "$1").replace(AND, ",$1 ").let {
        if (it.count { sign -> sign == '.' } == 1) it.removeSuffix(".") else it
    }

    private fun kind(block: Block) =
        PART.find(Reader.plain(block.lines[0]))?.groupValues?.get(1) ?: Reader.plain(block.lines[0]).substringBefore(' ')

    private fun part(block: Block, hasHelp: Boolean): List<Line> {
        val head = block.lines[0]
        val body = block.lines.drop(1)
        val text = Reader.plain(head)
        if (NO_PART.matches(text)) {
            return listOf(Line.Words(head, Size.TEXT)) + if (hasHelp) join(body).map { Line.Words(it, Size.TEXT) } else emptyList()
        }
        if (!PART.matches(text)) return listOf(Line.Words(head, Size.STATS)) + join(body).map { Line.Words(it, Size.TEXT) }
        val changes = body.map(::tidy).reduceOrNull { all, line ->
            all + (if (Reader.plain(line).first() in "+-0123456789") "§7, " else " ") + line
        }
        return listOf(Line.Words("${color(head)}${kind(block)} ${changes.orEmpty()}", Size.TEXT))
    }

    /** The colour of the last word: the first can be a sign. */
    private fun color(coded: String) = coded.lastIndexOf('§').let { if (it < 0) "" else coded.substring(it, it + 2) }

    private fun ability(block: Block, hasClick: Boolean): List<Line> {
        val head = block.lines[0]
        val click = ABILITY.find(Reader.plain(head))?.groupValues?.get(2).orEmpty()
        val name = head.replace(Regex(""" *(?:§.)*${Regex.escape(click)}$"""), "")
        val title = when {
            click.isEmpty() || hasClick -> head
            PLAIN_CLICK.matches(click) -> name
            else -> "$name §e${click.lowercase()}"
        }
        val (costs, body) = block.lines.drop(1).partition { COST.matches(Reader.plain(it)) }
        val right = costs.joinToString(" ") { line ->
            val (what, number) = COST.find(Reader.plain(line))!!.destructured
            if (what.isEmpty()) "§a$number" else "§b$number ${what.lowercase()}"
        }
        return listOf(Line.Words(title, Size.STATS, right)) + join(body).map { Line.Words(it, Size.TEXT) }
    }

    private fun bonus(block: Block): List<Line> {
        val head = block.lines[0]
        val title = if (REFORGE_BONUS.matches(Reader.plain(head))) head.replace(" Bonus", "") else head
        return listOf(Line.Words(title, Size.STATS)) + join(block.lines.drop(1)).map { Line.Words(it, Size.TEXT) }
    }

    /** Hypixel breaks its texts for its own width. A new sentence that came with a line of its own keeps it. */
    private fun join(lines: List<String>): List<String> {
        val out = mutableListOf<String>()
        for (line in lines) {
            val last = out.lastOrNull()
            if (last == null || Reader.plain(last).last() in ENDS || METER.matches(Reader.plain(line))) {
                out += line
            } else {
                out[out.lastIndex] = "$last $line"
            }
        }
        return out.map(::tidy)
    }

    private fun tidy(text: String) = text.replace(SIGN, "$1").replace(SPACES, "$1 ").trim()

    /** The same as plain lines, for all that reads a tooltip. */
    fun text(lines: List<Line>): List<String> = lines.flatMap { line ->
        when (line) {
            is Line.Words -> listOf(line.text + if (line.right.isEmpty()) "" else "  ${line.right}")
            is Line.Numbers -> line.cells.map { (name, number) -> "§7$name: $number" }
            is Line.Gems -> listOf((listOf(line.label) + line.slots).joinToString(" "))
            is Line.Names -> listOf(line.names.joinToString("§7, "))
            Line.Gap -> listOf("")
        }
    }
}
