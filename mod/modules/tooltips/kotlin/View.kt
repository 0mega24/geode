package dev.omega24.geode.module.tooltips

import dev.omega24.geode.data.Values

/** The kinds of text that can have a size of their own. */
enum class Size { NAME, STATS, ENCHANTS, TEXT }

/** A stat. [parts] are its brackets: what of the number comes from where, and what it is in a dungeon. */
class Cell(val name: String, val number: String, val parts: List<String> = emptyList())

/** What a card is made of. All texts have `§` colours. */
sealed interface Line {
    /** [right] stands at the right edge. [part] is the kind of the part that it is about, for its picture. */
    class Words(val text: String, val size: Size, val right: String = "", val part: String = "") : Line

    class Numbers(val cells: List<Cell>, val isWhole: Boolean) : Line

    /** What it counts, and the stats that you get for it. */
    class Count(val text: String, val gives: List<Cell>) : Line

    /** In one row when there is room, or [text] below [name]. Both have the size of a description. */
    class Pair(val name: String, val text: String) : Line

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
    private val COUNTER by Values.pattern("tooltips.counter")
    private val CURRENT by Values.pattern("tooltips.current_bonus")

    /** All that can wait for the key. The first few are no sections: they are parts of one. */
    val HIDDEN = setOf("brackets", "enchants", "click") + Section.entries.map { it.word }.filter { it.isNotEmpty() }

    /** A sign that only Hypixel's own font has, before the word that says the same. */
    private val SIGN = Regex("""[\uE000-\uF8FF\u1805☯]((?:§.|\s)*)(?=(?:§.)*[A-Z])""")
    private val START = Regex("""^(?:§.|\s)+""")
    private val SPACES = Regex(""" ((?:§.)*) +""")
    private val GRANTS = Regex("""^((?:§.)*)Grants (?=(?:§.)*\+)""")
    private val AND = Regex(""", and((?:§.)*) (?=(?:§.)*\+)""")
    private val SLOT = Regex("""(?:§.)?\[(?:§.)*[^\]§]*(?:§.)*]""")
    private val PARTS = Regex("""(?:§.|\s)*\([+-]?[\d,.]+%?\)""")
    private const val ENDS = ".!?)"

    fun short(
        all: List<Block>,
        hidden: Set<String>,
        enchants: Enchants,
        paint: (String) -> String = { it },
    ): List<Line> {
        // An ability can tell what a counter elsewhere on the item has brought so far.
        val hasCounter = all.any { it.section == Section.METER && COUNTER.matches(Reader.plain(it.lines.last())) }
        val current = all
            .filter { it.section != Section.METER }
            .flatMap { it.lines }
            .firstOrNull { CURRENT.matches(Reader.plain(it)) }
            ?.takeIf { hasCounter }
        val blocks = if (current == null) {
            all
        } else {
            all.map { Block(it.section, it.lines - current, it.isApart) }.filter { it.lines.isNotEmpty() }
        }
        return lines(blocks.filter { it.section.word.isEmpty() || it.section.word !in hidden }) { block, size ->
            when (block.section) {
                Section.STATS -> {
                    listOf(numbers(block, isWhole = "brackets" !in hidden))
                }

                Section.METER -> {
                    meters(block, current)
                }

                Section.GEMS -> {
                    listOf(gems(block, isWhole = false))
                }

                Section.ENCHANTS -> {
                    if ("enchants" in
                        hidden
                    ) {
                        names(block, enchants, paint)
                    } else {
                        texts(block, enchants, paint)
                    }
                }

                Section.TEXT, Section.ACTION, Section.NEEDS -> {
                    join(block.lines).map { Line.Words(it, size) }
                }

                Section.BUILT_IN -> {
                    join(block.lines).map { Line.Words(builtIn(it), Size.TEXT) }
                }

                Section.PART -> {
                    part(block, "help" !in hidden)
                }

                Section.ABILITY -> {
                    ability(block, "click" !in hidden)
                }

                Section.BONUS -> {
                    bonus(block)
                }

                else -> {
                    same(block, size)
                }
            }
        }
    }

    /** Every line, as Hypixel wrote it. */
    fun whole(
        blocks: List<Block>,
        enchants: Enchants,
        paint: (String) -> String = { it },
    ) = lines(blocks) { block, size ->
        when (block.section) {
            Section.STATS -> listOf(Line.Numbers(block.lines.map(::cell), isWhole = true))
            Section.GEMS -> listOf(gems(block, isWhole = true))
            Section.ENCHANTS -> same(block, size) { if (enchants.names(it, isFirst = true) == null) it else paint(it) }
            Section.PART -> same(block, size, part = kind(block))
            Section.ABILITY -> titled(block, size)
            Section.BONUS -> if (isReforge(block)) same(block, size) else titled(block, size)
            else -> same(block, size)
        }
    }

    private fun titled(block: Block, size: Size) =
        listOf(Line.Words(block.lines[0], Size.STATS)) + block.lines.drop(1).map { Line.Words(it, size) }

    private fun isReforge(block: Block) = REFORGE_BONUS.matches(Reader.plain(block.lines[0]))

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
        block.lines.map(::cell).map { if (isWhole) it else Cell(it.name, it.number) },
        isWhole = false,
    )

    private fun cell(line: String): Cell {
        val value = line.substringAfter(": ")
        return Cell(
            Reader.plain(line).substringBefore(": "),
            value.replace(PARTS, "").trim(),
            PARTS.findAll(value).map { it.value.replace(" ", "") }.toList(),
        )
    }

    /** A counter and what it gives are one line: `Yogs Killed: 577` and `Mining Speed: 115` below it. */
    private fun meters(block: Block, current: String?): List<Line> {
        val out = mutableListOf<Line>()
        val lines = block.lines.fold(emptyList<String>()) { all, line ->
            if (all.isNotEmpty() && all.last().endsWith(',')) all.dropLast(1) + "${all.last()} $line" else all + line
        }
        for (line in lines) {
            val cell = cell(line)
            val last = out.lastOrNull()
            val stat = Signs.stat(cell.name.removePrefix("Bonus "))
            when {
                // It counts nothing: it only gives.
                last == null && stat != null && stat != cell.name -> {
                    out += Line.Count("§7Bonus", listOf(Cell(stat, plus(cell.number))))
                }

                last is Line.Count && stat != null && COUNTER.matches(Reader.plain(line)) -> {
                    out[out.lastIndex] = Line.Count(last.text, last.gives + Cell(stat, plus(cell.number)))
                }

                COUNTER.matches(Reader.plain(line)) -> {
                    out += Line.Count(line, emptyList())
                }

                else -> {
                    out += Line.Words(line, Size.STATS)
                }
            }
        }
        val last = out.last()
        if (current != null && last is Line.Count) {
            val (number, what) = CURRENT.find(Reader.plain(current))!!.destructured
            val color = color(current.substringBefore(number))
            val name = what.trim().let { Signs.stat(it) ?: it }
            out[out.lastIndex] = Line.Count(last.text, last.gives + Cell(name, color + number))
        }
        return out
    }

    private fun plus(number: String) = color(number) + "+" + Reader.plain(number)

    private fun gems(block: Block, isWhole: Boolean) = block.lines.single().let { line ->
        // A slot without a colour of its own has that of the one before it.
        val slots = SLOT.findAll(line).map { found ->
            if (found.value.startsWith('§')) found.value else color(line.substring(0, found.range.first)) + found.value
        }
        Line.Gems(line.substringBefore(':') + ":", slots.toList(), isWhole)
    }

    /** What stands between the names is their text. */
    private fun names(block: Block, enchants: Enchants, paint: (String) -> String): List<Line> {
        val names = mutableListOf<String>()
        for (line in block.lines) names += enchants.names(line, isFirst = names.isEmpty()).orEmpty()
        return listOf(Line.Names(names.map(paint)))
    }

    /** Each with what it does. A book has only one, and it is what the item is about. */
    private fun texts(block: Block, enchants: Enchants, paint: (String) -> String): List<Line> {
        val isName = block.lines.map { enchants.names(it, isFirst = true) != null }
        val size = if (isName.count { it } == 1) Size.STATS else Size.ENCHANTS
        val out = mutableListOf<Line>()
        var text = mutableListOf<String>()

        fun close() {
            out += join(text).map { Line.Words(it, Size.TEXT) }
            text = mutableListOf()
        }
        block.lines.forEachIndexed { i, line ->
            if (isName[i]) {
                close()
                out += Line.Words(paint(line), size)
            } else {
                text += line
            }
        }
        close()
        return out
    }

    private fun builtIn(text: String) = text.replace(GRANTS, "$1").replace(AND, ",$1 ").let {
        if (it.count { sign -> sign == '.' } == 1) it.removeSuffix(".") else it
    }

    private fun kind(block: Block) =
        PART.find(Reader.plain(block.lines[0]))?.groupValues?.get(1)
            ?: Reader.plain(block.lines[0]).substringBefore(' ')

    private fun part(block: Block, hasHelp: Boolean): List<Line> {
        val head = block.lines[0]
        val body = block.lines.drop(1)
        val text = Reader.plain(head)
        if (NO_PART.matches(text)) {
            return listOf(Line.Words(head, Size.TEXT)) +
                if (hasHelp) join(body).map { Line.Words(it, Size.TEXT) } else emptyList()
        }
        if (!PART.matches(text)) {
            return listOf(Line.Words(head, Size.STATS)) +
                join(body).map { Line.Words(it, Size.TEXT) }
        }
        val changes = body.map(::tidy).reduceOrNull { all, line ->
            all + (if (Reader.plain(line).first() in "+-0123456789") "§7, " else " ") + line
        }
        return listOf(Line.Words("${color(head)}${kind(block)} ${changes.orEmpty()}", Size.TEXT))
    }

    /** The colour of the last word: the first can be a sign. */
    private fun color(coded: String) = coded.lastIndexOf('§').let { if (it < 0) "" else coded.substring(it, it + 2) }

    private fun ability(block: Block, hasClick: Boolean): List<Line> {
        val head = block.lines[0]
        val click = ABILITY
            .find(Reader.plain(head))
            ?.groupValues
            ?.get(2)
            .orEmpty()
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
        val body = join(block.lines.drop(1))
        if (isReforge(block)) return listOf(Line.Pair(head.replace(" Bonus", ""), builtIn(body.joinToString(" "))))
        return listOf(Line.Words(head, Size.STATS)) + body.map { Line.Words(it, Size.TEXT) }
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

    private fun tidy(text: String) = text
        .replace(SIGN, "$1")
        .replace(SPACES, "$1 ")
        .replace(START) { it.value.filterNot(Char::isWhitespace) }
        .trim()

    /** The same as plain lines, for all that reads a tooltip. */
    fun text(lines: List<Line>): List<String> = lines.flatMap { line ->
        when (line) {
            is Line.Words -> listOf(line.text + if (line.right.isEmpty()) "" else "  ${line.right}")
            is Line.Numbers -> line.cells.map { "§7${it.name}: ${(listOf(it.number) + it.parts).joinToString(" ")}" }
            is Line.Count -> listOf(line.text + line.gives.joinToString("") { "   ${it.number} ${it.name}" })
            is Line.Pair -> listOf("${line.name}  ${line.text}")
            is Line.Gems -> listOf((listOf(line.label) + line.slots).joinToString(" "))
            is Line.Names -> listOf(line.names.joinToString("§7, "))
            Line.Gap -> listOf("")
        }
    }
}
