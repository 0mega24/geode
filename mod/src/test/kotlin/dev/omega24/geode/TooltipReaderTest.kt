package dev.omega24.geode

import dev.omega24.geode.TooltipItems.item
import dev.omega24.geode.TooltipItems.lines
import dev.omega24.geode.TooltipItems.read
import dev.omega24.geode.TooltipItems.texts
import dev.omega24.geode.core.plain
import dev.omega24.geode.module.tooltips.Area
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.Size
import dev.omega24.geode.module.tooltips.Slot
import dev.omega24.geode.module.tooltips.Told
import dev.omega24.geode.module.tooltips.When
import dev.omega24.geode.module.tooltips.clean
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a tooltip of Hypixel becomes: its sections, and the lines of its card. The items are real ones. */
class TooltipReaderTest {
    private fun squeeze(
        lines: List<String>,
    ) = lines.joinToString("", transform = String::plain).filterNot(Char::isWhitespace)

    private fun options(change: Options.() -> Unit) = Options().apply(change)

    /** A line of the item that is in no section, in another order or not on the card with Alt. */
    private fun lost(item: Item): String? {
        val before = item.lines.filter { it.plain.isNotBlank() }
        val blocks = read(item)
        if (before != blocks.flatMap { it.lines }.filter { it.plain.isNotBlank() }) return "the sections lose a line"
        val whole = squeeze(texts(lines(item, isWhole = true)))
        return before.find { squeeze(listOf(said(it))).filterNot(Signs::isOurs) !in whole }
    }

    /** Where no part is the box says it, and the words are ours. */
    private fun said(line: String) =
        line.replace(NO_PART, " not installed").replace(Regex("^§9[^a-zA-Z] (.+ not installed)$"), "$1")

    @TestFactory
    fun `each line is in one section, in its order, and with Alt all are there`() =
        each(TooltipItems.pictured.entries, { it.key }) { lost(it.value) }

    @Test
    fun `the same for every item of the recordings`() {
        val all = listOf(true, false).flatMap { TooltipItems.recorded(it) ?: return }
        assertEquals(emptyList(), all.mapNotNull { given -> lost(given.item)?.let { given.key to it } }.take(9))
        assertTrue(all.size > 1000)
    }

    @TestFactory
    fun `each item falls into its sections`() = table(
        "drill" gives "NAME TIER STATS GEMS ENCHANTS PART PART PART METER ABILITY BONUS SOULBOUND RARITY",
        "button" gives "NAME OTHER OTHER OTHER",
        rule = { key -> read(key).joinToString(" ") { it.section.name } },
    ) + table(
        ("drill-gemstone" to Section.BUILT_IN) gives 1,
        ("drill-gemstone" to Section.HELP) gives 1,
        ("gauntlet" to Section.ABILITY) gives 3,
        ("pet" to Section.ABILITY) gives 3,
        ("pet" to Section.PART) gives 1,
        ("rod" to Section.PART) gives 3,
        ("treasure-hook" to Section.NEEDS) gives 1,
        ("treasure-hook" to Section.VALUE) gives 1,
        ("vacuum" to Section.TEXT) gives 2,
        ("frozen-scythe" to Section.NOTE) gives 1,
        ("sorrow-boots" to Section.BONUS) gives 2,
        rule = { (key, section) -> read(key).count { it.section == section } },
    )

    @TestFactory
    fun `a section has all lines of what it is about`() = table(
        Case("a note has three", read("frozen-scythe").single { it.section == Section.NOTE }.lines.size, 3),
        Case("the bonus of a set", read("sorrow-boots").count { "2-Piece" in it.lines[0] }, 1),
        rule = { it },
    )

    @TestFactory
    fun `the colour that the game puts before that of Hypixel changes nothing`() = table(
        "§5§8Breaking Power 9" gives "§8Breaking Power 9",
        "§5§d§lFlowstate III" gives "§d§lFlowstate III",
        "§5§8§l* §8Co-op" gives "§8§l* §8Co-op",
        rule = ::clean,
    )

    private val texts = options { hasEnchantTexts = true }

    @TestFactory
    fun `without a key it has the line`() = each(
        listOf(
            "drill" to "Tank 25,000 Max Fuel Capacity, -4% Pickaxe Ability Cooldown",
            "drill" to "Engine +150 Mining Speed, +15 Mining Fortune",
            "drill" to "Fuel: 6,798/25k",
            "drill" to "Ability: Pickobulus  50s",
            "drill" to "Auspicious  +1% Mining Fortune",
            "drill-gemstone" to "Fuel Tank: Not Installed",
            "drill-gemstone" to "+10% Gemstone Powder, +800 Mining Speed when mining Gemstones",
            "helmet" to "Yogs Killed: 577   +115 Mining Speed",
            "axe" to "Logs Cut: 200,000   +20 Sweep",
            "farmer-boots" to "Bonus   +66 Defense   +132 Speed",
            "bow" to "Kills: 778",
            "book-looting" to "Applicable on: Axes, Fishing Rods, Mining Tools, Weapons",
        ),
    ) { (key, line) -> texts(lines(key)).let { all -> "$all".takeIf { line !in all } } }

    @TestFactory
    fun `without a key it has a line that starts or ends so`() = each(
        listOf(
            "drill" to Regex("^Flowstate III, Compact IX, Efficiency X"),
            "divan" to Regex("left click$"),
            "magma-rod" to Regex("Hook NONE$"),
            "magma-rod" to Regex("Line NONE$"),
            "magma-rod" to Regex("Sinker NONE$"),
            "pooch-sword" to Regex("^Ability: ME SMASH HEAD  200 mana"),
        ),
    ) { (key, line) -> texts(lines(key)).let { all -> "$all".takeIf { all.none(line::containsMatchIn) } } }

    @TestFactory
    fun `without a key it does not say`() = each(
        listOf("Breaking Power 9", "RIGHT CLICK", "Bonus", "Soulbound", "MYTHIC", "899,493", "(+75)")
            .map { "drill" to it } +
            listOf("with part", "Mechanic", "multiple").map { "drill-gemstone" to it } +
            listOf(
                "gauntlet" to "reforged",
                "helmet" to "Mining Speed: 115",
                "axe" to "Current Bonus",
                "pooch-sword" to "☯",
            ),
    ) { (key, word) -> texts(lines(key)).find { word in it } }

    @TestFactory
    fun `with Alt it has the line`() = each(
        listOf(
            "drill-gemstone" to "Increases fuel capacity with part installed.",
            "drill" to "Breaking Power 9",
            "drill" to "* Co-op Soulbound *",
        ),
    ) { (key, line) -> texts(lines(key, isWhole = true)).let { all -> "$all".takeIf { line !in all } } }

    @TestFactory
    fun `what you do not hide stays`() = each(
        listOf("Breaking Power 9", "* Co-op Soulbound *", "Ability: Pickobulus RIGHT CLICK  50s"),
    ) { line ->
        val all = options {
            whens.values.forEach { it.value = When.ALWAYS.title }
            click = When.ALWAYS.title
        }
        texts(lines("drill", options = all)).let { shown -> "$shown".takeIf { line !in shown } }
    }

    @TestFactory
    fun `a book says what it goes on, what it does and the levels, and no more`() = table(
        ("book-flowstate" to "50 Exp Levels") gives true,
        ("book-flowstate" to "Apply Cost") gives false,
        ("book-flowstate" to "only have 1") gives false,
        ("book-looting" to "Looting VI") gives true,
        ("book-looting" to "Grants +20 Magic Find.") gives true,
        rule = { (key, word) -> texts(lines(key, options = texts)).any { word in it } },
    ) + table(
        "Apply Cost" gives true,
        "You can only have 1 Ultimate" gives true,
        rule = { word -> word in texts(lines("book-flowstate", isWhole = true)).joinToString(" ") },
    )

    @TestFactory
    fun `the last line is the rarity and the type`() = table(
        "machine-gun-bow" gives "Rare dungeon bow",
        "drill" gives "Mythic drill",
        "book-flowstate" gives "Common",
        "reforge-stone" gives "Epic reforge stone",
        "skin-terror" gives "Ultimate cosmetic",
        rule = { texts(lines(it)).last() },
    )

    @TestFactory
    fun `stars stand below the name, and what you can reclaim comes next`() = table(
        "unstable-helmet" gives listOf("Fierce Unstable Dragon Helmet", "✪✪✪"),
        "frozen-scythe" gives listOf("Heroic Frozen Scythe", "Reclaim it with /reclaim"),
        "pet-skin" gives listOf("[Lvl 100] Armadillo ✦"),
        rule = { key -> (lines(key)[0] as Line.Head).let { head -> texts(listOf(head)).filterNot { "Skin" in it } } },
    )

    @Test
    fun `it says only once that you can reclaim it`() =
        assertEquals(1, texts(lines("frozen-scythe")).count { "reclaim" in it })

    @TestFactory
    fun `a small line stays below what it explains, and all other groups have a gap`() = table(
        Case("a sack", "sack", listOf("", "Multiple sacks sum their capacity!")),
        rule = { key ->
            val all = texts(lines(key))
            val at = all.indexOfFirst { it.startsWith("Capacity: ") }
            listOf(all[at - 1], all[at + 1])
        },
    ) + table(Case("a rod", "magma-rod", ""), rule = { key -> texts(lines(key)).let { it[it.lastIndex - 1] } })

    @Test
    fun `with Alt the stats of a part have a line each`() {
        val all = texts(lines("drill", isWhole = true))
        assertTrue(all[all.indexOfFirst { "25,000 Max Fuel Capacity" in it } + 1].startsWith("-4%"), "$all")
    }

    @Test
    fun `with Alt a cost has the size of a text`() {
        val words = lines("hard-wide", isWhole = true).filterIsInstance<Line.Words>()
        assertEquals(setOf(Size.TEXT), words.filter { "Cost: " in it.text }.map { it.size }.toSet())
    }

    @Test
    fun `no line of a list starts with a space`() =
        assertEquals(null, texts(lines("entangler-lasso")).find { it.startsWith(" ") })

    @TestFactory
    fun `sources and years stand out in a quiet text, and what has a colour keeps it`() = table(
        "§7Obtained from the Taylor 2025 Winter Bundle." gives "§7Obtained from the §bTaylor §e2025§b Winter Bundle§7.",
        "§7Dropped by Werewolf sea creatures during the §6Spooky Festival§7." gives
            "§7Dropped by §bWerewolf sea creatures§7 during the §6Spooky Festival§7.",
        "§7Upgraded using items purchased from §fLiz §7at the Trade Center!" gives
            "§7Upgraded using items purchased from §fLiz §7at the §bTrade Center§7!",
        "§7To SkyBlock Advent Calendar 2026" gives "§7To SkyBlock Advent Calendar §e2026",
        "§7Costs 2025 Coins" gives "§7Costs 2025 Coins",
        "§7Deals 2025 damage to Zombies." gives "§7Deals 2025 damage to Zombies.",
        "§7Grants 2,025 Health" gives "§7Grants 2,025 Health",
        "§7Christmas §c2025" gives "§7Christmas §c2025",
        "§7Found: 21/295" gives "§7Found: 21/295",
        rule = { Told.mark(it) },
    )

    @TestFactory
    fun `a skin or a dye that has a name is a line of its own kind`() = table(
        ("helmet" to false) gives listOf("Ablaze Skin"),
        ("pet-skin" to false) gives listOf("Glacial Skin"),
        ("pet-skin" to true) gives listOf("Mining Mount, Glacial Skin"),
        ("mineral-boots" to false) gives listOf("✿ Black Ice Dyed"),
        ("skin" to false) gives emptyList(),
        rule = { (key, isWhole) -> texts(lines(key, isWhole).filter { it is Line.Words && it.isLook }) },
    )

    private val dyed = TooltipItems.pictured.getValue("mineral-boots").let {
        Item(it.lines.take(1) + listOf("§7Dyed", "§9Color: #C83200") + it.lines.drop(1), it.data)
    }

    @TestFactory
    fun `that leather is dyed stands only with Alt, the dye that Hypixel names always`() = table(
        ("Dyed" to false) gives false,
        ("Color: #C83200" to false) gives false,
        ("✿ Black Ice Dyed" to false) gives true,
        ("Dyed" to true) gives true,
        rule = { (line, isWhole) -> line in texts(lines(dyed, isWhole)) },
    )

    @Test
    fun `brackets are apart from the number, in the order of the game, and only with Alt`() {
        val (short, whole) = listOf(false, true).map { lines("axe", it).filterIsInstance<Line.Numbers>().single() }
        val fortune = whole.cells.single { it.name == "Foraging Fortune" }
        assertEquals("§6+90.27", fortune.number)
        assertEquals(listOf("§9(+10)", "§d(+16)", "§2(+10)"), fortune.parts)
        assertEquals("list", whole.style)
        assertTrue(short.cells.all { it.parts.isEmpty() })
    }

    private val geared = item(
        "§6Fierce Unstable Dragon Helmet",
        "§7Gear Score: §d502 §8(1021)",
        "§7Health: §c+149.2 §9(+8) §8(+314.65)",
        "",
        "§6§lLEGENDARY DUNGEON HELMET",
    )

    @Test
    fun `the gear score is one of the stats`() {
        assertEquals(listOf(Section.NAME, Section.STATS, Section.RARITY), read(geared).map { it.section })
        assertEquals(listOf("Gear Score: 502", "Health: +149.2"), texts(lines(geared)).filter { ": " in it })
    }

    private fun slots(key: String) = lines(key).filterIsInstance<Line.Gems>().single().slots

    @TestFactory
    fun `the colours of a slot say whether it is filled, open or locked`() = table(
        "helmet-slots" gives "FILLED OPEN LOCKED",
        "axe-slots" gives "OPEN OPEN",
        "hyperion" gives "LOCKED LOCKED",
        rule = { key -> slots(key).joinToString(" ") { Slot.state(it).name } },
    )

    @Test
    fun `a slot without a colour has that of the one before it`() =
        assertEquals(listOf("§8[\uE003]", "§8[⚔]"), slots("hyperion"))

    @TestFactory
    fun `a stat in a text has our sign before its word, and its number before that`() = table(
        Case("a chance", "dungeon-potion", "${Signs.inline('\uE02C')}${Signs.BESIDE}Crit Chance"),
        Case("a number", "cane-cutter", "+75 ${Signs.inline('\uE051')}${Signs.BESIDE}Farming Fortune"),
        rule = { key ->
            val all = lines(key, options = texts).flatMap { it.texts }.map(String::plain)
            SIGNED.getValue(key).let { word -> all.firstNotNullOf(word::find).value }
        },
    )

    @TestFactory
    fun `what is not hidden without a key stays`() = table(
        Case("the tier is away", Area.TIER, true),
        Case("that you can reforge it is away", Area.REFORGE, false),
        rule = { away ->
            val options = options {
                whens.values.forEach { it.value = When.ALWAYS.title }
                whens.getValue(away).value = When.NEVER.title
            }
            texts(lines("gauntlet", options = options)).any { "reforged" in it }
        },
    )

    @Test
    fun `a line that nobody knows stays word for word in its place`() {
        val odd = listOf("§dOdd words §7of a new kind", "§7More")
        val item = item("§9New Thing", "§7Damage: §c+5", "", odd[0], odd[1], "", "§9§lRARE SWORD")
        assertEquals(odd, read(item).single { it.section == Section.OTHER }.lines)
        assertEquals(odd, lines(item).flatMap { it.texts }.dropLast(2).takeLast(2))
    }

    private companion object {
        val NO_PART = Regex(""":? ?(?:§.)*(?:NONE|Not Installed)$""")
        val SIGNED = mapOf(
            "dungeon-potion" to Regex("[^ ]+Crit Chance"),
            "cane-cutter" to Regex("""\+75 [^ ]+Farming Fortune"""),
        )
    }
}
