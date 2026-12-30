package dev.omega24.geode

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.module.tooltips.Area
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Piece
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.Size
import dev.omega24.geode.module.tooltips.Told
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Way
import dev.omega24.geode.module.tooltips.clean
import dev.omega24.geode.module.tooltips.plain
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
        Reader(enchants).read(listOf(item.name) + item.lore, emptySet(), item.id.isNotEmpty(), item.id == "PET")

    private fun read(key: String) = read(items.getValue(key))

    private fun short(key: String, way: Way = Way()) = View.text(View(way, enchants).short(read(key))).map(::words)

    /** Without colours and without our signs, which are only drawn. */
    private fun words(line: String) = line.replace(CODE, "").filterNot(Signs::isOurs)

    private fun List<Block>.of(section: Section) = filter { it.section == section }

    private fun check(name: String, item: Item, blocks: List<Block>) {
        val before = (listOf(item.name) + item.lore).filter { it.replace(CODE, "").isNotBlank() }
        // Glass between buttons has a name of one space.
        assertEquals(before, blocks.flatMap { it.lines }.filter { it.replace(CODE, "").isNotBlank() }, name)
        val whole = squeeze(View.text(View(Way.ALT, enchants).whole(blocks)))
        for (line in before) {
            // An empty box says it, and the words are ours.
            val own = line.replace(NO_PART, " not installed").replace(Regex("^§9[^a-zA-Z] (.+ not installed)$"), "$1")
            assertTrue(squeeze(listOf(own)) in whole, "$name lost with Alt: $line")
        }
    }

    private fun squeeze(lines: List<String>) = lines.joinToString("").replace(CODE, "").filterNot(Char::isWhitespace)

    @Test
    fun `each line is in one section, in its order, and with Alt all are there`() {
        for ((key, item) in items) {
            check(key, item, read(item))
            if (item.id.isEmpty()) continue
            for (block in read(item)) {
                if (block.section ==
                    Section.OTHER
                ) {
                    println("UNKNOWN $key ${block.lines.map(::plain)}")
                }
            }
        }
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
        assertEquals("§8Breaking Power 9", clean("§5§8Breaking Power 9"))
        assertEquals("§d§lFlowstate III", clean("§5§d§lFlowstate III"))
        assertEquals("§8§l* §8Co-op", clean("§5§8§l* §8Co-op"))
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
        assertTrue("Auspicious  +1% Mining Fortune" in drill, "$drill")
        assertTrue(drill.any { it.startsWith("Flowstate III, Compact IX, Efficiency X") }, "$drill")

        val other = short("drill-gemstone")
        assertTrue("Fuel Tank: Not Installed" in other)
        assertTrue("+10% Gemstone Powder, +800 Mining Speed when mining Gemstones" in other, "$other")
        assertFalse(other.any { "with part" in it || "Mechanic" in it || "multiple" in it }, "$other")
        assertFalse(short("gauntlet").any { "reforged" in it })
        assertTrue(short("divan").any { it.endsWith("left click") })
        assertTrue(short("helmet").none { it.startsWith("Mining Speed: 115") }, "${short("helmet")}")
    }

    @Test
    fun `a counter and what it gives are one line`() {
        assertTrue("Yogs Killed: 577   +115 Mining Speed" in short("helmet"), "${short("helmet")}")
        val axe = short("axe")
        assertTrue("Logs Cut: 200,000   +20 Sweep" in axe, "$axe")
        assertFalse(axe.any { "Current Bonus" in it }, "$axe")
        val boots = short("farmer-boots")
        assertTrue("Bonus   +66 Defense   +132 Speed" in boots, "$boots")
        // One that gives nothing stays alone.
        assertTrue("Kills: 778" in short("bow"), "${short("bow")}")
    }

    @Test
    fun `a small line stays below what it explains, and all other groups have a gap`() {
        val sack = short("sack")
        val at = sack.indexOfFirst { it.startsWith("Capacity: ") }
        assertEquals(listOf("", "Multiple sacks sum their capacity!"), listOf(sack[at - 1], sack[at + 1]), "$sack")
        val rod = short("magma-rod")
        assertEquals("", rod[rod.lastIndex - 1], "$rod")
    }

    @Test
    fun `with Alt the text of a part breaks where the card does, and its stats have a line each`() {
        val drill = View.text(View(Way.ALT, enchants).whole(read("drill-gemstone"))).map(::words)
        assertTrue("Increases fuel capacity with part installed." in drill, "$drill")
        val parts = View.text(View(Way.ALT, enchants).whole(read("drill"))).map(::words)
        val at = parts.indexOfFirst { "25,000 Max Fuel Capacity" in it }
        assertTrue(parts[at + 1].startsWith("-4%"), "$parts")
        val wand = View(Way.ALT, enchants).whole(read("hard-wide")).filterIsInstance<Line.Words>()
        val costs = wand.filter { "Cost: " in it.text }
        assertEquals(setOf(Size.TEXT), costs.map { it.size }.toSet())
    }

    @Test
    fun `sources and years stand out in a quiet text, and what has a colour keeps it`() {
        assertEquals(
            "§7Obtained from the §bTaylor §e2025§b Winter Bundle§7.",
            Told.mark("§7Obtained from the Taylor 2025 Winter Bundle."),
        )
        assertEquals(
            "§7Dropped by §bWerewolf sea creatures§7 during the §6Spooky Festival§7.",
            Told.mark("§7Dropped by Werewolf sea creatures during the §6Spooky Festival§7."),
        )
        assertEquals(
            "§7Upgraded using items purchased from §fLiz §7at the §bTrade Center§7!",
            Told.mark("§7Upgraded using items purchased from §fLiz §7at the Trade Center!"),
        )
        assertEquals("§7To SkyBlock Advent Calendar §e2026", Told.mark("§7To SkyBlock Advent Calendar 2026"))
        for (same in listOf(
            "§7Costs 2025 Coins",
            "§7Deals 2025 damage to Zombies.",
            "§7Grants 2,025 Health",
            "§7Christmas §c2025",
            "§7Found: 21/295",
        )) {
            assertEquals(same, Told.mark(same))
        }
    }

    @Test
    fun `a skin or a dye that has a name is a line of its own kind`() {
        fun looks(lines: List<Line>) = lines.filterIsInstance<Line.Words>().filter { it.isLook }.map { words(it.text) }
        assertEquals(listOf("Ablaze Skin"), looks(View(Way(), enchants).short(read("helmet"))))
        assertEquals(listOf("Glacial Skin"), looks(View(Way(), enchants).short(read("pet-skin"))))
        assertEquals(listOf("Mining Mount, Glacial Skin"), looks(View(Way.ALT, enchants).whole(read("pet-skin"))))
        assertEquals(1, looks(View(Way(), enchants).short(read("mineral-boots"))).size)
        assertEquals(emptyList(), looks(View(Way(), enchants).short(read("skin"))))
    }

    @Test
    fun `that leather is dyed stands only with Alt, the dye that Hypixel names always`() {
        val item = items.getValue("mineral-boots")
        val lines = listOf(item.name, "§7Dyed", "§9Color: #C83200") + item.lore
        val blocks = Reader(enchants).read(lines, emptySet(), isItem = true, isPet = false)
        val short = View.text(View(Way(), enchants).short(blocks)).map(::words)
        assertFalse(short.any { it == "Dyed" || it.startsWith("Color: ") }, "$short")
        assertTrue(short.any { it.endsWith("Black Ice Dyed") }, "$short")
        assertTrue("Dyed" in View.text(View(Way.ALT, enchants).whole(blocks)).map(::words))
    }

    @Test
    fun `brackets are apart from the number, in the order of the game`() {
        val stats = View(Way.ALT, enchants).whole(read("axe")).filterIsInstance<Line.Numbers>().single()
        assertEquals("list", stats.style)
        val fortune = stats.cells.single { it.name == "Foraging Fortune" }
        assertEquals("§6+90.27", fortune.number)
        assertEquals(listOf("§9(+10)", "§d(+16)", "§2(+10)"), fortune.parts)
        val short = View(Way(), enchants).short(read("axe")).filterIsInstance<Line.Numbers>().single()
        assertTrue(short.cells.all { it.parts.isEmpty() })
    }

    @Test
    fun `parts below each other are one each, and a name in capitals is no click`() {
        val rod = short("magma-rod")
        for (part in listOf("Hook", "Line", "Sinker")) {
            assertTrue(
                rod.any { it.endsWith("$part NONE") },
                "$part in $rod",
            )
        }
        val sword = short("pooch-sword")
        assertTrue(sword.any { it.startsWith("Ability: ME SMASH HEAD  200 mana") }, "$sword")
        assertTrue(short("entangler-lasso").none { it.startsWith(" ") }, "${short("entangler-lasso")}")
        assertTrue(sword.none { '☯' in it }, "$sword")
    }

    @Test
    fun `the gear score is one of the stats`() {
        val lines = listOf(
            "§6Fierce Unstable Dragon Helmet",
            "§7Gear Score: §d502 §8(1021)",
            "§7Health: §c+149.2 §9(+8) §8(+314.65)",
            "",
            "§6§lLEGENDARY DUNGEON HELMET",
        )
        val blocks = Reader(enchants).read(lines, emptySet(), isItem = true, isPet = false)
        assertEquals(listOf(Section.NAME, Section.STATS, Section.RARITY), blocks.map { it.section })
        val short = View.text(View(Way(), enchants).short(blocks)).map { it.replace(CODE, "") }
        assertTrue("Gear Score: 502" in short, "$short")
        assertTrue("Health: +149.2" in short, "$short")
    }

    @Test
    fun `stars stand below the name, and what you can reclaim comes next`() {
        val helmet = short("unstable-helmet")
        assertEquals(listOf("Fierce Unstable Dragon Helmet", "✪✪✪"), helmet.take(2))
        val scythe = short("frozen-scythe")
        assertEquals("Heroic Frozen Scythe", scythe[0])
        assertTrue("/reclaim" in scythe[1], "$scythe")
        assertEquals(1, scythe.count { "reclaim" in it }, "$scythe")
        // A pet with a skin has a sign behind its name, which is no star.
        assertEquals("[Lvl 100] Armadillo ✦", short("pet-skin")[0])
    }

    @Test
    fun `the last line is the rarity and the type`() {
        assertEquals("Rare dungeon bow", short("machine-gun-bow").last())
        assertEquals("Mythic drill", short("drill").last())
        assertEquals("Common", short("book-flowstate").last())
        // Below its rarity the menu of a shop says more, but the rarity stays the last.
        assertEquals("Epic reforge stone", short("reforge-stone").last())
        assertEquals("Ultimate cosmetic", short("skin-terror").last())
        assertFalse(short("drill").any { "MYTHIC" in it })
    }

    @Test
    fun `the colours of a slot say whether it is filled, open or locked`() {
        fun states(key: String) = View(Way(), enchants)
            .short(read(key))
            .filterIsInstance<Line.Gems>()
            .single()
            .slots
            .map { Piece.Slot(it, null, 0, 0, 1, Piece.SLOT).state.name }
        assertEquals(listOf("FILLED", "OPEN", "LOCKED"), states("helmet-slots"))
        assertEquals(listOf("OPEN", "OPEN"), states("axe-slots"))
        // The item data writes a colour only where it changes.
        assertEquals(listOf("LOCKED", "LOCKED"), states("hyperion"))
        // In the large box of Alt its sign is large too.
        assertEquals(listOf(1, 2), listOf(Piece.SLOT, Piece.GEM).map { Piece.Slot("§8[§8…]", null, 0, 0, 1, it).grown })
    }

    @Test
    fun `a stat in a text has our sign before its word`() {
        val text = View.text(View(Way(), enchants).short(read("dungeon-potion")))
        val line = text.single { "Crit Chance" in it && "Damage" in it }
        val chance = Signs.inline('\uE02C')!!
        assertTrue("$chance${Signs.BESIDE}Crit Chance" in line, line)
        assertEquals("Crit Chance", Signs.stat("Crit Chance"))
        assertTrue(Signs.icon(chance) === Signs.of("Crit Chance"))
        // The number stands first, then the sign, then the word.
        val texts = View.text(View(Way(hasTexts = true), enchants).short(read("cane-cutter"))).map(::plain)
        assertTrue(texts.any { "+75 ${Signs.inline('\uE051')}${Signs.BESIDE}Farming Fortune" in it }, "$texts")
    }

    @Test
    fun `a book says what it goes on and the levels, and no more`() {
        val book = short("book-flowstate", Way(hasTexts = true))
        assertTrue("50 Exp Levels" in book, "$book")
        assertFalse(book.any { "Apply Cost" in it || "only have 1" in it }, "$book")
        val whole = View.text(View(Way.ALT, enchants).whole(read("book-flowstate"))).joinToString(" ")
        assertTrue("Apply Cost" in whole && "You can only have 1 Ultimate" in whole)
    }

    @Test
    fun `what is not hidden stays`() {
        val all = short("drill", Way(away = emptySet(), hasClicks = true))
        for (line in listOf("Breaking Power 9", "* Co-op Soulbound *", "Ability: Pickobulus RIGHT CLICK  50s")) {
            assertTrue(line in all, "$line in $all")
        }
        assertTrue(short("gauntlet", Way(away = setOf(Area.TIER))).any { "reforged" in it })
    }

    @Test
    fun `sentences are text, and what a shop or a menu adds is apart`() {
        assertEquals(
            3,
            read("frozen-scythe")
                .of(Section.NOTE)
                .single()
                .lines.size,
        )
        assertEquals(1, read("sorrow-boots").of(Section.BONUS).count { "2-Piece" in it.lines[0] })
        assertEquals(1, read("treasure-hook").of(Section.NEEDS).size)
        assertEquals(1, read("treasure-hook").of(Section.VALUE).size)
        assertTrue(read("vacuum").of(Section.TEXT).isNotEmpty())
        assertTrue(
            "Applicable on: Axes, Fishing Rods, Mining Tools, Weapons" in short("book-looting"),
            "${short("book-looting")}",
        )
        val book = short("book-looting", Way(hasTexts = true))
        assertTrue("Looting VI" in book && "Grants +20 Magic Find." in book, "$book")
        // The second slot has the colour of the first one.
        val gems = View(Way(), enchants).short(read("hyperion")).filterIsInstance<Line.Gems>().single()
        assertEquals(listOf("§8[\uE003]", "§8[⚔]"), gems.slots)
    }

    @Test
    fun `a line that nobody knows stays word for word in its place`() {
        val strange =
            listOf(
                "§9New Thing",
                "§7Damage: §c+5",
                "",
                "§dOdd words §7of a new kind",
                "§7More",
                "",
                "§9§lRARE SWORD",
            )
        val blocks = Reader(enchants).read(strange, emptySet(), isItem = true, isPet = false)
        assertEquals(strange.subList(3, 5), blocks.of(Section.OTHER).single().lines)
        assertEquals(
            strange.subList(3, 5),
            View.text(View(Way(), enchants).short(blocks)).dropLast(2).takeLast(2),
        )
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
        val NO_PART = Regex(""":? ?(?:§.)*(?:NONE|Not Installed)$""")
        val CODE = Regex("§.")
        val COLORS = (
            "black dark_blue dark_green dark_aqua dark_red dark_purple gold gray dark_gray blue green aqua red " +
                "light_purple yellow white"
        ).split(' ').zip("0123456789abcdef".toList()).toMap()
    }
}
