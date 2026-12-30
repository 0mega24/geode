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
        /** Where it breaks, the next rows start below its first word and not below its sign. */
        val hangs: Boolean = false,
    ) : Line {
        fun with(text: String, right: String = this.right) =
            Words(text, size, right, part, wraps, isCalm, isFoot, isLook, hangs)
    }

    /** [style] is one of [Look.STATS]. */
    class Numbers(val cells: List<Cell>, val style: String) : Line

    /** What it counts, and the stats that you get for it. */
    class Count(val text: String, val gives: List<Cell>) : Line

    /** In one row when there is room, or [text] below [name]. Both have the size of a description. */
    class Pair(val name: String, val text: String) : Line

    /** Slots such as `§9[§a…§9]`, large ones with the items in them; [text] is the line of the game. */
    class Gems(
        val slots: List<String>,
        val isLarge: Boolean,
        val text: String,
    ) : Line

    /** As many in a row as there is room for. */
    class Names(val names: List<String>) : Line

    data object Gap : Line
}

/** Which lines of an item show, and how they are written. [paint] gives the name of an enchant its colours. */
class View(private val way: Way, private val enchants: Enchants, private val paint: (String) -> String = { it }) {
    /** Without what everybody knows, and as short as it can be said. */
    fun short(given: List<Block>): List<Line> {
        // That leather is dyed you see, and the number of its colour is for the few who ask.
        val all = given
            .map { Block(it.section, it.lines.filterNot { line -> GAME_DYE.matches(Reader.plain(line)) }, it.isApart) }
            .filter { it.lines.isNotEmpty() }
        val shown = Places.of(costs(all), way)
        // An ability can tell what a counter elsewhere on the item has brought so far.
        val hasCounter = shown.any { it.section == Section.METER && COUNTER.matches(Reader.plain(it.lines.last())) }
        val current = shown
            .filter { it.section != Section.METER }
            .flatMap { it.lines }
            .firstOrNull { CURRENT.matches(Reader.plain(it)) }
            ?.takeIf { hasCounter }
        val blocks = if (current == null) {
            shown
        } else {
            shown.map { Block(it.section, it.lines - current, it.isApart) }.filter { it.lines.isNotEmpty() }
        }
        // Small it is the last line, unless you gave it another place.
        val (rarity, others) = blocks.partition { it.section == Section.RARITY && way.isCalm }
        return lines(if (way.order == Area.ORDER) others + rarity else blocks) { block, size ->
            when (block.section) {
                Section.RARITY -> {
                    if (way.isCalm) block.lines.map(::calm) else same(block, size)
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
                    listOf(numbers(block))
                }

                Section.METER -> {
                    meters(block, current)
                }

                Section.BOOSTERS -> {
                    // The numbers come with the line of the game; with the advice there are only slots, as for gems.
                    val gives = block.lines.drop(1).map(::cell)
                    if (gives.isEmpty()) boosters(block) else listOf(Line.Count("§7Boosters", gives))
                }

                Section.GEMS -> {
                    gems(block)
                }

                Section.ENCHANTS -> {
                    if (way.hasTexts) texts(block) else names(block)
                }

                Section.TEXT, Section.ACTION, Section.NEEDS, Section.LIMIT -> {
                    texts(block.lines)
                }

                Section.BUILT_IN -> {
                    join(block.lines).map { Line.Words(builtIn(tidy(it)), Size.TEXT) }
                }

                Section.PART -> {
                    if (way.hasParts) parts(block, size) else part(block)
                }

                Section.ABILITY -> {
                    ability(block)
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
        val (costs, others) = block.lines.partition { isCost(it) }
        if (at < 0 || block.section == Section.ABILITY || costs.isEmpty()) return@fold all + block
        all.take(at) + Block(Section.ABILITY, all[at].lines + costs, all[at].isApart) + all.drop(at + 1) +
            if (others.isEmpty()) emptyList() else listOf(Block(block.section, others, block.isApart))
    }

    /** The signs that are still those of Hypixel's font, wherever they stand, become ours. */
    internal fun signed(line: Line) = when (line) {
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
            Line.Numbers(line.cells.map { Cell(it.name, own(it.number), it.parts) }, line.style)
        }

        else -> {
            line
        }
    }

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
    fun whole(blocks: List<Block>) = lines(Places.of(blocks, way)) { block, size ->
        when (block.section) {
            Section.LOOK -> {
                block.lines.map(::look)
            }

            Section.STATS -> {
                listOf(numbers(block))
            }

            Section.BOOSTERS -> {
                boosters(block)
            }

            Section.GEMS -> {
                gems(block)
            }

            Section.ENCHANTS -> {
                val hasNames = block.lines.any { enchants.names(it, isFirst = true) != null }
                if (way.hasTexts || !hasNames) enchants(block) else names(block)
            }

            Section.PART -> {
                parts(block, size)
            }

            Section.ABILITY -> {
                val head = if (way.hasClicks) block.lines[0] else named(block.lines[0])
                titled(Block(block.section, listOf(head) + block.lines.drop(1)), Size.STATS)
            }

            Section.BONUS -> {
                titled(block, if (isReforge(block)) size else Size.STATS)
            }

            Section.NOTE, Section.TEXT, Section.ACTION, Section.NEEDS, Section.LIMIT, Section.BUILT_IN -> {
                sentences(block.lines)
            }

            Section.METER -> {
                commas(block.lines).map {
                    if (isCost(it)) {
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
        listOf(Line.Words(block.lines[0], size)) + sentences(block.lines.drop(1))

    private fun sentences(lines: List<String>) = join(lines).map { Line.Words(it, Size.TEXT) }

    /** A row of names breaks where the card does; one with a text below it, or a counter, stays a line. */
    private fun enchants(block: Block): List<Line> {
        val out = mutableListOf<Line>()
        var list = emptyList<String>()
        var text = emptyList<String>()

        fun close() {
            if (list.isNotEmpty()) out += Line.Names(list)
            out += sentences(text)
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

    /** With its picture. Without the help there is nothing to say about a part that is not there. */
    private fun parts(block: Block, size: Size): List<Line> {
        val hasBody = Area.HELP !in way.away || !NO_PART.matches(Reader.plain(block.lines[0]))
        val body = if (hasBody) parts(block.lines.drop(1)) else emptyList()
        return listOf(installed(block, size)) + body.map { Line.Words(it, size) }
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
        val notes = block.lines.drop(1) + notes
        val start = line.indexOfFirst { STARS.matches("$it") }.takeIf { STARS.containsMatchIn(Reader.plain(line)) }
            ?: return Line.Head(line, "", notes)
        val name = line.take(start)
        return Line.Head(name.replace(END, ""), if (way.hasStars) color(name) + line.drop(start) else "", notes)
    }

    private fun same(block: Block, size: Size) = block.lines.map { Line.Words(it, size) }

    private fun numbers(block: Block) = Line.Numbers(
        block.lines.map(::cell).map { if (way.hasBrackets) it else Cell(it.name, it.number) },
        way.stats,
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
                    out += Line.Count(BONUS, listOf(Cell(stat, plus(cell.number))))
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
        if (!way.hasGives) {
            return out.map {
                if (it is Line.Count && it.text != BONUS) Line.Count(it.text, emptyList()) else it
            }
        }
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

    private fun gems(block: Block): List<Line> {
        val line = block.lines.single()
        // A slot without a colour of its own has that of the one before it.
        val slots = SLOT
            .findAll(line)
            .map { found ->
                val start = if (found.value.startsWith('§')) "" else color(line.substring(0, found.range.first))
                start + found.value
            }.filter { way.hasLocked || Piece.Slot.state(it) != Piece.Slot.State.LOCKED }
            .map { if (!way.hasOpen && Piece.Slot.state(it) == Piece.Slot.State.OPEN) it.replace("§7", "§8") else it }
            .toList()
        return if (slots.isEmpty()) emptyList() else listOf(Line.Gems(slots, way.hasItems, line))
    }

    private fun boosters(block: Block) =
        listOf(Line.Gems(Boosters.slots(block.lines[0]), way.hasItems, block.lines[0]))

    /** What stands between the names is their text. */
    private fun names(block: Block): List<Line> {
        val names = mutableListOf<String>()
        for (line in block.lines) names += enchants.names(line, isFirst = names.isEmpty()).orEmpty()
        return listOf(Line.Names(names.map(paint)))
    }

    /** Each with what it does. A book has only one, and it is what the item is about. */
    private fun texts(block: Block): List<Line> {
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

    private fun part(block: Block): List<Line> {
        val head = block.lines[0]
        val body = block.lines.drop(1)
        val text = Reader.plain(head)
        if (NO_PART.matches(text)) {
            return listOf(Line.Words(head, Size.TEXT)) +
                if (Area.HELP in way.away) emptyList() else texts(body)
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

    /** Its name without the click that everybody knows; any other one is not as loud as Hypixel has it. */
    private fun named(head: String): String {
        val click = ABILITY
            .find(Reader.plain(head))
            ?.groupValues
            ?.get(2)
            .orEmpty()
        val name = head.replace(Regex(""" *(?:§.)*${Regex.escape(click)}$"""), "")
        return when {
            click.isEmpty() -> head
            PLAIN_CLICK.matches(click) -> name
            else -> "$name §e${click.lowercase()}"
        }
    }

    private fun ability(block: Block): List<Line> {
        val title = if (way.hasClicks) block.lines[0] else named(block.lines[0])
        val (costs, body) = block.lines.drop(1).partition(::isCost)
        val right = costs.joinToString(" ") { line ->
            val (what, number) = COST.find(Reader.plain(line))!!.destructured
            if (what.isEmpty()) "§a$number" else "§b$number ${what.lowercase()}"
        }
        return listOf(Line.Words(title, Size.STATS, if (way.isCostRight) right else "")) +
            (if (way.hasAbilities) texts(body) else emptyList()) +
            (if (way.isCostRight) emptyList() else texts(costs))
    }

    private fun bonus(block: Block): List<Line> {
        val head = block.lines[0]
        val body = if (way.hasBonuses) block.lines.drop(1) else emptyList()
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
                listOf(last, line).any { METER.matches(Reader.plain(it)) || isCost(it) }
            if (isApart) {
                out += line
            } else {
                out[out.lastIndex] = "$last $line"
            }
        }
        return out
    }

    /** Our sign stands right before the word of the stat, also where Hypixel has room or a colour between them. */
    private fun own(text: String) = if (!way.hasSigns) {
        text
    } else {
        text
            .replace(SIGN) { found ->
                val (sign, gap, stat) = found.destructured
                // Hypixel has one sign for all that is mined, we have one for gemstones.
                (Signs.letter(Reader.plain(stat)) ?: Signs.inline(sign.single()))?.let { gap + it + Signs.BESIDE }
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

    internal fun tidy(text: String) = own(text)
        .replace(SIGN, "$2")
        .replace(SPACES) { found -> found.value.filterNot(Char::isWhitespace) + " " }
        .replace(START) { it.value.filterNot(Char::isWhitespace) }
        .trim()

    companion object {
        /** A button of a menu: each line as it is, and an empty one is a gap. */
        fun button(lines: List<String>): List<Line> = listOf(Line.Head(lines[0], "", emptyList())) +
            lines.drop(1).map {
                val isGap = Reader.plain(it).isBlank() && "§m" !in it
                if (isGap) Line.Gap else Line.Words(it, Size.TEXT, wraps = false, hangs = true)
            }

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

        /** A sign of Hypixel's font before the word that says the same, and one that stands for the word. */
        private val SIGN =
            Regex("""([\uE000-\uF6FF\u1805☯❤✎⎋⸙ꕮ४])((?:§.|\s)*)(?=(?:§.)*([A-Z][a-z]*(?:(?: |§.)+[A-Z][a-z]+){0,4}))""")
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
        private const val BONUS = "§7Bonus"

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

        /** Such as `Mana Cost: 45`. */
        fun isCost(line: String) = COST.matches(Reader.plain(line))

        /** The same as plain lines, for all that reads a tooltip. */
        fun text(lines: List<Line>): List<String> = lines.flatMap { line ->
            when (line) {
                is Line.Head -> {
                    listOf(line.name, line.stars).filter { it.isNotEmpty() } + line.notes
                }

                is Line.Words -> {
                    listOf(line.text + if (line.right.isEmpty()) "" else "  ${line.right}")
                }

                is Line.Numbers -> {
                    line.cells.map {
                        "§7${it.name}: ${(listOf(it.number) + it.parts).joinToString(" ")}"
                    }
                }

                is Line.Count -> {
                    listOf(line.text + line.gives.joinToString("") { "   ${it.number} ${it.name}" })
                }

                is Line.Pair -> {
                    listOf("${line.name}  ${line.text}")
                }

                is Line.Gems -> {
                    listOf(line.text)
                }

                is Line.Names -> {
                    listOf(line.names.joinToString("§7, "))
                }

                Line.Gap -> {
                    listOf("")
                }
            }
        }
    }
}
