package dev.omega24.geode.module.tooltips.slice

import dev.omega24.geode.data.Values
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Ink
import dev.omega24.geode.module.tooltips.Paint
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Signs
import net.minecraft.client.StringSplitter
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import kotlin.math.abs

/** The sizes of a card, in pixels of the screen; those of texts are pixels for one of a letter. */
class Sizes(val name: Int, val unit: Int, val small: Int, val item: Int, val narrowest: Int, val widest: Int)

/** The head, the stats and the enchants of an item. [isWhole] is the view with Alt. */
class Slice(
    font: StringSplitter,
    private val sizes: Sizes,
    private val enchants: Enchants,
    private val color: Int,
    private val isWhole: Boolean,
) {
    private val kit = Kit(font)
    private val unit = sizes.unit
    private val small = sizes.small
    private val pad = PAD * unit

    fun card(
        name: String,
        looks: List<String>,
        stats: List<String>,
        names: List<String>,
        item: () -> ItemStack?,
    ): Laid {
        val groups = listOf(stats(stats.map(::Cell)), enchants(names))
        val notes = kit.stack(looks.map { kit.text(Ink(it), small) })
        val most = sizes.widest / unit * unit - 2 * pad - SCROLL * unit
        val least = minOf(up(sizes.narrowest - 2 * pad), most)
        val inner = up(groups.maxOf { it.need }.coerceIn(least, most))
        val rule = kit.rule(small, ::divider)
        val (texts, isOne) = head(name, inner - side(inner) - BESIDE * unit)
        val isBelow = isOne && looks.isNotEmpty()
        val beside = kit.stack(if (isBelow) texts + notes else texts)
        val picture = kit.beside(kit.picture(item, side(inner)), beside, BESIDE * unit)
        val head = kit.stack(listOf(picture, rule), (pad - small + 1) / 2)
        val rest = kit.stack(if (isBelow || looks.isEmpty()) groups else listOf(notes) + groups, pad).lay(inner)
        val top = head.lay(inner)
        val start = top.low + (pad - small + 1) / 2
        val low = start + rest.low
        return Laid(top.at(pad, pad) + rest.at(pad, pad + start), inner + 2 * pad, up(low + 2 * pad))
    }

    private fun up(pixels: Int) = (pixels + unit - 1) / unit * unit

    private fun side(inner: Int) = minOf(sizes.item, inner / 3)

    /**
     * The name shrinks to the size of the stats before it breaks; its stars have the size that it ends with. The skin
     * or dye stands below a name of one row, else where Hypixel has it.
     */
    private fun head(line: String, room: Int): Pair<List<Box>, Boolean> {
        val plain = Reader.plain(line)
        val at = if (STARS.containsMatchIn(plain)) line.indexOfFirst { STARS.matches("$it") } else line.length
        val name = Ink(line.take(at).replace(END, ""))
        val size = (sizes.name downTo unit).firstOrNull { kit.width(name) * it <= room } ?: unit
        val stars = line.drop(at).ifEmpty { null }?.let { CODE.findAll(line.take(at)).last().value + it }
        val texts = listOf(name) + listOfNotNull(stars).map { Ink(it) }
        return texts.map { kit.text(it, size) } to (kit.width(name) * size <= room)
    }

    /** `Damage: +75 (+5)` */
    private class Cell(line: String) {
        val name = Reader.plain(line).substringBefore(": ")
        private val value = line.substringAfter(": ")
        val number = value.replace(PARTS, "").trim()
        val parts = PARTS.findAll(value).map { it.value.replace(" ", "") }.toList()
        val icon = Signs.of(name)
    }

    /** A sign is enough where no other stat has the same; all others have their names. */
    private fun stats(cells: List<Cell>): Box {
        val (short, named) = cells.partition { cell ->
            !isWhole && Signs.isKnown(cell.name) && cells.count { it.icon == cell.icon && Signs.isKnown(it.name) } == 1
        }
        val signs = short.map { kit.row(listOf(sign(it), number(it))) }
        val pitch = (Kit.LINE + 2) * unit
        val grid = if (signs.isEmpty()) signs else listOf(kit.grid(signs, COLUMNS, APART * unit, pitch))
        return kit.stack(grid + named.map(::named))
    }

    private fun sign(cell: Cell) = kit.sign(cell.icon!!, unit, Paint.first(cell.number))

    private fun number(cell: Cell) = kit.text(Ink(cell.number), unit, Kit.LINE + 1)

    /** Its brackets stand small before the number, or below it when the card can not be so wide. */
    private fun named(cell: Cell): Box {
        val left = kit.row(listOf(sign(cell), kit.text(Ink("§7${cell.name}"), unit, Kit.LINE + 1)))
        val parts = cell.parts
            .takeIf { isWhole }
            .orEmpty()
            .map { Ink("", Paint.pale(Theme.paint(it), PALE)) }
        val small = parts.map { kit.text(it, small) }
        val one = kit.ends(left, kit.row(small + number(cell), 3 * this.small), GAP * unit, 2 * unit, this.small)
        return Box(one.need) { room ->
            if (one.need <= room) return@Box one.lay(room)
            val below = kit.row(small, 3 * this.small)
            val right =
                Box { below.lay(it).let { row -> Laid(row.at(room - row.width, 0), room, row.height, row.low) } }
            kit.stack(listOf(kit.ends(left, number(cell), GAP * unit, 2 * unit, this.small), right)).lay(room)
        }
    }

    /** One block, large while it fits in three rows and small when it does not. */
    private fun enchants(lines: List<String>): Box {
        val names = lines.flatMap { enchants.names(it, isFirst = true).orEmpty() }

        fun rows(room: Int) = names.fold(emptyList<String>()) { rows, name ->
            val longer = rows.lastOrNull()?.let { "$it§7, $name" }
            when {
                longer == null -> listOf(name)
                kit.width(Ink("$longer,")) <= room -> rows.dropLast(1) + longer
                else -> rows.dropLast(1) + "${rows.last()}§7," + name
            }
        }
        return Box { room ->
            val large = rows(room / unit)
            val isLarge = large.size <= MOST_LARGE && large.all { kit.width(Ink(it)) * unit <= room }
            val size = if (isLarge) unit else small
            kit.stack((if (isLarge) large else rows(room / small)).map { kit.text(Ink(it), size) }).lay(room)
        }
    }

    /** In a calm colour of the rarity; it fades out to both ends. */
    private fun divider(width: Int, thick: Int): Shape {
        val count = (width - thick) / (2 * thick) + 1
        val start = (width - (count - 1) * 2 * thick - thick) / 2
        val calm = ARGB.srgbLerp(CALM, ARGB.opaque(color), Theme.ground)
        return Shape(width, thick, count).apply {
            for (i in 0 until count) {
                val far = abs(2 * i - (count - 1)) / count.toFloat()
                fill(start + 2 * i * thick, 0, thick, thick, ARGB.color(((1 - far * far) * 255).toInt(), calm))
            }
        }
    }

    private companion object {
        val STARS by Values.pattern("tooltips.stars")
        val END = Regex("""(?:§.|\s)+$""")
        val CODE = Regex("§x(?:§.){6}|§.")
        val PARTS = Regex("""(?:§.|\s)*\([+-]?[\d,.]+%?\)""")
        const val PAD = 6
        const val SCROLL = 2
        const val BESIDE = 5
        const val APART = 10
        const val GAP = 5
        const val COLUMNS = 4
        const val MOST_LARGE = 3
        const val PALE = 0.5f
        const val CALM = 0.35f
    }
}
