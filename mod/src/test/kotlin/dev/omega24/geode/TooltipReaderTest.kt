package dev.omega24.geode

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.View
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Real items, from recordings. `GEODE_RECORDINGS=<folder>` tests all that you ever saw as well. */
class TooltipReaderTest {
    private val enchants = Enchants.load()

    private class Item(val name: String, val lore: List<String>, val id: String)

    private val items =
        JsonParser
            .parseString(File("src/gametest/resources/tooltips.json").readText())
            .asJsonObject
            .entrySet()
            .associate {
                val item = it.value.asJsonObject
                it.key to Item(
                    item["name"].asString,
                    item["lore"].asJsonArray.map(JsonElement::getAsString),
                    item["data"].asJsonObject["id"]?.asString.orEmpty(),
                )
            }

    private fun read(item: Item) =
        Reader.read(listOf(item.name) + item.lore, enchants, emptySet(), item.id.isNotEmpty(), item.id == "PET")

    private fun read(key: String) = read(items.getValue(key))

    private fun short(key: String, hidden: Set<String> = View.HIDDEN) =
        View.text(View.short(read(key), hidden, enchants)).map { it.replace(CODE, "") }

    private fun List<Block>.of(section: Section) = filter { it.section == section }

    private fun check(name: String, item: Item, blocks: List<Block>) {
        val before = (listOf(item.name) + item.lore).filter { it.replace(CODE, "").isNotBlank() }
        // Glass between buttons has a name of one space.
        assertEquals(before, blocks.flatMap { it.lines }.filter { it.replace(CODE, "").isNotBlank() }, name)
        val whole = squeeze(View.text(View.whole(blocks, enchants)))
        for (line in before) assertTrue(squeeze(listOf(line)) in whole, "$name lost with Alt: $line")
    }

    private fun squeeze(lines: List<String>) = lines.joinToString("").replace(CODE, "").filterNot(Char::isWhitespace)

    @Test
    fun `each line is in one section, in its order, and with Alt all are there`() {
        for ((key, item) in items) check(key, item, read(item))
    }

    @Test
    fun `each item falls into its sections`() {
        val drill = read("drill")
        assertEquals(
            listOf(
                Section.NAME,
                Section.TIER,
                Section.STATS,
                Section.GEMS,
                Section.ENCHANTS,
                Section.PART,
                Section.PART,
                Section.PART,
                Section.METER,
                Section.ABILITY,
                Section.BONUS,
                Section.SOULBOUND,
                Section.RARITY,
            ),
            drill.map { it.section },
        )
        assertEquals(1, read("drill-gemstone").of(Section.BUILT_IN).size)
        assertEquals(1, read("drill-gemstone").of(Section.HELP).size)
        assertEquals(3, read("gauntlet").of(Section.ABILITY).size)
        assertEquals(3, read("pet").of(Section.ABILITY).size)
        assertEquals(1, read("pet").of(Section.PART).size)
        assertEquals(3, read("rod").of(Section.PART).size)
        assertEquals(listOf(Section.NAME, Section.OTHER), read("button").map { it.section }.distinct())
    }

    @Test
    fun `the colour that the game puts before that of Hypixel changes nothing`() {
        assertEquals("§8Breaking Power 9", Reader.clean("§5§8Breaking Power 9"))
        assertEquals("§d§lFlowstate III", Reader.clean("§5§d§lFlowstate III"))
        assertEquals("§8§l* §8Co-op", Reader.clean("§5§8§l* §8Co-op"))
    }

    @Test
    fun `without a key only what you want to see`() {
        val drill = short("drill")
        for (gone in listOf("Breaking Power 9", "RIGHT CLICK", "Bonus", "Soulbound", "MYTHIC", "899,493", "(+75)")) {
            assertFalse(drill.any { gone in it }, "$gone in $drill")
        }
        assertTrue("Tank 25,000 Max Fuel Capacity, -4% Pickaxe Ability Cooldown" in drill, "$drill")
        assertTrue("Engine +150 Mining Speed, +15 Mining Fortune" in drill, "$drill")
        assertTrue("Fuel: 6,798/25k" in drill)
        assertTrue("Ability: Pickobulus  50s" in drill, "$drill")
        assertTrue("Auspicious" in drill)
        assertTrue(drill.any { it.startsWith("Flowstate III, Compact IX, Efficiency X") }, "$drill")

        val other = short("drill-gemstone")
        assertTrue("Fuel Tank: Not Installed" in other)
        assertTrue("+10% Gemstone Powder, +800 Mining Speed when mining Gemstones" in other, "$other")
        assertFalse(other.any { "with part" in it || "Mechanic" in it || "multiple" in it }, "$other")
        assertFalse(short("gauntlet").any { "reforged" in it })
        assertTrue(short("divan").any { it.endsWith("left click") })
        assertTrue("Yogs Killed: 577" in short("helmet"))
    }

    @Test
    fun `what is not hidden stays`() {
        val all = short("drill", emptySet())
        for (line in listOf("Breaking Power 9", "* Co-op Soulbound *", "Ability: Pickobulus RIGHT CLICK  50s")) {
            assertTrue(line in all, "$line in $all")
        }
        assertTrue(short("gauntlet", setOf("tier")).any { "reforged" in it })
    }

    @Test
    fun `a line that nobody knows stays word for word in its place`() {
        val strange =
            listOf(
                "§9New Thing",
                "§7Damage: §c+5",
                "",
                "§dOdd words: §7of a new kind.",
                "§7More.",
                "",
                "§9§lRARE SWORD",
            )
        val blocks = Reader.read(strange, enchants, emptySet(), isItem = true, isPet = false)
        assertEquals(strange.subList(3, 5), blocks.of(Section.OTHER).single().lines)
        assertEquals(strange.subList(3, 5), View.text(View.short(blocks, View.HIDDEN, enchants)).takeLast(2))
    }

    @Test
    fun `every item of the recordings`() {
        val folder = System.getenv("GEODE_RECORDINGS") ?: return
        val all = HashMap<List<String>, Item>()
        for (file in File(folder).listFiles { it -> it.extension == "jsonl" }!!) {
            file.forEachLine { line ->
                if ("\"items\"" !in line) return@forEachLine
                // The last line can be half a line when the game still writes.
                val json = runCatching { JsonParser.parseString(line).asJsonObject }.getOrNull() ?: return@forEachLine
                for (slot in (json["items"] as? JsonArray ?: return@forEachLine).filter { it.isJsonObject }) {
                    val parts = slot.asJsonObject["components"] as? JsonObject ?: continue
                    val name = coded(parts["minecraft:custom_name"] ?: continue)
                    val lore = parts["minecraft:lore"]?.asJsonArray?.map(::coded).orEmpty()
                    val id = (parts["minecraft:custom_data"] as? JsonObject)?.get("id")?.asString.orEmpty()
                    all[listOf(name, id) + lore] = Item(name, lore, id)
                }
            }
        }
        val counts = HashMap<Section, Int>()
        val strange = HashMap<String, Int>()
        for (item in all.values) {
            val blocks = read(item)
            check(item.name, item, blocks)
            if (item.id.isEmpty()) continue
            blocks.forEach { counts.merge(it.section, it.lines.size, Int::plus) }
            blocks.filter { it.section == Section.OTHER }.forEach {
                strange.merge(it.lines[0].replace(CODE, ""), 1, Int::plus)
            }
        }
        val lines = counts.values.sum()
        val known = lines - (counts[Section.OTHER] ?: 0)
        println(
            "TOOLTIPS ${all.size} items, $lines lines on SkyBlock items, known ${known * 100 / lines} of 100: $counts",
        )
        strange.entries
            .sortedByDescending { it.value }
            .take(60)
            .forEach { println("TOOLTIPS ${it.value} x ${it.key}") }
        assertTrue(all.size > 1000)
    }

    private fun coded(json: JsonElement, above: String = ""): String {
        if (json.isJsonPrimitive) return above + json.asString
        if (json.isJsonArray) return json.asJsonArray.joinToString("") { coded(it, above) }
        val part = json.asJsonObject
        val color = part["color"]?.asString?.let { COLORS[it] }?.let { "§$it" } ?: above
        val text = part["text"]?.asString.orEmpty()
        return (if (text.isEmpty()) "" else color + text) +
            part["extra"]?.asJsonArray?.joinToString("") { coded(it, color) }.orEmpty()
    }

    private companion object {
        val CODE = Regex("§.")
        val COLORS = (
            "black dark_blue dark_green dark_aqua dark_red dark_purple gold gray dark_gray blue green aqua red " +
                "light_purple yellow white"
        ).split(' ').zip("0123456789abcdef".toList()).toMap()
    }
}
