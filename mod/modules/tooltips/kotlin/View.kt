package dev.omega24.geode.module.tooltips

import dev.omega24.geode.data.Values

/** The kinds of text that can have a size of their own. */
enum class Size { NAME, STATS, ENCHANTS, TEXT }

/** A stat. [parts] are its brackets: what of the number comes from where, and what it is in a dungeon. */
class Cell(val name: String, val number: String, val parts: List<String> = emptyList())

/** Something installed: [sign] is the one that the game has for it, or a space. */
class Part(val kind: String, val sign: Char = ' ', val isMissing: Boolean = false)

/** What a card is made of. All texts have `§` colours. */
sealed interface Line {
    /** What stands beside the picture of the item. [stars] have the size of the [name]. */
    class Head(val name: String, val stars: String, val notes: List<String>) : Line

    /**
     * [right] stands at the right edge. [part] is what it is about, for its box. A text that
     * [wraps] takes the width that the others need; any other line makes the card wider.
     */
    class Words(
        val text: String,
        val size: Size,
        val right: String = "",
        val part: Part? = null,
        val wraps: Boolean = size == Size.TEXT,
        val isCalm: Boolean = false,
        /** The rarity and the type. */
        val isFoot: Boolean = isCalm,
        /** The name of a skin or a dye; it stands below the name when that is one row. */
        val isLook: Boolean = false,
    ) : Line {
        fun with(text: String, right: String = this.right) =
            Words(text, size, right, part, wraps, isCalm, isFoot, isLook)
    }

    class Numbers(val cells: List<Cell>, val isWhole: Boolean) : Line

    /** What it counts, and the stats that you get for it. */
    class Count(val text: String, val gives: List<Cell>) : Line

    /** In one row when there is room, or [text] below [name]. Both have the size of a description. */
    class Pair(val name: String, val text: String) : Line

    /** Slots such as `§9[§a…§9]`; [text] is the line of the game. */
    class Gems(
        val slots: List<String>,
        val isWhole: Boolean,
        val text: String,
    ) : Line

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
    private val NOTHING = Regex(""":? ?(?:§.)*(?:NONE|Not Installed)$""")
    private val METER by Values.pattern("tooltips.meter")
    private val COUNTER by Values.pattern("tooltips.counter")
    private val CURRENT by Values.pattern("tooltips.current_bonus")
    private val STARS by Values.pattern("tooltips.stars")
    private val LEVEL by Values.pattern("tooltips.level")
    private val PROGRESS by Values.pattern("tooltips.progress")
    private val GOES_ON by Values.pattern("tooltips.goes_on")
    private val APPLY_COST by Values.pattern("tooltips.apply_cost")

    /** All that can wait for the key. The first few are no sections: they are parts of one. */
    val HIDDEN = setOf("brackets", "enchants", "click") + Section.entries.map { it.word }.filter { it.isNotEmpty() }

    /** A sign of Hypixel's font before the word that says the same, and one that stands for the word. */
    private val SIGN = Regex("""([\uE000-\uF6FF\u1805☯❤✎⎋⸙ꕮ४])((?:§.|\s)*)(?=(?:§.)*[A-Z])""")
    private val ALONE = Regex("""[\uE000-\uF6FF☯❤✎⎋⸙ꕮ४]""")
    private val APART = Regex(""" {2,}(?=(?:§.)*\()""")
    private val SKIN by Values.pattern("tooltips.skin")
    private val GAME_DYE by Values.pattern("tooltips.game_dye")
    private val SHARD_ID by Values.pattern("tooltips.shard_id")
    private val START = Regex("""^(?:§.|\s)+""")
    private val CODES = Regex("§x(?:§.){6}|§.")
    private val INDENT = Regex("""^(?:§.| )*""")
    private val END = Regex("""(?:§.|\s)+$""")
    private val SPACES = Regex(""" (?:(?:§.)* )+""")
    private val GRANTS = Regex("""^((?:§.)*)Grants (?=(?:§.)*\+)""")
    private val AND = Regex(""", and((?:§.)*) (?=(?:§.)*\+)""")
    private val SLOT = Regex("""(?:§.)?\[(?:§.)*[^\]§]*(?:§.)*]""")
    private val PARTS = Regex("""(?:§.|\s)*\([+-]?[\d,.]+%?\)""")
    private const val ENDS = ".!?)"
    private const val STARTS = "+-0123456789"

    /** What stands together; between all others there is a gap, also where Hypixel has none. */
    private val GROUPS = Section.entries.map { setOf(it) } + listOf(
        setOf(Section.STATS, Section.BOOSTERS, Section.GEMS),
        setOf(Section.TIER, Section.LOOK),
        setOf(
            Section.LOOK,
            Section.TEXT,
            Section.ACTION,
            Section.NEEDS,
            Section.LIMIT,
            Section.BUILT_IN,
            Section.OTHER,
        ),
        setOf(Section.PART, Section.HELP),
        setOf(Section.REFORGE, Section.SOULBOUND, Section.RARITY, Section.DATE),
    )

    fun short(
        given: List<Block>,
        hidden: Set<String>,
        enchants: Enchants,
        hasSigns: Boolean = true,
        paint: (String) -> String = { it },
    ): List<Line> {
        this.hasSigns = hasSigns
        // That leather is dyed you see, and the number of its colour is for the few who ask.
        val all = given
            .map { Block(it.section, it.lines.filterNot { line -> GAME_DYE.matches(Reader.plain(line)) }, it.isApart) }
            .filter { it.lines.isNotEmpty() }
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
        // The rarity is never away: without the key it is the last line, and small.
        val (rarity, others) = blocks.partition { it.section == Section.RARITY && it.section.word in hidden }
        val shown = costs(others.filter { it.section.word.isEmpty() || it.section.word !in hidden })
        return lines(shown + rarity) { block, size ->
            when (block.section) {
                Section.RARITY -> {
                    if (rarity.isEmpty()) same(block, size) else block.lines.map(::calm)
                }

                Section.LOOK -> {
                    block.lines.map {
                        look(it.take(2) + (SKIN.find(Reader.plain(it))?.groupValues?.get(1) ?: Reader.plain(it)))
                    }
                }

                Section.NOTE -> {
                    listOf(Line.Words("§cReclaim it with §e/reclaim", size))
                }

                Section.STATS -> {
                    listOf(numbers(block, isWhole = "brackets" !in hidden))
                }

                Section.METER -> {
                    meters(block, current)
                }

                Section.BOOSTERS -> {
                    // With the advice there are only slots, as for gems.
                    val gives = block.lines.drop(1).map(::cell)
                    listOf(if (gives.isEmpty()) boosters(block, isWhole = false) else Line.Count("§7Boosters", gives))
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

                Section.TEXT, Section.ACTION, Section.NEEDS, Section.LIMIT -> {
                    texts(block.lines)
                }

                Section.BUILT_IN -> {
                    join(block.lines).map { Line.Words(builtIn(tidy(it)), Size.TEXT) }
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
        }.map(::signed)
    }

    /** What an ability costs is a part of it, also where Hypixel says more about it in between. */
    private fun costs(blocks: List<Block>) = blocks.fold(emptyList<Block>()) { all, block ->
        val at = all.indexOfLast { it.section == Section.ABILITY }
        val (costs, others) = block.lines.partition { COST.matches(Reader.plain(it)) }
        if (at < 0 || block.section == Section.ABILITY || costs.isEmpty()) return@fold all + block
        all.take(at) + Block(Section.ABILITY, all[at].lines + costs, all[at].isApart) + all.drop(at + 1) +
            if (others.isEmpty()) emptyList() else listOf(Block(block.section, others, block.isApart))
    }

    /** The signs that are still those of Hypixel's font, wherever they stand, become ours. */
    private fun signed(line: Line) = when (line) {
        is Line.Head -> {
            Line.Head(own(line.name), line.stars, line.notes.map(::own))
        }

        is Line.Words -> {
            line.with(even(own(line.text)), own(line.right))
        }

        is Line.Count -> {
            Line
                .Count(
                    own(line.text),
                    line.gives.map { if (Signs.of(it.name) == null) Cell(own(it.name), it.number) else it },
                )
        }

        is Line.Pair -> {
            Line.Pair(own(line.name), own(line.text))
        }

        is Line.Numbers -> {
            Line.Numbers(line.cells.map { Cell(it.name, own(it.number), it.parts) }, line.isWhole)
        }

        else -> {
            line
        }
    }

    private var hasSigns = true

    /** Such as `Rare dungeon sword`. What flickers around an upgraded one says nothing. */
    private fun calm(line: String): Line {
        val text = Reader
            .plain(line)
            .trim()
            .removeSurrounding("a ", " a")
            .replace(SHARD_ID, "")
        val color =
            CODES
                .findAll(line.substringBefore(text.take(2)))
                .lastOrNull { it.value[1] !in "klmno" }
                ?.value
                .orEmpty()
        return Line.Words(color + text.take(1) + text.drop(1).lowercase(), Size.TEXT, wraps = false, isCalm = true)
    }

    /** Every line, as Hypixel wrote it. Only a sentence goes on where Hypixel had to break it. */
    fun whole(
        blocks: List<Block>,
        enchants: Enchants,
        paint: (String) -> String = { it },
    ) = lines(blocks) { block, size ->
        when (block.section) {
            Section.LOOK -> {
                block.lines.map(::look)
            }

            Section.STATS -> {
                listOf(Line.Numbers(block.lines.map(::cell), isWhole = true))
            }

            Section.BOOSTERS -> {
                listOf(boosters(block, isWhole = true))
            }

            Section.GEMS -> {
                listOf(gems(block, isWhole = true))
            }

            Section.ENCHANTS -> {
                enchants(block, enchants, paint)
            }

            Section.PART -> {
                listOf(installed(block, size)) + parts(block.lines.drop(1)).map { Line.Words(it, size) }
            }

            Section.ABILITY -> {
                titled(block, Size.STATS)
            }

            Section.BONUS -> {
                titled(block, if (isReforge(block)) size else Size.STATS)
            }

            Section.NOTE, Section.TEXT, Section.ACTION, Section.NEEDS, Section.LIMIT, Section.BUILT_IN -> {
                whole(
                    block.lines,
                )
            }

            Section.METER -> {
                commas(block.lines).map {
                    if (COST.matches(Reader.plain(it))) {
                        Line.Words(it, Size.TEXT)
                    } else {
                        level(it, isWhole = true) ?: meter(it)
                    }
                }
            }

            Section.RARITY -> {
                block.lines.map { Line.Words(it, size, wraps = false, isFoot = true) }
            }

            else -> {
                same(block, size)
            }
        }
    }

    private fun look(line: String) = Line.Words(line, Size.TEXT, isLook = true)

    private fun titled(block: Block, size: Size) =
        listOf(Line.Words(block.lines[0], size)) + whole(block.lines.drop(1))

    private fun whole(lines: List<String>) = join(lines).map { Line.Words(it, Size.TEXT) }

    /** A row of names breaks where the card does; one with a text below it, or a counter, stays a line. */
    private fun enchants(block: Block, enchants: Enchants, paint: (String) -> String): List<Line> {
        val out = mutableListOf<Line>()
        var list = emptyList<String>()
        var text = emptyList<String>()

        fun close() {
            if (list.isNotEmpty()) out += Line.Names(list)
            out += whole(text)
            list = emptyList()
            text = emptyList()
        }
        block.lines.forEachIndexed { i, line ->
            val names = enchants.names(line, isFirst = list.isEmpty())?.map(paint)
            val isLast = i == block.lines.lastIndex || enchants.names(block.lines[i + 1], isFirst = false) == null
            when {
                names == null -> {
                    if (list.isNotEmpty()) close()
                    text += line
                }

                names.size == 1 && list.isEmpty() -> {
                    close()
                    out += Line.Words(paint(line), Size.ENCHANTS)
                }

                else -> {
                    if (text.isNotEmpty()) close()
                    // A list that ends with a comma keeps it.
                    val end = if (isLast && Reader.plain(line).endsWith(',')) "§7," else ""
                    list = list + names.dropLast(1) + (names.last() + end)
                }
            }
        }
        close()
        return out
    }

    /** The stats of a part have a line each; a sentence goes on. */
    private fun parts(lines: List<String>): List<String> {
        val (stats, others) = lines.withIndex().partition { (i, _) ->
            lines.take(i + 1).all { Reader.plain(it).trim().first() in STARTS }
        }
        return stats.map { it.value } + join(others.map { it.value })
    }

    private fun isReforge(block: Block) = REFORGE_BONUS.matches(Reader.plain(block.lines[0]))

    private fun lines(blocks: List<Block>, write: (Block, Size) -> List<Line>): List<Line> {
        val isButton = blocks.all { it.section == Section.NAME || it.section == Section.OTHER }
        val (notes, others) = blocks.partition { it.section == Section.NOTE }
        val out = mutableListOf<Line>()
        var before: Section? = null
        for (block in others) {
            if (block.section == Section.NAME) {
                val texts = notes.flatMap { write(it, Size.TEXT) }.filterIsInstance<Line.Words>().map { it.text }
                out += head(block, texts)
                before = block.section
                continue
            }
            val size = when (block.section) {
                Section.STATS, Section.GEMS, Section.METER -> Size.STATS
                Section.ENCHANTS -> Size.ENCHANTS
                Section.OTHER -> if (isButton) Size.STATS else Size.TEXT
                else -> Size.TEXT
            }
            val new = write(block, size)
            // Parts are a list with one line for each, but boxes stand apart.
            val isPart = before == Section.PART && block.section == Section.PART
            val isBox = isPart && (new[0] as? Line.Words)?.part != null
            val isList = isPart && !isBox && new.size == 1
            // A small line right below a counter says what it is about.
            val isBelow = before == Section.METER && block.section in setOf(Section.TEXT, Section.OTHER)
            val isNew = before != null && before != Section.NAME && !isBelow &&
                (isBox || GROUPS.none { before in it && block.section in it })
            if ((block.isApart || isNew) && out.isNotEmpty() && !isList) out += Line.Gap
            out += new
            before = block.section
        }
        return out
    }

    private fun head(block: Block, notes: List<String>): Line {
        val line = block.lines[0]
        val start = line.indexOfFirst { STARS.matches("$it") }.takeIf { STARS.containsMatchIn(Reader.plain(line)) }
            ?: return Line.Head(line, "", block.lines.drop(1) + notes)
        val name = line.take(start)
        return Line.Head(name.replace(END, ""), color(name) + line.drop(start), block.lines.drop(1) + notes)
    }

    private fun same(block: Block, size: Size) = block.lines.map { Line.Words(it, size) }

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
        for (line in commas(block.lines)) {
            val level = level(line, isWhole = false)
            if (level != null) {
                out += level
                continue
            }
            if (APPLY_COST.containsMatchIn(Reader.plain(line))) {
                out += Line.Words(line.substringAfter(": "), Size.STATS)
                continue
            }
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
                    out += meter(line)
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

    /** A list goes on in the next line. */
    private fun commas(lines: List<String>) = lines.fold(emptyList<String>()) { all, line ->
        if (all.isNotEmpty() && all.last().endsWith(',')) all.dropLast(1) + "${all.last()} $line" else all + line
    }

    private fun meter(line: String) =
        Line.Words(line, Size.STATS, wraps = GOES_ON.containsMatchIn(Reader.plain(line)))

    /** What it is at stands at the right edge. Null for any other line. */
    private fun level(line: String, isWhole: Boolean): Line? {
        val text = Reader.plain(line)
        if (!LEVEL.containsMatchIn(text)) return null
        val (left, right) = when {
            PROGRESS.containsMatchIn(text) -> {
                line.substringBefore(": ") + (if (isWhole) ":" else "") to
                    line.substringAfter(": ")
            }

            APART.containsMatchIn(line) -> {
                line.split(APART, 2).let { it[0] to it[1] }
            }

            else -> {
                return null
            }
        }
        return Line.Words(left, Size.STATS, right)
    }

    private fun plus(number: String) = color(number) + "+" + Reader.plain(number)

    private fun gems(block: Block, isWhole: Boolean) = block.lines.single().let { line ->
        // A slot without a colour of its own has that of the one before it.
        val slots = SLOT.findAll(line).map { found ->
            if (found.value.startsWith('§')) found.value else color(line.substring(0, found.range.first)) + found.value
        }
        Line.Gems(slots.toList(), isWhole, line)
    }

    private fun boosters(block: Block, isWhole: Boolean) =
        block.lines[0].let { Line.Gems(Boosters.slots(it), isWhole, it) }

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
            out += texts(text)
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

    /** The first line of a part. Where nothing is, the box says it, and has the sign. */
    private fun installed(block: Block, size: Size): Line {
        val line = block.lines[0]
        val sign = Reader.plain(line)[0].takeIf { Reader.plain(line).getOrNull(1) == ' ' } ?: ' '
        if (!NO_PART.matches(Reader.plain(line))) return Line.Words(line, size, part = Part(kind(block), sign))
        val name = line.replace(NOTHING, "").replace("$sign ", "")
        return Line.Words("$name §8not installed", size, part = Part(kind(block), sign, isMissing = true))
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
                if (hasHelp) texts(body) else emptyList()
        }
        if (!PART.matches(text)) {
            return listOf(Line.Words(head, Size.STATS)) + texts(body)
        }
        val changes = body.map(::tidy).reduceOrNull { all, line ->
            all + (if (Reader.plain(line).first() in STARTS) "§7, " else " ") + line
        }
        // Numbers can be read at once; a sentence is a text as all others.
        val isText = body.any { Reader.plain(it).trim().first() !in STARTS }
        return listOf(Line.Words("${color(head)}${kind(block)} ${changes.orEmpty()}", Size.TEXT, wraps = isText))
    }

    /** The colour of the last word: the first can be a sign. */
    private fun color(coded: String) = CODES
        .findAll(coded)
        .lastOrNull()
        ?.value
        .orEmpty()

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
        return listOf(Line.Words(title, Size.STATS, right)) + texts(body)
    }

    private fun bonus(block: Block): List<Line> {
        val head = block.lines[0]
        val body = block.lines.drop(1)
        if (isReforge(block)) {
            return listOf(
                Line.Pair(head.replace(" Bonus", ""), builtIn(join(body).joinToString(" ", transform = ::tidy))),
            )
        }
        return listOf(Line.Words(head, Size.STATS)) + texts(body)
    }

    private fun texts(lines: List<String>) = join(lines).map { Line.Words(tidy(it), Size.TEXT) }

    /** Hypixel breaks its texts for its own width. A new sentence that came with a line of its own keeps it. */
    private fun join(lines: List<String>): List<String> {
        val out = mutableListOf<String>()
        for (line in lines) {
            val last = out.lastOrNull()
            val isApart = last == null || Reader.plain(last).trimEnd().last() in ENDS ||
                listOf(last, line).any { METER.matches(Reader.plain(it)) || COST.matches(Reader.plain(it)) }
            if (isApart) {
                out += line
            } else {
                out[out.lastIndex] = "$last $line"
            }
        }
        return out
    }

    /** Our sign stands right before the word of the stat, also where Hypixel has room or a colour between them. */
    private fun own(text: String) = if (!hasSigns) {
        text
    } else {
        text
            .replace(SIGN) { found ->
                Signs.inline(found.groupValues[1].single())?.let { found.groupValues[2] + it + Signs.BESIDE }
                    ?: found.value
            }.replace(ALONE) { found -> "${Signs.inline(found.value.single()) ?: found.value}" }
    }

    /** One space between two words. Two or more before the first are a list under its title. */
    private fun even(text: String): String {
        val start = INDENT.find(text)?.value.orEmpty()
        val isList = start.count(Char::isWhitespace) > 1
        return (if (isList) start else start.filterNot(Char::isWhitespace)) +
            text.drop(start.length).replace(SPACES) { found -> found.value.filterNot(Char::isWhitespace) + " " }
    }

    private fun tidy(text: String) = own(text)
        .replace(SIGN, "$2")
        .replace(SPACES) { found -> found.value.filterNot(Char::isWhitespace) + " " }
        .replace(START) { it.value.filterNot(Char::isWhitespace) }
        .trim()

    /** The same as plain lines, for all that reads a tooltip. */
    fun text(lines: List<Line>): List<String> = lines.flatMap { line ->
        when (line) {
            is Line.Head -> listOf(line.name, line.stars).filter { it.isNotEmpty() } + line.notes
            is Line.Words -> listOf(line.text + if (line.right.isEmpty()) "" else "  ${line.right}")
            is Line.Numbers -> line.cells.map { "§7${it.name}: ${(listOf(it.number) + it.parts).joinToString(" ")}" }
            is Line.Count -> listOf(line.text + line.gives.joinToString("") { "   ${it.number} ${it.name}" })
            is Line.Pair -> listOf("${line.name}  ${line.text}")
            is Line.Gems -> listOf(line.text)
            is Line.Names -> listOf(line.names.joinToString("§7, "))
            Line.Gap -> listOf("")
        }
    }
}
