package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Chroma
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Frame
import dev.omega24.geode.module.tooltips.Ink
import dev.omega24.geode.module.tooltips.Layout
import dev.omega24.geode.module.tooltips.Look
import dev.omega24.geode.module.tooltips.Piece
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.Thing
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Way
import dev.omega24.geode.module.tooltips.slice.Dots
import dev.omega24.geode.module.tooltips.slice.Laid
import dev.omega24.geode.module.tooltips.slice.Picture
import dev.omega24.geode.module.tooltips.slice.Sizes
import dev.omega24.geode.module.tooltips.slice.Slice
import net.minecraft.client.StringSplitter
import net.minecraft.network.chat.Component
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The slice on the new kit puts each thing where the card of today has it. */
class TooltipSliceTest {
    private val enchants = Enchants.load()

    /** Any widths do: both sides get the same. */
    private val measure = StringSplitter { letter, style ->
        val width = when {
            letter == Signs.BOUND.code || letter == ' '.code -> 4
            letter == Signs.BESIDE.code || letter.toChar() in "il.,:'!" -> 2
            letter.toChar() in "tI[]" -> 4
            letter in 0xF700..0xF7FF -> 8
            letter < 0x80 -> 6
            else -> 9
        }
        width + if (style.isBold) 1f else 0f
    }

    private fun words(text: Component) = text.toFlatList().joinToString("|") { "${it.string}${it.style.color}" }

    private fun old(blocks: List<Block>, isWhole: Boolean, scale: Int): List<String> {
        val look = Look.DESIGNS.getValue("geode")
        val lines = View(if (isWhole) Way.ALT.copy(hasTexts = false) else Way(), enchants).let {
            if (isWhole) it.whole(blocks) else it.short(blocks)
        }
        val frame = Frame(
            look,
            scale,
            emptyMap(),
            null,
            { emptyList() },
            Thing { null },
            16 * scale,
            Chroma.ALL,
            hasDots = true,
            line = "dots",
            shines = true,
            hasBars = true,
            columns = 4,
            100 * scale,
            200 * scale,
            9999 * scale,
        )
        val layout = Layout(lines, null, frame, measure)
        val pieces = layout.rows.zip(layout.tops).flatMap { (row, top) ->
            row.pieces.map {
                val what = when (it) {
                    is Piece.Text -> words(it.ink.text)
                    is Piece.Sign -> "sign ${it.icon.hashCode()} ${it.color}"
                    is Piece.Dots -> "dots ${it.count}"
                    is Piece.Picture -> "picture"
                    is Piece.Divider -> "divider"
                    else -> error("not in the slice: $it")
                }
                "${it.x + layout.pad} ${it.y + top + layout.pad} ${it.width} ${it.height} $what"
            }
        }
        return pieces.sorted() + "${layout.width} ${layout.height}"
    }

    private fun new(card: Laid) = card.marks
        .map {
            val what = when (val what = it.what) {
                is Ink -> words(what.text)
                is Icon -> "sign ${what.hashCode()} ${it.color}"
                is Dots -> "dots ${what.count}"
                is Picture -> "picture"
                else -> "divider"
            }
            "${it.x} ${it.y} ${it.width} ${it.height} $what"
        }.sorted() + "${card.width} ${card.height}"

    @Test
    fun `head, stats and enchants stand where they do today`() {
        val items = JsonParser.parseString(File("src/gametest/resources/tooltips.json").readText()).asJsonObject
        val other = linkedMapOf<String, String>()
        var cards = 0
        for ((key, json) in items.entrySet()) {
            val item = json.asJsonObject
            val id = item["data"].asJsonObject["id"]?.asString ?: continue
            val lore = item["lore"].asJsonArray.map { it.asString }
            val all = Reader.read(listOf(item["name"].asString) + lore, enchants, emptySet(), true, id == "PET")
            val blocks = listOf(Section.NAME, Section.LOOK, Section.STATS, Section.ENCHANTS).mapNotNull { section ->
                all.find { it.section == section }
            }

            fun lines(section: Section) = blocks.find { it.section == section }?.lines.orEmpty()
            val names = lines(Section.ENCHANTS).filter { enchants.names(it, isFirst = false) != null }
            if (lines(Section.STATS).isEmpty() || names.isEmpty()) continue
            for (scale in listOf(3, 6)) {
                for (isWhole in listOf(false, true)) {
                    val sizes =
                        Sizes(
                            if (scale == 3) 3 else 5,
                            if (scale == 3) 2 else 4,
                            (scale + 1) / 2,
                            16 * scale,
                            100 * scale,
                            200 * scale,
                        )
                    val rarity = lore.firstNotNullOfOrNull { Rarity.read(Reader.plain(it)) } ?: Rarity.COMMON
                    val card = Slice(measure, sizes, enchants, rarity.color, isWhole)
                        .card(lines(Section.NAME)[0], lines(Section.LOOK), lines(Section.STATS), names) { null }
                    val (before, after) = old(blocks, isWhole, scale) to new(card)
                    cards++
                    if (before != after) {
                        other["$key $scale $isWhole"] =
                            "\n  old ${before - after.toSet()}\n  new ${after - before.toSet()}"
                    }
                }
            }
        }
        println("SLICE $cards cards, ${other.size} are other ones: ${other.entries.take(6)}")
        assertEquals(emptySet(), other.keys)
        assertEquals(true, cards > 40)
    }
}
