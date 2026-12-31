package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues

/** A button of a menu: each line as it is, and an empty one is a gap. */
fun button(lines: List<String>): List<Line> = listOf(Line.Head(lines[0], "", emptyList())) + lines.drop(1).map {
    val isGap = it.plain.isBlank() && "§m" !in it
    if (isGap) Line.Gap else Line.Words(it, Size.TEXT, wraps = false, hangs = true)
}

/**
 * Which lines of an item show, and how they are written: in one [way] without what everybody knows and as short as it
 * can be said, in the other all of it. [paint] gives the name of an enchant its colours. A book [isBook]: it is about
 * what its enchant does.
 */
class View(
    private val way: Way,
    private val enchants: Enchants,
    isBook: Boolean = false,
    private val paint: (String) -> String = { it },
) {
    private val options = way.options
    private val isWhole = way.isWhole
    private val wording = Wording(options.hasSigns)
    private val counters = Counters(way)
    private val hasEnchantTexts = way.hasEnchantTexts || (isBook && !isWhole)

    /**
     * That leather is dyed you see, and the number of its colour is for the few who ask. The rarity is the last line
     * where it is small, unless you gave it another place.
     */
    fun write(given: List<Block>): List<Line> {
        if (isWhole) return grouped(Places.of(given, way), current = null)
        val all = Places.of(costs(given.keep { !GAME_DYE.matches(it.plain) }), way)
        val current = current(all)
        val blocks = all.keep { it != current }
        val isLast = way.isCalm && way.order == Area.ORDER
        val (rarity, others) = blocks.partition { isLast && it.section == Section.RARITY }
        return grouped(others + rarity, current).map(wording::signed)
    }

    private fun List<Block>.keep(isKept: (String) -> Boolean) =
        map { it.copy(lines = it.lines.filter(isKept)) }.filter { it.lines.isNotEmpty() }

    /** What an ability costs is a part of it, also where Hypixel says more about it in between. */
    private fun costs(blocks: List<Block>) = blocks.fold(emptyList<Block>()) { all, block ->
        val at = all.indexOfLast { it.section == Section.ABILITY }
        val (costs, others) = block.lines.partition(::isCost)
        if (at < 0 || block.section == Section.ABILITY || costs.isEmpty()) return@fold all + block
        val ability = all[at].copy(lines = all[at].lines + costs)
        all.take(at) + ability + all.drop(at + 1) + listOf(block.copy(lines = others)).filter { others.isNotEmpty() }
    }

    /** Between what does not belong together there is a gap, also where Hypixel has none. */
    private fun grouped(blocks: List<Block>, current: String?): List<Line> {
        val (notes, others) = blocks.partition { it.section == Section.NOTE }
        val isButton = blocks.all { it.section == Section.NAME || it.section == Section.OTHER }
        val out = mutableListOf<Line>()
        var above: Section? = null
        for (block in others) {
            val new = when {
                block.section == Section.NAME -> listOf(head(block.lines, notes))
                isButton -> block.lines.map { Line.Words(it, Size.STATS) }
                else -> write(block, current)
            }
            if (above != null && isApart(above, block, new)) out += Line.Gap
            out += new
            above = block.section
        }
        return out
    }

    /** Parts are a list with one line for each, but boxes stand apart. A small line below a counter is about it. */
    private fun isApart(above: Section, block: Block, new: List<Line>): Boolean {
        val isBox = (new.firstOrNull() as? Line.Words)?.part != null
        if (above == Section.PART && block.section == Section.PART) return isBox || (block.isApart && new.size > 1)
        val isBelow = above == Section.METER && block.section in setOf(Section.TEXT, Section.OTHER)
        val isOne = isBelow || above == Section.NAME || GROUPS.any { above in it && block.section in it }
        return block.isApart || !isOne
    }

    private fun head(lines: List<String>, notes: List<Block>): Line {
        val texts = lines.drop(1) + notes.flatMap { note(it.lines) }
        val stars = lines[0].indexOfFirst { STARS.matches("$it") }
        if (stars < 0 || !STARS.containsMatchIn(lines[0].plain)) return Line.Head(lines[0], "", texts)
        val name = lines[0].take(stars)
        val shown = if (options.hasStars) lastColor(name) + lines[0].drop(stars) else ""
        return Line.Head(name.replace(END, ""), shown, texts)
    }

    private fun note(lines: List<String>) = if (isWhole) sentences(lines) else listOf("§cReclaim it with §e/reclaim")

    private fun write(block: Block, current: String?): List<Line> = when (block.section) {
        Section.RARITY -> block.lines.map(::rarity)
        Section.LOOK -> block.lines.map(::look)
        Section.STATS -> listOf(Line.Numbers(block.lines.map(::cell), way.stats))
        Section.METER -> counters.lines(block, current)
        Section.BOOSTERS -> listOf(boosters(block.lines[0], block.lines.drop(1)))
        Section.GEMS -> gems(block.lines.single())
        Section.ENCHANTS -> enchants(block.lines)
        Section.TEXT, Section.ACTION, Section.NEEDS, Section.LIMIT -> texts(block.lines)
        Section.BUILT_IN -> builtIn(block.lines)
        Section.PART -> part(block.lines[0], block.lines.drop(1))
        Section.ABILITY -> ability(block.lines[0], block.lines.drop(1))
        Section.BONUS -> bonus(block.lines[0], block.lines.drop(1))
        else -> block.lines.map { Line.Words(it, Size.TEXT) }
    }

    private fun texts(lines: List<String>) =
        sentences(lines).map { Line.Words(if (isWhole) it else wording.tidy(it), Size.TEXT) }

    private fun builtIn(lines: List<String>) =
        sentences(lines).map { Line.Words(if (isWhole) it else wording.builtIn(it), Size.TEXT) }

    /** Small it is such as `Rare dungeon sword`. What flickers around an upgraded one says nothing. */
    private fun rarity(line: String): Line {
        if (!way.isCalm) return Line.Words(line, Size.TEXT, wraps = !isWhole, isFoot = isWhole)
        val text = line.plain
            .trim()
            .removeSurrounding("a ", " a")
            .replace(SHARD_ID, "")
        val color = COLOR
            .findAll(line.substringBefore(text.take(2)))
            .lastOrNull()
            ?.value
            .orEmpty()
        return Line.Words(color + text.take(1) + text.drop(1).lowercase(), Size.TEXT, wraps = false, isCalm = true)
    }

    /** The name of a skin is enough: where it stands says what it is. */
    private fun look(line: String): Line {
        val name = SKIN.find(line.plain)?.groupValues?.get(1) ?: line.plain
        return Line.Words(if (isWhole) line else line.take(2) + name, Size.TEXT, isLook = true)
    }

    private fun cell(line: String): Cell {
        val value = line.substringAfter(": ")
        val parts = PARTS.findAll(value).map { it.value.replace(" ", "") }.filter { way.hasBrackets }
        return Cell(line.plain.substringBefore(": "), value.replace(PARTS, "").trim(), parts.toList())
    }

    /** What each [gives], when we know it; with the advice and with Alt there are only slots, as for gems. */
    private fun boosters(line: String, gives: List<String>) = if (gives.isEmpty()) {
        Line.Gems(Boosters.slots(line), way.hasItems, line)
    } else {
        Line.Count("§7Boosters", gives.map(::cell))
    }

    /** A slot without a colour of its own has that of the one before it. */
    private fun gems(line: String): List<Line> {
        val all = SLOT.findAll(line).map { found ->
            if (found.value.startsWith('§')) found.value else lastColor(line.take(found.range.first)) + found.value
        }
        val slots = all
            .filter { options.hasLocked || Slot.state(it) != Slot.State.LOCKED }
            .map { if (!options.hasOpen && Slot.state(it) == Slot.State.OPEN) it.replace("§7", "§8") else it }
            .toList()
        return if (slots.isEmpty()) emptyList() else listOf(Line.Gems(slots, way.hasItems, line))
    }

    private fun enchants(lines: List<String>): List<Line> {
        val hasNames = lines.any { enchants.names(it, isFirst = true) != null }
        return when {
            hasNames && !hasEnchantTexts -> listOf(Line.Names(names(lines)))
            isWhole -> wholeEnchants(lines)
            else -> enchantTexts(lines)
        }
    }

    /** What stands between the names is their text. */
    private fun names(lines: List<String>) = lines.fold(emptyList<String>()) { all, line ->
        all + enchants.names(line, isFirst = all.isEmpty()).orEmpty().map(paint)
    }

    /** Each with what it does. A book has only one, and it is what the item is about. */
    private fun enchantTexts(lines: List<String>): List<Line> {
        val names = lines.filter { enchants.names(it, isFirst = true) != null }
        val size = if (names.size == 1) Size.STATS else Size.ENCHANTS
        return lines.runs { above, line -> above in names || line in names }.flatMap { run ->
            if (run[0] in names) listOf(Line.Words(paint(run[0]), size)) else texts(run)
        }
    }

    /** A row of names breaks where the card does; one with a text below it, or a counter, stays a line. */
    private fun wholeEnchants(lines: List<String>): List<Line> {
        val out = mutableListOf<Line>()
        var list = emptyList<String>()
        var text = emptyList<String>()

        fun close() {
            if (list.isNotEmpty()) out += Line.Names(list)
            out += texts(text)
            list = emptyList()
            text = emptyList()
        }
        for ((i, line) in lines.withIndex()) {
            val names = enchants.names(line, isFirst = list.isEmpty())?.map(paint)
            if (if (names == null) list.isNotEmpty() else text.isNotEmpty()) close()
            when {
                names == null -> text = text + line
                names.size == 1 && list.isEmpty() -> out += Line.Words(paint(line), Size.ENCHANTS)
                isListEnd(lines, i) -> list = list + names.dropLast(1) + "${names.last()}§7,"
                else -> list = list + names
            }
        }
        close()
        return out
    }

    /** A list that ends with a comma keeps it. */
    private fun isListEnd(lines: List<String>, i: Int) = lines[i].plain.endsWith(',') &&
        (i == lines.lastIndex || enchants.names(lines[i + 1], isFirst = false) == null)

    /** Without the help there is nothing to say about a part that is not there. */
    private fun part(head: String, lines: List<String>): List<Line> {
        val text = head.plain
        val isMissing = NO_PART.matches(text)
        val body = if (isMissing && way.isAway(Area.HELP)) emptyList() else lines
        return when {
            way.hasParts -> listOf(installed(head, isMissing)) + partTexts(body)
            isMissing -> listOf(Line.Words(head, Size.TEXT)) + texts(body)
            !PART.matches(text) -> listOf(Line.Words(head, Size.STATS)) + texts(body)
            else -> listOf(partInRow(head, body))
        }
    }

    private fun kind(part: String) = PART.find(part.plain)?.groupValues?.get(1) ?: part.plain.substringBefore(' ')

    /** The first line of a part. Where nothing is, the box says it, and has the sign. */
    private fun installed(head: String, isMissing: Boolean): Line {
        val text = head.plain
        val sign = text[0].takeIf { text.getOrNull(1) == ' ' } ?: ' '
        val name = if (isMissing) head.replace(NOTHING, "").replace("$sign ", "") + " §8not installed" else head
        return Line.Words(name, Size.TEXT, part = Part(kind(head), sign, isMissing))
    }

    /** The stats of a part have a line each; a sentence goes on. */
    private fun partTexts(lines: List<String>): List<Line> {
        val stats = lines.takeWhile(::isNumber)
        return (stats + sentences(lines.drop(stats.size))).map { Line.Words(it, Size.TEXT) }
    }

    /** Its kind and what it changes. Numbers can be read at once; a sentence is a text as all others. */
    private fun partInRow(head: String, lines: List<String>): Line {
        val changes = lines.map(wording::tidy).reduceOrNull { all, line ->
            all + (if (isNumber(line)) "§7, " else " ") + line
        }
        val text = "${lastColor(head)}${kind(head)} ${changes.orEmpty()}"
        return Line.Words(text, Size.TEXT, wraps = !lines.all(::isNumber))
    }

    private fun ability(head: String, lines: List<String>): List<Line> {
        val title = if (way.hasClicks) head else named(head)
        if (isWhole) return listOf(Line.Words(title, Size.STATS)) + texts(lines)
        val (costs, body) = lines.partition(::isCost)
        val shown = if (options.hasAbilityTexts) texts(body) else emptyList()
        if (options.costs != Options.RIGHT) return listOf(Line.Words(title, Size.STATS)) + shown + texts(costs)
        return listOf(Line.Words(title, Size.STATS, right = costs.joinToString(" ", transform = ::cost))) + shown
    }

    /** Its name without the click that everybody knows; any other one is not as loud as Hypixel has it. */
    private fun named(head: String): String {
        val click = ABILITY
            .find(head.plain)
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

    /** Such as `50 mana`, or only the time. */
    private fun cost(line: String): String {
        val (what, number) = COST.find(line.plain)!!.destructured
        return if (what.isEmpty()) "§a$number" else "§b$number ${what.lowercase()}"
    }

    private fun bonus(head: String, lines: List<String>): List<Line> {
        val isReforge = REFORGE_BONUS.matches(head.plain)
        val body = if (isWhole || options.hasBonusTexts) lines else emptyList()
        if (isWhole || !isReforge) {
            return listOf(Line.Words(head, if (isReforge) Size.TEXT else Size.STATS)) + texts(body)
        }
        return listOf(Line.Pair(head.replace(" Bonus", ""), wording.builtIn(body.joinToString(" "))))
    }

    private companion object {
        val ABILITY by HypixelValues.pattern("tooltips.ability")
        val PLAIN_CLICK by HypixelValues.pattern("tooltips.plain_click")
        val COST by HypixelValues.pattern("tooltips.cost")
        val REFORGE_BONUS by HypixelValues.pattern("tooltips.reforge_bonus")
        val PART by HypixelValues.pattern("tooltips.part")
        val NO_PART by HypixelValues.pattern("tooltips.no_part")
        val NOTHING = Regex(""":? ?(?:§.)*(?:NONE|Not Installed)$""")
        val STARS by HypixelValues.pattern("tooltips.stars")
        val SKIN by HypixelValues.pattern("tooltips.skin")
        val GAME_DYE by HypixelValues.pattern("tooltips.game_dye")
        val SHARD_ID by HypixelValues.pattern("tooltips.shard_id")

        /** All codes but those of a style. */
        val COLOR = Regex("§x(?:§.){6}|§[^klmno]")
        val END = Regex("""(?:§.|\s)+$""")
        val SLOT = Regex("""(?:§.)?\[(?:§.)*[^\]§]*(?:§.)*]""")
        val PARTS = Regex("""(?:§.|\s)*\([+-]?[\d,.]+%?\)""")

        /** What stands together. */
        val GROUPS = Section.entries.map { setOf(it) } + listOf(
            setOf(Section.STATS, Section.BOOSTERS, Section.GEMS),
            setOf(Section.TIER, Section.LOOK),
            setOf(Section.PART, Section.HELP),
            setOf(Section.REFORGE, Section.SOULBOUND, Section.RARITY, Section.DATE),
            Area.TEXT.sections + setOf(Section.LOOK, Section.ACTION, Section.NEEDS, Section.LIMIT),
        )
    }
}
