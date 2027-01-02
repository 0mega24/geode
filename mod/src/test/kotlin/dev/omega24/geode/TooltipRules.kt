package dev.omega24.geode

import dev.omega24.geode.Seen.Companion.low
import dev.omega24.geode.Seen.Companion.text
import dev.omega24.geode.core.plain
import dev.omega24.geode.game.Stat
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.module.tooltips.Boosters
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.Size
import dev.omega24.geode.module.tooltips.Slot
import dev.omega24.geode.module.tooltips.ink
import dev.omega24.geode.ui.components.Dots
import dev.omega24.geode.ui.components.IconDrawing
import dev.omega24.geode.ui.components.Ink
import dev.omega24.geode.ui.components.Mark
import dev.omega24.geode.ui.components.Picture
import net.minecraft.network.chat.Style
import kotlin.math.abs

/** [wrong] is null when a card keeps the rule. [always] means with all options, [button] for those of a menu too. */
class Rule(
    val name: String,
    val always: Boolean = false,
    val button: Boolean = false,
    val on: (Item) -> Boolean = { true },
    val wrong: (Seen) -> String?,
) {
    override fun toString() = name
}

/** One set of rules for every item, on where things stand. `docs/design/tooltips.md` says them. */
object TooltipRules {
    val ALL = listOf(
        Rule("a card is as wide as you want", always = true, button = true, wrong = ::width),
        Rule("a card is not too high", always = true, button = true, wrong = ::height),
        Rule("all stands inside of the card", always = true, button = true, wrong = ::inside),
        Rule("nothing lies on another thing", always = true, button = true, wrong = ::apart),
        Rule("the name is not smaller than the stats", always = true, button = true, wrong = ::nameSize),
        Rule("the name has no more rows than it needs", always = true, button = true, wrong = ::nameRows),
        Rule("the stars are alone and as large as the name", always = true, wrong = ::stars),
        Rule("a line under the head has the same room on both sides", always = true, wrong = ::line),
        Rule("between two groups is always the same room", always = true, button = true, wrong = ::spacing),
        Rule("gems and boosters are boxes in rows of their own", wrong = ::slots),
        Rule("boosters say what they give", on = ::isAboutBoosters, wrong = ::boosters),
        Rule("a picture is in the middle of its lines", always = true, wrong = ::centred),
        Rule("each installed part has a box", on = { parts(it).isNotEmpty() }, wrong = ::partBoxes),
        Rule("the name of a skin or dye is below the name", always = true, wrong = ::look),
        Rule("that leather is dyed stands only with Alt", wrong = ::dyed),
        Rule("sources and years stand out", wrong = ::told),
        Rule("what fits beside a text is not below it", always = true, wrong = ::beside),
        Rule("a cost is beside its ability", wrong = ::costs),
        Rule("there are no two spaces", wrong = ::spaces),
        Rule("numbers end at the right edge", always = true, wrong = ::rightEdge),
        Rule("dots touch nothing", always = true, wrong = ::dots),
        Rule("a wide gap has dots", wrong = ::gaps),
        Rule("each stat has its sign", wrong = ::statSigns),
        Rule("brackets are there where they should be", wrong = ::brackets),
        Rule("a text has our signs, apart from their words", wrong = ::textSigns),
        Rule("the rarity is the last of all", wrong = ::rarityLast),
        Rule("no word is alone in a row", always = true, wrong = ::alone),
        Rule("with Alt all is there", wrong = ::whole),
        Rule("nothing stands twice", always = true, wrong = ::once),
        Rule("each text can be read", always = true, button = true, wrong = ::readable),
        Rule("with both keys it says what both say", wrong = ::both),
        Rule("an item with an ultimate misses none", wrong = ::oneUltimate),
    )

    /** A button of a menu says all that it says without us. */
    val BUTTON = ALL.filter { it.button } + listOf(
        Rule("a button has the same words in the same order", wrong = ::sameWords),
        Rule("a button has the same groups", wrong = ::sameGroups),
        Rule("the rows of one line start below its first word", wrong = ::hanging),
    )

    /** The words of a button may need less than a card of an item has, and then there is no more. */
    private fun width(seen: Seen): String? {
        val (window, card) = seen.window to seen.layout
        val least = if (seen.keys == Keys.BUTTON) 0 else window.least * window.scale - card.unit
        val room = least..window.most * window.scale
        return "${card.width} wide".takeIf { card.width !in room }
    }

    private fun height(seen: Seen) =
        "${seen.layout.height} high".takeIf { seen.layout.height > seen.window.highest + seen.layout.unit }

    private fun inside(seen: Seen) = seen.marks
        .find { it.x < 0 || it.x + it.width > seen.layout.inner || it.bottom > seen.layout.content }
        ?.let { "${name(it)} ends at ${it.x + it.width} of ${seen.layout.inner}" }

    private fun apart(seen: Seen): String? {
        val all = seen.marks.sortedBy { it.y }
        return all.withIndex().firstNotNullOfOrNull { (i, one) ->
            all
                .listIterator(i + 1)
                .asSequence()
                .takeWhile { it.y < one.bottom }
                .find { one.x < it.x + it.width && it.x < one.x + one.width }
                ?.let { "${name(one)} lies on ${name(it)}" }
        }
    }

    private fun nameSize(seen: Seen) =
        "the name has ${seen.names[0].scale}".takeIf { seen.names.any { it.scale < seen.layout.unit } }

    /** It gets as small as the stats before it breaks. */
    private fun nameRows(seen: Seen): String? {
        val size = seen.names[0].scale.toInt()
        if (seen.names.size > 1 && size > seen.layout.unit) return "a name of $size breaks and could be smaller"
        val room = (seen.layout.inner - seen.names[0].x) / size
        val least = TooltipItems.font.splitLines(ink(seen.head.name).text, room, Style.EMPTY).size
        return "the name has ${seen.names.size} rows, not $least".takeIf { seen.names.size > least }
    }

    private fun stars(seen: Seen): String? {
        val isMixed = seen.names.any { STARS.containsMatchIn(text(it)) }
        val isAlone = seen.stars?.let { STARS.matches(text(it).trim()) && it.scale == seen.names[0].scale } != false
        return "the stars are not alone or not as large".takeIf { isMixed || !isAlone }
    }

    private fun line(seen: Seen): String? {
        val isFoot = { line: Line -> line is Line.Gap || (line is Line.Words && line.isFoot) }
        val isNamed = { line: Line -> line is Line.Words && line.isLook && seen.names.size == 1 }
        val hasRest = seen.lines.drop(1).any { !isFoot(it) && !isNamed(it) }
        val line = seen.divider ?: return "no line under the head".takeIf { hasRest }
        if (!hasRest) return "a line, and nothing below it"
        val above = line.y - seen.marks.filter { it.y < line.y }.maxOf(::low)
        val below = seen.marks.filter { it.y >= line.bottom }.minOf { it.y } - line.bottom
        return "$above above the line and $below below".takeIf { above != below }
    }

    /** In pixels of the screen: the line can not always stand in the exact middle. */
    private fun spacing(seen: Seen): String? {
        val (card, room) = seen.layout to seen.layout.pad
        val marks = seen.marks - setOfNotNull(seen.divider)
        val ends = card.rows.filter { it.isGap }.map { it.top } + listOfNotNull(seen.divider?.y)
        val wrong = ends.firstNotNullOfOrNull { end ->
            val (above, below) = marks.partition { it.y < end }
            (below.minOf { it.y } - above.maxOf(::low)).takeIf { it !in room..room + 1 }
        }
        val last = card.height - room - marks.maxOf(::low)
        return when {
            wrong != null -> "$wrong between two groups, not $room"
            !card.isTall && last !in room until room + card.unit -> "$last below the last line, not $room"
            else -> null
        }
    }

    private fun slots(seen: Seen): String? {
        val count = seen.lines.filterIsInstance<Line.Gems>().sumOf { it.slots.size }
        val rows = seen.rows.filter { row -> row.any { it in seen.gems } }
        val side = (if (seen.keys.isWhole) Slot.LARGE else Slot.SMALL) * seen.layout.unit
        return when {
            seen.gems.size != count -> "${seen.gems.size} boxes for $count slots"
            rows.flatten().any { it !in seen.gems } -> "a word beside the slots"
            rows.any { it[0].x != 0 } -> "the slots do not start at the left"
            seen.gems.any { it.width != side } -> "boxes ${seen.gems.map { it.width }} wide, not $side"
            else -> null
        }
    }

    private fun hasBoosters(item: Item) = item.lines.any { it.plain.startsWith("Boosters: ") }

    private fun isAboutBoosters(item: Item) = hasBoosters(item) || Boosters.gives(item.id).isNotEmpty()

    private fun boosters(seen: Seen): String? {
        if (!hasBoosters(seen.item)) {
            val gives = seen.lines.filterIsInstance<Line.Numbers>().flatMap { all -> all.cells.map { it.name } }
            return "it gives something only $gives".takeIf { gives != listOf("On axes", "On armor", "On equipment") }
        }
        if (!seen.keys.isWhole && !seen.keys.hasShift) {
            val count = seen.lines.filterIsInstance<Line.Count>().find { it.text.plain == "Boosters" }
            val numbers = count?.gives.orEmpty().map { it.number }
            return "without what each gives: $numbers".takeIf { numbers.isEmpty() || numbers.any { '+' !in it } }
        }
        val slots = seen.lines
            .filterIsInstance<Line.Gems>()
            .find { "Boosters: " in it.text }
            ?.slots
        if (slots == null || slots.any { Boosters.item(it) == null }) return "no slot with the item: $slots"
        return seen.inks
            .map(::text)
            .find { "ooster" in it }
            ?.let { "'$it' says what the slots show" }
    }

    /** What stands beside a picture goes on to the next one, or to the end of the group. */
    private fun centred(seen: Seen) =
        (seen.marks.filter { it.what is Picture } + seen.parts).firstNotNullOfOrNull { picture ->
            val rows = seen.layout.rows
            val start = rows.last { it.says == null && it.top <= picture.y }.top
            val end = rows.find { it.top > start && (it.isGap || it.says == null) }?.top ?: Int.MAX_VALUE
            val beside = seen.inks.filter { it.x >= picture.x + picture.width && it.y in start until end }
            if (beside.isEmpty()) return@firstNotNullOfOrNull "a picture without a text"
            val off = picture.y + picture.bottom - beside.minOf { it.y } - beside.maxOf(::low)
            "a picture is ${off / 2} from the middle of its lines".takeIf { abs(off) > 2 * seen.layout.unit }
        }

    private fun parts(item: Item) = item.lines
        .drop(1)
        .map(String::plain)
        .filter(PART::matches)

    fun isNoPart(line: String) = line.endsWith(" NONE") || line.endsWith(": Not Installed")

    private fun partBoxes(seen: Seen): String? {
        if (!seen.keys.isWhole) return null
        val lines = parts(seen.item)
        val missing = lines.count(::isNoPart)
        val boxes = seen.parts
        val said = seen.layout.texts.count { "not installed" in it.string }
        return when {
            boxes.size != lines.size -> "${boxes.size} boxes for ${lines.size} parts"
            boxes.any { (it.what as Slot).side != Slot.LARGE || it.x != 0 } -> "a box unlike that of a gem"
            boxes.count { (it.what as Slot).state == Slot.State.OPEN } != missing -> "not $missing empty boxes"
            boxes.zipWithNext().any { (one, next) -> next.y - one.bottom < seen.layout.pad } -> "two boxes touch"
            said != missing -> "$said say that they are missing, not $missing"
            else -> null
        }
    }

    /** Beside the picture, or at the edge below it; without a picture both are the same place. */
    private fun look(seen: Seen): String? {
        val looks = seen.words.filter { it.isLook }.map { squeeze(it.text) }
        val isOneRow = seen.names.size == 1
        val wrong = seen.inks
            .filter { squeeze(text(it)) in looks }
            .find { (it.x == seen.names[0].x) != (isOneRow || !seen.options.hasPicture) }
        if (wrong != null) return "${name(wrong)} stands at ${wrong.x}, the name has ${seen.names.size} rows"
        val all = squeeze(seen.layout.texts.joinToString("") { it.string })
        return looks.find { isOneRow && it !in all }?.let { "$it is gone" }
    }

    private fun dyed(seen: Seen): String? {
        if (seen.keys.isWhole) return null
        val ours = TooltipCards.DYED + TooltipCards.COLOR
        return seen.lines
            .flatMap { it.texts }
            .map(String::plain)
            .find { it in ours || "(id " in it }
            ?.let { "it says '$it'" }
    }

    private fun told(seen: Seen) = seen.words.filter { it.size == Size.TEXT }.firstNotNullOfOrNull { line ->
        val text = ink(line.text).text
        val colors = text.siblings.flatMap { part -> part.string.map { part.style.color?.value } }
        val quiet = listOf(Theme.quiet, Theme.dark).map { it and 0xFFFFFF }
        TOLD
            .findAll(text.string)
            .map { it.groups[1] ?: it.groups[2]!! }
            .find { colors[it.range.first] in quiet }
            ?.let { "'${it.value}' does not stand out in '${text.string}'" }
    }

    /** But for the number of a bar that is turned off. */
    private fun beside(seen: Seen) = seen.rows.zip(seen.layout.rows).zipWithNext().firstNotNullOfOrNull { (one, next) ->
        val left = one.first.singleOrNull()?.takeIf { it.what is Ink && !seen.isRight(it) }
        val right = next.first.singleOrNull()?.takeIf(seen::isRight)
        val isBar = next.second.says
            ?.string
            .orEmpty()
            .startsWith("  ")
        if (left == null || right == null || isBar) return@firstNotNullOfOrNull null
        val need = left.x + left.width + 5 * seen.layout.unit + right.width
        "'${text(right)}' would fit beside '${text(left)}'".takeIf { need <= seen.layout.inner }
    }

    private fun costs(seen: Seen): String? {
        if (seen.keys.isWhole) return null
        val texts = seen.words.map { it.text.plain }
        return texts.dropWhile { !it.startsWith("Ability: ") }.find(COST::matches)?.let { "'$it' is not beside it" }
    }

    private fun spaces(seen: Seen): String? {
        if (seen.keys.isWhole) return null
        return seen.words
            .map { it.text.plain }
            .find { "  " in it.trim() }
            ?.let { "two spaces in '$it'" }
    }

    /** Two stats beside each other have an edge each. */
    private fun rightEdge(seen: Seen): String? {
        if (seen.lines.any { it is Line.Numbers && it.style != Options.LIST }) return null
        return seen.marks
            .filter(seen::isRight)
            .find { it.x + it.width != seen.layout.inner }
            ?.let(::name)
    }

    private fun dots(seen: Seen) = seen.rows.firstNotNullOfOrNull { row ->
        row.find { it.what is Dots }?.let { _ ->
            val unit = seen.layout.unit
            val isWrong = row.filter { it.what is Dots }.any { dots ->
                (dots.what as Dots).count < 3 || (row - dots).any {
                    it.x < dots.x + dots.width + unit && dots.x < it.x + it.width + unit
                }
            }
            "dots touch in '${Seen.said(row)}'".takeIf { isWrong }
        }
    }

    private fun gaps(seen: Seen) = seen.rows
        .filter { row -> row.none { it.what is Dots } }
        .find { row ->
            val right = row.find(seen::isRight) ?: return@find false
            val before = row.filter { it.x < right.x }.maxOfOrNull { it.x + it.width } ?: return@find false
            right.x - before > MOST_GAP * seen.layout.unit
        }?.let { "a gap without dots in '${Seen.said(it)}'" }

    /** As the user picked it: without a key a known sign is enough. */
    private fun statSigns(seen: Seen): String? {
        fun isNamed(name: String) = seen.rows.any { row ->
            row.any { (it.what as? IconDrawing)?.icon === Signs.of(name) } &&
                row.any { it.what is Ink && text(it) == name }
        }
        val drawn = seen.marks.mapNotNull { (it.what as? IconDrawing)?.icon }
        val groups = seen.lines.mapNotNull { (it as? Line.Numbers)?.cells ?: (it as? Line.Count)?.gives }
        return groups.flatMap { cells -> cells.map { it.name to cells } }.firstNotNullOfOrNull { (name, cells) ->
            val sign = Signs.of(name)
            val isTwice = cells.count { Signs.isKnown(it.name) && Signs.of(it.name) === sign } > 1
            when {
                sign == null -> "$name has no sign".takeIf { STAT_NAME.matches(name) }
                !Signs.isKnown(name) -> "the sign of $name is without its name".takeIf { !isNamed(name) }
                isTwice -> "two have the sign of $name".takeIf { seen.inks.none { name in text(it) } }
                sign !in drawn -> "$name is without its sign"
                seen.keys == Keys.NONE && isNamed(name) -> "$name has a name that it does not need"
                else -> null
            }
        }
    }

    private fun brackets(seen: Seen): String? {
        val has = seen.item.lines
            .map(String::plain)
            .any { BRACKETS.containsMatchIn(it) && Stat.isStat(it.trimEnd()) }
        val cells = seen.lines.filterIsInstance<Line.Numbers>().flatMap { it.cells }
        val isMeant = has && (seen.keys == Keys.ALT || seen.keys == Keys.LIST)
        return "the brackets are gone".takeIf { isMeant && cells.all { it.parts.isEmpty() } }
    }

    private fun textSigns(seen: Seen): String? {
        if (seen.keys.isWhole) return null
        val texts = seen.inks.map(::text)
        val game = texts.find { line -> line.any { Signs.inline(it) != null } }
        if (game != null) return "a sign of Hypixel's font in '$game'"
        return texts
            .find { line -> line.zipWithNext().any { (one, next) -> Signs.icon(one) != null && next.isLetter() } }
            ?.let { "a sign touches its word in '$it'" }
    }

    private fun rarityLast(seen: Seen): String? {
        if (seen.keys.isWhole) return null
        val rarity = seen.item.lines
            .map { it.plain.trim() }
            .lastOrNull(RARITY::matches) ?: return null
        val words = rarity.removeSurrounding("a ", " a").lowercase()
        val isCalm = { line: Line -> line is Line.Words && line.isCalm }
        val last = seen.lines
            .takeLastWhile(isCalm)
            .flatMap { it.texts }
            .joinToString(transform = String::plain)
        val before = seen.lines.dropLastWhile(isCalm).last()
        return when {
            last.lowercase() != words -> "it ends with '$last', not '$words'"
            before !is Line.Gap && before !is Line.Head -> "no gap before '$words'"
            else -> null
        }
    }

    /** A sign or a number and its word are two words. */
    private fun alone(seen: Seen): String? {
        val texts = seen.words.filter { it.wraps }.map { squeeze(it.text) }
        val rows = seen.layout.texts
            .map { it.string }
            .filter { it.isNotBlank() }

        fun hasMany(row: String) = row.trim().any { it == ' ' || it == Ink.BOUND }
        for ((one, next) in rows.zipWithNext()) {
            val both = squeeze(one + next)
            if (!hasMany(next) && hasMany(one) && texts.any { it.length > 1 && it.endsWith(both) }) {
                return "'$next' is alone below '$one'"
            }
            if (NUMBER.containsMatchIn(one) && SIGNED.containsMatchIn(next) && texts.any { both in it }) {
                return "'$one' ends with the number of '$next'"
            }
        }
        val dangling = rows.dropLast(1).filter(DANGLING::containsMatchIn)
        return dangling
            .find { row -> texts.any { squeeze(row) in it && !it.endsWith(squeeze(row)) } }
            ?.let { "'$it' ends with a sign, its word is below" }
    }

    private fun whole(seen: Seen): String? {
        if (!seen.keys.isWhole) return null
        val written = squeeze(seen.lines.flatMap { it.texts }.joinToString(""))
        val drawn = squeeze(seen.layout.texts.joinToString("") { it.string }).replace(":", "")
        return seen.item.lines
            .filterNot { isNoPart(it.plain) }
            .find { line -> squeeze(line).let { it !in written || it.replace(":", "") !in drawn } }
            ?.let { "lost: $it" }
    }

    /** What the item itself says twice may stand there twice. */
    private fun once(seen: Seen): String? {
        val given = seen.item.lines.map(::squeeze)
        val lines = seen.lines
            .flatMap { it.texts }
            .map { it.plain.trim() }
            .filter { it.length > SHORT }
        val counts = lines.groupingBy { it }.eachCount().filterValues { it > 1 }
        return counts.entries
            .find { (line, count) ->
                count > given.count { it == squeeze(line) } && given.count { it in squeeze(line) } < count
            }?.let { "twice: ${it.key}" }
    }

    private fun readable(seen: Seen) = seen.inks
        .flatMap { (it.what as Ink).text.siblings }
        .filter { it.string.isNotBlank() }
        .find { part -> part.style.color?.let { Theme.contrast(it.value, Theme.ground) < LEAST_CONTRAST } == true }
        ?.let { "'${it.string}' is too dark in ${it.style.color}" }

    private fun both(seen: Seen): String? {
        if (seen.keys != Keys.BOTH) return null
        val all = squeeze(seen.lines.flatMap { it.texts }.joinToString(""))
        return seen.advice
            .flatMap { it.lines }
            .find { squeeze(it) !in all }
            ?.let { "it does not say: $it" }
    }

    private fun oneUltimate(seen: Seen): String? {
        val hasOne = seen.item.enchants.keys
            .any { it.startsWith("ultimate_") }
        return seen.words.map { it.text.plain }.find { hasOne && it.startsWith("One ultimate") }
    }

    private fun sameWords(seen: Seen): String? {
        val drawn = seen.layout.texts.joinToString("") { squeeze(it.string) }
        return drawn.takeIf { it != seen.item.lines.joinToString("", transform = ::squeeze) }
    }

    /** A line of crossed out spaces is a gap of its own. */
    private fun sameGroups(seen: Seen): String? {
        val lines = seen.item.lines
        val lore = lines.drop(1).joinToString("\n", transform = String::plain).trim('\n', ' ')
        val groups = if (lore.isEmpty()) 0 else lore.split(Regex("\n\\s*\n")).size
        val gaps = seen.layout.rows.count { it.isGap }
        return "$gaps gaps for $groups groups".takeIf { gaps != groups && lines.none { "§m" in it } }
    }

    private fun hanging(seen: Seen): String? {
        val given = seen.item.lines.mapTo(HashSet(), ::squeeze)
        val rows = seen.inks.filter { it.scale.toInt() == seen.layout.small }
        return rows.zipWithNext().firstNotNullOfOrNull { (one, next) ->
            val isOne = squeeze(text(one) + text(next)) in given && squeeze(text(one)) !in given
            val start = SIGN.find(text(one))?.value.orEmpty()
            val room = one.x + one.scale.toInt() * TooltipItems.font.stringWidth(start).toInt()
            "'${text(next)}' starts at ${next.x} and not at $room".takeIf { isOne && next.x != room }
        }
    }

    private fun name(mark: Mark) = if (mark.what is Ink) "'${text(mark)}'" else mark.what.javaClass.simpleName

    private const val SHORT = 12
    private const val MOST_GAP = 14
    private const val LEAST_CONTRAST = 3f
    val STARS = Regex("[✪➊-➎]+")

    /** Not `On axes`, which says where a booster works. */
    private val STAT_NAME = Regex("[A-Z][a-z]+(?: [A-Z][a-z]+)*")
    private val SIGN = Regex("""^ *(?:[^\p{L}\p{N} ]+[ ${Ink.BOUND}])?""")
    private val TOLD = Regex(
        """(?:^|[.!?] )(?:Obtained|Found|Dropped|Purchased|Sold) (?:from|in|by|during|at) (?:(?:the|an?) )?\W*(\w)""" +
            """|\b[A-Z][a-z]+ (20[12]\d)(?=[.!]|$)""",
    )
    private val PART = Regex(
        """Held Item: .+|(?:\W )?(?!Grants |Put )(?:.+ )?(?:Tank|Engine|Module|Hook|Line|Sinker)""" +
            """(?:: Not Installed| NONE)?""",
    )
    private val DANGLING = Regex("""\S[ \d%][^\x00-\u00FF]\s*$""")

    /** A number at the end of a row, and what belongs to one at the start of the next. */
    private val NUMBER = Regex("""\d%?\s*$""")
    private val SIGNED = Regex("""^\s*[^\x00-\u00FF•▶►]""")
    private val COST = Regex("""(?:Cooldown|\w+ Cost): [\d,.]+[s%]?\W*""")
    private val BRACKETS = Regex("""\([+-][\d,.]+%?\)""")
    private val RARITY = Regex(
        """(?:a )?(?:SHINY )?(?:VERY )?(?:COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL|ULTIMATE)""" +
            """(?: [A-Z ]+?)?(?: a)?""",
    )
}
