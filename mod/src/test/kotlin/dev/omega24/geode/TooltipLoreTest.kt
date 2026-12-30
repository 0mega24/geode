package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.module.tooltips.Area
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Way
import dev.omega24.geode.module.tooltips.slice.Lore
import dev.omega24.geode.module.tooltips.slice.Words
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** One table for all kinds of lines says the same as the reader and the views of today. */
class TooltipLoreTest {
    private val enchants = Enchants.load()
    private val lore = Lore(enchants)

    private class Given(val lines: List<String>, val id: String)

    private val items = JsonParser
        .parseString(File("src/gametest/resources/tooltips.json").readText())
        .asJsonObject
        .entrySet()
        .associate { (key, json) ->
            val item = json.asJsonObject
            val lines = listOf(item["name"].asString) + item["lore"].asJsonArray.map { it.asString }
            key to Given(lines, item["data"].asJsonObject["id"]?.asString.orEmpty())
        }

    private fun today(item: Given) =
        Reader.read(item.lines, enchants, emptySet(), item.id.isNotEmpty(), item.id == "PET")

    private fun say(blocks: List<Block>) = blocks.map { "${it.section} ${it.isApart} ${it.lines}" }

    /** With the size of each line, what stands at its right edge and its box. */
    private fun say(line: Line) = when (line) {
        is Line.Words -> "${line.size} ${line.wraps} ${line.part?.run { "$kind$sign$isMissing" }}"
        else -> line.javaClass.simpleName
    } + View.text(listOf(line))

    @Test
    fun `the table finds the same sections`() {
        for ((key, item) in items) {
            assertEquals(
                say(today(item)),
                say(lore.read(item.lines, emptySet(), item.id.isNotEmpty(), item.id == "PET")),
                key,
            )
        }
    }

    @Test
    fun `abilities, parts and counters say the same in both views`() {
        val usual = Way()
        val short = listOf(
            usual,
            usual.copy(hasClicks = true, isCostRight = false),
            usual.copy(hasAbilities = false, hasGives = false),
            usual.copy(hasParts = true, away = emptySet()),
            usual.copy(away = emptySet()),
        )
        val whole = listOf(Way.ALT, Way.ALT.copy(hasClicks = false, away = setOf(Area.HELP)))
        val other = mutableListOf<String>()
        var lines = 0
        for ((key, item) in items.filterValues { it.id.isNotEmpty() }) {
            val blocks = today(item).filter { it.section in setOf(Section.ABILITY, Section.PART, Section.METER) }
            for (way in short + whole) {
                val view = View(way, enchants)
                val isWhole = way in whole
                val old =
                    (if (isWhole) view.whole(blocks) else view.short(blocks)).filter { it !is Line.Gap }.map(::say)
                val new = Words(way, isWhole, view).write(blocks).map(::say)
                lines += old.size
                if (old != new) other += "$key ${way in whole}\n  old ${old - new.toSet()}\n  new ${new - old.toSet()}"
            }
        }
        println("LORE $lines lines, ${other.size} items are other ones: ${other.take(8).joinToString("\n")}")
        assertEquals(0, other.size)
        assertTrue(lines > 500)
    }
}
