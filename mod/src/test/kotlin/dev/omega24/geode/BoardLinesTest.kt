package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.core.RowsOfSwitches
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.plain
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.SkyClock
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.module.scoreboard.BoardLines
import dev.omega24.geode.module.scoreboard.Mayor
import dev.omega24.geode.module.scoreboard.SeenInMenus
import dev.omega24.geode.module.scoreboard.SpentPowder
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class BoardLinesTest {
    @Test
    fun `the lines keep your order, each once and only those that exist`() =
        assertEquals(
            listOf(BoardLines.PURSE, "Skills", BoardLines.ISLAND),
            BoardLines.read("Purse, skills, nonsense, purse, island"),
        )

    /** The two lines of the item `Reset Heart of the Mountain`, as recorded. */
    @Test
    fun `the powder in the tree counts for the total`(
        @TempDir folder: Path,
    ) {
        val spent = SpentPowder(ProfileFile("powder_spent.json", { folder }) { "Coconut" }) {}

        fun says(amount: String, kind: String, now: String) = BoardLines.amount(amount, now, spent.of(kind))
        assertEquals("99,918", says(BoardLines.AVAILABLE, "Mithril", "99,918"))
        assertEquals("99,918 / ?", says(BoardLines.BOTH, "Mithril", "99,918"))
        spent.read(
            listOf("  - 25 Token of the Mountain", "  - 1,000,000 Mithril Powder", "  - 1,000,000 Gemstone Powder"),
        )
        assertEquals("99,918 / 1,099,918", says(BoardLines.BOTH, "Mithril", "99,918"))
        assertEquals("37,670 / 37,670", says(BoardLines.BOTH, "Glacite", "37,670"))
        assertEquals("1,099,918", says(BoardLines.TOTAL, "Mithril", "99,918"))
        spent.read(emptyList())
        assertEquals("99,918", says(BoardLines.TOTAL, "Mithril", "99,918"))
    }

    /** A switch that was off before the update takes its lines out of the list, and nothing else changes. */
    @Test
    fun `the old switches become the list`() {
        fun moved(old: String) = JsonParser
            .parseString(old)
            .asJsonObject
            .also { RowsOfSwitches.BOARD.move(it) }
            .toString()
        val usual = BoardLines.USUAL
        assertEquals("""{"bars":true}""", moved("""{"bars":true}"""))
        assertEquals("""{"scoreboard.gaps":false}""", moved("""{"scoreboard.gaps":false,"scoreboard.info":true}"""))
        for ((switch, lines) in mapOf(
            "info" to listOf(BoardLines.INFO),
            "powder" to listOf(BoardLines.POWDER),
            "commissions" to listOf(BoardLines.COMMISSIONS),
            "quests" to listOf(BoardLines.PURSE, BoardLines.BITS, BoardLines.QUESTS),
            "blocks" to listOf(BoardLines.SECTIONS),
        )) {
            val left = (usual - lines.toSet()).joinToString()
            assertEquals("""{"scoreboard.order":"$left"}""", moved("""{"scoreboard.$switch":false}"""))
        }
    }

    @Test
    fun `the settings move once, also those from an old copy`(
        @TempDir folder: Path,
    ) {
        val file = folder.resolve("settings.json")
        file.writeText("""{"scoreboard.powder": false}""")
        val settings = Settings(file, moved = listOf(RowsOfSwitches.BOARD))
        val order = settings.add("scoreboard.order", "", BoardLines.USUAL.joinToString(), BoardLines.LIST)
        assertEquals(BoardLines.USUAL - BoardLines.POWDER, BoardLines.read(order.value))
        assertEquals(false, "scoreboard.powder" in file.readText())
        order.value = "purse"
        settings.load()
        assertEquals("purse", order.value)
        settings.replace(JsonParser.parseString("""{"scoreboard.quests": false}""").asJsonObject)
        assertEquals(false, BoardLines.PURSE in BoardLines.read(order.value))
    }

    /** 50 seconds are one hour of SkyBlock, and Hypixel writes each tenth minute. */
    @Test
    fun `the clock goes on between two lines of Hypixel`() {
        val midnight = 1_559_829_300_000L + 1_200_000L * 9
        assertEquals(653, SkyClock.minute(midnight + 653 * 833L + 600))
        assertEquals("10:53am", SkyClock.exact("10:50am", 653))
        assertEquals("12:00am", SkyClock.exact("11:50pm", 0))
        assertEquals("12:09pm", SkyClock.exact("12:00pm", 729))
        assertEquals("3:00pm", SkyClock.exact("3:00pm", 653), "the clock of the PC is wrong")
        assertEquals("", SkyClock.exact("", 653))
    }

    /** The answer of Hypixel in year 534, without the votes. */
    @Test
    fun `the mayor comes with the minister and their perks`() {
        val answer = """{"success":true,"mayor":{"key":"slayer","name":"Aatrox","perks":[{"name":"SLASHED Pricing",
            "description":"Starting slayer quests is half price."},{"name":"Pathfinder","description":""}],
            "minister":{"key":"farming","name":"Finnegan","perk":{"name":"Grand Feast","minister":true}}}}"""
        val rows = Mayor.read(answer).map { "${it.left.plain}|${it.right.plain}" }
        val names = listOf("Mayor|Aatrox", "SLASHED Pricing|", "Pathfinder|", "Minister|Finnegan", "Grand Feast|")
        assertEquals(names, rows)
        assertEquals(emptyList(), Mayor.read("""{"success":true}"""))
    }

    @Test
    fun `bits left go down with each gain, and a power is known from a menu or the chat`(
        @TempDir folder: Path,
    ) {
        var profile = "Coconut"
        val seen = SeenInMenus(ProfileFile("scoreboard.json", { folder }) { profile }, { profile }) {}
        seen.have(1_000)
        seen.read("SkyBlock Menu", "Booster Cookie", listOf("Status: Not active!", "Bits Available: 1,000,000"))
        seen.have(1_250)
        seen.have(50)
        assertEquals("999,750", seen.bits)
        seen.hear("You gained 17,664 Bits Available compounded from all your previously eaten cookies!")
        assertEquals("1,017,414", seen.bits)
        seen.read("Your Bags", "Accessory Bag", listOf("Selected Power: Sighted", "Accessory Power: 419"))
        assertEquals("Sighted" to "419", seen.power to seen.strength)
        seen.hear("You selected the Bloody power for your Accessory Bag!")
        assertEquals("Bloody", seen.power)
        profile = "Apple"
        seen.have(90_000)
        assertEquals(null, seen.bits)
        profile = "Coconut"
        seen.have(50)
        assertEquals("1,017,414", seen.bits, "the bits of another profile are no gain")
    }

    @Test
    fun `the menu of another player or of the auction house says nothing about you`(
        @TempDir folder: Path,
    ) {
        val seen = SeenInMenus(ProfileFile("scoreboard.json", { folder }) { "Coconut" }, { "Coconut" }) {}
        val lore = listOf("Selected Power: Bloody", "Accessory Power: 1,419", "Bits Available: 5", "Power is selected!")
        for (title in listOf("Ore_Friend's Profile", "Auctions Browser", "Community Shop of Ore_Friend")) {
            for (name in listOf("Accessory Bag", "Booster Cookie", "Bits", "Bloody")) seen.read(title, name, lore)
        }
        assertEquals(listOf(null, null, null), listOf(seen.power, seen.strength, seen.bits))
        seen.read("(1/2) Accessory Bag Thaumaturgy", "Sighted", listOf("Power is selected!"))
        seen.read("(1/2) Accessory Bag Thaumaturgy", "Accessory Power", listOf("Total: 419 Accessory Power"))
        assertEquals(listOf("Sighted", "419"), listOf(seen.power, seen.strength))
    }

    @Test
    fun `only a real color code becomes a color in a text of yours`() {
        assertEquals("§6Rock & Stone §lB&Q &", BoardLines.colored("&6Rock & Stone &lB&Q &"))
    }

    @Test
    fun `colors that fade begin with the accent and end with pink`() {
        val colors = Theme.fade("Mine").siblings.map { it.style.color?.value }
        assertEquals(listOf(Theme.accent, Theme.pink).map { it and 0xFFFFFF }, listOf(colors.first(), colors.last()))
        assertEquals(4, colors.distinct().size)
        assertEquals("M", Theme.fade("M").string)
    }

    @Test
    fun `rows of one block write their numbers the same way`() {
        val rows = listOf(CardRow("Mithril", "99,918"), CardRow("Gemstone", "1,037,670"), CardRow("Mist", "in 6m"))
        val apart = rows + CardRow.SPACE + CardRow("Purse", "123,456,789")
        assertEquals(listOf(1, 1, 0, 0, 0), CardRows.alike(listOf(0, 1, 0, 0, 0), apart))
        assertEquals(listOf(0, 0, 0, 0, 0), CardRows.alike(listOf(0, 0, 0, 0, 0), apart))
        assertEquals("37.7k / 1.04M", CardRows.brief("37,670 / 1,037,670"))
        assertEquals("99.9k / 1.1M", CardRows.brief("99,918 / 1,099,918"))
    }
}
