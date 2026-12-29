package dev.omega24.geode

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.game.Stat
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.module.tooltips.Area
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Boosters
import dev.omega24.geode.module.tooltips.Choices
import dev.omega24.geode.module.tooltips.Chroma
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Frame
import dev.omega24.geode.module.tooltips.Ink
import dev.omega24.geode.module.tooltips.Installed
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Layout
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Look
import dev.omega24.geode.module.tooltips.Paint
import dev.omega24.geode.module.tooltips.Piece
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.Size
import dev.omega24.geode.module.tooltips.Thing
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Way
import dev.omega24.geode.module.tooltips.Writer
import net.minecraft.client.StringSplitter
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.ForkJoinPool
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.io.path.outputStream
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * One set of rules for every item: `docs/design/tooltips.md` says them, this proves them on where things stand. It
 * runs over the items of the pictures, and with `GEODE_RECORDINGS=<folder>` and `GEODE_NEU=<neu.zip>` over all that
 * you ever saw and all that the item data has. `GEODE_RULES=<file>` gets what was found.
 */
class TooltipRulesTest {
    @TempDir
    lateinit var folder: Path
    private val enchants = Enchants.load()

    /** Letters as the game has them, without a window. */
    private val measure = StringSplitter { letter, style ->
        val width = when {
            letter == Signs.BOUND.code -> 4
            letter == Signs.BESIDE.code -> 2
            letter in 0xF700..0xF7FF -> 8
            letter < 0x80 -> WIDTHS[letter]
            else -> 9
        }
        width + if (style.isBold) 1f else 0f
    }

    private class Given(val key: String, val item: Item)

    private class Seen(
        val key: String,
        val view: String,
        val item: Item,
        val lines: List<Line>,
        val layout: Layout,
        val advice: List<Block> = emptyList(),
    ) {
        val texts = layout.rows.zip(layout.tops).flatMap { (row, top) ->
            row.pieces.map { Box(it, it.x, top + it.y, it.x + it.width, top + it.y + it.height) }
        }

        val isWhole = view == "alt" || view == "both"

        /** The boxes of what is installed; the texts beside them are in the next rows. */
        val parts = layout.rows
            .filter { it.height == 0 }
            .flatMap { it.pieces }
            .filterIsInstance<Piece.Slot>()

        /** The rows of the name, without its stars. */
        val names = texts.filter { box ->
            (box.piece as? Piece.Text)?.let {
                it.kind == Size.NAME && !STARS.matches(
                    it.ink.text.string
                        .trim(),
                )
            } ==
                true
        }
    }

    private class Box(val piece: Piece, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun meets(other: Box) =
            left < other.right && other.left < right && top < other.bottom && other.top < bottom

        override fun toString() = if (piece is Piece.Text) "'${piece.ink.text.string}'" else piece.javaClass.simpleName
    }

    /** Null when the card keeps the rule, or what is wrong. Most are for every item, others only for those [on] it. */
    private class Rule(
        val id: String,
        val on: (Item) -> Boolean = { true },
        val check: (Seen, Screen) -> String?,
    ) {
        var items = 0
        val broken = linkedMapOf<String, String>()
    }

    private class Screen(val scale: Int, val width: Int, val height: Int, val least: Int, val most: Int)

    private val rules = listOf(
        Rule("width") { seen, screen ->
            val unit = seen.layout.unit
            "${seen.layout.width} wide".takeIf {
                seen.layout.width !in screen.least * screen.scale - unit..screen.most * screen.scale
            }
        },
        Rule("height") { seen, screen ->
            "${seen.layout.height} high".takeIf { seen.layout.height > highest(screen) + seen.layout.unit }
        },
        Rule("inside") { seen, _ ->
            seen.texts
                .firstOrNull { it.left < 0 || it.right > seen.layout.inner || it.bottom > seen.layout.content }
                ?.let { "$it ends at ${it.right} of ${seen.layout.inner}" }
        },
        Rule("apart") { seen, _ ->
            seen.texts.withIndex().firstNotNullOfOrNull { (i, one) ->
                // What stands far below can not meet it.
                seen.texts
                    .drop(i + 1)
                    .take(NEAR)
                    .firstOrNull { it.meets(one) }
                    ?.let { "$one lies on $it" }
            }
        },
        Rule("name-size") { seen, _ ->
            seen.texts
                .map { it.piece }
                .filterIsInstance<Piece.Text>()
                .filter { it.kind == Size.NAME }
                .firstOrNull { it.size < seen.layout.unit }
                ?.let { "the name has ${it.size}" }
        },
        Rule("stars") { seen, _ ->
            val names = seen.texts
                .map { it.piece }
                .filterIsInstance<Piece.Text>()
                .filter { it.kind == Size.NAME }
            val stars = names.filter {
                STARS.matches(
                    it.ink.text.string
                        .trim(),
                )
            }
            val isMixed = names.any { STARS.containsMatchIn(it.ink.text.string) && it !in stars }
            "the stars are not alone or not as large".takeIf { isMixed || stars.any { it.size != names[0].size } }
        },
        Rule("line") { seen, _ ->
            val at = seen.layout.rows.indexOfFirst { it.pieces.singleOrNull() is Piece.Divider }
            val rest =
                seen.lines
                    .drop(1)
                    .filterNot { it is Line.Words && it.isLook && seen.names.size == 1 }
                    .dropLastWhile { it is Line.Gap || (it is Line.Words && it.isFoot) }
            val hasRest = rest.any { it !is Line.Gap && !(it is Line.Words && it.isFoot) }
            if (at < 0 ||
                !hasRest
            ) {
                return@Rule "a line under the head: ${at >= 0}, a rest: $hasRest".takeIf { at >= 0 == !hasRest }
            }
            val line = seen.texts.single { it.piece is Piece.Divider }
            val above = line.top - seen.texts.filter { it.top < line.top }.maxOf { it.top - it.piece.y + it.piece.low }
            val below = seen.texts.filter { it.top >= line.bottom }.minOf { it.top } - line.bottom
            "$above above the line and $below below".takeIf { above != below }
        },
        Rule("spacing") { seen, _ ->
            val (layout, room) = seen.layout to seen.layout.pad

            fun low(box: Box) = box.top - box.piece.y + box.piece.low
            val gaps = layout.rows.indices.filter { layout.rows[it].isGap }.mapNotNull { i ->
                val above = seen.texts.filter { it.top < layout.tops[i] && it.piece !is Piece.Divider }
                val below = seen.texts.filter { it.top >= layout.tops[i + 1] && it.piece !is Piece.Divider }
                if (above.isEmpty() || below.isEmpty()) null else below.minOf { it.top } - above.maxOf(::low)
            }
            // Pixels of the screen: the line can not always stand in the exact middle.
            val wrong = gaps.firstOrNull { it !in room..room + 1 }
            val end = layout.height - layout.pad - seen.texts.maxOf(::low)
            when {
                wrong != null -> "$wrong between two groups, not $room"
                !layout.isTall && end !in room until room + layout.unit -> "$end below the last line, not $room"
                else -> null
            }
        },
        Rule("slots") { seen, _ ->
            val rows = seen.layout.rows.filter { row -> row.pieces.any { it is Piece.Slot && it !in seen.parts } }
            val sizes = seen.lines.filterIsInstance<Line.Gems>().map { it.slots.size }
            val boxes = rows.flatMap { it.pieces }
            val side = (if (seen.isWhole) Piece.GEM else Piece.SLOT) * seen.layout.unit
            when {
                boxes.size != sizes.sum() -> "${boxes.size} boxes for ${sizes.sum()} slots"
                boxes.any { it !is Piece.Slot } -> "a word beside the slots"
                rows.any { it.pieces[0].x != 0 } -> "the slots do not start at the left"
                boxes.any { it.width != side } -> "boxes ${boxes.map { it.width }} wide, not $side"
                else -> null
            }
        },
        Rule("boosters", { hasBoosters(it) || Boosters.gives(it.id).isNotEmpty() }) { seen, _ ->
            if (!hasBoosters(seen.item)) {
                val gives = seen.lines.filterIsInstance<Line.Numbers>().flatMap { all -> all.cells.map { it.name } }
                return@Rule "it gives something only $gives".takeIf {
                    gives != listOf("On axes", "On armor", "On equipment")
                }
            }
            val count = seen.lines.filterIsInstance<Line.Count>().find { Reader.plain(it.text) == "Boosters" }
            val slots = seen.lines
                .filterIsInstance<Line.Gems>()
                .find { "Boosters: " in it.text }
                ?.slots
            when {
                !seen.isWhole && seen.view != "shift" -> {
                    val numbers = count?.gives.orEmpty().map { it.number }
                    "without what each gives: $numbers".takeIf { numbers.isEmpty() || numbers.any { '+' !in it } }
                }

                slots == null || slots.any { Boosters.item(it) == null } -> {
                    "no slot with the item: $slots"
                }

                else -> {
                    seen.texts.find { "ooster" in "$it" }?.let { "$it says what the slots show" }
                }
            }
        },
        Rule("centred") { seen, _ ->
            val pictures = seen.texts.filter { it.piece is Piece.Picture || it.piece in seen.parts }
            pictures.withIndex().firstNotNullOfOrNull { (i, picture) ->
                val end = minOf(
                    pictures.getOrNull(i + 1)?.let { it.top - it.piece.y } ?: Int.MAX_VALUE,
                    seen.layout.rows.indices
                        .filter { seen.layout.tops[it] > picture.top - picture.piece.y }
                        .firstOrNull { seen.layout.rows[it].isGap }
                        ?.let { seen.layout.tops[it] } ?: Int.MAX_VALUE,
                    seen.texts.firstOrNull { it.piece is Piece.Divider && it.top > picture.top }?.top ?: Int.MAX_VALUE,
                )
                val beside = seen.texts.filter {
                    it.piece is Piece.Text && it.left >= picture.right &&
                        it.top in picture.top - picture.piece.y until end
                }
                if (beside.isEmpty()) return@firstNotNullOfOrNull "a picture without a text"
                val off = picture.top + picture.bottom - beside.minOf { it.top } -
                    beside.maxOf { it.top - it.piece.y + it.piece.low }
                "picture $i is ${off / 2} from the middle of its lines".takeIf { abs(off) > 2 * seen.layout.unit }
            }
        },
        Rule("parts", { parts(it).isNotEmpty() }) { seen, _ ->
            if (!seen.isWhole) return@Rule null
            val lines = seen.item.lines
                .map(Reader::plain)
                .filter { PART.matches(it) }
            val missing = lines.count(::isNoPart)
            val boxes = seen.texts.filter { it.piece in seen.parts }
            val texts = seen.layout.rows.filter { row -> "not installed" in row.text?.string.orEmpty() }
            when {
                seen.parts.size != lines.size -> "${seen.parts.size} boxes for ${lines.size} parts"
                seen.parts.any { it.side != Piece.GEM || it.x != 0 } -> "a box unlike that of a gem"
                seen.parts.count { it.state == Piece.Slot.State.OPEN } != missing -> "not $missing empty boxes"
                boxes.zipWithNext().any { (one, next) -> next.top - one.bottom < seen.layout.pad } -> "two boxes touch"
                texts.size != missing -> "${texts.size} say that they are missing, not $missing"
                else -> null
            }
        },
        Rule("look") { seen, _ ->
            val looks = seen.lines
                .filterIsInstance<Line.Words>()
                .filter { it.isLook }
                .map { squeeze(it.text) }
            if (looks.isEmpty()) return@Rule null
            val names = seen.names
            seen.texts
                .filter { box -> (box.piece as? Piece.Text)?.let { squeeze(it.ink.text.string) in looks } == true }
                .firstOrNull { (it.left == names[0].left) != (names.size == 1) }
                ?.let { "$it stands at ${it.left}, the name has ${names.size} rows" }
                ?: "the name of the skin or dye is gone".takeIf {
                    names.size == 1 &&
                        looks.any { look -> look !in squeeze(seen.layout.texts.joinToString("") { it.string }) }
                }
        },
        Rule("dyed") { seen, _ ->
            if (seen.isWhole) return@Rule null
            View
                .text(seen.lines)
                .map(Reader::plain)
                .firstOrNull { it in DYED || it == COLOUR || "(id " in it }
                ?.let { "it says '$it'" }
        },
        Rule("told") { seen, _ ->
            seen.lines
                .filterIsInstance<Line.Words>()
                .filter { it.size == Size.TEXT }
                .firstNotNullOfOrNull { line ->
                    val text = Ink(line.text).text
                    val colors = text.siblings.flatMap { part -> part.string.map { part.style.color?.value } }
                    TOLD
                        .findAll(text.string)
                        .map { it.groups[1] ?: it.groups[2]!! }
                        .firstOrNull {
                            colors[it.range.first] in listOf(Theme.quiet, Theme.dark).map { it and 0xFFFFFF }
                        }?.let { "'${it.value}' does not stand out in '${text.string}'" }
                }
        },
        Rule("name-rows") { seen, _ ->
            val names = seen.texts
                .map { it.piece }
                .filterIsInstance<Piece.Text>()
                .filter {
                    it.kind == Size.NAME && !STARS.matches(
                        it.ink.text.string
                            .trim(),
                    )
                }
            val head = seen.lines.filterIsInstance<Line.Head>().singleOrNull()
            if (head == null || names.isEmpty()) return@Rule null
            val room = (seen.layout.inner - names[0].x) / names[0].size
            val least = measure.splitLines(Ink(head.name).text, room, Style.EMPTY).size
            "the name has ${names.size} rows, not $least".takeIf { names.size > least }
        },
        Rule("beside") { seen, _ ->
            seen.layout.rows.zipWithNext().firstNotNullOfOrNull { (one, next) ->
                val right = (next.pieces.singleOrNull() as? Piece.Text)?.takeIf { it.isRight }
                val left = (one.pieces.singleOrNull() as? Piece.Text)?.takeIf { !it.isRight }
                // The number of a bar that is turned off.
                if (next.text
                        ?.string
                        .orEmpty()
                        .startsWith("  ")
                ) {
                    return@firstNotNullOfOrNull null
                }
                "'${next.text?.string}' would fit beside '${one.text?.string}'".takeIf {
                    right != null && left != null &&
                        left.x + left.width + 5 * seen.layout.unit + right.width <= seen.layout.inner
                }
            }
        },
        Rule("costs") { seen, _ ->
            if (seen.isWhole || seen.item.lines.none { Reader.plain(it).startsWith("Ability: ") }) {
                return@Rule null
            }
            val start = seen.lines.indexOfFirst { it is Line.Words && Reader.plain(it.text).startsWith("Ability: ") }
            seen.lines
                .drop(start)
                .filterIsInstance<Line.Words>()
                .firstOrNull { COST.matches(Reader.plain(it.text)) }
                ?.let { "'${Reader.plain(it.text)}' is not beside its ability" }
        },
        Rule("spaces") { seen, _ ->
            if (seen.isWhole) return@Rule null
            seen.lines
                .filterIsInstance<Line.Words>()
                .map { Reader.plain(it.text) }
                .firstOrNull { "  " in it.trim() }
                ?.let { "two spaces in '$it'" }
        },
        Rule("right-edge") { seen, _ ->
            val rights = seen.texts.filter { (it.piece as? Piece.Text)?.isRight == true }
            val isPaired = seen.lines.any { it is Line.Numbers && it.style != "list" }
            rights.firstOrNull { it.right != seen.layout.inner && !isPaired }?.let { "$it ends at ${it.right}" }
        },
        Rule("dots") { seen, _ ->
            seen.layout.rows.firstNotNullOfOrNull { row ->
                row.pieces.filterIsInstance<Piece.Dots>().firstNotNullOfOrNull { dots ->
                    val near = row.pieces.filter { it !== dots }.any {
                        it.x < dots.x + dots.width + seen.layout.unit && dots.x < it.x + it.width + seen.layout.unit
                    }
                    "dots touch in '${row.text?.string}'".takeIf { near || dots.count < 3 }
                }
            }
        },
        Rule("gaps") { seen, _ ->
            seen.layout.rows
                .firstOrNull { row ->
                    val right =
                        row.pieces.filterIsInstance<Piece.Text>().firstOrNull { it.isRight } ?: return@firstOrNull false
                    val before =
                        row.pieces.filter { it !is Piece.Dots && it.x < right.x }.maxOfOrNull { it.x + it.width }
                    before != null && row.pieces.none { it is Piece.Dots } &&
                        right.x - before > MOST_GAP * seen.layout.unit
                }?.let { "a gap without dots in '${it.text?.string}'" }
        },
        Rule("stat-signs") { seen, _ ->
            val drawn = seen.texts
                .map { it.piece }
                .filterIsInstance<Piece.Sign>()
                .map { it.icon }
            val groups = seen.lines.filterIsInstance<Line.Numbers>().map { it.cells } +
                seen.lines.filterIsInstance<Line.Count>().map { it.gives }
            val words = seen.layout.rows.flatMap { row ->
                row.pieces.filterIsInstance<Piece.Text>().map { Reader.plain(it.ink.text.string) }
            }

            // As the user picked it: without a key a known sign is enough.
            fun isNamed(name: String) = seen.layout.rows.any { row ->
                row.pieces.any { it is Piece.Sign && it.icon === Signs.of(name) } &&
                    row.pieces.any { it is Piece.Text && Reader.plain(it.ink.text.string) == name }
            }
            groups.flatMap { cells -> cells.map { it.name to cells } }.firstNotNullOfOrNull { (name, cells) ->
                val sign = Signs.of(name)
                val isTwice = cells.count { Signs.isKnown(it.name) && Signs.of(it.name) === sign } > 1
                when {
                    sign == null -> "$name has no sign".takeIf { STAT_NAME.matches(name) }
                    !Signs.isKnown(name) -> "the sign of $name is without its name".takeIf { !isNamed(name) }
                    isTwice -> "two have the sign of $name".takeIf { words.none { name in it } }
                    sign !in drawn -> "$name is without its sign"
                    seen.view == "normal" && isNamed(name) -> "$name has a name that it does not need"
                    else -> null
                }
            }
        },
        Rule("brackets") { seen, _ ->
            val has =
                seen.item.lines.any {
                    BRACKETS.containsMatchIn(Reader.plain(it)) && Stat.isStat(Reader.plain(it).trimEnd())
                }
            "the brackets are gone".takeIf {
                has && seen.view in listOf("alt", "normal-list") &&
                    seen.lines
                        .filterIsInstance<Line.Numbers>()
                        .flatMap { it.cells }
                        .all { it.parts.isEmpty() }
            }
        },
        Rule("text-signs") { seen, _ ->
            if (seen.isWhole) return@Rule null
            seen.texts
                .mapNotNull { (it.piece as? Piece.Text)?.ink?.text?.string }
                .firstOrNull { line -> line.any { Signs.inline(it) != null } }
                ?.let { "a sign of Hypixel's font in '$it'" }
                ?: seen.texts
                    .mapNotNull { (it.piece as? Piece.Text)?.ink?.text?.string }
                    .firstOrNull { line ->
                        line.zipWithNext().any { (one, next) -> Signs.icon(one) != null && next.isLetter() }
                    }?.let { "a sign touches its word in '$it'" }
        },
        Rule("rarity-last") { seen, _ ->
            if (seen.isWhole) return@Rule null
            val rarity = seen.item.lines
                .map(Reader::plain)
                .lastOrNull { RARITY.matches(it.trim()) } ?: return@Rule null
            val words = rarity.trim().removeSurrounding("a ", " a").lowercase()
            val last =
                seen.lines.takeLastWhile { it is Line.Words && it.isCalm }.joinToString { (it as Line.Words).text }
            val before = seen.lines.dropLastWhile { it is Line.Words && it.isCalm }.lastOrNull()
            when {
                Reader.plain(last).lowercase() != words -> "it ends with '$last', not '$words'"
                before !is Line.Gap && before !is Line.Head -> "no gap before '$words'"
                else -> null
            }
        },
        Rule("no-hints") { seen, _ -> "it names keys".takeIf { seen.layout.hint != null } },
        Rule("alone") { seen, _ ->
            val texts = seen.lines
                .filterIsInstance<Line.Words>()
                .filter { it.wraps }
                .map { squeeze(it.text) }
            val rows = seen.layout.rows
                .mapNotNull { it.text?.string }
                .filter { it.isNotBlank() }
            rows
                .zipWithNext()
                .firstOrNull { (one, next) ->
                    // A sign or a number and its word are two.
                    listOf(' ', Signs.BOUND).let { gaps ->
                        next.trim().none { it in gaps } && one.trim().any { it in gaps }
                    } &&
                        texts.any { it.length > 1 && it.endsWith(squeeze(one + next)) }
                }?.let { (one, next) -> "'$next' is alone below '$one'" }
                ?: rows
                    .zipWithNext()
                    .firstOrNull { (one, next) ->
                        NUMBER.containsMatchIn(one) && SIGNED.containsMatchIn(next) &&
                            texts.any { squeeze(one + next) in it }
                    }?.let { (one, next) -> "'$one' ends with the number of '$next'" }
                ?: rows
                    .dropLast(1)
                    .firstOrNull { row ->
                        DANGLING.containsMatchIn(row) && texts.any { squeeze(row) in it && !it.endsWith(squeeze(row)) }
                    }?.let { "'$it' ends with a sign, its word is below" }
        },
        Rule("alt-whole") { seen, _ ->
            if (!seen.isWhole) return@Rule null
            val all = squeeze(View.text(seen.lines).joinToString(""))
            val drawn = squeeze(seen.layout.texts.joinToString("") { it.string })
            seen.item.lines
                .filterNot { isNoPart(Reader.plain(it)) }
                .firstOrNull { line ->
                    squeeze(line).let {
                        it !in all ||
                            (
                                it.isNotEmpty() &&
                                    squeeze(line).filter { c -> c != ':' } !in drawn.filter { c -> c != ':' }
                            )
                    }
                }?.let { "lost: $it" }
        },
        Rule("once") { seen, _ ->
            val lines = View.text(seen.lines).map { Reader.plain(it).trim() }.filter { it.length > SHORT }
            val given = seen.item.lines.map { Reader.plain(it).trim() }
            lines
                .groupingBy { it }
                .eachCount()
                .entries
                .firstOrNull { (line, count) ->
                    count > maxOf(1, given.count { squeeze(it) == squeeze(line) }) &&
                        given.count { squeeze(it) in squeeze(line) } < count
                }?.let { "twice: ${it.key}" }
        },
        Rule("readable") { seen, _ ->
            seen.texts.map { it.piece }.filterIsInstance<Piece.Text>().firstNotNullOfOrNull { text ->
                text.ink.text.siblings
                    .firstOrNull { part ->
                        val color = part.style.color?.value ?: return@firstOrNull false
                        part.string.isNotBlank() && Paint.contrast(color, Paint.ground) < LEAST_CONTRAST
                    }?.let { "'${it.string}' in #%06X".format(it.style.color?.value) }
            }
        },
        Rule("both") { seen, _ ->
            // The whole card and what Shift adds, not one of them.
            if (seen.view != "both") return@Rule null
            val all = squeeze(View.text(seen.lines).joinToString(""))
            seen.advice
                .flatMap { it.lines }
                .firstOrNull { squeeze(it) !in all }
                ?.let { "with both keys it does not say: $it" }
        },
        Rule("one-ultimate") { seen, _ ->
            val missing = seen.lines.filterIsInstance<Line.Words>().map { Reader.plain(it.text) }
            val hasOne = seen.item.enchants.keys
                .any { it.startsWith("ultimate_") }
            "it names another ultimate".takeIf { hasOne && missing.any { it.startsWith("One ultimate") } }
        },
    )

    private fun parts(item: Item) = item.lines
        .drop(1)
        .map(Reader::plain)
        .filter { PART.matches(it) }

    private fun isNoPart(line: String) = line.endsWith(" NONE") || line.endsWith(": Not Installed")

    private fun hasBoosters(item: Item) = item.lines.any { Reader.plain(it).startsWith("Boosters: ") }

    private fun highest(screen: Screen) = (screen.height - STRIP - 8) * screen.scale * 75 / 100

    private fun see(
        given: Given,
        view: String,
        screen: Screen,
        writer: Writer,
        choices: Choices = Choices(LOOK, if (view == "normal-list") LIST else Way()),
        hasBars: Boolean = true,
        columns: Int = 4,
        others: List<FormattedCharSequence> = emptyList(),
    ): Seen {
        val hasShift = view == "shift" || view == "both"
        val advice = if (hasShift) writer.advice(given.item, choices) else emptyList()
        // The game itself says these of leather.
        val item = given.item.let {
            if (view != "dyed") it else Item(it.lines.take(1) + DYED + it.lines.drop(1), it.data)
        }
        val color = if (view == "dyed") listOf(Block(Section.METER, listOf("§7$COLOUR"))) else emptyList()
        val written = writer.write(item, choices, advice + color, isAdvice = hasShift)
        val lines = if (view == "alt" || view == "both") written.whole else written.short
        val installed = Installed(given.item.data)

        // Also where the data has no such item: with a picture there is more that can meet.
        fun thing(id: String?) = id?.let { Thing { null } }
        val frame = Frame(
            choices.look,
            screen.scale,
            emptyMap(),
            { thing(installed.part(it)) },
            { slots -> installed.gems(slots).map(::thing) },
            Thing { null },
            16 * screen.scale,
            written.chroma,
            hasDots = true,
            line = Look.LINE.first(),
            shines = true,
            hasBars = hasBars,
            columns = columns,
            screen.least * screen.scale,
            minOf(screen.most, screen.width - 24) * screen.scale,
            highest(screen),
        )
        return Seen(given.key, view, given.item, lines, Layout(lines, null, frame, measure, others), advice)
    }

    /** All of one item that is not a card: there is no room for so many. */
    private class Found(
        val given: Given,
        val cards: Map<String, Int>,
        val wrong: Map<String, String>,
        val hard: Map<String, Pair<Int, String>>,
    )

    private fun look(given: Given, writer: Writer): Found {
        val own = rules.filter { it.on(given.item) }
        val hasAdvice = writer.advice(given.item, Choices(LOOK)).isNotEmpty()
        val cards = linkedMapOf<String, Int>()
        val wrong = linkedMapOf<String, String>()
        val hard = linkedMapOf<String, Pair<Int, String>>()
        for ((i, screen) in SCREENS.withIndex()) {
            for (view in VIEWS.filter { it !in listOf("shift", "both") || hasAdvice }) {
                val seen = see(given, view, screen, writer)
                cards["${given.item.lines.hashCode()} $view $i"] = print(seen)
                for (rule in own.filter { it.id !in wrong }) {
                    rule.check(seen, screen)?.let { wrong[rule.id] = "$view at scale ${screen.scale}: $it" }
                }
                if (screen !== SCREENS[1]) continue

                fun rank(kind: String, value: Int) =
                    hard.merge(kind, value to "${given.key} $view") { a, b -> if (b.first > a.first) b else a }
                rank("widest", seen.layout.inner)
                rank("tallest", seen.layout.content)
                rank("longest name", Reader.plain(given.item.lines[0]).length)
                rank(
                    "most brackets",
                    seen.lines.filterIsInstance<Line.Numbers>().sumOf { all -> all.cells.sumOf { it.parts.size } },
                )
            }
        }
        return Found(given, cards, wrong, hard)
    }

    private fun check(items: List<Given>, catalog: Catalog?, what: String): Map<String, List<Pair<Int, String>>> {
        val writer = Writer(enchants) { catalog }
        val all = all(items) { look(it, writer) }
        for (rule in rules) {
            val own = all.filter { rule.on(it.given.item) }
            rule.items = own.size
            for (found in own) found.wrong[rule.id]?.let { rule.broken.putIfAbsent(found.given.key, it) }
            println(
                "RULE $what ${rule.id}: ${own.size} items, ${own.sumOf { it.cards.size }} cards, ${rule.broken.size} broken",
            )
            rule.broken.entries
                .take(12)
                .forEach { println("RULE    ${it.key}: ${it.value.take(260)}") }
        }
        System.getenv("GEODE_CARDS")?.let { path ->
            same(
                File("$path.$what"),
                all.flatMap { it.cards.entries }.associate { it.key to "${it.value}" }.toSortedMap(),
            )
        }
        return all.flatMap { it.hard.entries }.groupBy({ it.key }, { it.value })
    }

    /** Not on all processors: the game may run beside it. */
    private fun <A, B> all(given: List<A>, work: (A) -> B): List<B> = ForkJoinPool(THREADS).use { pool ->
        pool.submit(Callable { given.parallelStream().map(work).toList() }).get()
    }

    /** All that stands on the card, and where, in one number. */
    private fun print(seen: Seen): Int {
        fun ink(text: Component) = text.toFlatList().map { it.string to it.style }
        val rows = seen.layout.rows.map { row ->
            listOf(row.height, row.text?.let(::ink)) + row.pieces.map { piece ->
                listOf(piece.javaClass.simpleName, piece.x, piece.y, piece.width, piece.height) + when (piece) {
                    is Piece.Text -> listOf(piece.size, piece.isRight, ink(piece.ink.text))
                    is Piece.Sign -> listOf(piece.size, piece.color)
                    is Piece.Slot -> listOf(piece.coded, piece.gem != null)
                    is Piece.Bar -> listOf(piece.full)
                    else -> emptyList()
                }
            }
        }
        return seen.layout.run { listOf(rows, width, height, view, texts.map(::ink)) }.hashCode()
    }

    /** The first run writes how all cards are, the next ones say which are other ones. */
    private fun same(file: File, cards: Map<String, String>) {
        if (!file.exists()) return file.writeText(cards.entries.joinToString("\n") { "${it.key}=${it.value}" })
        val before = file.readLines().associate { it.substringBefore('=') to it.substringAfter('=') }
        val other = before.filter { (key, card) -> cards[key] != card }.keys
        val views = other.groupingBy { it.split(' ')[1] }.eachCount()
        println("CARDS ${before.size} before, ${other.size} are other ones now: $views")
        assertEquals(emptySet(), other)
    }

    private fun fixture() = JsonParser
        .parseString(File("src/gametest/resources/tooltips.json").readText())
        .asJsonObject
        .entrySet()
        .map { (key, value) ->
            val json = value.asJsonObject
            Given(
                key,
                item(json["name"].asString, json["lore"].asJsonArray.map { it.asString }, json["data"].asJsonObject),
            )
        }.filter { it.item.id.isNotEmpty() }

    private fun item(name: String, lore: List<String>, data: JsonObject) =
        Item(
            (listOf(name) + lore).map(Reader::clean),
            CompoundTag.CODEC
                .parse(JsonOps.INSTANCE, data)
                .result()
                .orElse(CompoundTag()),
        )

    /** The part of the item data that is in the repo. */
    private fun catalog(): Catalog {
        val zip = folder.resolve("neu.zip")
        val files = JsonParser.parseString(File("src/gametest/resources/neu.json").readText()).asJsonObject
        ZipOutputStream(zip.outputStream()).use { out ->
            for ((name, json) in files.entrySet()) {
                out.putNextEntry(ZipEntry("repo/$name"))
                out.write(json.toString().toByteArray())
            }
        }
        return Catalog.read(zip)
    }

    @Test
    fun `a gem gives its numbers once, one for each rarity`() {
        val gem = fixture().first { it.item.id == "FLAWLESS_RUBY_GEM" }.item
        val written = Writer(enchants) { catalog() }.write(gem, Choices(LOOK))
        for (lines in listOf(written.short, written.whole)) {
            val texts = View.text(lines).map { Reader.plain(it).filterNot(Signs::isOurs).trim() }
            assertEquals(1, texts.count { it == "Health +5 / 7 / 10 / 14 / 18 / 22" }, "$texts")
        }
    }

    @Test
    fun `every rule holds for the items of the pictures`() {
        check(fixture(), catalog(), "pictures")
        assertEquals(emptyMap(), rules.filter { it.broken.isNotEmpty() }.associate { it.id to it.broken })
    }

    /** A button of a menu says all that it says without us, in the same order. */
    private fun button(given: Given, screen: Screen): Seen {
        val lines = View.button(given.item.lines)
        val frame = Frame(
            LOOK,
            screen.scale,
            emptyMap(),
            part = null,
            gems = { emptyList() },
            item = null,
            itemSize = 0,
            Chroma.ALL,
            hasDots = true,
            line = Look.LINE.first(),
            shines = true,
            hasBars = true,
            columns = 4,
            screen.least * screen.scale,
            minOf(screen.most, screen.width - 24) * screen.scale,
            highest(screen),
        )
        return Seen(given.key, "button", given.item, lines, Layout(lines, null, frame, measure))
    }

    private val buttonRules = rules.filter { it.id in BUTTONS } + Rule("same") { seen, _ ->
        val given = seen.item.lines
        val drawn = seen.layout.rows.mapNotNull { row -> row.text?.string?.let(::squeeze) }
        val groups =
            given
                .drop(1)
                .joinToString("\n", transform = Reader::plain)
                .trim('\n', ' ')
                .split(Regex("\n\\s*\n"))
        val gaps = seen.layout.rows.count { it.isGap }
        when {
            drawn.joinToString("") != squeeze(given.joinToString("")) -> {
                "other words, or in another order"
            }

            given.none { "§m" in it } && given.drop(1).any { it.isNotBlank() } && gaps != groups.size -> {
                "$gaps gaps for ${groups.size} groups"
            }

            else -> {
                null
            }
        }
    } + Rule("hanging") { seen, _ ->
        // The rows of one line of a list start below its first word.
        val rows = seen.texts.filter { it.piece is Piece.Text && it.piece.kind == Size.TEXT }
        val given = seen.item.lines.mapTo(HashSet(), ::squeeze)
        rows.zipWithNext().firstNotNullOfOrNull { (one, next) ->
            val (above, below) = listOf(one, next).map { (it.piece as Piece.Text).ink.text.string }
            val start = SIGN.find(above)?.value ?: return@firstNotNullOfOrNull null
            val isOne = squeeze(above + below) in given && squeeze(above) !in given
            val room = one.piece.let { (it as Piece.Text).size } * measure.stringWidth(start).toInt()
            "'$below' starts at ${next.left} and not at $room".takeIf { isOne && next.left != one.left + room }
        }
    }

    private fun buttons(all: List<Given>, what: String) {
        for (rule in buttonRules) {
            val broken = all.mapNotNull { given ->
                SCREENS
                    .firstNotNullOfOrNull { screen ->
                        rule.check(button(given, screen), screen)
                    }?.let { given.key to it }
            }
            println("RULE $what ${rule.id}: ${all.size} buttons, ${broken.size} broken ${broken.take(5)}")
            rule.items = broken.size
        }
        val wide = all.count { button(it, SCREENS[1]).layout.rows.size > it.item.lines.size + 3 }
        println("RULE $what: $wide of ${all.size} buttons have a line that wraps")
        assertEquals(emptyMap(), buttonRules.filter { it.items > 0 }.associate { it.id to it.items })
    }

    @Test
    fun `a button of a menu says the same as without us`() = buttons(
        listOf(
            listOf("§aSettings", "§7View your settings.", "", "", "§eClick to view!"),
            listOf("§cOnly a name"),
            // Longer than a card can be: it goes on below its first word.
            listOf(
                "§aList",
                "§7All of:",
                "§8 ■ §6" + "Golden goblins and others ".repeat(3),
                "  §7- §2" + "Powder ".repeat(9),
            ),
            listOf(
                "§aLevel",
                "",
                "§7Progress: §e52.7%",
                "§2§m§l              §f§m§l            §e843,839.8§6/§e1.6M",
                "",
            ),
            listOf("§dMayor", "§8§m                                      ", "§0Black §1and blue", "§a§lBold §7and not"),
            listOf("§aLong") + (1..60).map { "§7Line $it" },
        ).mapIndexed { i, lines -> Given("button $i", Item(lines, CompoundTag())) },
        "own",
    )

    @Test
    fun `all recorded buttons say the same as without us`() {
        val all = recorded(hasId = false)?.filter { Reader.plain(it.item.lines[0]).isNotBlank() } ?: return
        buttons(all, "buttons")
        System.getenv("GEODE_RULES")?.let { File("$it.buttons").writeText("${all.size}") }
        assertTrue(all.size > 1000)
    }

    /** Another mod writes what it wants, and no line of it may leave the card. */
    @Test
    fun `the lines of other mods are on the card, and break where it ends`() {
        val long = "Obtained from a very long line that some other mod adds to the tooltip of each of your items"
        val others = listOf("Another mod", long).map { Component.literal(it).withStyle { it.withBold(true) } }
        val writer = Writer(enchants) { null }
        for (screen in SCREENS) {
            val layout =
                see(fixture().first(), "alt", screen, writer, others = others.map { it.visualOrderText }).layout
            val rows = layout.rows.flatMap { it.pieces }.filterIsInstance<Piece.Other>()
            assertTrue(rows.all { it.width <= layout.inner }, "${rows.map { it.width }} of ${layout.inner}")
            var isBold = true
            val said = rows.joinToString(" ") { row ->
                buildString {
                    row.text.accept { _, style, letter ->
                        isBold = isBold && style.isBold
                        appendCodePoint(letter)
                        true
                    }
                }.trim()
            }
            assertEquals("Another mod $long", said)
            assertTrue(isBold)
        }
    }

    @Test
    fun `every row is whole on one of the pages`() {
        val writer = Writer(enchants) { null }
        val choices = Choices(Look.DESIGNS.values.first { it.scroll == "pages" })
        val tall = SCREENS
            .flatMap { screen -> fixture().map { see(it, "alt", screen, writer, choices).layout } }
            .filter { it.isTall }
        assertTrue(tall.size > 9)
        for (card in tall) {
            val pages = card.pages zip card.pages.drop(1) + card.content
            for ((from, end) in pages) assertTrue(end - from in 1..card.view, "$from to $end of ${card.view}")
            for ((row, top) in card.rows zip card.tops) {
                assertTrue(pages.any { (from, end) -> top >= from && top + row.end <= end }, "$top in $pages")
            }
        }
    }

    /** One of many ways to set the options; a [seed] always has the same. */
    private class Options(seed: Int) {
        private val random = Random(seed)

        private fun flip() = random.nextBoolean()

        private fun way(usual: Way) = usual
            .copy(
                order = if (random.nextInt(4) == 0) Area.ORDER else Area.ORDER.shuffled(random),
                away = (Area.entries - Area.ADVICE).filter { random.nextInt(4) == 0 }.toSet(),
                stats = Look.STATS.random(random),
                hasStars = flip(),
                hasItems = flip(),
                hasLocked = flip(),
                hasOpen = flip(),
                hasNumbers = flip(),
                hasTexts = flip(),
                hasAbilities = flip(),
                hasBonuses = flip(),
                isCostRight = flip(),
                hasClicks = flip(),
                hasParts = flip(),
                hasGives = flip(),
                isCalm = flip(),
            ).let { it.copy(hasBrackets = it.stats == "list" && flip()) }

        val choices = Choices(LOOK, way(Way()), way(Way.ALT))
        val hasBars = flip()
        val columns = random.nextInt(1, 7)
        val screen = SCREENS.random(random)
        val views = listOf(if (flip()) "normal" else "shift", "alt")
    }

    private fun options(items: List<Given>, catalog: Catalog?) {
        val writer = Writer(enchants) { catalog }
        val always = rules.filter { it.id in ALWAYS }
        val broken = (1..SETS).flatMap { seed ->
            val options = Options(seed)
            val screen = options.screen
            all(items) { given ->
                options.views.firstNotNullOfOrNull { view ->
                    val seen = see(given, view, screen, writer, options.choices, options.hasBars, options.columns)
                    val wrong = always.firstNotNullOfOrNull { rule ->
                        rule.check(seen, screen)?.let { "${rule.id}: $it" }
                    } ?: if (view == "alt") lost(seen, options.choices.whole)?.let { "lost: $it" } else null
                    wrong?.let { "set $seed, ${given.key}, $view: $it" }
                }
            }.filterNotNull()
        }
        println("OPTIONS $SETS sets, ${items.size} items, ${2 * SETS * items.size} cards, ${broken.size} broken")
        broken
            .groupBy { it.substringAfter(", ").substringAfter(": ").substringBefore(':') }
            .forEach { (rule, all) -> println("OPTIONS $rule ${all.size}: ${all.take(6).map { it.take(300) }}") }
        assertEquals(0, broken.size)
    }

    /** A line of the game that is gone with Alt, though nobody turned it off. */
    private fun lost(seen: Seen, way: Way): String? {
        val all = squeeze(View.text(seen.lines).joinToString(""))
        val item = seen.item
        val blocks = Reader.read(item.lines, enchants, emptySet(), item.id.isNotEmpty(), item.id == "PET")
        var above: Area? = null
        for (block in blocks) {
            val area = Area.of(block.section)
            // A small line goes with the counter above it, and a cost with its ability.
            val areas = setOf(area, above.takeIf { it == Area.COUNTERS && !block.isApart })
            val isNoPart = area == Area.PARTS && isNoPart(Reader.plain(block.lines[0]))
            for ((i, line) in block.lines.withIndex()) {
                if (isNoPart && i > 0 && Area.HELP in way.away) continue
                if ((areas + Area.ABILITIES.takeIf { View.isCost(line) }).any { it in way.away }) continue
                squeeze(shown(line, i, area, way) ?: continue).let { if (it !in all) return "$area: $line" }
            }
            above = area
        }
        return null
    }

    /** What the options leave of a [line]; null for nothing. */
    private fun shown(line: String, i: Int, area: Area?, way: Way): String? {
        val text = Reader.plain(line)
        return when (area) {
            null -> {
                if (way.hasStars) text else text.replace(STARS, "")
            }

            Area.STATS -> {
                if (way.hasBrackets) text else text.substringBefore(" (")
            }

            Area.GEMS, Area.BOOSTERS -> {
                text.takeIf { way.hasLocked || "§8[" !in line }
            }

            Area.ENCHANTS -> {
                if (way.hasTexts) {
                    text
                } else {
                    enchants.names(line, isFirst = true)?.let {
                        Reader.plain(it[0])
                    }
                }
            }

            Area.ABILITIES -> {
                text.takeIf { i > 0 || way.hasClicks }
            }

            Area.PARTS -> {
                text.replace(MISSING, "$1 not installed")
            }

            else -> {
                text
            }
        }
    }

    @Test
    fun `no options lose a line or put one where another is`() = options(fixture(), null)

    @Test
    fun `no options do that with any item`() {
        val (seen, public, catalog) = everything() ?: return
        options(seen + public, catalog)
    }

    /** All that you ever saw with an id of the game, or all without one, which are the buttons of menus. */
    private fun recorded(hasId: Boolean): List<Given>? {
        val recordings = System.getenv("GEODE_RECORDINGS") ?: return null
        val seen = LinkedHashMap<List<String>, Given>()
        for (file in File(recordings).listFiles { it -> it.extension == "jsonl" }!!) {
            file.forEachLine { line ->
                if ("\"items\"" !in line) return@forEachLine
                val json = runCatching { JsonParser.parseString(line).asJsonObject }.getOrNull() ?: return@forEachLine
                for (slot in (json["items"] as? JsonArray ?: return@forEachLine).filter { it.isJsonObject }) {
                    val parts = slot.asJsonObject["components"] as? JsonObject ?: continue
                    val data = parts["minecraft:custom_data"] as? JsonObject ?: JsonObject()
                    if ((data["id"] == null) == hasId) continue
                    val name = coded(parts["minecraft:custom_name"] ?: continue, isFull = !hasId)
                    val lore = parts["minecraft:lore"]?.asJsonArray?.map { coded(it, isFull = !hasId) }.orEmpty()
                    val lines = listOf(name) + lore
                    if (lines in seen) continue
                    // A button can name another player.
                    val key = if (hasId) Reader.plain(name) else "button"
                    seen[lines] = Given(
                        "$key #${seen.size}",
                        if (hasId) item(name, lore, data) else Item(lines, CompoundTag()),
                    )
                }
            }
        }
        return seen.values.toList()
    }

    /** All that you ever saw, and all that the item data has; null when nobody said where they are. */
    private fun everything(): Triple<List<Given>, List<Given>, Catalog>? {
        val catalog = Catalog.read(Path.of(System.getenv("GEODE_NEU") ?: return null))
        enchants.learn(catalog.items.values)
        val seen = recorded(hasId = true) ?: return null
        val public = catalog.items.values.filter { !it.isBeing }.map {
            Given(
                "${it.id} (data)",
                item(it.name, it.lore, JsonObject().apply { addProperty("id", if (it.isPet) "PET" else it.id) }),
            )
        }
        return Triple(seen, public, catalog)
    }

    @Test
    fun `every rule holds for all items`() {
        val (seen, public, catalog) = everything() ?: return
        val start = System.nanoTime()
        val hardest = check(seen + public, catalog, "all")
        println(
            "RULE all took ${(System.nanoTime() - start) / 1_000_000} ms: ${seen.size} recorded, ${public.size} of the item data",
        )
        for ((kind, all) in hardest) {
            println(
                "HARD $kind: " +
                    all
                        .sortedByDescending { it.first }
                        .distinctBy { it.second.substringBefore(" #") }
                        .take(8)
                        .joinToString(" | ") { "${it.first} ${it.second}" },
            )
        }
        System.getenv("GEODE_RULES")?.let { path ->
            val out = JsonObject()
            for (rule in rules) {
                out.add(
                    rule.id,
                    JsonObject().apply {
                        addProperty("checked", rule.items)
                        addProperty("broken", rule.broken.size)
                    },
                )
            }
            File(path).writeText("$out\n")
        }
        assertTrue(seen.size > 1000)
        assertEquals(emptyMap(), rules.filter { it.broken.isNotEmpty() }.associate { it.id to it.broken.size })
    }

    /** [isFull] with all that a text can have besides its colour. */
    private fun coded(json: JsonElement, above: String = "", isFull: Boolean = false): String {
        if (json.isJsonPrimitive) return above + json.asString
        if (json.isJsonArray) return json.asJsonArray.joinToString("") { coded(it, above, isFull) }
        val part = json.asJsonObject
        val color = part["color"]?.asString?.let { COLORS[it] }?.let { "§$it" } ?: above
        val text = part["text"]?.asString.orEmpty()
        val style = FORMATS.filter { (name) -> isFull && part[name]?.asBoolean == true }.joinToString("") { it.second }
        return (if (text.isEmpty()) "" else color + style + text) +
            part["extra"]?.asJsonArray?.joinToString("") { coded(it, color, isFull) }.orEmpty()
    }

    private companion object {
        fun squeeze(line: String) = Reader.plain(line).filterNot { it.isWhitespace() || Signs.isOurs(it) }

        val SCREENS = listOf(Screen(3, 640, 352, 100, 200), Screen(6, 430, 240, 100, 200), Screen(6, 430, 240, 80, 120))
        val VIEWS = listOf("normal", "normal-list", "alt", "shift", "both", "dyed")
        val FORMATS = listOf("bold" to "§l", "strikethrough" to "§m", "obfuscated" to "§k")

        /** The rules of a card that also hold for a button, which has two of its own. */
        val BUTTONS =
            setOf("width", "height", "inside", "apart", "name-size", "name-rows", "spacing", "readable", "no-hints")

        /** Not `On axes`, which says where a booster works. */
        val STAT_NAME = Regex("[A-Z][a-z]+(?: [A-Z][a-z]+)*")
        val SIGN = Regex("""^ *(?:[^\p{L}\p{N} ]+[ ${Signs.BOUND}])?""")
        val LOOK = Look.DESIGNS.getValue("geode")
        val LIST = Way(stats = "list", hasBrackets = true)

        /** So many sets of options, and the rules that hold with each of them. */
        const val SETS = 30
        val ALWAYS = setOf(
            "width",
            "height",
            "inside",
            "apart",
            "name-size",
            "name-rows",
            "stars",
            "line",
            "spacing",
            "centred",
            "look",
            "beside",
            "right-edge",
            "dots",
            "alone",
            "once",
            "readable",
            "no-hints",
        )
        const val STRIP = 18
        const val THREADS = 6
        const val NEAR = 14
        const val SHORT = 12
        const val MOST_GAP = 14
        const val LEAST_CONTRAST = 3f
        val STARS = Regex("[✪➊-➎]+")
        val DYED = listOf("Dyed", "Color: #C83200")
        const val COLOUR = "Colour #C83200"
        val TOLD = Regex(
            """(?:^|[.!?] )(?:Obtained|Found|Dropped|Purchased|Sold) """ +
                """(?:from|in|by|during|at) (?:(?:the|an?) )?\W*(\w)""" +
                """|\b[A-Z][a-z]+ (20[12]\d)(?=[.!]|$)""",
        )
        val MISSING = Regex("""^(?:\W )?(.+?)(?: NONE|: Not Installed)$""")
        val PART = Regex(
            """Held Item: .+|(?:\W )?(?!Grants |Put )(?:.+ )?(?:Tank|Engine|Module|Hook|Line|Sinker)""" +
                """(?:: Not Installed| NONE)?""",
        )
        val DANGLING = Regex("""\S[ \d%][^\x00-\u00FF]\s*$""")

        /** A number at the end of a row, and what belongs to one at the start of the next. */
        val NUMBER = Regex("""\d%?\s*$""")
        val SIGNED = Regex("""^\s*[^\x00-\u00FF•▶►]""")
        val COST = Regex("""(?:Cooldown|\w+ Cost): [\d,.]+[s%]?\W*""")
        val BRACKETS = Regex("""\([+-][\d,.]+%?\)""")
        val RARITY =
            Regex(
                """(?:a )?(?:SHINY )?(?:VERY )?(?:COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL|ULTIMATE)(?: [A-Z ]+?)?(?: a)?""",
            )
        val COLORS = (
            "black dark_blue dark_green dark_aqua dark_red dark_purple gold gray dark_gray blue green aqua red " +
                "light_purple yellow white"
        ).split(' ').zip("0123456789abcdef".toList()).toMap()

        /** From the picture of the letters: each is as wide as its last column that is not empty, and one more. */
        val WIDTHS = IntArray(128).also { out ->
            val image =
                ImageIO.read(StringSplitter::class.java.getResource("/assets/minecraft/textures/font/ascii.png"))
            for (letter in out.indices) {
                val (left, top) = letter % 16 * 8 to letter / 16 * 8
                val last =
                    (7 downTo 0).firstOrNull { x -> (0..7).any { image.getRGB(left + x, top + it) ushr 24 != 0 } }
                out[letter] = if (letter == ' '.code) 4 else (last ?: -1) + 2
            }
        }
    }
}
