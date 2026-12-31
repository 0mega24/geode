package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.core.RowsOfSwitches
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.module.scoreboard.BoardLines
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
